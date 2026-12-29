package org.mwolff.manban.kanbancompat.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.attachment.application.AttachmentLimitExceededException;
import org.mwolff.manban.attachment.application.AttachmentLimitsService;
import org.mwolff.manban.attachment.application.AttachmentLimitsService.AttachmentLimits;
import org.mwolff.manban.attachment.application.AttachmentNotFoundException;
import org.mwolff.manban.attachment.application.AttachmentService;
import org.mwolff.manban.attachment.application.AttachmentService.AttachmentView;
import org.mwolff.manban.attachment.application.AttachmentService.Download;
import org.mwolff.manban.attachment.application.AttachmentUploadUnavailableException;
import org.mwolff.manban.card.application.CardIngestService;
import org.mwolff.manban.card.application.CardNotFoundException;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.springframework.core.io.InputStreamSource;

/** Unit-Tests des Anhangzugangs der Kanban-Strecke (Pläne #1694 und #2513). */
class KanbanAnhangServiceTest {

  private static final long BOARD = 10L;
  private static final long USER = 1L;
  private static final long CARD = 812L;
  private static final long ANHANG = 91L;
  private static final String DATEI = "skizze.png";

  private CardIngestService ingest;
  private AttachmentService attachments;
  private AttachmentLimitsService grenzen;
  private KanbanAnhangService service;

  private static KanbanPrincipal bound() {
    return new KanbanPrincipal(USER, 2L, 5L, BOARD, "Token");
  }

  private static KanbanPrincipal unbound() {
    return new KanbanPrincipal(USER, 2L, null, null, "Token");
  }

  /** Der gebundene Zugang der Desktop-App. */
  private static KanbanPrincipal app() {
    return new KanbanPrincipal(USER, 2L, 5L, BOARD, "App", true);
  }

  /** Jede andere Art: der gewöhnliche Zugang, der des Kits und der der Prüfung. */
  static List<KanbanPrincipal> andereZugaenge() {
    return List.of(
        bound(),
        new KanbanPrincipal(USER, 2L, 5L, BOARD, "Kit", false, true),
        new KanbanPrincipal(USER, 2L, 5L, BOARD, "Prüfung", false, false, true));
  }

  @BeforeEach
  void setUp() {
    ingest = mock(CardIngestService.class);
    attachments = mock(AttachmentService.class);
    grenzen = mock(AttachmentLimitsService.class);
    service = new KanbanAnhangService(ingest, attachments, grenzen);
  }

  // --- Grenzen abfragen (Issue #2518) ----------------------------------------

  @Test
  void limitsOhneBindungWirftTokenNotBoundOhneWeitereAufrufe() {
    assertThatThrownBy(() -> service.limits(unbound())).isInstanceOf(TokenNotBoundException.class);
    verifyNoInteractions(ingest, attachments, grenzen);
  }

  /** Jeder gebundene Zugang bekommt die Werte, auch ohne Recht zum Hochladen. */
  @ParameterizedTest
  @MethodSource("alleGebundenenZugaenge")
  void limitsNenntDieGrenzenDesProjektsFuerJedenGebundenenZugang(KanbanPrincipal zugang) {
    AttachmentLimits erwartet = new AttachmentLimits(10_485_760L, 20);
    when(grenzen.limits(USER, 5L)).thenReturn(erwartet);

    assertThat(service.limits(zugang)).isSameAs(erwartet);
    verifyNoInteractions(ingest, attachments);
  }

  static List<KanbanPrincipal> alleGebundenenZugaenge() {
    List<KanbanPrincipal> zugaenge = new ArrayList<>(andereZugaenge());
    zugaenge.add(app());
    return zugaenge;
  }

