package org.mwolff.manban.common.web;

import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

/**
 * Der JSON-Umwandler für Controller-Tests mit {@code MockMvcBuilders.standaloneSetup} (Issue
 * #2497). Die Tests bauen ihn nicht mehr selbst: Beim Umstieg auf Spring Boot 4 ändert sich nur
 * diese Stelle, weil die Jackson-2-Klassen dort Nachfolger mit anderem Namen haben.
 */
// removal: Spring Framework 7 kündigt seine Jackson-2-Klassen zum Entfernen an. Solange die
// Anwendung selbst mit Jackson 2 schreibt (spring-boot-jackson2, Issue #2498), müssen die Tests
// denselben Umwandler nehmen; mit dem Wechsel auf Jackson 3 entfällt die Unterdrückung.
@SuppressWarnings("removal")
public final class JsonUmwandler {

  private JsonUmwandler() {}

  /** Zeitpunkte als ISO-Text statt als Zahl, so wie in der laufenden Anwendung. */
  public static HttpMessageConverter<Object> mitIsoDaten() {
    return new MappingJackson2HttpMessageConverter(
        Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build());
  }

  /** Die Vorgaben von Jackson ohne eigene Einstellung. */
  public static HttpMessageConverter<Object> standard() {
    return new MappingJackson2HttpMessageConverter(Jackson2ObjectMapperBuilder.json().build());
  }
}
