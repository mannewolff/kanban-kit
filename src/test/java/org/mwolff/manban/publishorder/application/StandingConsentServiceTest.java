package org.mwolff.manban.publishorder.application;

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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mwolff.manban.board.application.BoardNotFoundException;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.FremdesBoardException;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.mwolff.manban.publishorder.application.StandingConsentStore.Tafel;
import org.mwolff.manban.publishorder.application.StandingConsentStore.Zustimmbarkeit;
import org.mwolff.manban.publishorder.domain.Bestaetigung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung.Ende;
import org.mwolff.manban.publishorder.domain.DauerhafteZustimmung.Endgrund;

/**
 * Dienst der dauerhaften Zustimmung (Issue #2480, Plan #2477 E3 bis E6, E9, E10, E16): wer
 * zustimmen und widerrufen darf, was ein zweites Zustimmen bewirkt und welchen Stand das Kit liest.
 */
// PMD.TooManyMethods: Je Regel aus dem Akzeptanzkriterium ein Test, damit ein Fehlschlag seine
// Regel nennt (Issue #2480).
@SuppressWarnings("PMD.TooManyMethods")
class StandingConsentServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
  private static final Instant FRUEHER = Instant.parse("2026-12-20T10:00:00Z");
  private static final long PROJECT = 1L;
  private static final long BOARD = 2L;
  private static final long USER = 3L;
  private static final long ANDERE = 4L;
  private static final Bestaetigung.Weg SESSION = Bestaetigung.Weg.SESSION;
  private static final Bestaetigung.Weg APP = Bestaetigung.Weg.APP;
  private static final Tafel TAFEL = new Tafel(PROJECT, false);
  private static final Tafel ARCHIVIERT = new Tafel(PROJECT, true);

  private StandingConsentStore store;
  private PermissionChecker permissions;
  private BoardQuelle boardQuelle;
  private StandingConsentService service;

  @BeforeEach
  void setUp() {
    store = mock(StandingConsentStore.class);
    permissions = mock(PermissionChecker.class);
    boardQuelle = mock(BoardQuelle.class);
    service =
        new StandingConsentService(
            store, permissions, boardQuelle, Clock.fixed(NOW, ZoneOffset.UTC));
    when(store.tafel(BOARD)).thenReturn(Optional.of(TAFEL));
  }

  // --- Zustimmen (E4, E5) ---------------------------------------------------------------------

  @Test
  void eineBerechtigtePersonStimmtZuNachDenSperrenUndDerPruefung() {
    DauerhafteZustimmung neu = offen(10L, USER, true);
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.empty());
    when(store.offene(BOARD)).thenReturn(Optional.of(neu));

    assertThat(service.zustimmen(USER, BOARD, SESSION)).isEqualTo(neu);

    InOrder reihenfolge = inOrder(permissions, store, boardQuelle);
    reihenfolge.verify(permissions).requireMembership(USER, PROJECT);
    reihenfolge.verify(store).sperreZumZustimmen(PROJECT, BOARD, USER);
    reihenfolge.verify(boardQuelle).pruefeSchreibbar(PROJECT);
    reihenfolge.verify(store).sperreOffene(BOARD);
    reihenfolge.verify(store).fuegeEin(PROJECT, BOARD, USER, NOW, SESSION);
  }

  @Test
  void dieDesktopAppStimmtMitIhremWegZu() {
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.empty());
    when(store.offene(BOARD)).thenReturn(Optional.of(offen(10L, USER, true)));

    service.zustimmen(USER, BOARD, APP);

    verify(store).fuegeEin(PROJECT, BOARD, USER, NOW, APP);
  }

  @Test
  void eineZaehlendeZustimmungBleibtStehenUndWirdGenannt() {
    DauerhafteZustimmung bestehend = offen(9L, ANDERE, true);
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.of(bestehend));

    assertThat(service.zustimmen(USER, BOARD, SESSION)).isEqualTo(bestehend);

    verify(store, never()).beende(anyLong(), any(), any(), any(), any());
    verify(store, never()).fuegeEin(anyLong(), anyLong(), anyLong(), any(), any());
  }

  @Test
  void eineNichtMehrZaehlendeZustimmungWirdBeendetUndErsetzt() {
    DauerhafteZustimmung neu = offen(10L, USER, true);
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.of(offen(9L, ANDERE, false)));
    when(store.offene(BOARD)).thenReturn(Optional.of(neu));

    assertThat(service.zustimmen(USER, BOARD, SESSION)).isEqualTo(neu);

    InOrder reihenfolge = inOrder(store);
    reihenfolge.verify(store).beende(9L, NOW, null, null, Endgrund.ELIGIBILITY_LOST);
    reihenfolge.verify(store).fuegeEin(PROJECT, BOARD, USER, NOW, SESSION);
  }

  @Test
  void einGleichzeitigesZustimmenLiefertDieZeileDerAnderen() {
    DauerhafteZustimmung andere = offen(11L, ANDERE, true);
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.empty());
    when(store.offene(BOARD)).thenReturn(Optional.of(andere));

    assertThat(service.zustimmen(USER, BOARD, SESSION)).isEqualTo(andere);

    verify(store, times(1)).fuegeEin(PROJECT, BOARD, USER, NOW, SESSION);
  }

  @Test
  void findetDasNachlesenKeineOffeneZeileWirdEinmalWiederholt() {
    DauerhafteZustimmung neu = offen(12L, USER, true);
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.empty());
    when(store.offene(BOARD)).thenReturn(Optional.empty()).thenReturn(Optional.of(neu));

    assertThat(service.zustimmen(USER, BOARD, SESSION)).isEqualTo(neu);

    verify(store, times(2)).fuegeEin(PROJECT, BOARD, USER, NOW, SESSION);
  }

  @Test
  void auchDieWiederholungOhneOffeneZeileEndetMitEinemFehler() {
    berechtigt();
    when(store.sperreOffene(BOARD)).thenReturn(Optional.empty());
    when(store.offene(BOARD)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(IllegalStateException.class);

    verify(store, times(2)).fuegeEin(PROJECT, BOARD, USER, NOW, SESSION);
  }

  @Test
  void werNichtBerechtigtIstBekommt403UndNichtsAendertSich() {
    when(store.sperreZumZustimmen(PROJECT, BOARD, USER))
        .thenReturn(new Zustimmbarkeit(false, false));

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(StandingConsentNotEligibleException.class)
        .extracting(e -> ((StandingConsentNotEligibleException) e).schluessel())
        .isEqualTo("publishorder.zustimmung.nicht-berechtigt");
    keineAenderung();
    verify(boardQuelle, never()).pruefeSchreibbar(anyLong());
  }

  @Test
  void auchBeiZaehlenderZustimmungBekommtEinNichtBerechtigter403() {
    when(store.sperreZumZustimmen(PROJECT, BOARD, USER))
        .thenReturn(new Zustimmbarkeit(false, false));
    when(store.sperreOffene(BOARD)).thenReturn(Optional.of(offen(9L, ANDERE, true)));

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(StandingConsentNotEligibleException.class);
  }

  @Test
  void einNichtmitgliedBekommtBeimZustimmen404() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(ProjectNotFoundException.class);
    verify(store, never()).sperreZumZustimmen(anyLong(), anyLong(), anyLong());
    keineAenderung();
  }

  @Test
  void eineUnbekannteTafelIstBeimZustimmenNichtDa() {
    when(store.tafel(BOARD)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(BoardNotFoundException.class);
    verify(permissions, never()).requireMembership(anyLong(), anyLong());
    keineAenderung();
  }

  @Test
  void eineArchivierteTafelIstBeimZustimmenNichtDa() {
    when(store.sperreZumZustimmen(PROJECT, BOARD, USER)).thenReturn(new Zustimmbarkeit(true, true));

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(BoardNotFoundException.class);
    keineAenderung();
  }

  @Test
  void eineVorherArchivierteTafelIstBeimZustimmenNichtDa() {
    when(store.tafel(BOARD)).thenReturn(Optional.of(ARCHIVIERT));

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(BoardNotFoundException.class);
    verify(store, never()).sperreZumZustimmen(anyLong(), anyLong(), anyLong());
    keineAenderung();
  }

  @Test
  void einFremdesBoardLehntNachDerRechtepruefungMit409Ab() {
    berechtigt();
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(PROJECT);

    assertThatThrownBy(() -> service.zustimmen(USER, BOARD, SESSION))
        .isInstanceOf(FremdesBoardException.class);
    keineAenderung();
  }

  // --- Widerrufen (E6, E10, E16) --------------------------------------------------------------

  @Test
  void werAufDerListeStehtWiderruftAuchDieZustimmungEinerAnderen() {
    when(store.stehtAufDerListe(PROJECT, USER)).thenReturn(true);
    when(store.sperreOffene(BOARD)).thenReturn(Optional.of(offen(9L, ANDERE, true)));

    service.widerrufen(USER, BOARD, SESSION);

    InOrder reihenfolge = inOrder(permissions, store, boardQuelle);
    reihenfolge.verify(permissions).requireMembership(USER, PROJECT);
    reihenfolge.verify(boardQuelle).pruefeSchreibbar(PROJECT);
    reihenfolge.verify(store).sperreOffene(BOARD);
    reihenfolge.verify(store).beende(9L, NOW, USER, SESSION, Endgrund.REVOKED);
  }

  @Test
  void ownerOderAdminMitEigenerRolleWiderruftUeberDieDesktopApp() {
    when(permissions.istEchterOwnerOderAdmin(USER, PROJECT)).thenReturn(true);
    when(store.sperreOffene(BOARD)).thenReturn(Optional.of(offen(9L, ANDERE, false)));

    service.widerrufen(USER, BOARD, APP);

    verify(store).beende(9L, NOW, USER, APP, Endgrund.REVOKED);
  }

  @Test
  void einWiderrufOhneOffeneZustimmungSchreibtNichts() {
    when(store.stehtAufDerListe(PROJECT, USER)).thenReturn(true);
    when(store.sperreOffene(BOARD)).thenReturn(Optional.empty());

    service.widerrufen(USER, BOARD, SESSION);

    verify(store, never()).beende(anyLong(), any(), any(), any(), any());
  }

  @Test
  void einMitgliedOhneRechtBekommtBeimWiderrufen403() {
    assertThatThrownBy(() -> service.widerrufen(USER, BOARD, SESSION))
        .isInstanceOf(StandingConsentRevokeDeniedException.class)
        .extracting(e -> ((StandingConsentRevokeDeniedException) e).schluessel())
        .isEqualTo("publishorder.zustimmung.widerruf-nicht-berechtigt");
    verify(store, never()).sperreOffene(anyLong());
    verify(boardQuelle, never()).pruefeSchreibbar(anyLong());
  }

  @Test
  void derPlattformAdminOhneEigeneRolleBekommtBeimWiderrufen403() {
    // requireMembership lässt ihn durch; Liste und echte Rolle kennen ihn nicht.
    when(permissions.isPlatformAdmin(USER)).thenReturn(true);

    assertThatThrownBy(() -> service.widerrufen(USER, BOARD, SESSION))
        .isInstanceOf(StandingConsentRevokeDeniedException.class);
    verify(store, never()).beende(anyLong(), any(), any(), any(), any());
  }

  @Test
  void einNichtmitgliedBekommtBeimWiderrufen404() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.widerrufen(USER, BOARD, SESSION))
        .isInstanceOf(ProjectNotFoundException.class);
    verify(store, never()).stehtAufDerListe(anyLong(), anyLong());
    verify(store, never()).sperreOffene(anyLong());
  }

  @Test
  void eineUnbekannteTafelIstBeimWiderrufenNichtDa() {
    when(store.tafel(BOARD)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.widerrufen(USER, BOARD, SESSION))
        .isInstanceOf(BoardNotFoundException.class);
    verify(permissions, never()).requireMembership(anyLong(), anyLong());
  }

  @Test
  void eineArchivierteTafelIstBeimWiderrufenNichtDa() {
    when(store.tafel(BOARD)).thenReturn(Optional.of(ARCHIVIERT));
    when(store.stehtAufDerListe(PROJECT, USER)).thenReturn(true);

    assertThatThrownBy(() -> service.widerrufen(USER, BOARD, SESSION))
        .isInstanceOf(BoardNotFoundException.class);
    verify(store, never()).sperreOffene(anyLong());
  }

  @Test
  void einFremdesBoardLehntDenWiderrufNachDerRechtepruefungMit409Ab() {
    when(store.stehtAufDerListe(PROJECT, USER)).thenReturn(true);
    doThrow(new FremdesBoardException()).when(boardQuelle).pruefeSchreibbar(PROJECT);

    assertThatThrownBy(() -> service.widerrufen(USER, BOARD, SESSION))
        .isInstanceOf(FremdesBoardException.class);
    verify(store, never()).sperreOffene(anyLong());
    verify(store, never()).beende(anyLong(), any(), any(), any(), any());
  }

  // --- Lesen und Stand für das Kit (E9, E10, E16) ---------------------------------------------

  @Test
  void lesenVerlangtDieMitgliedschaftUndNenntStandUndVerlauf() {
    DauerhafteZustimmung aktuell = offen(10L, USER, true);
    DauerhafteZustimmung alt = beendet(9L, ANDERE, Endgrund.REVOKED);
    when(store.verlauf(BOARD)).thenReturn(List.of(aktuell, alt));
    when(store.listeNenntJemanden(PROJECT)).thenReturn(true);
    when(store.istFreigabeberechtigt(PROJECT, USER)).thenReturn(true);
    when(store.stehtAufDerListe(PROJECT, USER)).thenReturn(true);

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    verify(permissions).requireMembership(USER, PROJECT);
    assertThat(stand)
        .isEqualTo(new ZustimmungsStand(true, true, true, true, aktuell, List.of(aktuell, alt)));
  }

  @Test
  void einNichtmitgliedLiestNicht() {
    doThrow(new ProjectNotFoundException()).when(permissions).requireMembership(USER, PROJECT);

    assertThatThrownBy(() -> service.lesen(USER, BOARD))
        .isInstanceOf(ProjectNotFoundException.class);
    verify(store, never()).verlauf(anyLong());
  }

  @Test
  void eineUnbekannteTafelLiestNiemand() {
    when(store.tafel(BOARD)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.lesen(USER, BOARD)).isInstanceOf(BoardNotFoundException.class);
  }

  @Test
  void ohneZustimmungIstDerStandLeer() {
    when(store.verlauf(BOARD)).thenReturn(List.of());

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.consent()).isNull();
    assertThat(stand.verlauf()).isEmpty();
    assertThat(stand.available()).isTrue();
    assertThat(stand.approversDefined()).isFalse();
  }

  @Test
  void nachEinemWiderrufIstDerStandLeerDerVerlaufNenntIhn() {
    DauerhafteZustimmung widerrufen = beendet(9L, USER, Endgrund.REVOKED);
    when(store.verlauf(BOARD)).thenReturn(List.of(widerrufen));

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.consent()).isNull();
    assertThat(stand.verlauf()).containsExactly(widerrufen);
  }

  @Test
  void nachVerlustDerBerechtigungStehtSieMitEligibleFalse() {
    DauerhafteZustimmung verloren = beendet(9L, USER, Endgrund.ELIGIBILITY_LOST);
    when(store.verlauf(BOARD)).thenReturn(List.of(verloren));

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.consent()).isEqualTo(verloren);
    assertThat(stand.consent().eligible()).isFalse();
  }

  @Test
  void nachDemWiederherstellenStehtDieArchivierteMitEligibleFalse() {
    DauerhafteZustimmung archiviert = beendet(9L, USER, Endgrund.BOARD_ARCHIVED);
    when(store.verlauf(BOARD)).thenReturn(List.of(archiviert));

    assertThat(service.lesen(USER, BOARD).consent()).isEqualTo(archiviert);
  }

  @Test
  void eineOffeneNichtZaehlendeZustimmungStehtMitEligibleFalse() {
    DauerhafteZustimmung nichtZaehlend = offen(9L, USER, false);
    when(store.verlauf(BOARD)).thenReturn(List.of(nichtZaehlend));

    assertThat(service.lesen(USER, BOARD).consent()).isEqualTo(nichtZaehlend);
  }

  @Test
  void beiGeloeschtemKontoGibtEsKeineZustimmung() {
    DauerhafteZustimmung geloescht =
        new DauerhafteZustimmung(9L, null, null, FRUEHER, SESSION, false, null);
    when(store.verlauf(BOARD)).thenReturn(List.of(geloescht));

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.consent()).isNull();
    assertThat(stand.verlauf()).containsExactly(geloescht);
  }

  @Test
  void einFremdesBoardHatKeineZustimmungUndBietetNichtsAn() {
    DauerhafteZustimmung offen = offen(10L, USER, true);
    when(boardQuelle.istFremd(PROJECT)).thenReturn(true);
    when(store.verlauf(BOARD)).thenReturn(List.of(offen));
    when(store.istFreigabeberechtigt(PROJECT, USER)).thenReturn(true);
    when(store.stehtAufDerListe(PROJECT, USER)).thenReturn(true);

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.consent()).isNull();
    assertThat(stand.available()).isFalse();
    assertThat(stand.mayConsent()).isFalse();
    assertThat(stand.mayRevoke()).isFalse();
    assertThat(stand.verlauf()).containsExactly(offen);
  }

  @Test
  void eineArchivierteTafelHatKeineZustimmungUndBietetNichtsAn() {
    DauerhafteZustimmung archiviert = beendet(10L, USER, Endgrund.BOARD_ARCHIVED);
    when(store.tafel(BOARD)).thenReturn(Optional.of(ARCHIVIERT));
    when(store.verlauf(BOARD)).thenReturn(List.of(archiviert));
    when(permissions.istEchterOwnerOderAdmin(USER, PROJECT)).thenReturn(true);
    when(store.istFreigabeberechtigt(PROJECT, USER)).thenReturn(true);

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.consent()).isNull();
    assertThat(stand.available()).isFalse();
    assertThat(stand.mayConsent()).isFalse();
    assertThat(stand.mayRevoke()).isFalse();
  }

  @Test
  void ownerOderAdminDarfWiderrufenAberNichtZustimmen() {
    when(store.verlauf(BOARD)).thenReturn(List.of());
    when(permissions.istEchterOwnerOderAdmin(USER, PROJECT)).thenReturn(true);

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.mayConsent()).isFalse();
    assertThat(stand.mayRevoke()).isTrue();
  }

  @Test
  void einMitgliedOhneRechtDarfWederZustimmenNochWiderrufen() {
    when(store.verlauf(BOARD)).thenReturn(List.of());

    ZustimmungsStand stand = service.lesen(USER, BOARD);

    assertThat(stand.mayConsent()).isFalse();
    assertThat(stand.mayRevoke()).isFalse();
  }

  // --- Domäne ---------------------------------------------------------------------------------

  @Test
  void jederEndgrundHatSeinenWert() {
    assertThat(Endgrund.REVOKED.wert()).isEqualTo("revoked");
    assertThat(Endgrund.ELIGIBILITY_LOST.wert()).isEqualTo("eligibility-lost");
    assertThat(Endgrund.BOARD_ARCHIVED.wert()).isEqualTo("board-archived");
    for (Endgrund grund : Endgrund.values()) {
      assertThat(Endgrund.ausWert(grund.wert())).isEqualTo(grund);
    }
  }

  @Test
  void einUnbekannterEndgrundWirdAbgewiesen() {
    assertThatThrownBy(() -> Endgrund.ausWert("REVOKED"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void derVerlaufWirdKopiert() {
    List<DauerhafteZustimmung> verlauf = new java.util.ArrayList<>();
    ZustimmungsStand stand = new ZustimmungsStand(true, true, true, true, null, verlauf);
    verlauf.add(offen(1L, USER, true));

    assertThat(stand.verlauf()).isEmpty();
  }

  // --- Hilfen ---------------------------------------------------------------------------------

  private void berechtigt() {
    when(store.sperreZumZustimmen(PROJECT, BOARD, USER))
        .thenReturn(new Zustimmbarkeit(false, true));
  }

  private void keineAenderung() {
    verify(store, never()).sperreOffene(anyLong());
    verify(store, never()).beende(anyLong(), any(), any(), any(), any());
    verify(store, never()).fuegeEin(anyLong(), anyLong(), anyLong(), any(), any());
  }

  private static DauerhafteZustimmung offen(long id, long person, boolean zaehlt) {
    return new DauerhafteZustimmung(id, person, "Person", FRUEHER, SESSION, zaehlt, null);
  }

  private static DauerhafteZustimmung beendet(long id, long person, Endgrund grund) {
    Long durch = grund == Endgrund.REVOKED ? person : null;
    Bestaetigung.Weg weg = grund == Endgrund.REVOKED ? SESSION : null;
    return new DauerhafteZustimmung(
        id, person, "Person", FRUEHER, SESSION, false, new Ende(NOW, durch, "Person", weg, grund));
  }
}