  @Test
  void limitsReichtDie404DerGrenzenUnveraendertDurch() {
    when(grenzen.limits(USER, 5L))
        .thenThrow(new ProjectNotFoundException())
        .thenThrow(new AttachmentUploadUnavailableException());

    assertThatThrownBy(() -> service.limits(bound())).isInstanceOf(ProjectNotFoundException.class);
    assertThatThrownBy(() -> service.limits(bound()))
        .isInstanceOf(AttachmentUploadUnavailableException.class);
  }

  @Test
  void listOhneBindungWirftTokenNotBoundOhneWeitereAufrufe() {
    assertThatThrownBy(() -> service.list(unbound(), CARD))
        .isInstanceOf(TokenNotBoundException.class);
    verifyNoInteractions(ingest, attachments);
  }

  @Test
  void downloadOhneBindungWirftTokenNotBoundOhneWeitereAufrufe() {
    assertThatThrownBy(() -> service.download(unbound(), CARD, ANHANG))
        .isInstanceOf(TokenNotBoundException.class);
    verifyNoInteractions(ingest, attachments);
  }

  @Test
  void listPrueftDieBoardGrenzeUndLiefertDieAnhaengeDerKarte() {
    List<AttachmentView> erwartet =
        List.of(
            new AttachmentView(
                ANHANG,
                CARD,
                "skizze.png",
                "image/png",
                48_213L,
                Instant.parse("2026-10-01T08:00:00Z")));
    when(attachments.list(USER, CARD)).thenReturn(erwartet);

    assertThat(service.list(bound(), CARD)).isSameAs(erwartet);
    verify(ingest).requireReadableOnBoard(USER, CARD, BOARD);
  }

  @Test
  void downloadPrueftDieBoardGrenzeUndLiefertDenAnhangDerKarte() {
    Download erwartet =
        new Download("skizze.png", "image/png", 3L, new ByteArrayInputStream(new byte[3]));
    when(attachments.downloadOnCard(USER, CARD, ANHANG)).thenReturn(erwartet);

    assertThat(service.download(bound(), CARD, ANHANG)).isSameAs(erwartet);
    verify(ingest).requireReadableOnBoard(USER, CARD, BOARD);
  }

  @Test
  void listAufUnerreichbarerKarteAntwortetWieEinUnbekannterAnhang() {
    doThrow(new CardNotFoundException()).when(ingest).requireReadableOnBoard(USER, CARD, BOARD);

    assertThatThrownBy(() -> service.list(bound(), CARD))
        .isInstanceOf(AttachmentNotFoundException.class)
        .hasMessage(new AttachmentNotFoundException().getMessage())
        .hasCauseInstanceOf(CardNotFoundException.class);
    verifyNoInteractions(attachments);
  }

  @Test
  void downloadAufUnerreichbarerKarteAntwortetWieEinUnbekannterAnhang() {
    doThrow(new CardNotFoundException()).when(ingest).requireReadableOnBoard(USER, CARD, BOARD);

    assertThatThrownBy(() -> service.download(bound(), CARD, ANHANG))
        .isInstanceOf(AttachmentNotFoundException.class)
        .hasMessage(new AttachmentNotFoundException().getMessage())
        .hasCauseInstanceOf(CardNotFoundException.class);
    verifyNoInteractions(attachments);
  }

