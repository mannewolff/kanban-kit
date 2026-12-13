package org.mwolff.manban.accesstoken.application;

import org.jspecify.annotations.Nullable;

/**
 * Auflösungsergebnis eines eingehenden {@code X-Kanban-Token}: der Besitzer plus die optionale
 * Projekt-/Board-Bindung. Wird vom {@code PatAuthenticationFilter} an die Authentication-{@code
 * details} gehängt, damit die Kanban-Compat-API (#45) das gebundene Board ohne zweiten Token-Lookup
 * kennt.
 *
 * @param userId Besitzer des Tokens
 * @param tokenId technische Token-ID
 * @param projectId gebundenes Projekt; {@code null} = ungebundenes Token
 * @param boardId gebundenes Board; {@code null} = ungebundenes Token
 * @param tokenName Anzeigename des Tokens ({@code AccessToken.displayName}) — für die
 *     Herkunfts-Kennzeichnung im Aktivitätsverlauf (Issue #517), ohne zweiten Token-Lookup
 * @param appZugang ob das Token der Zugang der Desktop-App ist (Plan #2100, E3)
 * @param kitZugang ob das Token ein Zugang des Kits ist (Issue #2313, Plan #2310 E1); sein Name
 *     steht in {@code tokenName}
 * @param pruefZugang ob das Token ein Zugang der Prüfung im Build-Dienst ist (Issue #2364, Plan
 *     #2363 E8); der {@code PruefZugangFilter} begrenzt ihn auf vier Aufrufe
 */
public record KanbanPrincipal(
    long userId,
    long tokenId,
    @Nullable Long projectId,
    @Nullable Long boardId,
    String tokenName,
    boolean appZugang,
    boolean kitZugang,
    boolean pruefZugang) {

  /** Ohne Merkmal der Prüfung: die Parameterliste vor Issue #2364. */
  public KanbanPrincipal(
      long userId,
      long tokenId,
      @Nullable Long projectId,
      @Nullable Long boardId,
      String tokenName,
      boolean appZugang,
      boolean kitZugang) {
    this(userId, tokenId, projectId, boardId, tokenName, appZugang, kitZugang, false);
  }

  /** Ohne Merkmal des Kits: die Parameterliste vor Issue #2313. */
  public KanbanPrincipal(
      long userId,
      long tokenId,
      @Nullable Long projectId,
      @Nullable Long boardId,
      String tokenName,
      boolean appZugang) {
    this(userId, tokenId, projectId, boardId, tokenName, appZugang, false);
  }

  /** Die bisherige Parameterliste, damit Aufrufer unverändert bleiben (Plan #2100, E3). */
  public KanbanPrincipal(
      long userId,
      long tokenId,
      @Nullable Long projectId,
      @Nullable Long boardId,
      String tokenName) {
    this(userId, tokenId, projectId, boardId, tokenName, false);
  }

  public boolean isBound() {
    return projectId != null && boardId != null;
  }
}
