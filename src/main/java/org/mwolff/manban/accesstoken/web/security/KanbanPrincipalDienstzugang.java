package org.mwolff.manban.accesstoken.web.security;

import java.util.Optional;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.project.application.ProjektDienstzugang;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Nennt Konto und gebundenes Projekt aus dem {@link KanbanPrincipal} der laufenden Anfrage, wenn
 * sie mit einem Zugang des Kits läuft (Issue #2314, Plan #2310 E2, E18). Dort legt ihn der {@link
 * PatAuthenticationFilter} ab.
 *
 * <p>Der Sicherheitskontext gehört genau dieser Anfrage: Eine Anfrage mit Anmeldung im Browser, mit
 * einem gewöhnlichen Zugang oder ohne Anfrage überhaupt (Hintergrundjob) bekommt ein leeres
 * Ergebnis — auch wenn sie dasselbe Konto nennt.
 */
@Component
class KanbanPrincipalDienstzugang implements ProjektDienstzugang {

  @Override
  public Optional<Dienstzugang> aktuell() {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null
        || !(authentication.getDetails() instanceof KanbanPrincipal principal)
        || !principal.kitZugang()) {
      return Optional.empty();
    }
    Long projekt = principal.projectId();
    return projekt == null
        ? Optional.empty()
        : Optional.of(new Dienstzugang(principal.userId(), projekt));
  }
}
