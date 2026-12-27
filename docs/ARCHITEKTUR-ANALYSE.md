# Architektur-Analyse: Anzeichen eines Big Ball of Mud

Stand: 2026-12-04, Commit `185c4c3f` (v3.23.0). Diese Analyse ändert keinen Code. Sie hält den
Ist-Zustand in Zahlen fest, damit ein späterer Lauf dagegen verglichen werden kann.

**Lesart:** Was hier ohne Zusatz steht, ist gemessen oder am Code nachgelesen. Was nicht gemessen
ist, trägt das Wort **Vermutung**.

## Kurzfassung

- **Das Backend ist kein Big Ball of Mud.** 22 Module, 93 Abhängigkeiten zwischen ihnen, kein
  einziger Zyklus – weder zwischen Modulen noch zwischen Paketen noch zwischen Klassen. 43
  Architekturtests halten das fest.
- **Die Anzeichen liegen an vier Stellen:**
  1. **Frontend:** nach Technik sortiert (`pages`, `components`, `lib`, `api`), nicht nach Fach. Kein
     Gate für Abhängigkeiten. Drei Dateien mit über 2 500 Zeilen, eine davon in 90 Tagen 82-mal
     geändert.
  2. **Nähte ohne Regel im Backend:** Vier Module werden von anderen benutzt, haben aber keine
     festgelegte Schnittstelle. Zwei Module lesen das Innenleben des Lauf-Moduls direkt.
  3. **Datenbank unter dem Radar:** Acht SQL-Zugriffe auf Tabellen fremder Module. Drei davon
     schließen einen Kreis, den die Architekturtests nicht sehen.
  4. **Zwei Module wachsen zum Sammelbecken:** `card` (144 Klassen, 20 Typen in der Schnittstelle)
     und `project` (trägt Einstellungen für Kit, Budget und Leitstand, die fachlich nicht zum
     Projekt gehören).
- **Wirksamster erster Schritt:** den heutigen Stand als Gate einfrieren, bevor irgendetwas
  umgebaut wird (Abschnitt 8, Schritt 1).

## Vorgehen und Werkzeuge

| Frage | Werkzeug | Grundlage |
|---|---|---|
| Abhängigkeiten Backend | `jdeps -verbose:class` (JDK 25.0.5) | Bytecode in `target/classes`, 1 467 Klassendateien vom 2026-11-27; keine Quelldatei ist jünger |
| Zyklen Backend | Tarjan-Algorithmus über die jdeps-Kanten, auf drei Ebenen | innere Klassen ihrer äußeren Klasse zugeschlagen |
| SQL über Modulgrenzen | eigenes Skript: Tabellennamen aus den 83 Flyway-Migrationen, gesucht in den String-Literalen der Java-Quellen | 58 Tabellen |
| Abhängigkeiten Frontend | Modulauflösung des TypeScript-Compilers aus `frontend/node_modules` (`ts.preProcessFile`, `ts.resolveModuleName`) | 238 Dateien ohne Tests |
| Hotspots | `git log --name-only`, gesamte Historie (2 024 Commits seit 2026-07-09) und letzte 90 Tage | Kennzahl: Commits × Zeilen |
| Textuelle Doppelungen | eigenes Skript: gleiche Fenster aus 10 bereinigten Zeilen | ohne Tests, ohne Wörterbücher |
| Fachliche Doppelungen | Lesen des Codes entlang einer Verdachtsliste | siehe Abschnitt 5 |

Zwei Einschränkungen:

- `dependency-cruiser` und `madge` sind im Projekt nicht installiert, und das Nachladen aus dem
  Netz war in dieser Sitzung gesperrt. Der Frontend-Graph stammt deshalb aus dem
  TypeScript-Resolver. Er löst Importe genauso auf wie der Build, kennt aber keine fertigen
  Regelsätze.
- `jscpd` und PMD-CPD sind nicht eingerichtet. Die Klon-Zahlen stammen aus einem eigenen,
  zeilenbasierten Skript und sind gröber als ein Token-Vergleich. Sie taugen als Vergleichszahl,
  wenn später dasselbe Skript läuft, nicht als absolute Aussage.

---

## 1. Fachliche Domänen

Abgeleitet aus Klassennamen, Tabellen, Seiten und Fachwörtern, nicht aus den Ordnern. Die rechte
Spalte zeigt, wo der Bereich heute liegt.

| # | Fachbereich | Fachbegriffe im Code | Liegt heute in |
|---|---|---|---|
| 1 | **Identität und Zugang** | Konto, Registrierung, Verifikation, Sitzung, Login-Code, MFA, Plattform-Rolle, „Ansicht als“ (Vorschau), Zugangstoken, Zählbremse, Durchsatzbremse | `auth`, `accesstoken`, `ratelimit` |
| 2 | **Projekt und Rechte** | Projekt, Mitgliedschaft, Einladung, Rolle, Recht, Rollenmatrix | `project` |
| 3 | **Board-Arbeit** (Kern) | Board, Spalte, Karte, Label, Vorhaben, Abhängigkeit, Herkunft, Kommentar, Rückfrage, Anhang, Archiv, Papierkorb, Suche | `board`, `card`, `comment`, `attachment` |
| 4 | **Fluss und Prognose** | Durchlaufzeit, Fluss, Durchsatz, Fertigprognose, Vorhaben-Stand | in `card` (`card.domain.FlussErmittlung`, `Fertigprognose`, `card.application.BoardFlussService`, `VorhabenPrognoseService`) |
| 5 | **Automatische Läufe** | Lauf, Anlauf, Stufe, Kette, Paket, Fortschritt, Abbruch, Nacharbeit, Freigabe, Ready-Bewertung, Runner-Lage, Störung | `nightrun`, Teile von `common` (`KitNamen`, `KitMeldungen`, `Laufkennung`) |
| 6 | **Verbrauch und Kosten** | Verbrauch, Budget, Monatsbudget, Kostenvoraussage, Kostenvergleich, Modellvergleich, Kosten je Vorhaben | in `nightrun` (`NightRunUsage`, `KostenVoraussage`, `VorhabenKostenService`), Budget-Einstellung in `project` |
| 7 | **Nachvollziehbarkeit** | Entscheidungskette, Glied, Prüfrunde, Freigabefall, Abschlussbericht | `entscheidungskette` |
| 8 | **Lieferung und Qualität** | Auslieferung, Auslieferungsversuch, gemeldeter Commit, Messung, Befunddichte | `deployment`, `codeanalyse` |
| 9 | **Benachrichtigung** | Anlass, Ruhezeit, Zustellung, Push-Abo, Lauf-Nachricht, Outbox | `benachrichtigung`, `push`, `outbox`, dazu je ein Mail-Paket in `auth`, `backup`, `card`, `project` |
| 10 | **Anbindung nach außen** | Kanban-kompatibler Eingang, Idempotenz, fremdes Board, Verbindung, Abgleich, Spiegel | `kanbancompat`, `fremdboard`, `cli/tbx.mjs` |
| 11 | **Anbieter und Kunde** | Anbietersicht, „Wartet auf dich“, Anbieter-Lage | `anbieter`, `card.application.Anbietersicht` |
| 12 | **Betrieb** | Sicherung, Sprache der Installation, Startprüfungen | `backup`, `language`, `config` |

Drei Beobachtungen dazu:

- **Die Ordner bilden Technik-Module ab, die Fachbereiche sind gröber.** Die Bereiche 4 und 6 haben
  kein eigenes Modul. Sie stecken in `card` und `nightrun` und erklären deren Größe.
- **Zwei Sprachen für dieselben Dinge.** `EpicService` liefert `VorhabenRef`, die Tabelle heißt
  `vorhaben_kosten`, die Seite `EpicsPage`. Der Lauf heißt `NightRun`, `Lauf`, `Nachtlauf` und
  `Runner`. Das ist kein Abhängigkeitsfehler, aber ein klassisches Frühzeichen: Wer einen Begriff
  sucht, muss drei Namen kennen.
