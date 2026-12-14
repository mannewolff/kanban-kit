package org.mwolff.manban.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.mwolff.manban.accesstoken.web.security.KitStrictnessFilter;
import org.mwolff.manban.accesstoken.web.security.PatAuthenticationFilter;
import org.mwolff.manban.accesstoken.web.security.PruefZugangFilter;
import org.mwolff.manban.auth.web.security.ApiAusprobierFilter;
import org.mwolff.manban.auth.web.security.DisabledUserGuardFilter;
import org.mwolff.manban.auth.web.security.SessionAuthenticationFilter;
import org.mwolff.manban.auth.web.security.VorschauFilter;
import org.mwolff.manban.auth.web.security.VorschauSchreibsperreFilter;
import org.mwolff.manban.ratelimit.web.ThroughputFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Zentrale Web-Security und zugleich die anwendungsweite Composition-Root der Filterkette.
 *
 * <p>Die Klasse liegt bewusst außerhalb der Fachmodule (Issue #438): Sie verdrahtet Adapter aus
 * {@code auth} und {@code accesstoken}, und genau diese Verdrahtung schloss zuvor — als Teil des
 * {@code auth}-Moduls — den Modulzyklus {@code auth → accesstoken → board → project → auth}. Als
 * modulfreie Composition-Root darf sie beide Seiten kennen, ohne dass die Fachmodule einander
 * kennen müssen.
 *
 * <ul>
 *   <li>Zustandslos: kein Server-Session-Store; Authentifizierung über das signierte Session-Cookie
 *       ({@link SessionAuthenticationFilter}).
 *   <li>Default-Deny für {@code /api/**} (außer den öffentlichen Auth-Endpunkten); statische
 *       Inhalte und die React-App unter {@code /} bleiben offen. Die Pfadregeln stehen geordnet in
 *       {@link ApiZugang} (Issue #1402).
 *   <li>Unauthentifizierte API-Zugriffe → 401 (kein Redirect auf eine Login-Seite).
 *   <li>Board-Bindung (Issue #836): Ein an ein Board gebundenes Zugriffs-Token erreicht
 *       ausschließlich {@code /api/kanban/**}; die übrige {@code /api/**}-Oberfläche verlangt die
 *       Session-Authority oder {@code AUTH_PAT_UNBOUND} und antwortet einem gebundenen Token mit
 *       403 — unabhängig von den Rollen des Erstellers, einschließlich Plattform-Admin.
 *   <li>CSRF: Der Synchronizer-Token entfällt bewusst — es gibt keine Server-Session, und das
 *       Auth-Cookie ist {@code HttpOnly; SameSite=Strict}, wird also nie cross-site gesendet. Damit
 *       ist der zustandslose Cookie-Ansatz CSRF-resistent.
 *   <li>Ausprobieren aus der API-Übersicht (Issue #1366): Ein Aufruf mit dem Kennzeichen {@code
 *       X-Api-Ausprobieren} kommt nur für aktive Plattform-Admins durch ({@link
 *       ApiAusprobierFilter}, vor den Auth-Filtern); trägt er ein Projekt-Token, gilt das Token.
 *   <li>Vorschau „Ansicht als XY“ (Issue #1919): Der {@link VorschauFilter} läuft nach den
 *       Auth-Filtern und vor der Sperrprüfung; in einer gültigen Vorschau macht er XY zum
 *       Principal.
 *   <li>Zugang der Prüfung (Issue #2364): Der {@link PruefZugangFilter} läuft nach der
 *       Durchsatzbremse und lässt einem Zugang der Art {@code PRUEFUNG} nur vier Aufrufe.
 *   <li>Schreibsperre der Vorschau (Issue #1920): Der {@link VorschauSchreibsperreFilter} läuft
 *       nach der Sperrprüfung und der Durchsatzbremse und weist in der Vorschau verändernde Aufrufe
 *       und die persönlichen Pfade ab.
 *   <li>Strenge-Stufe des Kits (Issue #2014): Der {@link KitStrictnessFilter} läuft zuletzt und
 *       legt den Header {@code X-Kit-Strictness} eines gebundenen Tokens am Projekt ab.
 * </ul>
 *
 * <p>2FA-Vorbereitung: Der zweite Faktor hängt im Login-Flow (LoginCodeController / LoginService),
 * nicht hier — die Filterkette bleibt unverändert.
 */
// PMD.CouplingBetweenObjects: Mit Issue #2364 kommt der PruefZugangFilter dazu. Als
// Composition-Root
// muss die Klasse jeden Filter der Kette kennen; eine Aufteilung verteilte die Reihenfolge der
// Kette
// auf mehrere Stellen, und gerade sie soll an einer Stelle lesbar sein.
@SuppressWarnings("PMD.CouplingBetweenObjects")
@Configuration
@EnableWebSecurity
class SecurityConfig {

  // CSRF bewusst deaktiviert (Sonar java:S4502): das Auth-Cookie ist HttpOnly + SameSite=Strict +
  // Secure (SessionCookieManager) und wird daher nie cross-site gesendet — der zustandslose
  // Cookie-Ansatz ist von sich aus CSRF-resistent, ein Synchronizer-Token wäre wirkungslose
  // Zusatzkomplexität. Siehe CLAUDE-security.md, Abschnitt "Session-Cookie — Sicherheitsmodell".
  @SuppressWarnings("java:S4502")
  @Bean
  SecurityFilterChain filterChain(
      HttpSecurity http,
      SessionAuthenticationFilter sessionFilter,
      PatAuthenticationFilter patFilter,
      DisabledUserGuardFilter disabledGuard,
      ThroughputFilter throughputFilter,
      ApiAusprobierFilter ausprobierFilter,
      VorschauFilter vorschauFilter,
      PruefZugangFilter pruefZugang,
      VorschauSchreibsperreFilter schreibsperre,
      KitStrictnessFilter kitStrictness)
      throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth -> {
              // Interne Container-Re-Dispatches (ASYNC bei SseEmitter-Streams, ERROR bei der
              // Fehlerseite) nicht erneut autorisieren: dort ist kein SecurityContext gesetzt,
              // sonst 403 auf dem bereits committeten SSE-Stream (Reconnect-Sturm). Der REQUEST-
              // Dispatch bleibt voll autorisiert; DispatcherType setzt der Container, nicht der
              // Client — nicht fälschbar.
              auth.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll();
              // Die Pfadregeln kommen aus der geordneten Zugangs-Tabelle (Issue #1402), in
              // ihrer Reihenfolge — der erste Treffer gilt. Die Erläuterung je Gruppe steht
              // dort; dieselbe Tabelle nennt der API-Beschreibung den Zugang je Pfad.
              for (ApiZugang.Pfadgruppe gruppe : ApiZugang.GRUPPEN) {
                regelFuer(
                    gruppe.zugang(), auth.requestMatchers(gruppe.muster().toArray(String[]::new)));
              }
              auth.anyRequest().permitAll();
            })
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                    (request, response, ex) ->
                        response.sendError(HttpServletResponse.SC_UNAUTHORIZED)))
        .addFilterBefore(sessionFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(patFilter, UsernamePasswordAuthenticationFilter.class)
        // Ausprobieren aus der API-Übersicht (Issue #1438): vor den Auth-Filtern, denn bei
        // Kennzeichen plus Projekt-Token nimmt er das Session-Cookie aus der Anfrage, damit das
        // Token gilt.
        .addFilterBefore(ausprobierFilter, SessionAuthenticationFilter.class)
        // Vorschau „Ansicht als XY“ (Issue #1919): nach dem Session-Filter, denn das Cookie gilt
        // nur mit der Sitzung desselben Admins, und vor der Sperrprüfung, die in der Vorschau den
        // handelnden Admin aus ihrem Kontext prüft.
        .addFilterAfter(vorschauFilter, SessionAuthenticationFilter.class)
        // Läuft nach beiden Auth-Filtern und der Vorschau: sperrt authentifizierte Anfragen
        // gesperrter Konten (Session wie PAT), indem der Kontext geleert wird.
        .addFilterAfter(disabledGuard, VorschauFilter.class)
        // Durchsatzbremse (Issue #1002): nach der Sperrprüfung, denn sie braucht die Person —
        // anders als die Auth-Bremse, die vor der Kette an der Herkunft zählt
        // (RateLimitFilterConfig).
        // Ein gesperrtes Konto kommt hier ohne Authentifizierung an und wird nicht gezählt.
        .addFilterAfter(throughputFilter, DisabledUserGuardFilter.class)
        // Zugang der Prüfung (Issue #2364): hinter der Durchsatzbremse, damit auch abgewiesene
        // Aufrufe zählen. Die Schreibsperre darunter hängt an derselben Stelle; bei gleicher
        // Position gilt die Reihenfolge des Einhängens.
        .addFilterAfter(pruefZugang, ThroughputFilter.class)
        // Schreibsperre der Vorschau (Issue #1920): nach der Sperrprüfung, denn sie liest den
        // Kontext der Vorschau, den der VorschauFilter ablegt; hinter der Durchsatzbremse, damit
        // auch abgewiesene Aufrufe zählen.
        .addFilterAfter(schreibsperre, ThroughputFilter.class)
        // Strenge-Stufe des Kits (Issue #2014): ganz hinten, denn sie braucht das gebundene Token
        // aus dem PAT-Filter und soll nur zählen, was Sperrprüfung und Bremse durchgelassen haben.
        .addFilterAfter(kitStrictness, VorschauSchreibsperreFilter.class);
    return http.build();
  }

  /**
   * Übersetzt die Zugangsart einer Gruppe in die Autorisierungsregel von Spring Security. Als
   * Switch-Ausdruck, damit der Compiler eine neue Zugangsart ohne Regel ablehnt.
   */
  private static AuthorizeHttpRequestsConfigurer<HttpSecurity>
          .AuthorizationManagerRequestMatcherRegistry
      regelFuer(
          ApiZugang.Zugangsart zugang,
          AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizedUrl regel) {
    return switch (zugang) {
      case OEFFENTLICH -> regel.permitAll();
      case NUR_SESSION -> regel.hasAuthority(SessionAuthenticationFilter.AUTHORITY);
      case NUR_PROJEKT_TOKEN -> regel.hasAuthority(PatAuthenticationFilter.AUTHORITY);
      case SESSION_ODER_UNGEBUNDENES_TOKEN ->
          regel.hasAnyAuthority(
              SessionAuthenticationFilter.AUTHORITY, PatAuthenticationFilter.UNBOUND_AUTHORITY);
    };
  }

  /**
   * Hält den {@link ThroughputFilter} aus der Servlet-Filterkette heraus (Issue #1002).
   *
   * <p>Spring Boot registriert jede Filter-Bean zusätzlich direkt im Container. Dort liefe dieser
   * Filter ein zweites Mal, außerhalb der Security-Kette — und gerade die Reihenfolge nach der
   * Authentifizierung ist sein Zweck. Er gehört ausschließlich in die Kette oben.
   */
  @Bean
  FilterRegistrationBean<ThroughputFilter> throughputFilterOutsideTheServletChain(
      ThroughputFilter throughputFilter) {
    FilterRegistrationBean<ThroughputFilter> registration =
        new FilterRegistrationBean<>(throughputFilter);
    registration.setEnabled(false);
    return registration;
  }

  /**
   * Hält den {@link ApiAusprobierFilter} aus der Servlet-Filterkette heraus (Issue #1438), aus
   * demselben Grund wie beim {@link ThroughputFilter}: Er gehört ausschließlich vor die Auth-Filter
   * der Kette oben.
   */
  @Bean
  FilterRegistrationBean<ApiAusprobierFilter> ausprobierFilterOutsideTheServletChain(
      ApiAusprobierFilter ausprobierFilter) {
    FilterRegistrationBean<ApiAusprobierFilter> registration =
        new FilterRegistrationBean<>(ausprobierFilter);
    registration.setEnabled(false);
    return registration;
  }

  /**
   * Hält den {@link VorschauFilter} aus der Servlet-Filterkette heraus (Issue #1919), aus demselben
   * Grund wie beim {@link ThroughputFilter}: Er braucht die Authentifizierung der Kette oben und
   * gehört ausschließlich zwischen deren Auth-Filter und die Sperrprüfung.
   */
  @Bean
  FilterRegistrationBean<VorschauFilter> vorschauFilterOutsideTheServletChain(
      VorschauFilter vorschauFilter) {
    FilterRegistrationBean<VorschauFilter> registration =
        new FilterRegistrationBean<>(vorschauFilter);
    registration.setEnabled(false);
    return registration;
  }

  /**
   * Hält den {@link PruefZugangFilter} aus der Servlet-Filterkette heraus (Issue #2364), aus
   * demselben Grund wie beim {@link KitStrictnessFilter}: Vorab fände er keine Anmeldung, ließe die
   * Anfrage durch und würde in der Kette oben übersprungen.
   */
  @Bean
  FilterRegistrationBean<PruefZugangFilter> pruefZugangFilterOutsideTheServletChain(
      PruefZugangFilter pruefZugang) {
    FilterRegistrationBean<PruefZugangFilter> registration =
        new FilterRegistrationBean<>(pruefZugang);
    registration.setEnabled(false);
    return registration;
  }

  /**
   * Hält den {@link VorschauSchreibsperreFilter} aus der Servlet-Filterkette heraus (Issue #1920),
   * aus demselben Grund wie beim {@link ThroughputFilter}: Er braucht den Kontext der Vorschau aus
   * der Kette oben und gehört ausschließlich hinter deren Sperrprüfung.
   */
  @Bean
  FilterRegistrationBean<VorschauSchreibsperreFilter> schreibsperreOutsideTheServletChain(
      VorschauSchreibsperreFilter schreibsperre) {
    FilterRegistrationBean<VorschauSchreibsperreFilter> registration =
        new FilterRegistrationBean<>(schreibsperre);
    registration.setEnabled(false);
    return registration;
  }

  /**
   * Hält den {@link KitStrictnessFilter} aus der Servlet-Filterkette heraus (Issue #2014), aus
   * demselben Grund wie beim {@link ThroughputFilter}: Er braucht die Authentifizierung der Kette
   * oben. Liefe er zusätzlich vor ihr im Container, fände er dort keine und markierte die Anfrage
   * als gefiltert — in der Kette würde er dann übersprungen.
   */
  @Bean
  FilterRegistrationBean<KitStrictnessFilter> kitStrictnessFilterOutsideTheServletChain(
      KitStrictnessFilter kitStrictness) {
    FilterRegistrationBean<KitStrictnessFilter> registration =
        new FilterRegistrationBean<>(kitStrictness);
    registration.setEnabled(false);
    return registration;
  }
}
