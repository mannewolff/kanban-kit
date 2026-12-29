# Changelog

Alle nennenswerten Änderungen an kanban-kit werden hier festgehalten.

Das Format orientiert sich an [Keep a Changelog](https://keepachangelog.com/de/1.1.0/); die
Versionierung folgt der dreiteiligen Betriebsversion (siehe [RELEASING.md](RELEASING.md)). Die
Einträge je Version sind ein automatischer Auszug der Commit-Titel seit dem letzten Release,
erzeugt von `scripts/gen-changelog.mjs`.

Änderungen an verlässlichen Aufrufen der API stehen am Anfang ihres Versionsblocks und sind als
**API-Änderung:** gekennzeichnet. Sie entstehen aus Commit-Titeln mit dem Präfix `API:`; was eine
fremde Anbindung daraufhin anpassen muss, steht in [UPGRADING.md](UPGRADING.md).

## Hinweise zum Upgrade

Was ein Versionssprung von Hand verlangt, steht an genau einer Stelle: [UPGRADING.md](UPGRADING.md).
Die Anmeldung per Einmalcode beendet einmal alle Sitzungen, löscht gespeicherte Passwörter und
benennt Variablen der Zählbremse um — Einzelheiten dort.

## [3.31.0] – 2026-12-29

- chore: release (Kartenprüfung)
- Doku: Anhänge hochladen, Größengrenze und Abfrage der Grenzen ([#2519](https://github.com/mannewolff/kanban-kit/issues/2519))
- Grenzen für Anhänge über einen Zugang abfragen ([#2518](https://github.com/mannewolff/kanban-kit/issues/2518))
- Anhang mit dem Zugang der Desktop-App hochladen ([#2517](https://github.com/mannewolff/kanban-kit/issues/2517))
- Leitstand nennt den Grund, wenn ein Anhang nicht ankommt ([#2516](https://github.com/mannewolff/kanban-kit/issues/2516))
- Anhänge bis 10 MB annehmen, zu große Dateien verständlich abweisen ([#2515](https://github.com/mannewolff/kanban-kit/issues/2515))
- Prüfer: gpt-sol entfernt, das Modell ist mit dem ChatGPT-Konto nicht verfügbar
- Prüfer: Opus 5.6 mit festem Prüferpaar eingetragen

## [3.30.0] – 2026-12-28

- **API-Änderung:** POST /api/kanban/items/{id}/comments — geändert ([#2503](https://github.com/mannewolff/kanban-kit/issues/2503))
- chore: release (Kartenprüfung)
- kit 6.7.0
- Tests: Zeitzone der Codeanalyse-Tests wirkt auch im Mutationslauf ([#2508](https://github.com/mannewolff/kanban-kit/issues/2508))
- chore: release (Kartenprüfung)
- Spring Boot 4 (5/5): Sicherheitsausnahmen entfernt, Fassungsangaben nachgezogen ([#2501](https://github.com/mannewolff/kanban-kit/issues/2501))
- Spring Boot 4 (4/5): Übergangsbausteine durch gezielte ersetzen ([#2500](https://github.com/mannewolff/kanban-kit/issues/2500))
- Volle Prüfung: Maven-Jobs laden nach einem Release-Commit den früheren Bestand ([#2494](https://github.com/mannewolff/kanban-kit/issues/2494))
- Leitstand: Platte „Codeanalyse“ zurück, mit Hinweis zum Wechsel und gemischten Wochen ([#2502](https://github.com/mannewolff/kanban-kit/issues/2502))
- Spring Boot 4 (3/5): Jackson 3 bei unverändertem JSON nach außen ([#2499](https://github.com/mannewolff/kanban-kit/issues/2499))
- Spring Boot 4 (2/5): Umstieg auf 4.2.1, vorerst weiter mit Jackson 2 ([#2498](https://github.com/mannewolff/kanban-kit/issues/2498))
- Leitstand: Verspätetes Neuladen des alten Boards verdrängt den neuen Stand nicht mehr ([#2492](https://github.com/mannewolff/kanban-kit/issues/2492))
- Spring Boot 4 (1/5): JSON-Umwandler der Controller-Tests an eine Stelle ([#2497](https://github.com/mannewolff/kanban-kit/issues/2497))
- Tests: Mutations-Überlebende in der Platte „Veröffentlichung“ getötet ([#2491](https://github.com/mannewolff/kanban-kit/issues/2491))
- Tests: Mutations-Überlebende in der dauerhaften Zustimmung getötet ([#2490](https://github.com/mannewolff/kanban-kit/issues/2490))
- Sicherheit: Neuer Kommentartext einer älteren App-Version verliert die Berechtigung ([#2489](https://github.com/mannewolff/kanban-kit/issues/2489))
- Neue Version des Kits 6.7.0
- Neue Version des Kits 6.7.0

## [3.29.0] – 2026-12-26

- **API-Änderung:** GET /api/kanban/items/{id}/comments, GET /api/kanban/dialog-items, GET /api/kanban/items/by-number/{number} — geändert ([#2487](https://github.com/mannewolff/kanban-kit/issues/2487))
- chore: release (Kartenprüfung)
- Doku: dauerhafte Zustimmung in Rollen und Rechte beschreiben ([#2486](https://github.com/mannewolff/kanban-kit/issues/2486))
- Leitstand: Zustimmung in der Platte „Veröffentlichung“ zeigen ([#2485](https://github.com/mannewolff/kanban-kit/issues/2485))
- Aufrufe für Kit und Desktop-App: Zustimmung abfragen, geben und widerrufen ([#2483](https://github.com/mannewolff/kanban-kit/issues/2483))
- Leitstand: Baustein für die dauerhafte Zustimmung mit Hinweisen und Verlauf ([#2484](https://github.com/mannewolff/kanban-kit/issues/2484))
- Helfer für gebundene Zugänge in eine gemeinsame Klasse ziehen ([#2482](https://github.com/mannewolff/kanban-kit/issues/2482))
- Browser-Aufrufe: Zustimmung im Browser geben, widerrufen und lesen ([#2481](https://github.com/mannewolff/kanban-kit/issues/2481))
- Fachlogik und Speicher: auf Dauer zustimmen, widerrufen und lesen ([#2480](https://github.com/mannewolff/kanban-kit/issues/2480))
- Datenbank: Tabelle der dauerhaften Zustimmung mit sicherem Ende ([#2479](https://github.com/mannewolff/kanban-kit/issues/2479))
- Codeanalyse: Wechsel zur eigenen Analyse und gemischte Woche ([#2475](https://github.com/mannewolff/kanban-kit/issues/2475))
- Änderungen durch neues Kit

## [3.28.0] – 2026-12-17

- chore: release (Kartenprüfung)
- Laufzeit-Basisabbild auf eclipse-temurin 25.0.5.1_2-jre ([#2469](https://github.com/mannewolff/kanban-kit/issues/2469))
- Dialog-Items: Kit-Konto einmal statt je Autor nachschlagen ([#2468](https://github.com/mannewolff/kanban-kit/issues/2468))
- chore: release (Kartenprüfung)
- claude-workflow-kit 6.5.4
- Dockerfile: .mvn in die Backend-Baustufe kopieren ([#2466](https://github.com/mannewolff/kanban-kit/issues/2466))
- Mutation: Done-Filter im Fluss nicht mehr äquivalent ([#2458](https://github.com/mannewolff/kanban-kit/issues/2458))
- Mutation: Altlast-Vermerk am äquivalenten Mutanten im Modellvergleich ([#2457](https://github.com/mannewolff/kanban-kit/issues/2457))
- Abdeckung: Paket nur ohne Modell im Modellvergleich testen ([#2456](https://github.com/mannewolff/kanban-kit/issues/2456))
- Karten im Backlog mit Kommentaren und Anlagezeit in einem Abruf ([#2460](https://github.com/mannewolff/kanban-kit/issues/2460))
- Maven: Wiederholungen bei 429/503 von Maven Central erhoehen ([#2462](https://github.com/mannewolff/kanban-kit/issues/2462))
- chore: release (Kartenprüfung)
- Sicherungs-Abbild: age und rclone mit Go 1.27.5 und x/net 0.64.0 bauen ([#2461](https://github.com/mannewolff/kanban-kit/issues/2461))

## [3.27.0] – 2026-12-16

- chore: release (Kartenprüfung)
- Platte „Abbruchgründe“ aus dem Leitstand entfernt ([#2454](https://github.com/mannewolff/kanban-kit/issues/2454))
- Platte „Nacharbeit“ samt Endpunkt entfernt ([#2453](https://github.com/mannewolff/kanban-kit/issues/2453))
- Modelle: Dauer je Paket neben der Modellzeit in der Umsetzung ([#2452](https://github.com/mannewolff/kanban-kit/issues/2452))
- Platte „Alter in Arbeit“ samt Backend ersatzlos entfernt ([#2451](https://github.com/mannewolff/kanban-kit/issues/2451))
- Fluss: Done je Tag zaehlen statt seit Beginn des Zeitraums ([#2450](https://github.com/mannewolff/kanban-kit/issues/2450))
- Platte „Codeanalyse“ aus dem Leitstand entfernt ([#2449](https://github.com/mannewolff/kanban-kit/issues/2449))
- Platte „Vorhaben“ aus dem Leitstand entfernt ([#2447](https://github.com/mannewolff/kanban-kit/issues/2447))
- Platte „Veröffentlichung“ ganz oben im Leitstand ([#2448](https://github.com/mannewolff/kanban-kit/issues/2448))
- Abgebrochenen Antwortkoerper als Board-Ausfall weiterreichen ([#2446](https://github.com/mannewolff/kanban-kit/issues/2446))
- Unklaren Ausgang eines Schreibzugriffs bis zum Fristablauf behalten ([#2445](https://github.com/mannewolff/kanban-kit/issues/2445))
- Sicherheit: Actions in den Jobs mit Board-Token an Commit-SHAs binden ([#2442](https://github.com/mannewolff/kanban-kit/issues/2442))

## [3.26.0] – 2026-12-15

- **API-Änderung:** POST /api/kanban/publish-orders/{id}/phrase-confirmation — neu verlässlich ([#2435](https://github.com/mannewolff/kanban-kit/issues/2435))
- chore: release (Kartenprüfung)
- Platzhalter des Build-Diensts in der Dublettenprüfung der Karten ([#2444](https://github.com/mannewolff/kanban-kit/issues/2444))
- Gesamtfrist bis zu den Board-Anfragen durchreichen ([#2443](https://github.com/mannewolff/kanban-kit/issues/2443))
- checklimits.workMin auf 25 gestellt
- Build-Dienst: längeres Board-Budget setzen und Job-Zeitgrenzen anpassen ([#2439](https://github.com/mannewolff/kanban-kit/issues/2439))
- Hülle im Build-Dienst: nach einem Board-Ausfall nicht erneut warten ([#2438](https://github.com/mannewolff/kanban-kit/issues/2438))
- Board-Ausfall bis in die Meldung der Liegezeit durchreichen ([#2437](https://github.com/mannewolff/kanban-kit/issues/2437))
- tbx: einstellbares Board-Budget und Kennzeichnung eines Board-Ausfalls ([#2436](https://github.com/mannewolff/kanban-kit/issues/2436))
- Skripttests laufen nach jeder Korrektur im Build-Dienst neu ([#2432](https://github.com/mannewolff/kanban-kit/issues/2432))
- Sicherheit: SonarQube-Workflow bindet Actions an Commit-SHAs ([#2430](https://github.com/mannewolff/kanban-kit/issues/2430))
- Sicherheit: CLI gibt den Zugangsschluessel nicht an Weiterleitungen weiter ([#2429](https://github.com/mannewolff/kanban-kit/issues/2429))
- Fremder Mutationstext wird nicht mehr zur Aufgabe einer Prüfkarte ([#2427](https://github.com/mannewolff/kanban-kit/issues/2427))

## [3.25.0] – 2026-12-15

- PMD-Prüfung hängt nicht mehr an einer Anfrage an Maven Central ([#2431](https://github.com/mannewolff/kanban-kit/issues/2431))
- chore: release (Kartenprüfung)
- Bestehende [Intake]-Karten verlieren beim Upgrade ihren Status ([#2428](https://github.com/mannewolff/kanban-kit/issues/2428))
- Mutationsprüfung Frontend läuft auch auf einem UTC-Runner ([#2426](https://github.com/mannewolff/kanban-kit/issues/2426))
- Sicherheit: Freigabe und Ergänzung einer Prüfkarte laufen über dieselbe Sperre ([#2425](https://github.com/mannewolff/kanban-kit/issues/2425))
- CI: Board-Token erreicht auch in ci.yml keinen fremden Build-Code mehr ([#2424](https://github.com/mannewolff/kanban-kit/issues/2424))
- Doku: behaltene Ergebnisse der vollen Prüfung im Build-Dienst ([#2420](https://github.com/mannewolff/kanban-kit/issues/2420))
- Build-Dienst: Nach einem roten Lauf läuft nur das Nötige neu ([#2419](https://github.com/mannewolff/kanban-kit/issues/2419))
- Build-Dienst: Messwerte behaltener Prüfungen übernehmen und Grundlage ablegen ([#2418](https://github.com/mannewolff/kanban-kit/issues/2418))
- Build-Dienst: Das Kit entscheidet, welche grünen Ergebnisse gelten ([#2417](https://github.com/mannewolff/kanban-kit/issues/2417))
- Volle Prüfung im Build-Dienst: Ergebnisse eines abgebrochenen Laufs sichern ([#2416](https://github.com/mannewolff/kanban-kit/issues/2416))
- Frist der Karten einzeln prüfen und übernommenen JaCoCo-Bericht annehmen ([#2415](https://github.com/mannewolff/kanban-kit/issues/2415))
- kit:security-finding und kit:fidelity-finding im Standardsatz ([#2408](https://github.com/mannewolff/kanban-kit/issues/2408))
- Kartenart [Intake] als Dokumentart ohne eigenen Status ([#2387](https://github.com/mannewolff/kanban-kit/issues/2387))
- Board-Token erreicht im Prüflauf keinen fremden Build- und Testcode mehr ([#2384](https://github.com/mannewolff/kanban-kit/issues/2384))
- CI: Zweigname eines Pull Requests erfüllt keine Pflichtprüfung mehr ([#2383](https://github.com/mannewolff/kanban-kit/issues/2383))
- Liste der API-Tokens zeigt die letzte Nutzung ([#2411](https://github.com/mannewolff/kanban-kit/issues/2411))
- Zugang der Prüfung ändert keine freigegebenen Aufträge mehr ([#2382](https://github.com/mannewolff/kanban-kit/issues/2382))
- chore: release (Kartenprüfung)
- Geplante Jobs laufen nicht mehr neben den Integrationstests ([#2386](https://github.com/mannewolff/kanban-kit/issues/2386))
- Backend-Vollauf nutzt ein eigenes Surefire-Arbeitsverzeichnis ([#2333](https://github.com/mannewolff/kanban-kit/issues/2333))
- Volle Prüfung im Build-Dienst eingeschaltet, Tageskostengrenze 150 USD ([#2376](https://github.com/mannewolff/kanban-kit/issues/2376))
- CI: Sicherungszweige von den PR-Jobs ausgenommen (claude-workflow-kit 6.5.0)

## [3.24.0] – 2026-12-14

- **API-Änderung:** GET /api/kanban/publish-orders/{runId} — geändert ([#2348](https://github.com/mannewolff/kanban-kit/issues/2348))
- chore: v3.23.3
- SonarCloud: 14 navigate-Aufrufe als bewusst unbehandelt markiert ([#2389](https://github.com/mannewolff/kanban-kit/issues/2389))
- chore: v3.23.2
- CLAUDE.md: Bereich workflow und Dateien ohne Bereich benennen
- Standard-Labels: Farben nach Bedeutung und Haken „Defaultfarben setzen“ ([#2381](https://github.com/mannewolff/kanban-kit/issues/2381))
- Wackler: Lebenszeichen-Tests messen nicht mehr die Startzeit von Node ([#2362](https://github.com/mannewolff/kanban-kit/issues/2362))
- Doku: volle Prüfung im Build-Dienst, Einrichtung und Ersatzweg ([#2372](https://github.com/mannewolff/kanban-kit/issues/2372))
- Ergebnisse aus dem Build-Dienst in den Abschlussbericht holen ([#2371](https://github.com/mannewolff/kanban-kit/issues/2371))
- Workflow pruefung.yml: die volle Prüfung läuft auf dem Prüfzweig ([#2370](https://github.com/mannewolff/kanban-kit/issues/2370))
- Administration: Zugang für die Prüfung im Build-Dienst anlegen und anzeigen ([#2369](https://github.com/mannewolff/kanban-kit/issues/2369))
- Treiber für die volle Prüfung im Build-Dienst ([#2368](https://github.com/mannewolff/kanban-kit/issues/2368))
- Workflows: Board-Zugang nur für Haupt- und Prüfzweig, kein Lauf auf Übertragungszweigen ([#2367](https://github.com/mannewolff/kanban-kit/issues/2367))
- Zugang für die Prüfung anlegen und auf Anlegen im Backlog und Ergänzen begrenzen ([#2366](https://github.com/mannewolff/kanban-kit/issues/2366))
- Prüftreiber: benannter Betrieb ohne Board, ohne Gedächtnis kein Altlast-Vermerk im Build-Dienst ([#2365](https://github.com/mannewolff/kanban-kit/issues/2365))
- Zugang der Art „Prüfung“ im Schema und in der Filterkette auf vier Aufrufe begrenzen ([#2364](https://github.com/mannewolff/kanban-kit/issues/2364))
- React Router auf Linie 7 heben ([#2359](https://github.com/mannewolff/kanban-kit/issues/2359))
- Adressen und Wege der Oberfläche durch Tests festhalten ([#2358](https://github.com/mannewolff/kanban-kit/issues/2358))
- Doku: Bestätigen durch Tippen und Veröffentlichen ohne Aufsicht einrichten ([#2352](https://github.com/mannewolff/kanban-kit/issues/2352))
- Platte „Veröffentlichung“ nennt das Tippen als Anlass der Bestätigung ([#2351](https://github.com/mannewolff/kanban-kit/issues/2351))
- Veröffentlichungsauftrag durch Tippen der Phrase bestätigen ([#2350](https://github.com/mannewolff/kanban-kit/issues/2350))
- Sicherheitsbefunde: Postgres 16.16 und dompurify 3.5.1 ([#2342](https://github.com/mannewolff/kanban-kit/issues/2342))
- Angriffstest: Schreibsperre fremder Boards hält Veröffentlichungsaufträge unverändert ([#2337](https://github.com/mannewolff/kanban-kit/issues/2337))
- Tests: Abdeckungslücke im JdbcPublishOrderStore geschlossen ([#2336](https://github.com/mannewolff/kanban-kit/issues/2336))
- Tests: Abdeckungslücken im KanbanPublishOrderController geschlossen ([#2335](https://github.com/mannewolff/kanban-kit/issues/2335))
- Tests: überlebende Mutanten der Platte „Veröffentlichung“ getötet ([#2339](https://github.com/mannewolff/kanban-kit/issues/2339))
- Test: Kit-Eintrag ohne Zugangsnamen bleibt in der Entscheidungskette ohne Namen ([#2330](https://github.com/mannewolff/kanban-kit/issues/2330))
- Angriffstest: Kit-Zugänge zweier Projekte teilen kein Durchsatz-Kontingent ([#2329](https://github.com/mannewolff/kanban-kit/issues/2329))
- chore: v3.23.1
- Reparatur: Veröffentlichungsauftrag bei fremdem Board gesperrt, kitZugang im Kanban-Verlauf ([#2340](https://github.com/mannewolff/kanban-kit/issues/2340))
- Doku: Zugang des Kits, Freigabeliste und Veröffentlichungsauftrag ([#2327](https://github.com/mannewolff/kanban-kit/issues/2327))
- Platte „Veröffentlichung“ im Board-Leitstand und auf der mobilen Läufe-Seite ([#2326](https://github.com/mannewolff/kanban-kit/issues/2326))
- Seite der Freigabeberechtigten im Projekt ([#2325](https://github.com/mannewolff/kanban-kit/issues/2325))
- Marke „Kit-Zugang“ an Kommentaren, Gespräch und Verlauf ([#2324](https://github.com/mannewolff/kanban-kit/issues/2324))
- Kit-Zugänge in der Administration verwalten, Art bei jedem Zugang ([#2323](https://github.com/mannewolff/kanban-kit/issues/2323))
- Veröffentlichungsauftrag über den Zugang der Desktop-App bestätigen (V4) ([#2322](https://github.com/mannewolff/kanban-kit/issues/2322))
- Veröffentlichungsauftrag im Board bestätigen, Weg mit Anmeldung (V4) ([#2321](https://github.com/mannewolff/kanban-kit/issues/2321))
- Stand eines Veröffentlichungsauftrags melden (V5) und Einträge je Board und mobil lesen ([#2320](https://github.com/mannewolff/kanban-kit/issues/2320))
- Veröffentlichungsauftrag anlegen und lesen, Verträge V2 und V3 ([#2319](https://github.com/mannewolff/kanban-kit/issues/2319))
- Wer Viewer wird oder das Projekt verlässt, fällt von der Freigabeliste ([#2318](https://github.com/mannewolff/kanban-kit/issues/2318))
- Liste der Freigabeberechtigten je Projekt: ansehen, hinzufügen, entfernen ([#2317](https://github.com/mannewolff/kanban-kit/issues/2317))
- Einträge des Kit-Zugangs stehen unter dem Namen „Kit“ ([#2316](https://github.com/mannewolff/kanban-kit/issues/2316))
- Gegenprobe der Sandbox-Freigabe prüft die geladenen Freigaben ([#2304](https://github.com/mannewolff/kanban-kit/issues/2304))
- Kit-Zugang im Betrieb: eigener Durchsatzzähler und Erreichbarkeit ([#2315](https://github.com/mannewolff/kanban-kit/issues/2315))
- Rechte des Kit-Zugangs am gebundenen Board über ProjektDienstzugang ([#2314](https://github.com/mannewolff/kanban-kit/issues/2314))
- Zugangsart „Kit“ anlegen, auflisten, widerrufen und erfragen ([#2313](https://github.com/mannewolff/kanban-kit/issues/2313))
- Technisches Konto „Kit“ ohne Anmeldung und außerhalb der Personenverwaltung ([#2312](https://github.com/mannewolff/kanban-kit/issues/2312))
- Arbeitsbereich-Freigabe aus der versionierten Einstellung genommen ([#2303](https://github.com/mannewolff/kanban-kit/issues/2303))
- Zählzeile: Lage außerhalb der Filterleiste per Test belegt ([#2302](https://github.com/mannewolff/kanban-kit/issues/2302))
- Schema für Kit-Zugang, Freigabeliste und Veröffentlichungsauftrag ([#2311](https://github.com/mannewolff/kanban-kit/issues/2311))
- Taktgeber: zweite Stufe eingeschaltet, Kostengrenze 50 USD je Tag
- claude-workflow-kit 6.4.10
- Architektur.md eingefügt

## [3.23.0] – 2026-11-28

- chore: v3.22.1
- Sandbox-Schreibfreigabe auf den eigenen Arbeitsbereich begrenzt ([#2293](https://github.com/mannewolff/kanban-kit/issues/2293))
- Zählzeile: Lage unter der Filterleiste per Test belegt ([#2301](https://github.com/mannewolff/kanban-kit/issues/2301))
- Zählzeile folgt Label- und Zuständig-Filter: Test nachgezogen ([#2300](https://github.com/mannewolff/kanban-kit/issues/2300))
- Listenansicht: Filter nach Kartenart und Zählzeile ([#2299](https://github.com/mannewolff/kanban-kit/issues/2299))

## [3.22.0] – 2026-11-27

- chore: v3.21.2
- Prüfgrenze vor dem Veröffentlichen auf 40 Minuten angehoben ([#2294](https://github.com/mannewolff/kanban-kit/issues/2294))
- Release-Actions an volle Commit-SHAs gebunden ([#2292](https://github.com/mannewolff/kanban-kit/issues/2292))
- Einladungslink im Protokoll nur im Entwicklungsbetrieb ([#2291](https://github.com/mannewolff/kanban-kit/issues/2291))
- Push-Adressen nur noch zu Push-Diensten der Browser ([#2290](https://github.com/mannewolff/kanban-kit/issues/2290))
- Mutations-Überlebende in codeanalyse.ts getötet ([#2289](https://github.com/mannewolff/kanban-kit/issues/2289))
- Mutationsprüfung Frontend: Vorlauf von Stryker mit 20 Minuten Zeit ([#2287](https://github.com/mannewolff/kanban-kit/issues/2287))
- Mutations-Überlebende der Codeanalyse-Platte getötet ([#2288](https://github.com/mannewolff/kanban-kit/issues/2288))
- Abdeckung: unerreichbare Zweige in ZaehlregelValidator entfernt ([#2285](https://github.com/mannewolff/kanban-kit/issues/2285))
- Mutationsprüfung: äquivalenten Mutanten in BefunddichteErmittlung entfernt ([#2284](https://github.com/mannewolff/kanban-kit/issues/2284))
- Code-Review: Mindesthöhe und Vorzeichen kleiner Werte der Codeanalyse ([#2283](https://github.com/mannewolff/kanban-kit/issues/2283))
- Installation kit Version 6.3.8
- Codeanalyse: Doku der Platte und des Meldewegs ([#2281](https://github.com/mannewolff/kanban-kit/issues/2281))
- Codeanalyse: Platte im Leitstand ([#2280](https://github.com/mannewolff/kanban-kit/issues/2280))
- Codeanalyse: Szenarien des Fachplans als Integrationstest ([#2279](https://github.com/mannewolff/kanban-kit/issues/2279))
- Codeanalyse: Daten, Formate und Texte im Frontend ([#2278](https://github.com/mannewolff/kanban-kit/issues/2278))
- Codeanalyse: Meldeweg POST /api/kanban/code-analysis-measurements ([#2277](https://github.com/mannewolff/kanban-kit/issues/2277))
- Codeanalyse: Wochenwerte für den Leitstand lesen ([#2276](https://github.com/mannewolff/kanban-kit/issues/2276))
- Codeanalyse: Meldung annehmen im Dienst ([#2275](https://github.com/mannewolff/kanban-kit/issues/2275))
- Codeanalyse: Messungen speichern ([#2274](https://github.com/mannewolff/kanban-kit/issues/2274))
- Codeanalyse: Kalenderwochen und Befunddichte rechnen ([#2273](https://github.com/mannewolff/kanban-kit/issues/2273))
- chore: v3.21.1
- ProfilePage-Test wartet auf die Vorschau-Eintraege ([#2270](https://github.com/mannewolff/kanban-kit/issues/2270))
- CLI sendet den Zugangsschluessel nur ueber HTTPS ([#2268](https://github.com/mannewolff/kanban-kit/issues/2268))
- Anmeldecode im Protokoll nur im Entwicklungsbetrieb ([#2267](https://github.com/mannewolff/kanban-kit/issues/2267))

## [3.21.0] – 2026-11-25

- chore: v3.20.1
- Lebenszeichen-Test wartet auf Zeilen statt auf eine feste Frist ([#2269](https://github.com/mannewolff/kanban-kit/issues/2269))
- Mutationstreiber gibt während Stryker/PIT ein Lebenszeichen aus ([#2263](https://github.com/mannewolff/kanban-kit/issues/2263))
- kit:review-finding in den Standardsatz der Labels ([#2265](https://github.com/mannewolff/kanban-kit/issues/2265))
- Antwort gilt nur der Fassung der Rückfrage zu ihrer Zeit ([#2262](https://github.com/mannewolff/kanban-kit/issues/2262))
- Änderungen aus install.mjs 6.3.3
- Überflüssige Null-Prüfung der Kartennummer in vertraulicheEntfernen ([#2259](https://github.com/mannewolff/kanban-kit/issues/2259))
- Meldungsargumente der UngueltigeAntwortException als Serializable[] ([#2258](https://github.com/mannewolff/kanban-kit/issues/2258))
- Konstante P_REVISION statt dreifachem Literal "revision" ([#2257](https://github.com/mannewolff/kanban-kit/issues/2257))
- Konstante JUENGSTER_ORDNUNG in SELECT_LETZTER nutzen ([#2256](https://github.com/mannewolff/kanban-kit/issues/2256))
- Mutations-Überlebende in useProjectRole.ts beseitigen ([#2260](https://github.com/mannewolff/kanban-kit/issues/2260))
- Änderungen durch install.mjs 6.3.0

## [3.20.0] – 2026-11-23

- chore: v3.19.3
- Caddy auf 2.11.9 heben: 12 sperrende Befunde der CI-Sicherheitsprüfung
- chore: v3.19.2
- Board und Kartendetail zeigen ein fremdes Board nur lesend ([#2170](https://github.com/mannewolff/kanban-kit/issues/2170))
- Angaben je Paket beim Einlesen von Hand auch bei einem Platz ([#2255](https://github.com/mannewolff/kanban-kit/issues/2255))
- Freigabe-Rückfrage zählt nur Antworten mit passendem Commit ([#2254](https://github.com/mannewolff/kanban-kit/issues/2254))
- Freigabe an den angezeigten Stand gebunden ([#2253](https://github.com/mannewolff/kanban-kit/issues/2253))
- Interne Notiz in GitLabAntwort.notiz direkt getestet, Abdeckungslücke geschlossen ([#2249](https://github.com/mannewolff/kanban-kit/issues/2249))
- 404 ohne Rumpf in GitLabAbruf getestet, Abdeckungslücke geschlossen ([#2248](https://github.com/mannewolff/kanban-kit/issues/2248))
- Mutations-Überlebende in useProjectRole getötet ([#2244](https://github.com/mannewolff/kanban-kit/issues/2244))
- Leerraumzeile vor dem Kopf in traegtKopf getestet, Mutant getötet ([#2243](https://github.com/mannewolff/kanban-kit/issues/2243))
- Leerraumzeile vor dem Kopf und Sprache des Beitrags getestet, Mutanten getötet ([#2242](https://github.com/mannewolff/kanban-kit/issues/2242))
- URL von commentsApi.list getestet, Mutant getötet ([#2241](https://github.com/mannewolff/kanban-kit/issues/2241))
- Wert und unbekannter Wert der Auslieferungsart getestet, Mutanten getötet ([#2239](https://github.com/mannewolff/kanban-kit/issues/2239))
- Verborgene Karte im Herkunftsbaum getestet, Mutant getötet ([#2238](https://github.com/mannewolff/kanban-kit/issues/2238))
- Antwort auf die Rückfrage mit der genannten Kennung getestet, Mutanten getötet ([#2237](https://github.com/mannewolff/kanban-kit/issues/2237))
- Fremde und andere Kit-Labels ohne Rückfrage warten nicht, Mutant getötet ([#2236](https://github.com/mannewolff/kanban-kit/issues/2236))
- Zaunlänge und schließende Zeile eines Kit-Blocks getestet, Mutanten getötet ([#2235](https://github.com/mannewolff/kanban-kit/issues/2235))
- Filter verborgener Karten in der Listensicht über Anbietersicht.ohneVerborgene, Mutant entfällt ([#2234](https://github.com/mannewolff/kanban-kit/issues/2234))
- Verborgene Quellkarte beim Eröffnen eines Vorhabens getestet, Mutant getötet ([#2233](https://github.com/mannewolff/kanban-kit/issues/2233))
- Verborgene Karte beim Zuordnen und Entfernen eines Labels getestet, Mutant getötet ([#2232](https://github.com/mannewolff/kanban-kit/issues/2232))
- Objekt statt Liste und Felder ohne Text in der Rückfrage getestet, Mutanten getötet ([#2231](https://github.com/mannewolff/kanban-kit/issues/2231))
- Randfälle beim Lesen einer Antwort getestet, Mutanten getötet ([#2230](https://github.com/mannewolff/kanban-kit/issues/2230))
- Leere Liste und leere Sperrmenge in der Anbietersicht getestet, Mutanten getötet ([#2229](https://github.com/mannewolff/kanban-kit/issues/2229))
- Freigabe allein und Antwort an der Längengrenze getestet, Mutanten getötet ([#2228](https://github.com/mannewolff/kanban-kit/issues/2228))
- Feld weg beantwortet keine gewöhnliche Frage, Mutant getötet ([#2227](https://github.com/mannewolff/kanban-kit/issues/2227))
- Sichtbarkeitsprüfung beim Verschieben, Status und Umzug getestet ([#2226](https://github.com/mannewolff/kanban-kit/issues/2226))
- Größte vertrauliche Nummer im Vollabgleich wird entfernt ([#2225](https://github.com/mannewolff/kanban-kit/issues/2225))
- Frontend-Aufruf fremdBoardApi.stand und Doku zum Board in GitLab ([#2224](https://github.com/mannewolff/kanban-kit/issues/2224))
- Knappe Auskunft über das Board in GitLab für jedes Mitglied ([#2223](https://github.com/mannewolff/kanban-kit/issues/2223))
- Spalte stand_am hält die Zeit des zuletzt gelungenen Abgleichs fest ([#2222](https://github.com/mannewolff/kanban-kit/issues/2222))
- chore: v3.19.1
- Integrationstests aus Plan #2206 laufen im Verbund grün ([#2252](https://github.com/mannewolff/kanban-kit/issues/2252))
- Antwort auf eine Rückfrage ist bei fremdem Board gesperrt ([#2251](https://github.com/mannewolff/kanban-kit/issues/2251))
- Idee mit Anhängen einstellen ([#2220](https://github.com/mannewolff/kanban-kit/issues/2220))
- Gespräch mit der KI im Kartendetail ([#2219](https://github.com/mannewolff/kanban-kit/issues/2219))
- Startseite des Projekts zeigt, was auf den Kunden wartet ([#2218](https://github.com/mannewolff/kanban-kit/issues/2218))
- Rückfragen im Kartendetail per Klick beantworten und freigeben ([#2217](https://github.com/mannewolff/kanban-kit/issues/2217))
- Modul anbieter liefert „wartet auf dich“ und Erreichbarkeit ([#2216](https://github.com/mannewolff/kanban-kit/issues/2216))
- Auslieferung unterscheidet Vorschau und Veröffentlichung ([#2215](https://github.com/mannewolff/kanban-kit/issues/2215))
- Kartenprüfungen, Anhänge und Mails verbergen Störungen vor Kunden ([#2214](https://github.com/mannewolff/kanban-kit/issues/2214))
- Rolle Kunde in Mitgliederverwaltung und Rollenseite ([#2213](https://github.com/mannewolff/kanban-kit/issues/2213))
- Kunde hält einen eigenen App-Zugang je Board ([#2212](https://github.com/mannewolff/kanban-kit/issues/2212))
- Reparaturkarten bleiben Kunden auf allen Kartenwegen verborgen ([#2211](https://github.com/mannewolff/kanban-kit/issues/2211))
- Server wertet Rückfragen und Antworten aus ([#2210](https://github.com/mannewolff/kanban-kit/issues/2210))
- Rolle Kunde und Recht auf Störungen in der Rollenmatrix ([#2209](https://github.com/mannewolff/kanban-kit/issues/2209))
- Kommentare kennen ihren Absender und schützen Antworten vor dem Rechenzentrum ([#2208](https://github.com/mannewolff/kanban-kit/issues/2208))
- Sieben SonarCloud-Befunde nach v3.19.0 ausbessern ([#2201](https://github.com/mannewolff/kanban-kit/issues/2201))
- Vertrauliche Inhalte aus dem GitLab-Spiegel entfernen ([#2200](https://github.com/mannewolff/kanban-kit/issues/2200))

## [3.19.0] – 2026-11-16

- chore: v3.18.2
- Antworten von GitLab beim Empfang begrenzen ([#2196](https://github.com/mannewolff/kanban-kit/issues/2196))
- Vertrauliche GitLab-Issues und interne Notizen nicht spiegeln ([#2195](https://github.com/mannewolff/kanban-kit/issues/2195))
- Abdeckungsluecke in GitLabAbruf geschlossen ([#2193](https://github.com/mannewolff/kanban-kit/issues/2193))
- Abdeckungsluecken in KettenEingabe geschlossen ([#2192](https://github.com/mannewolff/kanban-kit/issues/2192))
- Abdeckungsluecke in EreignisRegisterAdapter geschlossen ([#2191](https://github.com/mannewolff/kanban-kit/issues/2191))
- Abdeckungsluecken in AbgleichJob geschlossen ([#2190](https://github.com/mannewolff/kanban-kit/issues/2190))
- Leere Quelldatei schluckt keine Abdeckungsluecken mehr ([#2188](https://github.com/mannewolff/kanban-kit/issues/2188))
- Abdeckungsluecken in AbgleichService geschlossen ([#2187](https://github.com/mannewolff/kanban-kit/issues/2187))
- Abdeckungsluecke in Comment geschlossen ([#2186](https://github.com/mannewolff/kanban-kit/issues/2186))
- Abdeckungsluecken in FremdBoardController geschlossen ([#2185](https://github.com/mannewolff/kanban-kit/issues/2185))
- Abdeckungsluecken in FremdBoardAnstossController geschlossen ([#2184](https://github.com/mannewolff/kanban-kit/issues/2184))
- Mutations-Ueberlebende in FremdKartenBestand getoetet ([#2183](https://github.com/mannewolff/kanban-kit/issues/2183))
- Mutations-Ueberlebende in VerbindungEingabe getoetet ([#2182](https://github.com/mannewolff/kanban-kit/issues/2182))
- Mutations-Ueberlebende in Card getoetet ([#2181](https://github.com/mannewolff/kanban-kit/issues/2181))
- Mutations-Ueberlebende in AbgleichJob getoetet ([#2180](https://github.com/mannewolff/kanban-kit/issues/2180))
- Mutations-Ueberlebende in LabelService getoetet ([#2179](https://github.com/mannewolff/kanban-kit/issues/2179))
- Mutations-Ueberlebende in VerbindungService getoetet ([#2177](https://github.com/mannewolff/kanban-kit/issues/2177))
- Mutations-Ueberlebende in Comment getoetet ([#2176](https://github.com/mannewolff/kanban-kit/issues/2176))
- Mutations-Ueberlebende in FremdKartenSchreiber getoetet ([#2175](https://github.com/mannewolff/kanban-kit/issues/2175))
- Mutations-Ueberlebende in KartenGrundlage getoetet ([#2174](https://github.com/mannewolff/kanban-kit/issues/2174))
- Mutations-Ueberlebende in AbgleichService getoetet ([#2173](https://github.com/mannewolff/kanban-kit/issues/2173))
- Test bindet Idempotenz-Schluessel an das Projekt des Boards ([#2172](https://github.com/mannewolff/kanban-kit/issues/2172))
- chore: v3.18.1
- Betreiber-Kapitel Fremdes Board anbinden ([#2171](https://github.com/mannewolff/kanban-kit/issues/2171))
- Einstellung Board-Quelle im Projekt ([#2169](https://github.com/mannewolff/kanban-kit/issues/2169))
- Regelmaessiger Abgleich, geloeschte Karten und Ausfall von GitLab ([#2168](https://github.com/mannewolff/kanban-kit/issues/2168))
- Abgleich einer Karte und Anstoss durch das Kit ([#2167](https://github.com/mannewolff/kanban-kit/issues/2167))
- Owner bindet ein Projekt an GitLab an ([#2166](https://github.com/mannewolff/kanban-kit/issues/2166))
- Entscheidungskette nennt den Freigeber aus GitLab ([#2165](https://github.com/mannewolff/kanban-kit/issues/2165))
- Schreibsperre bei fremdem Board in Kommentaren, Anhaengen und /api/kanban ([#2164](https://github.com/mannewolff/kanban-kit/issues/2164))
- Spiegel schreibt gespiegelte Karten und Kommentare ([#2162](https://github.com/mannewolff/kanban-kit/issues/2162))
- Schreibsperre bei fremdem Board in Karten und Boards ([#2161](https://github.com/mannewolff/kanban-kit/issues/2161))
- GitLab als erste Quelle eines fremden Boards ([#2160](https://github.com/mannewolff/kanban-kit/issues/2160))
- Flusserfassung nimmt einen Zeitpunkt von außen ([#2159](https://github.com/mannewolff/kanban-kit/issues/2159))
- Schnittstelle des fremden Boards mit Statuszuordnung und Herkunft ([#2158](https://github.com/mannewolff/kanban-kit/issues/2158))
- Zugang verschlüsselt ablegen und Hosts nur aus Erlaubnisliste ([#2157](https://github.com/mannewolff/kanban-kit/issues/2157))
- Verbindung zum fremden Board speichern und Board-Quelle als Port ([#2156](https://github.com/mannewolff/kanban-kit/issues/2156))
- Mutations-Überlebende in Dokumentmeldungen beseitigt ([#2154](https://github.com/mannewolff/kanban-kit/issues/2154))
- Mutations-Überlebende in KartenKetteLeser getötet ([#2153](https://github.com/mannewolff/kanban-kit/issues/2153))
- pacer eingestellt
- claude-workflow-kit 6.2.4
- Acht SonarCloud-Befunde der Entscheidungskette ausgebessert ([#2148](https://github.com/mannewolff/kanban-kit/issues/2148))
- Falltext „Zug nach Ready“ in der Entscheidungskette neutral gefasst ([#2147](https://github.com/mannewolff/kanban-kit/issues/2147))
- Gemeldete Freigeber in der Entscheidungskette gekennzeichnet ([#2146](https://github.com/mannewolff/kanban-kit/issues/2146))

## [3.18.0] – 2026-11-11

- chore: v3.17.1
- kit:manuell als Kennzeichen des Kits mit Schutz in beide Richtungen ([#2142](https://github.com/mannewolff/kanban-kit/issues/2142))
- Herkunftsfelder der Karten-Entities als Embeddable ausgelagert ([#2141](https://github.com/mannewolff/kanban-kit/issues/2141))
- Sonar-Fehlgriffe S4449, S6539 und i18n-Duplikate versioniert abgelehnt ([#2099](https://github.com/mannewolff/kanban-kit/issues/2099))
- Mutations-Überlebenden in Dokumentmeldungen beseitigt ([#2135](https://github.com/mannewolff/kanban-kit/issues/2135))
- Mutations-Überlebende in Paketmeldungen getötet ([#2134](https://github.com/mannewolff/kanban-kit/issues/2134))
- Mutations-Überlebende in Angabe getötet ([#2133](https://github.com/mannewolff/kanban-kit/issues/2133))
- Mutations-Überlebende in Card getötet ([#2132](https://github.com/mannewolff/kanban-kit/issues/2132))
- Mutations-Überlebende in Fundzahlen getötet ([#2131](https://github.com/mannewolff/kanban-kit/issues/2131))
- Mutations-Überlebende in Paketglieder getötet ([#2130](https://github.com/mannewolff/kanban-kit/issues/2130))
- Mutations-Überlebende in EntscheidungsketteService getötet ([#2129](https://github.com/mannewolff/kanban-kit/issues/2129))
- Mutations-Überlebende in KartenKetteLeser getötet ([#2128](https://github.com/mannewolff/kanban-kit/issues/2128))
- Mutations-Überlebende in Freigaben getötet ([#2127](https://github.com/mannewolff/kanban-kit/issues/2127))
- Mutations-Überlebende in Umsetzungsversuche getötet ([#2126](https://github.com/mannewolff/kanban-kit/issues/2126))
- Mutations-Überlebende in KitMeldungLeser getötet ([#2125](https://github.com/mannewolff/kanban-kit/issues/2125))
- Mutations-Überlebende in KettenRechner getötet ([#2124](https://github.com/mannewolff/kanban-kit/issues/2124))
- Mutationstreiber: Ausgabe-Limit 256 MiB für PIT und Stryker ([#2123](https://github.com/mannewolff/kanban-kit/issues/2123))
- Sicherheit: Token-Ausgabe gegen Rollenverlust und Kontosperre serialisiert ([#2122](https://github.com/mannewolff/kanban-kit/issues/2122))
- Mutations-Überlebende in accessTokens.ts getötet ([#2121](https://github.com/mannewolff/kanban-kit/issues/2121))
- Entscheidungskette: Nutzungsdoku ([#2119](https://github.com/mannewolff/kanban-kit/issues/2119))
- Entscheidungskette: Abschnitt in der Kartenansicht ([#2118](https://github.com/mannewolff/kanban-kit/issues/2118))
- Entscheidungskette: Schnittstelle und Szenarientests ([#2117](https://github.com/mannewolff/kanban-kit/issues/2117))
- Entscheidungskette: Rechnung der Glieder am Paket ([#2116](https://github.com/mannewolff/kanban-kit/issues/2116))
- Entscheidungskette: Rechnung der Dokument-Glieder ([#2115](https://github.com/mannewolff/kanban-kit/issues/2115))
- Entscheidungskette: Lese-Fassade für Karten der Kette ([#2114](https://github.com/mannewolff/kanban-kit/issues/2114))
- Entscheidungskette: Register und Leser der Kit-Meldungen ([#2113](https://github.com/mannewolff/kanban-kit/issues/2113))
- Entscheidungskette: Kit-Meldung zur Prüfung vor Ready ablegen ([#2112](https://github.com/mannewolff/kanban-kit/issues/2112))
- Entscheidungskette: Änderung am Wegbeleg der Karte festhalten ([#2111](https://github.com/mannewolff/kanban-kit/issues/2111))
- Entscheidungskette: Person am Label-Ereignis festhalten ([#2110](https://github.com/mannewolff/kanban-kit/issues/2110))
- Entscheidungskette: Änderung von Hand an Kit-Meldungen erfassen ([#2109](https://github.com/mannewolff/kanban-kit/issues/2109))

## [3.17.0] – 2026-11-10

- chore: v3.16.1
- Zugang der App: Doku der Rechte ([#2107](https://github.com/mannewolff/kanban-kit/issues/2107))
- Zugang der App: die beiden Freigaben und ihr Eintrag im Verlauf ([#2106](https://github.com/mannewolff/kanban-kit/issues/2106))
- Zugang der App: Verwaltung in der Administration ([#2105](https://github.com/mannewolff/kanban-kit/issues/2105))
- Zugang der App: endgültig unwirksam bei Verlust von Rolle oder Konto ([#2104](https://github.com/mannewolff/kanban-kit/issues/2104))
- Zugang der App: Anlegen, Erneuern, Widerrufen und Liste ([#2103](https://github.com/mannewolff/kanban-kit/issues/2103))
- Zugang der App: Schema, Art und Merkmal in der Auflösung ([#2102](https://github.com/mannewolff/kanban-kit/issues/2102))
- rclone 1.76.0 im Backup-Abbild: CVE-2026-78661

## [3.16.0] – 2026-11-10

- Änderungen durch install 6.1.3
- Benachrichtigung: Altlast-Vermerk für äquivalente Mutanten in der Ruhezeit ([#2095](https://github.com/mannewolff/kanban-kit/issues/2095))
- Benachrichtigung: Test für die Zahl der Anlässe bei Störung ([#2094](https://github.com/mannewolff/kanban-kit/issues/2094))
- Benachrichtigung: Altlast-Vermerk für äquivalenten Mutanten im Versand ([#2093](https://github.com/mannewolff/kanban-kit/issues/2093))
- Benachrichtigung: Test für Störung bei nur wartendem Ausgang ([#2092](https://github.com/mannewolff/kanban-kit/issues/2092))
- Benachrichtigung: Integrationstest für eingeschaltete Projekte ([#2091](https://github.com/mannewolff/kanban-kit/issues/2091))
- Benachrichtigung: Test für Label-Anlass ohne Karte ([#2090](https://github.com/mannewolff/kanban-kit/issues/2090))
- Benachrichtigung: Doku für Nutzung und Rechte ([#2084](https://github.com/mannewolff/kanban-kit/issues/2084))
- Benachrichtigung: Projektschalter auf der Projektseite ([#2083](https://github.com/mannewolff/kanban-kit/issues/2083))
- Benachrichtigung: Personenschalter und Ruhezeit auf der Profilseite ([#2082](https://github.com/mannewolff/kanban-kit/issues/2082))
- Vollauf und Änderungsprüfung getrennte PIT-Berichte ([#2087](https://github.com/mannewolff/kanban-kit/issues/2087))
- Benachrichtigung: Job, Aufbewahrung und Szenarientest ([#2081](https://github.com/mannewolff/kanban-kit/issues/2081))
- Benachrichtigung: Mail-Handler und Inhalte der Mails ([#2080](https://github.com/mannewolff/kanban-kit/issues/2080))
- Benachrichtigung: Zustellungen prüfen und in die Outbox einplanen ([#2079](https://github.com/mannewolff/kanban-kit/issues/2079))
- Benachrichtigung: Anlässe aus Kartenlabels erkennen ([#2078](https://github.com/mannewolff/kanban-kit/issues/2078))
- Benachrichtigung: Anlässe aus Läufen erkennen ([#2077](https://github.com/mannewolff/kanban-kit/issues/2077))
- Benachrichtigung: Schalter und Ruhezeit im Backend ([#2076](https://github.com/mannewolff/kanban-kit/issues/2076))
- Benachrichtigung: Label-Ereignisse mit Zeilen-ID lesen ([#2075](https://github.com/mannewolff/kanban-kit/issues/2075))
- Benachrichtigung: Läufe und Anlässe aus nightrun lesen ([#2074](https://github.com/mannewolff/kanban-kit/issues/2074))
- Benachrichtigung: Schema und Domänenregeln ([#2073](https://github.com/mannewolff/kanban-kit/issues/2073))
- Regeltexte: Sperrschwelle statt harter Grenze für die Testabdeckung ([#2067](https://github.com/mannewolff/kanban-kit/issues/2067))
- jacoco-check entfällt, der Build-Dienst fährt den Treiber ([#2066](https://github.com/mannewolff/kanban-kit/issues/2066))
- Konfiguration geändert
- Abdeckungsprüfung in buildChecks eintragen ([#2065](https://github.com/mannewolff/kanban-kit/issues/2065))
- Treiber urteilt über die Testabdeckung des Backends ([#2064](https://github.com/mannewolff/kanban-kit/issues/2064))
- Kartenmodul schreibt auch Abdeckungslücken ([#2063](https://github.com/mannewolff/kanban-kit/issues/2063))
- Token-Datei nur innerhalb ihres Verzeichnisses lesen ([#2058](https://github.com/mannewolff/kanban-kit/issues/2058))
- Token des tbx-Logins nur an den Host seines Logins senden ([#2059](https://github.com/mannewolff/kanban-kit/issues/2059))
- claude-workflow-kit 6.1.1
- claude-workflow-kit 6.1.0
- chore: v3.15.1
- OpenApiConfig in sonar.coverage.exclusions nachziehen
- Sonar-Smells mit Umbau: S4449, S135, S3398, S9381 ([#2057](https://github.com/mannewolff/kanban-kit/issues/2057))
- Sonar-Smells Backend: mechanische Ersetzungen ([#2056](https://github.com/mannewolff/kanban-kit/issues/2056))
- Sonar-Smells Frontend: mechanische Ersetzungen ([#2055](https://github.com/mannewolff/kanban-kit/issues/2055))
- Token der Hauptkopie nur an den Host der Hauptkopie senden ([#2054](https://github.com/mannewolff/kanban-kit/issues/2054))

## [3.15.0] – 2026-11-04

- chore: v3.14.1
- Mutationstreiber im Worktree: Token-Datei aus der Hauptkopie lesen ([#2053](https://github.com/mannewolff/kanban-kit/issues/2053))
- Kit-Labels kit:repair und kit:hotfix ins Register und in den Standardsatz ([#2049](https://github.com/mannewolff/kanban-kit/issues/2049))
- Stream statt Schleife in Durchsatzermittlung.ermittle ([#1857](https://github.com/mannewolff/kanban-kit/issues/1857))
- Stream statt Schleife in VorhabenLage.prognose ([#1856](https://github.com/mannewolff/kanban-kit/issues/1856))
- claude-workflow-kit 5.4.13
- Änderungen durch install.mjs 5.4.12
- Listenansicht: Filtertaste „Fachpläne“ ([#2045](https://github.com/mannewolff/kanban-kit/issues/2045))
- Mutant der Kosten-Abhaengigkeit in useLeitstandDaten getoetet ([#2038](https://github.com/mannewolff/kanban-kit/issues/2038))
- Ersatz-Array in VorhabenPlatte entfernt ([#2037](https://github.com/mannewolff/kanban-kit/issues/2037))
- Mutanten in VorhabenKostenZeile durch Tests getoetet ([#2036](https://github.com/mannewolff/kanban-kit/issues/2036))
- Mutanten in VerbrauchVorhaben durch Tests getoetet ([#2035](https://github.com/mannewolff/kanban-kit/issues/2035))
- S2301 an betragMitVermerk begruendet unterdrueckt ([#2039](https://github.com/mannewolff/kanban-kit/issues/2039))
- Lokale Aufbewahrungsgrenze umbenannt ([#2042](https://github.com/mannewolff/kanban-kit/issues/2042))
- Verschachtelten Ternary in MobilerLauf aufgeloest ([#2025](https://github.com/mannewolff/kanban-kit/issues/2025))
- Fensterbeginn ohne nullbare Stream-Elemente ([#2041](https://github.com/mannewolff/kanban-kit/issues/2041))
- Gespeicherten Endgrund null-sicher lesen ([#1939](https://github.com/mannewolff/kanban-kit/issues/1939))
- Record-Pattern fuer ZuWenigDaten ([#2040](https://github.com/mannewolff/kanban-kit/issues/2040))
- Record-Pattern im VorschauFilter ([#1938](https://github.com/mannewolff/kanban-kit/issues/1938))
- PermissionChecker ohne transaktionalen Selbstaufruf ([#2013](https://github.com/mannewolff/kanban-kit/issues/2013))
- LabelService ohne transaktionalen Selbstaufruf ([#1858](https://github.com/mannewolff/kanban-kit/issues/1858))
- Kostenbetrag ohne doppelten Nullable-Zugriff ([#2043](https://github.com/mannewolff/kanban-kit/issues/2043))
- AUTH_MUSTER in GEHEIMNIS_MUSTER umbenannt ([#2024](https://github.com/mannewolff/kanban-kit/issues/2024))

## [3.14.0] – 2026-11-03

- chore: v3.13.2
- follow-redirects auf 1.16.2 gehoben (CVE-2026-116689)
- chore: v3.13.1
- Mutanten im VorhabenKostenService getoetet ([#2026](https://github.com/mannewolff/kanban-kit/issues/2026))
- Mutanten in KostenVoraussage Zeilen 323 und 325 getötet ([#2027](https://github.com/mannewolff/kanban-kit/issues/2027))
- Abdeckung der Kostenvoraussage wieder vollstaendig ([#2029](https://github.com/mannewolff/kanban-kit/issues/2029))
- Kostenzeile auf der Platte Vorhaben und im Detail eines Vorhabens ([#2006](https://github.com/mannewolff/kanban-kit/issues/2006))
- Aufrufe fuer die Kostenzeile je Board und je Vorhaben ([#2005](https://github.com/mannewolff/kanban-kit/issues/2005))
- Voraussagen und tatsaechliche Kosten je Vorhaben festhalten ([#2004](https://github.com/mannewolff/kanban-kit/issues/2004))
- Mutanten in pushAbo.ts Zeilen 28, 40, 57 und 58 getötet ([#2023](https://github.com/mannewolff/kanban-kit/issues/2023))
- Mutanten in push.ts Zeile 20 getötet ([#2022](https://github.com/mannewolff/kanban-kit/issues/2022))
- Mutanten in useProjectStrictness getötet ([#2021](https://github.com/mannewolff/kanban-kit/issues/2021))
- Mutanten in MeldbareLaeufe Zeilen 98 und 99 getötet ([#2020](https://github.com/mannewolff/kanban-kit/issues/2020))
- Mutanten in LaufMeldeService Zeilen 69, 77 und 111 getötet ([#2019](https://github.com/mannewolff/kanban-kit/issues/2019))
- Mutanten in PushAboService Zeile 117 getötet ([#2018](https://github.com/mannewolff/kanban-kit/issues/2018))
- Rechnung der Kostenvoraussage aus Anforderung und Paketen ([#2003](https://github.com/mannewolff/kanban-kit/issues/2003))
- Bausteine der Kostenvoraussage: Quantil, Aufbewahrungsgrenze, Kosten je Karte ([#2002](https://github.com/mannewolff/kanban-kit/issues/2002))
- Stand je Vorhaben mit Aufgabenstufe über die Kartenfassade ([#2001](https://github.com/mannewolff/kanban-kit/issues/2001))
- Kosten je Vorhaben im Verbrauch, jede Karte genau einmal ([#2000](https://github.com/mannewolff/kanban-kit/issues/2000))
- Nach Installer 5.4.11

## [3.13.0] – 2026-10-30

- chore: v3.12.1
- Push-Modul erreicht wieder 100 % Testabdeckung ([#2016](https://github.com/mannewolff/kanban-kit/issues/2016))
- Startprotokoll-Test prüft jeden Schalternamen einzeln ([#2015](https://github.com/mannewolff/kanban-kit/issues/2015))
- Leitstand zeigt die Strenge-Stufe jedes Projekts ([#2014](https://github.com/mannewolff/kanban-kit/issues/2014))
- Mobil: Benachrichtigungen auf dem Handy einschalten, anzeigen, beenden ([#1999](https://github.com/mannewolff/kanban-kit/issues/1999))
- Mobil: Meldejob schickt je Lauf höchstens eine Nachricht ([#1998](https://github.com/mannewolff/kanban-kit/issues/1998))
- Mobil: Push-Abos je Gerät mit Board-Schaltern und Sitzungsende ([#1997](https://github.com/mannewolff/kanban-kit/issues/1997))
- Mobil: Web-Push-Grundlage mit JDK-Kryptografie, abschaltbar ([#1996](https://github.com/mannewolff/kanban-kit/issues/1996))
- Mobil: Läufe-Liste und Lauf-Ansicht unter /mobil ([#1995](https://github.com/mannewolff/kanban-kit/issues/1995))
- Mobil: Meldegrund und mobile Läufe-Liste im Backend ([#1994](https://github.com/mannewolff/kanban-kit/issues/1994))
- Nachtlauf: Lauf merkt sich das Board seines Zugangsschlüssels ([#1993](https://github.com/mannewolff/kanban-kit/issues/1993))
- Mobil: Ideen festhalten unter /mobil mit Standard-Board je Gerät ([#1992](https://github.com/mannewolff/kanban-kit/issues/1992))
- Siri-Kurzbefehl: Anleitung und abgesicherter Ingest-Aufruf ([#1991](https://github.com/mannewolff/kanban-kit/issues/1991))
- Projekt-API: Tests töten Mutanten in projects.ts ([#2012](https://github.com/mannewolff/kanban-kit/issues/2012))
- Budgetzeile: Tests töten Mutanten in LeitstandBudget.tsx ([#2011](https://github.com/mannewolff/kanban-kit/issues/2011))
- Rollen-Helfer: Tests töten Mutanten in roles.ts ([#2010](https://github.com/mannewolff/kanban-kit/issues/2010))
- Karten-Zweig: Test tötet Mutanten beim Finden des Anfangs ([#2009](https://github.com/mannewolff/kanban-kit/issues/2009))
- Herkunftsbaum: Kante im Zweig über den Vorfahren statt über dessen ID ([#2008](https://github.com/mannewolff/kanban-kit/issues/2008))

## [3.12.0] – 2026-10-29

- chore: v3.11.1
- Doku: Herkunftsbaum im Karten-Detail und Öffnen über der Karte ([#1988](https://github.com/mannewolff/kanban-kit/issues/1988))
- Karten-Detail: Verweise öffnen Karten als Dialog darüber ([#1987](https://github.com/mannewolff/kanban-kit/issues/1987))
- Herkunftsbaum: Bereich „Herkunft“ im Karten-Detail ([#1986](https://github.com/mannewolff/kanban-kit/issues/1986))
- Herkunftsbaum: Endpunkt GET /api/cards/{cardId}/tree ([#1985](https://github.com/mannewolff/kanban-kit/issues/1985))
- Nummern fremder Vorfahren gemeinsam nutzen, nur aus dem eigenen Projekt ([#1982](https://github.com/mannewolff/kanban-kit/issues/1982))
- Herkunftsbaum: Zweigauswahl je Karte in DerivationTree ([#1983](https://github.com/mannewolff/kanban-kit/issues/1983))
- Herkunftsbaum: Titel nach 60 Zeichen kürzen, aktuelle Zeile hervorheben ([#1984](https://github.com/mannewolff/kanban-kit/issues/1984))
- Ausgeblendete Vorhaben bei der Zuordnung einer Karte anbieten ([#1981](https://github.com/mannewolff/kanban-kit/issues/1981))
- RELEASING.md, bump-version und CI für Hotfix und Zurückkehren des Kits ([#1975](https://github.com/mannewolff/kanban-kit/issues/1975))
- Vorschau-Filter prüfen den dekodierten Pfad ([#1974](https://github.com/mannewolff/kanban-kit/issues/1974))
- Rate-Limit-Filter prüft den dekodierten Pfad ([#1973](https://github.com/mannewolff/kanban-kit/issues/1973))
- Projekt-ADMIN darf OWNER weder vergeben noch entziehen ([#1972](https://github.com/mannewolff/kanban-kit/issues/1972))
- Monatsbudget: Doku in nutzung.md und rollen-und-rechte.md ([#1970](https://github.com/mannewolff/kanban-kit/issues/1970))
- Monatsbudget: Budgetzeile LeitstandBudget im Bereich Verbrauch ([#1969](https://github.com/mannewolff/kanban-kit/issues/1969))
- Monatsbudget: Frontend-Aufrufe in projects.ts und nightRunUsage.ts ([#1968](https://github.com/mannewolff/kanban-kit/issues/1968))
- Monatsbudget: Abruf des Stands im Nachtlauf-Modul mit MonatsbudgetIT ([#1967](https://github.com/mannewolff/kanban-kit/issues/1967))
- Monatsbudget: Rechnung MonatsbudgetStand und laufender Monat an NightRunPeriod ([#1966](https://github.com/mannewolff/kanban-kit/issues/1966))
- Monatsbudget festlegen und entfernen: Service und Endpunkte ([#1965](https://github.com/mannewolff/kanban-kit/issues/1965))
- Monatsbudget: Spalte am Projekt und Lese-Port MonthlyBudgetReader ([#1964](https://github.com/mannewolff/kanban-kit/issues/1964))
- guava und snappy-java auf korrigierte Versionen festlegen ([#1960](https://github.com/mannewolff/kanban-kit/issues/1960))
- Gleichwertigen Mutanten in nightRunErgebnisstand.ts vermerken ([#1959](https://github.com/mannewolff/kanban-kit/issues/1959))
- Test tötet Mutanten am Zeilenschlüssel in ModellePlatte.tsx ([#1958](https://github.com/mannewolff/kanban-kit/issues/1958))

## [3.11.0] – 2026-10-28

- chore: v3.10.1
- Test schließt den Stufenzweig des Rückzugs in ModellvergleichErmittlung ([#1952](https://github.com/mannewolff/kanban-kit/issues/1952))
- Test tötet Mutanten in vorhabenName.ts ([#1943](https://github.com/mannewolff/kanban-kit/issues/1943))
- Leitstand: Platte „Modelle“ zeigt den Vergleich je Stufe ([#1949](https://github.com/mannewolff/kanban-kit/issues/1949))
- Leitstand: Vorgänge der Ergebnisdatei von Hand einliefern ([#1948](https://github.com/mannewolff/kanban-kit/issues/1948))
- Nachtlauf: Endpunkt für den Modellvergleich eines Boards ([#1947](https://github.com/mannewolff/kanban-kit/issues/1947))
- Nachtlauf: Modellvergleich je Stufe ermitteln ([#1946](https://github.com/mannewolff/kanban-kit/issues/1946))
- Nachtlauf: Laufmeldung nimmt Vorgänge je Item an ([#1945](https://github.com/mannewolff/kanban-kit/issues/1945))
- Nachtlauf: Vorgänge je Item speichern ([#1944](https://github.com/mannewolff/kanban-kit/issues/1944))
- Board-Karte: lange Wörter im Titel umbrechen ([#1942](https://github.com/mannewolff/kanban-kit/issues/1942))
- useBoardHistory: Mutations-Überlebende töten oder als gleichwertig ausnehmen ([#1937](https://github.com/mannewolff/kanban-kit/issues/1937))
- authApi: Mutations-Überlebende in auth.ts töten ([#1936](https://github.com/mannewolff/kanban-kit/issues/1936))
- adminApi.listUsers: Mutations-Überlebenden in Zeile 26 töten ([#1935](https://github.com/mannewolff/kanban-kit/issues/1935))
- AdminVorschauService: Mutations-Überlebende in Zeile 83 und 226 töten ([#1934](https://github.com/mannewolff/kanban-kit/issues/1934))
- FortschrittErmittlung: gleichwertige Null-Prüfung der Herkunft streichen ([#1933](https://github.com/mannewolff/kanban-kit/issues/1933))

## [3.10.0] – 2026-10-27

- chore: v3.9.1
- Ansicht als XY: Sprache vom Abgleich der Vorschau ausnehmen ([#1940](https://github.com/mannewolff/kanban-kit/issues/1940))
- Vorgang eröffnen: Präfix [Epic] und Beschreibung im Dialog ([#1932](https://github.com/mannewolff/kanban-kit/issues/1932))

## [3.9.0] – 2026-10-27

- chore: v3.8.1
- Ansicht als XY: Selbstauskunft vom Abgleich der Vorschau ausnehmen ([#1940](https://github.com/mannewolff/kanban-kit/issues/1940))

## [3.8.0] – 2026-10-27

- chore: v3.7.2
- Runner-Ermittlung: Herkunft eines Plans zählt nur als Anforderung, wenn sie fachlich ist ([#1931](https://github.com/mannewolff/kanban-kit/issues/1931))
- Herkunft einer Karte als Hinweis an ihrer Nummer im Board ([#1930](https://github.com/mannewolff/kanban-kit/issues/1930))
- Ansicht als XY: Doku zu Rechten, Nutzung und Sicherheitsmodell ([#1929](https://github.com/mannewolff/kanban-kit/issues/1929))
- Ansicht als XY: Hinweis statt Laufdaten in Leitstand und Nachtlauf ([#1928](https://github.com/mannewolff/kanban-kit/issues/1928))
- Ansicht als XY: Projekt-, Board-Listen-, Mitglieder- und Vorhaben-Seiten gesperrt ([#1927](https://github.com/mannewolff/kanban-kit/issues/1927))
- Ansicht als XY: Board und Kartendialog in der Vorschau gesperrt ([#1926](https://github.com/mannewolff/kanban-kit/issues/1926))
- Ansicht als XY: Start in der Nutzerliste, Einträge, Persönliches und API-Übersicht ([#1925](https://github.com/mannewolff/kanban-kit/issues/1925))
- Ansicht als XY: Balken, Sperr-Baustein und Hinweis-Baustein ([#1924](https://github.com/mannewolff/kanban-kit/issues/1924))
- Ansicht als XY: Frontend-Anbindung mit X-Vorschau und Vorschau-Zustand ([#1923](https://github.com/mannewolff/kanban-kit/issues/1923))
- Ansicht als XY: Integrationstest der sieben Szenarien ([#1922](https://github.com/mannewolff/kanban-kit/issues/1922))
- Ansicht als XY: Endpunkte zum Starten, Beenden, Protokoll und Selbstauskunft ([#1921](https://github.com/mannewolff/kanban-kit/issues/1921))
- Ansicht als XY: Schreibsperre, persönliche Pfade und Sperre des Ausprobierens ([#1920](https://github.com/mannewolff/kanban-kit/issues/1920))
- Ansicht als XY: VorschauFilter mit Sitzungsbindung und X-Vorschau-Abgleich ([#1919](https://github.com/mannewolff/kanban-kit/issues/1919))
- Ansicht als XY: Lauf-Zugriff in der Vorschau nie über den Admin hinaus ([#1918](https://github.com/mannewolff/kanban-kit/issues/1918))
- Ansicht als XY: Tabelle, Speicher und Dienst der Vorschau ([#1917](https://github.com/mannewolff/kanban-kit/issues/1917))
- Mail mit Karten-Link, wenn jemand neu zuständig wird ([#1916](https://github.com/mannewolff/kanban-kit/issues/1916))
- Direkter Link öffnet eine Karte: /projects/<Projekt>/karten/<Nummer> ([#1915](https://github.com/mannewolff/kanban-kit/issues/1915))
- Runner-Seite folgt vollständig Kupferwarte ([#1912](https://github.com/mannewolff/kanban-kit/issues/1912))
- Farbschalter System / Hell / Dunkel, gespeichert am Konto ([#1911](https://github.com/mannewolff/kanban-kit/issues/1911))
- chore: v3.7.1
- dompurify im Frontend-Lockfile auf 3.4.17 heben ([#1908](https://github.com/mannewolff/kanban-kit/issues/1908))
- chore: v3.7.0
- chore: v3.6.1
- Stufenleiste der Lauf-Kachel nennt jede Stufe sichtbar beim Namen ([#1903](https://github.com/mannewolff/kanban-kit/issues/1903))
- Spaltenköpfe bleiben beim Rollen des Boards stehen ([#1901](https://github.com/mannewolff/kanban-kit/issues/1901))

## [3.7.0] – 2026-10-26

- chore: v3.6.1
- Stufenleiste der Lauf-Kachel nennt jede Stufe sichtbar beim Namen ([#1903](https://github.com/mannewolff/kanban-kit/issues/1903))
- Spaltenköpfe bleiben beim Rollen des Boards stehen ([#1901](https://github.com/mannewolff/kanban-kit/issues/1901))

## [3.6.0] – 2026-10-22

- chore: v3.5.2
- Tests töten die Mutations-Überlebenden in laufZeitleiste.ts ([#1897](https://github.com/mannewolff/kanban-kit/issues/1897))
- Tests töten die Mutations-Überlebenden in laufFortschritt.ts ([#1896](https://github.com/mannewolff/kanban-kit/issues/1896))
- Test tötet den Mutations-Überlebenden in gleichzeitigkeitDerMeldung ([#1895](https://github.com/mannewolff/kanban-kit/issues/1895))
- Test tötet den Mutations-Überlebenden in gleichzeitigkeitDerEinheit ([#1894](https://github.com/mannewolff/kanban-kit/issues/1894))
- Test tötet die Mutations-Überlebenden in FestgefahrenAngaben ([#1893](https://github.com/mannewolff/kanban-kit/issues/1893))
- Test tötet den Mutations-Überlebenden in wartezeit ([#1892](https://github.com/mannewolff/kanban-kit/issues/1892))
- Tests töten die Mutations-Überlebenden in FortschrittErmittlung ([#1891](https://github.com/mannewolff/kanban-kit/issues/1891))
- App.test.tsx wartet auf den linkLogin-Aufruf der Link-Seite ([#1898](https://github.com/mannewolff/kanban-kit/issues/1898))
- chore: v3.5.1
- NightRunFortschrittIT erlaubt das Feld seit im Fortschritt ([#1890](https://github.com/mannewolff/kanban-kit/issues/1890))
- Nutzungsdoku und Designquelle für die neue Runner-Seite ([#1888](https://github.com/mannewolff/kanban-kit/issues/1888))
- Platte „Jetzt im Werk“ zeigt gleichzeitige Runs auf einer Zeitachse ([#1887](https://github.com/mannewolff/kanban-kit/issues/1887))
- Kettenzeilen mit Stufenleiste und Paketraster ([#1886](https://github.com/mannewolff/kanban-kit/issues/1886))
- Lage des Runs ersetzt die Instrumente, Herkunft wandert in den Fuß ([#1885](https://github.com/mannewolff/kanban-kit/issues/1885))
- Rechnung für Zustandssatz, Stufenzeit, Paketraster und Zeitachse der Runner-Seite ([#1884](https://github.com/mannewolff/kanban-kit/issues/1884))
- Fortschritt meldet den Beginn der laufenden Stufe ([#1883](https://github.com/mannewolff/kanban-kit/issues/1883))
- Design Plan
- Leitstand-Gleichzeitigkeit (4/4): Platte „Letzter Run“ zeigt Marken, Nutzungs-Doku ([#1880](https://github.com/mannewolff/kanban-kit/issues/1880))
- Leitstand-Gleichzeitigkeit (3/4): Lauf-Ansicht zeigt Angaben und Marken je Paket ([#1879](https://github.com/mannewolff/kanban-kit/issues/1879))
- Leitstand-Gleichzeitigkeit (2/4): Frontend-Daten, Handweg, Wartezeit-Format und Wörterbuch ([#1878](https://github.com/mannewolff/kanban-kit/issues/1878))
- Leitstand-Gleichzeitigkeit (1/4): concurrent, checkWaitMs, deferredAtMerge annehmen und speichern ([#1877](https://github.com/mannewolff/kanban-kit/issues/1877))

## [3.5.0] – 2026-10-21

- chore: v3.4.2
- Sicherungs-Abbild: age und rclone mit Go 1.27.3 aus den Quellen bauen ([#1875](https://github.com/mannewolff/kanban-kit/issues/1875))
- Caddy auf 2.11.7 heben, Sicherheitsausnahmen nachziehen ([#1874](https://github.com/mannewolff/kanban-kit/issues/1874))
- epicsApi.list: URL im Test pruefen ([#1873](https://github.com/mannewolff/kanban-kit/issues/1873))
- Convinience Scripte in .gitignore
- Maven-Pruefungen laufen vorab statt gleichzeitig
- chore: v3.4.1
- Vorhaben-Massenzuordnung: Nutzungsdoku Mehrfachauswahl nachziehen ([#1870](https://github.com/mannewolff/kanban-kit/issues/1870))
- Vorhaben-Massenzuordnung: Rückfrage, Ausführung und Meldungen im BoardView ([#1869](https://github.com/mannewolff/kanban-kit/issues/1869))
- Vorhaben-Massenzuordnung: Taste und Menü in der BulkActionBar, API bulkAssign ([#1868](https://github.com/mannewolff/kanban-kit/issues/1868))
- Vorhaben-Massenzuordnung: Endpunkt POST /api/cards/bulk-parent mit Szenario-Integrationstests ([#1867](https://github.com/mannewolff/kanban-kit/issues/1867))
- Vorhaben-Massenzuordnung: Regel VorhabenMassenzuordnung und Fassade EpicService.assignParentBulk ([#1866](https://github.com/mannewolff/kanban-kit/issues/1866))
- Übersicht der GitHub-Actions-Secrets dokumentieren ([#1861](https://github.com/mannewolff/kanban-kit/issues/1861))
- CI und SonarQube laufen auch auf dem Pruefzweig kit-pruefung ([#1859](https://github.com/mannewolff/kanban-kit/issues/1859))
- Auslieferung: Meldung aus dem eigenen Deploy-Workflow ([#1839](https://github.com/mannewolff/kanban-kit/issues/1839))

## [3.4.0] – 2026-10-19

- chore: v3.3.2
- GET /api/kanban/labels liefert die Labels des gebundenen Boards ([#1855](https://github.com/mannewolff/kanban-kit/issues/1855))
- Mutations-Ueberlebende in prognose.ts toeten ([#1854](https://github.com/mannewolff/kanban-kit/issues/1854))
- Mutations-Ueberlebende in auslieferung.ts toeten ([#1853](https://github.com/mannewolff/kanban-kit/issues/1853))
- Mutations-Ueberlebende in AuslieferungPlatte toeten ([#1852](https://github.com/mannewolff/kanban-kit/issues/1852))
- chore: v3.3.1
- Zeitzonentest in prognose.test.ts ohne Wechsel von process.env.TZ ([#1851](https://github.com/mannewolff/kanban-kit/issues/1851))
- Mutations-Ueberlebende in Durchsatzermittlung toeten ([#1850](https://github.com/mannewolff/kanban-kit/issues/1850))
- Mutations-Ueberlebende in AuslieferungsErmittlung beseitigen ([#1849](https://github.com/mannewolff/kanban-kit/issues/1849))
- Mutations-Ueberlebende in Fertigprognose toeten ([#1848](https://github.com/mannewolff/kanban-kit/issues/1848))
- Mutations-Ueberlebende in VorhabenLage toeten, Zweigabdeckung schliessen ([#1847](https://github.com/mannewolff/kanban-kit/issues/1847))
- ESLint-Gate: react/hook-use-state und no-await-in-loop aufnehmen ([#1846](https://github.com/mannewolff/kanban-kit/issues/1846))
- Sonar S9149: verdeckende Fabrikmethoden der Herkunfts- und Anforderungs-Ausnahmen umbenennen ([#1845](https://github.com/mannewolff/kanban-kit/issues/1845))
- Sieben gepruefte Sonar-Befunde mit Begruendung ablehnen ([#1844](https://github.com/mannewolff/kanban-kit/issues/1844))
- Sonar-Sync holt Bugs und Vulnerabilities unabhaengig vom Schweregrad ([#1843](https://github.com/mannewolff/kanban-kit/issues/1843))
- Sonar S5665/S5663: Escape-Folgen in OpenAPI-Textbloecken aufloesen ([#1842](https://github.com/mannewolff/kanban-kit/issues/1842))
- Sonar S7761: dataset statt removeAttribute in AppShell ([#1740](https://github.com/mannewolff/kanban-kit/issues/1740))
- Sonar S7761: dataset statt setAttribute in AppShell ([#1739](https://github.com/mannewolff/kanban-kit/issues/1739))
- Sonar S1192: Literal "card_number" in NightRunRepositoryAdapter als Konstante ([#1738](https://github.com/mannewolff/kanban-kit/issues/1738))
- Sonar S1192: Literal "stage" in NightRunRepositoryAdapter als Konstante ([#1737](https://github.com/mannewolff/kanban-kit/issues/1737))
- Sonar S1192: Literal "cardNumber" in NightRunRepositoryAdapter als Konstante ([#1736](https://github.com/mannewolff/kanban-kit/issues/1736))
- Sonar S1192: Literal "Label " in FreigabeLabelException als Konstante ([#1689](https://github.com/mannewolff/kanban-kit/issues/1689))
- Sonar S8786: Regex mit Backtracking in einzeilig ersetzt ([#1634](https://github.com/mannewolff/kanban-kit/issues/1634))
- Sonar S1845: Feld PRUEFER in NachtFreigabe zu PRUEFERZAHLEN umbenannt ([#1605](https://github.com/mannewolff/kanban-kit/issues/1605))
- Sonar S3358: verschachtelte Ternary in balkenHoehenMitLuecken aufgelöst ([#1563](https://github.com/mannewolff/kanban-kit/issues/1563))
- Auslieferung: Doku zu Platte, Rechten und Token ([#1837](https://github.com/mannewolff/kanban-kit/issues/1837))
- Auslieferung: Platte im Leitstand ([#1836](https://github.com/mannewolff/kanban-kit/issues/1836))
- Auslieferung: Lese-Schnittstelle für die Platte und Szenarien-IT ([#1835](https://github.com/mannewolff/kanban-kit/issues/1835))
- Auslieferung: Melde-Schnittstelle /api/kanban/deployments ([#1834](https://github.com/mannewolff/kanban-kit/issues/1834))
- Auslieferung: Speicherung und Melde-Dienst ([#1833](https://github.com/mannewolff/kanban-kit/issues/1833))
- Auslieferung: Domäne und Kennzahlen-Ermittlung (DORA) ([#1832](https://github.com/mannewolff/kanban-kit/issues/1832))
- Leitstand-Prognose: Nutzungsdoku zur Platte Vorhaben ([#1830](https://github.com/mannewolff/kanban-kit/issues/1830))
- Leitstand-Prognose: Platte Vorhaben als eigene Komponente mit Prognosezeile ([#1829](https://github.com/mannewolff/kanban-kit/issues/1829))
- Leitstand-Prognose: Abruf, Ladezustand und Textlogik im Frontend ([#1828](https://github.com/mannewolff/kanban-kit/issues/1828))
- Leitstand-Prognose: Szenariotests gegen die Datenbank ([#1827](https://github.com/mannewolff/kanban-kit/issues/1827))
- Leitstand-Prognose: Abruf epic-forecast mit Dienst und Controller ([#1826](https://github.com/mannewolff/kanban-kit/issues/1826))
- Leitstand-Prognose: Lage, Zählung und ausstehende Dokumente je Vorhaben ([#1825](https://github.com/mannewolff/kanban-kit/issues/1825))
- Leitstand-Prognose: Durchsatz je Tag aus den Aufenthalten ([#1824](https://github.com/mannewolff/kanban-kit/issues/1824))
- Leitstand-Prognose: Tagesgrenze 12 Uhr und exakte Fertigprognose ([#1823](https://github.com/mannewolff/kanban-kit/issues/1823))
- Änderungen durch install.mjs 5.3.0

## [3.3.0] – 2026-10-16

- chore: v3.2.1
- Doku: Anmeldung per Einmalcode, Betriebsvariablen und Upgrade-Hinweise ([#1818](https://github.com/mannewolff/kanban-kit/issues/1818))
- Passwort-Hash und Encoder entfernen, Migration V58 ([#1817](https://github.com/mannewolff/kanban-kit/issues/1817))
- Passwort-Login, Reset und Verifikationsmail entfernen ([#1816](https://github.com/mannewolff/kanban-kit/issues/1816))
- Link-Seite, Registrierung ohne Passwort und Routen ([#1815](https://github.com/mannewolff/kanban-kit/issues/1815))
- Anmeldeschirm mit Code statt Passwort ([#1814](https://github.com/mannewolff/kanban-kit/issues/1814))
- Auth-Integrationstests auf den Code-Ablauf umstellen ([#1813](https://github.com/mannewolff/kanban-kit/issues/1813))
- Integrationstests der übrigen Module auf TestAnmeldung umstellen ([#1812](https://github.com/mannewolff/kanban-kit/issues/1812))
- Integrationstests im Modul nightrun auf TestAnmeldung umstellen ([#1811](https://github.com/mannewolff/kanban-kit/issues/1811))
- Integrationstests im Modul kanbancompat auf TestAnmeldung umstellen ([#1810](https://github.com/mannewolff/kanban-kit/issues/1810))
- Testhilfe TestAnmeldung, Integrationstests im Modul card umstellen ([#1809](https://github.com/mannewolff/kanban-kit/issues/1809))
- Registrierung ohne Passwort mit sofortigem Anmeldecode ([#1808](https://github.com/mannewolff/kanban-kit/issues/1808))
- Bremse je Herkunft für Code-Anforderung und Code-Eingabe ([#1807](https://github.com/mannewolff/kanban-kit/issues/1807))
- Endpunkte /api/auth/code und Szenarien der Code-Anmeldung ([#1806](https://github.com/mannewolff/kanban-kit/issues/1806))
- Code und Link einlösen im LoginService ([#1805](https://github.com/mannewolff/kanban-kit/issues/1805))
- Code anfordern: Dienst, Grenze je Adresse, Mail mit Code und Link ([#1804](https://github.com/mannewolff/kanban-kit/issues/1804))
- Tabelle login_code mit atomarem Verbrauch und Code-HMAC ([#1803](https://github.com/mannewolff/kanban-kit/issues/1803))
- Sitzung 30 Tage, gleitend verlängert ([#1802](https://github.com/mannewolff/kanban-kit/issues/1802))
- Verstummte Läufe im Plattform-Leitstand als Störung quittierbar ([#1800](https://github.com/mannewolff/kanban-kit/issues/1800))

## [3.2.0] – 2026-10-15

- chore: v3.1.1
- Abdeckung auf 100 %: FortschrittErmittlung, CardLabelEventRepositoryAdapter, ThroughputFilter ([#1796](https://github.com/mannewolff/kanban-kit/issues/1796))
- Mutations-Überlebende in BoardFlussService beseitigt ([#1795](https://github.com/mannewolff/kanban-kit/issues/1795))
- Mutations-Überlebende in NacharbeitErmittlung beseitigt ([#1794](https://github.com/mannewolff/kanban-kit/issues/1794))
- Mutations-Überlebende in FlussNachtrag beseitigt ([#1793](https://github.com/mannewolff/kanban-kit/issues/1793))
- Mutations-Überlebende in AlterErmittlung beseitigt ([#1792](https://github.com/mannewolff/kanban-kit/issues/1792))
- Mutations-Überlebende in FlussErmittlung beseitigt ([#1791](https://github.com/mannewolff/kanban-kit/issues/1791))
- Mutations-Überlebende in FlussRekonstruktion beseitigt ([#1790](https://github.com/mannewolff/kanban-kit/issues/1790))
- Mutations-Überlebende in nacharbeit.ts beseitigt ([#1789](https://github.com/mannewolff/kanban-kit/issues/1789))
- Mutations-Überlebende in fluss.ts getötet ([#1788](https://github.com/mannewolff/kanban-kit/issues/1788))
- Mutations-Überlebende in NacharbeitPlatte getötet ([#1787](https://github.com/mannewolff/kanban-kit/issues/1787))
- Mutations-Überlebende in FlussPlatte getötet ([#1786](https://github.com/mannewolff/kanban-kit/issues/1786))
- Mutations-Überlebende in AlterInArbeitPlatte getötet ([#1785](https://github.com/mannewolff/kanban-kit/issues/1785))
- Nachtlauf-Fortschritt: Wegleiste folgerichtig ([#1783](https://github.com/mannewolff/kanban-kit/issues/1783))
- Leitstand-Fluss: Platten in die Leitstand-Seite einbauen und dokumentieren ([#1778](https://github.com/mannewolff/kanban-kit/issues/1778))
- Leitstand-Alter: Komponente AlterInArbeitPlatte ([#1777](https://github.com/mannewolff/kanban-kit/issues/1777))
- Leitstand-Fluss: Komponente FlussPlatte ([#1776](https://github.com/mannewolff/kanban-kit/issues/1776))
- Leitstand-Fluss: Frontend-API flow/aging und reine Rechnung lib/fluss.ts ([#1775](https://github.com/mannewolff/kanban-kit/issues/1775))
- Leitstand-Fluss: Szenario-Integrationstest FlussUndAlterSzenarienIT ([#1774](https://github.com/mannewolff/kanban-kit/issues/1774))
- Leitstand-Fluss: BoardFlussService und Endpunkte /dashboard/flow und /dashboard/aging ([#1773](https://github.com/mannewolff/kanban-kit/issues/1773))
- Leitstand-Fluss: Regionszone nach common.web verlegen ([#1766](https://github.com/mannewolff/kanban-kit/issues/1766))
- Zuordnungsprüfung: verlegten oder gelöschten Test ohne Quelle übergehen ([#1779](https://github.com/mannewolff/kanban-kit/issues/1779))
- Leitstand-Alter: reine Altersermittlung AlterErmittlung mit 85-%-Schwelle ([#1772](https://github.com/mannewolff/kanban-kit/issues/1772))
- Leitstand-Fluss: reine Tagesermittlung FlussErmittlung ([#1771](https://github.com/mannewolff/kanban-kit/issues/1771))
- Leitstand-Fluss: einmaliger Nachtrag aus dem Spaltenverlauf ([#1770](https://github.com/mannewolff/kanban-kit/issues/1770))
- Leitstand-Fluss: reine Rekonstruktion FlussRekonstruktion aus dem Spaltenverlauf ([#1769](https://github.com/mannewolff/kanban-kit/issues/1769))
- Leitstand-Fluss: Erfassung der Zustandswechsel im CardRepositoryAdapter ([#1768](https://github.com/mannewolff/kanban-kit/issues/1768))
- Leitstand-Fluss: Tabelle der Zustandsaufenthalte (V56), Flusslage und Port ([#1767](https://github.com/mannewolff/kanban-kit/issues/1767))
- Nachtlauf-Fortschritt: Laufstand des Runners über die Lauf-ID zuordnen, eigene Signale für Pakete und Abdeckung ([#1764](https://github.com/mannewolff/kanban-kit/issues/1764))
- Leitstand-Nacharbeit: Doku zur Platte und zum Recht ([#1761](https://github.com/mannewolff/kanban-kit/issues/1761))
- Leitstand-Nacharbeit: Platte in den Board-Leitstand einbinden ([#1760](https://github.com/mannewolff/kanban-kit/issues/1760))
- Leitstand-Nacharbeit: Komponente NacharbeitPlatte mit Verlauf und Kartenliste ([#1759](https://github.com/mannewolff/kanban-kit/issues/1759))
- Leitstand-Nacharbeit: Wochenleiste und Grundlinie in die Leitstand-Bausteine auslagern ([#1758](https://github.com/mannewolff/kanban-kit/issues/1758))
- Leitstand-Nacharbeit: Endpunkt GET /api/boards/{boardId}/night-run-rework ([#1757](https://github.com/mannewolff/kanban-kit/issues/1757))
- Leitstand-Nacharbeit: reine Ermittlung NacharbeitErmittlung ([#1756](https://github.com/mannewolff/kanban-kit/issues/1756))
- Leitstand-Nacharbeit: Lauf-Spuren über die Fassaden von card und comment ([#1755](https://github.com/mannewolff/kanban-kit/issues/1755))
- Leitstand-Nacharbeit: Label-Ereignisse mit Herkunft erfassen (V55) ([#1754](https://github.com/mannewolff/kanban-kit/issues/1754))
- Leitstand-Nacharbeit: Wochenfenster nach common auslagern ([#1753](https://github.com/mannewolff/kanban-kit/issues/1753))
- Mutationsprüfung liest die Stufe eines Prüfkommandos auch unter stage ([#1743](https://github.com/mannewolff/kanban-kit/issues/1743))
- Runner jetzt: quittierter, verstummter Lauf fällt heraus, Zeile nennt Beginn, Token und letzte Meldung ([#1742](https://github.com/mannewolff/kanban-kit/issues/1742))
- Leitstand: Einheit der Implementierungszeit im Kopf, auf den Balken nur die Minutenzahl ([#1741](https://github.com/mannewolff/kanban-kit/issues/1741))

## [3.1.0] – 2026-10-14

- chore: v3.0.1
- Abdeckung der Nachtlauf-Klassen aus Wartegrund und Runner jetzt geschlossen ([#1735](https://github.com/mannewolff/kanban-kit/issues/1735))
- Äquivalenten Mutanten in RunnerLage.ende aufgelöst ([#1734](https://github.com/mannewolff/kanban-kit/issues/1734))
- Test: beendeter Upload-Lauf verwirft seine Stufen ([#1733](https://github.com/mannewolff/kanban-kit/issues/1733))
- Stryker-Ausnahme für die Abhängigkeitsliste von starteZug wirksam gemacht ([#1732](https://github.com/mannewolff/kanban-kit/issues/1732))
- Doku: Runner jetzt und Wartegrund ([#1731](https://github.com/mannewolff/kanban-kit/issues/1731))
- Kartendialog: Abschnitt Wartegrund ([#1730](https://github.com/mannewolff/kanban-kit/issues/1730))
- Nachtlauf-Seite: Bereich Runner jetzt ([#1729](https://github.com/mannewolff/kanban-kit/issues/1729))
- Wartegrund einer Ready-Karte ableiten und unter /night-wait lesen ([#1728](https://github.com/mannewolff/kanban-kit/issues/1728))
- Runner-Lage ableiten und unter /night-runs/now lesen ([#1727](https://github.com/mannewolff/kanban-kit/issues/1727))
- Bewertung der Ready-Karten annehmen und speichern ([#1726](https://github.com/mannewolff/kanban-kit/issues/1726))
- Laufbericht nimmt die laufenden Stufen an ([#1725](https://github.com/mannewolff/kanban-kit/issues/1725))
- Knopf kit:nightrun im Kopf der Ready-Spalte ([#1708](https://github.com/mannewolff/kanban-kit/issues/1708))
- Mutations-Überlebende in useFingerZiehen.ts beseitigt ([#1720](https://github.com/mannewolff/kanban-kit/issues/1720))
- Mutations-Überlebende in tabletQuer.ts beseitigt ([#1719](https://github.com/mannewolff/kanban-kit/issues/1719))
- Mutations-Überlebende in fingerZiehen.ts beseitigt ([#1718](https://github.com/mannewolff/kanban-kit/issues/1718))
- Tablet quer: Dialoghöhe, Gerätekennzeichen, Nutzerdoku und Desktop-Gegenprobe ([#1717](https://github.com/mannewolff/kanban-kit/issues/1717))
- Tablet quer: Erklärungen an gesperrten Elementen, Vorhaben-Kennzeichen und Leitstand ([#1716](https://github.com/mannewolff/kanban-kit/issues/1716))
- Tablet quer: Erklärungen in Kartenansicht, Labelverwaltung, Sammelaktion und Filter ([#1715](https://github.com/mannewolff/kanban-kit/issues/1715))
- Tablet quer: Bausteine Erklaerung und ErklaerungInfo, Labels auf der Karte ([#1714](https://github.com/mannewolff/kanban-kit/issues/1714))
- Tablet quer: Listenansicht und Spaltenbreiten per Finger ([#1713](https://github.com/mannewolff/kanban-kit/issues/1713))
- Tablet quer: Karten und Spalten des Boards per Finger ziehen ([#1712](https://github.com/mannewolff/kanban-kit/issues/1712))
- Tablet quer: Logik und Hook für das Ziehen per Finger ([#1711](https://github.com/mannewolff/kanban-kit/issues/1711))
- Tablet quer: Erkennung der Betriebsart und Board-Layout für fünf Spalten ([#1710](https://github.com/mannewolff/kanban-kit/issues/1710))

## [3.0.0] – 2026-10-14

- chore: v2.29.1
- Leitstand: gestartete Karte ohne Ziel-Label zeigt die volle Kette als Ziel ([#1702](https://github.com/mannewolff/kanban-kit/issues/1702))
- Mutation: Vorgabesprache von formatDueDate über das Gebietsschema prüfen ([#1705](https://github.com/mannewolff/kanban-kit/issues/1705))
- Stufenleiste: Kette starten setzt das angezeigte Ziel als Label mit ([#1695](https://github.com/mannewolff/kanban-kit/issues/1695))
- Doku: Anhänge einer Karte über das Projekt-Token lesen ([#1701](https://github.com/mannewolff/kanban-kit/issues/1701))
- Kanban-Compat: Integrationstest für Anhänge über das Projekt-Token ([#1700](https://github.com/mannewolff/kanban-kit/issues/1700))
- Kanban-Compat: KanbanAnhangController mit Liste und Download als verlässlicher Vertrag ([#1699](https://github.com/mannewolff/kanban-kit/issues/1699))
- Kanban-Compat: Lese-Dienst KanbanAnhangService mit Board-Grenze ([#1698](https://github.com/mannewolff/kanban-kit/issues/1698))
- AttachmentService: kartenbezogener Download downloadOnCard ([#1697](https://github.com/mannewolff/kanban-kit/issues/1697))
- Principal-Hilfe und Beschreibungstexte in KanbanAuthentifizierung ausgelagert ([#1696](https://github.com/mannewolff/kanban-kit/issues/1696))
- Sonar: Ladekette der Sprache mit void kennzeichnen ([#1693](https://github.com/mannewolff/kanban-kit/issues/1693))
- Mutations-Überlebende in sprachwaechter.ts beseitigt ([#1687](https://github.com/mannewolff/kanban-kit/issues/1687))
- Statische Mutanten in laufFortschritt.ts beseitigt ([#1686](https://github.com/mannewolff/kanban-kit/issues/1686))
- Mutant der Fälligkeitsgrenze in dueDate.ts getötet ([#1685](https://github.com/mannewolff/kanban-kit/issues/1685))
- Mutanten von STATUS_NAMEN in columnMeta.ts getötet ([#1684](https://github.com/mannewolff/kanban-kit/issues/1684))
- Statische Mutanten in apiAusprobieren.ts beseitigt ([#1683](https://github.com/mannewolff/kanban-kit/issues/1683))
- Äquivalenten Mutanten in EditModeContext.tsx beseitigt ([#1682](https://github.com/mannewolff/kanban-kit/issues/1682))
- Mutant der Objektprüfung in language.ts getötet ([#1681](https://github.com/mannewolff/kanban-kit/issues/1681))
- Mutanten der Symbolnamen in LaufArtSymbol.tsx getötet ([#1680](https://github.com/mannewolff/kanban-kit/issues/1680))
- Mutanten in verbrauchZeitraum.ts getötet ([#1679](https://github.com/mannewolff/kanban-kit/issues/1679))
- Mutant der Sprachvorgabe in nightRunHandoff.ts getötet ([#1678](https://github.com/mannewolff/kanban-kit/issues/1678))
- Tote Sprachvorgabe in nachtlaufFormat.ts entfernt ([#1677](https://github.com/mannewolff/kanban-kit/issues/1677))
- Mutanten der Sprachvorgabe in leitstand.ts getötet ([#1676](https://github.com/mannewolff/kanban-kit/issues/1676))

## [2.29.0] – 2026-10-13

- chore: v2.28.1
- Werte über den Balken von Durchsatz und Implementierungszeit ([#1675](https://github.com/mannewolff/kanban-kit/issues/1675))
- Doku: Systemlabels erklären sich selbst ([#1674](https://github.com/mannewolff/kanban-kit/issues/1674))
- Erklärung in Menüs, Label-Auswahl und Labelverwaltung ([#1673](https://github.com/mannewolff/kanban-kit/issues/1673))
- Erklärung am Label auf Karte, im Karten-Detail und in den Standard-Labels ([#1672](https://github.com/mannewolff/kanban-kit/issues/1672))
- Erklärungstexte der Systemlabels in beiden Sprachen ([#1671](https://github.com/mannewolff/kanban-kit/issues/1671))
- Kit-Namen: Schutzregel je Sache in der Antwort ([#1670](https://github.com/mannewolff/kanban-kit/issues/1670))
- Kit-Namen: kit:on-hold ins Register aufgenommen ([#1667](https://github.com/mannewolff/kanban-kit/issues/1667))
- Sprache: Ausnahmeliste des Wächters geleert, Kartenfelder auf Englisch ([#1661](https://github.com/mannewolff/kanban-kit/issues/1661))
- Sprache: Administration, Admin-Bereich und API-Übersicht auf Englisch ([#1660](https://github.com/mannewolff/kanban-kit/issues/1660))
- Sprache: Nachtlauf-Seite auf Englisch ([#1659](https://github.com/mannewolff/kanban-kit/issues/1659))
- Sprache: Nachtlauf-Bausteine auf Englisch ([#1658](https://github.com/mannewolff/kanban-kit/issues/1658))
- Sprache: Plattform-Leitstand auf Englisch ([#1657](https://github.com/mannewolff/kanban-kit/issues/1657))
- Sprache: Leitstand auf Englisch ([#1656](https://github.com/mannewolff/kanban-kit/issues/1656))
- Sprache: Vorhaben auf Englisch ([#1655](https://github.com/mannewolff/kanban-kit/issues/1655))
- Sprache: Karten-Dialoge und Kartensuche auf Englisch ([#1654](https://github.com/mannewolff/kanban-kit/issues/1654))
- Sprache: Karten-Detail auf Englisch ([#1653](https://github.com/mannewolff/kanban-kit/issues/1653))
- Sprache: Board-Ansicht auf Englisch ([#1652](https://github.com/mannewolff/kanban-kit/issues/1652))
- Sprache: Projekte, Boards, Mitglieder, Rollen und Profil auf Englisch ([#1651](https://github.com/mannewolff/kanban-kit/issues/1651))
- Sprache: Rahmen und Navigation auf Englisch ([#1650](https://github.com/mannewolff/kanban-kit/issues/1650))
- Sprache: Seiten vor der Anmeldung auf Englisch ([#1649](https://github.com/mannewolff/kanban-kit/issues/1649))
- Sprache: Datumsfeld in der Schreibweise der Sprache ([#1648](https://github.com/mannewolff/kanban-kit/issues/1648))
- Sprache: bereichsübergreifende lib-Formatierer ([#1647](https://github.com/mannewolff/kanban-kit/issues/1647))
- Sprache: Abschnitt „Sprache / Language“ in der Administration ([#1646](https://github.com/mannewolff/kanban-kit/issues/1646))
- Sprache: Wächtertest gegen eingebaute Literale ([#1645](https://github.com/mannewolff/kanban-kit/issues/1645))
- Sprache: Frontend-Grundlage mit Wörterbuch, Kontext und Formatierern ([#1644](https://github.com/mannewolff/kanban-kit/issues/1644))
- Sprache: alle sechs Mailarten in der eingestellten Sprache ([#1643](https://github.com/mannewolff/kanban-kit/issues/1643))
- Sprache: Meldungsschlüssel in card, board, attachment, nightrun ([#1642](https://github.com/mannewolff/kanban-kit/issues/1642))
- Sprache: Meldungsschlüssel in auth, project, accesstoken, comment, kanbancompat ([#1641](https://github.com/mannewolff/kanban-kit/issues/1641))
- Sprache: Server-Meldungen nach Zugangsart ([#1640](https://github.com/mannewolff/kanban-kit/issues/1640))
- Sprache der Installation: Einstellung und Endpunkte im Backend ([#1639](https://github.com/mannewolff/kanban-kit/issues/1639))
- Standard-Labels legen nur noch die englischen Namen an ([#1636](https://github.com/mannewolff/kanban-kit/issues/1636))
- Mutations-Überlebende in kitWortformen.ts getötet ([#1631](https://github.com/mannewolff/kanban-kit/issues/1631))
- Mutations-Überlebende in abnahmeSzenarien.ts getötet ([#1630](https://github.com/mannewolff/kanban-kit/issues/1630))
- Konfiguration auf installer 5.0

## [2.28.0] – 2026-10-12

- chore: v2.27.1
- Knopf „Abnahme durchklicken“ im Karten-Detail und Doku ([#1629](https://github.com/mannewolff/kanban-kit/issues/1629))
- Abnahme-Dialog zum Durchklicken der Szenarien ([#1628](https://github.com/mannewolff/kanban-kit/issues/1628))
- Szenarien aus dem Fachplan lesen und Abnahme-Kommentar bauen ([#1627](https://github.com/mannewolff/kanban-kit/issues/1627))
- Integrationstests nach Verlaufsfeldern und neuem Labelpaar nachziehen ([#1625](https://github.com/mannewolff/kanban-kit/issues/1625))
- Doku: Verlauf und Kommentar-Herkunft am Werkzeugzugang ([#1624](https://github.com/mannewolff/kanban-kit/issues/1624))
- Kompat-Zugang liefert Spaltenschlüssel und Herkunft, sperrt Papierkorb ([#1623](https://github.com/mannewolff/kanban-kit/issues/1623))
- Lese-Guard sperrt Karten im Papierkorb ([#1622](https://github.com/mannewolff/kanban-kit/issues/1622))
- Verlaufseintrag mit Spaltenschlüssel und Anzeigename ([#1621](https://github.com/mannewolff/kanban-kit/issues/1621))
- Kommentare tragen ihre Herkunft ([#1620](https://github.com/mannewolff/kanban-kit/issues/1620))
- installcommand in workflow config eingetragen
- Standard-Labels um kit:geklaert / kit:clarified ergänzen ([#1614](https://github.com/mannewolff/kanban-kit/issues/1614))
- Mutations-Überlebende in kitNamen.ts: Stryker-Ausnahme als Block um den Effekt ([#1609](https://github.com/mannewolff/kanban-kit/issues/1609))

## [2.27.0] – 2026-10-12

- chore: v2.26.1
- Herkunftsbaum: gelber Haken für Karten in „In review“ ([#1608](https://github.com/mannewolff/kanban-kit/issues/1608))
- Hooks für den Commitschutz eingerichtet
- Mutations-Überlebende in HerkunftsKette.java: äquivalenten Null-Wächter umgeformt ([#1604](https://github.com/mannewolff/kanban-kit/issues/1604))
- Mutations-Überlebende in FreigabeLabels.java: äquivalenten Null-Wächter umgeformt ([#1603](https://github.com/mannewolff/kanban-kit/issues/1603))
- Mutations-Überlebende in KartenBestandSuche.java: Vorhabenwahl und Auszugsgrenzen geprüft ([#1602](https://github.com/mannewolff/kanban-kit/issues/1602))
- Mutations-Überlebende in kitNamen.ts: Setter-Aufrufe nach dem Abbau geprüft ([#1601](https://github.com/mannewolff/kanban-kit/issues/1601))
- Mutations-Überlebende in nightRunLog.ts: Deutung des Sprachvergleichs in die Tests verlegt ([#1600](https://github.com/mannewolff/kanban-kit/issues/1600))

## [2.26.0] – 2026-10-11

- **API-Änderung:** GET /api/kanban/items/by-number/{number}/lineage — Herkunftskette mit Lücken ([#1580](https://github.com/mannewolff/kanban-kit/issues/1580))
- **API-Änderung:** GET /api/kanban/search mit Textsuche — neu verlässlich ([#1579](https://github.com/mannewolff/kanban-kit/issues/1579))
- **API-Änderung:** GET /api/kanban/search nach Art, Vorhaben und Zeitraum ([#1578](https://github.com/mannewolff/kanban-kit/issues/1578))
- **API-Änderung:** GET /api/kanban/items/by-number/{number} — neu verlässlich ([#1577](https://github.com/mannewolff/kanban-kit/issues/1577))
- chore: v2.25.1
- Laufstand-Wortformen Grenze und Plan-Review an das Kit-Register angleichen ([#1599](https://github.com/mannewolff/kanban-kit/issues/1599))
- Doku: Freigabe-Labels in beiden Sprachen, Namensraum des Kits und englische Wortformen ([#1597](https://github.com/mannewolff/kanban-kit/issues/1597))
- Ableitungsbaum, Vorhaben-Zeilen und Nachtlauf-Seite mit Titel-Präfixen vom Server und englischen Budgetfeldern ([#1596](https://github.com/mannewolff/kanban-kit/issues/1596))
- Stufenleiste liest Labels, Titel-Präfixe und Laufstand in beiden Sprachen ([#1595](https://github.com/mannewolff/kanban-kit/issues/1595))
- Frontend-Zugriff kitNamen.ts mit useKitNamen und Helfern ([#1594](https://github.com/mannewolff/kanban-kit/issues/1594))
- Englische Freitext-Gründe der Ergebnisdatei, Laufstand-Anker und Budgetfelder in kitWortformen ([#1593](https://github.com/mannewolff/kanban-kit/issues/1593))
- Englisches Textprotokoll: Lesetabelle kitWortformen und nightRunLog ([#1592](https://github.com/mannewolff/kanban-kit/issues/1592))
- Englische Lauf-Labels und Laufstand-Zeilen in Kettenableitung und Nacht-Freigabe ([#1591](https://github.com/mannewolff/kanban-kit/issues/1591))
- Englischer Laufstand und englische Labels in der Fortschrittsermittlung ([#1590](https://github.com/mannewolff/kanban-kit/issues/1590))
- Einlieferung nimmt englische Stufen- und Budgetnamen an ([#1589](https://github.com/mannewolff/kanban-kit/issues/1589))
- Lese-Endpunkt GET /api/kit-namen für Sachen, Titel-Präfixe und Namensraum ([#1588](https://github.com/mannewolff/kanban-kit/issues/1588))
- Englische Titel-Präfixe in Kartenart und Arbeitspaket, Heute-Nacht über alle Namen der Sache NIGHT ([#1587](https://github.com/mannewolff/kanban-kit/issues/1587))
- Schutzregel der Freigabe-Labels unter beiden Namen, Namensraum des Kits für Token gesperrt ([#1586](https://github.com/mannewolff/kanban-kit/issues/1586))
- Standard-Labels legen beide Namen je Sache an ([#1585](https://github.com/mannewolff/kanban-kit/issues/1585))
- Namen-Register KitNamen in common mit Sachen, Schutz, Titel-Präfixen und Namensraum ([#1584](https://github.com/mannewolff/kanban-kit/issues/1584))
- Doku: lesender Archivzugang der Kanban-Strecke ([#1581](https://github.com/mannewolff/kanban-kit/issues/1581))
- Herkunftsnummer vor dem Purge bewahren ([#1576](https://github.com/mannewolff/kanban-kit/issues/1576))

## [2.25.0] – 2026-10-10

- chore: v2.24.5
- Go-Lücke CVE-2026-78669 in age: Ausnahme bis 2026-10-24 ([#1572](https://github.com/mannewolff/kanban-kit/issues/1572))
- chore: v2.24.4
- Go-Lücken CVE-2026-78667 und CVE-2026-97031: rclone 1.75.2, Ausnahme für age ([#1569](https://github.com/mannewolff/kanban-kit/issues/1569))
- Referenzziel der Sicherheitspruefung: Tags mit Build-Nummer richtig ordnen ([#1568](https://github.com/mannewolff/kanban-kit/issues/1568))
- chore: v2.24.3
- CI-Mutationsjob urteilt mit Sperrschwelle 80 % und Liegezeit wie push main ([#1567](https://github.com/mannewolff/kanban-kit/issues/1567))
- Sperrende Befunde der Sicherheitspruefung im Protokoll, Ausnahme fuer CVE-2026-47890 ([#1564](https://github.com/mannewolff/kanban-kit/issues/1564))
- Mutations-Überlebende in CardCycleTimeService.java abgebaut ([#1562](https://github.com/mannewolff/kanban-kit/issues/1562))
- Mutations-Überlebende in nightRunLog.ts abgebaut ([#1561](https://github.com/mannewolff/kanban-kit/issues/1561))
- Mutations-Überlebende in nightRunErgebnisstand.ts abgebaut ([#1560](https://github.com/mannewolff/kanban-kit/issues/1560))
- Mutations-Überlebende in leitstand.ts als gleichwertig vermerkt ([#1559](https://github.com/mannewolff/kanban-kit/issues/1559))
- Mutations-Überlebende in LeitstandVerbrauch.tsx abgebaut ([#1558](https://github.com/mannewolff/kanban-kit/issues/1558))
- chore: v2.24.2
- Doku: festgefahrene Pakete melden und im Leitstand lesen ([#1554](https://github.com/mannewolff/kanban-kit/issues/1554))
- Kachel Bremse im Verbrauch des Board-Leitstands ([#1553](https://github.com/mannewolff/kanban-kit/issues/1553))
- Angaben eines festgefahrenen Pakets in Nachtlauf-Seite und Leitstand ([#1552](https://github.com/mannewolff/kanban-kit/issues/1552))
- Frontend deutet festgefahrene Pakete: Ergebnisdatei, Texte und API-Typen ([#1551](https://github.com/mannewolff/kanban-kit/issues/1551))
- Bremsbilanz je Zeitraum und gesamt im Verbrauchsabruf ([#1550](https://github.com/mannewolff/kanban-kit/issues/1550))
- Einlieferung und Lesesicht tragen festgefahrene Pakete samt geschätzter gesparter Zeit ([#1549](https://github.com/mannewolff/kanban-kit/issues/1549))
- Fehlerklasse STUCK und Angaben festgefahrener Pakete in Domäne und Datenbank ([#1548](https://github.com/mannewolff/kanban-kit/issues/1548))
- Platte Implementierungszeit als Wochenverlauf neben dem Durchsatz im Leitstand ([#1542](https://github.com/mannewolff/kanban-kit/issues/1542))
- Wahl „Gesamt“ und Kachel Implementierungszeit im Verbrauch des Leitstands ([#1541](https://github.com/mannewolff/kanban-kit/issues/1541))
- Wochenreihe und Zeitraum-Abruf der Implementierungszeit im Board-Leitstand ([#1540](https://github.com/mannewolff/kanban-kit/issues/1540))
- Änderungen in Konfiguration
- Rückgabe von CommentService.update mit Laufkennung geprüft ([#1536](https://github.com/mannewolff/kanban-kit/issues/1536))
- chore: v2.24.1
- Kartenmodul nimmt den Projekt-Token statt des globalen tbx-Logins ([#1535](https://github.com/mannewolff/kanban-kit/issues/1535))

## [2.24.0] – 2026-10-07

- chore: v2.23.1
- Regeltexte: Sperrschwelle der Mutationsprüfung als Ausnahme von W3 ([#1534](https://github.com/mannewolff/kanban-kit/issues/1534))
- Mutationsprüfung legt bei Durchlass Karten an und sperrt bei überfälliger Karte ([#1533](https://github.com/mannewolff/kanban-kit/issues/1533))
- Backend-Vollauf sperrt erst unter 80 % und behält vermerkte Überlebende im Gedächtnis ([#1532](https://github.com/mannewolff/kanban-kit/issues/1532))
- Kartenmodul für Mutations-Überlebende ([#1531](https://github.com/mannewolff/kanban-kit/issues/1531))
- Änderungsprüfung zählt geänderte Zeilen und sperrt erst unter 80 % ([#1530](https://github.com/mannewolff/kanban-kit/issues/1530))
- Lauf-Kachel zeigt die Station Umsetzung auch bei ziel:umsetzung ([#1529](https://github.com/mannewolff/kanban-kit/issues/1529))
- Regeltexte nennen Zuordnungsprüfung und Vertragstest beim Kartenabschluss ([#1525](https://github.com/mannewolff/kanban-kit/issues/1525))
- Prüfliste: alle Einträge zu Ende, Zuordnung und Vertragstest beim Kartenabschluss ([#1524](https://github.com/mannewolff/kanban-kit/issues/1524))
- OpenApiIT nennt die abweichenden verlässlichen Aufrufe ([#1523](https://github.com/mannewolff/kanban-kit/issues/1523))
- Unterkommando zuordnung prüft geänderte Tests beim Kartenabschluss ([#1522](https://github.com/mannewolff/kanban-kit/issues/1522))
- API-Beschreibungen als Text-Blöcke geschrieben ([#1519](https://github.com/mannewolff/kanban-kit/issues/1519))
- Sonar S107 für JPA-Entities versioniert ausgenommen ([#1520](https://github.com/mannewolff/kanban-kit/issues/1520))
- Sonar-Befunde im Backend gebündelt behoben ([#1518](https://github.com/mannewolff/kanban-kit/issues/1518))

## [2.23.0] – 2026-10-07

- **API-Änderung:** POST /api/kanban/night-runs — geändert ([#1513](https://github.com/mannewolff/kanban-kit/issues/1513))
- chore: v2.22.1
- Überlebende Mutanten aus push main vom 2026-10-07 getötet ([#1517](https://github.com/mannewolff/kanban-kit/issues/1517))
- Mutationszuordnung nennt Led.test.tsx ([#1514](https://github.com/mannewolff/kanban-kit/issues/1514))
- Stufenleiste und Kartendialog setzen Labels einzeln ([#1512](https://github.com/mannewolff/kanban-kit/issues/1512))
- Runner-Seite klappt gleichzeitig gelaufene Läufe gemeinsam auf ([#1511](https://github.com/mannewolff/kanban-kit/issues/1511))
- Vorhaben-Archiv: Nutzungs- und Betriebsdoku ([#1510](https://github.com/mannewolff/kanban-kit/issues/1510))
- Vorhaben-Archiv: Integrationstest VorhabenArchivIT Ende zu Ende ([#1509](https://github.com/mannewolff/kanban-kit/issues/1509))
- Vorhaben-Archiv: Zurückholen einer Karte holt ihr Vorhaben mit zurück ([#1508](https://github.com/mannewolff/kanban-kit/issues/1508))
- Vorhaben-Archiv: archivierte Vorhaben aus listEpics filtern und als Zuordnungsziel abweisen ([#1507](https://github.com/mannewolff/kanban-kit/issues/1507))
- Vorhaben-Archiv: Aufräumlauf ruft den Vorhaben-Abgleich auch bei Aufbewahrung 0 ([#1506](https://github.com/mannewolff/kanban-kit/issues/1506))
- Vorhaben-Archiv: Klasse VorhabenArchivierung und Port findBoardIdsWithEpics ([#1505](https://github.com/mannewolff/kanban-kit/issues/1505))
- Doku: Ausgang „nicht angelaufen" in der Nutzungsdoku ([#1503](https://github.com/mannewolff/kanban-kit/issues/1503))
- Frontend: Ausgang „nicht angelaufen" mit brauner LED und Grund auf Runner-Seite und Leitständen ([#1502](https://github.com/mannewolff/kanban-kit/issues/1502))
- Leitstand-Palette: Melderfarbe Braun in Theme, Designquelle und Vorlage ([#1501](https://github.com/mannewolff/kanban-kit/issues/1501))
- Nachtlauf-Meldung: Abschlussart abortKind annehmen, speichern und an den Befund reichen ([#1500](https://github.com/mannewolff/kanban-kit/issues/1500))
- Nachtlauf-Befund: Ausgang NOT_STARTED für selbst gemeldeten Abbruch ohne angefasstes Paket ([#1499](https://github.com/mannewolff/kanban-kit/issues/1499))
- "Heute Nacht" zeigt nur Karten, die der Runner aufnimmt ([#1495](https://github.com/mannewolff/kanban-kit/issues/1495))

## [2.22.0] – 2026-10-06

- chore: v2.21.1
- Doku und Designquelle: Vorhaben-Seite als Liste beschreiben ([#1491](https://github.com/mannewolff/kanban-kit/issues/1491))
- Vorhaben-Seite: die Liste ist die einzige Ansicht ([#1490](https://github.com/mannewolff/kanban-kit/issues/1490))
- Vorhaben-Liste: jede Zeile traegt die Angaben der Kachel ([#1489](https://github.com/mannewolff/kanban-kit/issues/1489))

## [2.21.0] – 2026-10-06

- chore: v2.20.3
- Administration: Knopf Standard-Labels fuer alle Boards ([#1486](https://github.com/mannewolff/kanban-kit/issues/1486))
- Standard-Labels: Endpunkte zum Anlegen auf allen Boards aller Projekte ([#1485](https://github.com/mannewolff/kanban-kit/issues/1485))
- Befristete Ausnahme fuer CVE-2026-47884 in spring-webmvc ([#1482](https://github.com/mannewolff/kanban-kit/issues/1482))

## [2.20.0] – 2026-10-05

- chore: v2.19.1
- Ein Test sichert den Inhalt von KartenAbhaengigkeiten.abhaengigkeitenVon ([#1435](https://github.com/mannewolff/kanban-kit/issues/1435))
- Neue Konfigruation durch install.mjs
- Mutationszuordnung nennt den umbenannten Test der Lauf-Abfragen ([#1434](https://github.com/mannewolff/kanban-kit/issues/1434))
- Server erzwingt die Richtung der Freigabe-Labels des Kits ([#1421](https://github.com/mannewolff/kanban-kit/issues/1421))
- Ausnahmen und Kopfkommentar von CardService entfernen, Verweise nachziehen ([#1397](https://github.com/mannewolff/kanban-kit/issues/1397))
- CardRunQueryService für die Lese-Abfragen der Läufe aus CardService lösen ([#1396](https://github.com/mannewolff/kanban-kit/issues/1396))
- CardMoveService für Verschieben, Status und Umzug aus CardService lösen ([#1395](https://github.com/mannewolff/kanban-kit/issues/1395))
- CardArchiveService für Archiv und Papierkorb aus CardService lösen ([#1394](https://github.com/mannewolff/kanban-kit/issues/1394))
- EpicService für Vorhaben und Herkunft aus CardService lösen ([#1393](https://github.com/mannewolff/kanban-kit/issues/1393))
- CardIngestService für das Kanban-kompatible Einliefern aus CardService lösen ([#1392](https://github.com/mannewolff/kanban-kit/issues/1392))
- CardSearchService für die Nummernsuche aus CardService lösen ([#1391](https://github.com/mannewolff/kanban-kit/issues/1391))
- CardView und LabelMarkView als eigenständige Typen ([#1390](https://github.com/mannewolff/kanban-kit/issues/1390))
- KartenGrundlage, KartenSicht und KartenAbhaengigkeiten aus CardService lösen ([#1389](https://github.com/mannewolff/kanban-kit/issues/1389))
- Drei Sonar-Befunde in FortschrittErmittlung beheben ([#1385](https://github.com/mannewolff/kanban-kit/issues/1385))
- Doku-Bau als Paketprüfung für den Bereich doku ([#1361](https://github.com/mannewolff/kanban-kit/issues/1361))

## [2.19.0] – 2026-10-04

- chore: v2.18.1
- Überlebende Mutanten in NightRunProgressService töten ([#1383](https://github.com/mannewolff/kanban-kit/issues/1383))
- Fortschritt Runner-Seite 7/7: Abschnitt in docs/nutzung.md ([#1379](https://github.com/mannewolff/kanban-kit/issues/1379))
- Fortschritt Runner-Seite 6/7: NightRunPage einbinden, Kopfzahlen vorwegnehmen, 30-s-Takt ([#1378](https://github.com/mannewolff/kanban-kit/issues/1378))
- Fortschritt Runner-Seite 5/7: Komponente NachtlaufFortschritt ([#1377](https://github.com/mannewolff/kanban-kit/issues/1377))
- Fortschritt Runner-Seite 4/7: API-Aufruf progress und reine Logik lib/laufFortschritt.ts ([#1376](https://github.com/mannewolff/kanban-kit/issues/1376))
- Fortschritt Runner-Seite 3/7: Endpunkt GET …/night-runs/{runId}/progress ([#1375](https://github.com/mannewolff/kanban-kit/issues/1375))
- Fortschritt Runner-Seite 2/7: reine Ermittlung FortschrittErmittlung ([#1374](https://github.com/mannewolff/kanban-kit/issues/1374))
- Fortschritt Runner-Seite 1/7: Lese-Abfragen in card, comment und nightrun ([#1373](https://github.com/mannewolff/kanban-kit/issues/1373))
- Zwei Sonar-Befunde im Frontend beheben: S2137, S5976 ([#1367](https://github.com/mannewolff/kanban-kit/issues/1367))
- Hooks committet

## [2.18.0] – 2026-10-02

- chore: v2.17.2
- Doku-Bau: Platzhalter <Datum> in betrieb.md maskieren ([#1360](https://github.com/mannewolff/kanban-kit/issues/1360))
- OkHttp für MinIO 8.6.0 bereitstellen: okhttp-jvm 5.1.0 ([#1359](https://github.com/mannewolff/kanban-kit/issues/1359))
- Betriebsdoku: Abschnitt Sicherheitsprüfung ([#1358](https://github.com/mannewolff/kanban-kit/issues/1358))
- Sicherheitsprüfung: Urteil nach Herkunft mit 14-Tage-Frist für übernommene Bestandteile ([#1357](https://github.com/mannewolff/kanban-kit/issues/1357))
- Sicherheitsprüfung: Referenzziele für übernommene Bausteine bilden und lesen ([#1356](https://github.com/mannewolff/kanban-kit/issues/1356))
- Sicherheitsprüfung: Bauwerkzeuge informieren nur ([#1355](https://github.com/mannewolff/kanban-kit/issues/1355))
- Sicherheitsprüfung: Bestandteil in jeder Befundzeile ([#1354](https://github.com/mannewolff/kanban-kit/issues/1354))
- Bausteinliste: Felder verwendung und basis mit Formprüfung und Abgleich ([#1353](https://github.com/mannewolff/kanban-kit/issues/1353))
- Übergangsausnahme für die Befunde aus CI-Lauf #281 ([#1352](https://github.com/mannewolff/kanban-kit/issues/1352))
- age und rclone im Sicherungs-Abbild erneuern ([#1349](https://github.com/mannewolff/kanban-kit/issues/1349))
- Digest des Laufzeit-Basisabbilds erneuern ([#1348](https://github.com/mannewolff/kanban-kit/issues/1348))
- Backend-Abhängigkeiten auf Korrekturfassungen der Sicherheitsbefunde ([#1347](https://github.com/mannewolff/kanban-kit/issues/1347))
- Label-Filter der Listenansicht als Checkbox-Menü wie in der Mehrfachauswahl ([#1346](https://github.com/mannewolff/kanban-kit/issues/1346))
- Frontend-Vollauf als wöchentlicher Handlauf in den Regeltexten ([#1344](https://github.com/mannewolff/kanban-kit/issues/1344))
- Frontend vollauf aus Konfig genommen
- Task-Marker in Zeilen mit CRLF-Ende als Checkbox erkennen ([#1341](https://github.com/mannewolff/kanban-kit/issues/1341))
- chore: v2.17.1
- Tests für markdownTasks.ts schärfen: überlebende Mutanten aus #1327 ([#1340](https://github.com/mannewolff/kanban-kit/issues/1340))
- Checkbox-Klick trifft genau die angezeigte Aufgabe ([#1327](https://github.com/mannewolff/kanban-kit/issues/1327))
- Kartenmaske führt einen vom Server bestätigten Stand ([#1328](https://github.com/mannewolff/kanban-kit/issues/1328))
- Kit-Schnittstelle: Kommentar-ID beim Lesen und Ersetzen eines Kommentars ([#1339](https://github.com/mannewolff/kanban-kit/issues/1339))
- Herkunft der Release-Abbilder attestieren und Prüfschritt dokumentieren ([#1338](https://github.com/mannewolff/kanban-kit/issues/1338))
- Stückliste je Release-Abbild attestieren und als Release-Asset anbieten ([#1337](https://github.com/mannewolff/kanban-kit/issues/1337))
- Schutz von production: Ruleset beschreiben und Aufrufe dokumentieren ([#1335](https://github.com/mannewolff/kanban-kit/issues/1335))
- Sicherheitsprüfung einbinden: Profil sbom und CI-Job Sicherheit ([#1334](https://github.com/mannewolff/kanban-kit/issues/1334))
- Sicherheitsprüfung: Treiber mit Ausnahmeliste und Tests gegen Trivy-Ausgaben ([#1333](https://github.com/mannewolff/kanban-kit/issues/1333))
- Renovate-Aktualisierung einrichten, Sperrdatei der Doku-Seite einchecken ([#1331](https://github.com/mannewolff/kanban-kit/issues/1331))
- Fremde Abbilder an Digest binden, bausteine.json um digest/ausgeliefert erweitern ([#1330](https://github.com/mannewolff/kanban-kit/issues/1330))

## [2.17.0] – 2026-10-01

- Statuswechsel legt Arbeitspaket in die Prozessspalte ([#1326](https://github.com/mannewolff/kanban-kit/issues/1326))
- Ausgewählte Karten per Drag-and-Drop gemeinsam verschieben ([#1324](https://github.com/mannewolff/kanban-kit/issues/1324))
- Änderungen und Vollauf umgestellt

## [2.16.0] – 2026-10-01

- chore: v2.15.1
- Regeltexte: Mutationsprüfungen laufen an der Push-Stufe ([#1323](https://github.com/mannewolff/kanban-kit/issues/1323))
- Mutationstest Stufe aus #1322 geändert auf push
- CI baut beide Docker-Abbilder ohne Veröffentlichung ([#1321](https://github.com/mannewolff/kanban-kit/issues/1321))
- Docker-Bau: UPGRADING.md in die Doku-Stufe kopieren ([#1320](https://github.com/mannewolff/kanban-kit/issues/1320))
- Sonar-Findings im Frontend beheben ([#1319](https://github.com/mannewolff/kanban-kit/issues/1319))
- Sonar-Findings im Backend beheben ([#1318](https://github.com/mannewolff/kanban-kit/issues/1318))
- Verbrauchsfelder der NightRun-Entities in VerbrauchEmbeddable zusammenführen ([#1317](https://github.com/mannewolff/kanban-kit/issues/1317))
- chore: v2.15.0
- chore: v2.14.3
- bump-version-Tests lesen die aktuelle Fassung statt 2.14.0 fest einzubauen ([#1316](https://github.com/mannewolff/kanban-kit/issues/1316))
- chore: v2.14.2
- reloadCards-Aufrufe in BoardPage mit void abschließen ([#1315](https://github.com/mannewolff/kanban-kit/issues/1315))
- chore: v2.14.1
- Projekt- und Board-Kachel per Tastatur öffnen ([#1307](https://github.com/mannewolff/kanban-kit/issues/1307))
- Titel der Vorhaben-Kachel per Tastatur öffnen ([#1306](https://github.com/mannewolff/kanban-kit/issues/1306))
- Kartentitel auf dem Board per Tastatur öffnen ([#1305](https://github.com/mannewolff/kanban-kit/issues/1305))
- Doku folgt dem Statuswechsel ([#1304](https://github.com/mannewolff/kanban-kit/issues/1304))
- Statusmal auf der Kachel und gemeinsamer Done-Maßstab im Frontend ([#1303](https://github.com/mannewolff/kanban-kit/issues/1303))
- Statuswechsler im Kartendialog und Frontend-Typen ([#1302](https://github.com/mannewolff/kanban-kit/issues/1302))
- Kanban-Schnittstelle setzt den Status statt zu verschieben ([#1301](https://github.com/mannewolff/kanban-kit/issues/1301))
- Status setzen: Fassadenmethode, Endpunkt und canSetStatus ([#1300](https://github.com/mannewolff/kanban-kit/issues/1300))
- Status an den bestehenden Schreibpfaden und effektiver Done-Maßstab ([#1299](https://github.com/mannewolff/kanban-kit/issues/1299))
- Mutations-Änderungsprüfung hält nur im Frontend an, das Backend weicht auf die ganze Seite aus ([#1308](https://github.com/mannewolff/kanban-kit/issues/1308))
- Statusfeld an der Karte: Domäne, Persistenz und Migration V46 ([#1298](https://github.com/mannewolff/kanban-kit/issues/1298))
- Sonar-Abgleich schließt Pfade über mehrere Ordnerebenen richtig aus ([#1291](https://github.com/mannewolff/kanban-kit/issues/1291))
- Schnellstart als Testinstanz und Fünf-Zeilen-Grenze im README-Test festhalten ([#1286](https://github.com/mannewolff/kanban-kit/issues/1286))
- README: Warum-Absatz, Erwartungshaltung und Schlussabschnitt mit Meldewegen ([#1285](https://github.com/mannewolff/kanban-kit/issues/1285))
- CardActivityHistorischeTypenIT hängt nicht mehr an der Uhr der Datenbank ([#1290](https://github.com/mannewolff/kanban-kit/issues/1290))
- Darstellungs-Ignorer erfasst Stilfunktionen, Stiltexte und weitere Stilschlüssel ([#1289](https://github.com/mannewolff/kanban-kit/issues/1289))
- Skript-Tests hängen nicht mehr am Stand des Stufenplans ([#1288](https://github.com/mannewolff/kanban-kit/issues/1288))
- Guides nachziehen: Stufenplan, Schwelle je Ausschnitt, Ignorer ([#1282](https://github.com/mannewolff/kanban-kit/issues/1282))
- Erste aufgenommene Stufe: bausteine-leitstand ([#1281](https://github.com/mannewolff/kanban-kit/issues/1281))
- Dauerprotokoll und Stufenschaltung der Änderungsprüfung ([#1280](https://github.com/mannewolff/kanban-kit/issues/1280))
- Änderungsprüfung folgt den aufgenommenen Ausschnitten ([#1279](https://github.com/mannewolff/kanban-kit/issues/1279))
- Vollauf je Ausschnitt: Auswertung, Halt, Bestandsregel und Bericht ([#1278](https://github.com/mannewolff/kanban-kit/issues/1278))
- Darstellungs-Ignorer: Stilmutanten laufen gar nicht erst ([#1277](https://github.com/mannewolff/kanban-kit/issues/1277))
- stryker.config.mjs und Treiber-Prüfbereich aus dem Stufenplan ([#1276](https://github.com/mannewolff/kanban-kit/issues/1276))
- Zeiten verändert
- Zeiten verändert
- Stufenplan mutationsstufen.json als einzige Quelle des Frontend-Prüfbereichs ([#1275](https://github.com/mannewolff/kanban-kit/issues/1275))
- Änderungsprüfung hält bei Test ohne Zuordnung sofort an statt die ganze Seite zu mutieren ([#1287](https://github.com/mannewolff/kanban-kit/issues/1287))
- Testinstanz und Produktivbetrieb als zwei Wege, jede --build-Stelle nachgezogen ([#1269](https://github.com/mannewolff/kanban-kit/issues/1269))
- UPGRADING.md als einziger Ort des Upgrade-Wissens ([#1268](https://github.com/mannewolff/kanban-kit/issues/1268))
- Eigene Abbilder bei jedem Tag nach ghcr.io, Versionsnummer zieht mit ([#1267](https://github.com/mannewolff/kanban-kit/issues/1267))
- Betriebs-Overlay mit fuenf Pflichtwerten und Startpruefung fuer das Datenbankkennwort ([#1266](https://github.com/mannewolff/kanban-kit/issues/1266))
- Basis-Stack zieht veröffentlichte Abbilder, der Bau zieht ins Overlay ([#1265](https://github.com/mannewolff/kanban-kit/issues/1265))
- Pruefart eigen in bezugspruefung.mjs: eigene Abbilder nur auf Verlangen ([#1264](https://github.com/mannewolff/kanban-kit/issues/1264))
- Volle Versions-Tags für alle fremden Abbilder ([#1263](https://github.com/mannewolff/kanban-kit/issues/1263))
- Issue-Vorlagen als YAML-Formulare mit Sicherheits- und Kontaktweg ([#1254](https://github.com/mannewolff/kanban-kit/issues/1254))
- CONTRIBUTING.md mit vier Punkten, Prüfungen je Bereich und Fokus-Vorbehalt ([#1253](https://github.com/mannewolff/kanban-kit/issues/1253))
- CODE_OF_CONDUCT.md als deutsche Fassung des Contributor Covenant 2.1 ([#1252](https://github.com/mannewolff/kanban-kit/issues/1252))
- SECURITY.md mit vertraulichem Meldeweg und Versionsregel ([#1251](https://github.com/mannewolff/kanban-kit/issues/1251))

## [2.15.0] – 2026-09-30

- chore: v2.14.3
- bump-version-Tests lesen die aktuelle Fassung statt 2.14.0 fest einzubauen ([#1316](https://github.com/mannewolff/kanban-kit/issues/1316))
- chore: v2.14.2
- reloadCards-Aufrufe in BoardPage mit void abschließen ([#1315](https://github.com/mannewolff/kanban-kit/issues/1315))
- chore: v2.14.1
- Projekt- und Board-Kachel per Tastatur öffnen ([#1307](https://github.com/mannewolff/kanban-kit/issues/1307))
- Titel der Vorhaben-Kachel per Tastatur öffnen ([#1306](https://github.com/mannewolff/kanban-kit/issues/1306))
- Kartentitel auf dem Board per Tastatur öffnen ([#1305](https://github.com/mannewolff/kanban-kit/issues/1305))
- Doku folgt dem Statuswechsel ([#1304](https://github.com/mannewolff/kanban-kit/issues/1304))
- Statusmal auf der Kachel und gemeinsamer Done-Maßstab im Frontend ([#1303](https://github.com/mannewolff/kanban-kit/issues/1303))
- Statuswechsler im Kartendialog und Frontend-Typen ([#1302](https://github.com/mannewolff/kanban-kit/issues/1302))
- Kanban-Schnittstelle setzt den Status statt zu verschieben ([#1301](https://github.com/mannewolff/kanban-kit/issues/1301))
- Status setzen: Fassadenmethode, Endpunkt und canSetStatus ([#1300](https://github.com/mannewolff/kanban-kit/issues/1300))
- Status an den bestehenden Schreibpfaden und effektiver Done-Maßstab ([#1299](https://github.com/mannewolff/kanban-kit/issues/1299))
- Mutations-Änderungsprüfung hält nur im Frontend an, das Backend weicht auf die ganze Seite aus ([#1308](https://github.com/mannewolff/kanban-kit/issues/1308))
- Statusfeld an der Karte: Domäne, Persistenz und Migration V46 ([#1298](https://github.com/mannewolff/kanban-kit/issues/1298))
- Sonar-Abgleich schließt Pfade über mehrere Ordnerebenen richtig aus ([#1291](https://github.com/mannewolff/kanban-kit/issues/1291))
- Schnellstart als Testinstanz und Fünf-Zeilen-Grenze im README-Test festhalten ([#1286](https://github.com/mannewolff/kanban-kit/issues/1286))
- README: Warum-Absatz, Erwartungshaltung und Schlussabschnitt mit Meldewegen ([#1285](https://github.com/mannewolff/kanban-kit/issues/1285))
- CardActivityHistorischeTypenIT hängt nicht mehr an der Uhr der Datenbank ([#1290](https://github.com/mannewolff/kanban-kit/issues/1290))
- Darstellungs-Ignorer erfasst Stilfunktionen, Stiltexte und weitere Stilschlüssel ([#1289](https://github.com/mannewolff/kanban-kit/issues/1289))
- Skript-Tests hängen nicht mehr am Stand des Stufenplans ([#1288](https://github.com/mannewolff/kanban-kit/issues/1288))
- Guides nachziehen: Stufenplan, Schwelle je Ausschnitt, Ignorer ([#1282](https://github.com/mannewolff/kanban-kit/issues/1282))
- Erste aufgenommene Stufe: bausteine-leitstand ([#1281](https://github.com/mannewolff/kanban-kit/issues/1281))
- Dauerprotokoll und Stufenschaltung der Änderungsprüfung ([#1280](https://github.com/mannewolff/kanban-kit/issues/1280))
- Änderungsprüfung folgt den aufgenommenen Ausschnitten ([#1279](https://github.com/mannewolff/kanban-kit/issues/1279))
- Vollauf je Ausschnitt: Auswertung, Halt, Bestandsregel und Bericht ([#1278](https://github.com/mannewolff/kanban-kit/issues/1278))
- Darstellungs-Ignorer: Stilmutanten laufen gar nicht erst ([#1277](https://github.com/mannewolff/kanban-kit/issues/1277))
- stryker.config.mjs und Treiber-Prüfbereich aus dem Stufenplan ([#1276](https://github.com/mannewolff/kanban-kit/issues/1276))
- Zeiten verändert
- Zeiten verändert
- Stufenplan mutationsstufen.json als einzige Quelle des Frontend-Prüfbereichs ([#1275](https://github.com/mannewolff/kanban-kit/issues/1275))
- Änderungsprüfung hält bei Test ohne Zuordnung sofort an statt die ganze Seite zu mutieren ([#1287](https://github.com/mannewolff/kanban-kit/issues/1287))
- Testinstanz und Produktivbetrieb als zwei Wege, jede --build-Stelle nachgezogen ([#1269](https://github.com/mannewolff/kanban-kit/issues/1269))
- UPGRADING.md als einziger Ort des Upgrade-Wissens ([#1268](https://github.com/mannewolff/kanban-kit/issues/1268))
- Eigene Abbilder bei jedem Tag nach ghcr.io, Versionsnummer zieht mit ([#1267](https://github.com/mannewolff/kanban-kit/issues/1267))
- Betriebs-Overlay mit fuenf Pflichtwerten und Startpruefung fuer das Datenbankkennwort ([#1266](https://github.com/mannewolff/kanban-kit/issues/1266))
- Basis-Stack zieht veröffentlichte Abbilder, der Bau zieht ins Overlay ([#1265](https://github.com/mannewolff/kanban-kit/issues/1265))
- Pruefart eigen in bezugspruefung.mjs: eigene Abbilder nur auf Verlangen ([#1264](https://github.com/mannewolff/kanban-kit/issues/1264))
- Volle Versions-Tags für alle fremden Abbilder ([#1263](https://github.com/mannewolff/kanban-kit/issues/1263))
- Issue-Vorlagen als YAML-Formulare mit Sicherheits- und Kontaktweg ([#1254](https://github.com/mannewolff/kanban-kit/issues/1254))
- CONTRIBUTING.md mit vier Punkten, Prüfungen je Bereich und Fokus-Vorbehalt ([#1253](https://github.com/mannewolff/kanban-kit/issues/1253))
- CODE_OF_CONDUCT.md als deutsche Fassung des Contributor Covenant 2.1 ([#1252](https://github.com/mannewolff/kanban-kit/issues/1252))
- SECURITY.md mit vertraulichem Meldeweg und Versionsregel ([#1251](https://github.com/mannewolff/kanban-kit/issues/1251))

## [2.14.0] – 2026-09-28

- chore: v2.13.1
- Plattform-Leitstand zeigt die Dauer jedes gemeldeten Pakets ([#1247](https://github.com/mannewolff/kanban-kit/issues/1247))
- Plattform-Leitstand zeigt die Laufzeit eines laufenden Runs ([#1246](https://github.com/mannewolff/kanban-kit/issues/1246))

## [2.13.0] – 2026-09-28

- chore: v2.12.1
- Die Dauer eines Pakets ist als Dauer erkennbar ([#1245](https://github.com/mannewolff/kanban-kit/issues/1245))
- Laufender Run zeigt die verstrichene Zeit ([#1244](https://github.com/mannewolff/kanban-kit/issues/1244))
- Lehren aus dem Speicher-Umzug in Vorlage und Anleitung ([#1243](https://github.com/mannewolff/kanban-kit/issues/1243))
- Zwei Sonar-Zuverlaessigkeitsbefunde behoben ([#1242](https://github.com/mannewolff/kanban-kit/issues/1242))

## [2.12.0] – 2026-09-27

- chore: v2.11.2
- AppUserRepositoryIT erwartet die Rechte-Matrix nach V45 ([#1241](https://github.com/mannewolff/kanban-kit/issues/1241))
- Sonderregeln der Rechte-Matrix werden echte Schluessel ([#1165](https://github.com/mannewolff/kanban-kit/issues/1165))
- Hostinger-Anleitung prueft die .env mit config -q ([#1236](https://github.com/mannewolff/kanban-kit/issues/1236))
- Altspeicher liest seine Zugangsdaten aus UMZUG_ALT_* ([#1233](https://github.com/mannewolff/kanban-kit/issues/1233))
- chore: v2.11.1
- Dokumentation nachgezogen: Objektspeicher statt MinIO, Herkunft und Aktualisierung ([#1231](https://github.com/mannewolff/kanban-kit/issues/1231))
- Umzug der Anhaenge: Einmal-Dienst, zwei Releases, Rueckweg ([#1230](https://github.com/mannewolff/kanban-kit/issues/1230))
- Bezugspruefung: Bausteinliste und anonymer Nachweis ([#1229](https://github.com/mannewolff/kanban-kit/issues/1229))
- Spiegel ueber rclone statt mc, Alt-Spiegel als Fixtur belegt ([#1228](https://github.com/mannewolff/kanban-kit/issues/1228))
- Startpruefung gegen Standardzugangsdaten des Objektspeichers ([#1227](https://github.com/mannewolff/kanban-kit/issues/1227))
- Objektspeicher im Betrieb getauscht, Variablen umbenannt ([#1226](https://github.com/mannewolff/kanban-kit/issues/1226))
- IT-Suite auf SeaweedFS umgestellt, Vertraeglichkeit belegt ([#1225](https://github.com/mannewolff/kanban-kit/issues/1225))
- workflow config geschärft

## [2.11.0] – 2026-09-26

- chore: v2.10.2
- Sechs ueberlebende Mutanten des Pool-Rueckbaus getoetet ([#1220](https://github.com/mannewolff/kanban-kit/issues/1220))
- Mutationspruefung als Pflichtcheck eingetragen, mutationCommand entfaellt
- Mutationspruefung: Guides nachziehen und Config-Ausschnitt uebergeben ([#1216](https://github.com/mannewolff/kanban-kit/issues/1216))
- Pruefbereich scripts: node --test scripts/*.test.mjs laeuft als Pflichtcheck
- Mutationspruefung: Vollauf beider Seiten mit Schwelle und Gedaechtnisdatei ([#1215](https://github.com/mannewolff/kanban-kit/issues/1215))
- Mutationspruefung Backend: Properties im pit-Profil und Auswertung ([#1214](https://github.com/mannewolff/kanban-kit/issues/1214))
- Mutationspruefung Frontend: Auswertung, Ausnahme und Altlast-Vermerk ([#1213](https://github.com/mannewolff/kanban-kit/issues/1213))
- Mutationsprüfung: Treiber mit Anker, Prüfbereich und Ausgabeform ([#1212](https://github.com/mannewolff/kanban-kit/issues/1212))
- AutomationSchalterDocumentationTest wird zum IT ([#1209](https://github.com/mannewolff/kanban-kit/issues/1209))
- chore: v2.10.1
- Pflichtchecks gestuft: je Paket schneller Maven-Lauf, volles mvn verify erst beim Push
- Doku-Navigation zeigt auf den Spezifikations-Import ([#1206](https://github.com/mannewolff/kanban-kit/issues/1206))
- Dokumentation: Ideen-Pool raus, Spezifikations-Import rein ([#1206](https://github.com/mannewolff/kanban-kit/issues/1206))
- Migration V44 schliesst den board-losen Kartenzustand aus ([#1205](https://github.com/mannewolff/kanban-kit/issues/1205))
- Ideen-Pool im Backend zurueckbauen, Karte hat immer Board, Spalte und Nummer ([#1204](https://github.com/mannewolff/kanban-kit/issues/1204))
- Kanban-Ingest legt immer board-gebunden an ([#1203](https://github.com/mannewolff/kanban-kit/issues/1203))
- Pool-Spuren aus der Oberflaeche entfernen ([#1202](https://github.com/mannewolff/kanban-kit/issues/1202))
- Spezifikations-Import zieht auf das Board, Ideen-Seite entfaellt ([#1201](https://github.com/mannewolff/kanban-kit/issues/1201))
- gate geändert
- Board-gebundener Stapel-Endpunkt fuer die Kartenanlage ([#1200](https://github.com/mannewolff/kanban-kit/issues/1200))
- chore: v2.10.0
- chore: v2.9.2
- Deploy-Workflow startet das Sicherungs-Overlay mit ([#1198](https://github.com/mannewolff/kanban-kit/issues/1198))
- chore: v2.9.1
- Haengenden Run von Hand als beendet kennzeichnen ([#1197](https://github.com/mannewolff/kanban-kit/issues/1197))
- Aktive Runs geht in Aktueller Status auf ([#1193](https://github.com/mannewolff/kanban-kit/issues/1193))
- Abschnitte beendeter Runs nennen den Start, Leersaetze behaupten nichts Falsches ([#1191](https://github.com/mannewolff/kanban-kit/issues/1191))
- Marke am Lauf ohne Arbeit nennt "nichts zu tun" und liest den Befund ([#1190](https://github.com/mannewolff/kanban-kit/issues/1190))
- Frontend-Tests halten Last stand: Zeitlimit und Wartezeit angehoben ([#1196](https://github.com/mannewolff/kanban-kit/issues/1196))
- Lauf ohne Arbeit nennt seinen Grund in Beendete Runs statt in der Stoerung ([#1189](https://github.com/mannewolff/kanban-kit/issues/1189))
- Frontend liest den Lauf ohne Arbeit allein am Befund ([#1186](https://github.com/mannewolff/kanban-kit/issues/1186))
- Ein Lauf ohne Arbeit ist keine Stoerung, das massgebliche Paket geht vor ([#1185](https://github.com/mannewolff/kanban-kit/issues/1185))
- chore: v2.9.0
- chore: v2.8.1
- Design-Guide und Benutzerdoku ziehen den entfallenen Statistikteil nach ([#1188](https://github.com/mannewolff/kanban-kit/issues/1188))
- Verwaisten Verbrauchs-Client und Textrechnungen ohne Aufrufer abbauen ([#1187](https://github.com/mannewolff/kanban-kit/issues/1187))
- Laeufe-Seite: der Statistikteil verschwindet, die Seite beginnt mit den Laeufen ([#1184](https://github.com/mannewolff/kanban-kit/issues/1184))

## [2.10.0] – 2026-09-25

- chore: v2.9.2
- Deploy-Workflow startet das Sicherungs-Overlay mit ([#1198](https://github.com/mannewolff/kanban-kit/issues/1198))
- chore: v2.9.1
- Haengenden Run von Hand als beendet kennzeichnen ([#1197](https://github.com/mannewolff/kanban-kit/issues/1197))
- Aktive Runs geht in Aktueller Status auf ([#1193](https://github.com/mannewolff/kanban-kit/issues/1193))
- Abschnitte beendeter Runs nennen den Start, Leersaetze behaupten nichts Falsches ([#1191](https://github.com/mannewolff/kanban-kit/issues/1191))
- Marke am Lauf ohne Arbeit nennt "nichts zu tun" und liest den Befund ([#1190](https://github.com/mannewolff/kanban-kit/issues/1190))
- Frontend-Tests halten Last stand: Zeitlimit und Wartezeit angehoben ([#1196](https://github.com/mannewolff/kanban-kit/issues/1196))
- Lauf ohne Arbeit nennt seinen Grund in Beendete Runs statt in der Stoerung ([#1189](https://github.com/mannewolff/kanban-kit/issues/1189))
- Frontend liest den Lauf ohne Arbeit allein am Befund ([#1186](https://github.com/mannewolff/kanban-kit/issues/1186))
- Ein Lauf ohne Arbeit ist keine Stoerung, das massgebliche Paket geht vor ([#1185](https://github.com/mannewolff/kanban-kit/issues/1185))
- chore: v2.9.0
- chore: v2.8.1
- Design-Guide und Benutzerdoku ziehen den entfallenen Statistikteil nach ([#1188](https://github.com/mannewolff/kanban-kit/issues/1188))
- Verwaisten Verbrauchs-Client und Textrechnungen ohne Aufrufer abbauen ([#1187](https://github.com/mannewolff/kanban-kit/issues/1187))
- Laeufe-Seite: der Statistikteil verschwindet, die Seite beginnt mit den Laeufen ([#1184](https://github.com/mannewolff/kanban-kit/issues/1184))

## [2.9.0] – 2026-09-24

- chore: v2.8.1
- Design-Guide und Benutzerdoku ziehen den entfallenen Statistikteil nach ([#1188](https://github.com/mannewolff/kanban-kit/issues/1188))
- Verwaisten Verbrauchs-Client und Textrechnungen ohne Aufrufer abbauen ([#1187](https://github.com/mannewolff/kanban-kit/issues/1187))
- Laeufe-Seite: der Statistikteil verschwindet, die Seite beginnt mit den Laeufen ([#1184](https://github.com/mannewolff/kanban-kit/issues/1184))

## [2.8.0] – 2026-09-24

- chore: v2.7.1
- Paketzeile fuehrt weiter: Kartendialog an der Nummer, Lauf-Ansicht an der Zeile ([#1174](https://github.com/mannewolff/kanban-kit/issues/1174))
- Sektion „Aktueller Status" im Plattform-Leitstand: Koepfe, Zeilen und Leerfall ([#1173](https://github.com/mannewolff/kanban-kit/issues/1173))
- Stand-Text und Laufgruppen als reine Funktionen in lib/aktuellerStand.ts ([#1172](https://github.com/mannewolff/kanban-kit/issues/1172))
- Leitstand-Bausteine heben: nachProjekt, LeerSatz und Projektname aus der Seite loesen ([#1171](https://github.com/mannewolff/kanban-kit/issues/1171))
- Leitstand-Antwort traegt die gemeldeten Pakete der laufenden Runs ([#1170](https://github.com/mannewolff/kanban-kit/issues/1170))
- Karten-Existenz je Nummer: schmale Abfrage in der Karten-Fassade ([#1169](https://github.com/mannewolff/kanban-kit/issues/1169))

## [2.7.0] – 2026-09-24

- chore: v2.6.1
- Stryker loest seinen zugesagten Umfang ein ([#1073](https://github.com/mannewolff/kanban-kit/issues/1073))
- Abbruchgrund und einheitliche Farbe im Plattform-Leitstand ([#1146](https://github.com/mannewolff/kanban-kit/issues/1146))
- Der volle Abbruchgrund steht in der Nachtlauf-Auswertung ([#1145](https://github.com/mannewolff/kanban-kit/issues/1145))
- Der Abbruchgrund kommt im Browser an ([#1144](https://github.com/mannewolff/kanban-kit/issues/1144))
- Ein Abbruchgrund macht den Nachtlauf zur Stoerung ([#1143](https://github.com/mannewolff/kanban-kit/issues/1143))
- Abbruchgrund eines Nachtlaufs aufnehmen und speichern ([#1142](https://github.com/mannewolff/kanban-kit/issues/1142))
- Art des Laufs als Symbol an fester Stelle ([#1141](https://github.com/mannewolff/kanban-kit/issues/1141))
- Anzahl beendeter Runs im Plattform-Leitstand einstellbar ([#1140](https://github.com/mannewolff/kanban-kit/issues/1140))
- Vorige Schicht auf dem Leitstand klappbar ([#1152](https://github.com/mannewolff/kanban-kit/issues/1152))
- Begriffe: Runner, Run und Schicht statt Lauf und Zyklus ([#1151](https://github.com/mannewolff/kanban-kit/issues/1151))
- Stufennamen in jeder Schreibweise annehmen ([#1150](https://github.com/mannewolff/kanban-kit/issues/1150))
- ..
- ..
- .
- Backup-Protokoll: INSERT in backup_run ueber stdin statt --command ([#1155](https://github.com/mannewolff/kanban-kit/issues/1155))
- Claude 5.5 richtig konfiguriert

## [2.6.0] – 2026-09-23

- chore: v2.5.2
- Pruefbereiche: workflow-Bereich ohne Checks, README unter doku
- Backup: Statuskachel fuer den Plattform-Admin ([#833](https://github.com/mannewolff/kanban-kit/issues/833))
- Backup: automatisierte Rueckhol-Probe als Nachweis ([#832](https://github.com/mannewolff/kanban-kit/issues/832))
- Backup: Betriebsdokumentation und Schlüsselverwahrung ([#831](https://github.com/mannewolff/kanban-kit/issues/831))
- Backup: Rückholung auf einen Zeitpunkt und Verfallen alter Stände ([#830](https://github.com/mannewolff/kanban-kit/issues/830))
- Claude Opus 5.5 eingeplfegt
- chore: v2.5.1
- Opus 5.5
- Stufen in den Implemtirern festgelegt
- Backup: Sicherungs-Container, WAL-Archivierung und Kopie ausser Haus ([#829](https://github.com/mannewolff/kanban-kit/issues/829))
- Backup: Wachhund und Alarm-Mail an die Plattform-Admins ([#828](https://github.com/mannewolff/kanban-kit/issues/828))
- auth: Port PlatformAdminDirectory fuer modulfremde Admin-Benachrichtigung ([#827](https://github.com/mannewolff/kanban-kit/issues/827))
- Backup: Tabelle backup_run, Statusdienst und Admin-Endpunkt ([#826](https://github.com/mannewolff/kanban-kit/issues/826))
- Stufen für Night eingestellt
- Pflichtpruefungen je Paket nach Bereichen eingrenzen ([#1138](https://github.com/mannewolff/kanban-kit/issues/1138))

## [2.5.0] – 2026-09-22

- chore: v2.4.2
- Laufende Laeufe als Wechselblinker mit deutlichem Farbumschlag ([#1136](https://github.com/mannewolff/kanban-kit/issues/1136))
- Plattform-Leitstand zeigt beendete Laeufe dieses und des vorigen Zyklus ([#1135](https://github.com/mannewolff/kanban-kit/issues/1135))
- Laeufe-Seite zeigt standardmaessig nur die letzten zwei Zyklen ([#1134](https://github.com/mannewolff/kanban-kit/issues/1134))
- Seitenleiste behaelt Projekt und letztes Board auf Seiten ohne Projekt ([#1129](https://github.com/mannewolff/kanban-kit/issues/1129))
- Art des Laufs als Marke auf Laeufe-Seite und Plattform-Leitstand ([#1128](https://github.com/mannewolff/kanban-kit/issues/1128))
- Zeitraum "Nacht" heisst "Zyklus", Lauftitel mit Lauf-Nummer ([#1127](https://github.com/mannewolff/kanban-kit/issues/1127))
- Kettenlauf zeigt Planung und Umsetzung ([#1106](https://github.com/mannewolff/kanban-kit/issues/1106))
- Wiederholung und drei Rueckmeldungen in cli/tbx.mjs ([#1005](https://github.com/mannewolff/kanban-kit/issues/1005))
- Board-Befehle unter Last dokumentieren ([#1004](https://github.com/mannewolff/kanban-kit/issues/1004))
- chore: v2.4.1
- Dokumentation nachgezogen
- Admin-Sicht auf Abweisungen wegen Last ([#1003](https://github.com/mannewolff/kanban-kit/issues/1003))
- ThroughputFilter in die Filterkette einhaengen ([#1002](https://github.com/mannewolff/kanban-kit/issues/1002))
- Idempotenz der anlegenden Compat-Befehle ([#1001](https://github.com/mannewolff/kanban-kit/issues/1001))
- Abweisungen wegen Ueberlast erfassen und aufraeumen ([#1000](https://github.com/mannewolff/kanban-kit/issues/1000))
- Kern der personenbezogenen Durchsatzbremse ([#999](https://github.com/mannewolff/kanban-kit/issues/999))
- Verbindungspool und Server-Threads ausdruecklich dimensionieren ([#998](https://github.com/mannewolff/kanban-kit/issues/998))
- Zeitstempel last_used_at gedrosselt schreiben ([#997](https://github.com/mannewolff/kanban-kit/issues/997))
- Lastprofil und Messwerkzeug fuer den Durchsatznachweis ([#996](https://github.com/mannewolff/kanban-kit/issues/996))

## [2.4.0] – 2026-09-21

- chore: v2.3.2
- Nutzungsdoku: Einlieferung als Normalweg, Einlesen als Rueckfall, Kosten je Stufe ([#1120](https://github.com/mannewolff/kanban-kit/issues/1120))
- Die Verbrauchsauswertung zeigt die Kosten je Stufe der Kette ([#1117](https://github.com/mannewolff/kanban-kit/issues/1117))
- Vorgangskennzahlen und Stufenband speisen sich aus der Server-Antwort ([#1116](https://github.com/mannewolff/kanban-kit/issues/1116))
- Die Fußzeile eines Kettenlaufs speist sich aus der Server-Antwort ([#1115](https://github.com/mannewolff/kanban-kit/issues/1115))
- Die Verbrauchsauswertung weist Kosten je Stufe der Kette aus ([#1114](https://github.com/mannewolff/kanban-kit/issues/1114))
- Die Nachtlauf-Einlieferung nimmt Budgets, Stufen, Modellzeit und Züge an ([#1113](https://github.com/mannewolff/kanban-kit/issues/1113))
- chore: v2.3.1
- Die Kartensuche öffnet bei mehreren Treffern den im aktuellen Projekt direkt ([#1124](https://github.com/mannewolff/kanban-kit/issues/1124))
- Ein Lauf, der vor 12:00 begann und noch läuft, steht unter „Aktive Läufe" ([#1109](https://github.com/mannewolff/kanban-kit/issues/1109))
- Produktion übersteht einen Serverneustart und meldet ein Deploy erst bei laufender App ([#1100](https://github.com/mannewolff/kanban-kit/issues/1100))
- Bei einer abgebrochenen Kette ist das Paket maßgeblich, an dem sie riss ([#1123](https://github.com/mannewolff/kanban-kit/issues/1123))
- Ein Lauf, der nichts zu tun fand, ist grau und keine Störung ([#1121](https://github.com/mannewolff/kanban-kit/issues/1121))
- Störungen halten links und rechts Abstand zum Rand ([#1122](https://github.com/mannewolff/kanban-kit/issues/1122))
- Config in der Form, die der Kit-Installer schreibt
- Nachtlauf-Budgets und Stufen: Migration, Domaene und Persistenz ([#1112](https://github.com/mannewolff/kanban-kit/issues/1112))
- Nachtansicht der Verbrauchsauswertung zeigt Kacheln ([#1108](https://github.com/mannewolff/kanban-kit/issues/1108))
- Laufnummer in der Kopfzeile des Laufblocks ([#1107](https://github.com/mannewolff/kanban-kit/issues/1107))

## [2.3.0] – 2026-09-21

- chore: v2.2.1
- Leersatz der Störungen eingerückt wie die Überschrift
- Oberflächenbegriff „Nachtlauf" durch „Lauf" ersetzen ([#1101](https://github.com/mannewolff/kanban-kit/issues/1101))
- Nachtansicht der Verbrauchsauswertung ohne Kartenzeilen ([#1105](https://github.com/mannewolff/kanban-kit/issues/1105))
- Vorhaben-Filter zeigt alle Karten des Vorhabens ([#1103](https://github.com/mannewolff/kanban-kit/issues/1103))
- Aktive und Beendete Läufe statt Nachtläufe ([#1102](https://github.com/mannewolff/kanban-kit/issues/1102))
- Der Leitstand frischt sich selbst auf ([#1099](https://github.com/mannewolff/kanban-kit/issues/1099))
- Drei Bereiche auf dem Plattform-Leitstand ([#1098](https://github.com/mannewolff/kanban-kit/issues/1098))
- Designquelle und Nutzungsdoku beschreiben drei Bereiche ([#1097](https://github.com/mannewolff/kanban-kit/issues/1097))
- Die Wörter der vier Ausgänge ([#1096](https://github.com/mannewolff/kanban-kit/issues/1096))
- Ein Endpunkt für drei Listen: GET /api/admin/leitstand ([#1095](https://github.com/mannewolff/kanban-kit/issues/1095))
- Eine Abfrage für die Läufe der laufenden Nacht ([#1094](https://github.com/mannewolff/kanban-kit/issues/1094))
- NightRunPeriod kennt die laufende Nacht ([#1093](https://github.com/mannewolff/kanban-kit/issues/1093))
- Die Projektansichten lesen den Befund statt complete ([#1092](https://github.com/mannewolff/kanban-kit/issues/1092))
- Stillefrist: ein verstummter Lauf gilt als nicht gelungen ([#1091](https://github.com/mannewolff/kanban-kit/issues/1091))
- Ringpuffer der Nachtlauf-Historie je Projekt serialisieren ([#1090](https://github.com/mannewolff/kanban-kit/issues/1090))
- Störungen des Plattform-Leitstands nach Projekt gruppieren ([#1087](https://github.com/mannewolff/kanban-kit/issues/1087))

## [2.2.0] – 2026-09-20

- chore: v2.1.4
- Tests laufen in fester Zone statt in der des Rechners
- modelle für den nightrunner geändert
- chore: v2.1.3
- Ein Lauf ist adressierbar: ?lauf=<id> klappt ihn auf ([#1085](https://github.com/mannewolff/kanban-kit/issues/1085))
- Ankreuzfeld Teilnahme im Bearbeiten-Dialog ([#1084](https://github.com/mannewolff/kanban-kit/issues/1084))
- Routing-Weiche, Navigation und Projektliste unter /projects ([#1082](https://github.com/mannewolff/kanban-kit/issues/1082))
- Plattform-Leitstand: die Seite mit dem Bereich Stoerungen ([#1083](https://github.com/mannewolff/kanban-kit/issues/1083))
- Der Browser liest den Massstab statt ihn zu rechnen ([#1081](https://github.com/mannewolff/kanban-kit/issues/1081))
- Stoerungsliste und Quittieren im Server ([#1080](https://github.com/mannewolff/kanban-kit/issues/1080))
- Teilnahme bindet den lesenden Nachtlauf-Zugriff ([#1079](https://github.com/mannewolff/kanban-kit/issues/1079))
- NightRunOutcome: der Massstab im Server ([#1078](https://github.com/mannewolff/kanban-kit/issues/1078))
- Teilnahme schalten: bypass-freie Rechtepruefung ([#1077](https://github.com/mannewolff/kanban-kit/issues/1077))
- Teilnahme-Spalte, Port und Sicht ([#1076](https://github.com/mannewolff/kanban-kit/issues/1076))
- Bindende Texte binden den Plattform-Admin an die Teilnahme ([#1075](https://github.com/mannewolff/kanban-kit/issues/1075))
- Testlauf ignoriert liegengebliebene Stryker-Sandkaesten
- chore: v2.1.2
- Abdeckungs-Hinweis erst ab gefuelltem Ringpuffer ([#1071](https://github.com/mannewolff/kanban-kit/issues/1071))
- Sonar-Regeln ins Lint-Gate ([#1058](https://github.com/mannewolff/kanban-kit/issues/1058))
- refactor: Komplexitaet von deuteEinheit senken ([#1052](https://github.com/mannewolff/kanban-kit/issues/1052))
- Abschlussvermerk erscheint nur noch, wenn ein Ergebnisstand vorliegt ([#1070](https://github.com/mannewolff/kanban-kit/issues/1070))
- Leitstand und Nachtlauf-Seite kennzeichnen den Lauf ohne Arbeit ([#1069](https://github.com/mannewolff/kanban-kit/issues/1069))
- Nachtlauf ohne Arbeit: Grund speichern und ausliefern ([#1068](https://github.com/mannewolff/kanban-kit/issues/1068))
- refactor: Board-Spalte, Spaltenkopf und Belastungsskala auslagern ([#1057](https://github.com/mannewolff/kanban-kit/issues/1057))
- refactor: Board-Karte als eigene Komponente ([#1056](https://github.com/mannewolff/kanban-kit/issues/1056))
- refactor: Komplexität des Kartendialogs senken ([#1055](https://github.com/mannewolff/kanban-kit/issues/1055))
- refactor: Komplexität der AppShell senken ([#1054](https://github.com/mannewolff/kanban-kit/issues/1054))
- refactor: Komplexität des Leitstands senken ([#1053](https://github.com/mannewolff/kanban-kit/issues/1053))
- refactor: CardService entlasten, KartenZuordnung ([#1051](https://github.com/mannewolff/kanban-kit/issues/1051))
- refactor: Sonar mechanisch im Backend ([#1050](https://github.com/mannewolff/kanban-kit/issues/1050))
- refactor: Sonar mechanisch bei Board, Liste und Tests ([#1049](https://github.com/mannewolff/kanban-kit/issues/1049))
- refactor: Sonar mechanisch im Leitstand ([#1048](https://github.com/mannewolff/kanban-kit/issues/1048))
- refactor: Sonar mechanisch im Nachtlauf-Bereich, ES2023-Lib ([#1047](https://github.com/mannewolff/kanban-kit/issues/1047))
- Konfig geändert, Modelle hinzugefügt
- chore: v2.1.1
- fix: ueberzaehlige Klammer in workflow.config.json entfernt
- Änderungen in Konfigurationen
- Sonar-Fehler: Endlosschleife, Symbol-Namen, reduce-Startwert ([#1046](https://github.com/mannewolff/kanban-kit/issues/1046))
- Sonar-Regeln lokal messbar: lint:sonar ([#1045](https://github.com/mannewolff/kanban-kit/issues/1045))
- Stufen in der Config eingefügt

## [2.1.0] – 2026-09-18

- chore: v2.0.1
- Dokumentation: Meldeweg, Erfassungsluecken und Zeitraumgrenze ([#1022](https://github.com/mannewolff/kanban-kit/issues/1022))
- Auswahlmodus: alle Karten einer Spalte auf einmal auswählen ([#1059](https://github.com/mannewolff/kanban-kit/issues/1059))
- Mehrere Karten auch innerhalb desselben Boards verschieben ([#1043](https://github.com/mannewolff/kanban-kit/issues/1043))
- Aufklapp-Pfeil sichtbar, ganze Kopfzeile klickbar ([#1041](https://github.com/mannewolff/kanban-kit/issues/1041))
- PIT-Gate wieder grün: zwei überlebende Mutanten geprüft ([#1040](https://github.com/mannewolff/kanban-kit/issues/1040))
- Kartenblatt zeigt die interaktive Sitzung als Anlauf ([#1018](https://github.com/mannewolff/kanban-kit/issues/1018))
- Leitstand zeigt beide Anteile, „ohne Karte" und die Lebenszeit-Summe ([#1017](https://github.com/mannewolff/kanban-kit/issues/1017))
- Frontend-Typen nach Gattung; Nachtlauf-Seite auf ihren Anteil festgelegt ([#1016](https://github.com/mannewolff/kanban-kit/issues/1016))
- Anlaeufe einer Karte tragen ihre Gattung ([#1015](https://github.com/mannewolff/kanban-kit/issues/1015))
- Lebenszeit-Summe je Projekt als eigener Abruf ([#1014](https://github.com/mannewolff/kanban-kit/issues/1014))
- Verbrauchs-Auswertung getrennt nach Gattung ([#1013](https://github.com/mannewolff/kanban-kit/issues/1013))
- Einlieferung nimmt die Gattung an ([#1012](https://github.com/mannewolff/kanban-kit/issues/1012))
- Ringpuffer verdraengt je Gattung getrennt ([#1011](https://github.com/mannewolff/kanban-kit/issues/1011))
- Domaene und Persistenz tragen die Gattung ([#1010](https://github.com/mannewolff/kanban-kit/issues/1010))
- Migration V34: Gattung, Sitzungs-Laufart und Erfassungsbeginn ([#1009](https://github.com/mannewolff/kanban-kit/issues/1009))
- Befund zu Verbrauch, Hook-Ereignissen und Worktrees ([#1008](https://github.com/mannewolff/kanban-kit/issues/1008))

## [2.0.0] – 2026-09-17

- chore: v1.44.3
- test: Lauftitel der Nachtlauf-Seite zeitzonenfest pruefen ([#988](https://github.com/mannewolff/kanban-kit/issues/988))
- chore: v1.44.2
- Labels über die Mehrfachauswahl des Boards setzen ([#994](https://github.com/mannewolff/kanban-kit/issues/994))
- Schiene behält den Board-Kontext auf Projektseiten ([#990](https://github.com/mannewolff/kanban-kit/issues/990))
- Favicon und Touch-Icon mit dem Kupfer-Mal ([#989](https://github.com/mannewolff/kanban-kit/issues/989))
- Nachtlauf-Seite: einzelner Lauf kompakt im Leitstand-Stil ([#988](https://github.com/mannewolff/kanban-kit/issues/988))
- Nachtlauf-Seite: Verbrauch als Kacheln im Leitstand-Stil ([#987](https://github.com/mannewolff/kanban-kit/issues/987))
- Werkzeugleiste: Filter-Wähler ohne Überschrift ([#986](https://github.com/mannewolff/kanban-kit/issues/986))
- Herkunftsbaum: gruener Haken ganz links ([#985](https://github.com/mannewolff/kanban-kit/issues/985))
- Leitstand: Platte „Liegengeblieben" entfernen ([#983](https://github.com/mannewolff/kanban-kit/issues/983))
- Leitstand: Implementierungszeit statt Zykluszeit ([#982](https://github.com/mannewolff/kanban-kit/issues/982))
- Kommentare im Kartendialog: neuester zuerst, mit Zeitstempel ([#843](https://github.com/mannewolff/kanban-kit/issues/843))
- docs: Mockups Nachtlauf-Verbrauch und einzelner Lauf im Leitstand-Stil (Issues #987, #988)
- CLAUDE.md: Java-Version und Issue-Tracker nachfuehren ([#981](https://github.com/mannewolff/kanban-kit/issues/981))
- Board, Liste und Kartenblatt nach dem Leitstand-Entwurf ([#980](https://github.com/mannewolff/kanban-kit/issues/980))
- Leitstand als Hauptansicht des Boards ([#979](https://github.com/mannewolff/kanban-kit/issues/979))
- Kupfer-Rahmen: Palette, Schriften, Tiefe, Schiene und Kopf ([#978](https://github.com/mannewolff/kanban-kit/issues/978))
- Designquelle auf Kupferwarte umstellen (Issue #978, Teil 1)
- chore: v1.44.1
- Designbeschreibung abgleichen und Abnahme vorbereiten ([#961](https://github.com/mannewolff/kanban-kit/issues/961))
- Anmeldeseiten, Dialoge, Formulare und Fehlermeldungen ([#960](https://github.com/mannewolff/kanban-kit/issues/960))
- Kennzahlen mit Bezugsgroesse und Stand der letzten Nacht ([#959](https://github.com/mannewolff/kanban-kit/issues/959))
- Kartenblatt in drei Bloecken ([#958](https://github.com/mannewolff/kanban-kit/issues/958))
- Listenansicht: Dichte, Ziffern, Zeilensortierung ([#957](https://github.com/mannewolff/kanban-kit/issues/957))
- Board: Belastungsgrenze, bewegte Karte, Ablageflaeche ([#956](https://github.com/mannewolff/kanban-kit/issues/956))
- Shell: Navigation, Fokus und Mindestbreite ([#955](https://github.com/mannewolff/kanban-kit/issues/955))
- Nachtlauf-Ausnahme bleibt auch im Dunkeln hell ([#954](https://github.com/mannewolff/kanban-kit/issues/954))
- Zentrale Regeln: Bewegung, Fokus, Ziffern, Ausdruck ([#953](https://github.com/mannewolff/kanban-kit/issues/953))
- Status- und Vorhaben-Farben in beiden Erscheinungsbildern ([#952](https://github.com/mannewolff/kanban-kit/issues/952))
- Theme traegt zwei Erscheinungsbilder ([#951](https://github.com/mannewolff/kanban-kit/issues/951))
- Kontrastrechner als eigenes Lib-Modul ([#950](https://github.com/mannewolff/kanban-kit/issues/950))

## [1.44.0] – 2026-09-16

- chore: v1.43.2
- Zeitraum- und Vorhaben-Ansicht der Verbrauchs-Auswertung ([#942](https://github.com/mannewolff/kanban-kit/issues/942))
- Verbrauchs-Bereich auf der Nachtlauf-Seite mit der Nachtansicht ([#941](https://github.com/mannewolff/kanban-kit/issues/941))
- Abruf und Textrechnung der Verbrauchs-Auswertung im Browser ([#940](https://github.com/mannewolff/kanban-kit/issues/940))
- Endpunkte der Verbrauchs-Auswertung samt Zonen- und Rueckschritt-Pruefung ([#939](https://github.com/mannewolff/kanban-kit/issues/939))
- Use-Cases der Verbrauchs-Auswertung: Nacht, Zeitraum, Vorhaben ([#938](https://github.com/mannewolff/kanban-kit/issues/938))
- Tagesgrenze der Nachtlauf-Auswertung auf 12:00 Uhr ([#969](https://github.com/mannewolff/kanban-kit/issues/969))
- Lesezugriffe der Verbrauchs-Aggregation ueber night_run und night_run_item ([#937](https://github.com/mannewolff/kanban-kit/issues/937))
- Vorhaben-Zuordnung zu Kartennummern ueber die card-Fassade ([#936](https://github.com/mannewolff/kanban-kit/issues/936))
- Aufbewahrung der Nachtlaeufe auf 190 je Projekt anheben ([#935](https://github.com/mannewolff/kanban-kit/issues/935))
- Zeitraum-Rechnung und Verbrauchssumme fuer die Nachtlauf-Auswertung ([#934](https://github.com/mannewolff/kanban-kit/issues/934))
- Die Karte zeigt ihre Anlaeufe mit Dauer, Verbrauch und Wiederaufnahmen ([#968](https://github.com/mannewolff/kanban-kit/issues/968))
- Die Anlaeufe einer Karte sind ueber einen eigenen Endpunkt lesbar ([#967](https://github.com/mannewolff/kanban-kit/issues/967))
- Verwaiste Arbeitspakete haben eine eigene Aufbewahrungsgrenze ([#966](https://github.com/mannewolff/kanban-kit/issues/966))
- Ein wiederkehrender Lauf legt seine Arbeitspakete nicht doppelt an ([#965](https://github.com/mannewolff/kanban-kit/issues/965))
- Das Arbeitspaket ueberdauert die Verdraengung seines Laufs ([#964](https://github.com/mannewolff/kanban-kit/issues/964))
- Der Leitstand zeigt Herkunft, Vollstaendigkeit und Verbrauch eines Laufs ([#949](https://github.com/mannewolff/kanban-kit/issues/949))
- Der Upload-Weg liefert den Kostenwert mit ([#948](https://github.com/mannewolff/kanban-kit/issues/948))
- Endpunkt nimmt einen Lauf mit projektgebundenem Token entgegen ([#947](https://github.com/mannewolff/kanban-kit/issues/947))
- Einliefer-Use-Case schreibt einen Lauf mit maschineller Herkunft ([#946](https://github.com/mannewolff/kanban-kit/issues/946))
- Ein gemeldeter Lauf ersetzt den gespeicherten Stand vollstaendig ([#945](https://github.com/mannewolff/kanban-kit/issues/945))
- Nachtlauf-Modell traegt Herkunft, Vollstaendigkeit und Verbrauch ([#944](https://github.com/mannewolff/kanban-kit/issues/944))
- chore: v1.43.1
- Startprotokoll meldet die Outbox-Automatiken und bleibt an die Anleitung gekoppelt ([#909](https://github.com/mannewolff/kanban-kit/issues/909))
- Startprotokoll meldet die Aufraeum-Automatiken des card-Moduls ([#908](https://github.com/mannewolff/kanban-kit/issues/908))
- Geruest des Startprotokolls: Port, Zustandstyp und Sammler ([#907](https://github.com/mannewolff/kanban-kit/issues/907))
- Kontext-Tests belegen die Wirkung der Automatik-Schalter ([#906](https://github.com/mannewolff/kanban-kit/issues/906))
- Automatik-Schalter erreichen den Container ([#905](https://github.com/mannewolff/kanban-kit/issues/905))
- 429-Abweisung in Anmelde-, Registrier- und Reset-Formular anzeigen ([#902](https://github.com/mannewolff/kanban-kit/issues/902))
- Proxy-Haertung und Betriebsdokumentation der Zaehlbremse ([#901](https://github.com/mannewolff/kanban-kit/issues/901))
- Akzeptanzkriterien der Zaehlbremse am laufenden Stack nachweisen ([#900](https://github.com/mannewolff/kanban-kit/issues/900))
- Leitstandentwurf hinzugefügt
- Filter, Filterreihenfolge und Konfiguration der Zaehlbremse ([#899](https://github.com/mannewolff/kanban-kit/issues/899))
- Herkunft spoofsicher aus X-Forwarded-For bestimmen ([#898](https://github.com/mannewolff/kanban-kit/issues/898))
- Fassade, Konfiguration und Speicher der Zaehlbremse ([#897](https://github.com/mannewolff/kanban-kit/issues/897))
- Zeitregeln der Zaehlbremse als framework-freie Domaene ([#896](https://github.com/mannewolff/kanban-kit/issues/896))
- Anleitung nennt Sitzungsschluessel, Dev-Schalter und Upgrade-Folge ([#891](https://github.com/mannewolff/kanban-kit/issues/891))
- Start verweigern bei mitgeliefertem Sitzungsschluessel ([#890](https://github.com/mannewolff/kanban-kit/issues/890))
- Betriebsdateien tragen den Entwicklungs-Schalter ([#889](https://github.com/mannewolff/kanban-kit/issues/889))
- 401 fuehrt im Browser zur Anmeldeseite ([#887](https://github.com/mannewolff/kanban-kit/issues/887))
- Passwort-Reset beendet alle Sitzungen des Kontos ([#886](https://github.com/mannewolff/kanban-kit/issues/886))
- Session-Token traegt die Generation und wird bei Abweichung abgewiesen ([#885](https://github.com/mannewolff/kanban-kit/issues/885))
- Generationsnummer am Konto als Grundlage fuer das Beenden von Sitzungen ([#884](https://github.com/mannewolff/kanban-kit/issues/884))
- Oberflaeche und Dokumentation nennen dieselbe Schutz-Meldung ([#882](https://github.com/mannewolff/kanban-kit/issues/882))
- Sperren und Herabstufen teilen Pruefung und Meldung ([#881](https://github.com/mannewolff/kanban-kit/issues/881))
- Sperr-Menge zaehlt nur nicht gesperrte Plattform-Admins ([#880](https://github.com/mannewolff/kanban-kit/issues/880))

## [1.43.0] – 2026-09-15

- chore: Version 1.42.1
- Designregel: Ausnahme der Nachtlauf-Auswertung festhalten ([#919](https://github.com/mannewolff/kanban-kit/issues/919))
- Fusszeile beider Lauf-Arten, mit Herkunft der Budgets ([#918](https://github.com/mannewolff/kanban-kit/issues/918))
- Umsetzungs-Lauf: Anteilsbalken je Vorgang statt Band ueber alle ([#917](https://github.com/mannewolff/kanban-kit/issues/917))
- Vorgangsblock der Kette: Block, Stufenband und Kartenchips ([#916](https://github.com/mannewolff/kanban-kit/issues/916))
- Kopf und Kennzahlenreihe der Nacht als eigene Bausteine ([#915](https://github.com/mannewolff/kanban-kit/issues/915))
- Rahmen der Nachtlauf-Seite: Entwurfs-Theme ueber den Inhaltsbereich ([#914](https://github.com/mannewolff/kanban-kit/issues/914))
- Schriften des Entwurfs mit der Anwendung ausliefern ([#913](https://github.com/mannewolff/kanban-kit/issues/913))
- Gestaltungsgrundlage der Nachtlauf-Auswertung ([#912](https://github.com/mannewolff/kanban-kit/issues/912))
- Token-Widerruf bleibt widerrufen: disjunkte Spalten ([#878](https://github.com/mannewolff/kanban-kit/issues/878))
- Board-gebundenes Token bleibt auf /api/kanban/** beschraenkt ([#877](https://github.com/mannewolff/kanban-kit/issues/877))
- Aktivitaetsverlauf ueber die Kanban-kompatible Schnittstelle lesbar ([#876](https://github.com/mannewolff/kanban-kit/issues/876))
- Entwurf des Leitstands um einen Umsetzungs-Lauf erweitert
- Vorhaben-Seite: Liste statt Kachelraster, Umschalter immer sichtbar ([#848](https://github.com/mannewolff/kanban-kit/issues/848))
- Vorhaben-Liste als eigene Komponente EpicVisibilityList ([#847](https://github.com/mannewolff/kanban-kit/issues/847))

## [1.42.0] – 2026-09-14

- chore: Version 1.41.2
- Kennzahlenzeile je Lauf-Art und Kosten der Nacht ([#874](https://github.com/mannewolff/kanban-kit/issues/874))
- Aufschluesselung der gesichteten Karten fuer Erzeugungs- und Pruefungslaeufe ([#873](https://github.com/mannewolff/kanban-kit/issues/873))
- Modellzeit-Anteil je Vorgang mit gleichzeitigen Arbeiten ([#872](https://github.com/mannewolff/kanban-kit/issues/872))
- Laufband fuer Umsetzungs-Laeufe ([#871](https://github.com/mannewolff/kanban-kit/issues/871))
- Kennzahlen fuer alle Lauf-Arten, erzeugte Dokumente und Kennzahlen-Hinweis ([#870](https://github.com/mannewolff/kanban-kit/issues/870))
- Vorgangszeile am Lauf mit Uebersicht auf das Nicht-Doppelte kuerzen ([#869](https://github.com/mannewolff/kanban-kit/issues/869))
- Entstandene Karten je Vorgang mit drei Verweis-Zustaenden ([#868](https://github.com/mannewolff/kanban-kit/issues/868))
- Stufenband je Vorgang mit Kappung und nicht erreichten Schritten ([#867](https://github.com/mannewolff/kanban-kit/issues/867))
- Ketten-Uebersicht erscheint aus sitzungslokalem Speicher ([#866](https://github.com/mannewolff/kanban-kit/issues/866))
- Parser traegt die Angaben des Ergebnisstands weiter ([#865](https://github.com/mannewolff/kanban-kit/issues/865))
- Skizze der Laufarten-Muster als Vorlage fuer Plan #864
- Herkunftskette am Ketten-Vorgang entfaellt ([#858](https://github.com/mannewolff/kanban-kit/issues/858))
- Ablehnungsmeldung nennt Wort und Herkunft ([#857](https://github.com/mannewolff/kanban-kit/issues/857))
- Zustandstext je Fehlerklasse statt fester Text je Ampel ([#856](https://github.com/mannewolff/kanban-kit/issues/856))
- Auszug und Dauer eines Ketten-Vorgangs ([#855](https://github.com/mannewolff/kanban-kit/issues/855))
- Ergebnisstand-Parser nimmt Ketten-Laeufe an ([#854](https://github.com/mannewolff/kanban-kit/issues/854))
- Mockup des Leitstand-Entwurfs nach docs/ verschoben
- Werte CHAIN und TIME_BUDGET_EXCEEDED durchgaengig eingefuehrt ([#853](https://github.com/mannewolff/kanban-kit/issues/853))
- Mockup für Darstellung Leitstand
- Limit für Review von 15 auf 30 hochgesetzt
- Konfiguration für nightrunner geändert
- chore: Version 1.41.1
- MinIO-Image auf quay.io mit festem Tag umstellen ([#834](https://github.com/mannewolff/kanban-kit/issues/834))

## [1.41.0] – 2026-09-14

- chore: Version 1.40.1
- Vorhaben über das ⋮-Menü der Kachel löschen ([#820](https://github.com/mannewolff/kanban-kit/issues/820))
- Neuer Prozess, dadurch sind die Reviewer in Plan und Issues reduziert worden
- Herkunft und Vorhaben in der Nachtlauf-Auswertung anklickbar machen ([#818](https://github.com/mannewolff/kanban-kit/issues/818))
- Ergebnisstand eines Pruef-Laufs im Leitstand deuten ([#816](https://github.com/mannewolff/kanban-kit/issues/816))

## [1.40.0] – 2026-09-11

- chore: Version 1.39.1
- Code-Review-Befunde 1 und 4 beheben: Race-Condition und Mutation/Reload trennen
- Fehlerbehandlung in Einzelseiten vervollständigen ([#812](https://github.com/mannewolff/kanban-kit/issues/812))
- Fehlerbehandlung in IdeaPlanningBoard.tsx vervollständigen ([#811](https://github.com/mannewolff/kanban-kit/issues/811))
- Fehlerbehandlung in BoardView.tsx vervollständigen ([#810](https://github.com/mannewolff/kanban-kit/issues/810))
- Fehlerbehandlung in CardDetailModal.tsx vervollständigen ([#809](https://github.com/mannewolff/kanban-kit/issues/809))
- Fehlerbehandlung in gemeinsamen Dialogen nachrüsten ([#808](https://github.com/mannewolff/kanban-kit/issues/808))
- Fehlervertrag: ApiError.detail und apiErrorMessage ([#807](https://github.com/mannewolff/kanban-kit/issues/807))
- Nachtplan-Lauf im Leitstand anzeigen, ohne ihn einzuliefern ([#806](https://github.com/mannewolff/kanban-kit/issues/806))
- Nachtplan-Vokabular im Ergebnisstand-Parser deuten ([#805](https://github.com/mannewolff/kanban-kit/issues/805))
- EpicsPage: Ladezustand und Fehlerbehandlung beim Erstladen ([#783](https://github.com/mannewolff/kanban-kit/issues/783))
- Reviewbefunden von Codex am 09. September
- Vorhaben-Filter zeigt nur eingeblendete Vorhaben ([#785](https://github.com/mannewolff/kanban-kit/issues/785))

## [1.39.0] – 2026-09-08

- chore: v1.38.1
- Syntaxfehler in workflow.config.json beheben (fehlende Anführung bei gpt-sol)
- Fehler in der Zuordnung codex behoben
- gpt 6.0 astra als reviewer eingefügt
- gpt 6.0 astra als reviewer eingefügt
- Duplizierte Vorhaben-Auswahl zusammenfuehren ([#781](https://github.com/mannewolff/kanban-kit/issues/781))

## [1.38.0] – 2026-09-08

- chore: v1.37.1
- Cognitive Complexity von deuteZeile senken ([#761](https://github.com/mannewolff/kanban-kit/issues/761))
- Cognitive Complexity von parseNightRunLog senken ([#730](https://github.com/mannewolff/kanban-kit/issues/730))
- .find() statt Destructuring+filter im Zustands-Select ([#780](https://github.com/mannewolff/kanban-kit/issues/780))
- Drei Sonar-Findings in NightRunPage bereinigen ([#733](https://github.com/mannewolff/kanban-kit/issues/733))
- Vier Sonar-Findings in CardDetailModal bereinigen ([#654](https://github.com/mannewolff/kanban-kit/issues/654))

## [1.37.0] – 2026-09-07

- chore: Version-Bump 1.36.1 (push main)
- Verschachtelte Ternary im Listen-Hinweis in if/else extrahieren ([#707](https://github.com/mannewolff/kanban-kit/issues/707))
- sort in eigene Anweisung extrahieren in epicOfCard ([#694](https://github.com/mannewolff/kanban-kit/issues/694))
- Restpaket: .at(-1) in DerivationTree, Catch-Parameter in BoardSwitcher ([#779](https://github.com/mannewolff/kanban-kit/issues/779))
- LINK_SCHEMES/IMAGE_SCHEMES als ReadonlySet statt Array ([#778](https://github.com/mannewolff/kanban-kit/issues/778))
- Block-Lambdas in Jdbc*Repository durch Ausdrucks-Lambdas ersetzen ([#777](https://github.com/mannewolff/kanban-kit/issues/777))
- Nutzdaten von createDirect in Record DirectCard buendeln ([#616](https://github.com/mannewolff/kanban-kit/issues/616))
- Self-Invocation von createEpic aufloesen ([#655](https://github.com/mannewolff/kanban-kit/issues/655))
- stripComments in Modus-Funktionen zerlegen ([#658](https://github.com/mannewolff/kanban-kit/issues/658))
- Praefix-Pruefungen in nightRunLog.ts auf startsWith ([#731](https://github.com/mannewolff/kanban-kit/issues/731))

## [1.36.0] – 2026-09-07

- chore: Version-Bump 1.35.1 (push main)
- Herkunfts-Kennzeichnung je Nachtlauf im Leitstand ([#775](https://github.com/mannewolff/kanban-kit/issues/775))
- Ergebnisstand als Standardquelle in NightRunPage ([#774](https://github.com/mannewolff/kanban-kit/issues/774))
- Ergebnisstand-Parser: nightRunErgebnisstand.ts ([#773](https://github.com/mannewolff/kanban-kit/issues/773))
- chore: v1.35.0
- chore: Version-Bump 1.34.1 (push main)
- Listen-Antwort ohne volle Beschreibung: excerpt statt description ([#771](https://github.com/mannewolff/kanban-kit/issues/771))
- Duplizieren laedt die volle Karte vor dem Dialog nach ([#770](https://github.com/mannewolff/kanban-kit/issues/770))
- CardDetailModal laedt die volle Beschreibung beim Oeffnen nach ([#769](https://github.com/mannewolff/kanban-kit/issues/769))
- listByBoard ohne N+1: Sammelzugriffe statt view() je Karte ([#768](https://github.com/mannewolff/kanban-kit/issues/768))
- Sammelzugriff für Zuständige: CardAssigneeRepository#findByCardIds ([#767](https://github.com/mannewolff/kanban-kit/issues/767))
- Neue config

## [1.35.0] – 2026-09-07

- chore: Version-Bump 1.34.1 (push main)
- Listen-Antwort ohne volle Beschreibung: excerpt statt description ([#771](https://github.com/mannewolff/kanban-kit/issues/771))
- Duplizieren laedt die volle Karte vor dem Dialog nach ([#770](https://github.com/mannewolff/kanban-kit/issues/770))
- CardDetailModal laedt die volle Beschreibung beim Oeffnen nach ([#769](https://github.com/mannewolff/kanban-kit/issues/769))
- listByBoard ohne N+1: Sammelzugriffe statt view() je Karte ([#768](https://github.com/mannewolff/kanban-kit/issues/768))
- Sammelzugriff für Zuständige: CardAssigneeRepository#findByCardIds ([#767](https://github.com/mannewolff/kanban-kit/issues/767))
- Neue config

## [1.34.0] – 2026-09-06

- chore: Version-Bump 1.33.2 (push main)
- Nachtlauf-Rohprotokoll: Zwischenspeicher, Anzeige und Verdrahtung ([#748](https://github.com/mannewolff/kanban-kit/issues/748))
- Vorhaben-Seite auf gemeinsame Lesefunktion und gefilterten Optionsvorrat ([#756](https://github.com/mannewolff/kanban-kit/issues/756))
- Lesende Vorhaben-Auswahl bei ausgeblendetem Vorhaben ([#755](https://github.com/mannewolff/kanban-kit/issues/755))
- Zustands-Lift hiddenEpics nach BoardPage ([#754](https://github.com/mannewolff/kanban-kit/issues/754))
- Reine Filterfunktion selectableEpics ([#753](https://github.com/mannewolff/kanban-kit/issues/753))
- Kartenstatus in BoardPage verdrahtet ([#752](https://github.com/mannewolff/kanban-kit/issues/752))
- Interaktiver Status-Chip in CardDetailModal ([#751](https://github.com/mannewolff/kanban-kit/issues/751))
- Kanonische Spalten-Erkennung in columnMeta.ts ([#750](https://github.com/mannewolff/kanban-kit/issues/750))
- Rohprotokoll-Abschnitt im Nachtlauf-Uebernahmetext ([#747](https://github.com/mannewolff/kanban-kit/issues/747))
- Nachtlauf-Rohprotokoll je Arbeitspaket im Parser sammeln ([#746](https://github.com/mannewolff/kanban-kit/issues/746))
- Workflow geändert
- chore: v1.33.1
- Ampel-Rot kraeftiger machen: FF0000 statt des textkontrast-optimierten Tons
- Nachtlauf-Auswertung: Zustand als ausgefuellte Ampel-Flaeche statt Rand ([#738](https://github.com/mannewolff/kanban-kit/issues/738))

## [1.33.0] – 2026-09-03

- chore: v1.32.1
- Mutationtest für react
- Herkunftsbaum: Label-Chips vor dem Titel ([#740](https://github.com/mannewolff/kanban-kit/issues/740))
- Herkunftsbaum: Zeile per Maus anklickbar ([#739](https://github.com/mannewolff/kanban-kit/issues/739))
- chore: v1.32.0
- chore: v1.31.1
- Stryker installiert und konfiguriert
- Nachtlauf-Auswertung deutet null aus der API ([#734](https://github.com/mannewolff/kanban-kit/issues/734))

## [1.32.0] – 2026-09-03

- chore: v1.31.1
- Stryker installiert und konfiguriert
- Nachtlauf-Auswertung deutet null aus der API ([#734](https://github.com/mannewolff/kanban-kit/issues/734))

## [1.31.0] – 2026-09-02

- chore: v1.30.2
- Parser deutet echte Protokolle vollstaendig ([#720](https://github.com/mannewolff/kanban-kit/issues/720))
- Rollen- und Nutzungsdokumentation der Nachtlauf-Auswertung ([#728](https://github.com/mannewolff/kanban-kit/issues/728))
- Uebernahmetext der Nachtlauf-Auswertung ([#727](https://github.com/mannewolff/kanban-kit/issues/727))
- Haeufigkeit einer Fehlerklasse in der Nachtlauf-Auswertung ([#726](https://github.com/mannewolff/kanban-kit/issues/726))
- Navigationseintrag und Route der Nachtlauf-Auswertung ([#724](https://github.com/mannewolff/kanban-kit/issues/724))
- Grunddarstellung der Nachtlauf-Auswertung ([#725](https://github.com/mannewolff/kanban-kit/issues/725))
- Endpunkte und Frontend-Anbindung der Nachtlauf-Auswertung ([#723](https://github.com/mannewolff/kanban-kit/issues/723))
- Nachtlauf-Service mit Owner-Recht, Ringpuffer und Duplikaten ([#722](https://github.com/mannewolff/kanban-kit/issues/722))
- Persistenzschicht fuer die Nachtlauf-Auswertung ([#721](https://github.com/mannewolff/kanban-kit/issues/721))
- chore: v1.30.1
- Nachtlauf-Protokoll als reines Modul parsen ([#720](https://github.com/mannewolff/kanban-kit/issues/720))
- Getoenter Grund traegt jetzt die ganze Flaeche (Bahn 1)
- Vorhaben-Kacheln haben alle dieselbe Hoehe (Bahn 1)
- Getoenter Grund fuer die gesamte Anwendung ([#713](https://github.com/mannewolff/kanban-kit/issues/713))
- Designsprache des Leitstands als CLAUDE-design.md verankern ([#712](https://github.com/mannewolff/kanban-kit/issues/712))

## [1.30.0] – 2026-09-01

- Vorhaben-Ansicht: Ausblenden über ⋮-Menü und Umschalter ([#705](https://github.com/mannewolff/kanban-kit/issues/705))
- Vorhaben-Ansicht: Sichtbarkeitsfilter visibleEpics ([#704](https://github.com/mannewolff/kanban-kit/issues/704))
- Listen-Sortierung: Kopfzeile, Zustand und Hinweistexte ([#700](https://github.com/mannewolff/kanban-kit/issues/700))
- Listen-Sortierung: reine Sortierlogik in lib/listSort.ts ([#699](https://github.com/mannewolff/kanban-kit/issues/699))
- Compat-API: eigene Board-Spalten tragen keinen Kanban-Zustand mehr ([#697](https://github.com/mannewolff/kanban-kit/issues/697))
- chore: v1.29.1
- Anzeigename auf "KI-Leitstand" ändern

## [1.29.0] – 2026-09-01

- chore: v1.28.1
- Listenansicht: Kürzel über die Herkunft zuordnen und zum Vorhaben springen ([#689](https://github.com/mannewolff/kanban-kit/issues/689))
- Board: Kürzel über die Herkunft zuordnen und zum Vorhaben springen ([#688](https://github.com/mannewolff/kanban-kit/issues/688))
- epicToCard nach lib extrahieren ([#691](https://github.com/mannewolff/kanban-kit/issues/691))
- Vorhaben-Seite reicht die fehlenden Props an den Detail-Dialog ([#687](https://github.com/mannewolff/kanban-kit/issues/687))
- Vorhaben-Dialog zeigt den Fortschritt ([#686](https://github.com/mannewolff/kanban-kit/issues/686))
- EpicBadge wird ein Bedienelement ([#685](https://github.com/mannewolff/kanban-kit/issues/685))
- Zuordnungsfunktion Karte zu Vorhaben als reines Modul ([#684](https://github.com/mannewolff/kanban-kit/issues/684))

## [1.28.0] – 2026-08-31

- chore: v1.27.1
- Schalter "Auf dem Board ausblenden" an der Vorhaben-Kachel ([#669](https://github.com/mannewolff/kanban-kit/issues/669))
- Board blendet ausgeblendete Vorhaben aus ([#668](https://github.com/mannewolff/kanban-kit/issues/668))
- Reine Hilfsfunktion für verdeckte Kartennummern ([#667](https://github.com/mannewolff/kanban-kit/issues/667))
- Massenaktionen treffen nur noch sichtbare Karten ([#621](https://github.com/mannewolff/kanban-kit/issues/621))
- Tests: Massenaktionen nur auf sichtbaren Karten (Issue #621, rot)

## [1.27.0] – 2026-08-31

- Reviewer neu eingestellt
- Reviewer neu eingestellt
- chore: v1.26.2
- Codex reviewer hinzugefügt
- Haekchen je Label unterscheidbar benennen (Review zu #664)
- Haekchen "auf der Vorhaben-Kachel zaehlen" im Label-Dialog ([#664](https://github.com/mannewolff/kanban-kit/issues/664))
- Vorhaben-Kachel zeigt Zusammensetzung und Zustaende ([#663](https://github.com/mannewolff/kanban-kit/issues/663))
- Reine Hilfsfunktion fuer die Vorhaben-Kachel ([#662](https://github.com/mannewolff/kanban-kit/issues/662))
- Zustand je Zeile im Herkunftsbaum ([#661](https://github.com/mannewolff/kanban-kit/issues/661))
- docs: Praesentations-Verzeichnis ohne Umlaut benennen
- docs: Factsheet-Unterlagen unter präsentationen/ ablegen
- Doppelte Kartenliste aus dem Vorhaben-Dialog entfernen ([#660](https://github.com/mannewolff/kanban-kit/issues/660))
- Label traegt "auf der Vorhaben-Kachel zaehlen" ([#659](https://github.com/mannewolff/kanban-kit/issues/659))
- chore: v1.26.1
- Anzeigename "Leitstand" und farbige Kopfleiste
- Designsprache von "Kante" auf "Panel" umstellen
- Struktur-Leitplanke schaerfen und pruefbar machen (Review zu #648)
- Label-Chips stuerzen nicht mehr an unbrauchbaren Farben ab (Review zu #649/#650/#652)
- Redesign Kante, Paket 6: Shell und Auth ([#653](https://github.com/mannewolff/kanban-kit/issues/653))
- Redesign Kante, Paket 5: Modale und Dialoge ([#652](https://github.com/mannewolff/kanban-kit/issues/652))
- Redesign Kante, Paket 4: Kacheln und Kennzahlen ([#651](https://github.com/mannewolff/kanban-kit/issues/651))
- Redesign Kante, Paket 3: Listen und Tabellen ([#650](https://github.com/mannewolff/kanban-kit/issues/650))
- Redesign Kante, Paket 2: Board und Ideen-Board ([#649](https://github.com/mannewolff/kanban-kit/issues/649))
- Redesign Kante, Paket 1: Token-Ebene ([#648](https://github.com/mannewolff/kanban-kit/issues/648))

## [1.26.0] – 2026-08-31

- chore: v1.25.1
- Dokumentation der Vorhaben-Kachel und des Baums nachziehen ([#646](https://github.com/mannewolff/kanban-kit/issues/646))
- Vorgang eroeffnen an der Kartenmaske ([#647](https://github.com/mannewolff/kanban-kit/issues/647))
- Board-weiten Herkunftsbaum zurueckbauen ([#645](https://github.com/mannewolff/kanban-kit/issues/645))
- Baum in die Vorhaben-Detailansicht, Reiter und Aufklapp-Liste entfallen ([#644](https://github.com/mannewolff/kanban-kit/issues/644))
- Herkunftsbaum je Vorhaben als Endpunkt ([#643](https://github.com/mannewolff/kanban-kit/issues/643))
- Wurzelfilter im Herkunftsbaum lockern ([#642](https://github.com/mannewolff/kanban-kit/issues/642))
- Vorhaben-Kachel nennt ihre Anforderung und zaehlt Arbeitspakete ([#641](https://github.com/mannewolff/kanban-kit/issues/641))
- Vorgang eroeffnen: Vorhaben aus einer Karte anlegen ([#640](https://github.com/mannewolff/kanban-kit/issues/640))
- Anforderungskarte setzen, lesen und beim Projektwechsel aufraeumen ([#639](https://github.com/mannewolff/kanban-kit/issues/639))
- Anforderungskarte am Vorhaben persistieren ([#638](https://github.com/mannewolff/kanban-kit/issues/638))
- Zustandslabels des Reviews einschalten

## [1.25.0] – 2026-08-30

- chore: v1.24.1
- Sonar-Fehlalarm java:S2077 an findByCardIds unterdruecken ([#625](https://github.com/mannewolff/kanban-kit/issues/625))

## [1.24.0] – 2026-08-30

- chore: v1.23.1
- Dokumentation der Vorhaben-Zugehoerigkeit nachziehen ([#635](https://github.com/mannewolff/kanban-kit/issues/635))
- Vorhaben-Kachel klappt die gezaehlten Karten auf ([#634](https://github.com/mannewolff/kanban-kit/issues/634))
- listEpics zaehlt den Nachfahrenbaum, EpicView traegt Mitglieder und Wurzeln ([#633](https://github.com/mannewolff/kanban-kit/issues/633))
- Zugehoerigkeit eines Vorhabens als Herkunftsabstieg berechnen ([#632](https://github.com/mannewolff/kanban-kit/issues/632))

## [1.23.0] – 2026-08-28

- chore: v1.22.1
- Reiter Fortschritt und Herkunft auf der Vorhaben-Seite ([#613](https://github.com/mannewolff/kanban-kit/issues/613))
- Sprungziel an der Abhaengigkeitsmarke ([#612](https://github.com/mannewolff/kanban-kit/issues/612))
- Baumkomponente mit Tastaturfuehrung und Screenreader-Auszeichnung ([#611](https://github.com/mannewolff/kanban-kit/issues/611))
- Herkunftsbaum als Endpunkt berechnen ([#609](https://github.com/mannewolff/kanban-kit/issues/609))
- md Dateien in Tickets überführt.

## [1.22.0] – 2026-08-27

- Version 1.21.3
- Herkunftsfeld in der Kartenmaske ([#608](https://github.com/mannewolff/kanban-kit/issues/608))
- Herkunft ueber die normale Karten-API schreibbar ([#607](https://github.com/mannewolff/kanban-kit/issues/607))
- Version 1.21.2
- Herkunft als Nummer ausgeliefert ([#605](https://github.com/mannewolff/kanban-kit/issues/605))
- Ingest nimmt derivedFrom entgegen ([#604](https://github.com/mannewolff/kanban-kit/issues/604))
- Herkunfts-Aufloesung und Transfer-Regel ([#603](https://github.com/mannewolff/kanban-kit/issues/603))
- Herkunft in Domaene und Persistenz ([#602](https://github.com/mannewolff/kanban-kit/issues/602))
- Spalte derived_from_card_id anlegen ([#601](https://github.com/mannewolff/kanban-kit/issues/601))
- docs: Sidebar-Eintrag fuer die Testsuite-Doku
- docs: Testcontainers-Setup unter Colima dokumentieren
- Version 1.21.1
- Doku-Site auf Vorhaben ziehen ([#599](https://github.com/mannewolff/kanban-kit/issues/599))
- docs: Entwickler-Guides auf Vorhaben ziehen ([#598](https://github.com/mannewolff/kanban-kit/issues/598))
- Dokumentation auf Vorhaben ziehen ([#597](https://github.com/mannewolff/kanban-kit/issues/597))
- Rollen-Ansicht nennt die Ressource Vorhaben ([#596](https://github.com/mannewolff/kanban-kit/issues/596))
- Route /vorhaben mit Weiterleitung und Navigationseintrag ([#595](https://github.com/mannewolff/kanban-kit/issues/595))
- Oberflaechentexte auf Vorhaben ziehen ([#594](https://github.com/mannewolff/kanban-kit/issues/594))
- Backend-Vokabel auf Vorhaben ziehen ([#593](https://github.com/mannewolff/kanban-kit/issues/593))
- diffs von früher

## [1.21.0] – 2026-08-14

- Version 1.20.1
- Board-Wechsel in der App-Shell verdrahten ([#587](https://github.com/mannewolff/kanban-kit/issues/587))
- Karten aus der Suche heraus bearbeitbar machen ([#586](https://github.com/mannewolff/kanban-kit/issues/586))
- Vertrag fuer Vorschlags- und Protokollbloecke festlegen ([#585](https://github.com/mannewolff/kanban-kit/issues/585))
- BoardSwitcher mit Tastaturfuehrung und Zielpruefung ([#584](https://github.com/mannewolff/kanban-kit/issues/584))
- Board-Verlauf als Hook mit nutzerspezifischer Ablage ([#583](https://github.com/mannewolff/kanban-kit/issues/583))
- Plattform-Admin-Bypass fuer die Mitgliederliste ([#582](https://github.com/mannewolff/kanban-kit/issues/582))
- Rollenaufloesung in useProjectRole zentralisieren ([#581](https://github.com/mannewolff/kanban-kit/issues/581))
- pairs gewechselt weil codex donw war2
- Kommentare als Markdown rendern und mehrzeilig verfassen ([#575](https://github.com/mannewolff/kanban-kit/issues/575))
- kanbancompat: Labels atomar zu Karten hinzufuegen und entfernen ([#574](https://github.com/mannewolff/kanban-kit/issues/574))
- Karten sollen direkt im board landen

## [1.20.0] – 2026-08-11

- chore: Version auf 1.19.1 (push main)
- kanbancompat: externalKey in den Items ausliefern ([#573](https://github.com/mannewolff/kanban-kit/issues/573))

## [1.19.0] – 2026-08-11

- chore: Version auf 1.18.1 (push main)
- Textgrenzen auf 50.000 Zeichen vereinheitlichen ([#572](https://github.com/mannewolff/kanban-kit/issues/572))

## [1.18.0] – 2026-08-11

- chore: Version auf 1.17.1 (push main)
- kanbancompat: Titel und Body einer Karte ändern ([#571](https://github.com/mannewolff/kanban-kit/issues/571))
- Löschen in das Karten-Kontextmenü aufnehmen ([#570](https://github.com/mannewolff/kanban-kit/issues/570))

## [1.17.0] – 2026-08-10

- chore: Version auf 1.16.1 (push main)
- direct-Ingest respektiert die angeforderte Spalte ([#569](https://github.com/mannewolff/kanban-kit/issues/569))

## [1.16.0] – 2026-08-10

- chore: Version auf 1.15.1 (push main)
- Codex als Pflichtreviewer festgelegt
- Befunde aus dem Codex-Review nachziehen (Issues #565, #566)
- Anpassung für Codex durchgeführt
- Abhaengigkeiten ueber den Ingest setzen ([#566](https://github.com/mannewolff/kanban-kit/issues/566))
- Karte mit vorgegebener Nummer ueber den Ingest anlegen ([#565](https://github.com/mannewolff/kanban-kit/issues/565))

## [1.15.0] – 2026-08-07

- chore: Version auf 1.14.1 (push main)
- Login-Meldung am Freigabe-Gate verweist an den Betreiber ([#562](https://github.com/mannewolff/kanban-kit/issues/562))
- workflow.config.json ist nicht mehr teil von .gitignore
- Freigabe-Regel fuer Plattform-Admins an allen Pruefstellen ([#561](https://github.com/mannewolff/kanban-kit/issues/561))
- Zeitabhaengige Luecke im Faelligkeitsdatum-Test schliessen
- Login-Meldung am Freigabe-Gate nennt den Ausweg ([#560](https://github.com/mannewolff/kanban-kit/issues/560))
- Bestehende Plattform-Admins ohne Freigabe nachstempeln ([#558](https://github.com/mannewolff/kanban-kit/issues/558))
- Doku: Erst-Admin per Datenbank setzt die Freigabe mit ([#559](https://github.com/mannewolff/kanban-kit/issues/559))
- Befoerderung zum Plattform-Admin gibt implizit frei ([#557](https://github.com/mannewolff/kanban-kit/issues/557))
- Login-Gate: Plattform-Admin braucht keine Freigabe ([#556](https://github.com/mannewolff/kanban-kit/issues/556))

## [1.14.0] – 2026-07-31

- chore: Version auf 1.13.3 (push main)
- Sonar: Fence-Zeichenvergleich auf startsWith umstellen ([#546](https://github.com/mannewolff/kanban-kit/issues/546))
- Sonar: Backtracking beim Abschneiden der Schlussrauten aufloesen ([#545](https://github.com/mannewolff/kanban-kit/issues/545))
- Sonar: Backtracking in der Heading-Regex aufloesen ([#544](https://github.com/mannewolff/kanban-kit/issues/544))
- Sonar: Backtracking in der Code-Fence-Regex aufloesen ([#543](https://github.com/mannewolff/kanban-kit/issues/543))
- Sonar: Verschachtelte Ternary in der Leermeldung aufloesen ([#542](https://github.com/mannewolff/kanban-kit/issues/542))
- Sonar: Mehrdeutigen Abstand vor verstecktem Input aufloesen ([#541](https://github.com/mannewolff/kanban-kit/issues/541))
- Sonar: Kommentarblock an ActivityView als Javadoc formulieren ([#540](https://github.com/mannewolff/kanban-kit/issues/540))
- Sonar: CardActivityEntity-Konstruktor auf sechs Parameter kuerzen ([#539](https://github.com/mannewolff/kanban-kit/issues/539))
- Sonar: Self-Invocation bei createProjectIdea aufloesen ([#538](https://github.com/mannewolff/kanban-kit/issues/538))
- chore: hs_err-Crash-Logs der PIT-Minions ignorieren
- chore: Version auf 1.13.2 (push main)
- Karten-Detail: gespeicherte Abhaengigkeiten sofort anzeigen ([#537](https://github.com/mannewolff/kanban-kit/issues/537))
- chore: Version auf 1.13.1 (push main)
- Sonar-Sync: Findings als Karten aufs Sonar-Board statt als GitHub-Issues ([#536](https://github.com/mannewolff/kanban-kit/issues/536))
- kanbancompat-Ingest: direct-Routing aufs token-gebundene Board ([#535](https://github.com/mannewolff/kanban-kit/issues/535))
- kanbancompat-Ingest: Idempotenz ueber externen Schluessel ([#534](https://github.com/mannewolff/kanban-kit/issues/534))

## [1.13.0] – 2026-07-30

- chore: Version auf 1.12.3 (push main)
- Aktivitaetsverlauf: Token-Herkunft als Tatsache, Modell als Angabe anzeigen ([#518](https://github.com/mannewolff/kanban-kit/issues/518))
- Aktivitaetsverlauf: Herkunft (Session/Token) und Modell-Angabe erfassen ([#517](https://github.com/mannewolff/kanban-kit/issues/517))
- chore: Version auf 1.12.2 (push main)
- Ausreisser-Modal: Klick-Guard und dokumentierte Kontextdaten-Entscheidung ([#516](https://github.com/mannewolff/kanban-kit/issues/516))
- Einzelkarten-Endpoint GET /api/cards/{id} ([#515](https://github.com/mannewolff/kanban-kit/issues/515))
- Durchsatz-Chart: Vertrags-Smoke-Test, aria-hidden und Label-Randfaelle ([#514](https://github.com/mannewolff/kanban-kit/issues/514))
- Sortier-Endpoint: Doku- und Naming-Nacharbeiten aus dem Review ([#510](https://github.com/mannewolff/kanban-kit/issues/510))
- Hero-Kennzahl: Cycle-Time-Datenbasis, KPI-Invariante und robuster Leerfall ([#513](https://github.com/mannewolff/kanban-kit/issues/513))
- Verweildauer-Kacheln: eine Leerwert-Quelle, Engpass erst ab zwei Messungen ([#512](https://github.com/mannewolff/kanban-kit/issues/512))
- Sortier-Toggle: Erfolgsfeedback, Busy-Sperre und Zustands-Doku ([#511](https://github.com/mannewolff/kanban-kit/issues/511))
- Aktiv-Praedikat im CardRepositoryAdapter vereinheitlichen ([#509](https://github.com/mannewolff/kanban-kit/issues/509))
- Spezifikation aus Markdown-Datei einlesen und als Ideen anlegen ([#493](https://github.com/mannewolff/kanban-kit/issues/493))
- Mehrere Ideen in einem Zug anlegen: Batch-Endpoint fuer den Spec-Import ([#492](https://github.com/mannewolff/kanban-kit/issues/492))
- chore: Version auf 1.12.1 (push main)
- Navigationspfad Projekt / Board / Spalte im Karten-Detail ([#491](https://github.com/mannewolff/kanban-kit/issues/491))
- Suchfeld in der Kopfzeile: Kartennummer eingeben und Karte öffnen ([#490](https://github.com/mannewolff/kanban-kit/issues/490))
- Kartensuche per Nummer über alle eigenen Projekte ([#489](https://github.com/mannewolff/kanban-kit/issues/489))
- Abhängigkeits-Verweise im Detail-Modal anklickbar machen ([#488](https://github.com/mannewolff/kanban-kit/issues/488))
- .idea/ ins gitignore überführt
- startboard.sh entfernen

## [1.12.0] – 2026-07-29

- Betriebsversion auf 1.11.3 (push main)
- S2077-Fundstellen im CardRepositoryAdapter bewertet und verankert ([#508](https://github.com/mannewolff/kanban-kit/issues/508))
- Board nach erfolgreichem Sortier-Toggle sofort aktualisieren ([#507](https://github.com/mannewolff/kanban-kit/issues/507))
- Ausreißer-Tabelle im Dashboard zur Karte verlinken ([#485](https://github.com/mannewolff/kanban-kit/issues/485))
- Durchsatz-Diagramm ohne Hover lesbar ([#478](https://github.com/mannewolff/kanban-kit/issues/478))
- Ø Lead Time als Hero-Zahl im Dashboard ([#477](https://github.com/mannewolff/kanban-kit/issues/477))
- Verweildauer als lesbare Kacheln statt Balkenchart ([#476](https://github.com/mannewolff/kanban-kit/issues/476))
- Sortier-Toggle im Spaltenkopf ([#505](https://github.com/mannewolff/kanban-kit/issues/505))
- Spalte nach Kartennummer sortieren ([#504](https://github.com/mannewolff/kanban-kit/issues/504))
- Betriebsversion auf 1.11.2 (push main)
- Attachment-Metadaten und Objektspeicher konsistent halten ([#503](https://github.com/mannewolff/kanban-kit/issues/503))
- E-Mail-Versand ueber die Outbox statt innerhalb der Transaktion ([#502](https://github.com/mannewolff/kanban-kit/issues/502))
- Transaktionale Outbox als Fundament fuer Mail und Objektspeicher ([#501](https://github.com/mannewolff/kanban-kit/issues/501))
- Kartennummern und Positionen konkurrenzfest vergeben ([#499](https://github.com/mannewolff/kanban-kit/issues/499))
- Rollen-Invarianten serialisieren ([#498](https://github.com/mannewolff/kanban-kit/issues/498))
- Einmal-Tokens atomar verbrauchen ([#497](https://github.com/mannewolff/kanban-kit/issues/497))
- Unique-Kollisionen als 409 statt 500 ausliefern ([#496](https://github.com/mannewolff/kanban-kit/issues/496))
- JaCoCo-Report nach den ITs erzeugen ([#495](https://github.com/mannewolff/kanban-kit/issues/495))
- Release 1.11.1 (push main)
- Sonar S1192: Parameternamen in JdbcCardLabelRepository als Konstante

## [1.11.0] – 2026-07-28

- Release 1.10.2 (push main)
- Verschachtelte Ternary im Ideen-Pool aufloesen ([#474](https://github.com/mannewolff/kanban-kit/issues/474))
- JdbcCardLabelRepository auf NamedParameterJdbcTemplate umbauen ([#473](https://github.com/mannewolff/kanban-kit/issues/473))
- Review-Nachlese zum Fassaden-Batch ([#472](https://github.com/mannewolff/kanban-kit/issues/472))
- CLI: Kommentare in 'tbx issue get' ausgeben ([#471](https://github.com/mannewolff/kanban-kit/issues/471))
- ArchUnit-Modulgrenzen: Fassaden-Whitelist und config-Regeln ([#470](https://github.com/mannewolff/kanban-kit/issues/470))
- Kommentar-Lesepfad: Board-Scope-Negativfall schaerfen ([#469](https://github.com/mannewolff/kanban-kit/issues/469))
- Startnummer-Endpoints: Web-Verdrahtung per MockMvc pinnen ([#468](https://github.com/mannewolff/kanban-kit/issues/468))
- Ideen-Planungsboard: Leer-Guard fuer Einplanen-Knopf pinnen ([#467](https://github.com/mannewolff/kanban-kit/issues/467))
- PAT-Kommentar-Body: Längenbegrenzung ergänzen ([#466](https://github.com/mannewolff/kanban-kit/issues/466))
- PIT-Gate: config-Paket einbeziehen ([#465](https://github.com/mannewolff/kanban-kit/issues/465))
- SSE-Event-Kette per Integrationstest absichern ([#464](https://github.com/mannewolff/kanban-kit/issues/464))
- Ziel-Board-Dialog: Projekt und Spalte vorbelegen ([#450](https://github.com/mannewolff/kanban-kit/issues/450))
- Ungeprüfte Schreib-Fassaden maschinell absichern
- Anhänge: projekt-basierte Rechteprüfung festnageln ([#462](https://github.com/mannewolff/kanban-kit/issues/462))
- Release 1.10.1 (push main)
- kanbancompat: GET-Endpoint fuer Item-Kommentare ([#448](https://github.com/mannewolff/kanban-kit/issues/448))
- Coverage: ProjectStartNumberControllerTest ergänzt ([#446](https://github.com/mannewolff/kanban-kit/issues/446))
- Sonar S6582: optional chaining in IdeaPlanningBoard, ESLint-Gate ergänzt
- Sonar S7467: ungenutztes catch-e durch Unnamed-Pattern ersetzen ([#444](https://github.com/mannewolff/kanban-kit/issues/444))
- Sonar S2589: tote Bedingungen in BootstrapService entfernen
- Doku: nutzung.md an tatsächlichen Code-Stand nachziehen
- card→project-Restfassade: PermissionChecker.isMember + ProjectService.setNextCardNumber ([#461](https://github.com/mannewolff/kanban-kit/issues/461))
- project→auth-Fassade: AppUserRepository-Zugriff aus project/comment kapseln ([#460](https://github.com/mannewolff/kanban-kit/issues/460))
- board-Modul-Fassade: fremde Zugriffe auf BoardRepository/Board/BoardColumn kapseln ([#459](https://github.com/mannewolff/kanban-kit/issues/459))
- card-Modul-Fassade: fremde Zugriffe auf CardRepository/Card/Label kapseln ([#458](https://github.com/mannewolff/kanban-kit/issues/458))
- Security-Composition-Root aus dem Auth-Modul herausgelöst

## [1.10.0] – 2026-07-27

- Release 1.9.1 (push main)
- Doku: nutzung.md an den Batch anpassen ([#436](https://github.com/mannewolff/kanban-kit/issues/436))
- kanbancompat: Labels je Karte exponieren ([#457](https://github.com/mannewolff/kanban-kit/issues/457))
- Ideen-Pool: Beschriftung und Erfolgs-Toast beim Verschieben ([#435](https://github.com/mannewolff/kanban-kit/issues/435))
- Ideen-Seite: Listen-Ansicht entfernen, Suche in die Planen-Ansicht ([#431](https://github.com/mannewolff/kanban-kit/issues/431))
- Ideenbereich: Karte per Drag von Board zu Board verschieben ([#426](https://github.com/mannewolff/kanban-kit/issues/426))
- Ideenbereich: alle Boards untereinander statt Board-Auswahl ([#425](https://github.com/mannewolff/kanban-kit/issues/425))
- Rechte-Matrix vervollstaendigen und Doppelung aufloesen ([#437](https://github.com/mannewolff/kanban-kit/issues/437))
- Karten-Menü: zwei Verschieben-Einträge statt einer Zielspalten-Liste ([#430](https://github.com/mannewolff/kanban-kit/issues/430))
- Spalten-Plus entfernen, Taste + löst Neu anlegen aus ([#429](https://github.com/mannewolff/kanban-kit/issues/429))
- Transfer-Recht richtungsabhängig: projektintern CARD_MOVE statt OWNER ([#424](https://github.com/mannewolff/kanban-kit/issues/424))
- Rechtliches-Abschnitt in der Administration: Copyright und MIT-Hinweis ([#423](https://github.com/mannewolff/kanban-kit/issues/423))
- MIT-Lizenz im Repository verankern ([#422](https://github.com/mannewolff/kanban-kit/issues/422))
- Bulk-Verschieben überträgt die Sichtreihenfolge statt der Klick-Reihenfolge ([#418](https://github.com/mannewolff/kanban-kit/issues/418))
- issues/ als lokalen Board-Fallback ins .gitignore aufnehmen

## [1.9.0] – 2026-07-27

- Release 1.8.2 (push main)
- Ideen-Speicher führt in den Pool: board-los, Nummer bleibt, Bestand migriert ([#433](https://github.com/mannewolff/kanban-kit/issues/433))
- Release 1.8.1 (push main)
- kanbancompat blendet Ideen aus ([#434](https://github.com/mannewolff/kanban-kit/issues/434))
- Issue-Dateien ins Board überführt und entfernt (#438–#447)
- Ideen-Pool aufsteigend sortieren: älteste zuerst ([#419](https://github.com/mannewolff/kanban-kit/issues/419))
- Checkbox-Kurzschreibweise: / und /x beim Tippen expandieren ([#420](https://github.com/mannewolff/kanban-kit/issues/420))
- Listenansicht: Spaltenreihenfolge und Breite global merken ([#432](https://github.com/mannewolff/kanban-kit/issues/432))
- Versionskennung im Header größer und kontrastreicher ([#421](https://github.com/mannewolff/kanban-kit/issues/421))
- Sonar-Findings + Coverage: vier Issue-Dateien zum Nachziehen (Tracker im Deploy)

## [1.8.0] – 2026-07-24

- Release 1.7.1 (push main)
- SSE-Endpoints: 403 auf Async-Dispatch beheben (ASYNC/ERROR permitten)
- Karte nach projektweiter Nummer auflösen (GET by-number) ([#408](https://github.com/mannewolff/kanban-kit/issues/408))
- Gate-Regression aus #405 beheben: Spotless + Nichtmitglied-Status 404
- Default-Board bei Projektanlage automatisch anlegen ([#406](https://github.com/mannewolff/kanban-kit/issues/406))
- Board-lose Pool-Ideen editierbar (projekt-basierte Rechte/Ops) ([#405](https://github.com/mannewolff/kanban-kit/issues/405))
- Pool-Idee im CardDetailModal öffnen & bearbeiten ([#404](https://github.com/mannewolff/kanban-kit/issues/404))
- Pool-Ideen sofort projektweit nummerieren (Generator + Ingest-Antwort) ([#402](https://github.com/mannewolff/kanban-kit/issues/402))
- Live-Ideen-Pool: SSE-Backend (Event + Registry + Endpoint + Publikation) ([#401](https://github.com/mannewolff/kanban-kit/issues/401))
- Live-Ideen-Pool: EventSource-Hook + IdeasPage-Verdrahtung ([#400](https://github.com/mannewolff/kanban-kit/issues/400))
- release.mjs als convinient script eingeführt

## [1.7.0] – 2026-07-23

- Release 1.6.1 (push main)
- Speichern-Feedback über globale Toasts ([#393](https://github.com/mannewolff/kanban-kit/issues/393))
- Editiermodus-Hinweisleiste über dem Header ([#392](https://github.com/mannewolff/kanban-kit/issues/392))
- Feld „Nächste Kartennummer" im Projekt-Umbenennen-Dialog ([#391](https://github.com/mannewolff/kanban-kit/issues/391))
- Projekt-Startnummer setzen: Owner-Endpoint im card-Modul ([#390](https://github.com/mannewolff/kanban-kit/issues/390))
- Projekt-Startnummer: Floor-basierte Nummernvergabe + Flyway V20 ([#389](https://github.com/mannewolff/kanban-kit/issues/389))
- Sidebar-Akzentrand von 4px auf 8px verbreitern

## [1.6.0] – 2026-07-23

- Release 1.5.2 (push main)
- Deploy-Pfad korrigieren: /root/opt/kanban-kit ([#384](https://github.com/mannewolff/kanban-kit/issues/384))
- Release 1.5.1 (push main)
- Transfer & Abhängigkeiten projektweit: richtungsabhängiger Umzug ([#386](https://github.com/mannewolff/kanban-kit/issues/386))
- Kartennummern projektweit: Generator + Constraint + Migration V19 ([#385](https://github.com/mannewolff/kanban-kit/issues/385))
- Automatisches Deployment via self-hosted Actions-Runner ([#384](https://github.com/mannewolff/kanban-kit/issues/384))
- Toast-Tests: drei 3-s-Auto-Hide-Tests parametrisieren ([#382](https://github.com/mannewolff/kanban-kit/issues/382))

## [1.5.0] – 2026-07-23

- Version 1.4.4 (push main)
- Board-Listenansicht: Sortieren nur bei ausgewählter Einzelspalte ([#381](https://github.com/mannewolff/kanban-kit/issues/381))
- Ideen-Planungsboard: Direktsprung in die Board-Listenansicht ([#380](https://github.com/mannewolff/kanban-kit/issues/380))
- Ideen-Planungsboard: Ziehgriff-Icon an den verschiebbaren Zeilen ([#379](https://github.com/mannewolff/kanban-kit/issues/379))
- Toast-Benachrichtigungen: oben-mittiger Stapel mit Severity-Logik ([#378](https://github.com/mannewolff/kanban-kit/issues/378))
- Ideen-Planungsboard: Backlog-Reihenfolge per Drag sortieren ([#377](https://github.com/mannewolff/kanban-kit/issues/377))
- Ideen-Seite: Umschalter Liste/Planen + gestapeltes Planungs-Board ([#376](https://github.com/mannewolff/kanban-kit/issues/376))
- install.mjs ins gitignore
- Version 1.4.3 (push main)
- BoardListPage: per-Board-Ideen-Zone zurückbauen ([#375](https://github.com/mannewolff/kanban-kit/issues/375))
- Projekt-Ideen-Seite + Nav + API-Client ([#374](https://github.com/mannewolff/kanban-kit/issues/374))
- kanbancompat-Ingest in den Projekt-Ideen-Pool routen ([#373](https://github.com/mannewolff/kanban-kit/issues/373))
- Ideen-Pool: Use-Cases + Endpoints (anlegen/einplanen/zurück/Liste) ([#372](https://github.com/mannewolff/kanban-kit/issues/372))
- Datenmodell: Karte board-optional + project_id (Migration V18) ([#371](https://github.com/mannewolff/kanban-kit/issues/371))
- Version 1.4.2 (push main)
- Self-Invocation von @Transactional-Methoden (S6809) auflösen ([#370](https://github.com/mannewolff/kanban-kit/issues/370))
- Version 1.4.1 (push main)
- Leere close()-Methode im EventSource-Test-Stub kommentieren ([#369](https://github.com/mannewolff/kanban-kit/issues/369))
- Reliability-Gate: 3x S2583 durch korrekte @Nullable-Annotationen beheben ([#368](https://github.com/mannewolff/kanban-kit/issues/368))

## [1.4.0] – 2026-07-21

- Version 1.3.1 (push main)
- Live-Board: EventSource-Hook + Verdrahtung in Board- und Listen-Ansicht ([#343](https://github.com/mannewolff/kanban-kit/issues/343))
- Live-Board: BoardChangedEvent bei allen board-relevanten Card-Mutationen publizieren ([#342](https://github.com/mannewolff/kanban-kit/issues/342))
- Live-Board: SSE-Infrastruktur (Endpoint + Emitter-Registry + Heartbeat + Auth) ([#341](https://github.com/mannewolff/kanban-kit/issues/341))
- Administration: Done-Aufbewahrung anzeigen/ändern + Countdown auf effektiven Wert ([#340](https://github.com/mannewolff/kanban-kit/issues/340))
- Global änderbare Done-Aufbewahrung: Persistenz + Admin-Endpoint + effektiver Wert ([#339](https://github.com/mannewolff/kanban-kit/issues/339))
- „Boards" in der Navigation auf Projekte-Ebene hochziehen ([#338](https://github.com/mannewolff/kanban-kit/issues/338))
- DataTable: Spalten-Ziehgriff sichtbar machen ([#337](https://github.com/mannewolff/kanban-kit/issues/337))
- BoardPage-Tests gegen reloadEpics-Coverage-Flake härten ([#336](https://github.com/mannewolff/kanban-kit/issues/336))
- Sonar java.libraries: Tilde-Pfad durch target/dependency ersetzen ([#335](https://github.com/mannewolff/kanban-kit/issues/335))
- Board-Button "Neues Item" neutral benennen ([#333](https://github.com/mannewolff/kanban-kit/issues/333))

## [1.3.0] – 2026-07-21

- Projektmitglieder-Liste auf DataTable umstellen ([#332](https://github.com/mannewolff/kanban-kit/issues/332))
- Nutzerverwaltung (/admin) auf DataTable umstellen ([#331](https://github.com/mannewolff/kanban-kit/issues/331))
- Wiederverwendbare DataTable-Komponente ([#330](https://github.com/mannewolff/kanban-kit/issues/330))
- Zebra-Zeilenfarben für alle Tabellen global im Theme ([#329](https://github.com/mannewolff/kanban-kit/issues/329))
- Namen-Bleistift in der Nutzerverwaltung an den Editiermodus koppeln ([#328](https://github.com/mannewolff/kanban-kit/issues/328))
- Karten-Anlegen mit vollem Feldsatz verdrahten ([#327](https://github.com/mannewolff/kanban-kit/issues/327))
- Gemeinsame CardFields-Komponente aus CardEditForm extrahieren ([#326](https://github.com/mannewolff/kanban-kit/issues/326))
- Karten-Anlegen: Fälligkeit, Zuständige und Labels atomar im Create-Endpoint ([#325](https://github.com/mannewolff/kanban-kit/issues/325))
- Item-/Epic-Bearbeiten aus dem Editiermodus-Gate lösen ([#324](https://github.com/mannewolff/kanban-kit/issues/324))
- Sonar S7755/S7758: .at()/codePointAt() statt Index/charCodeAt (New Code)
- Frontend-Coverage auf echte 100/100/100/100 + finaler Ratchet ([#323](https://github.com/mannewolff/kanban-kit/issues/323))
- Sonar-Duplikate: useBoardRole-Hook extrahieren + config.ts testen ([#322](https://github.com/mannewolff/kanban-kit/issues/322))
- Sonar-Duplikate: gemeinsame Basis fuer die Auth-Token-Entities ([#321](https://github.com/mannewolff/kanban-kit/issues/321))

## [1.2.0] – 2026-07-20

- Release 1.1.1 (push main)
- Toten Namen 'Stellwerk' aus Produkt und Doku entfernen
- Token-Dialog: Select-Labels shrinken lassen (Fix zu #319)
- API-Tokens: Dogfooding-Doku auf UI-Weg umstellen ([#320](https://github.com/mannewolff/kanban-kit/issues/320))
- API-Tokens: Erzeugen/Listen/Widerrufen auf der Administration-Seite ([#319](https://github.com/mannewolff/kanban-kit/issues/319))
- API-Tokens: Frontend-API-Wrapper ([#318](https://github.com/mannewolff/kanban-kit/issues/318))

## [1.1.0] – 2026-07-20

- Release 1.0.2 (push main)
- Doku-Inhalt nachziehen: Ideen-Speicher + Editiermodus ([#316](https://github.com/mannewolff/kanban-kit/issues/316))
- "Dokumentation"-Eintrag im Administrations-Bereich, oeffnet /docs/ ([#315](https://github.com/mannewolff/kanban-kit/issues/315))
- Doku-Auslieferung unter /docs/ (VitePress in die App bündeln) ([#314](https://github.com/mannewolff/kanban-kit/issues/314))
- Release 1.0.1 (push main)
- Sonar-Findings beheben: MarkdownInput-Props Readonly + Ternary aufloesen (#250, #312)

## [1.0.0] – 2026-07-20

- Release 0.8.2 (push main)
- Sonar-Sync: Severity-Filter + NUL-Bytes bereinigen + Fehlerausgabe ([#310](https://github.com/mannewolff/kanban-kit/issues/310))
- ESLint-Leitplanken: testing-library/recommended + no-deprecated ([#309](https://github.com/mannewolff/kanban-kit/issues/309))
- TaskMarkdown-Props als Readonly markieren ([#250](https://github.com/mannewolff/kanban-kit/issues/250))
- Ideen-Speicher: Zwei-Zonen-Listenansicht mit Hochziehen und Idee-anlegen ([#247](https://github.com/mannewolff/kanban-kit/issues/247))
- Ideen-Speicher: Frontend-API + Board-Unsichtbarkeit + Karten-Aktion ([#246](https://github.com/mannewolff/kanban-kit/issues/246))
- Ideen-Speicher: Service-Logik + Endpoints + kanbancompat-Ingest ([#245](https://github.com/mannewolff/kanban-kit/issues/245))
- Ideen-Speicher: Datenmodell + Migration V16 ([#244](https://github.com/mannewolff/kanban-kit/issues/244))
- docs-site: statischen VitePress-Build reparieren (srcDir außerhalb Root)
- Editiermodus-Gating der Bleistifte auf den Projekt-Seiten ([#243](https://github.com/mannewolff/kanban-kit/issues/243))
- Editiermodus-Gating der Bleistifte auf den Board-Seiten ([#242](https://github.com/mannewolff/kanban-kit/issues/242))
- Administration-Eintrag unten in der Sidebar ([#241](https://github.com/mannewolff/kanban-kit/issues/241))
- AdministrationPage mit Editiermodus-Schalter ([#240](https://github.com/mannewolff/kanban-kit/issues/240))
- Editiermodus-Context einführen ([#239](https://github.com/mannewolff/kanban-kit/issues/239))

## [0.8.0] – 2026-07-17

- Coverage-Schwellen in vite.config.ts final anheben ([#237](https://github.com/mannewolff/kanban-kit/issues/237))
- Restliche Fehlerpfade in bestehenden Seiten-Tests bündeln ([#236](https://github.com/mannewolff/kanban-kit/issues/236))
- ProjectMembersPage.tsx Coverage-Lücken schließen ([#235](https://github.com/mannewolff/kanban-kit/issues/235))
- BoardListPage.tsx Coverage-Lücken schließen ([#234](https://github.com/mannewolff/kanban-kit/issues/234))
- BoardPage.tsx Coverage-Lücken schließen ([#233](https://github.com/mannewolff/kanban-kit/issues/233))
- CardDetailModal.tsx Coverage-Lücken schließen ([#232](https://github.com/mannewolff/kanban-kit/issues/232))
- BoardView.tsx Coverage-Lücken schließen ([#231](https://github.com/mannewolff/kanban-kit/issues/231))
- AppShell.tsx Coverage-Lücken schließen ([#230](https://github.com/mannewolff/kanban-kit/issues/230))
- AuthContext.tsx direkt testen ([#229](https://github.com/mannewolff/kanban-kit/issues/229))
- Vier leere Auth-Flow-Seiten testen ([#228](https://github.com/mannewolff/kanban-kit/issues/228))
- CardDetailModal.tsx: erneut aufgetretene Sonar-Findings nach #214 bündeln ([#222](https://github.com/mannewolff/kanban-kit/issues/222))
- NewCardModal.tsx: SelectProps/InputLabelProps auf slotProps migrieren ([#224](https://github.com/mannewolff/kanban-kit/issues/224))
- BoardView.tsx: SelectProps/InputLabelProps auf slotProps migrieren ([#221](https://github.com/mannewolff/kanban-kit/issues/221))
- DashboardPage.tsx: Props als Readonly markieren ([#227](https://github.com/mannewolff/kanban-kit/issues/227))
- SnackbarProvider.tsx: Props als Readonly markieren ([#226](https://github.com/mannewolff/kanban-kit/issues/226))
- PasswordField.tsx: Props als Readonly markieren ([#225](https://github.com/mannewolff/kanban-kit/issues/225))
- LabelManagerDialog.tsx: Props als Readonly markieren ([#223](https://github.com/mannewolff/kanban-kit/issues/223))
- AuthCard.tsx: Props als Readonly markieren ([#220](https://github.com/mannewolff/kanban-kit/issues/220))
- AppShell.tsx: primaryTypographyProps auf slotProps migrieren ([#219](https://github.com/mannewolff/kanban-kit/issues/219))
- AuthContext.tsx: Props als Readonly markieren ([#218](https://github.com/mannewolff/kanban-kit/issues/218))
- SonarQube-Sync: PROJECTS_PAT statt GITHUB_TOKEN fuer GitHub-Projects-v2-Zugriff
- Kopierte Karte immer nach Backlog statt in die Ursprungsspalte ([#207](https://github.com/mannewolff/kanban-kit/issues/207))
- Release-Tag-Handling: annotated Tags auf den Release-Commit ([#206](https://github.com/mannewolff/kanban-kit/issues/206))
- SonarCloud-Trigger von production auf main umstellen
- Frontend-Coverage-Philosophie in CLAUDE-react.md verankern ([#217](https://github.com/mannewolff/kanban-kit/issues/217))
- Frontend-API-Schicht direkt testen statt ausschließen ([#216](https://github.com/mannewolff/kanban-kit/issues/216))
- sonar.coverage.exclusions ergänzen: Sonar-Scope an lokale Gates angleichen ([#215](https://github.com/mannewolff/kanban-kit/issues/215))
- CardDetailModal.tsx: alle Sonar-Findings bündeln ([#214](https://github.com/mannewolff/kanban-kit/issues/214))
- SonarCloud-Sync: auf Compute-Engine-Task warten ([#213](https://github.com/mannewolff/kanban-kit/issues/213))
- Restliche Sonar-Code-Smells abräumen ([#212](https://github.com/mannewolff/kanban-kit/issues/212))
- markdownTasks.ts: Regex-Backtracking + Template-Literals + exec ([#210](https://github.com/mannewolff/kanban-kit/issues/210))
- BoardView.tsx: Komplexitäts-Smells reduzieren ([#211](https://github.com/mannewolff/kanban-kit/issues/211))
- Component-Props als Readonly markieren ([#209](https://github.com/mannewolff/kanban-kit/issues/209))
- MUI inputProps-Deprecation auf slotProps migrieren ([#208](https://github.com/mannewolff/kanban-kit/issues/208))
- SonarCloud: Analyse immer als main-Branch melden (Free-Plan-Fix)

## [0.7.0] – 2026-07-15

- Archivierte Karten wiederherstellen: Restore in Listenansicht und Detail-Modal ([#204](https://github.com/mannewolff/kanban-kit/issues/204))
- Bulk-Aktion 'In den Papierkorb': BulkActionBar + Anbindung mit Bestätigung ([#203](https://github.com/mannewolff/kanban-kit/issues/203))
- Bulk-Löschen mehrerer Karten in den Papierkorb: POST /api/cards/bulk-delete ([#202](https://github.com/mannewolff/kanban-kit/issues/202))
- Breadcrumb auf restliche Seiten ausrollen: Mitglieder, Liste, Epics, Dashboard ([#201](https://github.com/mannewolff/kanban-kit/issues/201))
- Wiederverwendbare Breadcrumb-Komponente: vollständiger Pfad, nur letztes Segment fett ([#200](https://github.com/mannewolff/kanban-kit/issues/200))
- Auto-Routing: bei manueller Projektauswahl mit einem Board durchrouten ([#199](https://github.com/mannewolff/kanban-kit/issues/199))
- Bulk-Aktionen anbinden: API, Bulk-Transfer-Dialog und Archiv-Bestätigung ([#198](https://github.com/mannewolff/kanban-kit/issues/198))
- Karten-Auswahlmodus im Board mit Mehrfachauswahl und BulkActionBar-Gerüst ([#197](https://github.com/mannewolff/kanban-kit/issues/197))
- Bulk-Verschieben mehrerer Karten auf ein anderes Board: POST /api/cards/bulk-transfer ([#196](https://github.com/mannewolff/kanban-kit/issues/196))
- Bulk-Archivieren mehrerer Karten: POST /api/cards/bulk-archive ([#195](https://github.com/mannewolff/kanban-kit/issues/195))
- Release-Changelog-Tooling: gen-changelog.mjs, CHANGELOG.md, Git-Tags ([#194](https://github.com/mannewolff/kanban-kit/issues/194))

## [0.6.0] – 2026-07-15

- Marken-Assets und Deployment-Spec einchecken
- CI-Frontend grün: localStorage zwischen Tests zurücksetzen ([#192](https://github.com/mannewolff/kanban-kit/issues/192))
- Einladung: Mail-Fehler sprengt die Einladung nicht mehr als 500 ([#191](https://github.com/mannewolff/kanban-kit/issues/191))
- Anzeigename ändern: Projekt-Owner/Admin in der Mitgliederliste ([#190](https://github.com/mannewolff/kanban-kit/issues/190))
- Anzeigename ändern: Plattform-Admin in der Nutzerverwaltung ([#189](https://github.com/mannewolff/kanban-kit/issues/189))
- Anzeigename ändern: Self-Service + Fundament withDisplayName ([#188](https://github.com/mannewolff/kanban-kit/issues/188))
- Doku: Benutzer- & Betriebsdoku auf Funktionsstand nachziehen
- E-Mail-Texte: Betreffe auf kanban-kit + Einladungs-Weg erklären ([#187](https://github.com/mannewolff/kanban-kit/issues/187))
- Login: konkrete Fehlermeldung statt pauschalem E-Mail-Hinweis ([#186](https://github.com/mannewolff/kanban-kit/issues/186))
- Task-Checkboxen mit Leerzeichen-Varianten robust rendern ([#185](https://github.com/mannewolff/kanban-kit/issues/185))
- Neues Springer-Icon für Favicon und Header
- Papierkorb: Karten-Löschung soft machen und selbst wiederherstellen ([#179](https://github.com/mannewolff/kanban-kit/issues/179))
- Admin: Nutzerkonten sperren/entsperren (deaktivieren) ([#178](https://github.com/mannewolff/kanban-kit/issues/178))
- Karten-Aktivitätsverlauf: wer hat wann was geändert ([#177](https://github.com/mannewolff/kanban-kit/issues/177))
- Labels/Tags an Karten vergeben und danach filtern ([#176](https://github.com/mannewolff/kanban-kit/issues/176))
- Fälligkeitsdatum an Karten setzen und überfällige hervorheben ([#175](https://github.com/mannewolff/kanban-kit/issues/175))
- Karten-Zuweisung: ein oder mehrere Assignees je Karte ([#174](https://github.com/mannewolff/kanban-kit/issues/174))
- Spalten-Zykluszeit: Board-Dashboard-Seite mit KPI-Charts ([#173](https://github.com/mannewolff/kanban-kit/issues/173))
- Spalten-Zykluszeit: KPI-Aggregation + Dashboard-Endpoint ([#172](https://github.com/mannewolff/kanban-kit/issues/172))
- Spalten-Zykluszeit: Transition-Hooks in CardService ([#171](https://github.com/mannewolff/kanban-kit/issues/171))
- Spalten-Zykluszeit: Persistenz-Fundament ([#170](https://github.com/mannewolff/kanban-kit/issues/170))
