package org.mwolff.manban.kanbancompat.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.attachment.application.AttachmentLimitsService.AttachmentLimits;
import org.mwolff.manban.attachment.application.AttachmentNotFoundException;
import org.mwolff.manban.attachment.application.AttachmentService.AttachmentView;
import org.mwolff.manban.attachment.application.AttachmentService.Download;
import org.mwolff.manban.attachment.application.AttachmentUploadUnavailableException;
import org.mwolff.manban.common.web.JsonUmwandler;
import org.mwolff.manban.kanbancompat.application.AnhangNurMitAppZugangException;
import org.mwolff.manban.kanbancompat.application.KanbanAnhangService;
import org.mwolff.manban.kanbancompat.application.TokenNotBoundException;
import org.springframework.core.io.InputStreamSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Tests der Anhang-Aufrufe der Kanban-Strecke (Issues #1699, #2517 und #2518), Dienst gemockt.
 * Standalone-MockMvc nach dem Muster {@code NightRunCardControllerTest}, damit Pfad, Kopfzeilen und
 * die {@code @ResponseStatus}-Abbildung der Ausnahmen tatsächlich auslösen. Die Board-Grenze gegen
 * den vollen Kontext belegt der Integrationstest des Folgepakets.
 */
class KanbanAnhangControllerTest {

  private static final KanbanPrincipal PRINCIPAL = new KanbanPrincipal(7L, 1L, 2L, 3L, "Token");
  private static final long CARD = 4711L;
  private static final long ANHANG = 91L;
  private static final String LISTE = "/api/kanban/items/" + CARD + "/attachments";
  private static final String EINZELN = LISTE + "/" + ANHANG;
  private static final String GRENZEN = "/api/kanban/attachments/limits";

  private KanbanAnhangService service;
  private MockMvc mvc;
  private UsernamePasswordAuthenticationToken gebunden;

  @BeforeEach
  void setUp() {
    service = mock(KanbanAnhangService.class);
    // Instants als ISO-Text, so wie in der laufenden Anwendung.
    var jackson = JsonUmwandler.mitIsoDaten();
    mvc =
        MockMvcBuilders.standaloneSetup(new KanbanAnhangController(service))
            .setMessageConverters(new ResourceHttpMessageConverter(), jackson)
            .build();
    gebunden = new UsernamePasswordAuthenticationToken(PRINCIPAL.userId(), null, List.of());
    gebunden.setDetails(PRINCIPAL);
  }

  @Test
  void list_liefertDieAnhaengeMitIhrenMetadaten() throws Exception {
    // Given
    Instant hochgeladen = Instant.parse("2026-10-13T08:15:00Z");
    when(service.list(PRINCIPAL, CARD))
        .thenReturn(
            List.of(new AttachmentView(ANHANG, CARD, "skizze.png", "image/png", 48L, hochgeladen)));

    // When / Then
    mvc.perform(get(LISTE).principal(gebunden))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(ANHANG))
        .andExpect(jsonPath("$[0].cardId").value(CARD))
        .andExpect(jsonPath("$[0].filename").value("skizze.png"))
        .andExpect(jsonPath("$[0].contentType").value("image/png"))
        .andExpect(jsonPath("$[0].size").value(48))
        .andExpect(jsonPath("$[0].createdAt").value("2026-10-13T08:15:00Z"));
  }

  @Test
  void download_liefertDieBytesAlsAttachmentMitDateinameTypUndLaenge() throws Exception {
    // Given
    byte[] bytes = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x00, (byte) 0xFF};
    when(service.download(PRINCIPAL, CARD, ANHANG))
        .thenReturn(
            new Download("skizze.png", "image/png", bytes.length, new ByteArrayInputStream(bytes)));

    // When / Then
    mvc.perform(get(EINZELN).principal(gebunden))
        .andExpect(status().isOk())
        .andExpect(
            header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"skizze.png\""))
        .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
        .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, bytes.length))
        .andExpect(content().bytes(bytes));
  }

  @Test
  void list_ohneBindung_ergibt409() throws Exception {
    // Given
    when(service.list(PRINCIPAL, CARD)).thenThrow(new TokenNotBoundException());

    // When / Then
    mvc.perform(get(LISTE).principal(gebunden)).andExpect(status().isConflict());
  }

  @Test
  void download_ohneBindung_ergibt409() throws Exception {
    // Given
    when(service.download(PRINCIPAL, CARD, ANHANG)).thenThrow(new TokenNotBoundException());

    // When / Then
    mvc.perform(get(EINZELN).principal(gebunden)).andExpect(status().isConflict());
  }

  @Test
  void ohneKanbanPrincipal_ergibt409() throws Exception {
    // When / Then: eine Authentication ohne KanbanPrincipal in den Details gilt als ungebunden
    mvc.perform(get(LISTE).principal(new UsernamePasswordAuthenticationToken(7L, null, List.of())))
        .andExpect(status().isConflict());
  }

  @Test
  void list_unerreichbar_ergibt404MitMeldung() throws Exception {
    // Given
    when(service.list(PRINCIPAL, CARD)).thenThrow(new AttachmentNotFoundException());

    // When / Then
    mvc.perform(get(LISTE).principal(gebunden))
        .andExpect(status().isNotFound())
        .andExpect(
            result ->
                assertThat(result.getResolvedException()).hasMessage("Anhang nicht gefunden"));
  }

  @Test
  void download_unerreichbar_ergibt404MitMeldung() throws Exception {
    // Given
    when(service.download(PRINCIPAL, CARD, ANHANG)).thenThrow(new AttachmentNotFoundException());

    // When / Then
    mvc.perform(get(EINZELN).principal(gebunden))
        .andExpect(status().isNotFound())
        .andExpect(
            result ->
                assertThat(result.getResolvedException()).hasMessage("Anhang nicht gefunden"));
  }

  // --- Hochladen (Issue #2517, Plan #2513) -----------------------------------

  @Test
  void upload_reichtDieDateiWeiterUndLiefert201MitDenMetadaten() throws Exception {
    // Given
    byte[] bytes = {1, 2, 3};
    ArgumentCaptor<InputStreamSource> inhalt = ArgumentCaptor.forClass(InputStreamSource.class);
    when(service.upload(eq(PRINCIPAL), eq(CARD), eq("skizze.png"), inhalt.capture()))
        .thenReturn(angelegt("skizze.png"));

    // When / Then
    mvc.perform(
            multipart(LISTE)
                .file(new MockMultipartFile("file", "skizze.png", "image/png", bytes))
                .principal(gebunden))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(ANHANG))
        .andExpect(jsonPath("$.cardId").value(CARD))
        .andExpect(jsonPath("$.filename").value("skizze.png"))
        .andExpect(jsonPath("$.contentType").value("image/png"))
        .andExpect(jsonPath("$.size").value(3))
        .andExpect(jsonPath("$.createdAt").value("2026-12-29T08:15:00Z"));
    assertThat(inhalt.getValue().getInputStream().readAllBytes()).isEqualTo(bytes);
  }

  @Test
  void upload_ohneDateiname_nenntDieDateiWieImBrowser() throws Exception {
    // Given
    MockMultipartFile ohneNamen = mock(MockMultipartFile.class);
    when(ohneNamen.getName()).thenReturn("file");
    when(service.upload(eq(PRINCIPAL), eq(CARD), eq("datei"), any())).thenReturn(angelegt("datei"));

    // When / Then
    mvc.perform(multipart(LISTE).file(ohneNamen).principal(gebunden))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.filename").value("datei"));
  }

  @Test
  void upload_mitAnderemFeldnamen_ergibt400() throws Exception {
    // When / Then
    mvc.perform(
            multipart(LISTE)
                .file(new MockMultipartFile("datei", "skizze.png", "image/png", new byte[] {1}))
                .principal(gebunden))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }

  @Test
  void upload_mitAnderemZugang_ergibt403() throws Exception {
    // Given
    when(service.upload(eq(PRINCIPAL), eq(CARD), eq("skizze.png"), any()))
        .thenThrow(new AnhangNurMitAppZugangException());

    // When / Then
    mvc.perform(
            multipart(LISTE)
                .file(new MockMultipartFile("file", "skizze.png", "image/png", new byte[] {1}))
                .principal(gebunden))
        .andExpect(status().isForbidden());
  }

  // --- Grenzen abfragen (Issue #2518, Plan #2513) ----------------------------

  @Test
  void limits_liefertGroesseUndHoechstzahl() throws Exception {
    // Given
    when(service.limits(PRINCIPAL)).thenReturn(new AttachmentLimits(10_485_760L, 20));

    // When / Then
    mvc.perform(get(GRENZEN).principal(gebunden))
        .andExpect(status().isOk())
        .andExpect(
            content().json("{\"maxBytes\":10485760,\"maxPerCard\":20}", JsonCompareMode.STRICT));
  }

  @Test
  void limits_ohneBindung_ergibt409() throws Exception {
    // Given
    when(service.limits(PRINCIPAL)).thenThrow(new TokenNotBoundException());

    // When / Then
    mvc.perform(get(GRENZEN).principal(gebunden)).andExpect(status().isConflict());
  }

  @Test
  void limits_ohneKanbanPrincipal_ergibt409OhneDienst() throws Exception {
    // When / Then
    mvc.perform(
            get(GRENZEN).principal(new UsernamePasswordAuthenticationToken(7L, null, List.of())))
        .andExpect(status().isConflict());
    verifyNoInteractions(service);
  }

  @Test
  void limits_beiFremdemBoard_ergibt404MitEigenemText() throws Exception {
    // Given
    when(service.limits(PRINCIPAL)).thenThrow(new AttachmentUploadUnavailableException());

    // When / Then
    mvc.perform(get(GRENZEN).principal(gebunden))
        .andExpect(status().isNotFound())
        .andExpect(
            result ->
                assertThat(result.getResolvedException())
                    .isInstanceOf(AttachmentUploadUnavailableException.class));
  }

  private static AttachmentView angelegt(String name) {
    return new AttachmentView(
        ANHANG, CARD, name, "image/png", 3L, Instant.parse("2026-12-29T08:15:00Z"));
  }
}
