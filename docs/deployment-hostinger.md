# Produktions-Deployment (Hostinger, hinter Traefik)

Diese Anleitung beschreibt den öffentlichen Betrieb von kanban-kit unter
**`https://kanban.mwolff.org`** auf dem Hostinger-Server. Für den **lokalen** Betrieb
(eigener Caddy, self-signed TLS) siehe [Betrieb & Installation](betrieb.md) — dort stehen
auch die gemeinsamen Konzepte (Umgebungsvariablen, erster Admin, Anmeldecode und Mails).

## Überblick

Auf dem Server läuft bereits **Traefik** (Reverse-Proxy + Let's Encrypt) auf Port 80/443.
kanban-kit wird deshalb **hinter dieses Traefik** gehängt statt seinen eigenen Caddy zu nutzen:

- `manban-api` hängt am externen Docker-Netz **`web`** und wird über Traefik-Labels
  veröffentlicht (TLS über den certresolver **`mytlschallenge`**).
- Der lokale **Caddy**-Container startet in Produktion **nicht** (Compose-Profil `local-tls`).
- **Postgres** und der **Objektspeicher** bleiben rein intern (keine Host-Ports, nur das interne Netz).

Aktiviert wird das über das Overlay `docker-compose.prod.yml` zusätzlich zur Basis
`docker-compose.yml`:

```bash
docker compose -f docker-compose.yml -f docker-compose.bau.yml -f docker-compose.prod.yml up -d --build
```

## Erstinbetriebnahme (auf dem Server)

1. **Traefik/Netz prüfen.** Auf dem Server (`srv1014330.hstgr.cloud`) sicherstellen, dass
   Traefik läuft und das externe Netz `web` existiert:
   ```bash
   docker ps                     # Traefik auf 80/443?
   docker network ls | grep web  # sonst: docker network create web
   ```
   Der certresolver heißt `mytlschallenge`, die Entrypoints `web,websecure` — diese Werte
   stehen bereits im Overlay. Nur bei Abweichung die Labels in `docker-compose.prod.yml`
   anpassen.

2. **DNS prüfen.** Der A-Record ist bei Strato vorbereitet:
   ```bash
   dig kanban.mwolff.org +short  # -> 72.60.131.171
   ```

3. **Code holen.** Repo (Branch `production`) nach `/root/opt/kanban-kit` klonen (bzw. `git pull`):
   ```bash
   git clone -b production https://github.com/mannewolff/kanban-kit.git /root/opt/kanban-kit
   cd /root/opt/kanban-kit
   ```

4. **`.env` anlegen** (aus `.env.example`) und die echten Prod-Werte setzen:
   ```bash
   cp .env.example .env
   ```
   Mindestens:
   - `MANBAN_BASE_URL=https://kanban.mwolff.org`
   - `MANBAN_SESSION_SECRET=$(openssl rand -hex 32)` — **ohne diesen Wert bricht der
     Start absichtlich ab** (fail-fast), und zwar an zwei Stellen: Der Compose-Aufruf scheitert am
     `:?` in `docker-compose.prod.yml`, und seit Issue #890 verweigert **auch die Anwendung selbst**
     den Start, wenn sie mit dem mitgelieferten Standardschlüssel signieren würde. Der Abbruch hängt
     also nicht mehr daran, dass das Produktions-Overlay verwendet wird.
     `-hex` liefert nur `0-9a-f`, also kein `$`-Escaping nötig.
   - `MANBAN_COOKIE_SECURE=true`
   - `POSTGRES_PASSWORD`, `OBJEKTSPEICHER_ROOT_USER`, `OBJEKTSPEICHER_ROOT_PASSWORD` — starke Werte.
     **Auch der Benutzer:** `OBJEKTSPEICHER_ROOT_USER` darf nicht `manban` sein und nicht der
     Platzhalter `change-me-benutzer` aus der Vorlage bleiben — beide lehnt die Anwendung beim Start
     als öffentlich bekannten Standard ab, und sie kommt dann nicht hoch (Issue #1243).
   - Mail (Strato): `MANBAN_MAIL_ENABLED=true`, `MANBAN_SMTP_*`, `MANBAN_MAIL_FROM=info@mwolff.org`,
     echtes SMTP-Passwort. Ohne echten Mailversand können sich Nutzer nicht selbst anmelden
     (ohne Entwicklungsbetrieb kommt dann gar kein Anmeldecode an).
   - `MANBAN_BOOTSTRAP_ADMIN_TOKEN=<Zufallswert>` — für den ersten Admin.

   > **⚠️ Sonderzeichen in Secrets (`$`).** Docker Compose interpoliert `$` in `.env`-Werten.
   > Enthält ein Wert ein `$` (typisch: ein vorgegebenes SMTP-Passwort), muss **jedes `$` als `$$`**
   > geschrieben werden — sonst wird der Wert stillschweigend verstümmelt und z. B. die SMTP-Auth
   > schlägt fehl. Symptom beim Start: `WARN The "…" variable is not set. Defaulting to a blank string.`
   > Beispiel: Passwort `ab$cd` → `ab$$cd`. Für **selbst erzeugte** Tokens `$`-freie Erzeugung
   > bevorzugen (`openssl rand -hex 32`), dann entfällt das Escaping.
   > **Kontrolle** — das Kommando darf nichts ausgeben:
   > ```bash
   > docker compose -f docker-compose.yml -f docker-compose.prod.yml config -q
   > ```
   > Jede Zeile ist ein Fund: `… is not set` meldet einen Wert, den Compose als Variable liest
   > (etwa ein nicht verdoppeltes `# Produktions-Deployment (Hostinger, hinter Traefik)

Diese Anleitung beschreibt den öffentlichen Betrieb von kanban-kit unter
**`https://kanban.mwolff.org`** auf dem Hostinger-Server. Für den **lokalen** Betrieb
(eigener Caddy, self-signed TLS) siehe [Betrieb & Installation](betrieb.md) — dort stehen
auch die gemeinsamen Konzepte (Umgebungsvariablen, erster Admin, Anmeldecode und Mails).

## Überblick

Auf dem Server läuft bereits **Traefik** (Reverse-Proxy + Let's Encrypt) auf Port 80/443.
kanban-kit wird deshalb **hinter dieses Traefik** gehängt statt seinen eigenen Caddy zu nutzen:

- `manban-api` hängt am externen Docker-Netz **`web`** und wird über Traefik-Labels
  veröffentlicht (TLS über den certresolver **`mytlschallenge`**).
- Der lokale **Caddy**-Container startet in Produktion **nicht** (Compose-Profil `local-tls`).
- **Postgres** und der **Objektspeicher** bleiben rein intern (keine Host-Ports, nur das interne Netz).

Aktiviert wird das über das Overlay `docker-compose.prod.yml` zusätzlich zur Basis
`docker-compose.yml`:

```bash
docker compose -f docker-compose.yml -f docker-compose.bau.yml -f docker-compose.prod.yml up -d --build
```

## Erstinbetriebnahme (auf dem Server)

1. **Traefik/Netz prüfen.** Auf dem Server (`srv1014330.hstgr.cloud`) sicherstellen, dass
   Traefik läuft und das externe Netz `web` existiert:
   ```bash
   docker ps                     # Traefik auf 80/443?
   docker network ls | grep web  # sonst: docker network create web
   ```
   Der certresolver heißt `mytlschallenge`, die Entrypoints `web,websecure` — diese Werte
   stehen bereits im Overlay. Nur bei Abweichung die Labels in `docker-compose.prod.yml`
   anpassen.

2. **DNS prüfen.** Der A-Record ist bei Strato vorbereitet:
   ```bash
   dig kanban.mwolff.org +short  # -> 72.60.131.171
   ```

3. **Code holen.** Repo (Branch `production`) nach `/root/opt/kanban-kit` klonen (bzw. `git pull`):
   ```bash
   git clone -b production https://github.com/mannewolff/kanban-kit.git /root/opt/kanban-kit
   cd /root/opt/kanban-kit
   ```

4. **`.env` anlegen** (aus `.env.example`) und die echten Prod-Werte setzen:
   ```bash
   cp .env.example .env
   ```
   Mindestens:
   - `MANBAN_BASE_URL=https://kanban.mwolff.org`
   - `MANBAN_SESSION_SECRET=$(openssl rand -hex 32)` — **ohne diesen Wert bricht der
     Start absichtlich ab** (fail-fast), und zwar an zwei Stellen: Der Compose-Aufruf scheitert am
     `:?` in `docker-compose.prod.yml`, und seit Issue #890 verweigert **auch die Anwendung selbst**
     den Start, wenn sie mit dem mitgelieferten Standardschlüssel signieren würde. Der Abbruch hängt
     also nicht mehr daran, dass das Produktions-Overlay verwendet wird.
     `-hex` liefert nur `0-9a-f`, also kein `$`-Escaping nötig.
   - `MANBAN_COOKIE_SECURE=true`
   - `POSTGRES_PASSWORD`, `OBJEKTSPEICHER_ROOT_USER`, `OBJEKTSPEICHER_ROOT_PASSWORD` — starke Werte.
     **Auch der Benutzer:** `OBJEKTSPEICHER_ROOT_USER` darf nicht `manban` sein und nicht der
     Platzhalter `change-me-benutzer` aus der Vorlage bleiben — beide lehnt die Anwendung beim Start
     als öffentlich bekannten Standard ab, und sie kommt dann nicht hoch (Issue #1243).
   - Mail (Strato): `MANBAN_MAIL_ENABLED=true`, `MANBAN_SMTP_*`, `MANBAN_MAIL_FROM=info@mwolff.org`,
     echtes SMTP-Passwort. Ohne echten Mailversand können sich Nutzer nicht selbst anmelden
     (ohne Entwicklungsbetrieb kommt dann gar kein Anmeldecode an).
   - `MANBAN_BOOTSTRAP_ADMIN_TOKEN=<Zufallswert>` — für den ersten Admin.

   > **⚠️ Sonderzeichen in Secrets (`$`).** Docker Compose interpoliert `$` in `.env`-Werten.
   > Enthält ein Wert ein `$` (typisch: ein vorgegebenes SMTP-Passwort), muss **jedes `$` als `$$`**
   > geschrieben werden — sonst wird der Wert stillschweigend verstümmelt und z. B. die SMTP-Auth
   > schlägt fehl. Symptom beim Start: `WARN The "…" variable is not set. Defaulting to a blank string.`
   > Beispiel: Passwort `ab$cd` → `ab$$cd`. Für **selbst erzeugte** Tokens `$`-freie Erzeugung
   > bevorzugen (`openssl rand -hex 32`), dann entfällt das Escaping.
), `required variable … is missing a value` einen Pflichtwert,
   > der in der `.env` fehlt. Nur die erste Sorte zu zählen genügt nicht — fehlt ein Pflichtwert,
   > bricht `config` ab, und die Zählung ergibt `0`, auch bei einer leeren `.env`.

5. **Starten:**
   ```bash
   docker compose -f docker-compose.yml -f docker-compose.bau.yml -f docker-compose.prod.yml up -d --build
   docker compose -f docker-compose.yml -f docker-compose.prod.yml ps
   docker compose -f docker-compose.yml -f docker-compose.prod.yml logs -f manban-api
   ```
   Erwartet: `manban-api`, `postgres`, `objektspeicher` laufen (**kein** `caddy`); Flyway-Migrationen
   grün; „Started ManbanApplication".

6. **Ersten Admin einrichten.** Registrieren → mit dem Anmeldecode aus der Mail (Strato) anmelden →
   angemeldet `https://kanban.mwolff.org/admin/bootstrap` mit dem Bootstrap-Token aufrufen.
   Details und der DB-Fallback stehen in [Betrieb & Installation](betrieb.md#den-ersten-admin-einrichten).
   Danach `MANBAN_BOOTSTRAP_ADMIN_TOKEN` in der `.env` leeren und neu erstellen:
   ```bash
   docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --force-recreate manban-api
   ```

## Update-Routine

```bash
cd /root/opt/kanban-kit
git pull
docker compose -f docker-compose.yml -f docker-compose.bau.yml -f docker-compose.prod.yml up -d --build
```

Flyway migriert die Datenbank automatisch beim Boot der `manban-api`. Neue
Umgebungsvariablen zuerst in die `.env` eintragen, dann mit `--force-recreate` neu erstellen
(Container lesen Env nur beim Erstellen).

## Automatisches Deployment

Die Update-Routine oben läuft auf Wunsch automatisch: Ein **Push auf `production`** (Ergebnis von
`merge production` + Merge des Release-PRs) triggert den Workflow
[`.github/workflows/deploy.yml`](../.github/workflows/deploy.yml), der auf einem **self-hosted
Runner** auf dem VPS genau `git reset --hard origin/production` + das Compose-Kommando ausführt.

Der Workflow startet den Stack **mit dem Sicherungs-Overlay** `docker-compose.backup.yml` — dieses
`-f` ist der einzige Schalter der Sicherung, ohne ihn würde jeder Deploy sie stumm abschalten. Die
Sicherung muss auf dem Server daher eingerichtet sein (siehe [`backup.md`](backup.md)). Der erste
Deploy nach dieser Änderung startet die Datenbank einmal neu, falls die WAL-Archivierung gerade
aus ist — der Overlay-`command` ändert die Container-Definition von `postgres`.


Seit Issue #1839 trägt der Workflow einen **letzten Schritt „Auslieferung ans Board melden"**. Er
meldet jeden Auslieferungsversuch an das kanban-kit-Board, damit die Platte „Auslieferung" im
Leitstand echte Daten bekommt (Deployment-Frequenz, Lead Time, Change Failure Rate, Time to
Restore). Drei Eigenheiten, alle Absicht:

- Gemeldet wird **auch ein gescheiterter Lauf**, einschließlich einer roten Bereitschaftsprüfung —
  sonst bliebe die Change Failure Rate bei null, obwohl Läufe scheitern.
- Scheitert die **Meldung selbst** (Board nicht erreichbar, Token abgelaufen), bleibt der Job
  grün: Die Auslieferung ist gelungen, auch wenn das Board nichts davon erfährt.
- Ein **abgebrochener** Lauf meldet nichts und zählt nirgends.

Der Schritt braucht zweierlei auf dem Server: das Repo-Secret `KANBAN_DEPLOY_TOKEN` und das
Melde-Kommando `deployment.mjs` samt Node — beides unten unter *Einmalige Einrichtung*.

Einmalige Einrichtung (Server + GitHub, nicht Teil des Repos):

1. **Runner installieren** auf dem VPS und als Dienst einrichten (`config.sh` gegen dieses Repo,
   dann `svc.sh install` / `svc.sh start`) — Befehle/Token unter *Settings → Actions → Runners →
   New self-hosted runner*.
2. **Docker-Rechte:** der Runner-User muss Docker fahren und in `/root/opt/kanban-kit` fetchen/resetten
   dürfen.
3. **Sicherheit (Pflicht bei öffentlichem Repo):** Der Workflow triggert **ausschließlich** auf
   `push` nach `production`, **nie** auf `pull_request` — so kann kein Fork-Code auf dem VPS laufen.
   Zusätzlich unter *Settings → Actions* Fork-Runs auf **Approval** stellen.
4. **Repo-Secret `KANBAN_DEPLOY_TOKEN`** unter *Settings → Secrets and variables → Actions*
   anlegen. Wert ist ein **board-gebundenes** Zugriffstoken des kanban-kit-Boards: in der
   Anwendung unter *Administration → API-Tokens* erzeugen und dabei **Projekt und Board** setzen —
   eine Meldung über ein ungebundenes Token weist die Schnittstelle mit `409` ab. Der Klartext
   erscheint genau einmal. Die Board-Adresse steht fest im Workflow (`KANBAN_URL`) und braucht kein
   Secret.
5. **Melde-Kommando ablegen:** `deployment.mjs` des Kits nach `/root/opt/kanban-kit/` holen und
   **Node ab 18** auf dem Host bereitstellen. Das ist *keine* Installation des Kits — eine einzelne
   Datei ohne Abhängigkeiten, die nur Node-Bordmittel und `git` benutzt:

   ```bash
   cd /root/opt/kanban-kit
   curl -o deployment.mjs https://docs.mwolff.org/deployment.mjs
   apt update && apt install -y nodejs     # Ubuntu 24.04 liefert Node 18
   node deployment.mjs --version           # Gegenprobe
   ```

   Die Datei liegt bewusst **neben** dem Arbeitsverzeichnis und nicht im Repo: Der Workflow
   arbeitet ohne `actions/checkout`, und `git reset --hard` würde eine versionierte Kopie ohnehin
   nicht herbeischaffen, weil `.claude/` unversioniert ist. Sie überlebt jeden Deploy, weil
   `reset --hard` unversionierte Dateien nicht anfasst.

Hintergrund und die verworfene Alternative (Checkout-Variante) stehen in
`deployment-spec.md` im Repo-Wurzelverzeichnis.

## GitHub-Actions-Secrets

Diese Secrets liegen unter *Settings → Secrets and variables → Actions* des Repositories. Die
Tabelle muss jedes Secret nennen, das ein Workflow unter `.github/workflows/` anspricht — ein Test
(`BetriebsdateienTest`) liest die Workflows und schlägt fehl, sobald eine Zeile fehlt. Nicht
dazu gehört `GITHUB_TOKEN`: Den stellt GitHub je Lauf selbst, er wird nie angelegt oder erneuert.

| Name | Wofür (Workflow, Schritt) | Woher der Wert kommt | Erneuern |
|---|---|---|---|
| `KANBAN_DEPLOY_TOKEN` | `deploy.yml`, letzter Schritt „Auslieferung ans Board melden“ | Board-gebundenes Zugriffstoken des kanban-kit-Boards, siehe *Einmalige Einrichtung*, Punkt 4 oben | Neues board-gebundenes Token erzeugen, Secret überschreiben, altes Token widerrufen |
| `KANBAN_KIT_TOKEN` | Als `TBX_TOKEN` in `ci.yml`, Schritte „Liegezeit und Karten (Abdeckung)“ des Jobs `backend` und „Liegezeit und Karten (Mutation)“ des Jobs `mutation`, und in `pruefung.yml`, Schritt „Liegezeit und Karten“ des Jobs `board`. Die Jobs mit den Prüfungen bekommen es in keinem der beiden Workflows, denn sie starten fremden Build- und Testcode. Legt Karten für Abdeckungslücken und Mutations-Überlebende an und prüft ihre Liegezeit. Nur diese Läufe bekommen es: Push auf `main`, Push auf den Prüfzweig und der Release-PR `main` → `production` aus diesem Repository; jeder andere Pull Request läuft ohne | Zugang der Art „Prüfung im Build-Dienst“, gebunden an das Projekt und das Board dieses Repositories: *Administration → API-Tokens*, beim Erzeugen „Nur für die Prüfung im Build-Dienst“ ankreuzen. Was er darf: [Zugang der Prüfung im Build-Dienst](rollen-und-rechte.md#zugang-der-prufung-im-build-dienst) | Neuen Zugang mit derselben Art und Bindung erzeugen, Secret überschreiben, den jüngsten CI-Lauf auf `main` neu starten; ist er grün, den alten Zugang widerrufen |
| `KANBAN_SONAR_TOKEN` | `sonarqube.yml`, Schritt „Neue Findings aufs Sonar-Board synchronisieren“ | Zugriffstoken des kanban-kit-Boards, gebunden an Projekt **und Sonar-Board** (Issue #536): *Administration → API-Tokens* | Wie oben, mit Bindung an das Sonar-Board |
| `SONAR_TOKEN` | `sonarqube.yml`, Schritte „SonarQube-Scan“ und „Neue Findings aufs Sonar-Board synchronisieren“ (liest die Findings) | Analyse-Token von SonarQube Cloud (`sonarcloud.io`): *My Account → Security → Generate Tokens* | Neues Token in SonarQube Cloud erzeugen, Secret überschreiben, altes Token dort widerrufen |

## Verifikation

- `curl -I https://kanban.mwolff.org` → `200` mit gültigem Let's-Encrypt-Zertifikat
  (kein Selbstsigniert-Warnhinweis).
- Registrierung und Anmeldung lösen eine **echte** Mail mit Anmeldecode über Strato aus.
- Das Session-Cookie ist `Secure` + `HttpOnly`.
- Postgres und der Objektspeicher sind von außen **nicht** erreichbar (kein offener Host-Port —
  in `docker compose … config` erscheinen für sie keine `ports:`-Mappings).
- Smoke-Test: Projekt/Board/Karte anlegen, Datei-Anhang hochladen (Objektspeicher), Kommentar.

Server-Interna (Pfade, Traefik-Details des Gesamt-Setups) liegen im privaten Memory-Vault
(`Wissen/Toolbox-Deployment-Hostinger.md`), nicht in diesem öffentlichen Repo.