- **„Vorschau“ meint zwei verschiedene Dinge.** In `auth` ist es die Ansicht eines Admins als
  anderer Nutzer (`VorschauKontext`), in `comment` und `deployment` die Adresse einer
  Vorschau-Umgebung (`comment.domain.Vorschau`, `deployment.web.JuengsteVorschauAusAuslieferung`).

---

## 2. Ist-Abhängigkeiten

### 2.1 Backend

**Zyklen: 0 auf allen drei Ebenen.**

| Ebene | Knoten | Kanten | Zyklusgruppen |
|---|---|---|---|
| Module (`org.mwolff.manban.<modul>`) | 22 | 93 | **0** |
| Pakete (Modul × Schicht) | 80 | 275 | **0** |
| Klassen (innere Klassen zugeschlagen) | 733 | 1 584 | **0** |

Null Zyklen auf Klassenebene ist ungewöhnlich. Die Erkennung wurde deshalb mit einem künstlichen
Zyklus gegengeprüft und meldet ihn.

**Module nach Größe und Kopplung.** Fan-out zählt, wie viele andere Module ein Modul kennt, Fan-in,
wie viele es kennen.

| Modul | Klassen | Fan-out | Fan-in | Rolle |
|---|---|---|---|---|
| `card` | 144 | 6 | 9 | Kern |
| `nightrun` | 107 | 7 | 2 | Kern der Läufe |
| `auth` | 86 | 2 | 13 | Basis |
| `project` | 55 | 3 | 14 | Basis |
| `fremdboard` | 41 | 6 | 0 | Rand |
| `entscheidungskette` | 34 | 5 | 0 | Rand |
| `common` | 26 | 0 | 21 | Querschnitt |
| `deployment` | 23 | 5 | 0 | Rand |
| `board` | 22 | 2 | 10 | Basis |
| `ratelimit` | 22 | 3 | 1 | Querschnitt |
| `comment` | 21 | 4 | 6 | Kern |
| `push` | 21 | 6 | 0 | Rand |
| `benachrichtigung` | 20 | 6 | 0 | Rand |
| `accesstoken` | 19 | 4 | 9 | Basis |
| `attachment` | 19 | 5 | 1 | Kern |
| `codeanalyse` | 16 | 4 | 0 | Rand |
| `kanbancompat` | 15 | 7 | 0 | Rand |
| `outbox` | 15 | 1 | 7 | Querschnitt |
| `backup` | 13 | 3 | 0 | Rand |
| `config` | 7 | 6 | 0 | Verdrahtung |
| `language` | 4 | 2 | 0 | Rand |
| `anbieter` | 3 | 6 | 0 | Rand |

Das Bild ist gesund geschichtet: unten `common`, darüber `auth` und `outbox`, dann `project`,
`board`, `accesstoken`, dann `card` und `comment`, dann `nightrun`, außen zehn Module, die niemand
kennt (Fan-in 0).

**Modulgraph, vereinfacht** (ohne `common`, `outbox` und `config`):

```
Rand:    kanbancompat  fremdboard  entscheidungskette  deployment  codeanalyse  anbieter
         benachrichtigung ──► nightrun ◄── push
                │                │
Kern:           └──────► card ◄──┘──► comment     attachment ──► card
                          │
Basis:        board ◄─────┼────► accesstoken
                │         │          │
              project ◄───┴──────────┘
                │
              auth
```

**Auffällige Kanten** (Zahl = Klassenabhängigkeiten):

| Kante | Zahl | Warum auffällig |
|---|---|---|
| `card → project` | 53 | stärkste Fachkante; davon 25 auf `project.domain` (siehe 3.1) |
| `benachrichtigung → nightrun` | 23 | davon 18 direkt auf `nightrun.domain` |
| `card → board` | 20 | erwartbar |
| `nightrun → project` | 17 | 8 davon Rechteprüfung, 4 auf Einstellungs-Ports (`MonthlyBudgetReader`, `KitStrictnessReader`, `InteractiveUsageSince…`) |
| `kanbancompat → card` | 10 | erwartbar, über die Fassade |
| `card → accesstoken` | 1 | der Kern kennt das Token-Modul: `card.web.SecurityActorContext → accesstoken.application.KanbanPrincipal` |
| `ratelimit → accesstoken` | 1 | Web-Filter kennt Web-Filter (siehe 3.2) |

### 2.2 Frontend

238 Dateien, 1 126 Importkanten.

| Ebene | Zyklusgruppen | Einzelheiten |
|---|---|---|
| Dateien | **1** | `api/nightRuns.ts ↔ lib/nightRunLog.ts` – beide Richtungen sind `import type`, zur Laufzeit also folgenlos |
| Ordner | **1** | alle neun Ordner hängen in einer Gruppe: `(Wurzel)`, `api`, `auth`, `components`, `i18n`, `layout`, `lib`, `pages`, `routes` |

Der Ordnerkreis entsteht aus wenigen Rückwärtskanten:

| Rückwärtskante | Zahl | Stellen |
|---|---|---|
| `components → (Wurzel)` | 55 | fast alles `theme.ts` und `nachtlaufDesign.ts`, die neben `App.tsx` in der Wurzel liegen |
| `api → lib` | 3 | `api/members.ts → lib/roles.ts`, `api/nightRuns.ts → lib/nightRunLog.ts`, `api/plattformLeitstand.ts → lib/nightRunLog.ts` |
| `lib → auth` | 3 | `lib/useBoardHistory.ts`, `lib/useFingerZiehen.ts`, `lib/useProjectRole.ts` → `auth/AuthContext.tsx` |
| `api → i18n` | 2 | `api/client.ts → i18n/de.ts`, `api/language.ts → i18n/woerterbuch.ts` |
| `i18n → api` | 1 | schließt mit der Zeile darüber einen Kreis `api ↔ i18n` |
| `lib → components` | 1 | `lib/cardLocation.ts → components/Breadcrumbs.tsx` (nur der Typ `Crumb`) |

**Dateien mit den meisten ausgehenden Importen:**

| Datei | Importiert | Zeilen |
|---|---|---|
| `components/CardDetailModal.tsx` | 50 Dateien | 2 542 |
| `pages/NightRunPage.tsx` | 46 | 3 599 |
| `components/BoardView.tsx` | 37 | 1 565 |
| `App.tsx` | 31 | – |
| `pages/BoardListPage.tsx` | 31 | 1 053 |
| `pages/LeitstandPage.tsx` | 30 | 756 |

**Befund:** Im Frontend gibt es keine fachlichen Grenzen, die man verletzen könnte. `lib` hat 148
Dateien, `components` 88, `api` 66. Board-Arbeit, Läufe, Kosten und Verwaltung liegen
nebeneinander im selben Ordner; nur `components/board`, `components/nachtlauf`,
`components/leitstand` und `components/anbieter` deuten Fachbereiche an. Es gibt keine
ESLint-Regel, die Importrichtungen prüft.

---

## 3. Grenzverletzungen

Gezählt wird nur, was eine erklärte Regel des Projekts bricht oder ihr Ziel unterläuft. Was die
Architekturtests ausdrücklich erlauben (etwa `project.domain.Permission` als Vokabular der
Fassade), zählt nicht.

### 3.1 Zugriff auf das Domänenmodell eines fremden Moduls

Das Projekt hat für `card`, `board`, `auth`, `project`, `outbox`, `ratelimit`, `benachrichtigung`
und `fremdboard` je eine Regel „`domain` ist modulintern“. Für `nightrun` und `comment` fehlt sie.

