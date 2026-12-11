package org.mwolff.manban.accesstoken.domain;

/** Art eines {@link AccessToken} (Plan #2100, E1). */
public enum AccessTokenArt {
  /** Gewöhnliches Token, gebunden oder ungebunden. */
  STANDARD,
  /** Board-gebundener Zugang der Desktop-App; je Board höchstens einer wirksam. */
  APP,
  /**
   * Zugang des Kits (Issue #2313, Plan #2310 E1): immer an ein Board gebunden, Inhaber ist das
   * technische Konto „Kit“, angelegt von Owner oder Admin des Projekts; je Board beliebig viele.
   */
  KIT
}
