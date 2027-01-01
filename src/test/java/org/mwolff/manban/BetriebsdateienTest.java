package org.mwolff.manban;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Hält die ausgelieferten Betriebsdateien an den Zusicherungen fest, die ein Betreiber ihnen
 * entnimmt: Die Umgebungs-Vorlage liefert keinen funktionierenden Sitzungsschlüssel mit (Issue
 * #889), der ausgelieferte Stack fährt kein Abbild, das anonym nicht mehr beziehbar ist (Issue
 * #1226), und das Betriebs-Overlay erzwingt die fünf Werte, die ein Produktivbetrieb selbst setzen
 * muss (Issue #1266).
 *
 * <p>Die Zusagen über veröffentlichte Abbilder, Bau-Overlays, Workflows, das Produktions-Overlay
 * und die Anleitungen des Projektservers stehen in {@code VeroeffentlichungsdateienTest} (Issue
 * #2533). Die Dateien, die jene Klasse liest, fehlen in einer Kopie für eine Firma; diese Klasse
 * liest keine davon und bleibt dort.
 *
 * <p>Der Schalter {@code MANBAN_DEV_MODE} steht im Overlay bewusst als fester Wert und <b>nicht</b>
 * als {@code ${…}}-Interpolation: Ein Wert aus der {@code .env} wäre dieselbe Lücke mit einem
 * Zwischenschritt — wer {@code MANBAN_DEV_MODE=true} für den lokalen Betrieb in seine {@code .env}
 * schreibt, nähme ihn in den Produktionslauf mit.
 *
 * <p>Geprüft wird der Dateitext selbst, nicht die zusammengeführte Compose-Konfiguration: Der Test
 * soll ohne laufenden Docker-Daemon greifen. Ablage im Wurzelpaket neben {@link
 * RightsDocumentationTest} aus demselben Grund wie dort — geprüft werden ausgelieferte
 * Repository-Dateien, keine Fachlogik eines Moduls.
 */
class BetriebsdateienTest {

  /** Betriebs-Overlay für einen Produktivbetrieb auf fremder Hardware (Issue #1266). */
  private static final Path BETRIEBS_OVERLAY = Path.of("docker-compose.betrieb.yml");

  /** Vorlage, die ein Betreiber nach {@code .env} kopiert. */
  private static final Path UMGEBUNGS_VORLAGE = Path.of(".env.example");

  /** Lokaler Basis-Stack. */
  private static final Path BASIS_STACK = Path.of("docker-compose.yml");

  /** Rückweg-Overlay mit dem alten Speicherdienst (Plan #1222, E13). */
  private static final Path ALTSPEICHER_OVERLAY = Path.of("docker-compose.altspeicher.yml");

  /** Umzugs-Overlay des einmaligen Speicherwechsels (Issue #1230). */
  private static final Path UMZUG_OVERLAY = Path.of("docker-compose.umzug.yml");

  /** Die Anwendungskonfiguration, die die Speicher-Variablen ausliest. */
  private static final Path ANWENDUNGS_KONFIGURATION =
      Path.of("src/main/resources/application.yml");

  /** Abbild, das anonym nicht mehr beziehbar ist (Plan #1222, geprüft am 2026-09-26). */
  private static final String NICHT_BEZIEHBARES_ABBILD = "quay.io/minio/minio";

  /** Präfix der abgelösten Speicher-Variablen (Plan #1222, E6). */
  private static final String ALTES_VARIABLEN_PRAEFIX = "MANBAN_MINIO_";

  /** Standardwert des lokalen Stacks — in der Vorlage wäre er ein gesetzter Schlüssel. */
  private static final String UNSICHERER_STANDARDWERT = "dev-only-insecure-secret-change-me";

  /**
   * Der Benutzername, den {@code ObjectStorageStartupCheck} als öffentlich bekannten Standard
   * ablehnt (Issue #1227). Stand er in der Vorlage, bekam ein Betreiber, der sie kopiert oder der
   * seine bisherigen {@code MINIO_ROOT_*}-Werte behält, einen Start, der abbricht — so ist es in
   * Produktion passiert (Issue #1243).
   */
  private static final String ABGELEHNTER_SPEICHER_BENUTZER = "manban";

  /** Platzhalter, mit dem die Vorlage den Speicher-Benutzer führt (Issue #1243). */
  private static final String VORLAGE_SPEICHER_BENUTZER = "change-me-benutzer";

  /** Platzhalter, mit dem die Vorlage das Speicher-Geheimnis führt. */
  private static final String VORLAGE_SPEICHER_GEHEIMNIS = "change-me-objektspeicher";

  /**
   * Das Datenbankkennwort, das {@code DatabasePasswordStartupCheck} als öffentlich bekannten
   * Vorgabewert ablehnt (Issue #1266) — er steht in {@code application.yml} und als {@code
   * :-manban}-Vorgabe in {@code docker-compose.yml}.
   */
  private static final String ABGELEHNTES_DB_KENNWORT = "manban";

  /** Platzhalter, mit dem die Vorlage das Datenbankkennwort führt (Issue #1266). */
  private static final String VORLAGE_DB_KENNWORT = "change-me";

  /**
   * Die fünf Werte, die ein Produktivbetrieb selbst setzen muss (Issue #1266, fachliche Quelle
   * #675). Das Betriebs-Overlay erzwingt jeden davon mit {@code :?}, damit schon {@code docker
   * compose config} abbricht und den fehlenden Namen nennt — die früheste Stelle, an der ein
   * fehlender Wert auffallen kann.
   */
  private static final List<String> PFLICHTWERTE =
      List.of(
          "MANBAN_SESSION_SECRET",
          "MANBAN_BASE_URL",
          "OBJEKTSPEICHER_ROOT_USER",
          "OBJEKTSPEICHER_ROOT_PASSWORD",
          "POSTGRES_PASSWORD");

  /** Verzeichnis der ausgelieferten Anleitungen. */
  private static final Path ANLEITUNGEN = Path.of("docs");

  /** Die Kontrolle, die fehlende Pflichtwerte nicht bemerkt (Issue #1236). */
  private static final String WIRKUNGSLOSE_KONTROLLE = "grep -c \"is not set\"";

  /**
   * Das Betriebs-Overlay schaltet den Entwicklungs-Schalter fest aus, wie das Produktions-Overlay
   * des Projektservers und aus demselben Grund: Es erbt den {@code environment:}-Block des
   * Basis-Stacks (dort {@code MANBAN_DEV_MODE=true}) und überschreibt nur die Schlüssel, die es
   * selbst nennt. Ein Wert aus der {@code .env} wäre dieselbe Lücke mit einem Zwischenschritt — wer
   * {@code MANBAN_DEV_MODE=true} für den lokalen Betrieb in seine {@code .env} schreibt, nähme ihn
   * in den Produktivbetrieb mit.
   */
  @Test
  void betriebsOverlaySchaltetDenEntwicklungsSchalterFestAus() throws IOException {
    List<String> schalterZeilen = wirksameZeilenMit(BETRIEBS_OVERLAY, "MANBAN_DEV_MODE");

    assertThat(schalterZeilen)
        .as("Entwicklungs-Schalter in %s — fester Wert, keine ${…}-Interpolation", BETRIEBS_OVERLAY)
        .containsExactly("MANBAN_DEV_MODE: \"false\"");
  }

  /**
   * Jeder der fünf Pflichtwerte steht im Betriebs-Overlay mit {@code :?} und nirgends mit einer
   * {@code :-}-Vorgabe: Fehlt einer, bricht schon {@code docker compose config} ab und nennt genau
   * diesen Namen. Eine einzige zurückgebliebene {@code :-}-Stelle machte die Zusage wertlos — der
   * Wert erreichte den Container dann doch, nur mit dem öffentlich bekannten Vorgabewert.
   *
   * <p>{@code POSTGRES_PASSWORD} wird gegen den Basis-Stack gezählt: Das Overlay muss es an
   * mindestens so vielen Stellen erzwingen, wie der Basis-Stack es mit {@code :-}-Vorgabe
   * durchreicht (Dienst {@code postgres} und {@code MANBAN_DB_PASSWORD} an {@code manban-api}).
   * Käme im Basis-Stack eine dritte Stelle hinzu, schlägt dieser Fall an, bis das Overlay sie
   * ebenfalls deckt — ohne die Verknüpfung bliebe genau diese Stelle mit dem Vorgabewert zurück.
   */
  @Test
  void betriebsOverlayErzwingtAlleFuenfPflichtwerte() throws IOException {
    for (String pflichtwert : PFLICHTWERTE) {
      assertThat(wirksameZeilenMit(BETRIEBS_OVERLAY, "${" + pflichtwert + ":?"))
          .as("Pflichtwert %s in %s — mit :? erzwungen", pflichtwert, BETRIEBS_OVERLAY)
          .isNotEmpty();
      assertThat(wirksameZeilenMit(BETRIEBS_OVERLAY, "${" + pflichtwert + ":-"))
          .as("Pflichtwert %s in %s — keine :-Vorgabe daneben", pflichtwert, BETRIEBS_OVERLAY)
          .isEmpty();
    }

    int stellenImBasisStack = wirksameZeilenMit(BASIS_STACK, "${POSTGRES_PASSWORD:-").size();
    assertThat(stellenImBasisStack)
        .as(
            "%s reicht POSTGRES_PASSWORD mit Vorgabe durch — ein leerer Treffer wäre kein Beweis",
            BASIS_STACK)
        .isPositive();
    assertThat(wirksameZeilenMit(BETRIEBS_OVERLAY, "${POSTGRES_PASSWORD:?"))
        .as(
            "%s erzwingt POSTGRES_PASSWORD an allen %d Stellen des Basis-Stacks",
            BETRIEBS_OVERLAY, stellenImBasisStack)
        .hasSizeGreaterThanOrEqualTo(stellenImBasisStack);
  }

  /**
   * Das Datenbankkennwort der Vorlage trägt einen Platzhalter, den {@code
   * DatabasePasswordStartupCheck} ablehnt (Issue #1266) — wie die Speicher-Zugangsdaten seit Issue
   * #1243. Die Vorlage ist damit bewusst nicht lauffähig: Wer sie unverändert kopiert, bekommt
   * einen Abbruch mit Grund, keine Instanz, deren Daten unter einem öffentlich bekannten Kennwort
   * liegen.
   *
   * <p>{@code :?} allein reichte hier nicht: Der Basis-Stack reicht {@code POSTGRES_PASSWORD} mit
   * {@code :-manban} durch, ein gesetzter Platzhalter käme also durch die Interpolation hindurch.
   */
  @Test
  void umgebungsVorlageFuehrtDasDatenbankkennwortNurAlsAbgelehntenPlatzhalter() throws IOException {
    assertThat(wirksameZeilenMit(UMGEBUNGS_VORLAGE, "POSTGRES_PASSWORD="))
        .as(
            "Datenbankkennwort in %s — abgelehnter Platzhalter, kein gültig aussehender Wert",
            UMGEBUNGS_VORLAGE)
        .containsExactly("POSTGRES_PASSWORD=" + VORLAGE_DB_KENNWORT);
    assertThat(VORLAGE_DB_KENNWORT)
        .as("der Platzhalter ist nicht der abgelehnte Vorgabewert selbst")
        .isNotEqualTo(ABGELEHNTES_DB_KENNWORT);
  }

  @Test
  void umgebungsVorlageLiefertKeinenSitzungsschluesselMit() throws IOException {
    List<String> schluesselZeilen = wirksameZeilenMit(UMGEBUNGS_VORLAGE, "MANBAN_SESSION_SECRET=");

    assertThat(schluesselZeilen)
        .as("Sitzungsschlüssel in %s — Zeile ohne Wert", UMGEBUNGS_VORLAGE)
        .containsExactly("MANBAN_SESSION_SECRET=");
  }

  /**
   * Beide Speicher-Zugangsdaten der Vorlage tragen einen Platzhalter, den {@code
   * ObjectStorageStartupCheck} ablehnt (Issue #1243): Die Vorlage ist damit bewusst nicht lauffähig
   * — wer sie unverändert kopiert, bekommt einen Abbruch mit Grund, keinen laufenden Stack mit
   * öffentlich bekannten Zugangsdaten. Der bisherige Wert {@code manban} sah dagegen wie ein
   * gültiger Vorgabewert aus und brach den Start erst beim Deploy ab.
   */
  @Test
  void umgebungsVorlageFuehrtDenSpeicherZugangNurAlsAbgelehntenPlatzhalter() throws IOException {
    assertThat(wirksameZeilenMit(UMGEBUNGS_VORLAGE, "OBJEKTSPEICHER_ROOT_USER="))
        .as(
            "Speicher-Benutzer in %s — abgelehnter Platzhalter, kein gültig aussehender Wert",
            UMGEBUNGS_VORLAGE)
        .containsExactly("OBJEKTSPEICHER_ROOT_USER=" + VORLAGE_SPEICHER_BENUTZER);
    assertThat(VORLAGE_SPEICHER_BENUTZER)
        .as("der Platzhalter ist nicht der abgelehnte Standard selbst")
        .isNotEqualTo(ABGELEHNTER_SPEICHER_BENUTZER);
    assertThat(wirksameZeilenMit(UMGEBUNGS_VORLAGE, "OBJEKTSPEICHER_ROOT_PASSWORD="))
        .as("Speicher-Geheimnis in %s — ebenfalls ein abgelehnter Platzhalter", UMGEBUNGS_VORLAGE)
        .containsExactly("OBJEKTSPEICHER_ROOT_PASSWORD=" + VORLAGE_SPEICHER_GEHEIMNIS);
  }

  /**
   * Keine Speicher-Variable der Vorlage trägt den abgelehnten Wert — auch keine weitere, die später
   * hinzukommt. Die {@code POSTGRES_*}-Werte bleiben außen vor: Dort ist {@code manban} Datenbank-
   * und Rollenname, kein Zugangsmittel des Objektspeichers. Kommentare bleiben frei: Dort steht
   * gerade der Hinweis, dass {@code manban} abgelehnt wird (Issue #1243).
   */
  @Test
  void keineSpeicherVariableDerVorlageTraegtDenAbgelehntenWert() throws IOException {
    assertThat(wirksameZeilenMit(UMGEBUNGS_VORLAGE, "OBJEKTSPEICHER_"))
        .as("Speicher-Variablen in %s — ein leerer Treffer wäre kein Beweis", UMGEBUNGS_VORLAGE)
        .isNotEmpty()
        .as("abgelehnter Wert %s als Speicher-Zugangsdatum", ABGELEHNTER_SPEICHER_BENUTZER)
        .noneMatch(zeile -> zeile.endsWith("=" + ABGELEHNTER_SPEICHER_BENUTZER));
  }

  @Test
  void umgebungsVorlageNenntDenUnsicherenStandardwertNirgends() throws IOException {
    String vorlage = Files.readString(UMGEBUNGS_VORLAGE, StandardCharsets.UTF_8);

    assertThat(vorlage)
        .as("%s darf den unsicheren Standardwert auch nicht im Fließtext nennen", UMGEBUNGS_VORLAGE)
        .doesNotContain(UNSICHERER_STANDARDWERT);
  }

  /**
   * Das MinIO-Abbild ist anonym nicht mehr beziehbar (Plan #1222): Ein Stack, der es fährt, kommt
   * auf einer Maschine ohne Anmeldung an einer Registry nicht hoch. Es darf darum nur noch im
   * Rückweg-Overlay stehen, das ausdrücklich aus dem lokalen Vorrat des Servers lebt (E13) — und
   * dort muss ein Kopfkommentar sagen, wofür es gut ist.
   */
  @Test
  void nurDasRueckwegOverlayFaehrtNochDasNichtBeziehbareAbbild() throws IOException {
    assertThat(wirksameZeilenMit(BASIS_STACK, NICHT_BEZIEHBARES_ABBILD))
        .as("%s darf %s nicht mehr fahren", BASIS_STACK, NICHT_BEZIEHBARES_ABBILD)
        .isEmpty();
    assertThat(wirksameZeilenMit(UMZUG_OVERLAY, NICHT_BEZIEHBARES_ABBILD))
        .as("%s liest den alten Speicher, fährt ihn aber nicht selbst", UMZUG_OVERLAY)
        .isEmpty();

    assertThat(wirksameZeilenMit(ALTSPEICHER_OVERLAY, NICHT_BEZIEHBARES_ABBILD))
        .as("%s ist der Rückweg und behält das alte Abbild", ALTSPEICHER_OVERLAY)
        .isNotEmpty();
    assertThat(Files.readAllLines(ALTSPEICHER_OVERLAY, StandardCharsets.UTF_8).getFirst())
        .as("%s beginnt mit einem Kopfkommentar", ALTSPEICHER_OVERLAY)
        .startsWith("#");
  }

  /**
   * Die Anwendung liest ihre Speicher-Zugangsdaten unter {@code MANBAN_STORAGE_*} (Plan #1222, E6).
   * Bliebe ein alter Name in einer der ausgelieferten Dateien stehen, liefe der Wert ins Leere:
   * Compose reichte ihn durch, die Anwendung läse ihn nicht mehr — und griffe still auf ihren
   * Standardwert zurück, statt zu scheitern.
   */
  @Test
  void keineAusgelieferteBetriebsdateiNenntDieAbgeloestenSpeicherVariablen() throws IOException {
    for (Path datei :
        List.of(BASIS_STACK, UMZUG_OVERLAY, UMGEBUNGS_VORLAGE, ANWENDUNGS_KONFIGURATION)) {
      assertThat(wirksameZeilenMit(datei, ALTES_VARIABLEN_PRAEFIX))
          .as("abgelöste Speicher-Variablen in %s", datei)
          .isEmpty();
    }
  }

  /**
   * Keine Anleitung empfiehlt die {@code .env}-Kontrolle, die nur Warnungen zählt (Issue #1236).
   * Pflichtwerte stehen mit {@code :?} in den Compose-Dateien; fehlt einer, bricht {@code config}
   * mit „is missing a value" ab, und das Zählen von „is not set" ergibt {@code 0} — auch bei einer
   * leeren {@code .env}.
   */
  @Test
  void keineAnleitungEmpfiehltDieKontrolleDieNurWarnungenZaehlt() throws IOException {
    try (Stream<Path> dateien = Files.walk(ANLEITUNGEN)) {
      for (Path datei : dateien.filter(p -> p.toString().endsWith(".md")).toList()) {
        assertThat(Files.readString(datei, StandardCharsets.UTF_8))
            .as("wirkungslose .env-Kontrolle in %s", datei)
            .doesNotContain(WIRKUNGSLOSE_KONTROLLE);
      }
    }
  }

  /**
   * Getrimmte Zeilen der Datei, die {@code fragment} tragen — ohne Kommentarzeilen, damit die
   * Erläuterungen über einem Eintrag frei formuliert bleiben und nur der wirksame Eintrag zählt.
   */
  private static List<String> wirksameZeilenMit(Path datei, String fragment) throws IOException {
    return wirksameZeilen(datei).stream().filter(zeile -> zeile.contains(fragment)).toList();
  }

  /**
   * Getrimmte Zeilen der Datei ohne Kommentarzeilen, damit die Erläuterungen über einem Eintrag
   * frei formuliert bleiben und nur der wirksame Eintrag zählt.
   */
  private static List<String> wirksameZeilen(Path datei) throws IOException {
    return Files.readAllLines(datei, StandardCharsets.UTF_8).stream()
        .map(String::trim)
        .filter(zeile -> !zeile.startsWith("#"))
        .toList();
  }
}
