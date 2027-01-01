package org.mwolff.manban;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Hält fest, dass diese Installation Anwendung und Sicherungsdienst aus ihrem eigenen Quelltext
 * baut: Beide Dienste tragen {@code build:} und kein {@code image:}. Ein veröffentlichtes Abbild
 * enthielte Teile, die dieser Stand nicht hat — ein Aufruf, der es zöge, führe eine andere
 * Anwendung als die, die hier liegt.
 *
 * <p>Geprüft wird der Dateitext selbst, nicht die zusammengeführte Compose-Konfiguration: Der Test
 * soll ohne laufenden Docker-Daemon greifen.
 */
class QuelltextBauTest {

  /** Basis-Stack mit der Anwendung. */
  private static final Path BASIS_STACK = Path.of("docker-compose.yml");

  /** Sicherungs-Overlay mit dem Sicherungsdienst. */
  private static final Path SICHERUNGS_OVERLAY = Path.of("docker-compose.backup.yml");

  /** Namensraum der öffentlich veröffentlichten Abbilder von kanban-kit. */
  private static final String VEROEFFENTLICHTE_ABBILDER = "ghcr.io/mannewolff/";

  @Test
  void dieAnwendungEntstehtAusDemQuelltext() throws IOException {
    List<String> dienst = wirksameZeilenDesDienstes(BASIS_STACK, "manban-api");

    assertThat(dienst)
        .as("manban-api in %s baut aus dem Quelltext", BASIS_STACK)
        .contains("build: .");
    assertThat(dienst)
        .as("manban-api in %s zieht kein Abbild", BASIS_STACK)
        .noneMatch(zeile -> zeile.startsWith("image:"));
  }

  @Test
  void derSicherungsdienstEntstehtAusDemQuelltext() throws IOException {
    List<String> dienst = wirksameZeilenDesDienstes(SICHERUNGS_OVERLAY, "manban-backup");

    assertThat(dienst)
        .as("manban-backup in %s baut aus backup/", SICHERUNGS_OVERLAY)
        .contains("build:", "context: ./backup");
    assertThat(dienst)
        .as("manban-backup in %s zieht kein Abbild", SICHERUNGS_OVERLAY)
        .noneMatch(zeile -> zeile.startsWith("image:"));
  }

  @Test
  void keineComposeDateiNenntEinVeroeffentlichtesAbbild() throws IOException {
    for (Path datei : List.of(BASIS_STACK, SICHERUNGS_OVERLAY)) {
      assertThat(Files.readString(datei, StandardCharsets.UTF_8))
          .as("veröffentlichtes Abbild in %s", datei)
          .doesNotContain(VEROEFFENTLICHTE_ABBILDER);
    }
  }

  /**
   * Die getrimmten Zeilen eines Dienstes ohne Kommentar- und Leerzeilen: vom Dienstnamen auf der
   * zweiten Einrückungsstufe bis zur nächsten Zeile, die höchstens so weit eingerückt ist.
   */
  private static List<String> wirksameZeilenDesDienstes(Path datei, String name)
      throws IOException {
    List<String> zeilen = Files.readAllLines(datei, StandardCharsets.UTF_8);
    int start = zeilen.indexOf("  " + name + ":");
    assertThat(start).as("Dienst %s in %s", name, datei).isNotNegative();
    int ende = start + 1;
    while (ende < zeilen.size() && !zeilen.get(ende).matches(" {0,2}\\S.*")) {
      ende++;
    }
    return zeilen.subList(start + 1, ende).stream()
        .map(String::trim)
        .filter(zeile -> !zeile.isEmpty() && !zeile.startsWith("#"))
        .toList();
  }
}
