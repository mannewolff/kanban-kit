# Sicherungs-Container (Issue #829, Plan #825).
#
# Die Sicherung laeuft ausserhalb der Anwendung (E1): Sie muss funktionieren, wenn die Anwendung
# nicht startet — genau dann braucht man sie —, und eine Sicherung auf einen Zeitpunkt braucht den
# Datenbankserver auf Protokollebene, nicht den Zugriff ueber JPA.
#
# Alle Versionen sind fest getaggt, nirgends `latest`. Eine Sicherung, deren Werkzeuge sich unter
# der Hand aendern, ist keine: `age` schreibt das Format, aus dem spaeter zurueckgeholt werden muss.
# Die drei ARG-Zeilen unten sind der einzige Ort, an dem eine Version angehoben wird.
#
# Warum die Basis `postgres:16` ist: Der Sicherungsclient muss zur Hauptversion des Servers aus
# docker-compose.yml passen — `pg_basebackup` einer anderen Hauptversion kann den Datenbestand
# nicht lesen. Beides zusammen zu heben, ist damit eine einzige, sichtbare Entscheidung.
#
# Der Anhang-Spiegel lief bis Issue #1228 ueber `mc`, kopiert aus dem MinIO-Abbild des Stacks.
# Beides ist entfallen: Das Abbild auf quay.io ist anonym nicht mehr beziehbar — dieser Bau lief
# damit gar nicht mehr durch —, und mit dem Wechsel des Objektspeichers (Issue #1226) gibt es auch
# kein MinIO mehr, zu dem der Client passen muesste. An seine Stelle tritt `rclone`, das ohnehin
# schon hier liegt und den Weg ausser Haus faehrt: `mc mirror` ohne --remove und `rclone copy`
# haben dieselbe Semantik, der Spiegel loescht weiterhin nie (E5 aus Plan #825). Damit faellt eine
# Bezugsquelle und ein Werkzeug weg.

ARG AGE_VERSION=1.3.2
ARG RCLONE_VERSION=1.76.0
# Mindestfassung von golang.org/x/net im Bau von rclone (Issue #2461): rclone 1.76.0 verlangt
# 0.62.0, und auch die neueste Fassung 1.76.1 traegt keine neuere — erst 0.64.0 schliesst
# CVE-2026-97044 und CVE-2026-97047. Gibt es eine rclone-Fassung, die selbst mindestens diese
# Fassung verlangt, hebt man RCLONE_VERSION und kann die Zeile wieder streichen.
ARG XNET_VERSION=0.64.0

# Die Werkzeugstufe baut age und rclone selbst aus den Quellen, statt die Release-Binaerdateien zu
# laden (Issue #1875): Deren Go-Standardbibliothek traegt Luecken (zuletzt CVE-2026-97044, -97047,
# -97048, -97049 und -97053, behoben in Go 1.27.5, Issue #2461), und die Projekte liefern keine neu
# gebaute Fassung nach. Gebaut wird genau die festgehaltene Fassung des Moduls — gleicher Quelltext,
# gleiches Verschluesselungsformat, nur das Go darunter ist neuer. Den Inhalt jedes geladenen Moduls
# haelt die Pruefsummen-Datenbank von Go (GOSUMDB) fest; GOTOOLCHAIN=local verhindert, dass `go`
# still eine andere Toolchain nachlaedt. Wer eine Go-Luecke schliesst, hebt das Abbild dieser Stufe;
# wer ein Werkzeug hebt, die ARG-Zeilen oben.
FROM golang:1.27.5-bookworm@sha256:d4287285014a0f2664e06158c254c19ac707abbdc2120e66cf6a5b6b6d29ed8f AS werkzeuge
ARG AGE_VERSION
ARG RCLONE_VERSION
ARG XNET_VERSION
# Statisch gebaut: Die Laufzeitstufe ist ein anderes Debian, und die Werkzeuge brauchen kein cgo.
# rclone bekommt seine Fassung wie im eigenen Release-Bau (Makefile) per Linker, sonst meldet es
# `-DEV`.
ENV CGO_ENABLED=0 GOTOOLCHAIN=local GOFLAGS=-trimpath
RUN go install -ldflags="-s -w" \
        "filippo.io/age/cmd/age@v${AGE_VERSION}" "filippo.io/age/cmd/age-keygen@v${AGE_VERSION}" \
    && install -m 0755 /go/bin/age /go/bin/age-keygen /usr/local/bin/
# rclone entsteht in einem Huellmodul statt per `go install …@v…`: Nur so laesst sich eine
# Abhaengigkeit ueber die Fassung heben, die rclone selbst verlangt. Der Quelltext von rclone bleibt
# die festgehaltene Fassung; `go get` waehlt fuer golang.org/x/net mindestens XNET_VERSION und zieht
# nur nach, was diese Fassung ihrerseits verlangt.
WORKDIR /bau/rclone
RUN go mod init bau.local/rclone \
    && go get "github.com/rclone/rclone@v${RCLONE_VERSION}" "golang.org/x/net@v${XNET_VERSION}" \
    && go build -ldflags="-s -w -X github.com/rclone/rclone/fs.Version=v${RCLONE_VERSION}" \
        -o /usr/local/bin/rclone github.com/rclone/rclone

FROM postgres:16.16-bookworm@sha256:cd0e9518bda5f2ea667ff84d22795d089720c883f288e215d97ce57437e8ef37

# `cron` faehrt den Takt der Basissicherung aus MANBAN_BACKUP_BASE_CRON; `util-linux` bringt
# `flock` mit, das zwei gleichzeitige Laeufe derselben Art verhindert.
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates cron util-linux \
    && rm -rf /var/lib/apt/lists/*

COPY --from=werkzeuge /usr/local/bin/age /usr/local/bin/age
COPY --from=werkzeuge /usr/local/bin/age-keygen /usr/local/bin/age-keygen
COPY --from=werkzeuge /usr/local/bin/rclone /usr/local/bin/rclone
# Alle drei Skripte in dasselbe Verzeichnis: restore.sh und retention.sh laden backup.sh von dort
# nach (gemeinsame Begriffe — Pfade, Protokollzeile, Ziel ausser Haus).
#
# `age-keygen` liegt im Abbild, `age --decrypt` ist damit technisch moeglich — aber es gibt keinen
# privaten Schluessel, mit dem es etwas zu entschluesseln gaebe (E3, AK8). Erst restore.sh
# --quelle aussenhaus bekommt einen hereingereicht, fuer genau diesen einen Aufruf.
COPY backup.sh restore.sh retention.sh /usr/local/bin/
RUN chmod 0755 /usr/local/bin/backup.sh /usr/local/bin/restore.sh /usr/local/bin/retention.sh \
    && mkdir -p /wal-archiv /sicherungen /wiederherstellung/pgdata

# Das Verzeichnis `backup/` selbst haengt read-only unter /etc/manban-backup (siehe
# docker-compose.backup.yml). Dort sucht rclone seine Konfiguration: So gibt es keinen
# Einzeldatei-Mount, der bei fehlender Datei stillschweigend zu einem Verzeichnis wird.
# Das Remote `speicher` — der Objektspeicher — steht bewusst NICHT in dieser Datei, sondern kommt
# als RCLONE_CONFIG_SPEICHER_*-Umgebung aus docker-compose.backup.yml: Die eingehaengte Datei
# gehoert dem Betreiber und beschreibt sein Ziel ausser Haus.
ENV RCLONE_CONFIG=/etc/manban-backup/rclone.conf

ENTRYPOINT ["/usr/local/bin/backup.sh"]
CMD ["dienst"]
