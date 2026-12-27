package org.mwolff.manban.common.web;

import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Der JSON-Umwandler für Controller-Tests mit {@code MockMvcBuilders.standaloneSetup} (Issue
 * #2497). Die Tests bauen ihn nicht selbst, damit seine Einstellung an einer Stelle steht: die
 * Vorgaben von Jackson 2 wie in der laufenden Anwendung (Issue #2499).
 */
public final class JsonUmwandler {

  private JsonUmwandler() {}

  /** Zeitpunkte als ISO-Text statt als Zahl, so wie in der laufenden Anwendung. */
  public static HttpMessageConverter<Object> mitIsoDaten() {
    return new JacksonJsonHttpMessageConverter(
        grundlage().disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).build());
  }

  /** Wie {@link #mitIsoDaten()}, aber mit Zeitpunkten als Zahl. */
  public static HttpMessageConverter<Object> standard() {
    return new JacksonJsonHttpMessageConverter(grundlage().build());
  }

  private static JsonMapper.Builder grundlage() {
    return JsonMapper.builderWithJackson2Defaults()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class);
  }
}
