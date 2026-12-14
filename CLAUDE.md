# CLAUDE.md — Projekt-Standards

Diese Datei ist der Einstiegspunkt für alle Engineering-Regeln in diesem Projekt. Sie definiert den Mindeststandard — Abweichungen sind Fehler und müssen vor dem Abschluss einer Aufgabe korrigiert werden.

---

## 🎯 Schnelleinstieg

- **Neu im Projekt?** Lies diese Datei + [CLAUDE-workflow.md](.claude/CLAUDE-workflow.md).
- **Java/Spring-Backend arbeiten?** → [CLAUDE-java.md](CLAUDE-java.md)
- **React-Frontend arbeiten?** → [CLAUDE-react.md](CLAUDE-react.md)
- **Farben, Radien, Tiefe im Frontend?** → [CLAUDE-design.md](CLAUDE-design.md)
- **Security?** → [CLAUDE-security.md](CLAUDE-security.md)
- **Plan-Mode / Git / Issue-Workflow?** → [CLAUDE-workflow.md](.claude/CLAUDE-workflow.md)

---

## 📚 Guide-Familie

| Guide | Fokus | Wiederverwendbar |
|---|---|---|
| **CLAUDE.md** (diese Datei) | Projekt-Übersicht + Pflichtchecks | ❌ Projekt |
| [CLAUDE-java.md](CLAUDE-java.md) | Java 25, Spring Boot 3, TDD, Coverage, Mutationstests | ✅ Allgemein |
| [CLAUDE-react.md](CLAUDE-react.md) | React 18, Vite, TypeScript, MUI, Lazy Loading, ESLint/A11y | ✅ Allgemein |
| [CLAUDE-design.md](CLAUDE-design.md) | Palette, Font, Radien, Tiefe, Kontrast des Leitstands | ❌ Projekt |
| [CLAUDE-security.md](CLAUDE-security.md) | Spring Security, JPA, Frontend-XSS, Secrets, Session-/Token-Handling | ✅ Allgemein |
| [CLAUDE-workflow.md](.claude/CLAUDE-workflow.md) | 9-Schritte-Workflow, Issues, Git, Pflichtchecks | ✅ Allgemein |

---

## 🌐 Projektkontext

**Ziel:** **kanban-kit** (Repo `manban`) — ein self-hostbares, mandantenfähiges Kanban-Board als schlanke Trello-Alternative zum Selbstbetreiben. Projekte, Boards mit konfigurierbaren Spalten, Karten mit Markdown, Vorhaben, Datei-Anhänge (Bild-/PDF-Vorschau) und eine rollenbasierte Rechteverwaltung (Projekt- und Plattform-Rollen). UI im Stil eines Dashboards: linke Navigation, rechter Inhaltsbereich.

**Stack:**

| Schicht | Technologie |
|---|---|
| Backend-Sprache | Java 25 (LTS) |
| Backend-Framework | Spring Boot 3.5, Spring Data JPA, Spring Web |
| Build (Backend) | Maven (inkl. `frontend-maven-plugin` für den Vite-Build) |
| Datenbank | PostgreSQL 16 |
| Objektspeicher | SeaweedFS (S3-kompatibel) für Datei-Anhänge |
| Schema-Migrationen | Flyway (`db/migration/V<n>__…sql`) |
| Test (Backend) | JUnit 5, AssertJ, Mockito, Testcontainers, ArchUnit, PIT |
| Frontend-Sprache | TypeScript (`strict: true`) |
| Frontend-Framework | React 18, React Router 7 |
| Frontend-Build | Vite 5 |
| UI-Library | Material UI 6 (MUI) + Emotion |
| Test (Frontend) | Vitest + React Testing Library |
| Containerisierung | Docker (Multi-Stage: Node + Maven + JRE), Docker Compose |
| Reverse-Proxy | Caddy 2 (automatisches TLS, `https://localhost` bzw. `MANBAN_DOMAIN`) |
| Identity / Auth | Eigenes E-Mail/Passwort-Auth mit Session-Cookies (kein Keycloak/OIDC) |

