# Rollen & Rechte

kanban-kit hat **zwei** Rollen-Ebenen. Sie werden oft verwechselt — deshalb zuerst die Abgrenzung:

| Ebene | Werte | Gültigkeit | Wo sichtbar |
|------|-------|------------|-------------|
| **Plattform-Rolle** | `USER`, `ADMIN` | instanzweit (ganzes System) | „Admin"-Bereich / Seitenleiste |
| **Projekt-Rolle** | `OWNER`, `ADMIN`, `MEMBER`, `CUSTOMER`, `VIEWER` | pro Projekt (Mitgliedschaft) | Mitglieder-Seite eines Projekts |

Ein Nutzer kann also plattformweit **USER** sein und in *seinem* Projekt trotzdem **OWNER** — beides ist
unabhängig. Die Mitglieder-Seite zeigt ausschließlich die **Projekt-Rolle**.

## Projekt-Rollen: Rechte-Matrix

Die Rechte sind granular als **CRUD-Matrix pro Ressource** modelliert (je Ressource und Operation ein
Recht). Der Schlüssel in der zweiten Spalte ist der technische Name des Rechts — er taucht so in der
`/roles`-Ansicht der App auf. Für die fünf eingebauten Rollen sind die Rechte fest gesetzt.

**Jede Zeile der Tabelle trägt einen Schlüssel** (Issue #1165). Das ist keine Formalie: Die
`/roles`-Ansicht rendert ausschließlich, was `GET /api/roles/matrix` liefert, und dort steht nur, was
einen Schlüssel hat. Eine Zeile ohne Schlüssel wäre ein Recht, das die App nie zeigt — ein Test hält
die Regel (siehe [Woher die Matrix kommt](#woher-die-matrix-kommt)). Was an keiner Projekt-Rolle
hängt, gehört deshalb nicht in die Tabelle, sondern unter [Sonderregeln](#sonderregeln) bzw.
[Plattform-Rollen](#plattform-rollen).

| Recht | Schlüssel | VIEWER | CUSTOMER | MEMBER | ADMIN | OWNER |
|-------|-----------|:------:|:--------:|:------:|:-----:|:-----:|
| Boards und Spalten lesen | `BOARD_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Board anlegen | `BOARD_CREATE` | – | – | – | ✓ | ✓ |
| Board umbenennen, Spalten und Board-Labels verwalten | `BOARD_UPDATE` | – | – | – | ✓ | ✓ |
| Board archivieren / löschen, Karte endgültig löschen | `BOARD_DELETE` | – | – | – | ✓ | ✓ |
| Vorhaben lesen | `EPIC_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Vorhaben anlegen | `EPIC_CREATE` | – | ✓ | ✓ | ✓ | ✓ |
| Vorhaben bearbeiten | `EPIC_UPDATE` | – | ✓ | ✓ | ✓ | ✓ |
| Vorhaben archivieren / in den Papierkorb legen | `EPIC_DELETE` | – | ✓ | ✓ | ✓ | ✓ |
| Karten lesen (inkl. Dashboard, Papierkorb) | `TICKET_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Karte anlegen, Spezifikation einlesen | `TICKET_CREATE` | – | ✓ | ✓ | ✓ | ✓ |
| Karte bearbeiten (Titel, Text, Zuständige, Fälligkeit, Labels) | `TICKET_UPDATE` | – | ✓ | ✓ | ✓ | ✓ |
| Nacht-Kette an der Stufenleiste: Ziel und Prüferzahl wählen, Kette starten, Start zurücknehmen | `TICKET_UPDATE` | – | ✓ | ✓ | ✓ | ✓ |
| Kettenstand an der Stufenleiste einer Karte lesen | `TICKET_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Karte archivieren, in den Papierkorb legen, wiederherstellen | `TICKET_DELETE` | – | ✓ | ✓ | ✓ | ✓ |
| **Störungen beim Anbieter sehen** — Reparaturkarten und Kartenprüfungen, deren Ergebnis nicht grün ist | `REPAIR_READ` | ✓ | – | ✓ | ✓ | ✓ |
| Karte verschieben — Spalte, **anderes Board desselben Projekts**; Spalte nach Kartennummer sortieren; Status eines Arbeitspakets setzen (`PUT /api/cards/{cardId}/status`) | `CARD_MOVE` | – | ✓ | ✓ | ✓ | ✓ |
| **Karte in ein anderes Projekt verschieben** — OWNER in **beiden** Projekten | `CARD_MOVE_PROJECT` | – | – | – | – | ✓ |
| Kommentare lesen | `COMMENT_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Kommentar schreiben | `COMMENT_CREATE` | – | ✓ | ✓ | ✓ | ✓ |
| Kommentar bearbeiten *(nur eigenen)* | `COMMENT_UPDATE` | – | ✓ | ✓ | ✓ | ✓ |
| Kommentar löschen *(Moderation)* | `COMMENT_DELETE` | – | – | – | ✓ | ✓ |
| Anhänge lesen / herunterladen | `ATTACHMENT_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Anhang hochladen | `ATTACHMENT_CREATE` | – | ✓ | ✓ | ✓ | ✓ |
| Anhang löschen | `ATTACHMENT_DELETE` | – | ✓ | ✓ | ✓ | ✓ |
| Mitglied einladen | `MEMBER_INVITE` | – | – | – | ✓ | ✓ |
| Mitglied entfernen, Rolle oder Anzeigename ändern | `MEMBER_REMOVE` | – | – | – | ✓ | ✓ |
| Projekt umbenennen, Karten-Startnummer setzen | `PROJECT_EDIT` | – | – | – | – | ✓ |
| Eigentümerschaft übertragen | `PROJECT_OWNER_TRANSFER` | – | – | – | – | ✓ |
| **Auswertung der Läufe lesen** — Plattform-Admin auch ohne OWNER, aber nur bei Teilnahme am Plattform-Leitstand | `NIGHT_RUN_READ` | – | – | – | – | ✓ |
| Übersicht „Heute Nacht“ und Morgenkachel „Veröffentlichung vorbereitet“ auf der Runner-Seite sehen — dieselbe Regel wie die Auswertung der Läufe | `NIGHT_RUN_READ` | – | – | – | – | ✓ |
| Bereich „Runner jetzt“ auf der Runner-Seite sehen — dieselbe Regel wie die Auswertung der Läufe | `NIGHT_RUN_READ` | – | – | – | – | ✓ |
| Platte „Auslieferung“ im Board-Leitstand lesen (`GET /api/boards/{boardId}/dashboard/delivery`, `requireMembership`) — geprüft wird die Projektmitgliedschaft wie beim übrigen Leitstand, also jede Rolle, die das Board lesen darf; zeigt die Daten des ganzen Projekts | `BOARD_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Jüngste Vorschau und Veröffentlichung eines Projekts mit Adresse lesen (`GET /api/projects/{projectId}/auslieferung/zuletzt`, `requireMembership`) — geprüft wird die Projektmitgliedschaft wie bei der Platte „Auslieferung“ | `BOARD_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Ort und Stand eines Boards in GitLab lesen (`GET /api/projects/{id}/fremdboard/stand`, `requireMembership`) — geprüft wird die Projektmitgliedschaft | `BOARD_READ` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Abschnitt „Wartegrund“ im Kartendialog eines Pakets in Ready sehen — dieselbe Regel wie die Auswertung der Läufe | `NIGHT_RUN_READ` | – | – | – | – | ✓ |
| Läufe in der [mobilen Oberfläche](nutzung.md#unterwegs) unter `/mobil/laeufe` sehen (`GET /api/mobil/laeufe`, `GET /api/mobil/laeufe/{laufId}`) — die mobile Sicht folgt genau dem Recht, Läufe im Leitstand zu sehen: Wer sie dort nicht sieht, sieht sie auch mobil nicht, und ein solcher Lauf antwortet mit 404 wie ein unbekannter | `NIGHT_RUN_READ` | – | – | – | – | ✓ |
| **Protokoll eines Laufs hineingeben** — der Plattform-Admin immer | `NIGHT_RUN_SUBMIT` | – | – | – | – | ✓ |

Dieselbe Übersicht ist in der App unter **`/roles`** erreichbar (Link „Rollen & Rechte" auf der
Mitglieder-Seite).

### Sonderregeln

Einige Aktionen folgen nicht allein dem Recht aus der Tabelle:

- **Karte auf ein anderes Board verschieben:** Innerhalb *desselben* Projekts genügt `CARD_MOVE`, also
  ab MEMBER. Der Weg in ein *anderes* Projekt trägt `CARD_MOVE_PROJECT` und verlangt die Rolle **OWNER
  in beiden** Projekten — im Quell- **und** im Zielprojekt. Das Recht steht in der Matrix, die
  Bedingung „in beiden" ist die Zusatzbedingung dazu und kein zweites Recht. Grund: Projektgrenzen sind
  die Vertraulichkeitsgrenze; die Karte bekommt dabei eine neue projektweite Nummer, Abhängigkeiten und
  Zuständige entfallen.
- **Teilnahme am Plattform-Leitstand schalten:** kein Recht der Matrix, sondern die **echte
  Projekt-Rolle** `OWNER` oder `ADMIN` — und bewusst **nicht** der Plattform-Admin, obwohl der sonst
  jede Prüfung passiert. Die Teilnahme ist die Einwilligung des Projekts in die Einsicht durch den
  Betreiber, und wer sie einholt, erteilt sie sich nicht selbst. Genau deshalb hat sie keinen
  Schlüssel: Ein Häkchen in einer Rollenspalte müsste für den Plattform-Admin anders gelten als für
  alle anderen.
- **Monatsbudget festlegen, ändern oder entfernen:** nur die **echte Projekt-Rolle** `OWNER` —
  kein Durchgriff des Plattform-Admins. Das Budget ist eine Ausgabeentscheidung des Projekts.
  **Sehen** (Betrag, Stand, Warnungen, Hochrechnung) darf, wer den Verbrauch des Projekts sieht,
  siehe [Monatsbudget](nutzung.md#monatsbudget).
- **Projektschalter der [Mail-Benachrichtigungen](nutzung.md#mail-benachrichtigungen) bedienen:** kein
  Recht der Matrix, sondern die **echte Projekt-Rolle** `OWNER` oder `ADMIN` — kein Durchgriff des
  Plattform-Admins. Den Personenschalter und die Ruhezeit stellt jede Person nur für sich selbst ein.
- **Wer welche Mail bekommt:** Die Empfängerauswahl erweitert keine Leserechte. Mails zu Läufen und
  die Übersicht nach einem Lauf gehen nur an Personen, die Läufe sehen dürfen (`NIGHT_RUN_READ`, heute
  Owner und bei Teilnahme am Plattform-Leitstand der Plattform-Admin). Mails zu einer Karte gehen an
  Personen, die die Karte sehen dürfen (`TICKET_READ`). Geprüft wird **zum Versandzeitpunkt**, auch
  nach einer Ruhezeit; wer das Recht bis dahin verloren hat, bekommt die Mail nicht.
- **Karte endgültig löschen** (aus dem Papierkorb) hängt bewusst an `BOARD_DELETE`, ist also erst ab
  ADMIN erlaubt — anders als das Legen in den Papierkorb (`TICKET_DELETE`, ab MEMBER). Wiederherstellen
  darf, wer löschen darf: so kann ein MEMBER einen eigenen Fehlgriff selbst korrigieren.
- **Kommentar bearbeiten:** `COMMENT_UPDATE` reicht nicht allein — bearbeiten darf **nur der Autor**.
  Auch ADMIN und OWNER können fremde Kommentare nicht ändern, nur löschen.
- **Wessen Antwort das Kit auswertet:** Das claude-workflow-kit wertet eine Antwort an einer Karte nur
  aus, wenn ihr Verfasser entscheiden darf. Das Board gibt dafür an jedem Kommentar das Feld
  `verfasserBerechtigt` mit. Es ist wahr, wenn die Person den Text angemeldet im Browser geschrieben
  hat und dabei mit ihrer eigenen Rolle Kunde, Admin oder Owner des Projekts war; ein Plattform-Admin
  ohne Projektrolle zählt nicht. Nach einer Änderung gilt der Wert der Person, die zuletzt geändert
  hat; verliert sie später ihre Rolle, bleibt er stehen. Kommentare über einen Zugang tragen „falsch“,
  auch die aus der Desktop-App: Die erkennt das Kit an der Art des Zugangs. Die Antwort eines
  gewöhnlichen Mitglieds erscheint auf der Tafel als beantwortet, das Kit wertet sie aber nicht aus.
- **Lesen** wird serverseitig über die **Mitgliedschaft** im Projekt geprüft, nicht über das jeweilige
  `*_READ`-Recht. Das Ergebnis ist dasselbe, weil alle Rollen sämtliche Leserechte haben; die
  Lese-Rechte in der Matrix beschreiben die Absicht und sind für konfigurierbare Rollen (siehe unten)
  vorgesehen. Einzige Ausnahme ist `REPAIR_READ`, das der Kunde nicht hat, siehe
  [Rollen im Detail](#rollen-im-detail).
- **Board-gebundene API-Tokens** siehe [API-Tokens](#api-tokens).

### Rollen im Detail

- **VIEWER:** darf ausschließlich lesen — Boards, Spalten, Vorhaben, Karten, Kommentare, Anhänge.
- **CUSTOMER (Kunde):** die Rolle für Kunden eines Anbieters, der seine KI im Rechenzentrum für ihn
  arbeiten lässt. Ein Kunde hat die Rechte eines MEMBER — Ideen und Karten einstellen, kommentieren,
  Anhänge anhängen, Rückfragen beantworten und Freigaben geben —, aber er **sieht keine Störungen beim
  Anbieter** (`REPAIR_READ`): Reparaturkarten und Kartenprüfungen, deren Ergebnis nicht grün ist,
  bleiben ihm verborgen. Wie Admin und Owner hält er einen **eigenen Zugang der Desktop-App**.
  Mitglieder verwalten und Einstellungen des Projekts ändern kann er nicht. Vergeben und ändern
  dürfen die Rolle Owner und Admin des Projekts.
- **MEMBER:** zusätzlich Karten und Vorhaben anlegen, bearbeiten, verschieben und in den Papierkorb legen,
  Kommentare schreiben (und eigene bearbeiten) sowie Anhänge hochladen und löschen.
- **ADMIN:** zusätzlich Boards, Spalten und Board-Labels verwalten, Karten endgültig löschen,
  Kommentare löschen (Moderation) und Mitglieder einladen/entfernen.
- **OWNER:** alle Projekt-Rechte, dazu Projekt umbenennen, Karten projektübergreifend verschieben,
  die Eigentümerschaft an ein anderes Mitglied übertragen (dabei wird der bisherige Owner zum ADMIN)
  und die [Auswertung der Läufe](nutzung.md#nachtlauf) lesen sowie Protokolle hineingeben. Das alles
  kann bewusst **nur** der Owner, nicht der Projekt-Admin.

  Neben dem Owner passiert allerdings auch der **Plattform-Admin** diese Prüfung — als Super-User
  hat er auf alle Projekte Vollzugriff, siehe [Plattform-Rollen](#plattform-rollen). „Nur der Owner"
  grenzt also gegen die *Projekt*-Rollen ab, nicht gegen die Plattform-Ebene. Bei den Läufen gilt das
  nur eingeschränkt: Der Plattform-Admin liest die Auswertung der Läufe, die Anläufe und den
  Verbrauch eines Projekts ohne eigene Mitgliedschaft **nur, wenn das Projekt am
  Plattform-Leitstand teilnimmt**. Das Protokoll-Hineingeben (Ingest) bleibt davon unberührt.

## Plattform-Rollen

- **USER** — sieht und bearbeitet nur eigene Projekte bzw. Projekte, in denen er Mitglied ist.
- **ADMIN** — **Super-User**: Vollzugriff auf **alle** Projekte (unabhängig von der Mitgliedschaft) und
  **Nutzerverwaltung**.

### Nur mit der Plattform-Rolle ADMIN

Sechs Dinge gewährt **keine** Projekt-Rolle — auch OWNER nicht. Sie stehen deshalb hier und nicht als
Zeile der [Rechte-Matrix](#projekt-rollen-rechte-matrix) oben; eine Zeile, die in jeder Rollenspalte
leer bliebe, sähe aus wie ein vergessenes Häkchen und lüde dazu ein, es einer Rolle zu geben.

- **Plattform-Leitstand ansehen** — die Übersicht über die Läufe aller teilnehmenden Projekte, siehe
  [Plattform-Leitstand](nutzung.md#plattform-leitstand).
- **Projekt anlegen und löschen** — siehe den Absatz darunter.
- **API-Aufrufe aus der Übersicht ausprobieren** — nur der Plattform-Admin; der Aufruf läuft mit den
  Rechten der Sitzung bzw. des angegebenen Projekt-Tokens, und der Server prüft das Kennzeichen
  `X-Api-Ausprobieren`. Siehe [API-Übersicht](nutzung.md#api-ubersicht).
- **Standard-Labels für alle Boards anlegen** — nur der Plattform-Admin, über die Seite
  Administration; legt den festen Label-Satz auf allen nicht archivierten Boards aller Projekte an und
  überspringt vorhandene oder gibt ihnen auf Wunsch ihre Standardfarbe. Siehe
  [Standard-Labels](nutzung.md#standard-labels).
- **Sprache der Installation ändern** — nur der Plattform-Admin; die Einstellung gilt für alle
  Nutzer und auch für die Seiten vor der Anmeldung. Lesen darf sie jeder, auch ohne Anmeldung.
- **Ansicht als …** — nur der Plattform-Admin sieht die App nur lesend so, wie ein anderes Konto sie
  sähe; nicht als das eigene Konto und nicht als ein anderer Plattform-Admin, wohl aber als gesperrtes
  oder noch nicht freigegebenes Konto. Der Server sperrt jede Änderung, auch außerhalb der Oberfläche,
  und das Ausprobieren in der API-Übersicht ganz. Gezeigt wird nie mehr, als der Admin selbst sehen
  darf: Laufdaten eines nicht teilnehmenden Projekts bleiben verborgen, solange er dort keine eigene
  Projektrolle hat. Profil, persönliche API-Tokens und persönliche Einstellungen des Kontos bleiben
  außen vor. Die Ansicht gilt nur für die Anmeldung, aus der sie gestartet wurde; andere Anmeldungen
  und die API-Tokens des Admins bleiben unberührt. Kein neues Recht der Matrix — siehe
  [Ansicht als …](nutzung.md#ansicht-als).

**Projekte legt ausschließlich der Plattform-Admin an und löscht sie auch nur er.** Beim Anlegen
bestimmt er den **Owner** per E-Mail; dadurch wird er selbst nicht Mitglied, hat als Plattform-Admin
aber ohnehin Vollzugriff. Beim Löschen gibt es eine Sicherheitsabfrage — Boards, Vorhaben und Karten des
Projekts werden mitgelöscht (Kaskade). Dasselbe gilt beim Löschen eines Boards für dessen Vorhaben und
Karten.

## Admin-Bereich (`/admin`)

Nur für Plattform-Admins sichtbar (Eintrag „Admin" in der Seitenleiste):

- **Nutzerliste** (E-Mail, Name, verifiziert, Rolle, Status).
- **Plattform-Rolle umschalten** (USER ↔ ADMIN).
- **Konto sperren / entsperren:** über den Button „Sperren" bzw. „Entsperren" (Status-Chip „Aktiv" /
  „Gesperrt"). Ein gesperrtes Konto kann sich nicht mehr anmelden („Konto gesperrt") und wird auch aus
  bestehenden Sitzungen abgewiesen — das gilt für die Web-Anmeldung **und** für API-/Ingest-Tokens.
- **Schutz:** der letzte **nicht gesperrte** Plattform-Administrator kann weder herabgestuft noch
  gesperrt werden (kein Aussperren). Konten mit Administrator-Rolle zählen dabei **nicht** mit,
  solange sie gesperrt sind — ein gesperrter Admin hält die Plattform also nicht offen. Daneben gilt
  unverändert: man kann sich **nicht selbst** sperren. Analog kann der letzte OWNER eines Projekts
  weder degradiert noch entfernt werden.
- **Ansicht als …:** Der Knopf in einer Zeile der Nutzerliste startet die nur lesende Ansicht als
  dieses Konto und öffnet dessen Startseite. Ein fester Balken „Du siehst die App als XY. Nur lesend."
  steht auf jeder Seite; „Beenden" darin oder spätestens 30 Minuten beenden sie. Jeder Start und jedes
  Ende steht als Eintrag bei der Zeile des Zielkontos (Admin, Zeit, Grund des Endes); das Zielkonto
  sieht die Einträge im eigenen Profil.

Den ersten Admin richtet man über den Bootstrap-Token oder direkt in der DB ein — siehe
[Betrieb → Den ersten Admin einrichten](betrieb.md#den-ersten-admin-einrichten).

> **Nicht zu verwechseln:** Der Sidebar-Eintrag **„Administration"** (`/administration`) ist für
> **alle** angemeldeten Nutzer da und enthält den [Editiermodus](nutzung.md#editiermodus)-Schalter.
> Der **„Admin"-Bereich** (`/admin`) oben ist ausschließlich für Plattform-Admins. Der Editiermodus
> vergibt keine Rechte — er blendet nur die Bearbeiten-Symbole ein, sofern die Rolle das Recht
> ohnehin hat.

## Woher die Matrix kommt

Die Matrix ist die einzige Quelle der Wahrheit und wird serverseitig geliefert
(`GET /api/roles/matrix`: Rollen, Rechte mit Ressource/Operation, Grants je Rolle). Die
`/roles`-Ansicht rendert sie als **Checkbox-Grid**: Spalten = einzelne Rechte, Zeilen = Rollen. Für die
fünf eingebauten Rollen sind die Haken **read-only**.

Diese Seite hier ist die einzige Rechte-Übersicht im Repository; ein Test hält sie an das
`Permission`-Enum gekoppelt, damit Code und Doku nicht auseinanderlaufen — in **beide** Richtungen:
Jedes Recht des Enums braucht eine Zeile, und jede Zeile der Matrix braucht einen Schlüssel
(`RightsDocumentationTest`, Issue #1165).

**Ausblick:** Frei konfigurierbare Zusatzrollen sind vorgesehen — dieselbe Matrix, weitere Zeilen mit
aktivierbaren Haken, ohne Änderung an den fünf eingebauten Rollen.

## API-Tokens

Persönliche API-Tokens (für die Kanban-Compat-API / CLIs) erzeugt und widerruft man unter
**Administration → API-Tokens** (siehe [Dogfooding](dogfooding.md)). Ein **board-gebundenes** Token
darf nur anlegen, wer auf dem betreffenden Board das Recht hat, **Karten anzulegen** (`TICKET_CREATE`)
— ein VIEWER also nicht. Damit kann ein Token nie mehr als sein Ersteller: das Board über die API zu
treiben (Karten anlegen/verschieben) entspricht genau dem Recht, das man dafür ohnehin bräuchte.
Eine Ausnahme ist der [Zugang des Kits](#zugang-des-kits), der keinem Menschen gehört.

Ein **board-gebundenes** Token kann ausschließlich die Kanban-Compat-API (`/api/kanban/**`) seines
gebundenen Boards bedienen; jeder andere `/api/**`-Zugriff wird mit **403** abgewiesen — unabhängig
von den Rollen des Erstellers, auch bei einem Plattform-Admin. Ein **ungebundenes** Token bleibt in
seinem bisherigen Umfang nutzbar.

Lesend erreicht ein board-gebundenes Token über die Kanban-Compat-API auch das **Archiv** seines
Boards: Einzelabruf nach Nummer, Suche und Herkunftskette (siehe
[Dogfooding](dogfooding.md#archivierte-karten-nummer-suche-herkunftskette)) liefern archivierte
Karten mit. Karten im **Papierkorb** bleiben unsichtbar, ebenso Karten anderer Boards — beide
antworten mit **404** wie eine unbekannte Nummer. Das gilt auch für Verlauf und Kommentare über die
ID (`/api/kanban/items/{id}/activity` und `…/comments`): Eine Karte im Papierkorb liefert dort
**404**, eine archivierte Karte bleibt lesbar. Ein **ungebundenes** Token erhält auf diese
Aufrufe **409**, weil ihm das Board fehlt.

Die **Anhänge** der Karten seines Boards erreicht ein board-gebundenes Token lesend — auflisten und
herunterladen (siehe [Dogfooding](dogfooding.md#anhange-einer-karte-lesen)), ohne eigene Erlaubnis.
Die Grenzen für Anhänge (größte Datei, Höchstzahl je Karte) fragt jedes board-gebundene Token ab,
das Anhänge lesen darf (siehe [Anhang hochladen](dogfooding.md#anhang-hochladen)). Hochladen kann nur
der [Zugang der Desktop-App](#zugang-der-desktop-app); jeder andere Zugang wird dabei mit **403**
abgewiesen. Löschen kann kein Zugang, es bleibt der Anmeldung im Browser vorbehalten. Ein unerreichbarer Anhang — an einer Karte eines
anderen Boards oder im Papierkorb, oder bereits gelöscht — wird mit **404** beantwortet wie einer, den
es nicht gibt.

**Auslieferungen melden** (siehe [Platte Auslieferung](nutzung.md#platte-auslieferung)) geht über
`POST /api/kanban/deployments`; `GET /api/kanban/deployments/latest` liefert die zuletzt gemeldete
Veröffentlichung — eine Vorschau verschiebt diesen Stand nicht. Beide nimmt nur ein **board-gebundenes** Token an, dessen Inhaber im Projekt des Boards das
Recht `TICKET_CREATE` hat — dieselbe Bedingung, unter der das Token angelegt werden durfte, ein
neues Recht entsteht nicht. Geprüft wird bei jedem Aufruf: Ist der Inhaber nur noch VIEWER, antwortet
das Board mit **403**; ist er kein Mitglied des Projekts mehr, mit **404**. Ein **ungebundenes** Token
erhält **409** wie auf der übrigen Kanban-Compat-API; seine Meldung erscheint in keinem Projekt.

**Messungen der Codeanalyse melden** (siehe [Platte Codeanalyse](nutzung.md#platte-codeanalyse))
geht über `POST /api/kanban/code-analysis-measurements` unter derselben Bedingung: nur ein
**board-gebundenes** Token, dessen Inhaber im Projekt des Boards `TICKET_CREATE` hat, mit denselben
Antworten **403**, **404** und **409**. Wie die Auslieferungen bleibt der Meldeweg auch bei einem
[Board in einem fremden System](fremdes-board.md) erlaubt: Die Meldung ändert keine Karte, sie speist
nur den Leitstand.

### Zugang der Prüfung im Build-Dienst

Für die volle Prüfung bei GitHub gibt es eine eigene Art von API-Token. Sie entsteht unter
**Administration → API-Tokens** mit dem Häkchen „Nur für die Prüfung im Build-Dienst (Karten lesen,
anlegen, ergänzen)“ und ist immer an ein Board gebunden. Anlegen darf sie, wer dort Karten anlegen darf;
die Liste nennt die Art, widerrufen wird sie wie jedes Token.

Sie kennt genau vier Aufrufe, alles andere antwortet mit **403**, auch jeder Endpunkt, der später
dazukommt:

| Aufruf | Wofür | Grenze |
|---|---|---|
| `GET /api/kanban/items` | Karten des Boards lesen | – |
| `GET /api/kanban/items/{id}/activity` | Verlauf einer Karte lesen | – |
| `POST /api/kanban/items` | Karte anlegen | nur mit `column: BACKLOG`, ohne `direct`, `number`, `externalKey` und `derivedFrom` |
| `PUT /api/kanban/items/{id}` | Karte ergänzen | nur Karten der Prüfung („Mutations-Überlebende in …“, „Abdeckungslücken in …“) im Backlog, ohne `kit:night` und `kit:nightrun`; Titel unverändert, `body` mit Text, keine Vorhaben |

Verschieben, kommentieren, Labels setzen und Läufe melden kann dieser Zugang also nicht. Die Kopfzeilen,
mit denen das Kit Einstellungen des Projekts meldet (`X-Kit-Strictness`, `X-Kit-Review-Before-Ready`),
bleiben bei ihm ohne Wirkung.

Eine freigegebene Karte ist für ihn gesperrt, denn ihre Beschreibung ist der Auftrag, den das Kit
ausführt. Das gilt auch, wenn Freigabe und Ergänzung gleichzeitig eintreffen: Die zweite wartet auf die
erste, und nach der Freigabe ändert dieser Zugang die Beschreibung nicht mehr. Findet die Prüfung zu
derselben Datei später neue Stellen, legt sie dafür eine neue Karte im Backlog an.

**Was die Grenze nicht leistet:** Ergänzen heißt, die Beschreibung einer Karte zu **ersetzen**. Wer den
Klartext hat, kann also Prüfkarten im Backlog anlegen und überschreiben, auch noch unmittelbar
vor deiner Freigabe. Lies eine solche Karte, bevor du sie freigibst, und zwar in dem Stand, den das Board
gerade zeigt. Der Klartext gehört nur in das Secret `KANBAN_KIT_TOKEN`, siehe
[GitHub-Actions-Secrets](deployment-hostinger.md#github-actions-secrets).

### Zugang der Desktop-App

Der Zugang der Desktop-App ist ein board-gebundenes Token. Er kann alles, was ein board-gebundenes
Token desselben Boards kann, und dazu Folgendes:

- **Anhänge hochladen** — als einziger Zugang, für jeden Inhaber, auch für einen Kunden. Er lädt mit
  den Rechten seines Inhabers hoch: Umfasst dessen Rolle `ATTACHMENT_CREATE` nicht mehr, wird er
  abgewiesen (siehe [Anhang hochladen](dogfooding.md#anhang-hochladen)). Löschen kann auch er nicht.
- **Zwei Rechte für Admin und Owner.** Hält ihn ein Admin oder Owner, trägt er zusätzlich die beiden
  Ausnahmen in der Tabelle der [Freigabe-Labels](#freigabe-labels-des-kits); der Zugang eines Kunden
  trägt sie nicht.

- **Je Person und Board genau einer.** Kunde und Anbieter halten am selben Board je ihren eigenen
  Zugang. Hält die Person schon einen wirksamen Zugang, wird ein zweiter abgewiesen, und die Meldung
  nennt den Inhaber. Mehrere Rechner derselben Person teilen sich denselben Zugang.
- **Inhaber ist, wer anlegt.** Wer den Zugang mitbenutzt, handelt unter dem Namen des Inhabers.
- **Anlegen** kann nur, wer im Projekt des Boards Admin, Owner oder Kunde ist, und nur nach Anmeldung
  im Browser. Ein Plattform-Admin ohne Projektrolle kann es nicht.
- **Erneuern** kann nur der Inhaber; der alte Zugang gilt danach sofort nicht mehr.
- **Widerrufen** können der Inhaber und jeder Admin oder Owner des Projekts. Ein Admin oder Owner
  sieht dafür in der Verwaltung auch die Zugänge der anderen Personen; ein Kunde sieht nur seine
  eigenen. Ein Widerruf ist endgültig, der Inhaber kann sofort einen neuen Zugang anlegen.

Der Zugang läuft nicht von selbst ab. Er wird endgültig unwirksam, wenn der Inhaber die Rolle Admin,
Owner oder Kunde im Projekt verliert oder sein Konto gesperrt oder gelöscht wird; ein Wechsel zwischen
diesen drei Rollen lässt ihn stehen. Danach wird jeder Aufruf abgewiesen, auch ein lesender, und das
bleibt so, auch wenn Rolle oder Konto zurückkommen. Der Inhaber kann dann einen neuen Zugang anlegen.

### Zugang des Kits

Der Zugang des Kits ist ein board-gebundenes Token, das keinem Menschen gehört. Das
claude-workflow-kit arbeitet damit am Board unter eigenem Namen statt unter dem einer Person.

- **Anlegen und widerrufen** können nur Owner und Admin mit ihrer eigenen Rolle im Projekt, und nur
  nach Anmeldung im Browser, unter **Administration → Zugänge des Kits**. Ein Plattform-Admin ohne
  Projektrolle kann es nicht. Dort stehen alle Kit-Zugänge der Projekte, die man verwaltet, auch die
  von anderen angelegten. Je Board sind beliebig viele möglich.
- **Der Klartext erscheint genau einmal**, direkt nach dem Anlegen. Wer ihn verliert, widerruft den
  Zugang und legt einen neuen an.
- **Er gilt bis zum Widerruf**, auch wenn die Person, die ihn angelegt hat, das Projekt verlässt oder
  ihre Rolle verliert. Wer den Klartext behalten hat, kann ihn also weiter benutzen; nach einem
  Austritt lohnt der Blick in die Liste. Ein Widerruf ist endgültig.
- **Rechte:** An seinem gebundenen Board kann er, was dort ein board-gebundenes Token des
  Projektinhabers kann, also auch Läufe melden. Das gilt auch, wenn ein Admin ihn angelegt hat, der
  selbst weniger darf. Andere Boards und die übrige API erreicht er nicht. Für die
  [Freigabe-Labels](#freigabe-labels-des-kits) gilt er wie jedes Token.
- **Name und Marke:** Was mit ihm entsteht, steht unter dem Namen „Kit“. An Kommentaren und im
  Verlauf einer Karte steht daneben die Marke „Kit-Zugang“ mit dem Namen des Zugangs. Die Marke hängt
  am Zugang, nicht am Namen: Ein Mensch, der sich „Kit“ nennt, bekommt sie nicht.
- **Technisches Konto:** Alle Kit-Zugänge laufen unter einem gemeinsamen Konto „Kit“. Anmelden kann
  sich damit niemand; es steht in keiner Nutzer- oder Mitgliederliste und lässt sich nicht einladen.

#### Freigabeberechtigte

Gibt ein Mensch dem Kit eine Veröffentlichung ohne Aufsicht in Auftrag, muss eine Person sie am Board
bestätigen. Wessen Bestätigung zählt, sagt die Liste der Freigabeberechtigten des Projekts (Seite
**Freigabeberechtigte** in der Seitenleiste). Sie ist zu Beginn leer, und solange sie leer ist, zählt
keine Bestätigung. Auch ein Owner steht nicht von selbst darauf.

- **Darauf stehen** kann jedes Mitglied des Projekts außer der Rolle Viewer, auch ein Kunde.
- **Ändern** können sie nur Owner und Admin mit ihrer eigenen Rolle im Projekt, und nur nach Anmeldung
  im Browser. Kein Zugang ändert sie, auch nicht der der Desktop-App, und ein Plattform-Admin ohne
  Projektrolle ebenso wenig.
- **Sehen** kann sie jedes Mitglied des Projekts, auch Viewer und Kunden.
- **Herausfallen:** Wer das Projekt verlässt oder Viewer wird, fällt von der Liste und steht nach einer
  Rückkehr nicht von selbst wieder darauf.
- **Dauerhafte Zustimmung:** Wer auf der Liste steht, kann dem Veröffentlichen einer Tafel auch auf
  Dauer zustimmen, siehe [Dauerhafte Zustimmung](#dauerhafte-zustimmung). Fällt die Person von der
  Liste oder wird ihr Konto gesperrt, endet ihre Zustimmung endgültig; nach Rückkehr oder Entsperren
  muss sie neu zustimmen.

#### Veröffentlichungsauftrag

Das Kit legt den Veröffentlichungsauftrag am Board an und liest dort, ob er bestätigt ist. Seine
Angaben (Stand, Lauf, Zusatz für den Produktionszweig, Rechner, Zeiten) ändern sich danach nicht mehr.
Er steht auf der Platte „Veröffentlichung“ im Board-Leitstand und auf der mobilen Läufe-Seite.
Neben der Bestätigung je Auftrag gibt es die [dauerhafte Zustimmung](#dauerhafte-zustimmung) für eine
Tafel; ein Auftrag mit dem Zusatz für den Produktionszweig braucht weiter seine eigene Bestätigung.

| | Anmeldung im Browser | Zugang des Kits | Gewöhnlicher board-gebundener Zugang | Zugang der Desktop-App |
|---|---|---|---|---|
| Anlegen | – | erlaubt | erlaubt | abgewiesen (403) |
| Lesen | jedes Mitglied | erlaubt | erlaubt | erlaubt |
| Stand melden | – | erlaubt | erlaubt | abgewiesen (403) |
| Bestätigen | jedes Mitglied | abgewiesen (403) | abgewiesen (403) | **erlaubt**, für seinen Inhaber |
| Durch Tippen der Phrase bestätigen | – | abgewiesen (403) | abgewiesen (403) | **erlaubt**, nur für einen freigabeberechtigten Inhaber |

Jeder Zugang tut das nur an seinem Board. Anlegen und melden kann ein gewöhnlicher Zugang nur, wenn
sein Inhaber im Projekt Karten anlegen darf (`TICKET_CREATE`). Auch ein **ungebundenes** Token
bestätigt nie. Ein Plattform-Admin ohne Projektrolle kann ebenfalls nicht bestätigen.

**Fremdes Board:** Liegt das Board des Projekts in einem fremden System, nimmt kanban-kit keinen
Veröffentlichungsauftrag an. Anlegen, Stand melden und Bestätigen werden dann auf jedem Weg mit 409
abgewiesen, nach der Rechteprüfung; Lesen bleibt möglich.

**Wann eine Bestätigung zählt:** wenn die Person, die bestätigt hat, auf der Liste der
Freigabeberechtigten steht, Mitglied des Projekts ohne Rolle Viewer ist und ihr Konto nicht gesperrt
ist. Das Board berechnet das bei jedem Lesen neu: Wer nach dem Klick von der Liste genommen wird,
dessen Bestätigung zählt ab da nicht mehr. Klicken kann auch, wer nicht auf der Liste steht; der
Eintrag zeigt dann, dass die Bestätigung nicht zählt, und der Klick einer anderen Person ersetzt sie.
Eine Bestätigung, die zählt, bleibt dagegen stehen. Ist der Auftrag gestartet, abgelehnt oder
verfallen oder sein Verfallszeitpunkt vorbei, nimmt das Board keine Bestätigung mehr an.

**Bestätigen durch Tippen:** Wer die Phrase `push main unattended` in der Desktop-App selbst tippt,
bestätigt den Auftrag damit; der Eintrag nennt das Tippen als Anlass. Dafür gelten eigene Regeln:

- **Nur Freigabeberechtigte:** Tippt jemand ohne Berechtigung, weist das Board ab (403), und der Auftrag
  bleibt, wie er war. Beim Klick ist das anders: Den hält das Board fest und zeigt ihn als nicht zählend.
- **Der Zusatz muss passen:** Nennt der Auftrag den Zusatz `merge production` und wurde er nicht
  mitgetippt, oder umgekehrt, weist das Board ab (409), und der Auftrag bleibt ebenfalls, wie er war.
- **Im Terminal zählt das Tippen nicht:** Die Phrase in einer Sitzung im Terminal legt den Auftrag an,
  bestätigt ihn aber nicht. Dort bleibt der Klick.
- **Was das Board prüft:** Es erkennt den Zugang der Desktop-App. Ob ein Mensch getippt hat, kann es
  nicht prüfen; dafür steht das Kit ein.

**Was ein Kunde nicht sieht:** den Rechner, von dem der Auftrag kam. Er fehlt ihm in der Oberfläche und
bleibt auch leer, wenn er den Auftrag über einen eigenen Zugang liest. Alles andere am Eintrag sieht er
wie jedes Mitglied.

#### Dauerhafte Zustimmung

Eine freigabeberechtigte Person kann dem Veröffentlichen fertiger Karten einer Tafel einmal auf Dauer
zustimmen, statt jeden Auftrag einzeln zu bestätigen. Die Zustimmung steht in der Platte
„Veröffentlichung“ im Leitstand der Tafel, mit Person, Zeitpunkt, Weg (Browser oder Desktop-App) und
der Angabe, ob sie zählt; dort wird sie auch gegeben und widerrufen. Die Platte zeigt außerdem den
Verlauf aller früheren Zustimmungen und Widerrufe.

- **Je Tafel:** Es gibt höchstens eine Zustimmung je Tafel. Solange sie zählt, bleibt sie stehen, auch
  wenn eine zweite Person zustimmt; zählt sie nicht mehr, ersetzt eine neue sie.
- **Nie für die Produktion:** Ein Auftrag mit dem Zusatz für den Produktionszweig braucht weiter seine
  eigene Bestätigung.
- **Wirkt erst mit einem Kit, das sie abfragt:** Die Tafel hält die Zustimmung nur fest und gibt dem
  Kit Auskunft. Ob veröffentlicht wird, entscheidet das Kit; ein Kit, das die Zustimmung nicht
  abfragt, wartet weiter auf die Bestätigung je Auftrag.
- **Zählt nur ohne Unterbrechung:** Die Zustimmung zählt, solange die Person auf der Liste der
  Freigabeberechtigten steht und es seit der Zustimmung ohne Unterbrechung tat.
- **Endet endgültig** durch Widerruf, durch Verlust der Berechtigung (die Person fällt von der Liste),
  durch Sperren des Kontos und durch Archivieren der Tafel. Sie lebt danach nicht wieder auf, auch
  nicht nach Rückkehr auf die Liste, Entsperren oder Wiederherstellen der Tafel; es muss neu
  zugestimmt werden.
- **Fremdes Board:** Liegt das Board des Projekts in einem fremden System, ist keine Zustimmung
  möglich. Zustimmen und Widerrufen werden nach der Rechteprüfung mit 409 abgewiesen.
- **Ein Widerruf hält keinen laufenden Lauf an;** den bricht man eigens ab.

| | Anmeldung im Browser | Zugang der Desktop-App | Zugang des Kits | Gewöhnlicher board-gebundener Zugang | Zugang der Prüfung |
|---|---|---|---|---|---|
| Lesen | jedes Mitglied, auch Viewer und Kunde, dazu der Plattform-Admin | erlaubt | erlaubt | erlaubt | abgewiesen (403) |
| Zustimmen | nur wer auf der Liste der Freigabeberechtigten steht | **erlaubt**, nur für einen freigabeberechtigten Inhaber | abgewiesen (403) | abgewiesen (403) | abgewiesen (403) |
| Widerrufen | wer auf der Liste steht, dazu Owner und Admin mit eigener Rolle | **erlaubt**, für einen Inhaber auf der Liste oder mit Rolle Owner oder Admin | abgewiesen (403) | abgewiesen (403) | abgewiesen (403) |

Jeder Zugang handelt nur an seinem Board; ein **ungebundener** Zugang bekommt beim Lesen 409 und beim
Zustimmen und Widerrufen 403. Im Browser bekommt ein Nichtmitglied 404, ein Mitglied ohne das Recht 403;
das gilt auch für den Plattform-Admin ohne eigene Rolle im Projekt, der lesen, aber weder zustimmen noch
widerrufen kann. An einer archivierten Tafel werden Zustimmen und Widerrufen mit 404 abgewiesen. Ein
Widerruf ohne offene Zustimmung ändert nichts.

### Freigabe-Labels des Kits

Sechs Labels des claude-workflow-kits tragen eine Freigabe-Richtung, und der Server erzwingt sie
(Issue #1421, #1667, #2142). `kit:night` und `kit:nightrun` geben Arbeit für den Nachtlauf frei: Sie setzt nur ein
Mensch, der Runner nimmt sie ab, sobald sie verbraucht sind. `kit:klaeren`, `kit:geschuetzt` und
`kit:wartet` setzt die Maschine; ihr Abnehmen ist die Freigabe und steht nur dem Menschen zu.
`kit:manuell` nimmt eine Karte vom Taktgeber des Kits aus; es setzt und nimmt allein der Mensch ab.

| | Session (Mensch) | Token (Kit, Runner, Agent), auch der Zugang des Kits | Zugang der Desktop-App |
|---|---|---|---|
| `kit:night` setzen | erlaubt | abgewiesen (403) | **erlaubt**, nur einzeln an einer Karte |
| `kit:nightrun` setzen | erlaubt | abgewiesen (403) | abgewiesen (403) |
| `kit:night`, `kit:nightrun` abnehmen | erlaubt | erlaubt | erlaubt |
| `kit:klaeren`/`kit:clarify`, `kit:geschuetzt`/`kit:protected`, `kit:wartet`/`kit:on-hold` setzen | erlaubt | erlaubt | erlaubt |
| `kit:klaeren`/`kit:clarify` abnehmen | erlaubt | abgewiesen (403) | **erlaubt**, nur einzeln an einer Karte |
| `kit:geschuetzt`/`kit:protected`, `kit:wartet`/`kit:on-hold` abnehmen | erlaubt | abgewiesen (403) | abgewiesen (403) |
| `kit:manuell`/`kit:manual` setzen oder abnehmen | erlaubt | abgewiesen (403) | abgewiesen (403) |

Das claude-workflow-kit lässt sich auf Englisch einstellen. Darum gilt jede Regel unter beiden Namen
derselben Sache: `kit:clarify` wie `kit:klaeren`, `kit:protected` wie `kit:geschuetzt`, `kit:on-hold` wie `kit:wartet`, `kit:manual` wie `kit:manuell`. `kit:night`
und `kit:nightrun` heißen in beiden Sprachen gleich und haben kein Gegenstück.

Die Labels, mit denen die [Stufenleiste](nutzung.md#karten-detail) Ziel und Prüferzahl einer Kette
festhält — `ziel:plan`, `ziel:pakete`, `ziel:umsetzung`, `ziel:push-vorbereitet` sowie `planreview:1`
und `planreview:2` —, tragen **keine** Freigabe-Richtung. Freigegeben wird allein mit `kit:night`.

Ein Token darf `ziel:*` und `planreview:*` deshalb setzen und abnehmen; der Runner nimmt sie bei der
Übernahme zusammen mit `kit:night` ab.

Auch `kit:repair` (Reparaturkarte der Kartenprüfung) und `kit:hotfix` (Karte eines noch nicht
nachgeholten Hotfix) tragen keine Freigabe-Richtung: Sie stehen im Namensraum des Kits, ein Token
darf sie setzen und abnehmen (Issue #2049).

Entscheidend ist die serververifizierte Herkunft — gebundene wie ungebundene Token —, nicht die
Selbstauskunft im Header `X-Agent-Model`. Eine zweite Selbstauskunft ist der Header `X-Night-Run`, die
Laufkennung eines Nachtlaufs: Das Board speichert sie nur bei Token-Herkunft, sie wirkt allein auf
die Zuordnung der Karten auf der Runner-Seite und begründet kein Recht. Der Server kann Mensch und Agent an einem
gewöhnlichen Token nicht unterscheiden: Auch wer per CLI (`board.mjs`, `tbx`) arbeitet, setzt `kit:night` und
`kit:nightrun` nur im Board. Einzige Ausnahme ist der [Zugang der Desktop-App](#zugang-der-desktop-app)
eines Admins oder Owners: Das Board erkennt die Freigabe an diesem Zugang, nicht am Menschen. Das Restrisiko ist hingenommen: Wer
den Zugang der App besitzt, gibt frei. Dass keine KI-Sitzung an ihn kommt, muss das
claude-workflow-kit bei der Verwahrung sicherstellen; das Board kann es nicht prüfen.

Die Regel gilt an jedem Schreibweg: einzelnes Label setzen oder
abnehmen, alle Labels einer Karte ersetzen (geprüft wird nur, was hinzukommt oder wegfällt), die
Massenaktion und das Anlegen einer Karte mit Labels. Die beiden Ausnahmen des Zugangs der App gelten
nur beim einzelnen Setzen oder Abnehmen an einer Karte seines Boards; auf allen anderen Schreibwegen
wird er abgewiesen wie jedes Token. Per Token, auch mit dem Zugang der App, darf zudem keine Definition dieser
vier Labels gelöscht oder umbenannt und kein anderes Label auf einen ihrer Namen umbenannt werden;
anlegen darf ein Token sie, weil das Kit seine Labels selbst anlegt. Die Namen werden getrimmt und
mit Groß-/Kleinschreibung verglichen, genau wie bei der Label-Auflösung.

### Namensraum des Kits

Bestimmte Präfixe gehören dem claude-workflow-kit: `kit:`, `lauf:`, `ziel:`, `review:`,
`planreview:`, `run:` und `goal:`. Sie werden ohne Rücksicht auf Groß- und Kleinschreibung erkannt —
`KIT:night` fällt ebenso darunter wie `Review: UX`. Ein Name in diesem Namensraum, den der Leitstand
nicht als Kit-Label kennt, ist für ein **Token** gesperrt: Setzen an einer Karte und Umbenennen auf
diesen Namen werden abgewiesen (403), die Meldung nennt den Namensraum als Grund. Anlegen und
Abnehmen bleiben einem Token erlaubt. Bekannt ist ein Name nur, wenn er nach dem Trimmen exakt einem
Kit-Label entspricht.

Das trifft auch **bestehende projekteigene Labels**: Ein Label wie `Review: UX` kann ein Token nicht
mehr setzen, ein Mensch in der Session dagegen weiterhin. In der Session bleibt alles erlaubt.

Ein neuer Name im Namensraum entsteht nur über einen Eintrag in
`src/main/java/org/mwolff/manban/common/KitNamen.java`, und der kommt über einen `[Task]` mit
menschlicher Freigabe — kein Token legt fest, welche Namen das Kit kennt.
