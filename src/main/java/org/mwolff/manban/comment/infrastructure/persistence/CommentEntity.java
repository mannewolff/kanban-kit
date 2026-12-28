package org.mwolff.manban.comment.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** JPA-Abbildung der Tabelle {@code comment}. */
// PMD.TooManyFields: je Spalte der Tabelle ein Feld; mit der Berechtigung des Verfassers (Issue
// #2487) sind es 17.
// Eine Aufteilung in eingebettete Teile änderte nur die Abbildung, nicht die Tabelle.
@SuppressWarnings("PMD.TooManyFields")
@Entity
@Table(name = "comment")
class CommentEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private @Nullable Long id;

  @Column(name = "card_id", nullable = false)
  private Long cardId;

  @Column(name = "author_user_id")
  private @Nullable Long authorUserId;

  @Column(name = "author_name", nullable = false)
  private String authorName;

  @Column(name = "body", nullable = false)
  private String body;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  // Laufkennung des letzten Schreibers (Issue #1428); nullable, V47 ohne Backfill.
  @Column(name = "run_started_at")
  private @Nullable Instant laufStart;

  // Herkunft beim Anlegen (Issue #1620); nullable, V52 ohne Backfill.
  @Column(name = "origin")
  private @Nullable String origin;

  @Column(name = "token_name")
  private @Nullable String tokenName;

  @Column(name = "agent")
  private @Nullable String agent;

  // Änderung von Hand an einer Meldung des Kits (Issue #2109); nullable, V71 ohne Backfill.
  @Column(name = "von_hand_geaendert_am")
  private @Nullable Instant vonHandGeaendertAm;

  @Column(name = "von_hand_kopfzeile")
  private @Nullable String vonHandKopfzeile;

  // Kennung im fremden System eines gespiegelten Kommentars (Issue #2162); nullable, V76.
  @Column(name = "extern_kennung")
  private @Nullable String externKennung;

  // Absender beim Anlegen (Issue #2208); V78, Altzeilen leer bzw. false.
  @Column(name = "zugang_art")
  private @Nullable String zugangArt;

  @Column(name = "von_ki", nullable = false)
  private boolean vonKi;

  // Ob der letzte Schreiber entscheiden darf (Issue #2487); V90, Altzeilen false. Jedes UPDATE muss
  // die Spalte nennen (kein @DynamicUpdate, kein updatable = false): Fehlt sie bei neuem Text,
  // setzt die Datenbank false (V91, Issue #2489).
  @Column(name = "verfasser_berechtigt", nullable = false)
  private boolean verfasserBerechtigt;

  protected CommentEntity() {
    // für JPA
  }

  CommentEntity(
      @Nullable Long id,
      Long cardId,
      @Nullable Long authorUserId,
      String authorName,
      String body,
      Instant createdAt,
      Instant updatedAt,
      @Nullable Instant laufStart,
      @Nullable String origin,
      @Nullable String tokenName,
      @Nullable String agent,
      @Nullable Instant vonHandGeaendertAm,
      @Nullable String vonHandKopfzeile,
      @Nullable String externKennung,
      @Nullable String zugangArt,
      boolean vonKi,
      boolean verfasserBerechtigt) {
    this.id = id;
    this.cardId = cardId;
    this.authorUserId = authorUserId;
    this.authorName = authorName;
    this.body = body;
    this.createdAt = createdAt;
    this.updatedAt = updatedAt;
    this.laufStart = laufStart;
    this.origin = origin;
    this.tokenName = tokenName;
    this.agent = agent;
    this.vonHandGeaendertAm = vonHandGeaendertAm;
    this.vonHandKopfzeile = vonHandKopfzeile;
    this.externKennung = externKennung;
    this.zugangArt = zugangArt;
    this.vonKi = vonKi;
    this.verfasserBerechtigt = verfasserBerechtigt;
  }

  @Nullable Long getId() {
    return id;
  }

  Long getCardId() {
    return cardId;
  }

  @Nullable Long getAuthorUserId() {
    return authorUserId;
  }

  String getAuthorName() {
    return authorName;
  }

  String getBody() {
    return body;
  }

  Instant getCreatedAt() {
    return createdAt;
  }

  Instant getUpdatedAt() {
    return updatedAt;
  }

  @Nullable Instant getLaufStart() {
    return laufStart;
  }

  @Nullable String getOrigin() {
    return origin;
  }

  @Nullable String getTokenName() {
    return tokenName;
  }

  @Nullable String getAgent() {
    return agent;
  }

  @Nullable Instant getVonHandGeaendertAm() {
    return vonHandGeaendertAm;
  }

  @Nullable String getVonHandKopfzeile() {
    return vonHandKopfzeile;
  }

  @Nullable String getExternKennung() {
    return externKennung;
  }

  @Nullable String getZugangArt() {
    return zugangArt;
  }

  boolean isVonKi() {
    return vonKi;
  }

  boolean isVerfasserBerechtigt() {
    return verfasserBerechtigt;
  }
}
