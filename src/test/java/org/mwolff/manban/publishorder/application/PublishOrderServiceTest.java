package org.mwolff.manban.publishorder.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.manban.auth.application.AuthProperties;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.FremdesBoardException;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectAccessDeniedException;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.mwolff.manban.project.domain.Permission;
import org.mwolff.manban.publishorder.domain.AnlegenderZugang;
import org.mwolff.manban.publishorder.domain.Auftragsangaben;
import org.mwolff.manban.publishorder.domain.Auftragszustand;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.Meldegrund;
import org.mwolff.manban.publishorder.domain.Meldung;
import org.mwolff.manban.publishorder.domain.PublishOrder;

/**
 * Dienst des Veröffentlichungsauftrags (Issue #2319, Plan #2310 E8, E9, E10, E12, E14): Anlegen mit
 * wörtlichem Vergleich bei Wiederholung, Lesen mit berechneter Auskunft; Melden nach V5 (Issue
 * #2320, E10, E11); Bestätigen nach V4 (Issue #2321, E8, E10, E11). Jeder Schreibweg lehnt bei
 * fremdem Board ab, nach seiner Rechteprüfung (Issue #2340).
 */
// PMD.TooManyMethods: je Regel des Dienstes ein Test — Anlegen, Lesen, Melden und seit Issue #2321
// Bestätigen; zusammengelegt nennte ein Fehlschlag seine Regel nicht.
@SuppressWarnings("PMD.TooManyMethods")
class PublishOrderServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
  private static final long USER = 2L;
  private static final long PROJECT = 1L;
  private static final long BOARD = 5L;
  private static final String RUN = "lauf-1";
  private static final AnlegenderZugang KIT =
      new AnlegenderZugang(AnlegenderZugang.Art.KIT, "Rechner");

  private PublishOrderStore store;
  private PermissionChecker permissions;
  private BoardQuelle boardQuelle;
  private PublishOrderService service;

  @BeforeEach
  void setUp() {
    store = mock(PublishOrderStore.class);
    permissions = mock(PermissionChecker.class);
    boardQuelle = mock(BoardQuelle.class);
    service = dienst("https://board.example.org/");
  }

  private PublishOrderService dienst(String baseUrl) {
    AuthProperties auth = new AuthProperties(baseUrl, null, null, null, null);
    return new PublishOrderService(
        store, permissions, boardQuelle, auth, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static Auftragsangaben angaben(boolean mergeProduction) {
    return new Auftragsangaben(
        RUN,
        "3f2c",
        mergeProduction,
        "rechner",
        "2026-12-11T10:00:00Z",
        "2026-12-11T12:00:00+01:00");
  }

  private static PublishOrder auftrag(Auftragsangaben angaben) {
    return new PublishOrder(
        42L, PROJECT, BOARD, angaben, KIT, Auftragszustand.OPEN, null, null, null);
  }

  private static PublishOrder imZustand(
      Auftragszustand zustand, @Nullable Meldegrund grund, @Nullable String satz) {
    return new PublishOrder(42L, PROJECT, BOARD, angaben(false), KIT, zustand, null, grund, satz);
  }

  // --- Anlegen ---------------------------------------------------------------

  @Test
  void anlegenSpeichertMitVerfallAlsZeitpunkt() {
    when(store.legeAn(
            PROJECT, BOARD, angaben(false), Instant.parse("2026-12-11T11:00:00Z"), KIT, NOW))
        .thenReturn(OptionalLong.of(42L));

    long id = service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT);

    assertThat(id).isEqualTo(42L);
    verify(permissions).require(USER, PROJECT, Permission.TICKET_CREATE);
  }

  @Test
  void gleichesZweitesAnlegenLiefertDenVorhandenenEintrag() {
    when(store.legeAn(anyLong(), anyLong(), any(), any(), any(), any()))
        .thenReturn(OptionalLong.empty());
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));

    assertThat(service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT)).isEqualTo(42L);
  }

  @Test
  void abweichendesZweitesAnlegenIstEinKonflikt() {
    when(store.legeAn(anyLong(), anyLong(), any(), any(), any(), any()))
        .thenReturn(OptionalLong.empty());
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(true), KIT))
        .isInstanceOf(PublishOrderConflictException.class);
  }

  @Test
  void verschwindetDerEintragZwischenAnlegenUndLesenIstEsEinKonflikt() {
    when(store.legeAn(anyLong(), anyLong(), any(), any(), any(), any()))
        .thenReturn(OptionalLong.empty());
    when(store.finde(BOARD, RUN)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT))
        .isInstanceOf(PublishOrderConflictException.class);
  }

  @Test
  void einZeitpunktOhneZoneWirdAbgewiesenOhneZuSpeichern() {
    Auftragsangaben ohneZone =
        new Auftragsangaben(RUN, "3f2c", false, "r", "2026-12-11T10:00:00", "2026-12-11T11:00:00Z");

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, ohneZone, KIT))
        .isInstanceOf(InvalidPublishOrderTimeException.class);
    verifyNoInteractions(store);
  }

  @Test
  void ohneRechtWirdNichtGespeichert() {
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .require(USER, PROJECT, Permission.TICKET_CREATE);

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verify(store, never()).legeAn(anyLong(), anyLong(), any(), any(), any(), any());
    verifyNoInteractions(boardQuelle);
  }

  @Test
  void beiFremdemBoardWirdNichtAngelegt() {
    fremdesBoard();

    assertThatThrownBy(() -> service.anlegen(USER, PROJECT, BOARD, angaben(false), KIT))
        .isInstanceOf(FremdesBoardException.class);
    verify(permissions).require(USER, PROJECT, Permission.TICKET_CREATE);
    verifyNoInteractions(store);
  }

  /** Das Board des Projekts liegt in einem fremden System: Jeder Schreibweg lehnt ab. */
  private void fremdesBoard() {
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(PROJECT);
  }

  // --- Lesen -----------------------------------------------------------------

  @Test
  void lesenNenntListeUndAdresseDerSeite() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));
    when(store.listeNenntJemanden(PROJECT)).thenReturn(true);

    GelesenerAuftrag gelesen = service.lesen(USER, PROJECT, BOARD, RUN);

    verify(permissions).requireMembership(USER, PROJECT);
    assertThat(gelesen.auftrag().id()).isEqualTo(42L);
    assertThat(gelesen.approversDefined()).isTrue();
    assertThat(gelesen.approversUrl())
        .isEqualTo("https://board.example.org/projects/1/publish-approvers");
    assertThat(gelesen.requestedOn()).isEqualTo("rechner");
  }

  @Test
  void ohneSchraegstrichAmEndeDerBasisStehtGenauEiner() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));

    assertThat(dienst("http://localhost:8080").lesen(USER, PROJECT, BOARD, RUN).approversUrl())
        .isEqualTo("http://localhost:8080/projects/1/publish-approvers");
  }

  @Test
  void einKundeLiestDenRechnerLeer() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.of(auftrag(angaben(false))));
    when(permissions.istEchterKunde(USER, PROJECT)).thenReturn(true);

    GelesenerAuftrag gelesen = service.lesen(USER, PROJECT, BOARD, RUN);

    assertThat(gelesen.requestedOn()).isEmpty();
    assertThat(gelesen.approversDefined()).isFalse();
  }

  @Test
  void ohneEintragGibtEs404() {
    when(store.finde(BOARD, RUN)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.lesen(USER, PROJECT, BOARD, RUN))
        .isInstanceOf(PublishOrderNotFoundException.class);
  }

  @Test
  void einNichtmitgliedLiestNichts() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.lesen(USER, PROJECT, BOARD, RUN))
        .isInstanceOf(ProjectNotFoundException.class);
    verifyNoInteractions(store);
  }

  // --- Melden (V5) -----------------------------------------------------------

  @Test
  void offenMitGrundNimmtDieBestaetigung() {
    when(store.sperre(BOARD, 42L))
        .thenReturn(Optional.of(imZustand(Auftragszustand.CONFIRMED, null, null)));
    Meldung meldung = new Meldung(Auftragszustand.OPEN, Meldegrund.CONFIRMATION_MISMATCH, "neu");

    service.melden(USER, PROJECT, BOARD, 42L, meldung);

    verify(permissions).require(USER, PROJECT, Permission.TICKET_CREATE);
    verify(store).melde(42L, Auftragszustand.OPEN, Meldegrund.CONFIRMATION_MISMATCH, "neu", true);
  }

  @Test
  void offenOhneGrundLaesstDenBestaetigtenEintragBestaetigt() {
    when(store.sperre(BOARD, 42L))
        .thenReturn(Optional.of(imZustand(Auftragszustand.CONFIRMED, null, null)));

    service.melden(USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.OPEN, null, "wartet"));

    verify(store).melde(42L, Auftragszustand.CONFIRMED, null, "wartet", false);
  }

  @Test
  void eineEndmeldungSetztDenZustandUndBehaeltDieBestaetigung() {
    when(store.sperre(BOARD, 42L))
        .thenReturn(Optional.of(imZustand(Auftragszustand.CONFIRMED, null, null)));

    service.melden(
        USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.STARTED, null, "gestartet"));

    verify(store).melde(42L, Auftragszustand.STARTED, null, "gestartet", false);
  }

  @Test
  void eineWortgleichWiederholteEndmeldungAendertNichts() {
    when(store.sperre(BOARD, 42L))
        .thenReturn(Optional.of(imZustand(Auftragszustand.EXPIRED, Meldegrund.EXPIRED, "weg")));

    service.melden(
        USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.EXPIRED, Meldegrund.EXPIRED, "weg"));

    verify(store, never()).melde(anyLong(), any(), any(), any(), anyBoolean());
  }

  @Test
  void eineAbweichendeMeldungAnEinemBeendetenEintragIstEinKonflikt() {
    when(store.sperre(BOARD, 42L))
        .thenReturn(Optional.of(imZustand(Auftragszustand.REJECTED, null, "nein")));

    assertThatThrownBy(
            () ->
                service.melden(
                    USER,
                    PROJECT,
                    BOARD,
                    42L,
                    new Meldung(Auftragszustand.OPEN, Meldegrund.CONFIRMATION_MISSING, "nein")))
        .isInstanceOf(PublishOrderFinishedException.class);
    verify(store, never()).melde(anyLong(), any(), any(), any(), anyBoolean());
  }

  @Test
  void ohneEintragAmBoardGibtEs404BeimMelden() {
    when(store.sperre(BOARD, 42L)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.melden(
                    USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.STARTED, null, "x")))
        .isInstanceOf(PublishOrderNotFoundException.class);
  }

  @Test
  void ohneRechtWirdNichtGemeldet() {
    doThrow(new ProjectAccessDeniedException())
        .when(permissions)
        .require(USER, PROJECT, Permission.TICKET_CREATE);

    assertThatThrownBy(
            () ->
                service.melden(
                    USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.STARTED, null, "x")))
        .isInstanceOf(ProjectAccessDeniedException.class);
    verifyNoInteractions(store);
    verifyNoInteractions(boardQuelle);
  }

  @Test
  void beiFremdemBoardWirdNichtGemeldet() {
    fremdesBoard();

    assertThatThrownBy(
            () ->
                service.melden(
                    USER, PROJECT, BOARD, 42L, new Meldung(Auftragszustand.STARTED, null, "x")))
        .isInstanceOf(FremdesBoardException.class);
    verify(permissions).require(USER, PROJECT, Permission.TICKET_CREATE);
    verifyNoInteractions(store);
  }

  // --- Bestätigen (V4) -------------------------------------------------------

  /** Ein Mitglied klickt; am Eintrag steht {@code bestaetigung}, er verfällt um {@code verfall}. */
  private void eintragZumKlick(
      Auftragszustand zustand, String verfall, @Nullable Bestaetigung bestaetigung) {
    Auftragsangaben angaben =
        new Auftragsangaben(RUN, "3f2c", false, "rechner", "2026-12-11T09:00:00Z", verfall);
    when(store.projekt(42L)).thenReturn(OptionalLong.of(PROJECT));
    when(permissions.isRealProjectMember(USER, PROJECT)).thenReturn(true);
    when(store.sperreZumBestaetigen(42L))
        .thenReturn(
            Optional.of(
                new PublishOrder(
                    42L, PROJECT, BOARD, angaben, KIT, zustand, bestaetigung, null, null)));
  }

  private static Bestaetigung bestaetigung(boolean eligible) {
    return new Bestaetigung(9L, "Erika", NOW, Bestaetigung.Weg.APP, eligible, false);
  }

  private void keineBestaetigungGeschrieben() {
    verify(store, never()).bestaetige(anyLong(), anyLong(), any(), any(), anyBoolean());
  }

  @Test
  void einKlickAmOffenenEintragSetztDieBestaetigung() {
    eintragZumKlick(Auftragszustand.OPEN, "2026-12-11T10:00:00.001Z", null);

    service.bestaetigen(USER, 42L);

    verify(store).bestaetige(42L, USER, NOW, Bestaetigung.Weg.SESSION, false);
  }

  @Test
  void eineNichtZaehlendeBestaetigungWirdErsetzt() {
    eintragZumKlick(Auftragszustand.CONFIRMED, "2026-12-11T11:00:00Z", bestaetigung(false));

    service.bestaetigen(USER, 42L);

    verify(store).bestaetige(42L, USER, NOW, Bestaetigung.Weg.SESSION, false);
  }

  @Test
  void eineZaehlendeBestaetigungBleibtStehen() {
    eintragZumKlick(Auftragszustand.CONFIRMED, "2026-12-11T11:00:00Z", bestaetigung(true));

    service.bestaetigen(USER, 42L);

    keineBestaetigungGeschrieben();
  }

  @ParameterizedTest
  @EnumSource(names = {"STARTED", "REJECTED", "EXPIRED"})
  void einBeendeterEintragNimmtKeinenKlickAn(Auftragszustand zustand) {
    eintragZumKlick(zustand, "2026-12-11T11:00:00Z", bestaetigung(true));

    assertThatThrownBy(() -> service.bestaetigen(USER, 42L))
        .isInstanceOf(PublishOrderNotConfirmableException.class);
    keineBestaetigungGeschrieben();
  }

  /** Ab dem Verfallszeitpunkt selbst, auch neben einer stehenden Bestätigung. */
  @ParameterizedTest
  @ValueSource(strings = {"2026-12-11T10:00:00Z", "2026-12-11T10:59:59+01:00"})
  void nachDemVerfallszeitpunktNimmtDerEintragKeinenKlickAn(String verfall) {
    eintragZumKlick(Auftragszustand.CONFIRMED, verfall, bestaetigung(true));

    assertThatThrownBy(() -> service.bestaetigen(USER, 42L))
        .isInstanceOf(PublishOrderLapsedException.class);
    keineBestaetigungGeschrieben();
  }

  @Test
  void einNichtmitgliedBestaetigtNichtUndSperrtNichts() {
    when(store.projekt(42L)).thenReturn(OptionalLong.of(PROJECT));
    when(permissions.isRealProjectMember(USER, PROJECT)).thenReturn(false);

    assertThatThrownBy(() -> service.bestaetigen(USER, 42L))
        .isInstanceOf(PublishOrderNotFoundException.class);
    verify(store, never()).sperreZumBestaetigen(anyLong());
    verifyNoInteractions(boardQuelle);
  }

  @Test
  void beiFremdemBoardNimmtDerEintragKeinenKlickAn() {
    eintragZumKlick(Auftragszustand.OPEN, "2026-12-11T11:00:00Z", null);
    fremdesBoard();

    assertThatThrownBy(() -> service.bestaetigen(USER, 42L))
        .isInstanceOf(FremdesBoardException.class);
    verify(store, never()).sperreZumBestaetigen(anyLong());
    keineBestaetigungGeschrieben();
  }

  @Test
  void ohneEintragGibtEs404BeimBestaetigen() {
    when(store.projekt(42L)).thenReturn(OptionalLong.empty());

    assertThatThrownBy(() -> service.bestaetigen(USER, 42L))
        .isInstanceOf(PublishOrderNotFoundException.class);
  }

  @Test
  void verschwindetDerEintragVorDerSperreGibtEs404() {
    when(store.projekt(42L)).thenReturn(OptionalLong.of(PROJECT));
    when(permissions.isRealProjectMember(USER, PROJECT)).thenReturn(true);
    when(store.sperreZumBestaetigen(42L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.bestaetigen(USER, 42L))
        .isInstanceOf(PublishOrderNotFoundException.class);
  }

  // --- Bestätigen über den Zugang der Desktop-App (V4) ------------------------

  @Test
  void dieDesktopAppBestaetigtMitIhremWeg() {
    eintragZumKlick(Auftragszustand.OPEN, "2026-12-11T11:00:00Z", null);

    service.bestaetigenMitApp(USER, PROJECT, BOARD, 42L);

    verify(store).bestaetige(42L, USER, NOW, Bestaetigung.Weg.APP, false);
  }

  @Test
  void dieDesktopAppLaesstEineZaehlendeBestaetigungStehen() {
    eintragZumKlick(Auftragszustand.CONFIRMED, "2026-12-11T11:00:00Z", bestaetigung(true));

    service.bestaetigenMitApp(USER, PROJECT, BOARD, 42L);

    keineBestaetigungGeschrieben();
  }

  @Test
  void dieDesktopAppBestaetigtNichtAnEinemFremdenBoard() {
    eintragZumKlick(Auftragszustand.OPEN, "2026-12-11T11:00:00Z", null);

    assertThatThrownBy(() -> service.bestaetigenMitApp(USER, PROJECT, BOARD + 1, 42L))
        .isInstanceOf(PublishOrderNotFoundException.class);
    keineBestaetigungGeschrieben();
  }

  @Test
  void ohneMitgliedschaftBestaetigtDieDesktopAppNichtUndSperrtNichts() {
    when(permissions.isRealProjectMember(USER, PROJECT)).thenReturn(false);

    assertThatThrownBy(() -> service.bestaetigenMitApp(USER, PROJECT, BOARD, 42L))
        .isInstanceOf(PublishOrderNotFoundException.class);
    verifyNoInteractions(store);
    verifyNoInteractions(boardQuelle);
  }

  @Test
  void beiFremdemBoardBestaetigtDieDesktopAppNicht() {
    eintragZumKlick(Auftragszustand.OPEN, "2026-12-11T11:00:00Z", null);
    fremdesBoard();

    assertThatThrownBy(() -> service.bestaetigenMitApp(USER, PROJECT, BOARD, 42L))
        .isInstanceOf(FremdesBoardException.class);
    verifyNoInteractions(store);
  }
}