**Verbindung Frontend↔Backend:** Im Dev leitet der Vite-Dev-Server (`:5173`) `/api/*` an Spring Boot auf `:8080` weiter. In Produktion serviert Spring Boot den React-Build aus `classpath:/static/` (SPA-Forwarding über [`SpaWebConfig`](src/main/java/org/mwolff/manban/config/SpaWebConfig.java)); davor liegt Caddy als Reverse-Proxy mit TLS. Eine Origin, kein CORS.

**Identity / Auth:** Authentifizierung ist projekteigen — kein externer Identity-Provider. Registrierung mit E-Mail-Verifikation, Passwort-Reset per Token/Mail, ein per Bootstrap-Token angelegter erster Plattform-Admin, sowie signierte Session-Tokens (HttpOnly-Cookie). Für den Kanban-kompatiblen Ingest ohne Login gibt es projektgebundene Access-Tokens (`accesstoken` + `kanbancompat`). Autorisierung ist rollenbasiert: **Projekt-Rollen** (RBAC pro Projekt) plus **Plattform-Admin**. Rollen- und Rechte-Matrix: [docs/rollen-und-rechte.md](docs/rollen-und-rechte.md).

---

## 📂 Projektstruktur

```
/
├── CLAUDE*.md                          # Guide-Familie (Workflow-Guide unter .claude/)
├── pom.xml                             # Maven-Konfiguration (inkl. frontend-maven-plugin)
├── Dockerfile, docker-compose.yml      # Multi-Stage-Image + lokale Composition (Postgres, Objektspeicher, Caddy)
├── Caddyfile                           # Reverse-Proxy + automatisches TLS
├── .env.example                        # DB-, Objektspeicher- und App-Konfig-Vorlage
├── .claude/workflow.config.json        # issueTracker: toolbox — Issues auf dem Board https://kanban.mwolff.org (node .claude/kit/board.mjs)
├── src/main/java/org/mwolff/manban/    # Backend (je Modul: domain/application/web/infrastructure)
│   ├── ManbanApplication.java
│   ├── auth/                           # Registrierung, Login, Session, Passwort-Reset, Bootstrap-Admin
│   ├── project/                        # Projekte, Mitgliedschaften, RBAC (Projekt-Rollen)
│   ├── board/                          # Boards + konfigurierbare Spalten
│   ├── card/                           # Karten, Vorhaben, Abhängigkeiten, Done-Retention-Job
│   ├── comment/                        # Kommentare an Karten
│   ├── attachment/                     # Datei-Anhänge (Objektspeicher, Bild-/PDF-Vorschau)
│   ├── accesstoken/                    # Projektgebundene API-/Ingest-Tokens
│   ├── kanbancompat/                   # Kanban-kompatibler Ingest (Token→Board-Binding)
│   ├── config/                         # SpaWebConfig (SPA-Forwarding)
│   └── common/                         # SecureTokens, gemeinsame Token-Utilities
├── src/main/resources/                 # application.yml + Flyway-Migrationen
│   └── db/migration/                   # V1__baseline.sql … (Flyway-Konvention, Postgres)
├── src/test/java/org/mwolff/manban/    # Tests (*Test = Unit/Slice, *IT = Testcontainers-Integration)
└── frontend/                           # React-App
    ├── package.json, vite.config.ts, tsconfig*.json
    ├── index.html
    └── src/
        ├── main.tsx, App.tsx, theme.ts
        ├── auth/                       # AuthContext (Session-basiert)
        ├── layout/                     # navItems
        ├── components/                 # geteilte UI-Bausteine (AppShell, BoardView, Modals, …)
        ├── pages/                      # Routen-Komponenten (Projects, Boards, Vorhaben, Admin, Auth-Seiten)
        ├── routes/                     # ProtectedRoute
        ├── lib/                        # Frontend-Hilfsfunktionen (statusColors, boardOps, …)
        ├── api/                        # client.ts (fetch-Wrapper) + <domain>.ts
        └── test/                       # Vitest-Setup
```

