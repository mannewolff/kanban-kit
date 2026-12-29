package org.mwolff.manban.kanbancompat.application;

import static org.mwolff.manban.kanbancompat.application.KanbanBindung.requireBound;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.mwolff.manban.accesstoken.application.KanbanPrincipal;
import org.mwolff.manban.attachment.application.AttachmentNotFoundException;
import org.mwolff.manban.attachment.application.AttachmentService;
import org.mwolff.manban.attachment.application.AttachmentService.AttachmentView;
import org.mwolff.manban.attachment.application.AttachmentService.Download;
import org.mwolff.manban.card.application.CardIngestService;
import org.mwolff.manban.card.application.CardNotFoundException;
import org.mwolff.manban.project.application.ProjectNotFoundException;
import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Service;

/**
 * Zugang der Kanban-Strecke zu den Anhängen einer Karte des gebundenen Boards: lesen mit jedem
 * gebundenen Token (Plan #1694), hochladen nur mit dem Zugang der Desktop-App (Plan #2513). Löschen
 * gibt es hier nicht. Ein eigener Service nach dem Vorbild von {@link KanbanArchivService}.
 *
 * <p>Reichweite beim Lesen wie die übrigen Leseaufrufe: nur mit gebundenem Token, nur Karten des
 * gebundenen Boards, Papierkorb unsichtbar. Eine Karte außerhalb dieser Grenze und ein
 * Token-Besitzer, der kein Mitglied mehr ist, enden wie ein unbekannter Anhang, damit das Token
 * nicht erfährt, ob Karte oder Anhang existieren. Kein Verlaufseintrag (A10), auch nicht beim
 * Hochladen.
 *
 * <p>Das Hochladen prüft hier nur, was am Zugang hängt. Recht, Sicht auf Störungskarten, Sperre bei
 * fremdem Board, Höchstzahl und Dateiart prüft {@link AttachmentService#upload} wie im Browser.
 */
@Service
public class KanbanAnhangService {

  private final CardIngestService ingest;
  private final AttachmentService attachments;

  public KanbanAnhangService(CardIngestService ingest, AttachmentService attachments) {
    this.ingest = ingest;
    this.attachments = attachments;
  }

  /** Die Anhänge einer Karte des gebundenen Boards. */
  public List<AttachmentView> list(KanbanPrincipal principal, long cardId) {
    long boardId = requireBound(principal);
    try {
      ingest.requireReadableOnBoard(principal.userId(), cardId, boardId);
      return attachments.list(principal.userId(), cardId);
    } catch (CardNotFoundException | ProjectNotFoundException e) {
      throw unerreichbar(e);
    }
  }

  /** Ein Anhang einer Karte des gebundenen Boards, über die Karte adressiert. */
  public Download download(KanbanPrincipal principal, long cardId, long attachmentId) {
    long boardId = requireBound(principal);
    try {
      ingest.requireReadableOnBoard(principal.userId(), cardId, boardId);
      return attachments.downloadOnCard(principal.userId(), cardId, attachmentId);
    } catch (CardNotFoundException | ProjectNotFoundException e) {
      throw unerreichbar(e);
    }
  }

  /**
   * Hängt eine Datei an eine Karte des gebundenen Boards, mit den Rechten des Inhabers (Issue
   * #2517). Die Reihenfolge ist Teil des Vertrags: Bindung (409), Zugangsart (403), Karte (404),
   * danach die Prüfungen des {@link AttachmentService}. So erfährt ein Zugang ohne Erlaubnis nichts
   * über Karten, und der Inhalt wird erst gelesen, wenn alle drei bestanden sind.
   *
   * <p>Erlaubt ist genau der Zugang der Desktop-App; jede andere Art, auch eine künftige, ist
   * gesperrt. Eine unerreichbare Karte endet als unbekannte Karte, nicht als unbekannter Anhang.
   */
  public AttachmentView upload(
      KanbanPrincipal principal, long cardId, String filename, InputStreamSource content)
      throws IOException {
    long boardId = requireBound(principal);
    if (!principal.appZugang()) {
      throw new AnhangNurMitAppZugangException();
    }
    ingest.requireReadableOnBoard(principal.userId(), cardId, boardId);
    byte[] bytes;
    try (InputStream in = content.getInputStream()) {
      bytes = in.readAllBytes();
    }
    return attachments.upload(principal.userId(), cardId, filename, bytes);
  }

  /**
   * Dieselbe Antwort wie für einen unbekannten Anhang; die Ursache bleibt nur fürs Protokoll
   * erhalten.
   */
  private static AttachmentNotFoundException unerreichbar(RuntimeException ursache) {
    AttachmentNotFoundException unbekannt = new AttachmentNotFoundException();
    unbekannt.initCause(ursache);
    return unbekannt;
  }
}
