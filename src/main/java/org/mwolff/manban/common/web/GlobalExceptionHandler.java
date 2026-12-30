package org.mwolff.manban.common.web;

import java.net.URI;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.mwolff.manban.common.FieldScopedException;
import org.mwolff.manban.common.MitProblemTyp;
import org.mwolff.manban.common.i18n.Sprache;
import org.mwolff.manban.common.i18n.Texte;
import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Globaler Fehler-Handler (Issue #0081): mappt alle Fehler auf RFC-9457 Problem Details ({@code
 * application/problem+json}) und ist damit die einzige Stelle für Fehler-Mapping (CLAUDE-java.md
 * §6.3).
 *
 * <ul>
 *   <li>{@code @ResponseStatus}-annotierte Domänenexceptions behalten ihren Statuscode (generischer
 *       Annotation-Lookup statt Einzel-Handler je Exception); als {@code detail} dient die
 *       kuratierte Exception-Message bzw. der {@code reason} der Annotation.
 *   <li>Exceptions mit {@link MitProblemTyp} tragen dessen Problem-Typ als {@code type} (Issue
 *       #1918); alle anderen behalten {@code about:blank}.
 *   <li>Bean-Validation-Fehler ({@link MethodArgumentNotValidException}) ergeben 400 mit einer
 *       {@code fieldErrors}-Extension (Feld → Meldung).
 *   <li>Unique-Verletzungen der Datenbank ergeben 409 statt 500 (Issue #496) — die Anfrage war
 *       fachlich gültig und kollidierte nur mit dem aktuellen Datenstand; ein erneuter Versuch kann
 *       gelingen. Andere Integritätsverstöße bleiben 500.
 *   <li>Unerwartete Exceptions ergeben 500 mit generischem {@code detail} — keine Stacktraces oder
 *       internen Details nach außen (CLAUDE-security.md Grundprinzip 6); intern wird geloggt.
 *   <li>Framework-Fehler (405, 406, unlesbarer Body, …) behandelt die Basisklasse {@link
 *       ResponseEntityExceptionHandler} mit unveränderten Statuscodes ebenfalls als Problem
 *       Details.
 * </ul>
 *
 * <p><strong>Sprache (Issue #1640, Plan #1638 A5).</strong> Die eigenen Texte dieses Handlers und
 * die einer {@link UebersetzbareMeldung} erscheinen in der Sprache der Anfrage nach Zugangsart
 * ({@link Texte#spracheDerAnfrage()}): Deutsch bei Token-Autorität, sonst die eingestellte Sprache.
 * Andere Exceptions behalten ihre {@code getMessage()}. Scheitert die Abfrage der
 * Spracheinstellung, gilt Deutsch — ein Datenbankfehler darf seine eigene Fehlerantwort nicht
 * verhindern.
 */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  /** Problem-Typ einer Ablehnung ohne eigene Art (RFC 9457, Abschnitt 4.2.1). */
  private static final URI OHNE_EIGENEN_TYP = URI.create("about:blank");

  private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  /** Schlüssel des generischen {@code detail} für unerwartete Fehler — ohne interne Details. */
  static final String INTERNAL_ERROR_DETAIL = "common.fehler.intern";

  /**
   * Schlüssel des {@code detail} für Bean-Validation-Fehler; Einzelheiten in {@code fieldErrors}.
   */
  static final String VALIDATION_DETAIL = "common.fehler.validierung";

  /** Schlüssel der Fallback-Meldung für Feldfehler ohne eigene Message. */
  static final String FIELD_ERROR_FALLBACK = "common.fehler.ungueltiger-wert";

  /**
   * Schlüssel des {@code detail} für Unique-Kollisionen — ohne Constraint-Namen oder Treibertext.
   */
  static final String CONFLICT_DETAIL = "common.fehler.konflikt";

  /**
   * Schlüssel des {@code detail} für eine zu große Datei (Issue #2515) — ohne die Grenze als Zahl.
   */
  static final String ZU_GROSS_DETAIL = "common.fehler.datei-zu-gross";

  /** SQLState einer Unique-Verletzung ({@code unique_violation}, SQL-Standard-Klasse 23). */
  private static final String SQLSTATE_UNIQUE_VIOLATION = "23505";

  private final Texte texte;

  GlobalExceptionHandler(Texte texte) {
    this.texte = texte;
  }

  /**
   * Mappt {@code @ResponseStatus}-annotierte Domänenexceptions generisch auf ihren annotierten
   * Statuscode; alles Unannotierte wird als unerwarteter Fehler mit 500 beantwortet.
   */
  @ExceptionHandler(Exception.class)
  ProblemDetail handleException(Exception ex) {
    ResponseStatus responseStatus =
        AnnotatedElementUtils.findMergedAnnotation(ex.getClass(), ResponseStatus.class);
    if (responseStatus == null) {
      LOG.error("Unerwarteter Fehler", ex);
      return problem(HttpStatus.INTERNAL_SERVER_ERROR, text(INTERNAL_ERROR_DETAIL));
    }
    HttpStatus status = responseStatus.code();
    // Detail einmal berechnen und wiederverwenden: `detailOf` behandelt den Fall einer fehlenden
    // Exception-Meldung bereits (Rueckfall auf die Statusbezeichnung) und liefert garantiert einen
    // Wert. Ein zweiter Null-Guard an der Feldmeldung waere unerreichbar.
    String detail = detailOf(ex, responseStatus, status);
    ProblemDetail problem = problem(status, detail);
    // Feldbezogene Domaenenexceptions bekommen dieselbe `fieldErrors`-Form wie Bean-Validation.
    // Ohne sie traegt die Antwort nur `detail`, und ein Client kann zwei Ablehnungen desselben
    // Aufrufs nicht auseinanderhalten (Issue #607).
    if (ex instanceof FieldScopedException scoped) {
      problem.setProperty("fieldErrors", Map.of(scoped.field(), detail));
    }
    // Ein eigener Problem-Typ laesst den Client die Ablehnung erkennen, ohne den uebersetzten
    // `detail` zu lesen (Issue #1918); ohne ihn bleibt `type` wie bisher `about:blank`.
    if (ex instanceof MitProblemTyp mitTyp) {
      problem.setType(URI.create(mitTyp.problemTyp()));
    }
    return problem;
  }

  /**
   * Integritätsverstöße der Datenbank: Unique-Kollisionen ergeben 409, alles andere bleibt 500
   * (Issue #496).
   *
   * <p>Hintergrund: Kartennummern ({@code uq_card_number}) und aktive Positionen ({@code
   * uq_card_active_position}) werden ungesperrt gelesen und danach geschrieben. Zwei gleichzeitige,
   * jeweils fachlich gültige Anfragen berechnen denselben Wert; eine verliert das Rennen. Sie als
   * Serverfehler abzuweisen ist irreführend — 409 sagt zutreffend, dass die Anfrage mit dem
   * aktuellen Stand kollidierte und ein erneuter Versuch gelingen kann. Das Rennen selbst beseitigt
   * dieser Handler nicht (Issue #499).
   *
   * <p>Unterschieden wird über den {@link SQLException#getSQLState() SQLState} der Ursachenkette,
   * nicht über den Constraint-Namen: Der Name kommt nur auf dem JPA-Pfad strukturiert an (Hibernate
   * {@code ConstraintViolationException}); Positionskollisionen entstehen aber auch im
   * JdbcTemplate-Pfad, wo er nur in der Fehlermeldung steht — und deren Detailzeile enthält bei
   * PostgreSQL Nutzerdaten, taugt also nicht zum Parsen. Der SQLState ist dagegen ein
   * SQL-Standardcode und trennt genau das Gewünschte: {@code 23505} (Unique-Kollision,
   * wiederholbar) von {@code 23502}/{@code 23503}/{@code 23514} (NOT NULL, Fremdschlüssel, Check) —
   * allesamt Programmfehler, die weiterhin als 500 geloggt und beantwortet werden.
   */
  @ExceptionHandler(DataIntegrityViolationException.class)
  ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
    if (!isUniqueViolation(ex)) {
      LOG.error("Integritätsverstoß ohne Wiederholungsaussicht", ex);
      return problem(HttpStatus.INTERNAL_SERVER_ERROR, text(INTERNAL_ERROR_DETAIL));
    }
    LOG.warn("Unique-Kollision — als 409 beantwortet", ex);
    return problem(HttpStatus.CONFLICT, text(CONFLICT_DETAIL));
  }

  /**
   * Sucht in der Ursachenkette eine {@link SQLException} mit dem SQLState einer Unique-Kollision.
   */
  private static boolean isUniqueViolation(Throwable ex) {
    for (@Nullable Throwable cause = ex; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sql
          && SQLSTATE_UNIQUE_VIOLATION.equals(sql.getSQLState())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Bean-Validation-Fehler: 400 plus {@code fieldErrors}-Extension (Feld → Meldung).
   *
   * <p>Der Rückgabetyp ist {@code @Nullable}, weil {@link
   * ResponseEntityExceptionHandler#handleMethodArgumentNotValid} ihn so deklariert — seit Spring
   * Framework 7 mit JSpecify — und Sonar java:S2638 Overrides dagegen abgleicht. Diese
   * Implementierung gibt trotzdem nie null zurück.
   *
   * <p>Die Feldmeldungen interpoliert Bean Validation schon vorher, in der Locale aus {@code
   * config.SpracheLocaleConfig}; hier wird nur der Rückfall für eine fehlende Meldung übersetzt.
   */
  @Override
  protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    Sprache sprache = texte.spracheDerAnfrage();
    ProblemDetail problem = problem(status, texte.text(sprache, VALIDATION_DETAIL));
    Map<String, String> fieldErrors = new LinkedHashMap<>();
    for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
      String message = fieldError.getDefaultMessage();
      fieldErrors.putIfAbsent(
          fieldError.getField(),
          message == null ? texte.text(sprache, FIELD_ERROR_FALLBACK) : message);
    }
    problem.setProperty("fieldErrors", fieldErrors);
    return ResponseEntity.status(status).headers(headers).body(problem);
  }

  /**
   * Zu große Datei oder Anfrage: 413 mit eigenem Text in der Sprache der Anfrage (Issue #2515, Plan
   * #2513 A7). Die Grenze setzt allein Spring beim Lesen der Anfrage; der Text nennt sie nicht als
   * Zahl (E6), weil die Ausnahme sie nicht trägt (−1) und ein Betreiber sie ändern kann. So
   * unterscheidet ein Client „zu groß“ (413) von „Höchstzahl erreicht“ (409, {@code
   * attachment.limit}).
   *
   * <p>Rückgabetyp {@code @Nullable} wie in der Basisklasse (siehe {@link
   * #handleMethodArgumentNotValid}); diese Implementierung gibt nie null zurück.
   */
  @Override
  protected @Nullable ResponseEntity<Object> handleMaxUploadSizeExceededException(
      MaxUploadSizeExceededException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    return ResponseEntity.status(status)
        .headers(headers)
        .body(problem(status, text(ZU_GROSS_DETAIL)));
  }

  /**
   * Framework-Fehler (405, 406, unlesbarer Body, …) tragen ihren {@code type} ausdrücklich, wie die
   * eigenen Antworten (siehe {@link #problem}).
   */
  @Override
  protected ResponseEntity<Object> createResponseEntity(
      @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
    if (body instanceof ProblemDetail problem && problem.getType() == null) {
      problem.setType(OHNE_EIGENEN_TYP);
    }
    return super.createResponseEntity(body, headers, statusCode, request);
  }

  /**
   * Problem Details mit ausdrücklichem {@code type}. Seit Spring Framework 7 ist er ohne Angabe
   * null und fiele aus der Antwort; die API-Beschreibung sagt {@code about:blank} zu (Issue #2498).
   */
  private static ProblemDetail problem(HttpStatusCode status, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setType(OHNE_EIGENEN_TYP);
    return problem;
  }

  /** Ein eigener Text dieses Handlers in der Sprache der Anfrage. */
  private String text(String schluessel) {
    return texte.text(texte.spracheDerAnfrage(), schluessel);
  }

  /**
   * Kuratiertes {@code detail}: der übersetzte Text einer {@link UebersetzbareMeldung}, sonst
   * Annotation-{@code reason}, sonst Message, sonst Status-Phrase.
   */
  private String detailOf(Exception ex, ResponseStatus responseStatus, HttpStatus status) {
    if (ex instanceof UebersetzbareMeldung meldung) {
      return texte.text(texte.spracheDerAnfrage(), meldung);
    }
    if (!responseStatus.reason().isEmpty()) {
      return responseStatus.reason();
    }
    @Nullable String message = ex.getMessage();
    return message == null ? status.getReasonPhrase() : message;
  }
}
