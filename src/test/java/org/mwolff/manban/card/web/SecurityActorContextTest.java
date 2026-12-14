package org.mwolff.manban.card.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.card.application.ActorContext.ActorStamp;
import org.mwolff.manban.card.domain.CardActivityOrigin;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Verhaltenstests des {@link SecurityActorContext}: Herkunft aus dem Sicherheitskontext
 * (verifiziert), Modell-Angabe aus dem Header (Selbstauskunft, gekappt).
 */
class SecurityActorContextTest {

  private final SecurityActorContext context = new SecurityActorContext();
  private final MockHttpServletRequest request = new MockHttpServletRequest();

  @BeforeEach
  void setUp() {
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    RequestContextHolder.resetRequestAttributes();
  }

  private static void authenticate(String authority, Object details) {
    var authentication =
        new UsernamePasswordAuthenticationToken(
            7L, null, List.of(new SimpleGrantedAuthority(authority)));
    authentication.setDetails(details);
    SecurityContextHolder.getContext().setAuthentication(authentication);
  }

  @Test
  void current_returnsUnknown_withoutAuthentication() {
    // When / Then
    assertThat(context.current()).isEqualTo(ActorStamp.unknown());
  }

  @Test
  void current_returnsSession_forSessionAuthority() {
    // Given
    authenticate("AUTH_SESSION", null);

    // When / Then
    assertThat(context.current())
        .isEqualTo(new ActorStamp(CardActivityOrigin.SESSION, null, null, null));
  }

  @Test
  void current_returnsTokenWithName_forPatAuthority() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf"));

