package org.mwolff.manban;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway läuft beim Start der Anwendung (Issue #2500): Seit Spring Boot 4 liegt die
 * Auto-Konfiguration von Flyway in einem eigenen Baustein. Fehlt er, startet die Anwendung ohne
 * Migrationen. Der Test hält fest, dass der Kontext Flyway trägt und jede Migration unter {@code
 * db/migration} danach erfolgreich in der Verlaufstabelle steht.
 *
 * <p>Gleiche Annotationen wie die übrigen MockMvc-ITs, damit der Test den gecachten Kontext teilt.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class FlywayStartIT extends AbstractIntegrationTest {

  @Autowired private ApplicationContext kontext;

  @Autowired private JdbcTemplate jdbc;

  @Test
  void kontextTraegtFlyway() {
    assertThat(kontext.getBeanProvider(Flyway.class).getIfAvailable()).isNotNull();
  }

  @Test
  void alleMigrationenStehenErfolgreichInDerVerlaufstabelle() throws IOException {
    List<String> erwartet = versionenDerMigrationsdateien();
    List<String> eingetragen =
        jdbc.queryForList(
            "SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL",
            String.class);

    assertThat(erwartet).isNotEmpty();
    assertThat(eingetragen).containsExactlyInAnyOrderElementsOf(erwartet);
  }

  private static List<String> versionenDerMigrationsdateien() throws IOException {
    Resource[] dateien =
        new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/V*__*.sql");
    return Arrays.stream(dateien)
        .map(Resource::getFilename)
        .filter(Objects::nonNull)
        .map(name -> name.substring(1, name.indexOf("__")).replace('_', '.'))
        .toList();
  }
}