---

## ✅ Pflichtchecks vor Abschluss einer Aufgabe

```bash
# Backend
mvn -Dskip.frontend=true -Djacoco.skip=true -Dit.test=OpenApiIT verify   # je Paket: Kompilieren, Unit-Tests, statische Analyse, Vertragsvergleich
mvn verify                              # beim Push: dazu Integrationstests, Abdeckungsbericht, Doku-Seite
node scripts/abdeckungspruefung.mjs     # beim Push, nach mvn verify: Urteil über die Testabdeckung, Sperrschwellen 99 % und 90 %

# Frontend
cd frontend && npm run build            # tsc + vite build
cd frontend && npm run lint             # ESLint + jsx-a11y
cd frontend && npm test                 # Vitest

# CLI
node --test cli/tbx.test.mjs            # tbx-Kommandozeilenwerkzeug

# Skripte
node --test scripts/*.test.mjs          # Projektskripte, darunter scripts/mutationspruefung.test.mjs

# Volle Prüfung im Build-Dienst (keine eigenen Pflichtprüfungen, siehe „Ort der vollen Prüfung“)
node scripts/ci-pruefung.mjs <job>      # nur von pruefung.yml aufgerufen: fährt von den Einträgen aus buildChecks, die zu <job> gehören, die neu laufenden
node scripts/ci-behalten.mjs kit-holen <ordner>   # holt das Kit am festen Commit in einen leeren Ordner; das Modul entscheidet, welche grünen Ergebnisse gelten
node scripts/ci-board.mjs <ordner>       # nur vom Job board in pruefung.yml aufgerufen: Liegezeit und Karten aus den Ergebnissen der Prüfjobs; mit abdeckung|vollauf aus ci.yml für eine Prüfung
node scripts/abdeckungspruefung.mjs liegezeit   # nur die Frist der Karten zu Abdeckungslücken, ohne Messung und ohne neue Karte
node scripts/mutationspruefung.mjs liegezeit    # dasselbe für die Karten zu Mutations-Überlebenden
node scripts/ci-ergebnisse.mjs <ordner> <commit>   # nach `push main`: Ergebnisse des Build-Diensts für den Abschlussbericht

# Doku
npm --prefix docs-site ci --no-audit --no-fund && npm --prefix docs-site run build   # Doku-Seite (VitePress), Bereich doku

# Mutationsprüfung (Bereiche frontend bzw. backend)
node scripts/mutationspruefung.mjs zuordnung frontend  # je Paket: geänderte Tests ohne Zuordnung, ohne Werkzeuglauf
node scripts/mutationspruefung.mjs zuordnung backend   # je Paket: dasselbe fürs Backend
node scripts/mutationspruefung.mjs aenderung frontend   # Stufe push: Stryker über die geänderten Dateien des Batches
node scripts/mutationspruefung.mjs aenderung backend    # Stufe push: PIT über die geänderten Klassen des Batches
node scripts/mutationspruefung.mjs vollauf backend      # Stufe push: PIT über den ganzen Bereich, Sperrschwelle 80 %

# Mutationsprüfung von Hand (etwa wöchentlich — keine Pflichtprüfung, Issue #1344)
node scripts/mutationspruefung.mjs vollauf frontend     # Handlauf: Stryker über den ganzen Bereich, Schwelle 80 %
```