| # | Von | Auf | Kanten | Stellen |
|---|---|---|---|---|
| G1 | `benachrichtigung` | `nightrun.domain` | 18 | `BenachrichtigungErkennung`, `BenachrichtigungVersand`, `BenachrichtigungMailHandler` und `benachrichtigung.domain.MailInhalte` lesen `NightRun`, `NightRunItem`, `NightRunOutcome`, `NightRunAbortKind`, `NightRunMode`, `NightRunErrorClass`, `NightRunUsage`, `Meldegrund` |
| G2 | `push` | `nightrun.domain` | 4 | `LaufMeldeService`, `LaufNachricht`, `LaufNachrichtHandler` lesen `Meldegrund` und `NightRunItem` |
| G3 | `anbieter` | `comment.domain` | 1 | `WartetAufDichService → RueckfragenAuswertung` |
| G4 | `deployment` | `comment.domain` | 1 | `deployment.web.JuengsteVorschauAusAuslieferung → Vorschau` |
| G5 | 29 Klassen in 10 Modulen (14 davon in `card`) | `project.domain.ProjectMembership` | 29 | `PermissionChecker.require(…)` und `requireMembership(…)` geben `ProjectMembership` zurück. Kein Aufrufer benutzt den Wert, aber der Typ steht in der Signatur und damit im Bytecode jedes Aufrufers. |

Zu G1: `benachrichtigung.domain.MailInhalte` hängt an `nightrun.domain.NightRunOutcome`. Damit
kennt das Domänenmodell eines Moduls das eines anderen. Die Regel „domain kennt keine äußeren
Schichten“ greift hier nicht, weil sie nur auf Schichten schaut, nicht auf Module.

Zu G5: `jdeps` liest den Konstantenpool und findet dort den Rückgabetyp. In den Quellen der
Aufrufer kommt `ProjectMembership` nicht vor (in `card` nachgesehen). Die Regel
`PROJECT_DOMAIN_IST_MODULINTERN` schlägt nicht an. **Vermutung** zum Grund: ArchUnit wertet beim
Methodenaufruf nur den Besitzer der Methode als Abhängigkeit, nicht deren Rückgabetyp.

### 3.2 Zugriff auf Web-Adapter eines fremden Moduls

| # | Von | Auf | Stelle |
|---|---|---|---|
| G6 | `ratelimit.web.ThroughputFilter` | `accesstoken.web.security.PatAuthenticationFilter` | liest die Konstante `PatAuthenticationFilter.AUTHORITY` (Zeile 98) |

Die Schichtenregel sagt „Web darf von keiner Schicht benutzt werden“. Ein Zugriff von Web auf Web
bleibt innerhalb der Schicht und fällt deshalb nicht darunter.

### 3.3 SQL auf Tabellen fremder Module

Acht Paare Modul → fremde Tabelle, in sieben Dateien. Die Architekturtests prüfen Klassen, kein
SQL.

| # | Modul | Tabelle (Besitzer) | Datei | Schließt einen Kreis? |
|---|---|---|---|---|
| G7 | `board` | `card` (`card`) | `board/infrastructure/persistence/JdbcColumnCardCounter.java` | **ja** – im Code gilt `card → board` |
| G8 | `auth` | `project_membership` (`project`) | `auth/infrastructure/persistence/JdbcProjectMembershipReader.java` | **ja** – im Code gilt `project → auth`, und eine Regel verbietet `auth → project` |
| G9 | `card` | `fremdboard_verbindung` (`fremdboard`) | `card/infrastructure/persistence/CardJpaRepository.java` | **ja** – im Code gilt `fremdboard → card` |
| G10 | `card` | `board`, `board_column` (`board`) | `CardRepositoryAdapter.java`, `FlussNachtragQuelleAdapter.java` | nein, gleiche Richtung wie im Code |
| G11 | `card` | `project` (`project`) | `CardRepositoryAdapter.java` | nein |
| G12 | `comment` | `card` (`card`) | `comment/infrastructure/persistence/CommentJpaRepository.java` | nein |
| G13 | `nightrun` | `project` (`project`) | `nightrun/infrastructure/persistence/DisruptionRepositoryAdapter.java` | nein |

G7 bis G9 sind **drei versteckte Zyklen**: Im Klassengraph gibt es sie nicht, in der Datenbank
schon. Alle drei sind bewusst so gebaut. Bei G7 und G8 liegt ein Port im eigenen Modul
(`ColumnCardCounter`, `ProjectMembershipReader`), und der Adapter liest die fremde Tabelle per
JDBC. Bei G9 steht es im Kommentar: „Nativ, weil `fremdboard_verbindung` kein Entity dieses Moduls
ist“. Der Klassenkreis ist damit vermieden, die Kopplung an das fremde Tabellenschema ist
geblieben – und keine Regel zählt, wie oft das noch geschieht.

Grenze der Messung: Das Skript findet nur SQL mit Tabellennamen in String-Literalen. JPQL mit
Entity-Namen wurde getrennt geprüft: Keine Abfrage nennt eine Entity eines fremden Moduls.

### 3.4 Schnittstellen ohne Regel

Keine Verletzung, aber die Stelle, an der die nächste entsteht. Diese Module werden von anderen
benutzt und haben keine Whitelist für ihr `application`-Paket:

| Modul | Benutzt von | Was heute benutzt wird |
|---|---|---|
| `accesstoken` | 9 Modulen | `KanbanPrincipal` (13 Stellen), `ZugangsNutzung` |
| `comment` | 6 Modulen | `CommentService` (6), `RueckfrageService`, `JuengsteVorschau`, `CommentNotFoundException` |
| `nightrun` | 2 Modulen | `BenachrichtigbareLaeufe`, `MeldbareLaeufe`, **`NightRunProperties`** |
| `attachment` | 1 Modul | `AttachmentService`, `AttachmentNotFoundException` |

`NightRunProperties` ist Konfiguration. Für `ratelimit` hält das Projekt ausdrücklich fest:
„Konfiguration ist kein Vertragsbestandteil“. `benachrichtigung` liest sie trotzdem an zwei
Stellen aus `nightrun`.

### 3.5 Sammelbecken

- **`project` trägt fremde Einstellungen.** In der Fassade stehen `KitStrictnessReader/Writer`,
  `KitReviewVorReadyReader/Writer`, `MonthlyBudgetReader`, `InteractiveUsageSinceReader/Writer`,
  `DashboardParticipationReader` und `NextCardNumberWriter`. Fachlich gehören sie zu den Läufen,
  zu den Kosten und zur Karte. Sie liegen in `project`, weil die Werte an der Projektzeile hängen.
  Von den 17 Typen der Fassade sind 9 solche Einstellungs-Ports.
- **`card` hat eine Fassade aus 20 Typen**, darunter acht Dienste. Die Bereiche „Fluss und
  Prognose“ und „Anbieter“ haben dort Unterschlupf gefunden. `card.application` hat 84 Klassen.
- **`nightrun.domain` hat 56 Klassen** und mischt Lauf, Fortschritt, Kosten, Budget,
  Modellvergleich und Runner-Lage.
- **`common` ist bislang kein Sammelbecken:** 26 Klassen, Fan-out 0. Auffällig sind nur
  `KitNamen`, `KitMeldungen` und `Laufkennung` – Fachvokabular der Läufe in der untersten Ebene,
  benutzt von 20 beziehungsweise 18 Klassen.

### 3.6 Frontend

Dort gibt es keine erklärten Regeln, also streng genommen keine Verletzungen. Gegen die übliche
Richtung `pages → components → lib → api` laufen die sieben Kanten `api → lib` (3), `lib → auth`
(3) und `lib → components` (1) aus Abschnitt 2.2.

---

## 4. Hotspots

Kennzahl: Commits in der gesamten Historie × Zeilen heute. Die Spalte „90 T.“ zeigt, ob die Datei
noch heiß ist. Testdateien stehen getrennt darunter.

