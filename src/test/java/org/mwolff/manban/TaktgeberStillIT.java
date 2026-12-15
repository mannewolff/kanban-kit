package org.mwolff.manban;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * Wächter über die Basisklasse (Issue #2386): In den IT-Kontexten läuft kein geplanter Job neben
 * den Tests.
 *
 * <p>Spring hält die Kontexte über die ganze Suite offen, und jeder führt seine {@code @Scheduled}-
 * Methoden weiter aus — gegen dieselbe Datenbank, die {@link AbstractIntegrationTest} vor jeder
 * Testmethode per {@code TRUNCATE} leert. Liest ein Job in diesem Augenblick mehrere Tabellen,
 * sperren sich beide gegenseitig, und Postgres bricht mit {@code deadlock detected} einen davon ab.
 * Wer einen neuen Job anlegt, stellt seinen Takt darum in der Basisklasse still.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class TaktgeberStillIT extends AbstractIntegrationTest {

  /** Länger als jeder Lauf der Suite. */
  private static final Duration LAENGER_ALS_DIE_SUITE = Duration.ofHours(24);

  /** Hält nur offene Browser-Verbindungen wach und fasst die Datenbank nicht an. */
  private static final String OHNE_DATENBANK = "BoardEventRegistry.heartbeat";

  @Autowired private ScheduledTaskHolder taktgeber;

  @Test
  void keinGeplanterJobLaeuftNebenDenTests() {
    List<String> alle =
        taktgeber.getScheduledTasks().stream().map(ScheduledTask::toString).toList();
    List<String> laufende =
        taktgeber.getScheduledTasks().stream()
            .filter(TaktgeberStillIT::laeuftWaehrendDerSuite)
            .map(ScheduledTask::toString)
            .toList();

    // Gegenprobe: Die Jobs sind eingeplant, der Test sieht sie also überhaupt.
    assertThat(alle).hasSizeGreaterThan(1);
    assertThat(laufende).singleElement().asString().endsWith(OHNE_DATENBANK);
  }

  /** Ein Zeitplan nach Uhrzeit kann immer in die Suite fallen; abgeschaltet fehlt er hier ganz. */
  private static boolean laeuftWaehrendDerSuite(ScheduledTask geplant) {
    return !(geplant.getTask() instanceof IntervalTask takt)
        || takt.getIntervalDuration().compareTo(LAENGER_ALS_DIE_SUITE) < 0;
  }
}