**Je Paket nach Bereichen eingegrenzt.** Die Checks stehen in `.claude/workflow.config.json` (`buildChecks`)
mit Bereichen aus `checkAreas`: `backend` (`src/**`, `pom.xml`, `config/**`) →
`mvn -Dskip.frontend=true -Djacoco.skip=true -Dit.test=OpenApiIT verify` (Kompilieren, Unit-Tests, Spotless,
Checkstyle, PMD, SpotBugs und der Vertragsvergleich `OpenApiIT` — ohne die übrigen Integrationstests,
Abdeckung und Frontend-/Doku-Build) sowie `node scripts/mutationspruefung.mjs zuordnung backend`. Der
Paketlauf des Backends setzt einen laufenden Docker-Daemon voraus (zwei Container: Postgres, SeaweedFS),
auch nachts. `frontend` (`frontend/**`, `CLAUDE-design.md`) → die drei npm-Checks und
`node scripts/mutationspruefung.mjs zuordnung frontend`; `cli` (`cli/**`) →
`node --test cli/tbx.test.mjs`; `scripts` (`scripts/**`) → `node --test scripts/*.test.mjs`; `doku`
(`docs/**`, `docs-site/**`, `README.md`) → der Bau der Doku-Seite (Issue #1361), damit ein Doku-Fehler schon
beim Abschluss eines Pakets auffällt und nicht erst beim Push. Der sechste Bereich `workflow` (`.claude/**`, `CLAUDE*.md`)
hat keine eigene Prüfung: Eine Änderung nur dort löst beim Abschluss eines Pakets keine Prüfung aus. Das volle `mvn verify` (Bereiche `backend` und `doku`, inklusive
Integrationstests, Abdeckungsbericht und Doku-Seite) trägt `stufe: "push"` und läuft erst bei `push main`
und `merge production` — die Abdeckungsgrenze ist ohne Integrationstests nicht zu halten, deshalb
wandert sie mit. `node scripts/abdeckungspruefung.mjs` läuft `concurrent`, weil `mvn verify` als `upfront`
vorher fertig ist, und darf nie vor `mvn verify` laufen. Beim Abschluss eines Pakets läuft nur, was die geänderten Dateien berühren; eine Datei
ohne Bereich (etwa `Dockerfile`, `.github/`) fährt alle der Paketstufe. Ohne Bereich sind auch `RELEASING.md` und
`AGENTS.md`: Ein Doku-Paket, das eine von beiden ändert, fährt deshalb die ganze Paketstufe (Issue #2352). **Lokal laufen vor
`push main` alle Prüfungen der Paket- und Push-Stufe (vierzehn); im Build-Dienst laufen nach einem roten Lauf nur
die, deren grünes Ergebnis nicht mehr gilt (siehe „Ort der vollen Prüfung“). `merge production` wiederholt keine
davon auf dem Arbeitsrechner.** Lokal läuft jeder Eintrag zu Ende, auch nach einem Rot: Alle Einträge tragen
`gleichzeitig`, und `KIT_CHECKS_GLEICHZEITIG=1` hält sie nacheinander. Im Build-Dienst gilt das für jede neu
laufende Prüfung. Die Config ändert nur Manne.

**Ort der vollen Prüfung (Plan #2363).** Ist in `.claude/workflow.config.json` `pushCheck` gesetzt, läuft die
Push-Stufe bei GitHub: Das Kit bringt den Stand auf einen Prüfzweig (`kit-pruefung` oder
`kit-pruefung-<rechner>`), [`pruefung.yml`](.github/workflows/pruefung.yml) prüft ihn dort, und
veröffentlicht wird genau der grün geprüfte Commit. Für jede der vierzehn Prüfungen liegt dann ein grünes Ergebnis
vor, aus diesem Lauf oder behalten aus einem früheren. Ohne `pushCheck` läuft sie lokal. Die
Prüfungen je Paket bleiben in beiden Fällen lokal. Im Einzelnen:

- **Warten:** Die Sitzung, in der `push main` getippt wurde, wartet auf das Ergebnis. In einer anderen Sitzung
  kann der Mensch weiterarbeiten.
- **Nach einem roten Lauf (Plan #2414):** Der nächste Lauf behält grüne Ergebnisse, wenn sich der Bereich der
  Prüfung und die Prüfung selbst seither nicht geändert haben. Alle übrigen Prüfungen laufen neu, im Zweifel alle.
  Das entscheidet der Job `entscheidung` mit der Regel des Kits (`scripts/ci-behalten.mjs`). Die Frist von 7 Tagen
  für Karten prüft der Job `board` in jedem Lauf, auch für behaltene Prüfungen. Wann alles läuft und wie man den
  vollen Lauf verlangt, steht in [docs/betrieb.md](docs/betrieb.md#volle-prüfung-im-build-dienst).
- **Ergebnisse abholen:** Quoten und Karten entstehen im Build-Dienst und fehlen lokal. Wie sie in den Bericht
  kommen, steht unten bei „Abschlussbericht von `push main`“.
- **Board-Token (Issue #2384):** Nur der Job `board` bekommt es. Die Prüfjobs starten fremden Build- und
  Testcode und übergeben ihre Ergebnisse als Artefakt; `board` prüft diese Daten, kontrolliert die Liegezeit
  und schreibt die Karten. In ihm läuft keine Installation, kein Bau und kein Test.
- **`merge production`:** Auch der Push des Release-Commits geht über den Prüfzweig und wird dort voll
  geprüft, bevor er auf `main` kommt. Release-PR und Ruleset von `production` bleiben gleich.
- **Gestörter Build-Dienst:** Das Veröffentlichen wartet; von selbst weicht nichts auf den Arbeitsrechner aus.
  Lokal geprüft wird nur, wenn der Mensch das ausdrücklich entscheidet: Er nimmt `pushCheck` aus der
  Einstellung, committet das und tippt `push main`. Danach trägt er `pushCheck` wieder ein. Die Sitzung ändert
  die Einstellung nie selbst. `/push-main emergency`, das das Kit an dieser Stelle vorschlägt, trägt in
  kanban-kit nicht: Es setzt ein Ruleset auf `main` aus, und `main` hat keines.

Die Einrichtung steht in [RELEASING.md](RELEASING.md), Zweige und Ersatzweg in [docs/betrieb.md](docs/betrieb.md).

**Mutationsprüfung (Issue #1104).** Die Änderungsprüfung (`aenderung`) läuft an der Push-Stufe und mutiert,
was die Karten des Batches berühren (Anker `git merge-base HEAD origin/main`). Der Prüfbereich des
Frontends kommt aus dem Stufenplan [`frontend/mutationsstufen.json`](frontend/mutationsstufen.json):
Er wächst Ausschnitt für Ausschnitt, die Schwelle gilt je Ausschnitt (Einzelheiten in CLAUDE-react.md).

**Ausnahme von W3: Sperrschwelle statt Ziel (Issue #1516).** Die Prozessbeschreibung des Kits sagt in
Regel W3: „Ein Vorschlag, der … eine Schwelle senkt, hebt die Mechanik auf.“ Für die Mutationsprüfung
beim Veröffentlichen gilt davon abweichend: **100 % ist das Ziel, gesperrt wird erst unter der
Sperrschwelle von 80 %.** Grund: Bei jedem Überlebenden anzuhalten sperrte die Veröffentlichung auch für
alte Lücken, die mit der fertigen Arbeit nichts zu tun hatten — vier von neun Abbrüchen seit dem
2026-09-27, einmal bei 99,3 %. Die Mängel gehen trotzdem nicht verloren, sie werden zu Karten. Diese
Ausnahme steht hier und nicht in `.claude/CLAUDE-workflow.md`, weil jene Datei eine unversionierte
Kit-Kopie ist; nach „Verhältnis der Guides“ hat sie Vorrang vor W3. Im Einzelnen:

- **Bezugsmenge der Änderungsprüfung:** Gezählt werden die Mutanten in Zeilen, die seit dem Anker
  geändert wurden, und in Dateien, deren prüfender Test sich geändert hat (testberührte Dateien) — dort
  ohne die Stellen, die schon im letzten Vollauf überlebten. Alte Lücken außerhalb erscheinen nur als
  Zahl und zählen nicht.
- **Quote je Seite:** Änderungsprüfung und Backend-Vollauf messen je eine Quote, Backend und Frontend
  getrennt. Ab 80 % läuft die Veröffentlichung durch, darunter sperrt sie. Der Backend-Vollauf urteilt
  mit derselben Sperrschwelle; der Frontend-Vollauf bleibt ein Handlauf mit 80 % je Ausschnitt.
- **Karten:** Lässt ein Lauf Überlebende durch, entsteht je Datei eine Karte
  `Mutations-Überlebende in <Pfad>` im Backlog, die alle Stellen aufzählt; eine noch nicht
  freigegebene Karte derselben Datei wird ergänzt, ihr Anlagedatum bleibt. Ist sie freigegeben, kommen neue
  Stellen auf eine neue Karte (Issue #2382). Der Frontend-Vollauf legt keine Karten an. Das gilt für
  jeden grünen Lauf des Treibers, auch für einen Handlauf.
- **Liegezeit 7 Tage:** Liegt eine solche Karte länger als 7 Tage offen, sperrt sie die nächste
  Veröffentlichung; die Meldung nennt Karte und Regel.
- **Altlast-Vermerk:** Ein Überlebender mit tragendem Vermerk zählt wie ein getöteter und bekommt keine
  Karte (Bedingungen in CLAUDE-java.md §5.5 und CLAUDE-react.md).
- **Abschlussbericht von `push main`:** Er nennt die Einträge aus `.claude/mutationsdurchlass.json` zum
  gepushten Commit — durchgelassene Überlebende, Quote und die neu angelegten oder ergänzten Karten. Lief die
  Prüfung im Build-Dienst, holt die Sitzung die Ergebnisse nach dem Push in der Hauptkopie, jeder Befehl ein
  eigener Aufruf:
  1. `gh run list --workflow pruefung.yml --commit <commit>` nennt den Lauf; `<commit>` ist der volle
     veröffentlichte Commit.
  2. `gh run download <lauf> --dir <ordner>` lädt die Artefakte in einen leeren Ordner außerhalb des Projekts.
  3. `node scripts/ci-ergebnisse.mjs <ordner> <commit>` trägt sie in die lokalen Dateien ein und gibt den Block
     für den Bericht aus. Die Sitzung übernimmt ihn wortgetreu; er enthält auch die Testabdeckung.

  Der Block nennt zuerst, was behalten wurde und was neu lief, je mit Grund. Quoten und Karten einer behaltenen
  Prüfung stammen unverändert aus dem Lauf ihrer Messung; der Block nennt ihn („behalten, gemessen in Lauf …“).
  Pflicht sind die Artefakte aller fünf Prüfjobs und das des Jobs `board`; fehlt eines, übernimmt das Skript nichts.
  Endet das Skript mit Exit 1, nennt der Bericht dessen Grund statt einer Quote.
- **Handläufe mit Board-Zugriff** (`aenderung`, `vollauf backend`) laufen in Mannes Terminal oder über
  `checks.mjs`: Aus einer Claude-Code-Sitzung heraus fehlt `node scripts/mutationspruefung.mjs` das
  Netz, und ein Lauf mit Überlebenden endet dann rot.
- **CI (Issue #1567, #2424):** Der CI-Job „Messung – Backend (PIT Mutation)“ ruft PIT nicht direkt auf, sondern
  fährt `node scripts/mutationspruefung.mjs vollauf backend` mit derselben Sperrschwelle von 80 %, ohne
  Board-Token. Der Pflicht-Job „Backend (PIT Mutation, Sperrschwelle 80 %)“ verlangt diese Messung grün, prüft
  dieselbe Liegezeit von 7 Tagen und schreibt die Karten (`scripts/ci-board.mjs`); nur er bekommt das
  Board-Token aus dem Secret `KANBAN_KIT_TOKEN`. Für die Testabdeckung gilt dieselbe Trennung.
  `merge production` ist darum nicht strenger als `push main` — ein dort durchgelassener Überlebender
  sperrt das nächste Release nicht.

**Ausnahme von W3: Sperrschwelle statt Ziel für die Testabdeckung (Plan #2062).** Auch für die
Testabdeckung des Backends gilt abweichend von Regel W3: **100 % ist das Ziel, gesperrt wird erst unter den
Sperrschwellen.** Es urteilt allein der Treiber `scripts/abdeckungspruefung.mjs` über den JaCoCo-Bericht; die
Mängel gehen nicht verloren, sie werden zu Karten. Das Frontend bleibt bei 100 %. Der Vorrang vor W3 ist
derselbe wie bei der Mutationsprüfung. Im Einzelnen:

- **Sperrschwellen:** Gesperrt wird unter 99 % gesamt (Zeilen oder Zweige) oder unter 90 % auf den
  geänderten Zeilen.
- **Karten:** Lässt ein Lauf Lücken durch, entsteht je Datei eine Karte `Abdeckungslücken in <Pfad>` im
  Backlog. Ein gesperrter Lauf legt keine Karten an, und ein Board-Fehler beim Schreiben färbt den Lauf rot.
  Bewusst nicht Testbares bleibt beim begründeten Ausschluss nach CLAUDE-java.md §5.2 und §5.4 und bekommt
  keine Karte.
- **Liegezeit 7 Tage:** Liegt eine solche Karte länger als 7 Tage offen, sperrt sie die nächste
  Veröffentlichung. Eine nicht prüfbare Liegezeit gilt nicht als erfüllt.
- **Bericht fehlt oder ist veraltet:** Fehlt `target/site/jacoco/jacoco.xml`, ist sie nicht lesbar oder
  älter als der geprüfte Stand, ist der Lauf rot.
- **Build-Dienst:** Er urteilt mit denselben Schwellen über Gesamtstand und Liegezeit; das Board-Token kommt
  aus dem Secret `KANBAN_KIT_TOKEN`. Die Bedingung über die geänderten Zeilen greift lokal bei `push main` und im
  Build-Dienst auf dem Prüfzweig (`pruefung.yml`), nicht in `ci.yml`.
- **Abschlussbericht von `push main`:** Er nennt die Einträge aus `.claude/abdeckungsdurchlass.json` zum
  gepushten Commit — beide Quoten und die Karten. Aus dem Build-Dienst kommen sie auf demselben Weg wie bei der
  Mutationsprüfung.

**Stufenschaltung (Issue #1280).** Der Treiber kann per `--stufe` und Dauerprotokoll
(`.claude/mutationsdauer-<seite>.json`) zwischen `paket` und `push` schalten; die Config nutzt das nicht,
weil die Änderungsprüfung fest an `push` steht.
Das frühere Feld `mutationCommand` ist entfallen; PIT und Stryker laufen nur noch über den Treiber. Wie eine
bewusst hingenommene Altlast markiert wird, steht in CLAUDE-java.md §5.5 und CLAUDE-react.md. Der
Vollauf (`vollauf`) prüft den ganzen Bereich gegen 80 % (Frontend je Ausschnitt, Backend als Sperrschwelle) und schreibt
die Gedächtnisdatei `.claude/mutationsvollauf-<seite>.json`, aus der die Änderungsprüfung Dauer und
Altlast-Stellen liest. Der **Backend-Vollauf** hängt wie die Änderungsprüfung an der Stufe `push`. Der
**Frontend-Vollauf** ist keine Pflichtprüfung (Issue #1344): Er dauerte zuletzt rund 48 Minuten, und neue
Lücken fängt die Änderungsprüfung ab. Manne startet ihn etwa wöchentlich von Hand; liegt ein aufgenommener
Ausschnitt unter 80 %, entstehen Karten, die die Quote wieder anheben (Einzelheiten in CLAUDE-react.md).
`push main` dauert mit Backend-Vollauf und Integrationstests trotzdem lange, lokal zuletzt über eine Stunde — der
Prüflauf läuft im Hintergrund oder im Build-Dienst, und die Sitzung wartet sein Ende ab, statt mit „ich melde
mich“ zu enden. Die
Werkzeug-Aufrufe `mvn -Ppit -Dskip.frontend=true test` und `npm --prefix frontend run test:mutation` fährt
der Treiber selbst.

Verfahren, Reporting-Format und detaillierte Schritte → [CLAUDE-workflow.md](.claude/CLAUDE-workflow.md).

---

## ⚠️ Prioritäten bei Zielkonflikten

1. **Sicherheit**
2. **Korrektheit**
3. **Datenintegrität**
4. **Accessibility**
5. **Wartbarkeit**
6. **Testbarkeit**
7. **Performance**
8. **Visuelle Präferenz**
9. **Bequemlichkeit der Implementierung**

Keine kurzfristige Bequemlichkeit rechtfertigt unsicheren, untypisierten oder schwer wartbaren Code. Wenn Sicherheit gegen Performance abgewogen wird, gewinnt Sicherheit. Wenn Korrektheit gegen Geschwindigkeit der Lieferung abgewogen wird, gewinnt Korrektheit.

---

## 📐 Verhältnis der Guides untereinander

- **CLAUDE.md** ist die Übersicht. Konflikte zwischen den Sub-Guides werden hier geklärt.
- **CLAUDE-java.md** und **CLAUDE-react.md** beschreiben die schichtspezifischen Engineering-Regeln. Bei Widerspruch zur Sicherheit gewinnt [CLAUDE-security.md](CLAUDE-security.md).
- **CLAUDE-design.md** und **CLAUDE-react.md** teilen sich die Oberfläche: [CLAUDE-design.md](CLAUDE-design.md) regelt das *Was* (Farben, Radien, Tiefen, Kontrast), [CLAUDE-react.md](CLAUDE-react.md) das *Wie* (Theme-zentral, `sx`-Prop, keine hartcodierten Werte).
- **CLAUDE-security.md** hat in allen Sicherheitsfragen Vorrang.
- **CLAUDE-workflow.md** beschreibt das Prozess-Drumherum (Plan-Mode, Issues, Commits, GO-Freigabe, Tests). Wer Code schreibt ohne den Workflow zu befolgen, hat die Aufgabe nicht abgeschlossen.

---

**TL;DR:** Java 25 + Spring Boot 3 (TDD-pflichtig, Ziel 100 % Coverage, Sperrschwelle 99 %) auf PostgreSQL 16 + SeaweedFS. React 18 + TypeScript strict + MUI. Eigenes Session-Auth, rollenbasierte Rechte. Sicherheit > Korrektheit > Komfort. Vor jedem Push: `mvn verify` und `npm run build`/`lint`/`test` grün. Plan-Mode und Board-Issues sind verbindlich (siehe Workflow).

## Gedächtnis (Obsidian-Vault)

Über den MCP-Server obsidian-memory hast du Zugriff auf meinen
Gedächtnis-Vault unter /Users/manfredwolff/Nextcloud/ClaudeMemory.

- Lies zu Sessionbeginn Projekte/kanban-kit/kanban-kit.md (Projektstand,
  Entscheidungen, offene Punkte).
- Lies Index.md und Profil.md nur bei Bedarf.
- Wenn ich "Tagesabschluss" sage: Halte neue Entscheidungen und
  den erreichten Stand in Projekte/kanban-kit/kanban-kit.md fest und ergänze
  in Index.md unter "Zuletzt aktualisiert" eine Zeile.
