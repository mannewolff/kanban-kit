package org.mwolff.manban.kanbancompat.application;

import java.time.Clock;
import java.util.Optional;
import java.util.function.Supplier;
import org.mwolff.manban.kanbancompat.application.IdempotencyRecordStore.IdempotencyKey;
import org.mwolff.manban.kanbancompat.application.IdempotencyRecordStore.Stored;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lässt eine anlegende Wirkung je Schlüssel genau einmal eintreten und beantwortet jede
 * Wiederholung mit der abgelegten Antwort (Issue #1001, Plan #995 E7).
 *
 * <p>Der Schlüssel wird in <strong>derselben</strong> Transaktion beansprucht, in der die Wirkung
 * eintritt ({@link Propagation#MANDATORY}): kein zweiter Schreibweg, kein Zwei-Phasen-Protokoll.
 * Eine gleichzeitige Wiederholung wartet am Unique-Index, bis die erste Ausführung committet — und
 * bekommt dann deren Antwort — oder zurückrollt — und führt dann selbst aus.
 *
 * <p>Beide geschützten Befehle antworten mit {@code 201}; der Status wird trotzdem abgelegt, damit
 * die Ablage für sich lesbar bleibt.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class IdempotencyGuard {

  /** Status beider geschützter Befehle ({@code POST /items}, {@code POST /items/{id}/comments}). */
  static final int CREATED = 201;

  private final IdempotencyRecordStore store;
  private final Clock clock;

  public IdempotencyGuard(IdempotencyRecordStore store, Clock clock) {
    this.store = store;
    this.clock = clock;
  }

  /** Führt einen Befehl mit Antwortrumpf höchstens einmal je Projekt und Schlüssel aus. */
  public <T> T execute(
      long projectId, String key, String endpoint, Class<T> type, Supplier<T> action) {
    return executeOrEmpty(projectId, key, endpoint, type, action)
        .orElseThrow(() -> new IllegalStateException("Abgelegte Antwort ohne Rumpf: " + endpoint));
  }

  /**
   * Wie {@link #execute}, für einen Befehl, der früher ohne Rumpf antwortete (Issue #2503).
   *
   * @return die Antwort; leer, wenn die abgelegte Ausführung noch aus einer Fassung ohne Rumpf
   *     stammt — die Wiederholung antwortet dann wie jene
   */
  public <T> Optional<T> executeOrEmpty(
      long projectId, String key, String endpoint, Class<T> type, Supplier<T> action) {
    IdempotencyKey id = new IdempotencyKey(projectId, key);
    if (store.claim(id, endpoint, clock.instant())) {
      T result = action.get();
      store.complete(id, CREATED, result);
      return Optional.of(result);
    }
    return Optional.ofNullable(storedFor(id, endpoint).body())
        .map(body -> store.decode(id, body, type));
  }

  /** Die abgelegte Ausführung — sofern sie zu demselben Befehl gehört. */
  private Stored storedFor(IdempotencyKey id, String endpoint) {
    Stored stored = store.load(id);
    if (!stored.endpoint().equals(endpoint)) {
      throw new IdempotencyKeyReusedException(id.value(), stored.endpoint());
    }
    return stored;
  }
}