    // When / Then
    assertThat(context.current())
        .isEqualTo(new ActorStamp(CardActivityOrigin.TOKEN, "Nachtlauf", null, null));
  }

  @Test
  void current_setztAppZugang_ausDemPrincipal() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Desktop-App", true));

    // When / Then: die Herkunft bleibt TOKEN, nur das Merkmal kommt dazu (Plan #2100, E3).
    assertThat(context.current())
        .isEqualTo(new ActorStamp(CardActivityOrigin.TOKEN, "Desktop-App", null, null, true));
  }

  @Test
  void current_laesstAppZugangAus_beiGewoehnlichemToken() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf", false));

    // When / Then
    assertThat(context.current().appZugang()).isFalse();
  }

  @Test
  void current_laesstAppZugangAus_beiSession_auchMitPrincipalInDenDetails() {
    // Given: Das Merkmal gilt nur unter der Token-Authority.
    authenticate("AUTH_SESSION", new KanbanPrincipal(7L, 3L, 1L, 2L, "Desktop-App", true));

    // When / Then
    assertThat(context.current().appZugang()).isFalse();
  }

  @Test
  void current_stempeltZugangsartApp_fuerDenZugangDerApp() {
    // Given (Issue #2208, Plan #2206 E6)
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Desktop-App", true));

    // When / Then
    assertThat(context.current().zugangArt()).isEqualTo(ActorStamp.ZUGANG_APP);
  }

  @Test
  void current_stempeltZugangsartStandard_fuerEinGewoehnlichesToken() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf", false));

    // When / Then
    assertThat(context.current().zugangArt()).isEqualTo(ActorStamp.ZUGANG_STANDARD);
  }

  @Test
  void current_setztKitZugang_undZugangsartStandard_fuerDenZugangDesKits() {
    // Given (Issue #2316, Plan #2310 E3): Der Zugang des Kits ist der Art nach gewöhnlich.
    authenticate("AUTH_PAT", new KanbanPrincipal(9L, 3L, 1L, 2L, "Rechner im Keller", false, true));

    // When
    ActorStamp stamp = context.current();

    // Then
    assertThat(stamp.kitZugang()).isTrue();
    assertThat(stamp.tokenName()).isEqualTo("Rechner im Keller");
    assertThat(stamp.zugangArt()).isEqualTo(ActorStamp.ZUGANG_STANDARD);
  }

  @Test
  void current_laesstKitZugangAus_beiGewoehnlichemToken() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf", false, false));

    // When / Then
    assertThat(context.current().kitZugang()).isFalse();
  }

  @Test
  void current_laesstKitZugangAus_beiSession_auchMitPrincipalInDenDetails() {
    // Given
    authenticate("AUTH_SESSION", new KanbanPrincipal(9L, 3L, 1L, 2L, "Kit", false, true));

    // When / Then
    assertThat(context.current().kitZugang()).isFalse();
  }

  @Test
  void current_stempeltKeineZugangsart_beiSession() {
    // Given: Die Sitzung ist kein Zugang, auch mit einem Principal in den Details.
    authenticate("AUTH_SESSION", new KanbanPrincipal(7L, 3L, 1L, 2L, "Desktop-App", true));

    // When / Then
    assertThat(context.current().zugangArt()).isNull();
  }

  @Test
  void current_stempeltZugangsartStandard_wennDieDetailsKeinPrincipalSind() {
    // Given: defensiv — ein Token, dessen Art unbekannt ist, gilt nicht als App.
    authenticate("AUTH_PAT", "etwas anderes");

    // When / Then
    assertThat(context.current().zugangArt()).isEqualTo(ActorStamp.ZUGANG_STANDARD);
  }

  @Test
  void zugangArt_ohneHerkunft_leer() {
    assertThat(ActorStamp.unknown().zugangArt()).isNull();
  }

  @Test
  void current_returnsTokenWithoutName_whenDetailsAreNoPrincipal() {
    // Given: defensiv — AUTH_PAT, aber die Details sind kein KanbanPrincipal.
    authenticate("AUTH_PAT", "etwas anderes");

    // When / Then
    assertThat(context.current())
        .isEqualTo(new ActorStamp(CardActivityOrigin.TOKEN, null, null, null));
  }

  @Test
  void current_returnsUnknown_forForeignAuthority() {
    // Given: weder Session noch PAT — Herkunft nicht bestimmbar, keine Agent-Übernahme.
    authenticate("ROLE_OTHER", null);

    // When / Then
    assertThat(context.current()).isEqualTo(ActorStamp.unknown());
  }

  @Test
  void current_readsAgentHeader() {
    // Given
    authenticate("AUTH_SESSION", null);
    request.addHeader("X-Agent-Model", "  claude-opus-5  ");

    // When / Then: getrimmt übernommen.
    assertThat(context.current().agent()).isEqualTo("claude-opus-5");
  }

  @Test
  void current_capsAgentHeaderAt100Chars() {
    // Given
    authenticate("AUTH_SESSION", null);
    request.addHeader("X-Agent-Model", "x".repeat(150));

    // When / Then
    assertThat(context.current().agent()).hasSize(100);
  }

  @Test
  void current_ignoresBlankAgentHeader() {
    // Given
    authenticate("AUTH_SESSION", null);
    request.addHeader("X-Agent-Model", "   ");

    // When / Then
    assertThat(context.current().agent()).isNull();
  }

  @Test
  void current_leavesAgentEmpty_withoutRequestContext() {
    // Given: Sicherheitskontext ohne gebundenen Request (z. B. asynchroner Aufruf).
    authenticate("AUTH_SESSION", null);
    RequestContextHolder.resetRequestAttributes();

    // When / Then
    assertThat(context.current())
        .isEqualTo(new ActorStamp(CardActivityOrigin.SESSION, null, null, null));
  }

  @Test
  void current_readsRunHeader_forToken() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf"));
    request.addHeader("X-Night-Run", "2026-10-05T08:58:22.123Z");

    // When / Then
    assertThat(context.current().laufStart()).isEqualTo(Instant.parse("2026-10-05T08:58:22.123Z"));
  }

  @Test
  void current_ignoresRunHeader_forSession() {
    // Given: die Laufkennung gilt nur bei Token-Herkunft (Plan #1423, A3).
    authenticate("AUTH_SESSION", null);
    request.addHeader("X-Night-Run", "2026-10-05T08:58:22.123Z");

    // When / Then
    assertThat(context.current().laufStart()).isNull();
  }

  @Test
  void current_leavesRunEmpty_forTokenWithoutHeader() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf"));

    // When / Then
    assertThat(context.current().laufStart()).isNull();
  }

  @Test
  void current_leavesRunEmpty_forTokenWithInvalidHeader() {
    // Given
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf"));
    request.addHeader("X-Night-Run", "kein Zeitpunkt");

    // When / Then
    assertThat(context.current().laufStart()).isNull();
  }

  @Test
  void current_leavesRunEmpty_forTokenWithoutRequestContext() {
    // Given: Token-Kontext ohne gebundenen Request.
    authenticate("AUTH_PAT", new KanbanPrincipal(7L, 3L, 1L, 2L, "Nachtlauf"));
    RequestContextHolder.resetRequestAttributes();

    // When / Then
    assertThat(context.current().laufStart()).isNull();
  }
}
