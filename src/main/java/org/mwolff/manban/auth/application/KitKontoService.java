package org.mwolff.manban.auth.application;

import java.time.Clock;
import org.mwolff.manban.auth.domain.AppUser;
import org.mwolff.manban.common.SecureTokens;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Liefert das technische Konto „Kit“ und legt es beim ersten Bedarf an (Issue #2312, Plan #2310 E1,
 * E5). Unter ihm laufen alle Zugänge der Art Kit; es gehört keinem Menschen und hat keine
 * Mitgliedschaft.
 *
 * <p><strong>Nicht anmeldbar:</strong> Die Adresse ist zufällig und liegt unter der reservierten
 * Domäne {@code .invalid} (RFC 2606) — niemand empfängt dort einen Anmeldecode. Ein Passwort gibt
 * es seit V58 für kein Konto mehr. Anmeldung und Personenverwaltung weisen das Konto darüber hinaus
 * am Merkmal {@link AppUser#systemAccount()} ab.
 *
 * <p><strong>Genau eines:</strong> Das Anlegen ist ein {@code INSERT … ON CONFLICT DO NOTHING}
 * gegen den partiellen eindeutigen Index aus V84; danach wird neu gelesen. Zwei gleichzeitige
 * Aufrufe bekommen so dasselbe Konto, und eine Kollision lässt die Transaktion des Aufrufers
 * benutzbar.
 */
@Service
public class KitKontoService {

  /** Fester Anzeigename des Kontos. */
  public static final String ANZEIGENAME = "Kit";

  private final AppUserRepository users;
  private final Clock clock;

  public KitKontoService(AppUserRepository users, Clock clock) {
    this.users = users;
    this.clock = clock;
  }

  /**
   * Die ID des Kit-Kontos; legt es an, wenn es noch keines gibt.
   *
   * @throws IllegalStateException wenn das Konto nach dem Anlegen nicht zu lesen ist
   */
  @Transactional
  public long kitKontoId() {
    return users.findSystemAccount().map(AppUser::requireId).orElseGet(this::anlegenUndLesen);
  }

  private long anlegenUndLesen() {
    users.insertSystemAccountIfAbsent(zufaelligeAdresse(), ANZEIGENAME, clock.instant());
    return users
        .findSystemAccount()
        .map(AppUser::requireId)
        .orElseThrow(() -> new IllegalStateException("Kit-Konto nach dem Anlegen nicht lesbar"));
  }

  private static String zufaelligeAdresse() {
    return "kit-"
        + SecureTokens.sha256Hex(SecureTokens.newToken()).substring(0, 32)
        + "@kit.invalid";
  }
}
