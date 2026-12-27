package org.mwolff.manban.comment.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.auth.application.UserLookup;
import org.mwolff.manban.auth.application.UserSummary;
import org.mwolff.manban.card.application.ActorContext;
import org.mwolff.manban.card.application.ActorContext.ActorStamp;
import org.mwolff.manban.card.application.Anbietersicht;
import org.mwolff.manban.card.application.CardService;
import org.mwolff.manban.card.application.FremdKartenSchreiber.FremderAkteur;
import org.mwolff.manban.comment.domain.Comment;
import org.mwolff.manban.comment.domain.Kartenpruefung;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectAccessDeniedException;
import org.mwolff.manban.project.domain.Permission;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kommentar-Use-Cases. Anlegen erfordert COMMENT_CREATE. <b>Bearbeiten</b> darf nur der Autor
 * selbst (COMMENT_UPDATE; auch ein Admin/Owner nicht fremde Kommentare). <b>Löschen</b> ist
 * Moderation und nur Projekt-ADMIN/OWNER vorbehalten (COMMENT_DELETE).
 *
 * <p>Schreibsperre bei fremdem Board (Issue #2164, Plan #2152 A10): Anlegen, Ändern und Löschen
 * lehnen nach der Rechteprüfung mit {@link
 * org.mwolff.manban.project.application.FremdesBoardException} ab, wenn das Board des Projekts in
 * einem fremden System liegt. Allein der Spiegel-Schreibweg ({@link #spiegeln}, {@link
 * #spiegelGeloescht}) schreibt dann noch.
 *
 * <p>Absender (Issue #2208, Plan #2206 E6, E7): Jeder angelegte Kommentar hält die Art des Zugangs
 * fest und ob er ein Beitrag der KI ist. Einen Kommentar, dessen Kopf eine Antwort ist, weisen
 * Anlegen und Ändern über einen gewöhnlichen Zugang ({@code STANDARD}) ab — das Rechenzentrum
 * antwortet sich nicht selbst und gibt nichts frei.
 *
 * <p>Berechtigung des Verfassers (Issue #2487): Anlegen und Ändern halten fest, ob der Schreiber
 * entscheiden darf ({@link #darfEntscheiden}). Das Kit wertet danach aus, wessen Antwort zählt.
 *
 * <p>Störungen beim Anbieter (Issue #2214, Plan #2206 E2): Ohne das Recht {@link
 * Permission#REPAIR_READ} enden Lesen, Anlegen und Ändern an einer verborgenen Karte wie an einer
 * unbekannten ({@link Anbietersicht#requireSichtbar}), und die Listen lassen Kommentare verborgener
 * Karten und nicht grüne Kartenprüfungen ({@link Kartenpruefung#istVerborgen}) aus.
 */
// PMD.CouplingBetweenObjects: Der Dienst ist die eine Stelle, die Kommentare mit Rechten, Herkunft,
// Absender, fremdem Board und der Sicht des Anbieters (Issue #2214) verbindet; aufgeteilt läge
// die Rechteprüfung eines Kommentars an zwei Orten.
@SuppressWarnings("PMD.CouplingBetweenObjects")
@Service
public class CommentService {

  private static final String UNBEKANNT = "Unbekannt";

  /** Herkunft eines Aufrufs mit Anmeldung im Browser, siehe {@link ActorStamp#originName}. */
  private static final String HERKUNFT_SITZUNG = "SESSION";

  private final CommentRepository comments;
  private final CardService cardService;
  private final PermissionChecker permissions;
  private final UserLookup users;
  private final ActorContext actor;
  private final Clock clock;
  private final BoardQuelle boardQuelle;
  private final Anbietersicht anbieter;

  public CommentService(
      CommentRepository comments,
      CardService cardService,
      PermissionChecker permissions,
      UserLookup users,
      ActorContext actor,
      Clock clock,
      BoardQuelle boardQuelle,
      Anbietersicht anbieter) {
    this.comments = comments;
    this.cardService = cardService;
    this.permissions = permissions;
    this.users = users;
    this.actor = actor;
    this.clock = clock;
    this.boardQuelle = boardQuelle;
    this.anbieter = anbieter;
  }

  /** Legt einen Kommentar ohne Laufkennung an — der Session-Weg (Plan #1423, A3). */
  @Transactional
  public CommentView create(long userId, long cardId, String body) {
    return anlegen(userId, cardId, body, null);
  }

  /**
   * Legt einen Kommentar an und hält die Laufkennung des Schreibers fest (Issue #1428).
   *
   * @param laufStart Laufkennung aus dem Header {@code X-Night-Run}; {@code null} ohne Ausweis
   */
  @Transactional
  public CommentView create(long userId, long cardId, String body, @Nullable Instant laufStart) {
    return anlegen(userId, cardId, body, laufStart);
  }

  /**
   * Lehnt ab, wenn das Projekt ein fremdes Board hat (Issue #2164): für Wege, die vor dem Anlegen
   * eines Kommentars erst lesen, etwa die Antwort auf eine Rückfrage (Plan #2206 E15). Wie beim
   * Anlegen gehört der Aufruf hinter die Rechteprüfung des Aufrufers.
   *
   * @throws org.mwolff.manban.project.application.FremdesBoardException bei fremdem Board
   */
  public void pruefeSchreibbar(long projectId) {
    boardQuelle.pruefeSchreibbar(projectId);
  }

  private CommentView anlegen(long userId, long cardId, String body, @Nullable Instant laufStart) {
    long projectId = cardService.requireProjectId(cardId);
    permissions.require(userId, projectId, Permission.COMMENT_CREATE);
    anbieter.requireSichtbar(userId, cardId);
    boardQuelle.pruefeSchreibbar(projectId);
    // Herkunft aus derselben Quelle wie der Verlauf (Issue #1620, A4); ohne Stempel bleibt sie
    // leer — unbekannt, nicht geraten (A6).
    ActorStamp stamp = actor.current();
    pruefeKeineAntwortDesRechenzentrums(stamp, body);
    String authorName = users.findById(userId).map(UserSummary::displayName).orElse(UNBEKANNT);
    Instant now = clock.instant();
    String zugangArt = stamp.zugangArt();
    // Der Absender entscheidet, nicht eine Zeile im Text (Kriterium 11, E6). Der Zugang des Kits
    // ist der Art nach gewöhnlich und stets ein Beitrag der KI (Issue #2316, Plan #2310 E3).
    boolean vonKi =
        ActorStamp.ZUGANG_STANDARD.equals(zugangArt)
            && (stamp.kitZugang() || permissions.istEchterOwnerOderAdmin(userId, projectId));
    Comment saved =
        comments.save(
            new Comment(
                null,
                cardId,
                userId,
                authorName,
                body,
                now,
                now,
                laufStart,
                stamp.originName(),
                stamp.tokenName(),
                stamp.agent(),
                null,
                null,
                null,
                zugangArt,
                vonKi,
                darfEntscheiden(stamp, userId, projectId)));
    return view(saved, new KitKonten());
  }

  /**
   * Ob der Schreiber entscheiden darf (Issue #2487): angemeldet im Browser und mit eigener Rolle
   * OWNER, ADMIN oder CUSTOMER im Projekt, derselbe Maßstab wie für den Zugang der App. Über einen
   * Zugang, auch den der App, und ohne bekannte Herkunft nie.
   */
  private boolean darfEntscheiden(ActorStamp stamp, long userId, long projectId) {
    return HERKUNFT_SITZUNG.equals(stamp.originName())
        && permissions.istEchterAppInhaber(userId, projectId);
  }

  /**
   * Weist einen Kommentar ab, dessen Kopf eine Antwort ist ({@link Comment#kopfIstAntwort}), wenn
   * er über einen gewöhnlichen Zugang kommt (E7).
   */
  private static void pruefeKeineAntwortDesRechenzentrums(ActorStamp stamp, String body) {
    if (ActorStamp.ZUGANG_STANDARD.equals(stamp.zugangArt()) && Comment.kopfIstAntwort(body)) {
      throw new ProjectAccessDeniedException();
    }
  }

  /**
   * Der Spiegel-Schreibweg für Kommentare eines fremden Boards (Issue #2162, Plan #2152 A1, A11,
   * A19): Eine noch nicht übernommene Notiz wird angelegt, Herkunft {@code TOKEN}, wenn das
   * Kit-Konto sie schrieb, sonst {@code SESSION}; eine schon übernommene bekommt den Text und die
   * Änderungszeit aus dem fremden System. Liegt die Änderungszeit einer Meldung des Kits nach ihrer
   * Anlage, ist sie als von Hand geändert gekennzeichnet. Eine unveränderte Notiz bleibt unberührt.
   *
   * <p>Ohne Rechteprüfung: Es schreibt kein Mensch, sondern der Abgleich mit dem fremden System —
   * und nur in eine Karte eines Projekts, dessen Board dort liegt.
   *
   * @throws IllegalStateException wenn das Projekt der Karte kein fremdes Board hat
   */
  @Transactional
  public void spiegeln(long cardId, SpiegelNotiz notiz) {
    pruefeFremd(cardId);
    Optional<Comment> vorhanden = comments.findByCardIdAndExternKennung(cardId, notiz.kennung());
    if (vorhanden.isEmpty()) {
      String autor = notiz.autor().name();
      comments.save(
          Comment.gespiegelt(
              cardId,
              notiz.kennung(),
              autor == null ? UNBEKANNT : autor,
              notiz.text(),
              notiz.angelegtAm(),
              notiz.geaendertAm(),
              notiz.autor().kitKonto()));
      return;
    }
    Comment bisher = vorhanden.get();
    if (bisher.body().equals(notiz.text()) && bisher.updatedAt().equals(notiz.geaendertAm())) {
      return;
    }
    comments.save(bisher.withSpiegelText(notiz.text(), notiz.geaendertAm()));
  }

  /**
   * Eine Notiz fehlt im fremden System (Issue #2162, Plan #2152 A19): Eine Meldung des Kits bleibt
   * stehen und wird als von Hand geändert gekennzeichnet; jeder andere Kommentar und eine noch
   * nicht übernommene Kennung bleiben unberührt. Ohne Rechteprüfung wie {@link #spiegeln}.
   *
   * @param zeitpunkt wann der Spiegel das Fehlen festgestellt hat
   * @throws IllegalStateException wenn das Projekt der Karte kein fremdes Board hat
   */
  @Transactional
  public void spiegelGeloescht(long cardId, String kennung, Instant zeitpunkt) {
    pruefeFremd(cardId);
    comments
        .findByCardIdAndExternKennung(cardId, kennung)
        .ifPresent(
            bisher -> {
              Comment gekennzeichnet = bisher.alsImFremdenSystemGeloescht(zeitpunkt);
              if (!gekennzeichnet.equals(bisher)) {
                comments.save(gekennzeichnet);
              }
            });
  }

  /**
   * Kennzeichnet jede gespiegelte Notiz der Karte, deren Kennung im fremden System fehlt, wie
   * {@link #spiegelGeloescht} (Issue #2167, Plan #2152 A19): Eine Meldung des Kits bleibt stehen
   * und gilt als von Hand geändert, jeder andere Kommentar bleibt unberührt. Ohne Rechteprüfung wie
   * {@link #spiegeln}.
   *
   * @param vorhanden die Kennungen der Notizen, die das fremde System an der Karte noch hat
   * @param zeitpunkt wann der Spiegel das Fehlen festgestellt hat
   * @throws IllegalStateException wenn das Projekt der Karte kein fremdes Board hat
   */
  @Transactional
  public void spiegelFehlendeKennzeichnen(
      long cardId, Collection<String> vorhanden, Instant zeitpunkt) {
    pruefeFremd(cardId);
    for (Comment bisher : comments.findByCardId(cardId)) {
      if (bisher.externKennung() != null && !vorhanden.contains(bisher.externKennung())) {
        Comment gekennzeichnet = bisher.alsImFremdenSystemGeloescht(zeitpunkt);
        if (!gekennzeichnet.equals(bisher)) {
          comments.save(gekennzeichnet);
        }
      }
    }
  }

  /**
   * Entfernt die gespiegelten Kommentare der Karte mit diesen Kennungen endgültig, weil die Notizen
   * im fremden System intern sind (Issue #2200): Der Zugang des Spiegels darf dort mehr lesen als
   * ein Mitglied des Projekts. Anders als bei einer gelöschten Notiz ({@link #spiegelGeloescht})
   * bleibt auch eine Meldung des Kits nicht stehen. Eine nicht übernommene Kennung ist kein Fehler.
   * Ohne Rechteprüfung wie {@link #spiegeln}.
   *
   * @param kennungen Kennungen der internen Notizen im fremden System
   * @throws IllegalStateException wenn das Projekt der Karte kein fremdes Board hat
   */
  @Transactional
  public void spiegelVertraulicheEntfernen(long cardId, Collection<String> kennungen) {
    if (kennungen.isEmpty()) {
      return;
    }
    pruefeFremd(cardId);
    for (String kennung : kennungen) {
      comments
          .findByCardIdAndExternKennung(cardId, kennung)
          .ifPresent(kommentar -> comments.deleteById(kommentar.requireId()));
    }
  }

  private void pruefeFremd(long cardId) {
    long projectId = cardService.requireProjectId(cardId);
    if (!boardQuelle.istFremd(projectId)) {
      throw new IllegalStateException(
          "Der Spiegel schreibt nur in ein Projekt mit fremdem Board (Projekt " + projectId + ")");
    }
  }

  /**
   * Die Kommentare der Karte. Ohne {@link Permission#REPAIR_READ} endet eine verborgene Karte wie
   * eine unbekannte, und nicht grüne Kartenprüfungen fehlen (Issue #2214).
   */
  @Transactional(readOnly = true)
  public List<CommentView> list(long userId, long cardId) {
    long projectId = cardService.requireProjectId(cardId);
    permissions.requireMembership(userId, projectId);
    anbieter.requireSichtbar(userId, cardId);
    boolean stoerungen = anbieter.siehtStoerungen(userId, projectId);
    KitKonten kitKonten = new KitKonten();
    return comments.findByCardId(cardId).stream()
        .filter(c -> stoerungen || !Kartenpruefung.istVerborgen(c.body()))
        .map(c -> view(c, kitKonten))
        .toList();
  }

  /**
   * Die Kommentare mehrerer Karten eines Projekts je Karte, in einem Zugriff (Issue #2216, Plan
   * #2206 E14) — für „wartet auf dich“, das die Rückfragen aller Karten eines Projekts auswertet.
   * Reihenfolge je Karte wie {@link #list}; Karten ohne sichtbaren Kommentar fehlen. Ohne {@link
   * Permission#REPAIR_READ} fehlen Kommentare verborgener Karten und nicht grüne Kartenprüfungen.
   *
   * <p>Verlangt die Mitgliedschaft im Projekt. Die Zugehörigkeit der Karten zum Projekt prüft der
   * Aufrufer: Die IDs stammen aus einer rechtegeprüften Abfrage der Karten dieses Projekts.
   */
  @Transactional(readOnly = true)
  public Map<Long, List<CommentView>> listJeKarte(
      long userId, long projectId, Collection<Long> cardIds) {
    permissions.requireMembership(userId, projectId);
    boolean stoerungen = anbieter.siehtStoerungen(userId, projectId);
    Set<Long> verborgeneKarten = anbieter.verborgeneKartenIds(userId, projectId);
    Map<Long, List<CommentView>> jeKarte = new LinkedHashMap<>();
    KitKonten kitKonten = new KitKonten(users.systemkontoId());
    comments.findKettenKommentare(cardIds).stream()
        .filter(c -> !verborgen(stoerungen, verborgeneKarten, c.cardId(), c.body()))
        .forEach(
            c ->
                jeKarte
                    .computeIfAbsent(c.cardId(), k -> new ArrayList<>())
                    .add(view(c, kitKonten)));
    return jeKarte;
  }

  /**
   * Ob der Kommentar dem Aufrufer verborgen bleibt: an einer verborgenen Karte oder eine nicht
   * grüne Kartenprüfung.
   *
   * @param verborgeneKarten aus {@link Anbietersicht#verborgeneKartenIds}; leer, wenn der Aufrufer
   *     Störungen sieht
   */
  private static boolean verborgen(
      boolean stoerungen, Set<Long> verborgeneKarten, long cardId, String body) {
    return !stoerungen && (verborgeneKarten.contains(cardId) || Kartenpruefung.istVerborgen(body));
  }

  /** Ändert einen Kommentar ohne Laufkennung — der Session-Weg (Plan #1423, A3). */
  @Transactional
  public CommentView update(long userId, long commentId, String body) {
    return aendern(userId, commentId, body, null);
  }

  /**
   * Ändert einen Kommentar und überschreibt seine Laufkennung mit der des aktuellen Schreibers,
   * auch mit {@code null} (Issue #1428, Plan #1423 E3): Der Laufstand gehört dem letzten Schreiber.
   */
  @Transactional
  public CommentView update(long userId, long commentId, String body, @Nullable Instant laufStart) {
    return aendern(userId, commentId, body, laufStart);
  }

  private CommentView aendern(
      long userId, long commentId, String body, @Nullable Instant laufStart) {
    Comment comment = comments.findById(commentId).orElseThrow(CommentNotFoundException::new);
    long projectId = cardService.requireProjectId(comment.cardId());
    permissions.require(userId, projectId, Permission.COMMENT_UPDATE);
    anbieter.requireSichtbar(userId, comment.cardId());
    boardQuelle.pruefeSchreibbar(projectId);
    // Bearbeiten darf nur der Autor selbst — auch ein Admin/Owner nicht fremde Kommentare.
    Long author = comment.authorUserId();
    if (author == null || author != userId) {
      throw new ProjectAccessDeniedException();
    }
    ActorStamp stamp = actor.current();
    pruefeKeineAntwortDesRechenzentrums(stamp, body);
    return view(
        comments.save(
            comment.withBody(
                body,
                laufStart,
                stamp.originName(),
                clock.instant(),
                darfEntscheiden(stamp, userId, projectId))),
        new KitKonten());
  }

  @Transactional
  public void delete(long userId, long commentId) {
    Comment comment = comments.findById(commentId).orElseThrow(CommentNotFoundException::new);
    // Löschen ist Moderation: nur Projekt-ADMIN/OWNER (COMMENT_DELETE), nicht der Autor allein.
    long projectId = cardService.requireProjectId(comment.cardId());
    permissions.require(userId, projectId, Permission.COMMENT_DELETE);
    boardQuelle.pruefeSchreibbar(projectId);
    comments.deleteById(comment.requireId());
  }

  /**
   * Die Laufstand-Kommentare des Projekts, je Karte einer (Issue #1373, Plan #1372 E5): Karte, Text
   * und Laufkennung des letzten Schreibers (Issue #1428), <b>kein</b> {@code updatedAt} — {@link
   * #update} schreibt ihn nicht fort, und das Kit ersetzt den Laufstand über genau diesen Weg (A1).
   *
   * <p>Ohne Rechteprüfung: Vertrag für das Modul {@code nightrun}, das die Projekt-Rolle vor dem
   * Aufruf selbst prüft — wie {@code CardRunQueryService#existingCardNumbers}.
   */
  @Transactional(readOnly = true)
  public List<LaufstandView> laufstaendeImProjekt(long projectId) {
    return comments.findLaufstaendeImProjekt(projectId).stream()
        .map(c -> new LaufstandView(c.cardId(), c.body(), c.laufStart()))
        .toList();
  }

  /**
   * Die Kommentare der Karten, deren letzter Schreiber ein Lauf ab {@code von} war (Issue #1755,
   * Plan #1752 E5): je Kommentar Karte und Laufkennung, <b>kein</b> Text. Maßgeblich ist die
   * Laufkennung, nicht der Erstellzeitpunkt — {@link #update} ersetzt sie beim Laufstand und lässt
   * {@code createdAt} stehen.
   *
   * <p>Ohne Rechteprüfung wie {@link #laufstaendeImProjekt}.
   */
  @Transactional(readOnly = true)
  public List<LaufKommentarView> laufKommentare(Collection<Long> cardIds, Instant von) {
    return comments.findLaufKommentare(cardIds, von).stream()
        .map(k -> new LaufKommentarView(k.cardId(), k.laufStart()))
        .toList();
  }

  /**
   * Die Kommentare der Karten mit Herkunft und Hand-Marke für die Entscheidungskette (Issue #2109,
   * Plan #2108 E3, E4), chronologisch. Ohne {@link Permission#REPAIR_READ} fehlen Kommentare
   * verborgener Karten und nicht grüne Kartenprüfungen (Issue #2214).
   *
   * <p>Ohne Prüfung der Mitgliedschaft: Vertrag für die Kette, die das Leserecht vor dem Aufruf
   * selbst prüft und die Karten auf das Projekt der geöffneten Karte begrenzt.
   *
   * @param projectId Projekt der geöffneten Karte; nach ihm richtet sich das Recht auf Störungen
   */
  @Transactional(readOnly = true)
  public List<KettenKommentarView> kettenKommentare(
      long userId, long projectId, Collection<Long> cardIds) {
    boolean stoerungen = anbieter.siehtStoerungen(userId, projectId);
    Set<Long> verborgeneKarten = anbieter.verborgeneKartenIds(userId, projectId);
    KitKonten kitKonten = new KitKonten();
    return comments.findKettenKommentare(cardIds).stream()
        .filter(c -> !verborgen(stoerungen, verborgeneKarten, c.cardId(), c.body()))
        .map(
            c ->
                new KettenKommentarView(
                    c.requireId(),
                    c.cardId(),
                    c.authorName(),
                    c.body(),
                    c.createdAt(),
                    c.origin(),
                    c.tokenName(),
                    c.agent(),
                    c.vonHandGeaendertAm(),
                    c.vonHandKopfzeile(),
                    kitKonten.ist(c.authorUserId())))
        .toList();
  }

  /**
   * Ob das Projekt einen Kommentar mit Herkunft {@code TOKEN} und einem der festen Anfänge des Kits
   * trägt (Issue #2109, Plan #2108 E6).
   *
   * <p>Ohne Rechteprüfung wie {@link #kettenKommentare}.
   *
   * @param anfaenge die festen Anfänge, wörtlich
   */
  @Transactional(readOnly = true)
  public boolean projektTraegtKitKommentar(long projectId, Collection<String> anfaenge) {
    return comments.existsKitKommentarImProjekt(projectId, anfaenge);
  }

  /**
   * Je Karte des Boards der erste Kommentar, der den Suchbegriff enthält (Plan #1574, E3, E16) —
   * für die Textsuche der Kanban-Strecke. Erfordert Projekt-Mitgliedschaft (Leserecht); die Abfrage
   * bleibt auf Karten dieses Projekts und Boards ohne Papierkorb begrenzt, sodass ein Board eines
   * anderen Projekts nichts liefert. Ohne {@link Permission#REPAIR_READ} fehlen Treffer an
   * verborgenen Karten und in nicht grünen Kartenprüfungen (Issue #2214).
   *
   * @param q Suchbegriff, getrimmt und nicht leer
   */
  @Transactional(readOnly = true)
  public List<KommentarTrefferView> trefferAufBoard(
      long userId, long projectId, long boardId, String q) {
    permissions.requireMembership(userId, projectId);
    boolean stoerungen = anbieter.siehtStoerungen(userId, projectId);
    Set<Long> verborgeneKarten = anbieter.verborgeneKartenIds(userId, projectId);
    return comments.findFirstMatchPerCardOnBoard(projectId, boardId, q).stream()
        .filter(c -> !verborgen(stoerungen, verborgeneKarten, c.cardId(), c.body()))
        .map(c -> new KommentarTrefferView(c.cardId(), c.requireId(), c.body()))
        .toList();
  }

  /**
   * Merkt sich je Autor, ob er das Kit-Konto ist (Issue #2316, Plan #2310 E3): beim Lesen bestimmt,
   * je Autor genau ein Nachschlagen. Am Anzeigenamen hängt es nie — ein Mensch namens „Kit“ bekommt
   * das Kennzeichen nicht.
   *
   * <p>Für Sammelabfragen über viele Karten gibt es die vorgeladene Form (Issue #2468): Sie kennt
   * die ID des einen Kit-Kontos vorab und schlägt keinen Autor mehr einzeln nach, damit die Zahl
   * der Abfragen nicht mit der Zahl der Autoren wächst.
   */
  private final class KitKonten {

    private final Map<Long, Boolean> bekannt = new HashMap<>();

    private final boolean vorgeladen;

    private final Optional<Long> systemkonto;

    /** Schlägt je Autor einmal nach. */
    KitKonten() {
      this.vorgeladen = false;
      this.systemkonto = Optional.empty();
    }

    /**
     * Kennt das Kit-Konto vorab und schlägt nichts mehr nach.
     *
     * @param systemkonto die ID des Kit-Kontos; leer, solange es keines gibt
     */
    KitKonten(Optional<Long> systemkonto) {
      this.vorgeladen = true;
      this.systemkonto = systemkonto;
    }

    boolean ist(@Nullable Long authorUserId) {
      if (authorUserId == null) {
        return false;
      }
      if (vorgeladen) {
        return systemkonto.filter(authorUserId::equals).isPresent();
      }
      return bekannt.computeIfAbsent(authorUserId, users::istSystemkonto);
    }
  }

  private CommentView view(Comment c, KitKonten kitKonten) {
    return new CommentView(
        c.requireId(),
        c.cardId(),
        c.authorUserId(),
        c.authorName(),
        c.body(),
        c.createdAt(),
        c.updatedAt(),
        c.origin(),
        c.tokenName(),
        c.agent(),
        c.zugangArt(),
        c.vonKi(),
        kitKonten.ist(c.authorUserId()),
        c.verfasserBerechtigt());
  }

  /** Kommentardarstellung. */
  @Schema(description = "Ein Kommentar an einer Karte.")
  public record CommentView(
      @Schema(description = "Interne ID des Kommentars.", example = "455") Long id,
      @Schema(description = "Interne ID der Karte.", example = "812") Long cardId,
      @Schema(
              description =
                  "Benutzer-ID des Autors; null, wenn kein Benutzer als Autor festgehalten ist.",
              example = "7")
          @Nullable Long authorUserId,
      @Schema(description = "Anzeigename des Autors beim Anlegen.", example = "Erika Muster")
          String authorName,
      @Schema(description = "Text in Markdown.", example = "Sieht gut aus, bitte noch testen.")
          String body,
      @Schema(description = "Zeitpunkt der Anlage.") Instant createdAt,
      @Schema(description = "Zeitpunkt der letzten Änderung.") Instant updatedAt,
      @Schema(
              description =
                  "Herkunft beim Anlegen: SESSION (Oberfläche) oder TOKEN (Projekt-Zugang); null,"
                      + " wenn sie unbekannt ist.",
              example = "TOKEN")
          @Nullable String origin,
      @Schema(
              description = "Name des Projekt-Zugangs bei Herkunft TOKEN; sonst null.",
              example = "kit-nacht")
          @Nullable String tokenName,
      @Schema(
              description =
                  "Modell-Selbstauskunft des Werkzeugs (Header X-Agent-Model); null ohne Angabe.",
              example = "claude-opus-5-5")
          @Nullable String agent,
      @Schema(
              description =
                  "Art des Zugangs beim Anlegen: STANDARD (gewöhnlicher Projekt-Zugang) oder APP"
                      + " (Zugang der Desktop-App); null bei der Oberfläche und älteren"
                      + " Kommentaren.",
              example = "STANDARD")
          @Nullable String zugangArt,
      @Schema(
              description =
                  "Ob der Kommentar ein Beitrag der KI ist: angelegt über einen STANDARD-Zugang,"
                      + " dessen Inhaber dabei Owner oder Admin des Projekts war, oder über einen"
                      + " Zugang des Kits.",
              example = "false")
          boolean vonKi,
      @Schema(
              description =
                  "Ob ein Zugang des Kits den Kommentar schrieb, vom Leitstand geprüft; der Name"
                      + " des Zugangs steht dann in tokenName, zugangArt bleibt STANDARD.",
              example = "false")
          boolean kitZugang,
      @Schema(
              description =
                  "Ob der Verfasser entscheiden darf: true, wenn er den Text angemeldet im"
                      + " Browser geschrieben hat und dabei mit eigener Rolle Kunde, Admin oder"
                      + " Owner des Projekts war. Nach einer Änderung gilt der Wert dem letzten"
                      + " Schreiber; ein späterer Verlust der Rolle ändert ihn nicht. Kommentare"
                      + " über einen Zugang, auch den der Desktop-App, und ältere Kommentare"
                      + " tragen false.",
              example = "true")
          boolean verfasserBerechtigt) {

    /** Ein Kommentar, dessen Verfasser nicht entscheiden darf: die Parameterliste vor #2487. */
    public CommentView(
        Long id,
        Long cardId,
        @Nullable Long authorUserId,
        String authorName,
        String body,
        Instant createdAt,
        Instant updatedAt,
        @Nullable String origin,
        @Nullable String tokenName,
        @Nullable String agent,
        @Nullable String zugangArt,
        boolean vonKi,
        boolean kitZugang) {
      this(
          id,
          cardId,
          authorUserId,
          authorName,
          body,
          createdAt,
          updatedAt,
          origin,
          tokenName,
          agent,
          zugangArt,
          vonKi,
          kitZugang,
          false);
    }

    /** Ohne Kennzeichen des Kits: die Parameterliste vor Issue #2316. */
    public CommentView(
        Long id,
        Long cardId,
        @Nullable Long authorUserId,
        String authorName,
        String body,
        Instant createdAt,
        Instant updatedAt,
        @Nullable String origin,
        @Nullable String tokenName,
        @Nullable String agent,
        @Nullable String zugangArt,
        boolean vonKi) {
      this(
          id,
          cardId,
          authorUserId,
          authorName,
          body,
          createdAt,
          updatedAt,
          origin,
          tokenName,
          agent,
          zugangArt,
          vonKi,
          false);
    }

    /** Ein Kommentar ohne Zugangsart, nicht von der KI — die bisherige Parameterliste (#2208). */
    public CommentView(
        Long id,
        Long cardId,
        @Nullable Long authorUserId,
        String authorName,
        String body,
        Instant createdAt,
        Instant updatedAt,
        @Nullable String origin,
        @Nullable String tokenName,
        @Nullable String agent) {
      this(
          id,
          cardId,
          authorUserId,
          authorName,
          body,
          createdAt,
          updatedAt,
          origin,
          tokenName,
          agent,
          null,
          false);
    }
  }

  /**
   * Eine Notiz an einer Karte im fremden System, wie der Spiegel sie übergibt (Issue #2162).
   *
   * @param kennung Kennung der Notiz im fremden System; mit ihr wird sie wiedergefunden
   * @param autor wer sie geschrieben hat; Kit-Konto ergibt Herkunft {@code TOKEN}
   * @param text Text der Notiz
   * @param angelegtAm Anlagezeitpunkt im fremden System
   * @param geaendertAm letzter Änderungszeitpunkt im fremden System
   */
  public record SpiegelNotiz(
      String kennung, FremderAkteur autor, String text, Instant angelegtAm, Instant geaendertAm) {}

  /**
   * Der Laufstand-Kommentar einer Karte (Issue #1373).
   *
   * @param cardId Karte, an der der Kommentar steht
   * @param body Kommentartext, beginnend mit {@code ## Laufstand}
   * @param laufStart Laufkennung des letzten Schreibers (Issue #1428); {@code null} ohne Ausweis
   */
  public record LaufstandView(long cardId, String body, @Nullable Instant laufStart) {}

  /**
   * Ein Kommentar eines Laufs (Issue #1755), ohne Text.
   *
   * @param cardId Karte, an der der Kommentar steht
   * @param laufStart Laufkennung des letzten Schreibers
   */
  public record LaufKommentarView(long cardId, Instant laufStart) {}

  /**
   * Ein Kommentar, wie ihn die Entscheidungskette liest (Issue #2109).
   *
   * @param id der Kommentar
   * @param cardId Karte, an der er steht
   * @param authorName Anzeigename des Autors beim Anlegen
   * @param body sein Text
   * @param createdAt Zeitpunkt der Anlage
   * @param origin Herkunft beim Anlegen; {@code null} = unbekannt
   * @param tokenName Name des Projekt-Zugangs bei Herkunft {@code TOKEN}
   * @param agent Modell-Selbstauskunft des Werkzeugs
   * @param vonHandGeaendertAm letzte Änderung von Hand; {@code null} ohne Änderung von Hand
   * @param vonHandKopfzeile erste nichtleere Zeile der Fassung des Kits vor der Änderung von Hand
   * @param kitZugang ob das Kit-Konto den Kommentar schrieb (Issue #2316, Plan #2310 E4)
   */
  public record KettenKommentarView(
      long id,
      long cardId,
      String authorName,
      String body,
      Instant createdAt,
      @Nullable String origin,
      @Nullable String tokenName,
      @Nullable String agent,
      @Nullable Instant vonHandGeaendertAm,
      @Nullable String vonHandKopfzeile,
      boolean kitZugang) {

    /** Ohne Kennzeichen des Kits: die Parameterliste vor Issue #2316. */
    public KettenKommentarView(
        long id,
        long cardId,
        String authorName,
        String body,
        Instant createdAt,
        @Nullable String origin,
        @Nullable String tokenName,
        @Nullable String agent,
        @Nullable Instant vonHandGeaendertAm,
        @Nullable String vonHandKopfzeile) {
      this(
          id,
          cardId,
          authorName,
          body,
          createdAt,
          origin,
          tokenName,
          agent,
          vonHandGeaendertAm,
          vonHandKopfzeile,
          false);
    }
  }

  /**
   * Der erste passende Kommentar einer Karte in der Textsuche (Plan #1574, E16).
   *
   * @param cardId Karte, an der der Kommentar steht
   * @param commentId der Kommentar
   * @param body sein Text
   */
  public record KommentarTrefferView(long cardId, long commentId, String body) {}
}
