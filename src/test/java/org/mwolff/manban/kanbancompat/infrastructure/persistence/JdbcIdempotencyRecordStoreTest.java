package org.mwolff.manban.kanbancompat.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mwolff.manban.kanbancompat.application.IdempotencyRecordStore.IdempotencyKey;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Die beiden Fehlerwege der JSON-Ablage (Issue #1001) und die Ablage ohne Rumpf (Issue #2506). Die
 * Datenbankwege prüft {@code KanbanCompatIdempotencyIT} gegen echtes PostgreSQL; hier geht es nur
 * darum, dass ein nicht ablegbarer oder nicht lesbarer Rumpf laut scheitert, statt eine leere
 * Antwort auszuliefern, und dass ein fehlender Rumpf als SQL-{@code NULL} abgelegt wird.
 */
class JdbcIdempotencyRecordStoreTest {

  private static final IdempotencyKey KEY = new IdempotencyKey(1L, "k-1");

  private final JsonMapper json = mock(JsonMapper.class);
  private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
  private final JdbcIdempotencyRecordStore store = new JdbcIdempotencyRecordStore(jdbc, json);

  @Test
  void unreadableStoredBody_failsLoudly_andNamesTheKey() throws Exception {
    when(json.readValue("{", Object.class)).thenThrow(new JacksonException("kaputt") {});

    assertThatThrownBy(() -> store.decode(KEY, "{", Object.class))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("k-1");
  }

  @Test
  void unwritableBody_failsLoudly() throws Exception {
    when(json.writeValueAsString(any())).thenThrow(new JacksonException("kaputt") {});

    assertThatThrownBy(() -> store.complete(KEY, 201, new Object()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JSON");
  }

  @Test
  void missingBody_isStoredAsSqlNull_notAsJson() {
    store.complete(KEY, 201, null);

    verify(jdbc)
        .update(contains("UPDATE idempotency_record"), eq(201), isNull(), eq(1L), eq("k-1"));
    verifyNoInteractions(json);
  }
}
