package org.mwolff.manban.accesstoken.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mwolff.manban.accesstoken.domain.AccessToken;
import org.mwolff.manban.accesstoken.domain.AccessTokenArt;
import org.mwolff.manban.accesstoken.infrastructure.InMemoryLastUsedStampThrottle;
import org.mwolff.manban.auth.application.KitKontoService;
import org.mwolff.manban.auth.application.UserLookup;
import org.mwolff.manban.auth.application.UserSummary;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.BoardView;
import org.mwolff.manban.common.token.TokenCryptoPort;
import org.mwolff.manban.common.token.TokenCryptoPort.GeneratedToken;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectAccessDeniedException;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.mwolff.manban.project.application.ProjectService;
import org.mwolff.manban.project.application.ProjectService.AccessibleProject;
import org.mwolff.manban.project.domain.Permission;
import org.mwolff.manban.ratelimit.MutableClock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Verhaltenstests der API-Token-Verwaltung (Mockito an den Ports).
 *
 * <p>Die Uhr ist stellbar statt fixiert (Issue #997): Ob der Nutzungsstempel <em>innerhalb</em>
 * einer Minute unterbleibt und <em>nach</em> ihr wieder geschrieben wird, ist mit einer festen Uhr
 * nicht prüfbar. Der Zwischenspeicher ist bewusst der echte und kein Mock — er trägt die
 * Entscheidung „schreiben oder nicht", und ein Mock würde genau sie wegstubben.
 */
// PMD.TooManyMethods: Mit der Art des Tokens (Issue #2102) kommen Fälle für Auflösung und Liste
// dazu; je Fall eine kleine Testmethode bleibt lesbarer als ein Zerschneiden nach Methodenzahl.
// PMD.CyclomaticComplexity: Die Summe über diese Methoden; mit dem Zugang des Kunden (Issue #2212)
// überschreitet sie die Schwelle, die einzelne Methode bleibt bei höchstens 2.
// PMD.CouplingBetweenObjects: Mit dem Zugang des Kits (Issue #2313) kommt KitKontoService als
// weiterer Port des Dienstes dazu; der Test spiegelt die Abhängigkeiten des Dienstes.
@SuppressWarnings({"PMD.TooManyMethods", "PMD.CyclomaticComplexity", "PMD.CouplingBetweenObjects"})
class AccessTokenServiceTest {

  private static final Instant FIXED = Instant.parse("2026-01-02T03:04:05Z");

  /** ID des technischen Kontos „Kit“ (Issue #2312). */
  private static final long KIT_KONTO = 99L;

  private AccessTokenRepository tokens;
  private TokenCryptoPort crypto;
  private BoardService boardService;
  private PermissionChecker permissions;
  private ProjectService projects;
  private UserLookup users;
  private KitKontoService kitKonto;
  private MutableClock clock;
  private AccessTokenService service;

  private static AccessToken token(long id, long userId, boolean revoked) {
    return new AccessToken(id, userId, null, null, "CI", "hash", "CI", FIXED, null, revoked);
  }

  /** Ein Zugang des Kits am Board 20 des Projekts 5, angelegt von Person 1 (Issue #2313). */
  private static AccessToken kitZugang(long id) {
    return new AccessToken(
        id,
        KIT_KONTO,
        5L,
        20L,
        "Rechner",
        "hash",
        "Rechner",
        FIXED,
        null,
        false,
        AccessTokenArt.KIT,
        1L);
  }

  private static AccessToken appZugang(long id) {
    return appZugangVon(id, 1L);
  }

  /** Ein wirksamer Zugang der App am Board 20 des Projekts 5 mit diesem Inhaber. */
  private static AccessToken appZugangVon(long id, long inhaber) {
    return new AccessToken(
        id, inhaber, 5L, 20L, "App", "hash", "App", FIXED, null, false, AccessTokenArt.APP);
  }

  @BeforeEach
  void setUp() {
    tokens = mock(AccessTokenRepository.class);
    crypto = mock(TokenCryptoPort.class);
    boardService = mock(BoardService.class);
    permissions = mock(PermissionChecker.class);
    projects = mock(ProjectService.class);
    users = mock(UserLookup.class);
    when(users.istAktiv(anyLong())).thenReturn(true);
    kitKonto = mock(KitKontoService.class);
    when(kitKonto.kitKontoId()).thenReturn(KIT_KONTO);
    clock = new MutableClock(FIXED);
    ObjectProvider<AccessTokenService> self =
        new ObjectProvider<>() {
          @Override
          public AccessTokenService getObject() {
            return service;
          }
        };
    service =
        new AccessTokenService(
            tokens,
            crypto,
            boardService,
            permissions,
            projects,
            users,
            kitKonto,
            clock,
            new InMemoryLastUsedStampThrottle(),
            self);
  }

  @Test
  void create_setsCreatedAtFromInjectedClock() {
    // Given
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_plain", "hash"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    service.create(1L, "CI", null, null, null);

    // Then
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    verify(tokens).save(captor.capture());
    assertThat(captor.getValue().createdAt()).isEqualTo(FIXED);
  }

  @Test
  void create_returnsPlaintextOnce_forUnboundToken() {
    // Given
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_plain", "hash"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    AccessTokenService.CreatedAccessToken created = service.create(1L, "CI", null, null, null);

    // Then
    assertThat(created.plaintext()).isEqualTo("tk_plain");
  }

  @Test
  void create_bindsTokenToBoard_whenBindingValid() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(permissions.hasPermission(1L, 5L, Permission.TICKET_CREATE)).thenReturn(true);
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_plain", "hash"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    service.create(1L, "CI", 5L, 20L, null);

    // Then
    verify(tokens).save(captor.capture());
    assertThat(captor.getValue().boardId()).isEqualTo(20L);
  }

  @Test
  void create_throwsInvalidBinding_whenOnlyBoardIdSet() {
    // Given: das Board existiert sogar — trotzdem muss die fehlende projectId (erste
    // Bedingung des Guards) abgewiesen werden. Ohne den Board-Stub würde ein Umgehen des
    // projectId==null-Zweigs (Mutant) über „Board unbekannt" dieselbe Ausnahme werfen und
    // unentdeckt bleiben.
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));

    // When / Then
    assertThatThrownBy(() -> service.create(1L, "CI", null, 20L, null))
        .isInstanceOf(InvalidTokenBindingException.class);
  }

  @Test
  void create_throwsInvalidBinding_whenOnlyProjectIdSet() {
    // When / Then: projectId gesetzt, boardId fehlt -> unschlüssige Bindung
    assertThatThrownBy(() -> service.create(1L, "CI", 5L, null, null))
        .isInstanceOf(InvalidTokenBindingException.class);
  }

  @Test
  void create_throwsInvalidBinding_whenBoardUnknown() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.create(1L, "CI", 5L, 20L, null))
        .isInstanceOf(InvalidTokenBindingException.class);
  }

  @Test
  void create_throwsInvalidBinding_whenBoardNotInProject() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(99L));

    // When / Then
    assertThatThrownBy(() -> service.create(1L, "CI", 5L, 20L, null))
        .isInstanceOf(InvalidTokenBindingException.class);
  }

  @Test
  void create_throwsAccessDenied_whenUserMayNotWorkOnBoard() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(permissions.hasPermission(1L, 5L, Permission.TICKET_CREATE)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> service.create(1L, "CI", 5L, 20L, null))
        .isInstanceOf(ProjectAccessDeniedException.class);
  }

  @Test
  void list_mapsTokensToViews() {
    // Given
    when(tokens.findByUserId(1L)).thenReturn(List.of(token(3L, 1L, false)));

    // When
    List<AccessTokenService.AccessTokenView> views = service.list(1L);

    // Then
    assertThat(views)
        .singleElement()
        .extracting(AccessTokenService.AccessTokenView::id)
        .isEqualTo(3L);
  }

  @Test
  void list_omitsTokensOfKindApp() {
    // Given
    when(tokens.findByUserId(1L)).thenReturn(List.of(appZugang(4L), token(3L, 1L, false)));

    // When
    List<AccessTokenService.AccessTokenView> views = service.list(1L);

    // Then
    assertThat(views)
        .singleElement()
        .extracting(AccessTokenService.AccessTokenView::id)
        .isEqualTo(3L);
  }

  @Test
  void create_savesTokenOfKindStandard() {
    // Given
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_plain", "hash"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    service.create(1L, "CI", null, null, null);

    // Then
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    verify(tokens).save(captor.capture());
    assertThat(captor.getValue().art()).isEqualTo(AccessTokenArt.STANDARD);
  }

  @Test
  void create_savesTokenOfKindStandard_whenRequestedExplicitly() {
    // Given
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_plain", "hash"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    service.create(1L, "CI", null, null, AccessTokenArt.STANDARD);

    // Then
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    verify(tokens).save(captor.capture());
    assertThat(captor.getValue().art()).isEqualTo(AccessTokenArt.STANDARD);
  }

  /** Issue #2366: Der Zugang der Prüfung entsteht am Board, Inhaber ist der Aufrufer. */
  @Test
  void create_savesBoundTokenOfKindPruefung() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(permissions.hasPermission(1L, 5L, Permission.TICKET_CREATE)).thenReturn(true);
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_plain", "hash"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    AccessTokenService.CreatedAccessToken created =
        service.create(1L, "Build-Dienst", 5L, 20L, AccessTokenArt.PRUEFUNG);

    // Then
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    verify(tokens).save(captor.capture());
    assertThat(captor.getValue())
        .extracting(
            AccessToken::art, AccessToken::userId, AccessToken::projectId, AccessToken::boardId)
        .containsExactly(AccessTokenArt.PRUEFUNG, 1L, 5L, 20L);
    assertThat(created.plaintext()).isEqualTo("tk_plain");
  }

  @Test
  void create_rejectsKindPruefung_withoutBinding() {
    assertThatThrownBy(() -> service.create(1L, "CI", null, null, AccessTokenArt.PRUEFUNG))
        .isInstanceOf(InvalidTokenBindingException.class)
        .extracting(e -> ((InvalidTokenBindingException) e).schluessel())
        .isEqualTo("accesstoken.art.pruefung-ohne-board");
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void create_rejectsKindPruefung_withHalfBinding() {
    assertThatThrownBy(() -> service.create(1L, "CI", 5L, null, AccessTokenArt.PRUEFUNG))
        .isInstanceOf(InvalidTokenBindingException.class);
    assertThatThrownBy(() -> service.create(1L, "CI", null, 20L, AccessTokenArt.PRUEFUNG))
        .isInstanceOf(InvalidTokenBindingException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void create_rejectsKindPruefung_whenUserMayNotWorkOnBoard() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(permissions.hasPermission(1L, 5L, Permission.TICKET_CREATE)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> service.create(1L, "CI", 5L, 20L, AccessTokenArt.PRUEFUNG))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  /** App und Kit haben eigene Regeln und eigene Wege; hier entsteht keiner von beiden. */
  @Test
  void create_rejectsKindsWithTheirOwnEndpoint() {
    // Given: eine sonst gültige Bindung, damit allein die Art den Ausschlag gibt.
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(permissions.hasPermission(1L, 5L, Permission.TICKET_CREATE)).thenReturn(true);

    // When / Then
    for (AccessTokenArt art : List.of(AccessTokenArt.APP, AccessTokenArt.KIT)) {
      assertThatThrownBy(() -> service.create(1L, "CI", 5L, 20L, art))
          .isInstanceOf(InvalidTokenBindingException.class)
          .extracting(
              e -> ((InvalidTokenBindingException) e).schluessel(),
              e -> List.of(((InvalidTokenBindingException) e).argumente()))
          .containsExactly("accesstoken.art.eigener-weg", List.of(art.name()));
    }
    verify(tokens, never()).save(any(AccessToken.class));
  }

  /** Issue #2366: Die Liste führt beide Arten dieses Wegs, App und Kit fehlen. */
  @Test
  void list_showsStandardAndPruefung_withTheirKind() {
    // Given
    AccessToken pruefung =
        new AccessToken(
            6L,
            1L,
            5L,
            20L,
            "Build-Dienst",
            "hash",
            "Build-Dienst",
            FIXED,
            null,
            false,
            AccessTokenArt.PRUEFUNG);
    when(tokens.findByUserId(1L))
        .thenReturn(List.of(token(3L, 1L, false), appZugang(4L), kitZugang(5L), pruefung));

    // When
    List<AccessTokenService.AccessTokenView> views = service.list(1L);

    // Then
    assertThat(views).extracting(AccessTokenService.AccessTokenView::id).containsExactly(3L, 6L);
    assertThat(views)
        .extracting(AccessTokenService.AccessTokenView::art)
        .containsExactly(AccessTokenArt.STANDARD, AccessTokenArt.PRUEFUNG);
  }

  @Test
  void revoke_marksRevoked_withoutWritingTheWholeToken() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    service.revoke(1L, 3L);

    // Then: spaltenscharf — ein volles save würde einen parallelen Widerruf überschreiben (#878).
    verify(tokens).markRevoked(3L);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void revoke_marksRevokedAgain_whenAlreadyRevoked() {
    // Given: der Widerruf ist idempotent — der Zielzustand steht fest und hängt nicht am Lesen.
    when(tokens.findById(3L)).thenReturn(Optional.of(token(3L, 1L, true)));

    // When
    service.revoke(1L, 3L);

    // Then
    verify(tokens).markRevoked(3L);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void revoke_throwsNotFound_whenTokenBelongsToOtherUser() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(token(3L, 99L, false)));

    // When / Then
    assertThatThrownBy(() -> service.revoke(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);
  }

  @Test
  void revoke_writesNothing_whenTokenBelongsToOtherUser() {
    // Given: ein fremdes Token darf nicht einmal berührt werden — sonst wäre die 404 eine Fassade.
    when(tokens.findById(3L)).thenReturn(Optional.of(token(3L, 99L, false)));

    // When
    assertThatThrownBy(() -> service.revoke(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);

    // Then
    verify(tokens, never()).markRevoked(anyLong());
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void revoke_throwsNotFound_whenTokenUnknown() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.revoke(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);
  }

  @Test
  void resolveBinding_returnsPrincipal_forActiveToken() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("plain");

    // Then
    assertThat(principal).map(KanbanPrincipal::userId).contains(1L);
  }

  @Test
  void resolveBinding_setsAppZugang_forTokenOfKindApp() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(appZugang(4L)));
    when(permissions.istEchterAppInhaber(1L, 5L)).thenReturn(true);

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("plain");

    // Then
    assertThat(principal).map(KanbanPrincipal::appZugang).contains(true);
    verify(tokens, never()).markRevokedInOwnTransaction(anyLong());
  }

  @Test
  void resolveBinding_widerruftUndLiefertLeer_wennDieRolleVerlorenIst() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(appZugang(4L)));
    when(permissions.istEchterAppInhaber(1L, 5L)).thenReturn(false);

    // When / Then
    assertThat(service.resolveBinding("plain")).isEmpty();
    verify(tokens).markRevokedInOwnTransaction(4L);
    verify(tokens, never()).touchLastUsedAtInOwnTransaction(anyLong(), any(Instant.class));
  }

  @Test
  void resolveBinding_prueftBeimGewoehnlichenTokenKeineRolle() {
    // Given: auch an ein Board gebunden löst ein gewöhnliches Token keine Rollenprüfung aus.
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash"))
        .thenReturn(
            Optional.of(new AccessToken(3L, 1L, 5L, 20L, "CI", "hash", "CI", FIXED, null, false)));

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("plain");

    // Then
    assertThat(principal).isPresent();
    verify(permissions, never()).istEchterAppInhaber(anyLong(), anyLong());
    verify(tokens, never()).markRevokedInOwnTransaction(anyLong());
  }

  @Test
  void resolveBinding_prueftBeimWiderrufenenZugangKeineRolle() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash"))
        .thenReturn(
            Optional.of(
                new AccessToken(
                    4L, 1L, 5L, 20L, "App", "hash", "App", FIXED, null, true, AccessTokenArt.APP)));

    // When / Then
    assertThat(service.resolveBinding("plain")).isEmpty();
    verify(permissions, never()).istEchterAppInhaber(anyLong(), anyLong());
  }

  @Test
  void resolveBinding_leavesAppZugangUnset_forTokenOfKindStandard() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("plain");

    // Then
    assertThat(principal).map(KanbanPrincipal::appZugang).contains(false);
  }

  @Test
  void resolveBinding_touchesLastUsedAt_fromClock() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    service.resolveBinding("plain");

    // Then
    verify(tokens).touchLastUsedAtInOwnTransaction(3L, FIXED);
  }

  @Test
  void resolveBinding_touchesLastUsedAtOnlyOnce_withinTheSameMinute() {
    // Given: der Stempel ist minutengenau (Issue #997). Jeder Aufruf schriebe sonst eine
    // Zeilensperre auf genau die Zeile, die sich die gleichzeitigen Befehle einer Person teilen.
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When: drei Auflösungen innerhalb derselben Minute.
    service.resolveBinding("plain");
    clock.advance(Duration.ofSeconds(30));
    service.resolveBinding("plain");
    clock.advance(Duration.ofSeconds(29));
    service.resolveBinding("plain");

    // Then
    verify(tokens, times(1)).touchLastUsedAtInOwnTransaction(anyLong(), any(Instant.class));
  }

  @Test
  void resolveBinding_touchesLastUsedAtAgain_afterTheMinuteElapsed() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    service.resolveBinding("plain");
    clock.advance(Duration.ofSeconds(61));
    service.resolveBinding("plain");

    // Then: der zweite Stempel trägt den neuen Zeitpunkt — „zuletzt benutzt" bleibt aktuell.
    verify(tokens).touchLastUsedAtInOwnTransaction(3L, FIXED);
    verify(tokens).touchLastUsedAtInOwnTransaction(3L, FIXED.plusSeconds(61));
  }

  @Test
  void resolveBinding_returnsThePrincipalEvenWhenTheStampIsThrottled() {
    // Given: die Drosselung betrifft den Stempel, nicht die Auflösung.
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));
    service.resolveBinding("plain");

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("plain");

    // Then
    assertThat(principal).map(KanbanPrincipal::userId).contains(1L);
  }

  @Test
  void resolveBinding_throttlesPerToken_notGlobally() {
    // Given: zwei Token desselben Nutzers — der Stempel des einen darf den des anderen nicht
    // verschlucken.
    when(crypto.hash("a")).thenReturn("hash-a");
    when(crypto.hash("b")).thenReturn("hash-b");
    when(tokens.findByTokenHash("hash-a")).thenReturn(Optional.of(token(3L, 1L, false)));
    when(tokens.findByTokenHash("hash-b")).thenReturn(Optional.of(token(4L, 1L, false)));

    // When
    service.resolveBinding("a");
    service.resolveBinding("b");

    // Then
    verify(tokens).touchLastUsedAtInOwnTransaction(3L, FIXED);
    verify(tokens).touchLastUsedAtInOwnTransaction(4L, FIXED);
  }

  @Test
  void resolveBinding_neverWritesTheWholeToken() {
    // Given: ein volles save aus dem gelesenen Zustand nähme einen parallelen Widerruf
    // zurück — genau der Fehler, den #878 behebt.
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    service.resolveBinding("plain");

    // Then
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void resolveBinding_returnsEmpty_forRevokedToken() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, true)));

    // When / Then
    assertThat(service.resolveBinding("plain")).isEmpty();
    verify(tokens, never()).touchLastUsedAtInOwnTransaction(anyLong(), any(Instant.class));
  }

  @Test
  void resolveBinding_returnsEmpty_forUnknownToken() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.resolveBinding("plain")).isEmpty();
    verify(tokens, never()).touchLastUsedAtInOwnTransaction(anyLong(), any(Instant.class));
  }

  @Test
  void resolve_returnsUserId_forActiveToken() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When / Then
    assertThat(service.resolve("plain")).isEqualTo(OptionalLong.of(1L));
  }

  @Test
  void resolve_returnsEmpty_forUnknownToken() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.empty());

    // When / Then
    assertThat(service.resolve("plain")).isEmpty();
  }

  // --- Zugang der App (Issue #2103) -----------------------------------------

  private void angelegtWird() {
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 1L)).thenReturn(Optional.empty());
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_app", "hash-app"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));
  }

  private void inhaberHeisst(long userId, String name) {
    when(users.findById(userId))
        .thenReturn(Optional.of(new UserSummary(userId, "i@example.com", name, true)));
  }

  private AccessToken gespeicherterZugang() {
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    verify(tokens).save(captor.capture());
    return captor.getValue();
  }

  @Test
  void appZugangAnlegen_legtZugangMitFestemNamenFuerDenAufruferAn() {
    // Given
    angelegtWird();

    // When
    service.appZugangAnlegen(1L, 5L, 20L);

    // Then
    AccessToken gespeichert = gespeicherterZugang();
    assertThat(gespeichert)
        .extracting(
            AccessToken::userId,
            AccessToken::projectId,
            AccessToken::boardId,
            AccessToken::name,
            AccessToken::displayName,
            AccessToken::art,
            AccessToken::createdAt)
        .containsExactly(1L, 5L, 20L, "Desktop-App", "Desktop-App", AccessTokenArt.APP, FIXED);
  }

  @Test
  void appZugangAnlegen_liefertDenKlartextGenauEinmal() {
    // Given
    angelegtWird();

    // When
    AccessTokenService.CreatedAccessToken created = service.appZugangAnlegen(1L, 5L, 20L);

    // Then
    assertThat(created)
        .extracting(
            AccessTokenService.CreatedAccessToken::id,
            AccessTokenService.CreatedAccessToken::name,
            AccessTokenService.CreatedAccessToken::plaintext)
        .containsExactly(7L, "Desktop-App", "tk_app");
  }

  @Test
  void appZugangAnlegen_prueftDieEchteRolleUndKeinRecht() {
    // Given
    doThrow(new ProjectAccessDeniedException()).when(permissions).requireEchterAppInhaber(1L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangAnlegen_prueftRolleUndKontoErstUnterDerAusgabesperre() {
    // Given
    angelegtWird();

    // When
    service.appZugangAnlegen(1L, 5L, 20L);

    // Then: Issue #2122 — die Sperre vor jeder Prüfung, die Prüfungen vor dem Speichern.
    InOrder reihenfolge = inOrder(tokens, permissions, users);
    reihenfolge.verify(tokens).sperreAppZugangAusgabe(1L);
    reihenfolge.verify(permissions).requireEchterAppInhaber(1L, 5L);
    reihenfolge.verify(users).istAktiv(1L);
    reihenfolge.verify(tokens).save(any(AccessToken.class));
  }

  @Test
  void appZugangAnlegen_weistEinGesperrtesKontoAb() {
    // Given
    angelegtWird();
    when(users.istAktiv(1L)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangAnlegen_weistBoardEinesAnderenProjektsAb() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(6L));

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOf(InvalidTokenBindingException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangAnlegen_weistUnbekanntesBoardAb() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOf(InvalidTokenBindingException.class);
  }

  @Test
  void appZugangAnlegen_nenntDenInhaber_wennSchonEinZugangBesteht() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 1L)).thenReturn(Optional.of(appZugang(3L)));
    inhaberHeisst(1L, "Erika Inhaber");

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOfSatisfying(
            AppZugangBestehtException.class,
            e -> {
              assertThat(e.getMessage()).contains("Erika Inhaber");
              assertThat(e.schluessel()).isEqualTo("accesstoken.app-zugang.besteht");
              assertThat(e.argumente()).containsExactly("Erika Inhaber");
            });
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangAnlegen_nenntDieKennung_wennDerInhaberUnbekanntIst() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 1L)).thenReturn(Optional.of(appZugang(3L)));
    when(users.findById(1L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOf(AppZugangBestehtException.class)
        .hasMessageContaining("#1");
  }

  @Test
  void appZugangAnlegen_machtAusDerIndexverletzungDenKonflikt() {
    // Given: Die Prüfung sah noch keinen Zugang, der Index lässt nur den schnelleren durch.
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 1L))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(appZugang(3L)));
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_app", "hash-app"));
    when(tokens.save(any(AccessToken.class)))
        .thenThrow(new DataIntegrityViolationException("uq_kanban_access_token_app_person"));
    inhaberHeisst(1L, "Erika Inhaber");

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(1L, 5L, 20L))
        .isInstanceOf(AppZugangBestehtException.class)
        .hasMessageContaining("Erika Inhaber");
  }

  @Test
  void appZugangAnlegen_reichtEineAndereVerletzungDurch() {
    // Given: Es gibt danach keinen wirksamen Zugang — die Verletzung hat eine andere Ursache.
    DataIntegrityViolationException verletzung =
        new DataIntegrityViolationException("fk_kanban_access_token_board");
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 2L)).thenReturn(Optional.empty());
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_app", "hash-app"));
    when(tokens.save(any(AccessToken.class))).thenThrow(verletzung);

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(2L, 5L, 20L)).isSameAs(verletzung);
  }

  @Test
  void appZugangErneuern_widerruftDenAltenUndLegtEinenNeuenAn() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    when(tokens.markRevokedIfActive(3L)).thenReturn(true);
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_neu", "hash-neu"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    AccessTokenService.CreatedAccessToken created = service.appZugangErneuern(1L, 3L);

    // Then
    assertThat(created.plaintext()).isEqualTo("tk_neu");
    assertThat(gespeicherterZugang())
        .extracting(
            AccessToken::userId,
            AccessToken::projectId,
            AccessToken::boardId,
            AccessToken::tokenHash,
            AccessToken::art)
        .containsExactly(1L, 5L, 20L, "hash-neu", AccessTokenArt.APP);
  }

  @Test
  void appZugangErneuern_prueftDenInhaberUnterDerAusgabesperre() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    when(tokens.markRevokedIfActive(3L)).thenReturn(true);
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_neu", "hash-neu"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    service.appZugangErneuern(1L, 3L);

    // Then: Issue #2122 — die Sperre vor dem Lesen, die Prüfungen vor dem Widerruf.
    InOrder reihenfolge = inOrder(tokens, permissions, users);
    reihenfolge.verify(tokens).sperreAppZugangAusgabe(1L);
    reihenfolge.verify(tokens).findById(3L);
    reihenfolge.verify(permissions).requireEchterAppInhaber(1L, 5L);
    reihenfolge.verify(users).istAktiv(1L);
    reihenfolge.verify(tokens).markRevokedIfActive(3L);
    reihenfolge.verify(tokens).save(any(AccessToken.class));
  }

  @Test
  void appZugangErneuern_weistDenHerabgestuftenInhaberAb() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    doThrow(new ProjectAccessDeniedException()).when(permissions).requireEchterAppInhaber(1L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(1L, 3L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).markRevokedIfActive(anyLong());
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangErneuern_weistEinGesperrtesKontoAb() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    when(users.istAktiv(1L)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(1L, 3L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).markRevokedIfActive(anyLong());
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangErneuern_meldetEinenZugangOhneBindungAlsZustandsfehler() {
    // Given: Die Datenbank schließt das aus; die Prüfung bleibt die Antwort auf den Fall.
    when(tokens.findById(3L))
        .thenReturn(
            Optional.of(
                new AccessToken(
                    3L, 1L, null, 20L, "App", "h", "App", FIXED, null, false, AccessTokenArt.APP)));

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(1L, 3L))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void appZugangErneuern_weistEinenAnderenAdminAb() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(2L, 3L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).markRevokedIfActive(anyLong());
  }

  @Test
  void appZugangErneuern_verraetEinemNichtmitgliedNichts() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    doThrow(new ProjectNotFoundException()).when(permissions).requireEchterAppInhaber(2L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(2L, 3L))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void appZugangErneuern_legtNichtsAn_wennDerZugangSchonWiderrufenIst() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    when(tokens.markRevokedIfActive(3L)).thenReturn(false);

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangErneuern_kenntKeinGewoehnlichesToken() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(token(3L, 1L, false)));

    // When / Then
    assertThatThrownBy(() -> service.appZugangErneuern(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);
  }

  @Test
  void appZugangWiderrufen_erlaubtDemInhaberOhneRollenpruefung() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));

    // When
    service.appZugangWiderrufen(1L, 3L);

    // Then
    verify(tokens).markRevoked(3L);
    verify(permissions, never()).requireEchterOwnerOderAdmin(anyLong(), anyLong());
  }

  @Test
  void appZugangWiderrufen_erlaubtEinemAnderenAdmin() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));

    // When
    service.appZugangWiderrufen(2L, 3L);

    // Then
    verify(permissions).requireEchterOwnerOderAdmin(2L, 5L);
    verify(tokens).markRevoked(3L);
  }

  @Test
  void appZugangWiderrufen_weistEinFremdesMitgliedAb() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(2L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.appZugangWiderrufen(2L, 3L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).markRevoked(anyLong());
  }

  @Test
  void appZugangWiderrufen_kenntKeinGewoehnlichesToken() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(token(3L, 1L, false)));

    // When / Then
    assertThatThrownBy(() -> service.appZugangWiderrufen(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);
  }

  @Test
  void appZugangWiderrufen_meldetUnbekanntenZugang() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.appZugangWiderrufen(1L, 3L))
        .isInstanceOf(AccessTokenNotFoundException.class);
  }

  /**
   * Projekt 5 mit zwei Boards, in dem der Aufrufer einen App-Zugang halten darf; Projekt 6 ohne
   * dieses Recht. Am Board 20 hält Erika (1) einen Zugang.
   */
  private void projektMitZweiBoards(long userId, boolean ownerOderAdmin) {
    when(projects.listAccessible(userId))
        .thenReturn(List.of(new AccessibleProject(5L, "Alpha"), new AccessibleProject(6L, "Beta")));
    when(permissions.istEchterAppInhaber(userId, 5L)).thenReturn(true);
    when(permissions.istEchterAppInhaber(userId, 6L)).thenReturn(false);
    when(permissions.istEchterOwnerOderAdmin(userId, 5L)).thenReturn(ownerOderAdmin);
    when(boardService.listBoards(userId, 5L))
        .thenReturn(
            List.of(
                new BoardView(20L, 5L, "Mit Zugang", FIXED, List.of()),
                new BoardView(21L, 5L, "Ohne Zugang", FIXED, List.of())));
    when(tokens.findWirksameAppZugaenge(List.of(20L, 21L))).thenReturn(List.of(appZugang(3L)));
    inhaberHeisst(1L, "Erika Inhaber");
  }

  private static AccessTokenService.AppZugangZeile leereZeile(long boardId, String boardName) {
    return new AccessTokenService.AppZugangZeile(
        null, 5L, "Alpha", boardId, boardName, null, false, null, null, AccessTokenArt.APP);
  }

  @Test
  void appZugaengeAuflisten_liefertJeBoardEineZeileMitZugang() {
    // Given
    projektMitZweiBoards(1L, true);

    // When
    List<AccessTokenService.AppZugangZeile> zeilen = service.appZugaengeAuflisten(1L);

    // Then
    assertThat(zeilen.get(0))
        .isEqualTo(
            new AccessTokenService.AppZugangZeile(
                3L,
                5L,
                "Alpha",
                20L,
                "Mit Zugang",
                "Erika Inhaber",
                true,
                FIXED,
                null,
                AccessTokenArt.APP));
  }

  @Test
  void appZugaengeAuflisten_liefertEineLeereZeileFuerBoardOhneZugang() {
    // Given
    projektMitZweiBoards(1L, true);

    // When
    List<AccessTokenService.AppZugangZeile> zeilen = service.appZugaengeAuflisten(1L);

    // Then
    assertThat(zeilen).hasSize(2).last().isEqualTo(leereZeile(21L, "Ohne Zugang"));
  }

  @Test
  void appZugaengeAuflisten_zeigtEinemAdminDenFremdenZugangNebenSeinerLeerenZeile() {
    // Given
    projektMitZweiBoards(2L, true);

    // When
    List<AccessTokenService.AppZugangZeile> zeilen = service.appZugaengeAuflisten(2L);

    // Then: die eigene leere Zeile zum Anlegen, daneben Erikas Zugang zum Widerrufen.
    assertThat(zeilen)
        .containsExactly(
            leereZeile(20L, "Mit Zugang"),
            new AccessTokenService.AppZugangZeile(
                3L,
                5L,
                "Alpha",
                20L,
                "Mit Zugang",
                "Erika Inhaber",
                false,
                FIXED,
                null,
                AccessTokenArt.APP),
            leereZeile(21L, "Ohne Zugang"));
  }

  @Test
  void appZugaengeAuflisten_zeigtEinemKundenKeinenFremdenZugang() {
    // Given
    projektMitZweiBoards(2L, false);

    // When
    List<AccessTokenService.AppZugangZeile> zeilen = service.appZugaengeAuflisten(2L);

    // Then
    assertThat(zeilen)
        .containsExactly(leereZeile(20L, "Mit Zugang"), leereZeile(21L, "Ohne Zugang"));
  }

  @Test
  void appZugaengeAuflisten_zeigtEinemKundenSeinenEigenenZugang() {
    // Given: Kunde (2) und Erika (1) halten am Board 20 je einen Zugang.
    projektMitZweiBoards(2L, false);
    when(tokens.findWirksameAppZugaenge(List.of(20L, 21L)))
        .thenReturn(List.of(appZugang(3L), appZugangVon(4L, 2L)));
    inhaberHeisst(2L, "Karl Kunde");

    // When
    List<AccessTokenService.AppZugangZeile> zeilen = service.appZugaengeAuflisten(2L);

    // Then
    assertThat(zeilen)
        .containsExactly(
            new AccessTokenService.AppZugangZeile(
                4L,
                5L,
                "Alpha",
                20L,
                "Mit Zugang",
                "Karl Kunde",
                true,
                FIXED,
                null,
                AccessTokenArt.APP),
            leereZeile(21L, "Ohne Zugang"));
  }

  @Test
  void appZugaengeAuflisten_istLeerOhneRolleMitAppZugang() {
    // Given
    when(projects.listAccessible(1L)).thenReturn(List.of(new AccessibleProject(5L, "Alpha")));
    when(permissions.istEchterAppInhaber(1L, 5L)).thenReturn(false);

    // When / Then
    assertThat(service.appZugaengeAuflisten(1L)).isEmpty();
    verify(boardService, never()).listBoards(anyLong(), anyLong());
  }

  // --- Ein Zugang je Person und Board (Issue #2212, Plan #2206 E3, E4) -----------------------

  @Test
  void appZugangAnlegen_kundeLegtSeinenZugangAn() {
    // Given: Die Fassade lässt OWNER, ADMIN und CUSTOMER durch; hier ein Kunde (3).
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 3L)).thenReturn(Optional.empty());
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_app", "hash-app"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    AccessTokenService.CreatedAccessToken created = service.appZugangAnlegen(3L, 5L, 20L);

    // Then
    assertThat(created.plaintext()).isEqualTo("tk_app");
    verify(permissions).requireEchterAppInhaber(3L, 5L);
    verify(permissions, never()).requireEchterOwnerOderAdmin(anyLong(), anyLong());
    assertThat(gespeicherterZugang().userId()).isEqualTo(3L);
  }

  @Test
  void appZugangAnlegen_kundeUndAdminHaltenAmSelbenBoardJeEinen() {
    // Given: Der Admin (1) hält am Board 20 schon einen Zugang, der Kunde (3) noch keinen.
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 1L)).thenReturn(Optional.of(appZugang(3L)));
    when(tokens.findWirksamenAppZugang(20L, 3L)).thenReturn(Optional.empty());
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_app", "hash-app"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    service.appZugangAnlegen(3L, 5L, 20L);

    // Then
    assertThat(gespeicherterZugang())
        .extracting(AccessToken::userId, AccessToken::boardId)
        .containsExactly(3L, 20L);
  }

  @Test
  void appZugangAnlegen_zweiterZugangDerselbenPersonIstEinKonflikt() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(tokens.findWirksamenAppZugang(20L, 3L)).thenReturn(Optional.of(appZugangVon(4L, 3L)));
    inhaberHeisst(3L, "Karl Kunde");

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(3L, 5L, 20L))
        .isInstanceOf(AppZugangBestehtException.class)
        .hasMessageContaining("Karl Kunde");
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangAnlegen_weistEinMitgliedAb() {
    // Given
    doThrow(new ProjectAccessDeniedException()).when(permissions).requireEchterAppInhaber(3L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.appZugangAnlegen(3L, 5L, 20L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).save(any(AccessToken.class));
  }

  @Test
  void appZugangErneuern_kundeErneuertSeinenZugang() {
    // Given
    when(tokens.findById(4L)).thenReturn(Optional.of(appZugangVon(4L, 3L)));
    when(tokens.markRevokedIfActive(4L)).thenReturn(true);
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_neu", "hash-neu"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    AccessTokenService.CreatedAccessToken created = service.appZugangErneuern(3L, 4L);

    // Then
    assertThat(created.plaintext()).isEqualTo("tk_neu");
    verify(permissions).requireEchterAppInhaber(3L, 5L);
    verify(permissions, never()).requireEchterOwnerOderAdmin(anyLong(), anyLong());
  }

  @Test
  void appZugangWiderrufen_einKundeWiderruftKeinenFremdenZugang() {
    // Given
    when(tokens.findById(3L)).thenReturn(Optional.of(appZugang(3L)));
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(3L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.appZugangWiderrufen(3L, 3L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(permissions, never()).requireEchterAppInhaber(anyLong(), anyLong());
    verify(tokens, never()).markRevoked(anyLong());
  }

  @Test
  void resolveBinding_laesstDenZugangEinesKundenWirken() {
    // Given
    when(crypto.hash("plain")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(appZugangVon(4L, 3L)));
    when(permissions.istEchterAppInhaber(3L, 5L)).thenReturn(true);

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("plain");

    // Then
    assertThat(principal).map(KanbanPrincipal::userId).contains(3L);
    verify(permissions, never()).istEchterOwnerOderAdmin(anyLong(), anyLong());
    verify(tokens, never()).markRevokedInOwnTransaction(anyLong());
  }

  /** Simuliert die DB: vergibt beim ersten Speichern eine ID (Issue #0080). */
  @Test
  void appZugaengeAuflisten_nenntJederZeileDieArtApp() {
    // Given
    when(projects.listAccessible(1L)).thenReturn(List.of(new AccessibleProject(5L, "Alpha")));
    when(permissions.istEchterAppInhaber(1L, 5L)).thenReturn(true);
    when(boardService.listBoards(1L, 5L))
        .thenReturn(List.of(new BoardView(20L, 5L, "Entwicklung", FIXED, List.of())));
    when(tokens.findWirksameAppZugaenge(List.of(20L))).thenReturn(List.of(appZugang(4L)));

    // When
    List<AccessTokenService.AppZugangZeile> zeilen = service.appZugaengeAuflisten(1L);

    // Then
    assertThat(zeilen)
        .extracting(AccessTokenService.AppZugangZeile::art)
        .containsOnly(AccessTokenArt.APP);
  }

  // --- Zugang des Kits (Issue #2313, Plan #2310 E1, E13, E16) ---------------------------------

  @Test
  void list_omitsTokensOfKindKit() {
    // Given
    when(tokens.findByUserId(1L)).thenReturn(List.of(kitZugang(4L), token(3L, 1L, false)));

    // When
    List<AccessTokenService.AccessTokenView> views = service.list(1L);

    // Then
    assertThat(views)
        .singleElement()
        .extracting(AccessTokenService.AccessTokenView::id)
        .isEqualTo(3L);
  }

  @Test
  void list_nenntDieArt() {
    // Given
    when(tokens.findByUserId(1L)).thenReturn(List.of(token(3L, 1L, false)));

    // When
    List<AccessTokenService.AccessTokenView> views = service.list(1L);

    // Then
    assertThat(views)
        .singleElement()
        .extracting(AccessTokenService.AccessTokenView::art)
        .isEqualTo(AccessTokenArt.STANDARD);
  }

  @Test
  void kitZugangAnlegen_legtDenZugangUnterDemKitKontoAn() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(5L));
    when(crypto.generate()).thenReturn(new GeneratedToken("tk_kit", "hash-kit"));
    when(tokens.save(any(AccessToken.class))).thenAnswer(inv -> saved(inv.getArgument(0)));

    // When
    AccessTokenService.CreatedAccessToken created =
        service.kitZugangAnlegen(1L, 5L, 20L, "Rechner");

    // Then
    ArgumentCaptor<AccessToken> captor = ArgumentCaptor.forClass(AccessToken.class);
    verify(tokens).save(captor.capture());
    AccessToken gespeichert = captor.getValue();
    assertThat(gespeichert.art()).isEqualTo(AccessTokenArt.KIT);
    assertThat(gespeichert.userId()).isEqualTo(KIT_KONTO);
    assertThat(gespeichert.createdBy()).isEqualTo(1L);
    assertThat(gespeichert.projectId()).isEqualTo(5L);
    assertThat(gespeichert.boardId()).isEqualTo(20L);
    assertThat(gespeichert.name()).isEqualTo("Rechner");
    assertThat(gespeichert.displayName()).isEqualTo("Rechner");
    assertThat(gespeichert.tokenHash()).isEqualTo("hash-kit");
    assertThat(gespeichert.createdAt()).isEqualTo(FIXED);
    assertThat(gespeichert.revoked()).isFalse();
    assertThat(created.plaintext()).isEqualTo("tk_kit");
    assertThat(created.name()).isEqualTo("Rechner");
    assertThat(created.id()).isEqualTo(7L);
  }

  @Test
  void kitZugangAnlegen_prueftDieRolleVorDemBoard() {
    // Given
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(1L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.kitZugangAnlegen(1L, 5L, 20L, "Rechner"))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(boardService, never()).findProjectId(anyLong());
    verify(tokens, never()).save(any());
    verify(kitKonto, never()).kitKontoId();
  }

  @Test
  void kitZugangAnlegen_weistEinBoardEinesAnderenProjektsAb() {
    // Given
    when(boardService.findProjectId(20L)).thenReturn(Optional.of(6L));

    // When / Then
    assertThatThrownBy(() -> service.kitZugangAnlegen(1L, 5L, 20L, "Rechner"))
        .isInstanceOf(InvalidTokenBindingException.class);
    verify(tokens, never()).save(any());
  }

  @Test
  void kitZugaengeAuflisten_liefertDieZugaengeDesProjektsMitArtBoardUndPerson() {
    // Given
    when(tokens.findKitZugaenge(5L)).thenReturn(List.of(kitZugang(4L)));
    when(boardService.listBoards(1L, 5L))
        .thenReturn(List.of(new BoardView(20L, 5L, "Entwicklung", FIXED, List.of())));
    when(users.findById(1L))
        .thenReturn(Optional.of(new UserSummary(1L, "erika@example.com", "Erika Muster", true)));

    // When
    List<AccessTokenService.KitZugangView> zugaenge = service.kitZugaengeAuflisten(1L, 5L);

    // Then
    verify(permissions).requireEchterOwnerOderAdmin(1L, 5L);
    assertThat(zugaenge)
        .singleElement()
        .satisfies(
            z -> {
              assertThat(z.id()).isEqualTo(4L);
              assertThat(z.name()).isEqualTo("Rechner");
              assertThat(z.projectId()).isEqualTo(5L);
              assertThat(z.boardId()).isEqualTo(20L);
              assertThat(z.boardName()).isEqualTo("Entwicklung");
              assertThat(z.angelegtVon()).isEqualTo("Erika Muster");
              assertThat(z.createdAt()).isEqualTo(FIXED);
              assertThat(z.lastUsedAt()).isNull();
              assertThat(z.revoked()).isFalse();
              assertThat(z.art()).isEqualTo(AccessTokenArt.KIT);
            });
  }

  @Test
  void kitZugaengeAuflisten_ohneBekanntePersonUndBoardBleibenDieNamenLeer() {
    // Given
    AccessToken ohneAnleger =
        new AccessToken(
            4L,
            KIT_KONTO,
            5L,
            20L,
            "Rechner",
            "hash",
            "Rechner",
            FIXED,
            null,
            true,
            AccessTokenArt.KIT,
            null);
    when(tokens.findKitZugaenge(5L)).thenReturn(List.of(ohneAnleger));
    when(boardService.listBoards(1L, 5L)).thenReturn(List.of());

    // When
    List<AccessTokenService.KitZugangView> zugaenge = service.kitZugaengeAuflisten(1L, 5L);

    // Then
    assertThat(zugaenge)
        .singleElement()
        .satisfies(
            z -> {
              assertThat(z.boardName()).isNull();
              assertThat(z.angelegtVon()).isNull();
              assertThat(z.revoked()).isTrue();
            });
  }

  @Test
  void kitZugaengeAuflisten_weistOhneRolleAb() {
    // Given
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(1L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.kitZugaengeAuflisten(1L, 5L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).findKitZugaenge(anyLong());
  }

  @Test
  void kitZugangWiderrufen_widerruftNachDerRollenpruefung() {
    // Given
    when(tokens.findById(4L)).thenReturn(Optional.of(kitZugang(4L)));

    // When
    service.kitZugangWiderrufen(1L, 4L);

    // Then
    InOrder reihenfolge = inOrder(permissions, tokens);
    reihenfolge.verify(permissions).requireEchterOwnerOderAdmin(1L, 5L);
    reihenfolge.verify(tokens).markRevoked(4L);
  }

  @Test
  void kitZugangWiderrufen_weistOhneRolleAb() {
    // Given
    when(tokens.findById(4L)).thenReturn(Optional.of(kitZugang(4L)));
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .requireEchterOwnerOderAdmin(2L, 5L);

    // When / Then
    assertThatThrownBy(() -> service.kitZugangWiderrufen(2L, 4L))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(tokens, never()).markRevoked(anyLong());
  }

  @Test
  void kitZugangWiderrufen_kenntKeinenZugangEinerAnderenArt() {
    // Given
    when(tokens.findById(4L)).thenReturn(Optional.of(appZugang(4L)));

    // When / Then
    assertThatThrownBy(() -> service.kitZugangWiderrufen(1L, 4L))
        .isInstanceOf(AccessTokenNotFoundException.class);
    verify(tokens, never()).markRevoked(anyLong());
  }

  @Test
  void kitZugangWiderrufen_meldetUnbekanntenZugang() {
    // Given
    when(tokens.findById(4L)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> service.kitZugangWiderrufen(1L, 4L))
        .isInstanceOf(AccessTokenNotFoundException.class);
  }

  @Test
  void resolveBinding_setztKitZugang_fuerTokenDerArtKit() {
    // Given
    when(crypto.hash("tk_kit")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(kitZugang(4L)));

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("tk_kit");

    // Then
    assertThat(principal)
        .get()
        .satisfies(
            p -> {
              assertThat(p.kitZugang()).isTrue();
              assertThat(p.appZugang()).isFalse();
              assertThat(p.userId()).isEqualTo(KIT_KONTO);
              assertThat(p.tokenName()).isEqualTo("Rechner");
            });
    verify(permissions, never()).istEchterAppInhaber(anyLong(), anyLong());
  }

  @Test
  void resolveBinding_setztPruefZugang_fuerTokenDerArtPruefung() {
    // Given
    when(crypto.hash("tk_pruef")).thenReturn("hash");
    when(tokens.findByTokenHash("hash"))
        .thenReturn(
            Optional.of(
                new AccessToken(
                    4L,
                    1L,
                    5L,
                    20L,
                    "Build",
                    "hash",
                    "Build",
                    FIXED,
                    null,
                    false,
                    AccessTokenArt.PRUEFUNG)));

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("tk_pruef");

    // Then
    assertThat(principal)
        .contains(new KanbanPrincipal(1L, 4L, 5L, 20L, "Build", false, false, true));
  }

  @Test
  void resolveBinding_laesstPruefZugangUnset_fuerAndereArten() {
    // Given
    when(crypto.hash("tk_kit")).thenReturn("hash-kit");
    when(crypto.hash("tk")).thenReturn("hash");
    when(tokens.findByTokenHash("hash-kit")).thenReturn(Optional.of(kitZugang(4L)));
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When / Then
    assertThat(service.resolveBinding("tk_kit").orElseThrow().pruefZugang()).isFalse();
    assertThat(service.resolveBinding("tk").orElseThrow().pruefZugang()).isFalse();
  }

  @Test
  void resolveBinding_laesstKitZugangUnset_fuerTokenDerArtStandard() {
    // Given
    when(crypto.hash("tk")).thenReturn("hash");
    when(tokens.findByTokenHash("hash")).thenReturn(Optional.of(token(3L, 1L, false)));

    // When
    Optional<KanbanPrincipal> principal = service.resolveBinding("tk");

    // Then
    assertThat(principal).get().extracting(KanbanPrincipal::kitZugang).isEqualTo(false);
  }

  private static AccessToken saved(AccessToken t) {
    if (t.id() != null) {
      return t;
    }
    return new AccessToken(
        7L,
        t.userId(),
        t.projectId(),
        t.boardId(),
        t.name(),
        t.tokenHash(),
        t.displayName(),
        t.createdAt(),
        t.lastUsedAt(),
        t.revoked());
  }
}