| # | Datei | Commits | 90 T. | Zeilen | Kennzahl |
|---|---|---|---|---|---|
| 1 | `frontend/src/pages/NightRunPage.tsx` | 87 | 82 | 3 599 | 313 113 |
| 2 | `frontend/src/components/CardDetailModal.tsx` | 90 | 42 | 2 542 | 228 780 |
| 3 | `frontend/src/i18n/de.ts` | 80 | 80 | 2 554 | 204 320 |
| 4 | `frontend/src/i18n/en.ts` | 80 | 80 | 2 395 | 191 600 |
| 5 | `frontend/src/components/BoardView.tsx` | 83 | 29 | 1 565 | 129 895 |
| 6 | `src/main/java/org/mwolff/manban/card/application/CardService.java` | 112 | 40 | 480 | 53 760 |
| 7 | `frontend/src/pages/BoardListPage.tsx` | 51 | 21 | 1 053 | 53 703 |
| 8 | `src/main/java/org/mwolff/manban/kanbancompat/application/KanbanCompatService.java` | 56 | 27 | 834 | 46 704 |
| 9 | `scripts/mutationspruefung.mjs` | 20 | 20 | 2 077 | 41 540 |
| 10 | `frontend/src/components/AppShell.tsx` | 43 | 17 | 883 | 37 969 |

Knapp dahinter: `card/web/CardController.java` (46 Commits, 751 Zeilen),
`card/infrastructure/persistence/CardRepositoryAdapter.java` (49, 658),
`kanbancompat/web/KanbanCompatController.java` (32, 1 000),
`nightrun/application/NightRunService.java` (36, 880; 35 davon in den letzten 90 Tagen).

**Die Tests dazu sind noch größer:**

| Testdatei | Commits | Zeilen |
|---|---|---|
| `frontend/src/pages/NightRunPage.test.tsx` | 91 | 8 050 |
| `frontend/src/components/CardDetailModal.test.tsx` | 79 | 5 036 |
| `frontend/src/components/BoardView.test.tsx` | 78 | 4 981 |
| `frontend/src/pages/BoardListPage.test.tsx` | 55 | 2 431 |
| `src/test/java/…/card/application/CardServiceTest.java` | 91 | 1 988 |

Lesart:

- **Sieben der zehn Hotspots liegen im Frontend.** Das Backend hat einen Median von 46 Zeilen je
  Datei und nur 16 Dateien über 500 Zeilen (von 929). Das Frontend hat einen Median von 95 und 20
  Dateien über 500 Zeilen (von 239).
- **`NightRunPage.tsx` ist der klare Spitzenreiter.** 82 von 87 Änderungen fallen in die letzten 90
  Tage. Seite und Test zusammen sind 11 649 Zeilen.
- **Die Wörterbücher `de.ts` und `en.ts` sind Hotspots anderer Art.** Sie sind nicht komplex, aber
  jede Arbeit an der Oberfläche fasst beide an. Wenn mehrere Sitzungen parallel arbeiten, sind das
  die Dateien, an denen sie sich treffen.
- **`CardService.java` ist klein, aber die meistgeänderte Datei des Projekts** (112 Commits). Laut
  den Kommentaren in `ArchitectureTest` wurde der Zugang nach Plan #1387 auf acht Dienste
  verteilt; die Änderungsrate der letzten 90 Tage
  (40) zeigt, dass sie trotzdem der Ort bleibt, an dem neue Kartenlogik landet.

---

## 5. Doppelungen

### 5.1 Textuell (gemessen)

| Bereich | Gewertete Zeilen | Doppelt | Anteil | Dateien mit Klon |
|---|---|---|---|---|
| Backend `src/main/java` | 39 284 | 2 713 | 6,9 % | 56 von 826 |
| Frontend `frontend/src` | 27 214 | 86 | 0,3 % | 6 von 237 |
| `cli`, `scripts`, `install.mjs` | 5 890 | 38 | 0,6 % | 2 von 14 |

Die 6,9 % im Backend sind fast vollständig Schreibarbeit, keine doppelte Fachlogik:

- **Controller untereinander.** Die größten Paare sind `CardController ↔ EpicController` (245
  Zeilen), `CardArchiveController ↔ CardController` (215), `CardController ↔ CardMoveController`
  (123), `ColumnController ↔ CardController` (93). `CardController` trägt 138
  OpenAPI-Annotationen, `KanbanCompatController` 170. Dass die Klone aus wiederholten
  Antwort-Annotationen bestehen, ist eine **Vermutung** aus dieser Dichte; Zeile für Zeile geprüft
  wurde es nicht.
- **`Card.java` in sich** (548 von 568 Zeilen als Klon gewertet): Die unveränderliche Klasse ruft
  an zwölf Stellen `new Card(…)` mit der vollen Feldliste auf. Jedes neue Feld ändert alle zwölf.

### 5.2 Fachlich

Gefunden durch Lesen des Codes entlang einer Verdachtsliste, in zwei getrennten Suchläufen
(Backend; Frontend und Skripte). Die mit ✔ markierten Funde wurden danach an der Quelle
nachgeprüft, die übrigen stammen aus dem Suchlauf und sind an den genannten Stellen belegt, aber
nicht ein zweites Mal gelesen. Pfade im Backend sind relativ zu
`src/main/java/org/mwolff/manban`.

**Backend – 12 bestätigte Doppelungen**

