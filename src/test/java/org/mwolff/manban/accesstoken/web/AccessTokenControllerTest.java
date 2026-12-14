package org.mwolff.manban.accesstoken.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.accesstoken.application.AccessTokenService;
import org.mwolff.manban.accesstoken.application.AccessTokenService.AccessTokenView;
import org.mwolff.manban.accesstoken.application.AccessTokenService.AppZugangZeile;
import org.mwolff.manban.accesstoken.application.AccessTokenService.CreatedAccessToken;
import org.mwolff.manban.accesstoken.application.AccessTokenService.KitZugangView;
import org.mwolff.manban.accesstoken.domain.AccessTokenArt;

/** Unit-Tests des dünnen HTTP-Adapters für die Token-Verwaltung (Service gemockt). */
class AccessTokenControllerTest {

  private AccessTokenService service;
  private AccessTokenController controller;

  @BeforeEach
  void setUp() {
    service = mock(AccessTokenService.class);
    controller = new AccessTokenController(service);
  }

  @Test
  void create_delegatesToServiceAndReturnsResult() {
    // Given
    CreatedAccessToken created = new CreatedAccessToken(1L, "CI", "tk_plain");
    var request = new AccessTokenController.CreateAccessTokenRequest("CI", 7L, 9L, null);
    when(service.create(3L, "CI", 7L, 9L, null)).thenReturn(created);

    // When
    CreatedAccessToken result = controller.create(3L, request);

    // Then
    assertThat(result).isSameAs(created);
  }

  /** Issue #2366: Die Art geht unverändert an den Dienst; er entscheidet, was entstehen darf. */
  @Test
  void create_passesTheKind() {
    // Given
    CreatedAccessToken created = new CreatedAccessToken(1L, "Build-Dienst", "tk_plain");
    var request =
        new AccessTokenController.CreateAccessTokenRequest(
            "Build-Dienst", 7L, 9L, AccessTokenArt.PRUEFUNG);
    when(service.create(3L, "Build-Dienst", 7L, 9L, AccessTokenArt.PRUEFUNG)).thenReturn(created);

    // When
    CreatedAccessToken result = controller.create(3L, request);

    // Then
    assertThat(result).isSameAs(created);
  }

  @Test
  void list_delegatesToService() {
    // Given
    List<AccessTokenView> views =
        List.of(
            new AccessTokenView(
                1L, "CI", null, null, Instant.EPOCH, null, false, AccessTokenArt.STANDARD));
    when(service.list(3L)).thenReturn(views);

    // When
    List<AccessTokenView> result = controller.list(3L);

    // Then
    assertThat(result).isSameAs(views);
  }

  @Test
  void revoke_delegatesToService() {
    // When
    controller.revoke(3L, 5L);

    // Then
    verify(service).revoke(3L, 5L);
  }

  @Test
  void listApp_delegatesToService() {
    // Given
    List<AppZugangZeile> zeilen =
        List.of(
            new AppZugangZeile(
                null, 7L, "Projekt", 9L, "Board", null, false, null, null, AccessTokenArt.APP));
    when(service.appZugaengeAuflisten(3L)).thenReturn(zeilen);

    // When
    List<AppZugangZeile> result = controller.listApp(3L);

    // Then
    assertThat(result).isSameAs(zeilen);
  }

  @Test
  void createApp_delegatesToServiceAndReturnsResult() {
    // Given
    CreatedAccessToken created = new CreatedAccessToken(1L, "Desktop-App", "tk_plain");
    var request = new AccessTokenController.CreateAppZugangRequest(7L, 9L);
    when(service.appZugangAnlegen(3L, 7L, 9L)).thenReturn(created);

    // When
    CreatedAccessToken result = controller.createApp(3L, request);

    // Then
    assertThat(result).isSameAs(created);
  }

  @Test
  void renewApp_delegatesToServiceAndReturnsResult() {
    // Given
    CreatedAccessToken created = new CreatedAccessToken(2L, "Desktop-App", "tk_neu");
    when(service.appZugangErneuern(3L, 5L)).thenReturn(created);

    // When
    CreatedAccessToken result = controller.renewApp(3L, 5L);

    // Then
    assertThat(result).isSameAs(created);
  }

  @Test
  void revokeApp_delegatesToService() {
    // When
    controller.revokeApp(3L, 5L);

    // Then
    verify(service).appZugangWiderrufen(3L, 5L);
  }

  @Test
  void listKit_delegatesToService() {
    // Given
    List<KitZugangView> zugaenge =
        List.of(
            new KitZugangView(
                4L,
                "Rechner",
                7L,
                9L,
                "Board",
                "Erika",
                Instant.EPOCH,
                null,
                false,
                AccessTokenArt.KIT));
    when(service.kitZugaengeAuflisten(3L, 7L)).thenReturn(zugaenge);

    // When
    List<KitZugangView> result = controller.listKit(3L, 7L);

    // Then
    assertThat(result).isSameAs(zugaenge);
  }

  @Test
  void createKit_delegatesToServiceAndReturnsResult() {
    // Given
    CreatedAccessToken created = new CreatedAccessToken(4L, "Rechner", "tk_kit");
    var request = new AccessTokenController.CreateKitZugangRequest(7L, 9L, "Rechner");
    when(service.kitZugangAnlegen(3L, 7L, 9L, "Rechner")).thenReturn(created);

    // When
    CreatedAccessToken result = controller.createKit(3L, request);

    // Then
    assertThat(result).isSameAs(created);
  }

  @Test
  void revokeKit_delegatesToService() {
    // When
    controller.revokeKit(3L, 4L);

    // Then
    verify(service).kitZugangWiderrufen(3L, 4L);
  }
}