  @Test
  void listOhneMitgliedschaftDesBesitzersAntwortetWieEinUnbekannterAnhang() {
    when(attachments.list(USER, CARD)).thenThrow(new ProjectNotFoundException());

    assertThatThrownBy(() -> service.list(bound(), CARD))
        .isInstanceOf(AttachmentNotFoundException.class)
        .hasCauseInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void downloadOhneMitgliedschaftDesBesitzersAntwortetWieEinUnbekannterAnhang() {
    when(attachments.downloadOnCard(USER, CARD, ANHANG)).thenThrow(new ProjectNotFoundException());

    assertThatThrownBy(() -> service.download(bound(), CARD, ANHANG))
        .isInstanceOf(AttachmentNotFoundException.class)
        .hasCauseInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  void unbekannterAnhangWirdUnveraendertDurchgereicht() {
    AttachmentNotFoundException unbekannt = new AttachmentNotFoundException();
    when(attachments.downloadOnCard(USER, CARD, ANHANG)).thenThrow(unbekannt);

    assertThatThrownBy(() -> service.download(bound(), CARD, ANHANG)).isSameAs(unbekannt);
  }

  // --- Hochladen (Issue #2517, Plan #2513 A1 bis A3) -------------------------------------------

  @Test
  void uploadGibtDenInhaltMitDenRechtenDesInhabersWeiter() throws IOException {
    byte[] inhalt = {1, 2, 3};
    AttachmentView erwartet =
        new AttachmentView(
            ANHANG, CARD, DATEI, "image/png", 3L, Instant.parse("2026-12-29T08:00:00Z"));
    when(attachments.upload(USER, CARD, DATEI, inhalt)).thenReturn(erwartet);

    assertThat(service.upload(app(), CARD, DATEI, () -> new ByteArrayInputStream(inhalt)))
        .isSameAs(erwartet);
    verify(ingest).requireReadableOnBoard(USER, CARD, BOARD);
  }

  /** Die Bindung kommt vor der Zugangsart: Auch der Zugang der App endet ungebunden mit 409. */
  @Test
  void uploadOhneBindungLiestDenInhaltNicht() {
    InputStreamSource inhalt = mock(InputStreamSource.class);
    KanbanPrincipal appOhneBindung = new KanbanPrincipal(USER, 2L, null, null, "App", true);

    for (KanbanPrincipal ungebunden : List.of(unbound(), appOhneBindung)) {
      assertThatThrownBy(() -> service.upload(ungebunden, CARD, DATEI, inhalt))
          .isInstanceOf(TokenNotBoundException.class);
    }
    verifyNoInteractions(ingest, attachments, inhalt);
  }

  /** Die Zugangsart kommt vor der Karte: Ein anderer Zugang erfährt nichts über Karten. */
  @ParameterizedTest
  @MethodSource("andereZugaenge")
  void uploadMitAnderemZugangLiestWederKarteNochInhalt(KanbanPrincipal zugang) {
    InputStreamSource inhalt = mock(InputStreamSource.class);

    assertThatThrownBy(() -> service.upload(zugang, CARD, DATEI, inhalt))
        .isInstanceOf(AnhangNurMitAppZugangException.class);
    verifyNoInteractions(ingest, attachments, inhalt);
  }

  @Test
  void uploadAnUnerreichbareKarteMeldetDieKarteUndLiestDenInhaltNicht() {
    InputStreamSource inhalt = mock(InputStreamSource.class);
    CardNotFoundException unbekannt = new CardNotFoundException();
    doThrow(unbekannt).when(ingest).requireReadableOnBoard(USER, CARD, BOARD);

    assertThatThrownBy(() -> service.upload(app(), CARD, DATEI, inhalt)).isSameAs(unbekannt);
    verifyNoInteractions(attachments, inhalt);
  }

  @Test
  void uploadReichtEineAusnahmeDesDienstesUnveraendertDurch() {
    byte[] inhalt = {1};
    AttachmentLimitExceededException voll = new AttachmentLimitExceededException(20);
    when(attachments.upload(USER, CARD, DATEI, inhalt)).thenThrow(voll);

    assertThatThrownBy(
            () -> service.upload(app(), CARD, DATEI, () -> new ByteArrayInputStream(inhalt)))
        .isSameAs(voll);
  }

  @Test
  void uploadSchliesstDenGelesenenStrom() throws IOException {
    AtomicBoolean geschlossen = new AtomicBoolean();
    InputStreamSource inhalt =
        () ->
            new ByteArrayInputStream(new byte[] {1}) {
              @Override
              public void close() {
                geschlossen.set(true);
              }
            };

    service.upload(app(), CARD, DATEI, inhalt);

    assertThat(geschlossen).isTrue();
  }
}
