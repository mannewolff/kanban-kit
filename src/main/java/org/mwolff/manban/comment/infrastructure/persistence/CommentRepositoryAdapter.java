package org.mwolff.manban.comment.infrastructure.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.mwolff.manban.comment.application.CommentRepository;
import org.mwolff.manban.comment.domain.Comment;
import org.mwolff.manban.comment.domain.LaufKommentar;
import org.springframework.stereotype.Component;

/** Adapter des {@link CommentRepository}-Ports auf Spring Data JPA. */
@Component
class CommentRepositoryAdapter implements CommentRepository {

  private final CommentJpaRepository jpa;

  CommentRepositoryAdapter(CommentJpaRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Comment save(Comment comment) {
    return toDomain(jpa.save(toEntity(comment)));
  }

  @Override
  public Optional<Comment> findById(long id) {
    return jpa.findById(id).map(CommentRepositoryAdapter::toDomain);
  }

  @Override
  public List<Comment> findByCardId(long cardId) {
    return jpa.findByCardIdOrderByCreatedAtAscIdAsc(cardId).stream()
        .map(CommentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public Optional<Comment> findByCardIdAndExternKennung(long cardId, String externKennung) {
    return jpa.findByCardIdAndExternKennung(cardId, externKennung)
        .map(CommentRepositoryAdapter::toDomain);
  }

  @Override
  public void deleteById(long id) {
    jpa.deleteById(id);
  }

  @Override
  public List<Comment> findLaufstaendeImProjekt(long projectId) {
    return jpa.findLaufstaendeImProjekt(projectId).stream()
        .map(CommentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Comment> findFirstMatchPerCardOnBoard(long projectId, long boardId, String q) {
    return jpa.findFirstMatchPerCardOnBoard(projectId, boardId, q).stream()
        .map(CommentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<LaufKommentar> findLaufKommentare(Collection<Long> cardIds, Instant von) {
    if (cardIds.isEmpty()) {
      return List.of();
    }
    return jpa.findLaufKommentare(cardIds, von);
  }

  @Override
  public List<Comment> findKettenKommentare(Collection<Long> cardIds) {
    if (cardIds.isEmpty()) {
      return List.of();
    }
    return jpa.findByCardIdInOrderByCreatedAtAscIdAsc(cardIds).stream()
        .map(CommentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public boolean existsKitKommentarImProjekt(long projectId, Collection<String> anfaenge) {
    return !anfaenge.isEmpty()
        && jpa.existsKitKommentarImProjekt(projectId, anfaenge.toArray(String[]::new));
  }

  private static CommentEntity toEntity(Comment c) {
    return new CommentEntity(
        c.id(),
        c.cardId(),
        c.authorUserId(),
        c.authorName(),
        c.body(),
        c.createdAt(),
        c.updatedAt(),
        c.laufStart(),
        c.origin(),
        c.tokenName(),
        c.agent(),
        c.vonHandGeaendertAm(),
        c.vonHandKopfzeile(),
        c.externKennung(),
        c.zugangArt(),
        c.vonKi(),
        c.verfasserBerechtigt());
  }

  private static Comment toDomain(CommentEntity e) {
    return new Comment(
        e.getId(),
        e.getCardId(),
        e.getAuthorUserId(),
        e.getAuthorName(),
        e.getBody(),
        e.getCreatedAt(),
        e.getUpdatedAt(),
        e.getLaufStart(),
        e.getOrigin(),
        e.getTokenName(),
        e.getAgent(),
        e.getVonHandGeaendertAm(),
        e.getVonHandKopfzeile(),
        e.getExternKennung(),
        e.getZugangArt(),
        e.isVonKi(),
        e.isVerfasserBerechtigt());
  }
}