| # | Fachregel | Stellen | ✔ |
|---|---|---|---|
| D1 | **Token-Principal auflösen und Bindung prüfen.** `authentication.getDetails() instanceof KanbanPrincipal`, sonst Ablehnung – sechsmal ausgeschrieben, je mit eigenem Exception-Typ. `kanbancompat.application.KanbanBindung` ist paketprivat und wird außerhalb nicht benutzt. Die Prüfung ist in der Sache verschieden: `kanbancompat` und `fremdboard` verlangen Projekt und Board, `deployment`, `codeanalyse` und `nightrun` nur das Projekt. | `codeanalyse/web/MessungIngestController`, `deployment/web/DeploymentIngestController`, `nightrun/web/NightRunIngestController`, `nightrun/web/NightRunNowController`, `fremdboard/web/FremdBoardAnstossController`, `kanbancompat/web/KanbanAuthentifizierung`; dazu lesend `KitStrictnessFilter`, `SecurityActorContext` | ✔ |
| D2 | **Lauf melden: Mail und Push.** Der Meldegrund steht einmal (`nightrun/domain/Meldegrund`). Doppelt ist alles drumherum: zwei fast gleiche Lesedienste von je 117 Zeilen, zweimal „nicht nachmelden, was vor dem Einschalten eintrat“, zweimal „höchstens eine Meldung je Lauf“ mit eigener Tabelle, zweimal die Prüfung „Konto aktiv“. | `nightrun/application/BenachrichtigbareLaeufe` ↔ `MeldbareLaeufe`; `benachrichtigung/application/BenachrichtigungErkennung` ↔ `push/domain/Empfaengerwahl`, `push/application/LaufMeldeService` | |
| D3 | **Ergebnis eines Laufs neu rechnen.** Der Aufruf `NightRunOutcome.of(…)` mit elf Argumenten steht wortgleich in zwei Klassen von `benachrichtigung`. „Wartet auf Menschen“ ist in `Meldegrund` privat und zweimal nachgeschrieben. „Verstummt“ wird im Mail-Handler anders hergeleitet als in `Meldegrund`. | `BenachrichtigungErkennung:210`, `BenachrichtigungMailHandler:238`, `BenachrichtigungVersand:171` | |
| D4 | **„Lauf ist beendet oder von Hand geschlossen“** (`complete` gegen `closedAt`) steht fünfmal. | `nightrun/domain/NightRunOutcome:236`, `Meldegrund:149`, `MobilerLauf:66`, `RunnerLage:159`, `benachrichtigung/application/BenachrichtigungVersand:165` | ✔ |
| D5 | **Sichtbarkeit von Reparaturkarten.** Zentral in `card/application/Anbietersicht`, unabhängig nachgebaut in `BenachrichtigungErkennung` (eigene Namensliste, eigene Verknüpfung `TICKET_READ` und `REPAIR_READ`). Die Prüfung unmittelbar vor dem Versand in `BenachrichtigungMailHandler:197` fragt nur `TICKET_READ`. | wie genannt | ✔ |
| D6 | **Mailversand.** Sechs eigene Sender ohne gemeinsame Basis; jeder liest `manban.mail.enabled`, Absender und Produktname selbst und baut `SimpleMailMessage` selbst. Bei abgeschaltetem Versand werfen zwei, die übrigen schreiben nur ins Log. | `auth/infrastructure/mail/JavaMailLoginCodeMailer`, `JavaMailAdminNotificationMailer`, `project/infrastructure/mail/JavaMailInvitationMailer`, `card/infrastructure/mail/JavaMailZuweisungsMailer`, `backup/infrastructure/mail/BackupAlertMailHandler`, `benachrichtigung/infrastructure/BenachrichtigungMailHandler` | ✔ |
| D7 | **Prüfung „ist Plattform-Admin“.** Die Schutzmethode `if (!isPlatformAdmin) throw …` steht in acht Diensten; `ProjectService` wirft dabei einen anderen Fehler als die übrigen. „Gibt es schon einen Admin“ steht wortgleich in `BootstrapService` und `LoginService`. | `card/application/StandardLabelService`, `DoneRetentionSettingService`, `auth/application/AdminService`, `attachment/application/StorageReconciliationService`, `language/application/SpracheService`, `nightrun/application/DisruptionService`, `backup/application/BackupStatusService`, `project/application/ProjectService` | |
| D8 | **Rollenmenge „trägt App-Zugang“** (Owner, Admin, Kunde) steht zweimal. | `project/application/PermissionChecker:336`, `MembershipService:355` | |
| D9 | **Die fünf Status als Liste.** Die Regel Spaltenname → Status steht einmal (`card/domain/Arbeitspaket.statusVonSpalte`). Die Aufzählung der fünf Werte steht fünfmal, mit abweichender Schreibweise („In progress“ gegen „In Progress“). Dazu rohe Status-Zeichenketten in `nightrun` und `entscheidungskette`. | `card/domain/CardStatus`, `board/application/BoardService` (`DEFAULT_COLUMNS`), `kanbancompat/application/KanbanCompatService` (`COLUMNS`), `fremdboard/domain/StatusLabels`, `fremdboard/domain/FremdStatus` | |
| D10 | **Rückzug einer Karte** (In Progress → Ready oder Backlog) steht zweimal. | `nightrun/domain/NacharbeitSignale:30`, `entscheidungskette/domain/Umsetzungsversuche:63` | |
| D11 | **Median und Perzentil.** Zwei eigene Rechnungen neben `common/Quantil`, mit zwei Rundungsregeln. Das 85-%-Quantil wird nur noch interpoliert in `KostenVoraussage` über `Quantil` gerechnet; die Rang-Rechnung in `AlterErmittlung` entfiel mit der Platte „Alter in Arbeit“ (Issue #2451). | `common/Quantil`, `deployment/domain/Median`, `nightrun/domain/ModellvergleichErmittlung:259` | ✔ |
| D12 | **Herkunftszeilen lesen** („Plan: #N“, „Fachliche Quelle: #N“) – derselbe reguläre Ausdruck in zwei Modulen. Dazu fünfmal `trim().toLowerCase()` für E-Mail-Adressen und zweimal der Hash darüber, der beim Anfordern und Einlösen des Login-Codes übereinstimmen muss. | `card/application/KartenKetteLeser:300`, `entscheidungskette/domain/Dokumentzeilen:18`; `auth/application/RegisterUserService`, `RequestLoginCodeService`, `LoginService`, `project/application/MembershipService`, `ProjectService` | ✔ |

Zu D5: Ob die fehlende Abfrage von `REPAIR_READ` vor dem Versand eine Lücke ist, ist eine
**Vermutung**. Sie wäre es nur, wenn jemand das Recht zwischen Erkennung und Versand verliert.
Der Punkt gehört zur Sicherheit, nicht zur Architektur, und sollte für sich geprüft werden.

**Frontend und Skripte – 12 bestätigte Doppelungen**

| # | Fachregel | Stellen | ✔ |
|---|---|---|---|
| F1 | **Rechte aus dem Rollennamen.** Der Client leitet Rechte selbst ab (`role !== 'VIEWER'`, `role !== 'CUSTOMER'`), obwohl die Matrix im Server als Daten liegt (`project/domain/Permission`, Tabelle `role_permission`) und über `/api/roles/matrix` ausgeliefert wird. | `frontend/src/lib/roles.ts:9-40`, benutzt in `lib/useProjectRole.ts`, `layout/navItems.ts`, `pages/ProjectMembersPage.tsx`, `components/FremdBoardEinstellung.tsx` | ✔ |
| F2 | **Ausgang eines Laufs → Zustand und Fehlerklasse.** Dieselbe Tabelle im Client und im Melder des Workflow-Kits. | `frontend/src/lib/nightRunErgebnisstand.ts:257-448`, `.claude/kit/board/melder.mjs` | |
| F3 | **Rangfolge des Laufergebnisses** (rot vor gelb vor grau). Der Kommentar sagt es selbst: „Dieselbe Rangfolge wie NightRunOutcome im Server“. | `frontend/src/lib/leitstand.ts:108-139`, `nightrun/domain/NightRunOutcome` | ✔ |
| F4 | **Spaltenname → Status, „ist fertig“.** Laut Kommentar eine „wortgleiche Nachbildung“ der Serverregel. | `frontend/src/lib/columnMeta.ts:56-63`, `lib/ideeTitel.ts:26`, Server: `card/domain/Arbeitspaket` | ✔ |
| F5 | **Drei Regeln im Client, die Spaltennamen einordnen** – Teilwort „done“, Teilwort-Kette, exakter Vergleich. Ein Name wie „not done“ fällt je nach Stelle anders aus. | `lib/columnMeta.ts:7`, `lib/statusColors.ts:72-83`, `lib/columnMeta.ts:61` | |
| F6 | **Weitere Serverregeln im Client:** Gleichzeitigkeit, geschätzte Ersparnis, Tagesgrenze 12 Uhr (die im Server ebenfalls zweimal steht: `nightrun/domain/NightRunPeriod`, `card/domain/Prognosetag`), Titelgrenze 300 an vier Stellen. | `lib/gleichzeitigkeit.ts`, `lib/nightRunHandoff.ts:200`, `lib/verbrauchZeitraum.ts:65`, `lib/ideeTitel.ts:11`, `lib/specImport.ts:18`, `components/CardFields.tsx:190`, `components/NewCardModal.tsx:319` | |
| F7 | **Höchste Kosten eines Laufs** – in derselben Fußzeile zweimal aus verschiedenen Quellen gerechnet, die Summe auf einem dritten Weg. | `pages/NightRunPage.tsx:1243`, `:2294`, `:1479` | |
| F8 | **Datum und Dauer formatieren.** Neben `i18n/format.ts` sieben Stellen mit eigenem `Intl.DateTimeFormat`, zwei wortgleiche Hilfsfunktionen `zeitpunkt`, und die Laufdauer wird am Schreibtisch anders gebildet als auf dem Telefon. | `lib/leitstand.ts:30,342`, `lib/codeanalyse.ts:21`, `lib/verbrauchZeitraum.ts`, `components/Entscheidungskette.tsx:407`, `components/nachtlauf/KartenAnlaeufe.tsx:82`, `pages/mobil/*` | |
| F9 | **Farbwerte der Zustände.** Dieselben Hex-Werte in `statusColors.ts` und `theme.ts`; die Zuordnung Zustand → Farbe steht dreimal. | `lib/statusColors.ts:40-60`, `theme.ts:167,340`, `lib/leitstand.ts:44`, `nachtlaufDesign.ts:182` | ✔ |
| F10 | **Zweite Design-Quelle.** `nachtlaufDesign.ts` führt eigene Farben und Schriften neben `theme.ts`; benutzt wird sie nur noch von einer Komponente. | `frontend/src/nachtlaufDesign.ts`, `components/nachtlauf/NachtlaufAnteilsbalken.tsx` | |
| F11 | **Board-Zugriff per HTTP.** Vier eigenständige Wege mit eigener Token- und Fehlerbehandlung, ein fünfter mit eigener Token-Auflösung. `cli/tbx.mjs` nennt den Kit-Adapter selbst „Zwilling“ – geteilter Code ist es nicht. | `cli/tbx.mjs:190-507`, `.claude/kit/board/adapter.mjs`, `scripts/sync-sonar-issues-to-board.mjs:250`, `frontend/src/api/client.ts`, `scripts/mutationskarten.mjs:313` | ✔ |
| F12 | **Liegezeit und Kartenschreiben der Prüftreiber.** `LIEGEZEIT_TAGE = 7` steht dreimal; `liegezeitPruefen` und `kartenSchreiben` fast zeichengleich in zwei Treibern. | `scripts/mutationskarten.mjs:32`, `scripts/mutationspruefung.mjs:89,1371-1435`, `scripts/abdeckungspruefung.mjs:40,160-205` | ✔ |

Zu F2 und F11: Eine der beiden Seiten liegt jeweils im Workflow-Kit (`.claude/kit/`), das hier nur
als Kopie vorliegt und nicht versioniert ist. Diese Doppelungen lassen sich nicht allein in diesem
Repo auflösen.

**Vermutungen – Indiz vorhanden, nicht belegt (9)**

- Kosten je Vorhaben werden auf zwei Wegen summiert (`NightRunUsageService:297`,
  `VorhabenKostenService:330`) – ähnliche Frage, anderer Zeitraum.
- Verweildauer aus zwei Historien: `CardCycleTimeService` über Spaltenwechsel,
  `BoardFlussService` über Statusaufenthalte.
- Drei Wochenlogiken (`common/Wochenfenster`, `codeanalyse/domain/Kalenderwochen`,
  `nightrun/domain/NightRunPeriod`); die Zahl 12 ist doppelt geführt.
- Zwei Abfragen für die jüngste Veröffentlichung in `JdbcDeploymentStore`.
- Einmal-Tokens: zwei Zufallsgeneratoren, vier eigene Ablaufprüfungen; nur der Hash ist gemeinsam.
- `NightRunPage.tsx` hat rund 80 lokale Hilfsfunktionen; ob sie Serverrechnungen wiederholen, ist
  nicht abgeglichen.
- `lib/leitstand.ts:573` (`paketZaehlung`) beruft sich auf eine Zählregel des Servers.
- `lib/nightRunLog.ts` und `lib/nightRunErgebnisstand.ts` deuten dieselbe Lage auf zwei Wegen –
  gewollt, aber jede neue Ausgangsart muss in beide.
- `lib/boardOps.ts:69` baut die Positionsrechnung des Servers für die Sofortanzeige nach.

**Geprüft und verworfen:** Der Meldegrund selbst, die Zuordnung Spaltenname → Status im Server,
die Label-Namen (`common/KitNamen`), der Monatsbudget-Verbrauch, die jüngste Vorschau (Port und
ein Adapter) und das Verschieben von Karten im Client stehen je genau einmal. Die Schlüssel der
beiden Wörterbücher hält der Compiler gleich (`en` ist als `Woerterbuch` typisiert).

**Muster hinter den Funden:**

- **Im Backend entstehen Doppelungen an Modulgrenzen ohne Schnittstelle** (D1–D5): Wo `nightrun`
  und `accesstoken` keine fertige Antwort anbieten, schreibt der Aufrufer die Regel ab.
- **Im Frontend entstehen sie dort, wo der Server einen Wert nicht mitliefert** (F1–F6): Der
  Client rechnet nach und merkt es in Kommentaren selbst an.

---

## 6. Baseline-Kennzahlen

Diese Zahlen sind der Vergleichsmaßstab. Sie gelten für Commit `185c4c3f`.

| Kennzahl | Wert | Quelle |
|---|---|---|
| **Zyklen Backend** – Module / Pakete / Klassen | **0 / 0 / 0** | 2.1 |
| **Zyklen Frontend** – Dateien / Ordner | **1 / 1** (Dateizyklus nur über `import type`) | 2.2 |
| **Versteckte Zyklen über SQL** | **3** | 3.3 |
| **Grenzverletzungen Backend, Klassenkanten** | **62** = 24 auf fremdes `domain` (G1–G4) + 29 über Fassadensignatur (G5) + 1 Web auf Web (G6) + 8 Paare SQL auf fremde Tabelle (G7–G13) | 3.1–3.3 |
| davon nach Ursachen gezählt | **13** (G1–G13) | 3 |
| Module mit Fan-in > 0 ohne Schnittstellenregel | **4** | 3.4 |
| **Rückwärtskanten Frontend** (`api → lib`, `lib → auth`, `lib → components`) | **7** | 2.2 |
| Module / Kanten zwischen Modulen | 22 / 93 | 2.1 |
| Größtes Modul | `card`, 144 Klassen | 2.1 |
| Größte Fassade | `card`, 20 Typen | 3.5 |
| Höchster Fan-out einer Frontend-Datei | 50 (`CardDetailModal.tsx`) | 2.2 |
| **Größte Dateien** (Produktion) | `NightRunPage.tsx` 3 599 · `i18n/de.ts` 2 554 · `CardDetailModal.tsx` 2 542 · `i18n/en.ts` 2 395 · `scripts/mutationspruefung.mjs` 2 077 · `BoardView.tsx` 1 565 | 4 |
| Größte Java-Dateien | `KanbanCompatController` 1 000 · `NightRunRepositoryAdapter` 916 · `NightRunService` 880 · `KanbanCompatService` 834 | 4 |
| Dateien über 500 Zeilen | Backend 16 von 929 · Frontend 20 von 239 | 4 |
| Dateien über 1 000 Zeilen | Frontend 7 · Skripte 1 · Backend 0 | 4 |
| Median Zeilen je Datei | Backend 46 · Frontend 95 | 4 |
| Größte Testdatei | `NightRunPage.test.tsx`, 8 050 Zeilen | 4 |
| **Fachliche Doppelungen, bestätigt** | **24** (Backend 12, Frontend und Skripte 12) | 5.2 |
| Fachliche Doppelungen, Vermutung | 9 | 5.2 |
| **Textuelle Doppelung** | Backend 6,9 % (2 713 Zeilen) · Frontend 0,3 % (86) · Skripte 0,6 % (38) | 5.1 |
| Architekturtests | 43 | 9 |

Vorsicht beim späteren Vergleich: Die 24 fachlichen Doppelungen sind das Ergebnis einer Suche
entlang einer Verdachtsliste, keine vollständige Zählung. Eine höhere Zahl beim nächsten Lauf kann
auch nur heißen, dass gründlicher gesucht wurde. Belastbar vergleichbar sind die Zeilen aus den
Abschnitten 2 bis 4 und 5.1.

---

## 7. Zielbild

Kein Neubau. Das Backend hat die richtige Form; das Zielbild fasst die 22 Technik-Module zu
Fachbereichen zusammen, gibt jedem eine erklärte Schnittstelle und überträgt dieselbe Ordnung auf
das Frontend.

### 7.1 Backend: acht Fachbereiche über den bestehenden Modulen

Die Module bleiben als Pakete bestehen. Neu ist die Ebene darüber, an der die Regeln hängen.

| Fachbereich | Module heute | Schnittstelle nach außen | Darf kennen |
|---|---|---|---|
| **Plattform** | `common`, `outbox`, `ratelimit`, `language`, `backup`, `config` | `OutboxWriter`, `OutboxHandler`, `RateLimiter`, `SpracheQuelle`, `UebersetzbareMeldung`, `ApiVertrag` | nichts Fachliches |
| **Identität** | `auth`, `accesstoken` | `UserLookup`, `PlatformAdminChecker`, `VorschauKontextLeser`, `KanbanPrincipal`, Ereignisse `KontoGesperrtEvent` | Plattform |
| **Projekt** | `project` | `PermissionChecker`, `ProjectService`, `Permission`, Ereignisse `ProjectCreatedEvent`, `MitgliedRolleVerlorenEvent` | Identität |
| **Board-Arbeit** | `board`, `card`, `comment`, `attachment` | die acht Karten-Dienste, `BoardService`, `CommentService`, `AttachmentService`, je mit eigenen Sicht-Records | Projekt, Identität |
| **Fluss** *(neu als eigenes Paket)* | heute in `card` | `BoardFlussService`, `CardCycleTimeService`, `VorhabenPrognoseService` | Board-Arbeit (nur lesend) |
| **Läufe und Kosten** | `nightrun`, `entscheidungskette`, `deployment`, `codeanalyse` | Lese-Sichten für Läufe (`LaufSicht`, `LaufMeldung`), Meldewege mit primitiven Werten | Board-Arbeit, Projekt |
| **Benachrichtigung** | `benachrichtigung`, `push`, Mail-Pakete | Abos und Einstellungen; hört auf Ereignisse und Lese-Sichten | Läufe (nur über Sichten), Projekt |
| **Anbindung** | `kanbancompat`, `fremdboard`, `anbieter` | HTTP-Verträge | alles darunter, nur über Fassaden |

Regeln des Zielbilds:

1. **Jedes Modul mit Fan-in > 0 hat eine Whitelist.** Heute fehlt sie für `accesstoken`, `comment`,
   `nightrun`, `attachment`.
2. **Kein Modul liest ein fremdes Domänenmodell.** `nightrun` gibt an `benachrichtigung` und `push`
   eine Meldesicht heraus (ein Record mit Lauf, Ausgang, Grund, Verbrauch), statt `NightRun` und
   `NightRunItem` zu zeigen.
3. **Jede Tabelle hat genau ein Modul als Besitzer.** Ein fremdes Modul liest über einen Port des
   Besitzers. Die Ausnahmen von heute stehen in einer Bestandsliste, die nur kürzer werden darf.
4. **Fassaden zeigen keine Domänentypen in ihren Signaturen.** `PermissionChecker.require` gibt
   nichts zurück oder eine eigene Sicht.
5. **Einstellungen liegen bei dem Fachbereich, der sie auswertet.** Kit-Strenge, Prüfung vor Ready
   und Monatsbudget wandern aus `project` zu den Läufen. Die Spalten dürfen an der Projektzeile
   bleiben; es wandert der Port, nicht die Daten.

Ob ein Schnitt in Maven-Module sinnvoll ist, lässt diese Analyse offen. Die Paketgrenzen mit
ArchUnit reichen, solange die Regeln vollständig sind – und kosten nichts im Build.

### 7.2 Frontend: Fachordner statt Technikordner

```
frontend/src/
├── app/            App.tsx, Routen, AppShell, theme, Design-Quellen
├── shared/         api/client.ts, i18n-Kern, allgemeine Bausteine und Helfer
└── features/
    ├── board/      Board, Spalten, Karte, Kartendetail, Vorhaben
    ├── laeufe/     Lauf-Seite, Leitstand, Plattform-Leitstand, Kosten
    ├── projekt/    Projekte, Mitglieder, Rollen
    ├── zugang/     Anmeldung, Registrierung, Profil
    ├── verwaltung/ Administration, API-Übersicht
    └── anbieter/
```

Jeder Fachordner hat dieselbe innere Form: `api/` (Aufrufe und Typen), `lib/` (reine Logik),
`components/`, `pages/`, `i18n/` (eigener Wörterbuch-Ausschnitt) und eine `index.ts` als einzige
Tür nach außen.

Regeln: `features/*` importiert aus `shared` und `app/theme`, nie aus einem anderen Fachordner an
dessen `index.ts` vorbei. `shared` importiert nichts aus `features`. `api` importiert weder `lib`
noch `components`.

---

## 8. Refaktorisierungsplan

Sortiert nach Nutzen im Verhältnis zum Risiko. Jeder Schritt ist für sich auslieferbar.

### Schritt 1 – Den heutigen Stand als Gate einfrieren

- **Was:** Die Regeln aus Abschnitt 9 einführen, jeweils mit dem Ist-Zustand als Bestandsliste:
  Whitelists für `accesstoken`, `comment`, `nightrun`, `attachment`; `domain ist modulintern` für
  `nightrun` und `comment` mit den 24 Kanten G1–G4 als benannte Ausnahmen; Besitzerprüfung für
  Tabellen mit den acht Paaren G7–G13; Importregeln im Frontend mit den sieben Rückwärtskanten als
  Ausnahmen.
- **Nutzen:** Ab hier wird nichts mehr schlechter. Jede weitere Ausnahme ist eine sichtbare
  Entscheidung.
- **Risiko:** sehr gering. Es ändert sich kein Produktivcode, nur Tests und Lint-Konfiguration.
- **Absicherung:** Die neuen Regeln sind selbst die Tests; der bestehende `ArchitectureTest` zeigt
  das Muster.

### Schritt 2 – Meldesicht für Läufe

- **Was:** `nightrun.application` gibt über `BenachrichtigbareLaeufe` und `MeldbareLaeufe` einen
  Record statt der Domänentypen heraus. Der Record trägt das fertige Ergebnis, „wartet auf
  Menschen“ und „verstummt“ schon mit, damit niemand sie nachrechnet (D3, D4). `benachrichtigung` und `push` rechnen nur noch auf diesem
  Record. `benachrichtigung` bekommt seine Werte aus eigener Konfiguration statt aus
  `NightRunProperties`.
- **Nutzen:** 22 der 24 Domänenkanten verschwinden (G1, G2), und mit ihnen die Doppelungen D3
  und D4. `nightrun.domain` kann sich ändern,
  ohne zwei andere Module zu brechen – und `nightrun` ist nach `card` das meistgeänderte Modul der
  letzten 90 Tage (448 gegenüber 466 Dateiänderungen).
- **Risiko:** mittel. Rein mechanische Übersetzung, aber in Code, der Mails und Push-Nachrichten
  verschickt.
- **Absicherung:** die bestehenden Tests von `benachrichtigung` und `push`, dazu Abdeckungs- und
  Mutationsprüfung. Die Ausnahmen aus Schritt 1 werden gestrichen; bleiben sie nötig, ist der
  Schritt nicht fertig.

### Schritt 3 – `NightRunPage.tsx` in einen Fachordner zerlegen

- **Was:** Die Seite (3 599 Zeilen, 46 Importe) in `features/laeufe` überführen: zuerst reine
  Logik nach `lib`, dann Abschnitte der Seite als eigene Komponenten, zuletzt die Tests den neuen
  Dateien zuordnen. Mehrere kleine Pakete, jedes für sich grün.
- **Nutzen:** Der größte Hotspot des Projekts wird in Stücke geteilt, an denen parallel gearbeitet
  werden kann. Die Mutationsprüfung, die nach geänderten Dateien schneidet, wird schneller und
  genauer.
- **Risiko:** mittel. Viel bewegter Code, aber kein neues Verhalten.
- **Absicherung:** `NightRunPage.test.tsx` (8 050 Zeilen) prüft das Verhalten durch die Seite
  hindurch und bleibt beim Zerlegen zunächst unverändert stehen. Dazu 100 % Abdeckung als Gate.
- **Danach nach demselben Muster:** `CardDetailModal.tsx`, `BoardView.tsx`.

### Schritt 4 – Wörterbücher nach Fachbereichen teilen

- **Was:** `i18n/de.ts` und `i18n/en.ts` in Ausschnitte je Fachbereich teilen, die
  `woerterbuch.ts` wieder zusammensetzt. Schlüssel und Texte bleiben gleich.
- **Nutzen:** Die beiden Dateien, die jede Oberflächenarbeit anfasst (je 80 Commits in 90 Tagen),
  hören auf, Treffpunkt paralleler Sitzungen zu sein.
- **Risiko:** gering. Reines Umsortieren; der TypeScript-Compiler findet jeden fehlenden Schlüssel.
- **Absicherung:** `tsc` im strikten Modus – `en` ist als `Woerterbuch` typisiert, ein fehlender
  oder überzähliger Schlüssel bricht den Build –, dazu die Tests der Seiten und
  `sprachwaechter.test.ts`.

### Schritt 5 – SQL-Zugriffe auf fremde Tabellen über Ports führen

- **Was:** Zuerst die drei versteckten Zyklen G7–G9: Die Abfrage wandert in die Infrastruktur des
  Moduls, dem die Tabelle gehört, und wird über den Port angeboten, den der Aufrufer schon
  definiert. Danach G10–G13 dort, wo ein Join nicht aus Leistungsgründen nötig ist.
- **Nutzen:** Ein Modul kann sein Tabellenschema ändern, ohne dass eine fremde Abfrage bricht. Die
  Zyklenfreiheit gilt dann auch in der Datenbank.
- **Risiko:** mittel bis hoch. Abfragen in heißen Lesepfaden (Kartenliste, Spaltenzähler) können
  langsamer werden, wenn aus einem Join zwei Abfragen werden.
- **Absicherung:** die Testcontainers-Integrationstests der Adapter; für die Lesepfade vorher und
  nachher messen (`perf/`). Wo der Join bleiben muss, bleibt er als benannte Ausnahme stehen.

### Kleine Schnitte, die nebenher gehen

Jeder ist eine Sache von einer Karte und braucht keinen Plan:

- Eine gemeinsame Auflösung für den Token-Principal in `accesstoken.application` ersetzt die sechs
  Kopien aus D1 – nachdem entschieden ist, ob „nur Projekt“ und „Projekt und Board“ zwei gewollte
  Regeln sind.
- Ein gemeinsamer Mail-Sender ersetzt die sechs aus D6 und legt fest, was bei abgeschaltetem
  Versand geschieht.
- `LIEGEZEIT_TAGE`, `liegezeitPruefen` und `kartenSchreiben` ziehen in ein Modul, das beide
  Prüftreiber einbinden (F12).
- `PermissionChecker.require` und `requireMembership` geben nichts mehr zurück (G5, 29 Kanten).
- `PatAuthenticationFilter.AUTHORITY` wandert nach `accesstoken.application` (G6).
- Die Typen `NightRunErrorClass`, `NightRunMode`, `NightRunState`, `NightRunStuck` wandern von
  `lib/nightRunLog.ts` nach `api/nightRuns.ts`; der Typ `Crumb` von `components/Breadcrumbs.tsx`
  nach `lib`. Damit sind der Dateizyklus und zwei Rückwärtskanten weg.
- `theme.ts` und `nachtlaufDesign.ts` ziehen aus der Wurzel in einen eigenen Ordner. Damit
  verschwinden 55 Kanten `components → (Wurzel)` und der größte Teil des Ordnerkreises.

---

## 9. Architekturregeln als Gate

Vorhanden sind 43 ArchUnit-Tests (`ArchitectureTest` 34, `PortWhitelistArchitectureTest` 9). Sie
laufen im Paketlauf des Backends. Die folgenden Regeln ergänzen sie.

| # | Regel | Werkzeug | Stufe | Bestand heute |
|---|---|---|---|---|
| R1 | Jedes Modul, das ein anderes Modul benutzt, hat eine Whitelist für sein `application`-Paket. Ein Meta-Test leitet die Liste der Module aus dem Klassengraph ab, damit ein neues Modul nicht vergessen wird. | ArchUnit | Paket | 4 Module ohne Whitelist |
| R2 | Kein Modul hängt am `domain`-Paket eines anderen Moduls. Eine allgemeine Regel statt einer je Modul; Ausnahme bleibt `project.domain.Permission`. | ArchUnit | Paket | 24 Kanten als Ausnahme |
| R3 | Kein öffentlicher Typ einer Fassade nennt in seinen Signaturen einen Typ aus einem `domain`-Paket. | ArchUnit (eigene `ArchCondition` über Parameter- und Rückgabetypen) | Paket | 2 Methoden |
| R4 | Kein Zugriff von `web` auf `web` eines anderen Moduls, ausgenommen `config` und `common.web`. | ArchUnit | Paket | 1 Kante |
| R5 | Jede Tabelle hat einen Besitzer. Kein SQL-Literal eines Moduls nennt eine Tabelle eines anderen. Die Zuordnung Tabelle → Modul steht in einer Datei neben dem Test. | eigener JUnit-Test, der Quellen und Migrationen liest | Paket | 8 Paare als Ausnahme |
| R6 | Fachbereiche sind zyklusfrei und kennen nur die Bereiche unter sich (Tabelle in 7.1). | ArchUnit `layeredArchitecture` oder `slices` über eine Bereichszuordnung | Paket | heute erfüllt (**Vermutung**: nicht gegen die Tabelle gemessen) |
| R7 | Frontend: keine Importzyklen zwischen Dateien, `import type` eingeschlossen. | `dependency-cruiser` (`no-circular`) | Paket | 1 |
| R8 | Frontend: `api` importiert nicht aus `lib`, `components`, `pages`; `lib` nicht aus `components`, `pages`; später: kein Fachordner an der `index.ts` eines anderen vorbei. | `dependency-cruiser` (`forbidden`), ersatzweise ESLint `no-restricted-imports` – das braucht kein neues Paket | Paket | 7 Kanten als Ausnahme |
| R9 | Obergrenze für Dateilängen: 600 Zeilen im Frontend, 500 im Backend. Bestehende Überschreiter stehen mit ihrer heutigen Länge in einer Liste und dürfen nur schrumpfen. | ESLint `max-lines`, Checkstyle `FileLength` | Paket | 20 Dateien im Frontend, 16 im Backend |
| R10 | Doppelter Code ab 100 Token bricht den Lauf; die Controller mit ihren Annotationen sind anfangs ausgenommen. | PMD-CPD (`maven-pmd-plugin:cpd-check`, PMD ist schon im Build), `jscpd` für das Frontend | Push | nicht mit diesem Werkzeug gemessen |
| R11 | Der Abhängigkeitsbericht dieser Analyse läuft als Skript und schreibt die Kennzahlen aus Abschnitt 6 in eine Datei. Steigt eine Zahl, ist der Lauf rot. | `jdeps` plus Skript unter `scripts/` | Push | Abschnitt 6 |

Hinweise:

- **R7, R8 und R10 für das Frontend brauchen ein neues Entwicklungspaket** (`dependency-cruiser`,
  `jscpd`). R8 geht ohne.
- **R9 ist die Regel mit der größten Wirkung auf die Hotspots.** Sie verhindert, dass die nächste
  Seite auf 3 000 Zeilen wächst.
- **Jede Regel beginnt mit einer Bestandsliste, die nur kürzer werden darf.** Das ist dasselbe
  Muster wie bei der Mutationsprüfung und der Abdeckung: Ziel und Sperrschwelle getrennt.
- **Die Prüfungen stehen in `.claude/workflow.config.json`.** Die Aufnahme dort ist eine
  Entscheidung für Manne, kein Teil dieser Analyse.

---

## Anhang: So wurde gemessen

Zum Wiederholen des Vergleichs, jeweils im Wurzelverzeichnis des Projekts:

```bash
# Backend-Abhängigkeiten (vorher: mvn -Dskip.frontend=true compile)
jdeps -verbose:class -e 'org\.mwolff\.manban\..*' target/classes

# Änderungshäufigkeit
git log --format= --name-only | grep -v '^$' | sort | uniq -c | sort -rn
git log --since='90 days ago' --format= --name-only | grep -v '^$' | sort | uniq -c | sort -rn
```

Die Auswerteskripte (Zyklensuche, SQL-Besitzerprüfung, Frontend-Graph, Klon-Suche) lagen nur im
Arbeitsverzeichnis der Sitzung und sind nicht Teil des Repos. Regel R11 schlägt vor, sie als
Projektskript aufzunehmen; erst dann ist die Baseline auf Knopfdruck wiederholbar.
