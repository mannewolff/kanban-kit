# kanban-kit als eigenes Board anbinden

kanban-kit kann sein **eigenes** Board als Issue-Tracker treiben — sowohl über die
`board.mjs`-CLI (claude-workflow-kit) als auch über die eigenständige
`tbx.mjs`-CLI, die mit dem Produkt ausgeliefert wird ([`cli/tbx.mjs`](../cli/tbx.mjs)).
Beide sprechen dasselbe Kanban-Protokoll (`/api/kanban/*`) und authentifizieren sich
mit einem **board-gebundenen Token** (`X-Kanban-Token`).

Der Clou: Der Client sendet **nur den Token**, keine Board-ID. Welches Board bedient
wird, steckt in der Token-Bindung — ähnlich einem GitHub-Fine-grained-PAT, der auf ein
Repository beschränkt ist. Damit ist zugleich sichergestellt, dass ein Token **nur** auf
genau dieses Projekt/Board zugreift.

## Voraussetzungen

- Eine laufende kanban-kit-Instanz (siehe [Betrieb](betrieb.md)).
- Ein Projekt mit einem Board. Das Board sollte die Standard-Spalten
  **Backlog · Ready · In Progress · In Review · Done** haben (die Compat-API bildet die
  fünf festen Kanban-Status auf diese Spalten ab).

## 1. Board-gebundenes Token erzeugen

Am einfachsten in der **Web-UI** — kein DevTools-/Cookie-Gefummel nötig:

1. Anmelden und in der Seitenleiste unten **„Administration"** öffnen.
2. Im Abschnitt **„API-Tokens"** auf **„Token erzeugen"** klicken.
3. Einen **Namen** vergeben und **Projekt → Board** wählen (zur Auswahl stehen nur Boards, auf
   denen du Karten anlegen darfst).
4. **„Erzeugen"** — der Klartext (`tk_…`) erscheint **genau einmal**; über den
   **Kopieren**-Button sichern.

> Das Token ist an genau dieses Board gebunden. Es zu erzeugen setzt das Recht voraus, auf dem
> Board **Karten anzulegen** (`TICKET_CREATE`) — ein VIEWER kann kein board-gebundenes Token
> bauen. In der Liste lässt sich jedes Token wieder **widerrufen**.

**Alternative (Automatisierung, ohne UI):** direkt per API. Projekt-/Board-ID stehen in der URL
(`…/boards/7` → Board `7`, `…/projects/3/boards` → Projekt `3`); der Session-Cookie ist hier nötig,
weil die Token-Verwaltung aus Sicherheitsgründen nur per Login erreichbar ist, nicht per Token
selbst:

```
curl -sk https://localhost/api/access-tokens \
  -b "manban_session=DEIN_SESSION_COOKIE" \
  -H "Content-Type: application/json" \
  -d '{"name":"board-cli","projectId":3,"boardId":7}'
```

Antwort (einmalig sichtbar): `{ "id": 1, "name": "board-cli", "plaintext": "tk_…" }`.

> Bindet man ein Board, in dem man kein Karten-Anlegerecht hat → `403`. Passt das Board nicht zum
> Projekt → `400`. Ohne `projectId`/`boardId` entsteht ein **ungebundenes** Token, das die
> Kanban-Compat-API mit `409` ablehnt.

## 2. CLI anmelden

Mit der im Repo mitgelieferten `cli/tbx.mjs` (oder direkt über die von `board.mjs`
gelesenen Token-Dateien unter `~/.config/toolbox-cli/`):

```
node cli/tbx.mjs auth login --host https://localhost --token tk_…
```

## 3. board.mjs auf das eigene Board umstellen

In der `.claude/workflow.config.json` des Repos, das das Board treiben soll:

```json
{
  "issueTracker": "toolbox",
  "toolbox": { "host": "https://localhost" }
}
```

`codeHost` (z. B. `github`) bleibt davon unberührt — nur der Issue-Tracker wechselt aufs
eigene Board (Zwei-Achsen-Modell: Code bleibt, wo er ist).

## 4. Smoke-Test

```
node .claude/kit/board.mjs issue list
node .claude/kit/board.mjs issue create --title "Testkarte" --body "aus board.mjs"
node .claude/kit/board.mjs issue move <nummer> in_progress
```

Die Karten erscheinen live im Web-Board. Status ↔ Spalte werden abgebildet:
`backlog↔Backlog`, `ready↔Ready`, `in_progress↔In Progress`, `in_review↔In Review`,
`done↔Done`.

> **Vollständige Beschreibung der API:** Die folgenden Abschnitte zeigen die verlässlichen Aufrufe
> als Hand-Beispiele. Die vollständige, versionsgenaue Beschreibung aller Aufrufe samt
> Stabilitätsangabe (verlässlich oder änderbar) steht im Leitstand unter **Administration →
> API-Schnittstelle** (`/administration/api`) und lässt sich dort als OpenAPI 3 (JSON oder YAML)
> herunterladen.

## 5. Karte lesen — inklusive Kommentaren

`tbx issue get` liefert die Karte samt ihrer Kommentare (Autor, Text, Zeitstempel):

```
node cli/tbx.mjs issue get 42
```

