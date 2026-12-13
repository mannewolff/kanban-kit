package org.mwolff.manban.accesstoken.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.accesstoken.domain.AccessToken;
import org.mwolff.manban.accesstoken.domain.AccessTokenArt;
import org.mwolff.manban.auth.application.KitKontoService;
import org.mwolff.manban.auth.application.UserLookup;
import org.mwolff.manban.auth.application.UserSummary;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.BoardView;
import org.mwolff.manban.common.token.TokenCryptoPort;
import org.mwolff.manban.common.token.TokenCryptoPort.GeneratedToken;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectAccessDeniedException;
import org.mwolff.manban.project.application.ProjectService;
import org.mwolff.manban.project.application.ProjectService.AccessibleProject;
import org.mwolff.manban.project.domain.Permission;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verwaltung persönlicher API-Zugriffstokens: anlegen (Klartext einmalig), auflisten, widerrufen
 * und Auflösung eingehender {@code X-Kanban-Token}-Header.
 *
 * <p>Ein Token kann optional an ein Projekt + Board gebunden werden (#44): damit adressiert die
 * Kanban-Compat-API (#45) genau dieses Board, ohne dass der Client eine Board-ID mitschickt.
 */
// PMD.CouplingBetweenObjects: Mit Issue #2103 kommen Projekt-Fassade, UserLookup und die Zeile der
// Verwaltung dazu. Plan #2100 hält den Zugang der App bewusst in diesem Dienst, weil Auflösung und
// Widerruf dieselben Spalten und denselben Port benutzen; ein zweiter Dienst teilte die Regeln.
@SuppressWarnings("PMD.CouplingBetweenObjects")
@Service
public class AccessTokenService {

  /** Fester Name des Zugangs der App in {@code name} und {@code displayName} (Plan #2100, E12). */
  static final String APP_ZUGANG_NAME = "Desktop-App";

  /** Die Arten, die {@link #create} anlegt und {@link #list} zeigt (Issue #2366). */
  private static final Set<AccessTokenArt> ARTEN_DER_TOKENS =
      Set.of(AccessTokenArt.STANDARD, AccessTokenArt.PRUEFUNG);

  private final AccessTokenRepository tokens;
  private final TokenCryptoPort crypto;
  private final BoardService boardService;
  private final PermissionChecker permissions;
  private final ProjectService projects;
  private final UserLookup users;
  private final KitKontoService kitKonto;
  private final Clock clock;
  private final LastUsedStampThrottle stampThrottle;
  private final ObjectProvider<AccessTokenService> self;

  public AccessTokenService(
      AccessTokenRepository tokens,
      TokenCryptoPort crypto,
      BoardService boardService,
      PermissionChecker permissions,
      ProjectService projects,
      UserLookup users,
      KitKontoService kitKonto,
      Clock clock,
      LastUsedStampThrottle stampThrottle,
      ObjectProvider<AccessTokenService> self) {
    this.tokens = tokens;
    this.crypto = crypto;
    this.boardService = boardService;
    this.permissions = permissions;
    this.projects = projects;
    this.users = users;
    this.kitKonto = kitKonto;
    this.clock = clock;
    this.stampThrottle = stampThrottle;
    this.self = self;
  }

  /**
   * Legt ein Token an und gibt den Klartext GENAU EINMAL zurück. Sind {@code projectId} und {@code
   * boardId} gesetzt, wird das Token an dieses Board gebunden (beide Werte müssen zusammen gesetzt
   * sein und der Nutzer auf dem Board arbeiten dürfen).
   *
   * <p>Ohne {@code art} entsteht ein gewöhnliches Token. Der Zugang der Prüfung ({@code PRUEFUNG},
   * Issue #2366, Plan #2363 E8) entsteht nur gebunden; App und Kit haben eigene Wege mit eigenen
   * Regeln.
   *
   * @throws InvalidTokenBindingException Bindung unschlüssig: nur eines gesetzt, Board unbekannt
   *     oder Board gehört nicht zum Projekt; ebenso {@code PRUEFUNG} ohne Bindung und die Arten
   *     {@code APP} und {@code KIT} (400)
   * @throws ProjectAccessDeniedException Nutzer darf auf dem gebundenen Board nicht arbeiten (403)
   */
  @Transactional
  public CreatedAccessToken create(
      long userId,
      String name,
      @Nullable Long projectId,
      @Nullable Long boardId,
      @Nullable AccessTokenArt art) {
    AccessTokenArt gewaehlt = art == null ? AccessTokenArt.STANDARD : art;
    requireArtDiesesWegs(gewaehlt);
    validateBinding(userId, projectId, boardId);
    if (gewaehlt == AccessTokenArt.PRUEFUNG && boardId == null) {
      throw InvalidTokenBindingException.pruefungOhneBoard();
    }
    GeneratedToken generated = crypto.generate();
    AccessToken saved =
        tokens.save(
            new AccessToken(
                null,
                userId,
                projectId,
                boardId,
                name,
                generated.hash(),
                name,
                clock.instant(),
                null,
                false,
                gewaehlt));
    return new CreatedAccessToken(saved.requireId(), saved.name(), generated.plaintext());
  }

  /** Lehnt Arten ab, die {@link #create} nicht anlegt. */
  private static void requireArtDiesesWegs(AccessTokenArt art) {
    if (!ARTEN_DER_TOKENS.contains(art)) {
      throw InvalidTokenBindingException.artMitEigenemWeg(art.name());
    }
  }

  /** Prüft die optionale Projekt-/Board-Bindung eines neu anzulegenden Tokens. */
  private void validateBinding(long userId, @Nullable Long projectId, @Nullable Long boardId) {
    if (projectId == null && boardId == null) {
      return; // ungebundenes Token
    }
    if (projectId == null || boardId == null) {
      throw InvalidTokenBindingException.unvollstaendig();
    }
    requireBoardImProjekt(boardId, projectId);
    if (!permissions.hasPermission(userId, projectId, Permission.TICKET_CREATE)) {
      throw new ProjectAccessDeniedException();
    }
  }

  private void requireBoardImProjekt(long boardId, long projectId) {
    // Bewusst die Optional-Variante der Board-Fassade: ein unbekanntes Board ist hier keine
    // fehlende Ressource (404), sondern eine unschluessige Bindungsangabe (400).
    long boardProjectId =
        boardService
            .findProjectId(boardId)
            .orElseThrow(() -> InvalidTokenBindingException.boardUnbekannt(boardId));
    if (projectId != boardProjectId) {
      throw InvalidTokenBindingException.boardGehoertNichtZuProjekt(boardId, projectId);
    }
  }

  /**
   * Die gewöhnlichen Tokens des Aufrufers und seine Zugänge der Prüfung (Issue #2366). Zugänge der
   * App und des Kits haben eigene Listen (Plan #2100, E8; Issue #2313).
   */
  @Transactional(readOnly = true)
  public List<AccessTokenView> list(long userId) {
    return tokens.findByUserId(userId).stream()
        .filter(t -> ARTEN_DER_TOKENS.contains(t.art()))
        .map(
            t ->
                new AccessTokenView(
                    t.requireId(),
                    t.name(),
                    t.projectId(),
                    t.boardId(),
                    t.createdAt(),
                    t.lastUsedAt(),
                    t.revoked(),
                    t.art()))
        .toList();
  }

  /**
   * Widerruft ein eigenes Token; ein fremdes oder unbekanntes gibt es für den Aufrufer nicht (404).
   *
   * <p>Geschrieben wird allein die Spalte {@code revoked} — Nutzung und Widerruf fassen disjunkte
   * Spalten an, damit keins das andere überholt (Issue #878). Der Aufruf ist idempotent: Der
   * Zielzustand steht fest und hängt nicht am gelesenen Stand.
   *
   * @throws AccessTokenNotFoundException Token unbekannt oder nicht dem Aufrufer gehörend (404)
   */
  @Transactional
  public void revoke(long userId, long tokenId) {
    AccessToken token =
        tokens
            .findById(tokenId)
            .filter(t -> t.userId() == userId)
            .orElseThrow(AccessTokenNotFoundException::new);
    tokens.markRevoked(token.requireId());
  }

  /**
   * Legt den Zugang der App für das Board an (Plan #2100, E5, E6, E12); Inhaber ist der Aufrufer,
   * der Klartext steht GENAU EINMAL in der Antwort.
   *
   * <p>Bewusst ohne umschließende Transaktion: Verliert der Aufruf das Rennen um den eindeutigen
   * Index, ist seine Transaktion in PostgreSQL unbrauchbar. Der Inhaber für die Meldung lässt sich
   * erst nach ihrem Rollback nachschlagen.
   *
   * <p>Jede Person hält je Board höchstens einen Zugang; Kunde und Admin halten am selben Board je
   * einen (Plan #2206, E3, E4).
   *
   * @throws ProjectAccessDeniedException Aufrufer ist Mitglied, aber weder Owner, Admin noch Kunde,
   *     oder sein Konto ist gesperrt (403)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException Aufrufer hat keine echte
   *     Mitgliedschaft, auch als Plattform-Admin (404)
   * @throws InvalidTokenBindingException Board unbekannt oder in einem anderen Projekt (400)
   * @throws AppZugangBestehtException der Aufrufer hält am Board schon einen wirksamen Zugang (409)
   */
  public CreatedAccessToken appZugangAnlegen(long userId, long projectId, long boardId) {
    try {
      return self.getObject().appZugangAnlegenInTransaktion(userId, projectId, boardId);
    } catch (DataIntegrityViolationException verletzung) {
      AccessToken bestehend =
          tokens.findWirksamenAppZugang(boardId, userId).orElseThrow(() -> verletzung);
      AppZugangBestehtException konflikt = bestehtSchon(bestehend);
      konflikt.initCause(verletzung);
      throw konflikt;
    }
  }

  /**
   * Die Transaktion von {@link #appZugangAnlegen}; öffentlich nur für den Spring-Proxy. Die
   * Rechteprüfung läuft unter der Ausgabesperre des Aufrufers (Issue #2122).
   */
  @Transactional
  public CreatedAccessToken appZugangAnlegenInTransaktion(
      long userId, long projectId, long boardId) {
    requireAusgabeBerechtigt(userId, projectId);
    requireBoardImProjekt(boardId, projectId);
    tokens
        .findWirksamenAppZugang(boardId, userId)
        .ifPresent(
            bestehend -> {
              throw bestehtSchon(bestehend);
            });
    return speichereAppZugang(userId, projectId, boardId);
  }

  /**
   * Ersetzt den Zugang der App durch einen neuen; der Klartext steht GENAU EINMAL in der Antwort.
   * Widerruf der alten und Anlage der neuen Zeile bilden eine Transaktion (Plan #2100, E7).
   *
   * <p>Der bedingte Widerruf serialisiert gleichzeitiges Erneuern und Widerrufen: Wer zweite an der
   * Zeilensperre ankommt, findet den Zugang widerrufen und legt nichts an. Gegen Rollenverlust und
   * Kontosperre serialisiert die Ausgabesperre des Aufrufers; unter ihr wird auch die Rolle des
   * Inhabers erneut geprüft (Issue #2122).
   *
   * @throws AccessTokenNotFoundException Zugang unbekannt oder schon widerrufen (404)
   * @throws ProjectAccessDeniedException Aufrufer ist Mitglied des Projekts, aber nicht Inhaber,
   *     nicht mehr Owner, Admin oder Kunde, oder sein Konto ist gesperrt (403)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException Aufrufer hat keine echte
   *     Mitgliedschaft (404, kein Existenz-Leak)
   */
  @Transactional
  public CreatedAccessToken appZugangErneuern(long userId, long tokenId) {
    tokens.sperreAppZugangAusgabe(userId);
    AccessToken alt = requireAppZugang(tokenId);
    long projectId = gebunden(alt.projectId());
    permissions.requireEchterAppInhaber(userId, projectId);
    if (alt.userId() != userId) {
      throw new ProjectAccessDeniedException();
    }
    requireAktivesKonto(userId);
    if (!tokens.markRevokedIfActive(tokenId)) {
      throw new AccessTokenNotFoundException();
    }
    return speichereAppZugang(userId, projectId, gebunden(alt.boardId()));
  }

  /**
   * Widerruft den Zugang der App endgültig: der Inhaber oder ein echter Admin oder Owner des
   * Projekts; ein Kunde widerruft keinen fremden Zugang (Plan #2206, E3). Danach kann der Inhaber
   * am Board sofort einen neuen anlegen.
   *
   * @throws AccessTokenNotFoundException Zugang unbekannt (404)
   * @throws ProjectAccessDeniedException Aufrufer ist Mitglied, aber weder Inhaber noch Admin oder
   *     Owner (403)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException Aufrufer ist weder
   *     Inhaber noch Mitglied (404)
   */
  @Transactional
  public void appZugangWiderrufen(long userId, long tokenId) {
    AccessToken zugang = requireAppZugang(tokenId);
    if (zugang.userId() != userId) {
      permissions.requireEchterOwnerOderAdmin(userId, gebunden(zugang.projectId()));
    }
    tokens.markRevoked(tokenId);
  }

  /**
   * Legt einen Zugang des Kits für das Board an (Issue #2313, Plan #2310 E1, E16). Inhaber ist das
   * technische Konto „Kit“, die anlegende Person steht in {@code createdBy}; der Klartext steht
   * GENAU EINMAL in der Antwort. Je Board gibt es beliebig viele.
   *
   * @throws ProjectAccessDeniedException Aufrufer ist Mitglied, aber weder Owner noch Admin (403)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException Aufrufer hat keine echte
   *     Mitgliedschaft, auch als Plattform-Admin (404)
   * @throws InvalidTokenBindingException Board unbekannt oder in einem anderen Projekt (400)
   */
  @Transactional
  public CreatedAccessToken kitZugangAnlegen(
      long userId, long projectId, long boardId, String name) {
    permissions.requireEchterOwnerOderAdmin(userId, projectId);
    requireBoardImProjekt(boardId, projectId);
    GeneratedToken generated = crypto.generate();
    AccessToken saved =
        tokens.save(
            new AccessToken(
                null,
                kitKonto.kitKontoId(),
                projectId,
                boardId,
                name,
                generated.hash(),
                name,
                clock.instant(),
                null,
                false,
                AccessTokenArt.KIT,
                userId));
    return new CreatedAccessToken(saved.requireId(), saved.name(), generated.plaintext());
  }

  /**
   * Die Zugänge des Kits an den Boards des Projekts, auch widerrufene, ohne Klartext (Issue #2313).
   *
   * @throws ProjectAccessDeniedException Aufrufer ist Mitglied, aber weder Owner noch Admin (403)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException Aufrufer hat keine echte
   *     Mitgliedschaft (404)
   */
  @Transactional(readOnly = true)
  public List<KitZugangView> kitZugaengeAuflisten(long userId, long projectId) {
    permissions.requireEchterOwnerOderAdmin(userId, projectId);
    Map<Long, String> boardNamen =
        boardService.listBoards(userId, projectId).stream()
            .collect(Collectors.toMap(BoardView::id, BoardView::name));
    return tokens.findKitZugaenge(projectId).stream()
        .map(
            z ->
                new KitZugangView(
                    z.requireId(),
                    z.name(),
                    projectId,
                    gebunden(z.boardId()),
                    boardNamen.get(z.boardId()),
                    anlegerName(z.createdBy()),
                    z.createdAt(),
                    z.lastUsedAt(),
                    z.revoked(),
                    AccessTokenArt.KIT))
        .toList();
  }

  /**
   * Widerruft einen Zugang des Kits endgültig: Owner oder Admin des Projekts (Issue #2313, Plan
   * #2310 E16). Ein Widerruf der anlegenden Person ist an diese Rolle gebunden wie jeder andere.
   *
   * @throws AccessTokenNotFoundException Zugang unbekannt oder von anderer Art (404)
   * @throws ProjectAccessDeniedException Aufrufer ist Mitglied, aber weder Owner noch Admin (403)
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException Aufrufer hat keine echte
   *     Mitgliedschaft (404)
   */
  @Transactional
  public void kitZugangWiderrufen(long userId, long tokenId) {
    AccessToken zugang =
        tokens
            .findById(tokenId)
            .filter(t -> t.art() == AccessTokenArt.KIT)
            .orElseThrow(AccessTokenNotFoundException::new);
    permissions.requireEchterOwnerOderAdmin(userId, gebunden(zugang.projectId()));
    tokens.markRevoked(tokenId);
  }

  private @Nullable String anlegerName(@Nullable Long createdBy) {
    return createdBy == null
        ? null
        : users.findById(createdBy).map(UserSummary::displayName).orElse(null);
  }

  /**
   * Je Board aller Projekte, in denen der Aufrufer einen App-Zugang halten darf (echter Owner,
   * Admin oder Kunde), eine Zeile mit seinem eigenen Zugang oder ohne Zugang (Plan #2100, E8; Plan
   * #2206, E3, E4). Einem echten Owner oder Admin folgen darunter die Zugänge der anderen Personen
   * am Board, damit er sie widerrufen kann; ein Kunde sieht nur seine eigenen. Ohne solche Projekte
   * ist die Liste leer.
   */
  @Transactional(readOnly = true)
  public List<AppZugangZeile> appZugaengeAuflisten(long userId) {
    List<ProjektBoard> boards =
        projects.listAccessible(userId).stream()
            .filter(p -> permissions.istEchterAppInhaber(userId, p.id()))
            .flatMap(
                p -> {
                  boolean verwaltet = permissions.istEchterOwnerOderAdmin(userId, p.id());
                  return boardService.listBoards(userId, p.id()).stream()
                      .map(b -> new ProjektBoard(p, b, verwaltet));
                })
            .toList();
    Map<Long, List<AccessToken>> zugaenge =
        tokens.findWirksameAppZugaenge(boards.stream().map(pb -> pb.board().id()).toList()).stream()
            .sorted(Comparator.comparing(AccessToken::requireId))
            .collect(Collectors.groupingBy(z -> gebunden(z.boardId())));
    return boards.stream()
        .flatMap(pb -> zeilen(userId, pb, zugaenge.getOrDefault(pb.board().id(), List.of())))
        .toList();
  }

  /** Die eigene Zeile des Aufrufers am Board, für einen Owner oder Admin danach die fremden. */
  private Stream<AppZugangZeile> zeilen(long userId, ProjektBoard pb, List<AccessToken> amBoard) {
    AccessToken eigener =
        amBoard.stream().filter(z -> z.userId() == userId).findFirst().orElse(null);
    Stream<AccessToken> fremde =
        pb.verwaltet() ? amBoard.stream().filter(z -> z.userId() != userId) : Stream.empty();
    return Stream.concat(
        Stream.of(zeile(userId, pb, eigener)), fremde.map(z -> zeile(userId, pb, z)));
  }

  private AppZugangZeile zeile(long userId, ProjektBoard pb, @Nullable AccessToken zugang) {
    if (zugang == null) {
      return new AppZugangZeile(
          null,
          pb.projekt().id(),
          pb.projekt().name(),
          pb.board().id(),
          pb.board().name(),
          null,
          false,
          null,
          null,
          AccessTokenArt.APP);
    }
    return new AppZugangZeile(
        zugang.requireId(),
        pb.projekt().id(),
        pb.projekt().name(),
        pb.board().id(),
        pb.board().name(),
        inhaberName(zugang).orElse(null),
        zugang.userId() == userId,
        zugang.createdAt(),
        zugang.lastUsedAt(),
        AccessTokenArt.APP);
  }

  /**
   * Nimmt die Ausgabesperre des Aufrufers und prüft erst danach Rolle und Konto (Issue #2122). Jede
   * Abfrage danach sieht damit einen Rollenverlust oder eine Kontosperre, die vor der Sperre
   * committet hat; eine spätere wartet auf das Ende dieser Transaktion.
   */
  private void requireAusgabeBerechtigt(long userId, long projectId) {
    tokens.sperreAppZugangAusgabe(userId);
    permissions.requireEchterAppInhaber(userId, projectId);
    requireAktivesKonto(userId);
  }

  /**
   * Ein gesperrtes Konto bekommt keinen Zugang (403). Der Filter der Sitzung weist es sonst schon
   * ab; hier geht es um die Anfrage, die vor der Sperre durch den Filter kam (Issue #2122).
   */
  private void requireAktivesKonto(long userId) {
    if (!users.istAktiv(userId)) {
      throw new ProjectAccessDeniedException();
    }
  }

  /** Ein Zugang der App; ein gewöhnliches Token gibt es unter diesem Weg nicht (404). */
  private AccessToken requireAppZugang(long tokenId) {
    return tokens
        .findById(tokenId)
        .filter(t -> t.art() == AccessTokenArt.APP)
        .orElseThrow(AccessTokenNotFoundException::new);
  }

  private CreatedAccessToken speichereAppZugang(long userId, long projectId, long boardId) {
    GeneratedToken generated = crypto.generate();
    AccessToken saved =
        tokens.save(
            new AccessToken(
                null,
                userId,
                projectId,
                boardId,
                APP_ZUGANG_NAME,
                generated.hash(),
                APP_ZUGANG_NAME,
                clock.instant(),
                null,
                false,
                AccessTokenArt.APP));
    return new CreatedAccessToken(saved.requireId(), saved.name(), generated.plaintext());
  }

  private AppZugangBestehtException bestehtSchon(AccessToken bestehend) {
    return new AppZugangBestehtException(inhaberName(bestehend).orElse("#" + bestehend.userId()));
  }

  private Optional<String> inhaberName(AccessToken zugang) {
    return users.findById(zugang.userId()).map(UserSummary::displayName);
  }

  /** Ein Zugang der App oder des Kits ist immer an Projekt und Board gebunden (V70, V84). */
  private static long gebunden(@Nullable Long wert) {
    if (wert == null) {
      throw new IllegalStateException("Zugang ohne Bindung");
    }
    return wert;
  }

  /**
   * Löst einen eingehenden Klartext-Header zum vollständigen Principal auf (inkl. optionaler
   * Board-Bindung); leer bei unbekannt/widerrufen. Stempelt {@code lastUsedAt} <strong>gedrosselt:
   * höchstens einmal je Token und Minute</strong> (Issue #997).
   *
   * <p>Die Auflösung selbst ist damit ein reiner Lesevorgang. Der Stempel lief zuvor in dieser
   * Transaktion mit und hielt bis zu deren Ende einen Zeilen-Lock auf der Token-Zeile — genau der
   * Zeile, die sich die gleichzeitigen Befehle einer Person teilen. „Zuletzt benutzt" ist seither
   * <strong>minutengenau statt aufrufgenau</strong>; wer einen älteren Wert sieht als den letzten
   * Aufruf, sieht keinen Fehler.
   *
   * <p><strong>Bewusst ohne umschließende Transaktion</strong>, auch ohne lesende: Das Nachschlagen
   * gibt seine Verbindung nach der einen Abfrage zurück, erst danach holt der Stempel eine eigene.
   * Hielte eine Lesetransaktion ihre Verbindung, während der Stempel eine zweite anfordert,
   * bräuchte jede stempelnde Auflösung zwei Verbindungen zugleich — treffen so viele fällige
   * Auflösungen gleichzeitig ein, wie der Pool Verbindungen hat, wartet jede auf eine zweite, die
   * keine mehr freigibt, bis der Verbindungs-Timeout den Filter abbricht. Der gelesene Datensatz
   * braucht keine Transaktion: Er hat keine nachzuladenden Beziehungen und wird sofort zum
   * Domänenobjekt.
   *
   * <p>Geschrieben wird allein die Spalte {@code lastUsedAt}, und nur solange das Token nicht
   * widerrufen ist. Ein volles Zurückschreiben des gelesenen Datensatzes nähme einen
   * zwischenzeitlich committeten Widerruf wieder zurück — ein Widerruf ist aber ein Endzustand
   * (Issue #878).
   *
   * <p>Ein Zugang der App wirkt nur, solange sein Inhaber Owner, Admin oder Kunde des Projekts ist;
   * sonst ist die Auflösung leer und der Zugang widerrufen (Issue #2104; Plan #2206, E3).
   */
  public Optional<KanbanPrincipal> resolveBinding(String plaintext) {
    return tokens
        .findByTokenHash(crypto.hash(plaintext))
        .filter(t -> !t.revoked())
        .filter(this::inhaberTraegtDenZugang)
        .map(
            t -> {
              stampLastUsedIfDue(t.requireId());
              return new KanbanPrincipal(
                  t.userId(),
                  t.requireId(),
                  t.projectId(),
                  t.boardId(),
                  t.displayName(),
                  t.art() == AccessTokenArt.APP,
                  t.art() == AccessTokenArt.KIT,
                  t.art() == AccessTokenArt.PRUEFUNG);
            });
  }

  /**
   * Ob der Inhaber eines Zugangs der App noch Owner, Admin oder Kunde ist (Plan #2100, E4; Plan
   * #2206, E3); bei Verlust wird der Zugang endgültig widerrufen. Fängt einen Schreibweg auf, der
   * das Ereignis vergisst. Gewöhnliche Token kommen ohne jede Abfrage durch.
   *
   * <p>Prüfung und Widerruf holen ihre Verbindung nacheinander, weil die Auflösung ohne Transaktion
   * läuft (siehe {@link #resolveBinding}).
   */
  private boolean inhaberTraegtDenZugang(AccessToken token) {
    if (token.art() != AccessTokenArt.APP
        || permissions.istEchterAppInhaber(token.userId(), gebunden(token.projectId()))) {
      return true;
    }
    tokens.markRevokedInOwnTransaction(token.requireId());
    return false;
  }

  /**
   * Stempelt die Nutzung, sofern die Minute seit dem letzten Stempel um ist. Die Entscheidung fällt
   * aus dem prozesslokalen Zwischenspeicher — ohne zusätzlichen Lesezugriff —, der Schreibvorgang
   * läuft in einer eigenen, kurzen Transaktion.
   */
  private void stampLastUsedIfDue(long tokenId) {
    Instant now = clock.instant();
    if (stampThrottle.claimStamp(tokenId, now)) {
      tokens.touchLastUsedAtInOwnTransaction(tokenId, now);
    }
  }

  /**
   * Löst einen eingehenden Klartext-Header zur User-ID auf; leer bei unbekannt/widerrufen. Ruft
   * {@link #resolveBinding} über den injizierten Self-Provider auf (nicht via {@code this}), damit
   * der Aufruf durch den Spring-Transaktions-Proxy läuft (Sonar {@code java:S6809}).
   *
   * <p>Ohne umschließende Transaktion, aus demselben Grund wie {@link #resolveBinding} (Issue
   * #997): Sie hielte eine Verbindung, während der Stempel eine zweite anfordert.
   */
  public OptionalLong resolve(String plaintext) {
    return self.getObject()
        .resolveBinding(plaintext)
        .map(p -> OptionalLong.of(p.userId()))
        .orElseGet(OptionalLong::empty);
  }

  /** Ergebnis der Erstellung — enthält den einmalig sichtbaren Klartext. */
  @Schema(description = "Ein neu angelegtes Token samt Klartext.")
  public record CreatedAccessToken(
      @Schema(description = "Interne ID des Tokens.", example = "12") Long id,
      @Schema(description = "Name.", example = "Laptop") String name,
      @Schema(
              description =
                  "Klartext für den Header X-Kanban-Token. Steht nur in dieser Antwort; der"
                      + " Leitstand speichert ihn nicht.")
          String plaintext) {}

  /**
   * Listen-/Detaildarstellung ohne Hash und ohne Klartext; inkl. optionaler Bindung. {@code
   * lastUsedAt} ist minutengenau — siehe {@link #resolveBinding} (Issue #997).
   */
  @Schema(description = "Ein Token, ohne Klartext.")
  public record AccessTokenView(
      @Schema(description = "Interne ID des Tokens.", example = "12") Long id,
      @Schema(description = "Name.", example = "Laptop") String name,
      @Schema(
              description = "Projekt des gebundenen Boards; null bei einem ungebundenen Token.",
              example = "1")
          @Nullable Long projectId,
      @Schema(description = "Gebundenes Board; null bei einem ungebundenen Token.", example = "3")
          @Nullable Long boardId,
      @Schema(description = "Zeitpunkt der Anlage.") Instant createdAt,
      @Schema(
              description =
                  "Letzte Nutzung, minutengenau; null, solange das Token nie benutzt wurde.")
          @Nullable Instant lastUsedAt,
      @Schema(description = "Ob das Token widerrufen ist.", example = "false") boolean revoked,
      @Schema(
              description =
                  "Art des Zugangs: STANDARD für ein gewöhnliches Token, PRUEFUNG für den Zugang"
                      + " der Prüfung im Build-Dienst. Andere Arten stehen nicht in dieser"
                      + " Liste.",
              example = "STANDARD")
          AccessTokenArt art) {}

  /**
   * Ein Zugang des Kits in der Verwaltung des Projekts (Issue #2313), ohne Hash und Klartext;
   * {@code lastUsedAt} ist minutengenau.
   */
  @Schema(description = "Ein Zugang des Kits, ohne Klartext.")
  public record KitZugangView(
      @Schema(description = "Interne ID des Zugangs.", example = "12") Long id,
      @Schema(description = "Name des Zugangs.", example = "Rechner im Keller") String name,
      @Schema(description = "Interne ID des Projekts.", example = "1") Long projectId,
      @Schema(description = "Board, an das der Zugang gebunden ist.", example = "3") Long boardId,
      @Schema(description = "Name des Boards; null, wenn es nicht mehr sichtbar ist.")
          @Nullable String boardName,
      @Schema(
              description =
                  "Anzeigename der Person, die den Zugang angelegt hat; null, wenn ihr Konto"
                      + " nicht mehr besteht. Der Zugang gehört ihr nicht.",
              example = "Erika Muster")
          @Nullable String angelegtVon,
      @Schema(description = "Zeitpunkt der Anlage.") Instant createdAt,
      @Schema(description = "Letzte Nutzung, minutengenau; null, wenn nie benutzt.")
          @Nullable Instant lastUsedAt,
      @Schema(description = "Ob der Zugang widerrufen ist.", example = "false") boolean revoked,
      @Schema(description = "Art des Zugangs; in dieser Liste immer KIT.", example = "KIT")
          AccessTokenArt art) {}

  /**
   * Ein Board der Liste mit seinem Projekt und ob der Aufrufer dort fremde Zugänge verwaltet; nur
   * innerhalb von {@link #appZugaengeAuflisten}.
   */
  private record ProjektBoard(AccessibleProject projekt, BoardView board, boolean verwaltet) {}

  /**
   * Eine Zeile der Verwaltung: ein Board und, falls vorhanden, ein wirksamer Zugang der App daran.
   * Ohne Hash und ohne Klartext; {@code lastUsedAt} ist minutengenau.
   */
  @Schema(description = "Ein Board mit seinem Zugang der App, ohne Klartext.")
  public record AppZugangZeile(
      @Schema(description = "ID des Zugangs; null, solange das Board keinen hat.", example = "12")
          @Nullable Long tokenId,
      @Schema(description = "Interne ID des Projekts.", example = "1") Long projectId,
      @Schema(description = "Name des Projekts.", example = "Alpha") String projectName,
      @Schema(description = "Interne ID des Boards.", example = "3") Long boardId,
      @Schema(description = "Name des Boards.", example = "Entwicklung") String boardName,
      @Schema(description = "Anzeigename des Inhabers; null ohne Zugang.", example = "Erika Muster")
          @Nullable String inhaberName,
      @Schema(description = "Ob der Aufrufer Inhaber ist und erneuern darf.", example = "true")
          boolean eigener,
      @Schema(description = "Zeitpunkt der Anlage; null ohne Zugang.") @Nullable Instant createdAt,
      @Schema(description = "Letzte Nutzung, minutengenau; null, wenn nie benutzt.")
          @Nullable Instant lastUsedAt,
      @Schema(description = "Art des Zugangs; in dieser Liste immer APP.", example = "APP")
          AccessTokenArt art) {}
}
