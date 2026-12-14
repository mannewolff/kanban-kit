package org.mwolff.manban.card.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.card.domain.CardActivityOrigin;

/**
 * Port für die Herkunft der aktuell handelnden Identität (Issue #517). Die Application-Schicht darf
 * den Spring-Sicherheitskontext nicht lesen (HTTP-Semantik); die Implementierung lebt im
 * Web-Adapter — dasselbe Muster wie {@code UserLookup} (#460).
 *
 * <p>Außerhalb eines authentifizierten Requests (Tests, interne Aufrufe) liefert der Port {@link
 * ActorStamp#unknown()} — die Aktivität wird dann wie ein Alt-Eintrag ohne Herkunft gespeichert.
 */
@FunctionalInterface
public interface ActorContext {

  /** Herkunfts-Stempel des aktuellen Aufrufs; nie {@code null}. */
  ActorStamp current();

  /**
   * Herkunfts-Stempel eines Aktivitätseintrags. {@code origin} und {@code tokenName} sind
   * server-verifiziert (Authority bzw. Token-Bindung), {@code agent} ist eine Client-Selbstauskunft
   * (Header {@code X-Agent-Model}) — sie dürfen in der Darstellung nicht gleich behandelt werden.
   *
   * <p>{@code laufStart} ist wie {@code agent} eine Client-Selbstauskunft: der {@code startedAt}
   * des Nachtlaufs aus dem Header {@code Laufkennung.HEADER} (Issue #1426, Plan #1423 A4), gesetzt
   * nur bei Token-Herkunft. Er ordnet eine Aktivität einem Lauf zu, beweist aber nichts.
   *
   * <p>{@code appZugang} ist wieder server-verifiziert: Der Wert stammt aus der Token-Auflösung,
   * die Herkunft bleibt {@code TOKEN} (Plan #2100, E3). Allein {@link FreigabeLabels#pruefeEinzeln}
   * und der Verlaufseintrag in {@link LabelService} werten ihn aus.
   *
   * <p>{@code kitZugang} ist ebenfalls server-verifiziert und stammt aus der Token-Auflösung: Der
   * Zugang gehört dem Kit (Issue #2316, Plan #2310 E3). Seine Art bleibt {@link #ZUGANG_STANDARD};
   * der Kommentar wertet das Merkmal für {@code vonKi} aus.
   */
  record ActorStamp(
      @Nullable CardActivityOrigin origin,
      @Nullable String tokenName,
      @Nullable String agent,
      @Nullable Instant laufStart,
      boolean appZugang,
      boolean kitZugang) {

    /** Art eines gewöhnlichen Projekt-Zugangs, etwa des Rechenzentrums (Plan #2206, E6). */
    public static final String ZUGANG_STANDARD = "STANDARD";

    /** Art des Zugangs der Desktop-App eines Menschen (Plan #2206, E6). */
    public static final String ZUGANG_APP = "APP";

    private static final ActorStamp UNKNOWN = new ActorStamp(null, null, null, null);

    /** Ohne Merkmal des Kits: die Parameterliste vor Issue #2316. */
    public ActorStamp(
        @Nullable CardActivityOrigin origin,
        @Nullable String tokenName,
        @Nullable String agent,
        @Nullable Instant laufStart,
        boolean appZugang) {
      this(origin, tokenName, agent, laufStart, appZugang, false);
    }

    /** Die bisherige Parameterliste, damit Aufrufer unverändert bleiben (Plan #2100, E3). */
    public ActorStamp(
        @Nullable CardActivityOrigin origin,
        @Nullable String tokenName,
        @Nullable String agent,
        @Nullable Instant laufStart) {
      this(origin, tokenName, agent, laufStart, false);
    }

    /** Kein authentifizierter Kontext — alle Felder leer, Speicherung wie ein Alt-Eintrag. */
    public static ActorStamp unknown() {
      return UNKNOWN;
    }

    /**
     * Konstantenname der Herkunft ({@code SESSION}, {@code TOKEN}) oder {@code null} ohne Herkunft
     * — für Module, die {@code card.domain} nicht berühren dürfen (Issue #1620).
     */
    public @Nullable String originName() {
      return origin == null ? null : origin.name();
    }

    /**
     * Art des Zugangs bei Herkunft {@code TOKEN}: {@link #ZUGANG_APP} für den Zugang der App, sonst
     * {@link #ZUGANG_STANDARD} — auch, wenn die Art des Tokens unbekannt ist; ohne Token {@code
     * null} (Issue #2208, Plan #2206 E6).
     */
    public @Nullable String zugangArt() {
      if (origin != CardActivityOrigin.TOKEN) {
        return null;
      }
      return appZugang ? ZUGANG_APP : ZUGANG_STANDARD;
    }
  }
}
