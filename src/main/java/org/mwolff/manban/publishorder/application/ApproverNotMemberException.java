package org.mwolff.manban.publishorder.application;

import org.mwolff.manban.common.i18n.UebersetzbareMeldung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die Person ist kein Mitglied des Projekts und darf darum nicht auf die Liste der
 * Freigabeberechtigten (Issue #2317, Plan #2310 E20). 404 wie {@code MemberNotFoundException}: Die
 * Antwort verrät nicht, ob es das Konto gibt.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ApproverNotMemberException extends RuntimeException implements UebersetzbareMeldung {

  public ApproverNotMemberException() {
    super("Die Person ist kein Mitglied des Projekts.");
  }

  @Override
  public String schluessel() {
    return "publishorder.freigabe.kein-mitglied";
  }
}