```json
{
  "id": 42,
  "title": "Testkarte",
  "body": "aus board.mjs",
  "status": "in_progress",
  "comments": [
    { "author": "Manne", "body": "Abschlussbericht …", "createdAt": "2026-07-28T10:00:00Z" }
  ]
}
```

Kommentare schreibt man mit `node cli/tbx.mjs issue comment 42 --text "…"`.

> Spricht die CLI gegen eine **ältere** Instanz, die den Kommentar-Endpoint noch nicht
> kennt, bleibt `comments` leer — der Aufruf bricht nicht ab.

### Verlauf und Herkunft

`GET /api/kanban/items/{id}/comments` und `GET /api/kanban/items/{id}/activity` liefern Kommentare
bzw. Verlauf einer Karte des gebundenen Boards, auch einer archivierten. Eine Karte im Papierkorb
antwortet über ihre ID mit **404** wie eine unbekannte (siehe
[API-Tokens](rollen-und-rechte.md#api-tokens)).

Jeder **Kommentar** — hier und im Einzelabruf `by-number` unten — nennt seine Herkunft:

- `origin` — `SESSION` (ein Mensch in der Oberfläche) oder `TOKEN` (ein Werkzeug über einen
  Projekt-Zugang);
- `tokenName` — Name des Zugangs bei `origin = TOKEN`, sonst `null`;
- `agent` — das Modell, das das Werkzeug im Header `X-Agent-Model` gemeldet hat, sonst `null`.

`origin = null` heißt „Herkunft unbekannt“ — die Herkunft wird nie geraten. Kommentare von vor der
Einführung dieser Felder bleiben ohne Herkunft.

```json
{ "id": 502, "author": "Manne", "body": "Abschlussbericht …", "createdAt": "2026-10-12T16:40:00Z",
  "origin": "TOKEN", "tokenName": "kit-nacht", "agent": "claude-opus-5-5" }
```

Jeder **Verlaufseintrag** trägt dieselbe Herkunft (`origin`, `tokenName`, `agent`) und zusätzlich:

- `columnKey` — nur bei `MOVED`: der Spaltenschlüssel der Zielspalte wie in der Board-Übersicht
  (`BACKLOG`, `READY`, …), auch bei umbenannten Spalten. Er stammt aus dem gespeicherten Zielstatus
  oder dem Namen der Prozessspalte; lässt er sich so nicht bestimmen — eine Zielspalte ohne
  Schlüssel, ein älterer Eintrag mit eigenem Spaltennamen —, fehlt er (`null`). Es gibt **keinen
  Rückfall auf `BACKLOG`**.
- `actorName` — Anzeigename der auslösenden Person. Bei `origin = TOKEN` ist das der Besitzer des
  Tokens; welches Werkzeug es war, steht in `tokenName`.

```json
{ "type": "MOVED", "createdAt": "2026-10-12T16:39:28Z", "columnKey": "READY",
  "actorName": "Manne", "origin": "SESSION", "tokenName": null, "agent": null }
```

### Anhänge einer Karte lesen

Ein board-gebundenes Token listet die Anhänge einer Karte seines Boards auf und lädt sie herunter.
Eine eigene Erlaubnis braucht es dafür nicht, jedes gültige board-gebundene Token darf lesen.

**Liste:** `GET /api/kanban/items/{id}/attachments` liefert die Metadaten aller Anhänge der Karte,
ohne Inhalt — dieselben Angaben, die der angemeldete Mensch über `GET /api/cards/{cardId}/attachments`
bekommt:

```
curl -H "X-Kanban-Token: …" https://localhost/api/kanban/items/4711/attachments
```

```json
[
  { "id": 91, "cardId": 4711, "filename": "skizze.png", "contentType": "image/png",
    "size": 48213, "createdAt": "2026-10-13T09:12:00Z" }
]
```

- `id` — ID des Anhangs, für den Download;
- `cardId` — die Karte, an der er hängt;
- `filename` — der ursprüngliche Dateiname;
- `contentType` — die beim Hochladen erkannte Art der Datei;
- `size` — Größe in Byte;
- `createdAt` — Zeitpunkt des Hochladens.

**Download:** `GET /api/kanban/items/{id}/attachments/{attachmentId}` liefert den Inhalt Byte für
Byte wie hochgeladen. Die Antwort trägt immer `Content-Disposition: attachment` mit dem ursprünglichen
Dateinamen; `curl -OJ` speichert die Datei unter diesem Namen:

```
curl -OJ -H "X-Kanban-Token: …" https://localhost/api/kanban/items/4711/attachments/91
```

**Grenze:** Erreichbar sind nur Karten des gebundenen Boards. Archivierte Karten bleiben lesbar,
Karten im Papierkorb nicht (siehe [API-Tokens](rollen-und-rechte.md#api-tokens)).

**Antworten:**

- **404** „Anhang nicht gefunden“ — für eine unbekannte oder unerreichbare Karte (anderes Board,
  anderes Projekt, Papierkorb) ebenso wie für einen unbekannten, unerreichbaren oder gelöschten
  Anhang, bei Liste und Download gleich. Das Token erfährt nicht, ob der Anhang existiert.
- **401** — das Token ist widerrufen.
- **409** — das Token ist an kein Board gebunden.

Hochladen kann allein der Zugang der Desktop-App (siehe [Anhang hochladen](#anhang-hochladen));
jedes andere Token wird beim Hochladen mit **403** abgewiesen. Löschen bleibt dem angemeldeten
Menschen vorbehalten: Über ein Token, auch das der Desktop-App, wird es mit **405** abgewiesen, die
Anhänge bleiben unverändert. Das Lesen hinterlässt keinen Eintrag im Verlauf der Karte.

### Anhang hochladen

Mit dem **Zugang der Desktop-App** lässt sich eine Datei an eine Karte des gebundenen Boards hängen
(siehe [Zugang der Desktop-App](rollen-und-rechte.md#zugang-der-desktop-app)). Er lädt mit den
Rechten seines Inhabers hoch: Dessen Projekt-Rolle muss `ATTACHMENT_CREATE` umfassen. Jeder andere
Zugang wird abgewiesen, auch der des Kits und der der Prüfung.

**Hochladen:** `POST /api/kanban/items/{id}/attachments` nimmt die Datei als `multipart/form-data`
im Feld `file`. Der Dateiname kommt aus dem Feld; fehlt er oder ist er leer, heißt die Datei
`datei`. Nennt der Teil gar kein `filename`, gilt eine kleinere Grenze von 2 MB statt 10 MB:

```
curl -H "X-Kanban-Token: …" -F "file=@skizze.png" \
  https://localhost/api/kanban/items/4711/attachments
```

```json
{ "id": 92, "cardId": 4711, "filename": "skizze.png", "contentType": "image/png",
  "size": 48213, "createdAt": "2026-12-29T10:05:00Z" }
```

Die Antwort nennt dieselben Felder wie die Liste. Der Anhang steht danach im Leitstand an der Karte
wie ein im Browser hochgeladener. Jedes erfolgreiche Hochladen legt einen eigenen Anhang an, auch bei
derselben Datei; einen Eintrag im Verlauf hinterlässt es nicht. An eine archivierte Karte lässt sich
hochladen.

**Grenzen abfragen:** `GET /api/kanban/attachments/limits` nennt vorab, was beim Hochladen gilt —
die größte erlaubte Datei in Byte und die Höchstzahl der Anhänge je Karte:

```
curl -H "X-Kanban-Token: …" https://localhost/api/kanban/attachments/limits
```

```json
{ "maxBytes": 10485760, "maxPerCard": 20 }
```

Fragen darf jedes board-gebundene Token, ein Recht zum Hochladen braucht es dafür nicht. Genannt
werden die tatsächlich eingestellten Werte; ändert der Betreiber die Grenze, nennt die Abfrage die
neue (siehe [Betrieb](betrieb.md)).

**Antworten beim Hochladen:**

- **201** — der Anhang ist angelegt; der Rumpf nennt `id`, `cardId`, `filename`, `contentType`,
  `size` und `createdAt`.
- **400** — der Teil `file` fehlt in der Anfrage.
- **403** — das Token ist nicht der Zugang der Desktop-App, oder die Rolle seines Inhabers umfasst
  `ATTACHMENT_CREATE` nicht.
- **404** „Karte nicht gefunden“ — für eine unbekannte Karte ebenso wie für eine Karte eines
  anderen Boards, im Papierkorb oder dem Inhaber verborgen.
- **409** — das Token ist an kein Board gebunden, die Karte trägt schon die Höchstzahl an Anhängen,
  oder das Board des Projekts liegt in einem fremden System (`type` `fremdes-board`).
- **413** — die Datei ist größer als die Grenze (Vorgabe 10 MB, also 10.485.760 Byte; eine Datei
  mit genau dieser Größe wird angenommen).

Bei jeder Abweisung bleiben die Anhänge der Karte unverändert.

**Antworten der Abfrage:**

- **200** — die geltenden Grenzen.
- **404** — das Board des Projekts liegt in einem fremden System, dort gibt es kein Hochladen; die
  Antwort gleicht dem Status einer Tafel, die das Hochladen nicht kennt. Ebenso, wenn der Inhaber kein
  Mitglied des Projekts mehr ist.
- **409** — das Token ist an kein Board gebunden.

### Archivierte Karten: Nummer, Suche, Herkunftskette

Drei lesende Aufrufe erreichen auch archivierte Karten des gebundenen Boards — Karten im
Papierkorb und Karten anderer Boards nicht (siehe [API-Tokens](rollen-und-rechte.md#api-tokens)).
`GET /api/kanban/items` zeigt archivierte Karten weiterhin nicht.

**Einzelabruf nach Nummer** — `GET /api/kanban/items/by-number/{number}` liefert die Karte als
`item`, dazu `archived`, `createdAt`, `movedToDoneAt` und alle `comments`:

```
curl -sk https://localhost/api/kanban/items/by-number/1571 \
  -H "X-Kanban-Token: tk_…"
```

```json
{
  "item": { "id": 9123, "number": 1571, "title": "[Fachlich] Archivierte Karten lesbar", "column": "done", "labels": [], "derivedFrom": null },
  "archived": true,
  "createdAt": "2026-10-01T08:00:00Z",
  "movedToDoneAt": "2026-10-09T17:30:00Z",
  "comments": [
    { "id": 501, "author": "Manne", "body": "PO-Entscheidung …", "createdAt": "2026-10-02T09:00:00Z" }
  ]
}
```

**Suche** — `GET /api/kanban/search` mit den Parametern:

- `q` — Suchbegriff (höchstens 200 Zeichen) über Titel, Text und Kommentare, nicht über Anhänge;
- `kind` — Art der Karte, mehrfach angebbar: `FACHLICH`, `PLAN`, `IDEE`, `INTAKE`, `TASK`,
  `MENSCH`, `ARBEITSPAKET`, `VORHABEN`;
- `epic` — Nummer eines Vorhabens;
- `createdFrom`/`createdTo` — Zeitraum des Anlagedatums, halboffen (`createdFrom` eingeschlossen,
  `createdTo` ausgeschlossen);
- `cursor`/`limit` — Abruf in Teilen: `limit` Vorgabe 50, höchstens 200; den nächsten Teil holt man
  mit `cursor` gleich dem `nextCursor` der vorigen Antwort, bis `nextCursor` `null` ist.

Treffer kommen neueste zuerst (Nummer absteigend). Jeder Treffer trägt einen `excerpt`, dessen
`source` die Fundstelle nennt — `TITLE`, `BODY` oder `COMMENT` (dann mit `commentId`); ohne `q` ist
der Auszug der Anfang des Texts.

```
curl -sk -G https://localhost/api/kanban/search \
  -H "X-Kanban-Token: tk_…" \
  --data-urlencode "q=Archiv" \
  --data-urlencode "kind=FACHLICH" --data-urlencode "kind=PLAN" \
  --data-urlencode "createdFrom=2026-01-01T00:00:00Z" \
  --data-urlencode "limit=2"
```

```json
{
  "hits": [
    {
      "id": 9126, "number": 1574, "title": "[Plan] Archivierte Karten lesbar", "kind": "PLAN",
      "column": "done", "archived": true,
      "createdAt": "2026-10-03T10:00:00Z", "movedToDoneAt": "2026-10-09T17:30:00Z",
      "excerpt": { "text": "… lesender Zugang aufs Archiv …", "source": "BODY", "commentId": null }
    },
    {
      "id": 9123, "number": 1571, "title": "[Fachlich] Archivierte Karten lesbar", "kind": "FACHLICH",
      "column": "done", "archived": true,
      "createdAt": "2026-10-01T08:00:00Z", "movedToDoneAt": "2026-10-09T17:30:00Z",
      "excerpt": { "text": "… Archiv …", "source": "COMMENT", "commentId": 501 }
    }
  ],
  "nextCursor": "1571"
}
```

**Herkunftskette** — `GET /api/kanban/items/by-number/{number}/lineage` liefert die Karte als
`card`, ihre Vorfahren in `ancestors` (von der Karte aufwärts, `depth` 1, 2, …) und ihre Nachfahren
in `descendants` (als Baum in Präorder mit `depth`), archivierte Glieder eingeschlossen. Ein Glied,
das es nicht mehr gibt oder das im Papierkorb liegt, erscheint als Lücke mit `gap: true` — dann
sind nur `number` und `depth` gesetzt:

```
curl -sk https://localhost/api/kanban/items/by-number/1577/lineage \
  -H "X-Kanban-Token: tk_…"
```

```json
{
  "card": { "number": 1577, "title": "Archivierte Karte nach Nummer abrufen", "kind": "ARBEITSPAKET", "column": "in_review", "archived": false, "depth": 0, "gap": false },
  "ancestors": [
    { "number": 1574, "title": null, "kind": null, "column": null, "archived": false, "depth": 1, "gap": true },
    { "number": 1571, "title": "[Fachlich] Archivierte Karten lesbar", "kind": "FACHLICH", "column": "done", "archived": true, "depth": 2, "gap": false }
  ],
  "descendants": []
}
```

## 6. Labels setzen und entfernen

`GET /api/kanban/items` liefert je Item die zugeordneten Label-Namen (`"labels": ["kit:nightrun"]`).
Geschrieben wird **je Label einzeln** — alle übrigen Labels der Karte bleiben dabei unangetastet.
Genau daran hängt das Routing-Label `kit:nightrun`, über das der Nacht-Runner seine Ready-Issues
filtert.

Beide Endpunkte adressieren die Karte über ihre **interne Karten-ID** (das Feld `id` aus
`GET /api/kanban/items`) — nicht über die projektweite Anzeigenummer `#N`. Das ist dieselbe
Adressierung wie bei `/items/{id}/move` und `/items/{id}/comments`; `board.mjs` löst eine
übergebene Board-Nummer intern in diese ID auf.

Kommentare tragen in `GET /api/kanban/items/{id}/comments` zusätzlich ihr Feld `id` — dieselbe ID
wie in `GET /api/cards/{id}/comments`. Auch die Antwort auf einen neuen Kommentar
(`POST /api/kanban/items/{id}/comments`, 201) nennt sie als `{"id": …}`; eine Wiederholung mit
demselben `Idempotency-Key` nennt die ID des ursprünglichen Kommentars. Mit ihr ersetzt
`PATCH /api/kanban/items/{id}/comments/{commentId}` und `{"body": "…"}` den Text an Ort und Stelle
(Antwort 204), statt einen neuen Kommentar anzuhängen; so erneuert das Kit seinen Abschlussbericht
und den Kommentar `## Laufstand`. Ersetzen darf nur der Autor selbst (403 sonst); ein Kommentar
einer anderen Karte oder eine Karte außerhalb des gebundenen Boards antwortet mit 404, ein leerer
oder zu langer Text mit 400 — dieselbe Grenze wie beim Anlegen.

Für Arbeitspakete (Karten außer Vorhaben, deren Titel nicht mit `[Idee]`, `[Fachlich]`,
`[Plan]` oder `[Intake]` beginnt) trägt das Feld `column` in `GET /api/kanban/items` den Status der Karte und nicht
mehr den Spaltennamen — ein Paket in einer eigenen Spalte wie „Anstehend" erscheint so unter
seinem Status. Entsprechend setzt `PUT /api/kanban/items/{id}/move` bei Arbeitspaketen den Status,
statt die Karte zu verschieben; sie bleibt in ihrer Spalte liegen. Vorhaben und Dokumentarten
gruppiert und verschiebt die Schnittstelle wie bisher nach der Spalte.

```
# Label hinzufügen
curl -sk -X POST https://localhost/api/kanban/items/42/labels \
  -H "X-Kanban-Token: tk_…" \
  -H "Content-Type: application/json" \
  -d '{"name":"kit:nightrun"}'

# Label entfernen (Name im Query-Parameter, URL-kodiert)
curl -sk -X DELETE "https://localhost/api/kanban/items/42/labels?name=kit%3Anightrun" \
  -H "X-Kanban-Token: tk_…"
```

Beide antworten mit **`204 No Content`** — auch dann, wenn sich nichts geändert hat: Ein bereits
gesetztes Label erneut zu setzen und ein nicht gesetztes zu entfernen gelten als Erfolg, damit ein
abgebrochener Nachtlauf ohne Sonderbehandlung wiederholbar ist.

> **Der Labelname steht beim `DELETE` im Query-Parameter, nicht im Pfad**, und muss **URL-kodiert**
> werden. Grund: Ein Labelname darf jedes Zeichen tragen, auch `/` — ein Pfadsegment trüge das
> nicht, weil Spring/Tomcat kodierte Slashes per Default ablehnen. Der Parameter ist Pflicht.

> **Ein unbekannter Labelname wird mit `404` abgelehnt und *nicht* angelegt.** Labels sind
> boardweit definierte Objekte mit Farbe; ein Tippfehler in einem unbeaufsichtigten Lauf erzeugte
> sonst dauerhaft Label-Müll, den niemand bemerkt. Labels legt man in der Web-UI am Board an.
> Labelnamen sind nur **boardweit** eindeutig und werden nach dem Trimmen **case-sensitiv**
> verglichen — aufgelöst wird immer am Board der Karte.

Fehlercodes (jeder Fehler lässt Labels und Zuordnungen unverändert):

| Code | Bedeutung |
|---|---|
| `400` | Name fehlt, ist leer oder länger als 60 Zeichen — oder die ID gehört zu einem **Vorhaben** (Vorhaben haben keine Labels) |
| `401` | Token fehlt oder ist ungültig |
| `403` | Der Token-Nutzer hat kein `TICKET_UPDATE` im Projekt (ein VIEWER darf nicht labeln, ein MEMBER schon) |
| `404` | Karte unbekannt, Karte liegt auf einem **anderen** Board als dem gebundenen — oder das Board kennt kein Label dieses Namens |
| `409` | Gültiges, aber an kein Board gebundenes Token |

## 7. Nachtlauf-Ergebnis einliefern

`POST /api/kanban/night-runs` nimmt **einen** Lauf entgegen — ohne Sitzung, ohne Mensch. Damit
meldet eine Kette ihr Ergebnis selbst, statt dass am Morgen jemand ein Protokoll in den Browser
lädt.

Zwei Voraussetzungen, und beide müssen stimmen:

- Das Token ist **an ein Projekt gebunden**. Das Zielprojekt kommt aus dieser Bindung und nicht
  aus dem Aufruf — so kann eine Meldung nur dort landen, wofür das Token ausgestellt wurde. Ein
  ungebundenes Token wird mit `400` abgewiesen.
- Der **Besitzer des Tokens ist OWNER** in diesem Projekt. Ein Token darf nie mehr als der Mensch,
  dem es gehört; fehlt die Rolle, antwortet der Endpunkt `403`.

```
curl -sk -X POST https://localhost/api/kanban/night-runs \
  -H "X-Kanban-Token: tk_…" \
  -H "Content-Type: application/json" \
  -d '{
        "startedAt": "2026-09-16T22:31:00Z",
        "mode": "CHAIN",
        "durationMs": 4320000,
        "processedCount": 3,
        "skippedCount": 0,
        "unparsedCount": 0,
        "complete": false,
        "usage": {
          "costUsd": 8.032575,
          "inputTokens": 148,
          "outputTokens": 62411,
          "cachedInputTokens": 8883160
        },
        "items": [
          {
            "cardNumber": 917,
            "title": "Anteilsbalken je Vorgang",
            "state": "GREEN",
            "durationMs": 1122000,
            "commitHash": "9489421",
            "usage": { "costUsd": 0.94, "inputTokens": 412000 }
          }
        ]
      }'
```

Die Antwort nennt den fachlichen Schlüssel des Laufs und was mit ihm geschah:
`{"startedAt":"2026-09-16T22:31:00Z","outcome":"CREATED"}` — beim zweiten Mal `REPLACED`.

**Der gemeldete Stand ist vollständig.** Eine zweite Meldung desselben `startedAt` ersetzt die
erste; was sie nicht mehr führt, ist danach fort. Genau deshalb kann eine Kette unterwegs melden:
`"complete": false`, solange sie läuft, und am Ende dieselbe Meldung mit `"complete": true`. Bricht
sie vorher ab, steht der letzte gemeldete Stand am Board und ist dort als unvollständig zu sehen —
statt dass die ganze Nacht fehlt.

**Die Verbrauchszahlen werden gemeldet, nicht gerechnet.** `usage` am Lauf darf größer sein als die
Summe über die `usage` der Arbeitspakete: Die Differenz ist der Verbrauch, der zu keinem Paket
gehört — Vorflug, übergreifendes Review, Aufräumen. Der Server normalisiert sie nicht weg.

Fehlende Angaben in `usage` heißen **„nicht gemessen"** und nie Null; ein Feld, das nichts trägt,
lässt man weg.

### Festgefahrenes Paket melden

Fährt sich ein Arbeitspaket an derselben Prüfung immer wieder auf dieselbe Weise fest, beendet das
Kit es früh statt erst an der Zeitgrenze der Sitzung. Diesen Ausgang meldet es als Paket mit
`"state": "RED"` und `"errorClass": "STUCK"`, dazu das Objekt `stuck` mit den Angaben der Bremse:

```json
{
  "cardNumber": 1554,
  "title": "Doku: festgefahrene Pakete melden",
  "state": "RED",
  "errorClass": "STUCK",
  "durationMs": 1260000,
  "stuck": {
    "check": "mvn verify",
    "error": "OpenApiIT: Vertrag weicht vom Schnappschuss ab",
    "attempts": 3,
    "sessionLimitMs": 3600000,
    "sessionId": "a1b2c3d4"
  }
}
```

Die Regeln dazu:

- **`stuck` gilt nur bei `STUCK`.** Steht das Objekt an einem Paket mit anderer Fehlerklasse, wird
  es stillschweigend verworfen — keine Ablehnung, der Lauf kommt trotzdem an.
- **`STUCK` gehört zu `RED`.** Das Kit meldet ein festgefahrenes Paket immer rot. Der Server prüft
  die Verbindung von Zustand und Fehlerklasse nicht, er setzt sie voraus.
- **Jede Angabe in `stuck` darf fehlen.** Der Leitstand zeigt an ihrer Stelle „nicht gemeldet“.
  Grenzen: `check` höchstens 300 Zeichen, `error` höchstens 1000, `sessionId` höchstens 100,
  `attempts` mindestens 1, `sessionLimitMs` mindestens 0. Eine Verletzung lehnt den Lauf mit `400`
  ab.
- **Die gesparte Zeit wird gerechnet, nicht gemeldet:** `max(0, sessionLimitMs − durationMs)`, die
  Zeitgrenze der Sitzung abzüglich der Laufzeit bis zum Abbruch, nie unter 0. Fehlt einer der beiden
  Werte, ist es eine Bremsung **ohne Zeitwert**.
- **Je Sitzung zählt die Ersparnis einmal.** Pakete mit gleichem `nightRunId` und gleicher
  `sessionId` bilden eine Sitzung; von ihnen zählt die kleinste gesparte Zeit. Ohne `sessionId` ist
  jedes Paket seine eigene Sitzung. Die Zahl der Bremsungen zählt dagegen jedes Paket.
- **Gezählt wird über die aufbewahrten Läufe** — wie jede Zahl im Verbrauch, auch unter „Gesamt“.
  Die Pakete eines verdrängten Laufs zählen nicht mehr mit.

**Ältere Meldungen gelten unverändert.** Ein Paket ohne `stuck` und ohne `STUCK` — etwa aus einer
älteren Kit-Kopie, die ein festgefahrenes Paket noch als „Prüfungen rot“ mit Prüfung und Fehler im
Auszug meldet — wird angenommen wie bisher und bleibt so lesbar.

**In der Ergebnisdatei** (Rückfallweg „Protokoll einlesen“) heißt derselbe Ausgang
`einheit.ausgang = "festgefahren"`, mit dem Block `einheit.festgefahren`. Er ist additiv in
`schemaFassung: 1`, eine neue Fassung gibt es dafür nicht:

```json
{
  "ausgang": "festgefahren",
  "grund": "mvn verify: OpenApiIT: Vertrag weicht vom Schnappschuss ab",
  "festgefahren": {
    "pruefung": "mvn verify",
    "fehler": "OpenApiIT: Vertrag weicht vom Schnappschuss ab",
    "versuche": 3,
    "zeitgrenzeMs": 3600000,
    "sitzung": "a1b2c3d4"
  }
}
```

Der Leitstand deutet ihn als `RED` mit `STUCK` und nimmt den Auszug aus `grund`; die Namen im Block
entsprechen `check`, `error`, `attempts`, `sessionLimitMs` und `sessionId`. Zulässig ist der Ausgang
in Umsetzung, Nachtplanung und Kette, **im Prüf-Lauf nicht** — dort gibt es keine
Umsetzungssitzung, die sich festfahren kann.

### Gleichzeitige Umsetzung melden

Setzt das Kit mehrere Pakete einer Nacht gleichzeitig um (mehr als ein Platz), meldet es an
**jedem** Paket drei Angaben, flach neben den übrigen Feldern:

```json
{
  "cardNumber": 4713,
  "title": "Export als CSV",
  "state": "GREEN",
  "durationMs": 1980000,
  "commitHash": "b2ae30f6",
  "concurrent": true,
  "checkWaitMs": 420000,
  "deferredAtMerge": false
}
```

- **`concurrent`** — `true`, wenn das Paket gleichzeitig mit mindestens einem anderen lief.
- **`checkWaitMs`** — wie lange das Paket auf einen freien Platz für seinen vollen Prüflauf
  wartete, in Millisekunden. Die gemeldete Paketdauer `durationMs` enthält diese Wartezeit. Das
  Feld fehlt, wenn das Kit die Wartezeit nicht gemessen hat; eine gemeldete `0` ist ein Wert.
- **`deferredAtMerge`** — `true`, wenn die Übernahme des Pakets in den gemeinsamen Stand
  zurückgestellt wurde.

Die Regeln dazu:

- **Je Paket erkannt.** Ein Paket, dessen Einheit `gleichzeitig` als Wahrheitswert führt, trägt die
  drei Felder, gleich wie viele Plätze der Lauf hatte — auch ein Lauf mit einem Platz, den das Kit
  in eigenen Arbeitskopien umsetzt. Eine Nacht mit mehr als einem Platz trägt sie an jedem Paket:
  Ein übergangenes Paket trägt die Felder trotzdem, mit `false` bei beiden Wahrheitswerten. Eine
  Nacht, deren Einheiten kein `gleichzeitig` führen, meldet keines der drei Felder, und der
  Leitstand zeigt bei ihren Paketen nichts davon (Issue #2255).
- **Ein kaputter Wert kostet die Meldung nicht.** `concurrent` und `deferredAtMerge` gelten nur als
  JSON-Wahrheitswert — auch der Text `"true"` nicht —, `checkWaitMs` nur als ganze Zahl ab 0.
  Alles andere, auch ein ausdrückliches `null`, nimmt der Leitstand an und zeigt „nicht gemeldet“;
  das Feld zählt trotzdem als geführt. Ein Paket, das wenigstens eines der drei Felder führt, zeigt
  alle drei.
- **Ältere Meldungen gelten unverändert.** Eine Meldung ohne die drei Felder wird angenommen wie
  bisher; Pakete, die vor dieser Erweiterung gespeichert wurden, zeigen nichts davon.

**In der Ergebnisdatei** (Rückfallweg „Protokoll einlesen“) tragen die Angaben die inneren Namen
des Kits: Die Zahl der Plätze steht am Lauf als `concurrentPackages`, an der Einheit stehen
`gleichzeitig` (Wahrheitswert, wird `concurrent`), `pruefWartezeitMs` (wird `checkWaitMs`) und
`zusammenfuehrung` — ein Text, aus dem allein der Wert `zurueckgestellt` ein wahres
`deferredAtMerge` macht. Die Datei führt die Angaben nur an Einheiten, die durch die gleichzeitige
Umsetzung liefen. Damit dieselbe Nacht auf beiden Wegen gleich aussieht, füllt der Handweg bei
`concurrentPackages > 1` jede Einheit ohne eigene Angabe so auf, wie die Meldung sie trüge:
`concurrent` und `deferredAtMerge` als `false`, `checkWaitMs` fehlt.

### Vorgänge je Paket melden

Damit der Leitstand die Modelle je Stufe vergleichen kann, meldet das Kit an jedem Paket die Liste
`attempts`: ein Eintrag je Vorgang, in der Reihenfolge der Ausführung. Ein Vorgang ist ein einzelner
Versuch an einer Karte in einer Stufe; in der Prüfung ist jeder Prüfer ein eigener Eintrag, und eine
Wiederholung steht als weiterer Eintrag da.

```json
{
  "cardNumber": 1945,
  "title": "Laufmeldung nimmt Vorgänge je Item an",
  "state": "GREEN",
  "attempts": [
    {
      "stage": "PLAN",
      "cardNumber": 1904,
      "model": "claude-opus-5-5",
      "effort": "high",
      "succeeded": true,
      "usage": { "costUsd": 1.25, "modelDurationMs": 420000 },
      "writtenCards": [1905]
    },
    {
      "stage": "REVIEW",
      "cardNumber": 1905,
      "model": "gpt-astra",
      "succeeded": true
    },
    {
      "stage": "UMSETZUNG",
      "cardNumber": 1945,
      "model": "claude-opus-5-5",
      "effort": "medium",
      "succeeded": true,
      "usage": { "costUsd": 2.10, "modelDurationMs": 980000 }
    }
  ]
}
```

- **`stage`** (Pflicht) — `PLAN`, `REVIEW`, `PAKETE`, `ABDECKUNG` oder `UMSETZUNG`; angenommen werden
  auch `PACKAGES`, `COVERAGE` und `IMPLEMENTATION`, in beliebiger Schreibweise.
- **`cardNumber`** (Pflicht) — die Karte, an der der Vorgang arbeitete; sie darf von der Karte des
  Pakets abweichen.
- **`model`** — das Modell, wie der Runner es führt, höchstens 100 Zeichen.
- **`effort`** — die Denktiefe, wie gemeldet, höchstens 20 Zeichen.
- **`succeeded`** (Pflicht) — `true`, wenn der Vorgang gelungen ist.
- **`usage`** — Verbrauch des Vorgangs, dieselben Felder wie `usage` am Paket.
- **`writtenCards`** — die Karten der Dokumente, die der Vorgang angelegt oder neu geschrieben hat,
  etwa der Plan aus der Stufe `PLAN`; höchstens 50.

Die Regeln dazu:

- **Alles außer den drei Pflichtfeldern darf fehlen.** Ein Vorgang ohne `model` wird angenommen,
  zählt im Modellvergleich aber nicht mit.
- **Eine unbekannte Stufe ist ein Vertragsbruch.** Sie lehnt den Lauf mit `400` ab, wie ein
  unbekannter Name in `stages`; ebenso ein fehlendes Pflichtfeld, mehr als 50 Einträge je Paket oder
  eine überschrittene Länge.
- **Ältere Meldungen gelten unverändert.** Ein Paket ohne `attempts` wird angenommen wie bisher und
  trägt keinen gemeldeten Vorgang.

Der Einlieferungsweg der von Hand eingelesenen Ergebnisdatei
(`POST /api/projects/{projectId}/night-runs`) nimmt `attempts` am Paket in derselben Form an.

In der Ergebnisdatei selbst stehen die Vorgänge je Einheit als Liste `vorgaenge` mit deutschen
Namen; das Einlesen im Leitstand bildet sie feldgleich auf `attempts` ab:

| Ergebnisdatei (`vorgaenge[]`) | Einlieferung (`attempts[]`) |
|---|---|
| `stufe` | `stage` (in Großschreibung) |
| `karte` | `cardNumber` |
| `modell` | `model` |
| `denktiefe` | `effort` |
| `gelungen` | `succeeded` |
| `verbrauch` (`costUsd`, `inputTokens`, `outputTokens`, `cachedInputTokens`, `turns`) | `usage` mit denselben Feldern |
| `kennzahlen.apiDauerMs` | `usage.modelDurationMs` |
| `dokumente` | `writtenCards` |

Ein Eintrag ohne `stufe`, `karte` oder `gelungen` wird beim Einlesen übergangen; eine fehlende
optionale Angabe entfällt als Schlüssel. Trägt eine Einheit keine `vorgaenge`, geht das Paket ohne
`attempts` hinaus, mit demselben Rumpf wie zuvor.

## 8. Auslieferungen melden

Die eigene Auslieferung von kanban-kit (`.github/workflows/deploy.yml`) meldet jeden Versuch an das
kanban-kit-Board; daraus entsteht im Leitstand die
[Platte „Auslieferung“](nutzung.md#platte-auslieferung). Dafür braucht der Auslieferungslauf ein
eigenes **board-gebundenes Token** des kanban-kit-Boards:

1. Wie in Abschnitt 1 ein Token für das kanban-kit-Board
   erzeugen, etwa mit dem Namen `deploy`. Der Ersteller braucht im Projekt das Recht `TICKET_CREATE`
   und muss es behalten: Das Board prüft es bei jeder Meldung (VIEWER → `403`, nicht mehr Mitglied →
   `404`, ungebundenes Token → `409`; siehe [API-Tokens](rollen-und-rechte.md#api-tokens)).
2. Das Token im GitHub-Repo unter *Settings → Secrets and variables → Actions* als Repo-Secret
   **`KANBAN_DEPLOY_TOKEN`** hinterlegen. Der Meldeschritt des Workflows liest es zusammen mit der
   Board-Adresse `KANBAN_URL=https://kanban.mwolff.org` aus seinem `env:`.
3. Den Runner einrichten: Das Melde-Kommando des Kits muss auf dem Server liegen, weil der Workflow
   ohne Checkout arbeitet. Wie das geht, steht in [`deployment-hostinger.md`](deployment-hostinger.md)
   unter „Einmalige Einrichtung (Server + GitHub)“.

Fehlt das Secret oder scheitert die Meldung, endet nur der Meldeschritt rot; die Auslieferung selbst
bleibt davon unberührt, und der Versuch fehlt auf der Platte.
