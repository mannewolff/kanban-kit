package org.mwolff.manban.fremdboard.infrastructure;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.fremdboard.domain.FremdEreignis;
import org.mwolff.manban.fremdboard.domain.FremdKarte;
import org.mwolff.manban.fremdboard.domain.FremdNotiz;
import tools.jackson.databind.JsonNode;

/**
 * Liest die JSON-Einträge der GitLab-API in die Werte des Ports (Issue #2160). Fehlt ein
 * Pflichtfeld oder hat es die falsche Form, wirft jede Methode {@link GitLabAbrufException} mit dem
 * Grund {@link GitLabAbruf#NICHT_LESBAR}.
 *
 * <p>Vertrauliche Issues und interne Notizen lässt sie aus (Issue #2195): Der Zugang des Spiegels
 * darf in GitLab mehr lesen als ein Mitglied des kanban-kit-Projekts, und gespiegelt sähe jedes
 * Mitglied sie als gewöhnliche Karte oder gewöhnlichen Kommentar. Fehlt das Kennzeichen, ist der
 * Eintrag öffentlich — so liefern GitLab-Fassungen, die es noch nicht kennen.
 */
final class GitLabAntwort {

  private static final String ANGELEGT = "created_at";
  private static final String KENNZEICHEN_VERTRAULICH = "confidential";

  private GitLabAntwort() {}

  /** Ob das Issue in GitLab vertraulich ist und darum nicht gespiegelt wird. */
  static boolean vertraulich(JsonNode eintrag) {
    return eintrag.path(KENNZEICHEN_VERTRAULICH).asBoolean(false);
  }

  /**
   * Eine Karte aus einem Eintrag von {@code issues}; ohne Beschreibung ist der Text leer. Leer,
   * wenn das Issue {@link #vertraulich} ist.
   */
  static Optional<FremdKarte> karte(JsonNode eintrag) {
    if (vertraulich(eintrag)) {
      return Optional.empty();
    }
    List<String> labels = new ArrayList<>();
    eintrag.path("labels").forEach(label -> labels.add(label.asString("")));
    JsonNode beschreibung = eintrag.path("description");
    return Optional.of(
        new FremdKarte(
            zahl(eintrag, "iid"),
            text(eintrag, "title"),
            beschreibung.isString() ? beschreibung.asString() : "",
            labels,
            "closed".equals(eintrag.path("state").asString("")),
            zeit(eintrag, ANGELEGT),
            zeit(eintrag, "updated_at")));
  }

  /** Ein Label-Ereignis; leer, wenn GitLab das Label gelöscht hat oder die Aktion unbekannt ist. */
  static Optional<FremdEreignis> labelEreignis(JsonNode eintrag, long nummer) {
    JsonNode label = eintrag.path("label").path("name");
    if (!label.isString()) {
      return Optional.empty();
    }
    return labelArt(eintrag.path("action").asString(""))
        .map(
            art ->
                new FremdEreignis(
                    "label-" + zahl(eintrag, "id"),
                    nummer,
                    art,
                    label.asString(),
                    zeit(eintrag, ANGELEGT),
                    akteur(eintrag)));
  }

  /** Ein Statuswechsel; leer bei einem Zustand, den Issues nicht kennen (etwa {@code merged}). */
  static Optional<FremdEreignis> statusEreignis(JsonNode eintrag, long nummer) {
    return statusArt(eintrag.path("state").asString(""))
        .map(
            art ->
                new FremdEreignis(
                    "state-" + zahl(eintrag, "id"),
                    nummer,
                    art,
                    null,
                    zeit(eintrag, ANGELEGT),
                    akteur(eintrag)));
  }

  /**
   * Ein Kommentar; leer bei einer Systemnotiz, die GitLab selbst zu einem Wechsel schreibt, und bei
   * einer internen Notiz ({@code internal}, in älteren Fassungen {@code confidential}).
   */
  static Optional<FremdNotiz> notiz(JsonNode eintrag, long nummer) {
    if (eintrag.path("system").asBoolean(false) || interneNotiz(eintrag)) {
      return Optional.empty();
    }
    return Optional.of(
        new FremdNotiz(
            notizKennung(eintrag),
            nummer,
            text(eintrag.path("author"), "username"),
            text(eintrag, "body"),
            zeit(eintrag, ANGELEGT),
            zeit(eintrag, "updated_at")));
  }

  /**
   * Ob die Notiz in GitLab intern ist ({@code internal}, in älteren Fassungen {@code confidential})
   * und darum nicht gespiegelt wird; eine schon gespiegelte entfernt der Abgleich (Issue #2200).
   */
  static boolean interneNotiz(JsonNode eintrag) {
    return eintrag.path("internal").asBoolean(false)
        || eintrag.path(KENNZEICHEN_VERTRAULICH).asBoolean(false);
  }

  /** Die Kennung einer Notiz, unter der der Spiegel sie wiederfindet. */
  static String notizKennung(JsonNode eintrag) {
    return String.valueOf(zahl(eintrag, "id"));
  }

  /** Eine ganze Zahl aus {@code feld}. */
  static long zahl(JsonNode eintrag, String feld) {
    JsonNode wert = eintrag.path(feld);
    if (!wert.isIntegralNumber() || !wert.canConvertToLong()) {
      throw GitLabAbruf.fehler(GitLabAbruf.NICHT_LESBAR, null);
    }
    return wert.asLong();
  }

  private static Optional<FremdEreignis.Art> labelArt(String aktion) {
    return switch (aktion) {
      case "add" -> Optional.of(FremdEreignis.Art.LABEL_GESETZT);
      case "remove" -> Optional.of(FremdEreignis.Art.LABEL_ENTFERNT);
      default -> Optional.empty();
    };
  }

  private static Optional<FremdEreignis.Art> statusArt(String zustand) {
    return switch (zustand) {
      case "closed" -> Optional.of(FremdEreignis.Art.GESCHLOSSEN);
      case "reopened" -> Optional.of(FremdEreignis.Art.WIEDER_GEOEFFNET);
      default -> Optional.empty();
    };
  }

  private static @Nullable String akteur(JsonNode eintrag) {
    JsonNode name = eintrag.path("user").path("username");
    return name.isString() ? name.asString() : null;
  }

  private static String text(JsonNode eintrag, String feld) {
    JsonNode wert = eintrag.path(feld);
    if (!wert.isString()) {
      throw GitLabAbruf.fehler(GitLabAbruf.NICHT_LESBAR, null);
    }
    return wert.asString();
  }

  private static Instant zeit(JsonNode eintrag, String feld) {
    try {
      return OffsetDateTime.parse(text(eintrag, feld)).toInstant();
    } catch (DateTimeParseException e) {
      throw GitLabAbruf.fehler(GitLabAbruf.NICHT_LESBAR, e);
    }
  }
}
