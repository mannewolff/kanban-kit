package org.mwolff.manban.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.mock.http.MockHttpOutputMessage;

class JsonUmwandlerTest {

  private static final Instant ZEITPUNKT = Instant.parse("2026-12-27T10:15:30Z");

  @Test
  void mitIsoDatenSchreibtZeitpunkteAlsIsoText() throws IOException {
    assertThat(schreibe(JsonUmwandler.mitIsoDaten()))
        .isEqualTo("{\"am\":\"2026-12-27T10:15:30Z\"}");
  }

  @Test
  void standardSchreibtZeitpunkteAlsZahl() throws IOException {
    assertThat(schreibe(JsonUmwandler.standard())).isEqualTo("{\"am\":1798366530.000000000}");
  }

  private static String schreibe(HttpMessageConverter<Object> umwandler) throws IOException {
    MockHttpOutputMessage ausgabe = new MockHttpOutputMessage();
    umwandler.write(Map.of("am", ZEITPUNKT), MediaType.APPLICATION_JSON, ausgabe);
    return ausgabe.getBodyAsString();
  }
}
