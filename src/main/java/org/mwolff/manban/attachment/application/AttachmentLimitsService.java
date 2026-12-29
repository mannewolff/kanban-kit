package org.mwolff.manban.attachment.application;

import io.swagger.v3.oas.annotations.media.Schema;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.PermissionChecker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;

/**
 * Die Grenzen für Anhänge, wie sie beim Hochladen tatsächlich gelten (Issue #2518, Plan #2513 A5,
 * A6, A8, fachlich #2512 Kriterium 6).
 *
 * <p>Gelesen wird dieselbe Einstellung wie vom Server: {@code
 * spring.servlet.multipart.max-file-size} und {@link ObjectStorageProperties#maxPerCard()}. Nicht
 * über die Bean {@code MultipartConfigElement}: Die fehlt ohne Webserver, und Integrationstests mit
 * {@code WebEnvironment.NONE} starteten dann nicht. Geliefert wird genau {@code max-file-size},
 * nicht das Minimum mit der Grenze je Anfrage. Ein unbegrenzter Wert ({@code -1}) wird nicht
 * unterstützt und hält den Start an, damit die Abfrage nie eine Zahl nennt, die beim Hochladen
 * nicht gilt.
 *
 * <p>Geprüft wird in dieser Reihenfolge: Mitgliedschaft (404), dann fremdes Board (404 mit eigenem
 * Text). Ein Recht zum Hochladen verlangt die Abfrage nicht.
 */
// final: Der Konstruktor wirft — bei einer ableitbaren Klasse wäre das ein Finalizer-Angriffspfad
// (SpotBugs CT_CONSTRUCTOR_THROW).
@Service
public final class AttachmentLimitsService {

  private final long maxBytes;
  private final ObjectStorageProperties properties;
  private final PermissionChecker permissions;
  private final BoardQuelle boardQuelle;

  public AttachmentLimitsService(
      @Value("${spring.servlet.multipart.max-file-size:1MB}") DataSize maxFileSize,
      ObjectStorageProperties properties,
      PermissionChecker permissions,
      BoardQuelle boardQuelle) {
    if (maxFileSize.isNegative()) {
      throw new IllegalStateException(
          "spring.servlet.multipart.max-file-size = "
              + maxFileSize.toBytes()
              + " (unbegrenzt) wird nicht unterstützt; die Abfrage der Grenzen braucht eine"
              + " feste Größe.");
    }
    this.maxBytes = maxFileSize.toBytes();
    this.properties = properties;
    this.permissions = permissions;
    this.boardQuelle = boardQuelle;
  }

  /**
   * Die Grenzen für Anhänge an Karten des Projekts.
   *
   * @throws org.mwolff.manban.project.application.ProjectNotFoundException wenn der Benutzer kein
   *     Mitglied ist (404)
   * @throws AttachmentUploadUnavailableException wenn das Board des Projekts in einem fremden
   *     System liegt (404)
   */
  public AttachmentLimits limits(long userId, long projectId) {
    permissions.requireMembership(userId, projectId);
    if (boardQuelle.istFremd(projectId)) {
      throw new AttachmentUploadUnavailableException();
    }
    return new AttachmentLimits(maxBytes, properties.maxPerCard());
  }

  /** Die Grenzen für Anhänge, wie sie beim Hochladen gelten. */
  @Schema(description = "Die Grenzen für Anhänge, wie sie beim Hochladen gelten.")
  public record AttachmentLimits(
      @Schema(description = "Größte erlaubte Datei in Byte.", example = "10485760") long maxBytes,
      @Schema(description = "Höchstzahl der Anhänge je Karte.", example = "20") int maxPerCard) {}
}
