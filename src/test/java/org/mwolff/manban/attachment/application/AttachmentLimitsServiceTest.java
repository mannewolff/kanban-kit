package org.mwolff.manban.attachment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.attachment.application.AttachmentLimitsService.AttachmentLimits;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.springframework.util.unit.DataSize;

/** Unit-Tests der Grenzen für Anhänge (Issue #2518, Plan #2513 A5, A6, A8). */
class AttachmentLimitsServiceTest {

  private static final long USER = 1L;
  private static final long PROJECT = 5L;

  private PermissionChecker permissions;
  private BoardQuelle boardQuelle;

  @BeforeEach
  void setUp() {
    permissions = mock(PermissionChecker.class);
    boardQuelle = mock(BoardQuelle.class);
  }

  private AttachmentLimitsService service(DataSize maxFileSize, Integer maxPerCard) {
    return new AttachmentLimitsService(
        maxFileSize,
        new ObjectStorageProperties(null, null, null, null, maxPerCard),
        permissions,
        boardQuelle);
  }

  @Test
  void nenntDieVorgabewerteDesServers() {
    AttachmentLimits limits = service(DataSize.ofMegabytes(10), 20).limits(USER, PROJECT);

    assertThat(limits).isEqualTo(new AttachmentLimits(10_485_760L, 20));
    verify(permissions).requireMembership(USER, PROJECT);
  }

  @Test
  void andereEinstellungenErgebenAndereWerte() {
    AttachmentLimits limits = service(DataSize.ofKilobytes(512), 3).limits(USER, PROJECT);

    assertThat(limits).isEqualTo(new AttachmentLimits(524_288L, 3));
  }

  @Test
  void ohneEingestellteHoechstzahlGiltDieVorgabeDesSpeichers() {
    AttachmentLimits limits = service(DataSize.ofBytes(1), null).limits(USER, PROJECT);

    assertThat(limits.maxPerCard()).isEqualTo(20);
    assertThat(limits.maxBytes()).isEqualTo(1L);
  }

  @Test
  void einNichtMitgliedBekommt404OhneNachDemBoardZuFragen() {
    when(permissions.requireMembership(USER, PROJECT)).thenThrow(new ProjectNotFoundException());

    assertThatThrownBy(() -> service(DataSize.ofMegabytes(10), 20).limits(USER, PROJECT))
        .isInstanceOf(ProjectNotFoundException.class);
    verifyNoInteractions(boardQuelle);
  }

  @Test
  void einFremdesBoardErgibtDieNeueAusnahme() {
    when(boardQuelle.istFremd(PROJECT)).thenReturn(true);

    assertThatThrownBy(() -> service(DataSize.ofMegabytes(10), 20).limits(USER, PROJECT))
        .isInstanceOf(AttachmentUploadUnavailableException.class)
        .hasMessage(
            "Für dieses Board gibt es kein Hochladen von Anhängen: Es liegt in einem fremden"
                + " System.");
  }

  @Test
  void eineGrenzeVonNullBytesIstErlaubt() {
    assertThat(service(DataSize.ofBytes(0), 20).limits(USER, PROJECT).maxBytes()).isZero();
  }

  @Test
  void eineUnbegrenzteGroesseWirdNichtUnterstuetzt() {
    assertThatThrownBy(() -> service(DataSize.ofBytes(-1), 20))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("spring.servlet.multipart.max-file-size")
        .hasMessageContaining("-1");
  }
}
