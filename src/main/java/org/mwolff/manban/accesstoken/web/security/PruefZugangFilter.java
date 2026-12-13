package org.mwolff.manban.accesstoken.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.common.i18n.Texte;
import org.mwolff.manban.common.web.Anwendungspfad;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Begrenzt den Zugang der Prüfung im Build-Dienst auf genau vier Aufrufe (Issue #2364, Plan #2363
 * E8): Karten des Boards lesen, den Verlauf einer Karte lesen, eine Karte anlegen und eine Karte
 * ergänzen. Alles andere endet mit 403 und dem Problem-Typ {@value #NICHT_ERLAUBT}.
 *
 * <p><strong>Positivliste:</strong> Ein Endpunkt, der später dazukommt, ist gesperrt, bis er hier
 * steht. Verglichen wird die Methode wörtlich — auch {@code HEAD} und {@code OPTIONS} sind gesperrt
 * — und der Pfad, wie das Routing ihn sieht ({@link Anwendungspfad}); die Karten-ID besteht nur aus
 * Ziffern, damit kein Pfad mit festem Namen an ihre Stelle passt.
 *
 * <p>Jede andere Anmeldung und die Anfrage ohne Anmeldung reicht der Filter durch. Er läuft in der
 * Security-Kette hinter der Durchsatzbremse (siehe {@code SecurityConfig}), damit auch abgewiesene
 * Aufrufe zählen.
 *
 * <p>Die Antwort schreibt der Filter selbst, nach dem Muster des {@code
 * VorschauSchreibsperreFilter}: Vor dem MVC-Stack greift kein {@code @ControllerAdvice}.
 */
@Component
public class PruefZugangFilter extends OncePerRequestFilter {

  /** Problem-Typ der Abweisung. */
  public static final String NICHT_ERLAUBT = "pruefzugang-nicht-erlaubt";

  /** Schlüssel des Hinweises zu {@value #NICHT_ERLAUBT}. */
  static final String NICHT_ERLAUBT_TEXT = "accesstoken.pruefzugang.nicht-erlaubt";

  private static final List<Aufruf> POSITIVLISTE =
      List.of(
          new Aufruf(HttpMethod.GET, Pattern.compile("/api/kanban/items")),
          new Aufruf(HttpMethod.GET, Pattern.compile("/api/kanban/items/[0-9]+/activity")),
          new Aufruf(HttpMethod.POST, Pattern.compile("/api/kanban/items")),
          new Aufruf(HttpMethod.PUT, Pattern.compile("/api/kanban/items/[0-9]+")));

  private final Texte texte;

  public PruefZugangFilter(Texte texte) {
    this.texte = texte;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    if (istPruefZugang() && !erlaubt(request)) {
      rejectAsForbidden(response);
      return;
    }
    filterChain.doFilter(request, response);
  }

  private static boolean istPruefZugang() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    return authentication != null
        && authentication.getDetails() instanceof KanbanPrincipal principal
        && principal.pruefZugang();
  }

  private static boolean erlaubt(HttpServletRequest request) {
    String methode = request.getMethod();
    String pfad = Anwendungspfad.von(request);
    return POSITIVLISTE.stream().anyMatch(aufruf -> aufruf.passtAuf(methode, pfad));
  }

  private void rejectAsForbidden(HttpServletResponse response) throws IOException {
    response.setStatus(HttpStatus.FORBIDDEN.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    // Literal ohne Serialisierung wie im VorschauSchreibsperreFilter: Typ und Text enthalten weder
    // Anführungszeichen noch Backslash.
    response
        .getWriter()
        .write(
            "{\"type\":\"%s\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"%s\"}"
                .formatted(
                    NICHT_ERLAUBT, texte.text(texte.spracheDerAnfrage(), NICHT_ERLAUBT_TEXT)));
  }

  /** Ein erlaubter Aufruf: die Methode und der ganze Pfad. */
  private record Aufruf(HttpMethod methode, Pattern pfad) {

    boolean passtAuf(String andereMethode, String andererPfad) {
      return methode.matches(andereMethode) && pfad.matcher(andererPfad).matches();
    }
  }
}
