package org.mwolff.manban;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.userdetails.UserDetailsService;

/**
 * Spring legt keinen Standardnutzer an (Issue #2498).
 *
 * <p>Ohne den Ausschluss in {@link ManbanApplication} erzeugte Spring Boot einen Nutzer {@code
 * user} mit zufälligem Passwort und schriebe es ins Protokoll. Beim Umstieg auf Spring Boot 4 ist
 * die ausgeschlossene Klasse umgezogen; dieser Test hält fest, dass der Ausschluss weiter greift.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class StandardnutzerIT extends AbstractIntegrationTest {

  @Autowired private ApplicationContext context;

  @Test
  void springLegtKeinenStandardnutzerAn() {
    assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
  }
}
