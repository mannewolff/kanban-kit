package org.mwolff.manban.kanbancompat.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.kanbancompat.application.IdempotencyRecordStore.IdempotencyKey;
import org.mwolff.manban.kanbancompat.application.KanbanCompatService.Created;

/** Der Idempotenz-Guard: Wirkung einmal, Antwort beliebig oft (Issue #1001, Plan #995 E7). */
class IdempotencyGuardTest {

  private static final Instant NOW = Instant.parse("2026-09-22T10:00:00Z");
  private static final String CREATE = "POST /items";
  private static final String COMMENT = "POST /items/5/comments";

  private final InMemoryIdempotencyRecordStore store = new InMemoryIdempotencyRecordStore();
  private final IdempotencyGuard guard =
      new IdempotencyGuard(store, Clock.fixed(NOW, ZoneOffset.UTC));
  private final AtomicInteger effects = new AtomicInteger();

  private Created createOnce() {
    return new Created(100L + effects.incrementAndGet(), 7, true);
  }

  @Test
  void firstCall_runsTheEffect_andStoresTheAnswerWithStatusCreated() {
    Created first = guard.execute(1L, "k-1", CREATE, Created.class, this::createOnce);

    assertThat(first).isEqualTo(new Created(101L, 7, true));
    assertThat(effects).hasValue(1);
    assertThat(store.status(new IdempotencyKey(1L, "k-1"))).isEqualTo(201);
  }

  @Test
  void repeatedCall_returnsTheStoredAnswer_withoutRunningTheEffectAgain() {
    Created first = guard.execute(1L, "k-1", CREATE, Created.class, this::createOnce);

    Created again = guard.execute(1L, "k-1", CREATE, Created.class, this::createOnce);

    assertThat(again).isEqualTo(first);
    assertThat(effects).hasValue(1);
  }

  @Test
  void sameKeyInAnotherProject_isIndependent() {
    guard.execute(1L, "k-1", CREATE, Created.class, this::createOnce);

    Created other = guard.execute(2L, "k-1", CREATE, Created.class, this::createOnce);

    assertThat(other.id()).isEqualTo(102L);
    assertThat(effects).hasValue(2);
  }

  @Test
  void sameKeyForAnotherCommand_isRejected_andRunsNothing() {
    guard.execute(1L, "k-1", CREATE, Created.class, this::createOnce);

    assertThatThrownBy(
            () -> guard.execute(1L, "k-1", COMMENT, Integer.class, effects::incrementAndGet))
        .isInstanceOf(IdempotencyKeyReusedException.class)
        .hasMessageContaining("k-1");
    assertThat(effects).hasValue(1);
  }

  @Test
  void executeOrEmpty_runsOnce_andRepeatsTheAnswer() {
    Optional<Integer> first =
        guard.executeOrEmpty(1L, "k-2", COMMENT, Integer.class, effects::incrementAndGet);
    Optional<Integer> again =
        guard.executeOrEmpty(1L, "k-2", COMMENT, Integer.class, effects::incrementAndGet);

    assertThat(first).contains(1);
    assertThat(again).contains(1);
    assertThat(effects).hasValue(1);
    assertThat(store.status(new IdempotencyKey(1L, "k-2"))).isEqualTo(201);
  }

  @Test
  void executeOrEmpty_answersEmpty_whenTheStoredAnswerHadNoBody() {
    // Given: abgelegt von einer Fassung, die noch ohne Rumpf antwortete (Issue #2503).
    storeWithoutBody("k-old");

    // When
    Optional<Integer> replay =
        guard.executeOrEmpty(1L, "k-old", COMMENT, Integer.class, effects::incrementAndGet);

    // Then
    assertThat(replay).isEmpty();
    assertThat(effects).hasValue(0);
  }

  @Test
  void execute_requiresTheStoredBody() {
    storeWithoutBody("k-old");

    assertThatThrownBy(
            () -> guard.execute(1L, "k-old", COMMENT, Integer.class, effects::incrementAndGet))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(COMMENT);
  }

  private void storeWithoutBody(String key) {
    IdempotencyKey id = new IdempotencyKey(1L, key);
    store.claim(id, COMMENT, NOW);
    store.complete(id, 201, null);
  }

  @Test
  void executeOrEmpty_rejectsTheKeyOfAnotherCommand() {
    guard.executeOrEmpty(1L, "k-2", COMMENT, Integer.class, effects::incrementAndGet);

    assertThatThrownBy(
            () ->
                guard.executeOrEmpty(
                    1L, "k-2", "POST /items/6/comments", Integer.class, effects::incrementAndGet))
        .isInstanceOf(IdempotencyKeyReusedException.class);
    assertThat(effects).hasValue(1);
  }

  @Test
  void create_rejectsTheKeyOfAnotherCommand() {
    guard.executeOrEmpty(1L, "k-3", COMMENT, Integer.class, effects::incrementAndGet);

    assertThatThrownBy(() -> guard.execute(1L, "k-3", CREATE, Created.class, this::createOnce))
        .isInstanceOf(IdempotencyKeyReusedException.class);
  }
}
