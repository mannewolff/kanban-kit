package org.mwolff.manban;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.common.KitNamen;

/**
 * Erzwingt die Schichten- und Paketregeln aus CLAUDE-java.md (§3.1/§6.1/§6.5) mit ArchUnit.
 *
 * <p>Die Regeln bilden die real vorhandene, saubere Architektur ab: Basis-Package {@code
 * org.mwolff.manban}, Fachmodule mit den Sub-Packages {@code domain}, {@code application}, {@code
 * web}, {@code infrastructure}. Das Domänenmodell ist framework-frei; JPA-Entities liegen in {@code
 * infrastructure}, Controller in {@code web}.
 *
 * <p>Bewusst nicht über die {@code archunit-junit5}-Engine
 * ({@code @AnalyzeClasses}/{@code @ArchTest}) ausgeführt: Maven Surefire 3.5.3 registriert die
 * ArchUnit-TestEngine in diesem Projekt nicht (die Regeln liefen dann als „0 Tests" durch, ein
 * bewusst eingebauter Verstoß blieb unentdeckt). Stattdessen werden die Klassen einmalig in {@link
 * ArchitekturKlassen} importiert und die Regeln über reguläre JUnit-Jupiter-Tests geprüft — so
 * werden Verstöße zuverlässig zu Build-Fehlern.
 *
 * <p>Die Aufrufer-Whitelists der rechteprüfungsfreien Ports liegen seit Issue #1076 in {@link
 * PortWhitelistArchitectureTest}.
 */
// PMD.TooManyMethods: Je Regel ein Test, damit ein Verstoß beim Fehlschlag seine Regel nennt. Issue
// #1834 bringt die Regel des Moduls deployment dazu und reißt damit die Schwelle, Plan #2272 die
// des Moduls codeanalyse, Issue #2317 die des Moduls publishorder; Regeln werden nicht
// zusammengelegt, um eine Zahl zu drücken.
@SuppressWarnings("PMD.TooManyMethods")
class ArchitectureTest {

  /**
   * Produktionsklassen ohne Testklassen. Der Import liegt seit Issue #1076 in {@link
   * ArchitekturKlassen}, damit er trotz der Aufteilung auf mehrere Testklassen einmal laeuft.
   */
  // PMD.LooseCoupling: JavaClasses ist der konkrete ArchUnit-API-Typ (kein Interface verfügbar).
  @SuppressWarnings("PMD.LooseCoupling")
  private static final JavaClasses PRODUKTIONSKLASSEN = ArchitekturKlassen.PRODUKTIONSKLASSEN;

  /**
   * Begrenzt {@code <modul>.application} für Fremdmodule auf die aufgezählte Fassade — alles andere
   * im Paket ist modulintern.
   *
   * <p>Bewusst als Whitelist (default deny) statt als namensbasierte Blacklist auf {@code
   * *Repository} (Issue #470): Ein Muster wie {@code haveNameMatching("..\\..*Repository")} erfasst
   * nur Ports, die zufällig so heißen. Eine Umbenennung {@code CardRepository → CardStore} oder ein
   * neuer Port {@code CardFinder} hätte die Regel <em>stumm</em> deaktiviert — und das Muster „Port
   * ohne {@code Repository} im Namen" existiert im Projekt bereits ({@code
   * board.application.ColumnCardCounter}, {@code auth.application.PlatformAdminChecker}).
   * Invertiert ist jeder neue Typ in {@code application} zunächst modulintern; erst der Eintrag
   * hier macht ihn zum Vertrag. Der Pflegeaufwand ist der Zweck: eine neue Fassade ist eine
   * bewusste Entscheidung, kein Nebeneffekt einer Benennung.
   *
   * <p>Whitelist-Einträge gelten samt ihrer inneren Klassen ({@code
   * CardIngestService$BoardItemView}), denn die View-Records einer Fassadenmethode sind Teil ihrer
   * Signatur. Ergänzende Aufrufer-Whitelists (siehe {@link
   * PortWhitelistArchitectureTest#USER_DISPLAY_NAME_WRITER_HAT_AUFRUFER_WHITELIST}) bleiben davon
   * unberührt: diese Regel sagt <em>was</em> Vertrag ist, jene <em>wer</em> ihn nutzen darf.
   *
   * <p><strong>Bewusste Ausnahme vom Grundsatz „kein Fachmodul kennt Interna eines fremden Moduls":
   * das Exception-Vokabular.</strong> Fremde Module werfen und fangen die 404-Exceptions der
   * Fassade, die sie aufrufen — {@code card} wirft {@code board.application
   * .BoardNotFoundException}, {@code card.web.CardController} fängt {@code ColumnNotFoundException}
   * (#472). Das ist kein Leck, sondern die Kehrseite davon, dass diese Exceptions per
   * {@code @ResponseStatus} den HTTP-Status tragen: Modul-eigene Duplikate müssten denselben Status
   * tragen und an jeder Modulgrenze ineinander übersetzt werden — mehr Code, gleiche Kopplung. Die
   * Regel deckt das ab, indem die Exceptions ausdrücklich auf der Whitelist stehen; ein Umbau auf
   * modul-eigene Exceptions wäre ein eigenes Issue, keine Nebenbei-Änderung.
   *
   * @param modul einfacher Modulname unterhalb von {@code org.mwolff.manban}
   * @param fassadenHinweis Kurzform der erlaubten Einstiegspunkte für die Fehlermeldung
   * @param erlaubteTypen einfache Klassennamen aus {@code <modul>.application}, die Vertrag sind
   */
  private static ArchRule fassadeIstAufWhitelistBegrenzt(
      String modul, String fassadenHinweis, String... erlaubteTypen) {
    String paket = "org\\.mwolff\\.manban\\." + modul + "\\.application\\.";
    // Negative Lookahead im Zielklassen-Prädikat (wie bei PROJECT_DOMAIN_IST_MODULINTERN):
    // ArchUnit verknüpft should()-Bedingungen je Klasse, nicht je Abhängigkeit.
    String nichtWhitelist = "(?!(?:" + String.join("|", erlaubteTypen) + ")(?:\\$.*)?$).*";
    return noClasses()
        .that()
        .resideOutsideOfPackage("org.mwolff.manban." + modul + "..")
        .should()
        .dependOnClassesThat()
        .haveNameMatching(paket + nichtWhitelist)
        .as(
            modul
                + ".application ist ausserhalb der Fassade modulintern ("
                + fassadenHinweis
                + ")");
  }

  // --- §6.1: Domänenmodell ist framework-frei ------------------------------------------------

  static final ArchRule DOMAIN_IST_FRAMEWORK_FREI =
      noClasses()
          .that()
          .resideInAPackage("..domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..", "jakarta.persistence..", "jakarta.validation..")
          .as("domain darf keine Spring-/JPA-/Bean-Validation-Importe haben");

  static final ArchRule DOMAIN_KENNT_KEINE_AEUSSEREN_SCHICHTEN =
      noClasses()
          .that()
          .resideInAPackage("..domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("..web..", "..application..", "..infrastructure..")
          .as("domain darf application/web/infrastructure nicht kennen");

  // --- Jackson 3 statt Jackson 2 (Issue #2499) ------------------------------------------------
  // MinIO bringt Jackson 2 weiter auf den Klassenpfad, ein versehentlicher Import kompilierte also.
  // Die Annotationen (JsonProperty, JsonInclude, …) nutzt auch Jackson 3 unter dem alten Namen.
  static final ArchRule KEIN_JACKSON_2_AUSSER_ANNOTATIONEN =
      noClasses()
          .should()
          .dependOnClassesThat(
              resideInAPackage("com.fasterxml.jackson..")
                  .and(resideOutsideOfPackage("com.fasterxml.jackson.annotation..")))
          .as("eigener Code nutzt Jackson 3 (tools.jackson), von Jackson 2 nur die Annotationen");

  // --- Modul-Grenze: auth ist unabhaengig vom project-Modul (Port-Inversion, Issue #0099) ------
  // Die Auto-Freigabe eingeladener Nutzer haengt an einem im auth-Modul definierten Port
  // (RegistrationApprovalPolicy), den das project-Modul implementiert. auth darf project daher
  // nicht kennen.
  static final ArchRule AUTH_HAENGT_NICHT_VON_PROJECT_AB =
      noClasses()
          .that()
          .resideInAPackage("org.mwolff.manban.auth..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.project..")
          .as("auth darf das project-Modul nicht kennen (Port-Inversion)");

  // --- Modul-Grenze: auth ist unabhaengig vom accesstoken-Modul (Issue #438) ------------------
  // Die Security-Filterkette wird nicht mehr im auth-Modul, sondern in der anwendungsweiten
  // Composition-Root org.mwolff.manban.config.SecurityConfig verdrahtet. Damit verschwindet die
  // Kante auth -> accesstoken, die zusammen mit accesstoken -> board -> project -> auth den
  // Modulzyklus schloss.
  static final ArchRule AUTH_HAENGT_NICHT_VON_ACCESSTOKEN_AB =
      noClasses()
          .that()
          .resideInAPackage("org.mwolff.manban.auth..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.accesstoken..")
          .as(
              "auth darf das accesstoken-Modul nicht kennen (Wiring gehoert in die "
                  + "Composition-Root)");

  // Der Ingest-Endpunkt (Issue #947) liest den KanbanPrincipal, um das Zielprojekt aus der
  // Token-Bindung zu nehmen. Diese Kante bleibt auf nightrun.web begrenzt: Der Use-Case nimmt
  // primitive Werte, damit Application und Domaene von nightrun das accesstoken-Modul nicht kennen.
  static final ArchRule NIGHTRUN_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB =
      noClasses()
          .that()
          .resideInAnyPackage(
              "org.mwolff.manban.nightrun.application..", "org.mwolff.manban.nightrun.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.accesstoken..")
          .as(
              "nightrun.application und nightrun.domain duerfen das accesstoken-Modul nicht kennen "
                  + "(die Kante bleibt auf nightrun.web begrenzt)");

  // Die Melde-Schnittstelle der Auslieferungen (Issue #1834, Plan #1831 A1) liest den
  // KanbanPrincipal wie der Nachtlauf-Eingang. Auch diese Kante bleibt auf deployment.web begrenzt:
  // Der Dienst nimmt Inhaber, Projekt und Token-Namen als primitive Werte.
  static final ArchRule DEPLOYMENT_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB =
      noClasses()
          .that()
          .resideInAnyPackage(
              "org.mwolff.manban.deployment.application..", "org.mwolff.manban.deployment.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.accesstoken..")
          .as(
              "deployment.application und deployment.domain duerfen das accesstoken-Modul nicht"
                  + " kennen (die Kante bleibt auf deployment.web begrenzt)");

  // Der Meldeweg der Codeanalyse (Issue #2277, Plan #2272 E13) liest den KanbanPrincipal wie die
  // Melde-Schnittstelle der Auslieferungen. Auch diese Kante bleibt auf codeanalyse.web begrenzt:
  // Der Dienst nimmt Inhaber, Projekt und Token-Namen als primitive Werte.
  static final ArchRule CODEANALYSE_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB =
      noClasses()
          .that()
          .resideInAnyPackage(
              "org.mwolff.manban.codeanalyse.application..",
              "org.mwolff.manban.codeanalyse.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.accesstoken..")
          .as(
              "codeanalyse.application und codeanalyse.domain duerfen das accesstoken-Modul nicht"
                  + " kennen (die Kante bleibt auf codeanalyse.web begrenzt)");

  // Die Liste der Freigabeberechtigten und der Veroeffentlichungsauftrag (Issue #2317, Plan #2310
  // E15) bekommen spaeter Aufrufe mit Zugang. Wie bei codeanalyse bleibt die Kante zum
  // accesstoken-Modul auf publishorder.web begrenzt: Der Dienst nimmt primitive Werte.
  static final ArchRule PUBLISHORDER_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB =
      noClasses()
          .that()
          .resideInAnyPackage(
              "org.mwolff.manban.publishorder.application..",
              "org.mwolff.manban.publishorder.domain..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.accesstoken..")
          .as(
              "publishorder.application und publishorder.domain duerfen das accesstoken-Modul"
                  + " nicht kennen (die Kante bleibt auf publishorder.web begrenzt)");

  // Die Anlaeufe einer Karte (Issue #967) liest der Endpunkt im Modul nightrun, nicht in card.
  // Die Regel schuetzt keine Kante, die #967 anlegt, sondern die des verworfenen Alternativdesigns:
  // Laege der Endpunkt in card, zeigte card auf nightrun — und die Karte braucht die Laeufe fuer
  // nichts anderes. Derselbe Zweck wie die Regel zwischen nightrun und accesstoken (#947).
  static final ArchRule CARD_HAENGT_NICHT_VON_NIGHTRUN_AB =
      noClasses()
          .that()
          .resideInAPackage("org.mwolff.manban.card..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.nightrun..")
          .as("card darf das nightrun-Modul nicht kennen (die Anlaeufe liest nightrun)");

  // --- Modul-Grenze: card-Fassade (Issue #458, Whitelist seit #470) ---------------------------
  // Das Kartenmodell und alles in card.application ausserhalb der Whitelist sind modulintern.
  // Fremde Module gehen ueber die fachliche Fassade (CardService, LabelService, CardSearchService,
  // CardIngestService, EpicService, CardArchiveService, CardMoveService, CardRunQueryService) —
  // sonst haengt jede fremde Rechtepruefung am Aggregat und an dessen Persistenz-Ports statt an
  // einem Use-Case.
  // CardBoardActivityEvent ist Vertrag, weil die Composition-Root es in ein Board-Event uebersetzt.
  static final ArchRule CARD_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.card..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.card.domain..")
          .as("card.domain ist modulintern (Zugriff nur ueber die card.application-Fassade)");

  // CardsPurgedEvent ist Vertrag (Issue #503): das attachment-Modul plant beim Karten-Purge die
  // Blob-Loeschung ein, solange die Metadaten existieren — analog zu CardBoardActivityEvent.
  static final ArchRule CARD_APPLICATION_IST_AUF_FASSADE_BEGRENZT =
      fassadeIstAufWhitelistBegrenzt(
          "card",
          "nur ueber CardService/CardSearchService/CardIngestService/EpicService"
              + "/CardArchiveService/CardMoveService/CardRunQueryService/LabelService"
              + " und ihre geteilten Sichten CardView/LabelMarkView",
          "CardService",
          // CardSearchService ist Vertrag (Plan #1387, E1/E4): die Suche nach Kartennummern als
          // eigener Zugang, samt Record CardSearchHit.
          "CardSearchService",
          // CardIngestService ist Vertrag (Plan #1387, E1/E4): das Kanban-kompatible Einliefern als
          // eigener Zugang, samt Records BoardItemView, DirectCard und CardCreation.
          "CardIngestService",
          // EpicService ist Vertrag (Plan #1387, E1/E4): Vorhaben und Herkunft als eigener Zugang,
          // samt Records EpicView und DerivationNodeView.
          "EpicService",
          // CardArchiveService ist Vertrag (Plan #1387, E1/E4): Archiv und Papierkorb als eigener
          // Zugang.
          "CardArchiveService",
          // CardMoveService ist Vertrag (Plan #1387, E1/E4): Verschieben, Status und Umzug als
          // eigener Zugang.
          "CardMoveService",
          // CardRunQueryService ist Vertrag (Plan #1387, E1/E4/E10): die Lese-Abfragen fuer Laeufe
          // als eigener Zugang, samt Records TokenActivityView und LaufKarteView.
          "CardRunQueryService",
          "LabelService",
          // CardView und LabelMarkView sind Vertrag (Plan #1387, E5): Mehrere Karten-Dienste
          // liefern sie, darum stehen sie als eigene Typen neben den Fassaden statt in einer davon.
          "CardView",
          "LabelMarkView",
          "CardBoardActivityEvent",
          "CardsPurgedEvent",
          // VorhabenRef ist Vertrag (Issue #2000, Nachfolger von EpicRef aus #936): die
          // Nachtlauf-Auswertung fragt je Kartennummer das Kostenvorhaben ab, ohne card.domain zu
          // beruehren — analog CardsPurgedEvent (Issue #503).
          "VorhabenRef",
          // Aufgabenstufe ist Vertrag (Issue #2001, Plan #1990 E5): nightrun rechnet den Paketpreis
          // je Stufe, und card.domain ist modulintern.
          "Aufgabenstufe",
          // ActorContext ist Vertrag (Issue #1620, Plan #1617): comment stempelt die Herkunft eines
          // Kommentars aus derselben Quelle wie den Verlauf, samt Record ActorStamp. Gelesen wird
          // sie ueber ActorStamp#originName, damit card.domain modulintern bleibt.
          "ActorContext",
          // KartenKetteLeser ist Vertrag (Issue #2114, Plan #2108 E1): Die Entscheidungskette liest
          // Karten, Spaltenwechsel und Label-Ereignisse ueber eigene Records, ohne card.domain.
          "KartenKetteLeser",
          // FremdKartenSchreiber ist Vertrag (Issue #2162, Plan #2152 A1, A10): der einzige
          // Schreibweg des Spiegels eines fremden Boards, samt Records FremdeKarte und
          // FremderAkteur.
          "FremdKartenSchreiber",
          // FremdKartenBestand ist Vertrag (Issue #2166, Plan #2152 A2, A18): Das Anbinden eines
          // fremden Boards fragt, ob das Projekt Karten hat und ob ein Board je Status eine Spalte
          // hat, samt Record KartenBestand.
          "FremdKartenBestand",
          // Anbietersicht ist Vertrag (Issue #2211, Plan #2206 E2, E18): Was ein Kunde ohne
          // REPAIR_READ nicht sieht, entscheidet genau eine Stelle; nightrun und die
          // Composition-Root (Board-Ereignisse) fragen sie, statt den Filter abzuschreiben.
          "Anbietersicht",
          // Exception-Vokabular als Vertrag, Plan #1694 (A4)
          "CardNotFoundException");

  // --- Modul-Grenze: board-Fassade (Issue #459, Whitelist seit #470) --------------------------
  // Board und Spalte sind modulintern. Fremde Module fragen die fachliche board.application-
  // Fassade (BoardService: requireProjectId/requireColumn/listColumns/firstColumn) — sonst loest
  // jeder fremde Use-Case die Projekt-Zugehoerigkeit selbst ueber das Aggregat und dessen
  // Persistenz-Ports auf. Board-/ColumnNotFoundException sind Vertrag, weil sie das 404-Vokabular
  // der Fassade tragen (@ResponseStatus); BoardChangedEvent zusaetzlich per Regel unten begrenzt.
  static final ArchRule BOARD_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.board..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.board.domain..")
          .as("board.domain ist modulintern (Zugriff nur ueber die board.application-Fassade)");

  // BoardPurgedEvent ist Vertrag (Issue #503): das card-Modul uebersetzt den Board-Purge in den
  // Purge seiner Karten (Kette analog zur DB-Cascade board → card → attachment_meta).
  static final ArchRule BOARD_APPLICATION_IST_AUF_FASSADE_BEGRENZT =
      fassadeIstAufWhitelistBegrenzt(
          "board",
          "nur ueber BoardService",
          "BoardService",
          "BoardChangedEvent",
          "BoardPurgedEvent",
          "BoardNotFoundException",
          "ColumnNotFoundException");

  // BoardChangedEvent ist der SSE-Vertrag des board-Moduls: fremde Module publizieren ihn nicht
  // selbst, sondern ihr eigenes Event. Ausgenommen ist die Composition-Root org.mwolff.manban
  // .config, die das fremde Event in den Board-Vertrag uebersetzt (analog zu SecurityConfig).
  static final ArchRule BOARD_CHANGED_EVENT_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackages("org.mwolff.manban.board..", "org.mwolff.manban.config..")
          .should()
          .dependOnClassesThat()
          .haveNameMatching(
              "org\\.mwolff\\.manban\\.board\\.application\\.BoardChangedEvent(\\$.*)?")
          .as("BoardChangedEvent gehoert dem board-Modul (Uebersetzung in der Composition-Root)");

  // --- Modul-Grenze: auth-Fassade (Issue #460, Whitelist seit #470) ---------------------------
  // Gegenstueck zu AUTH_HAENGT_NICHT_VON_PROJECT_AB/..._ACCESSTOKEN_AB: Jene Regeln sichern die
  // Grenze aus Sicht des auth-Moduls (was auth nicht kennen darf), diese hier aus Anbieter-Sicht
  // (was fremde Module von auth nicht sehen duerfen). Das Benutzer-Aggregat und der
  // Benutzer-Persistenz-Port sind modulintern; project und comment gehen ueber die fachlichen
  // Ports UserLookup/UserDisplayNameWriter — sonst mutiert ein fremdes Modul eine fremde
  // Aggregat-Wurzel (MembershipService schrieb bisher direkt via AppUserRepository.save).
  // UserSummary ist der Rueckgabetyp von UserLookup und damit Teil seiner Signatur; AuthProperties
  // ist geteilte Konfiguration, RegistrationApprovalPolicy der von project implementierte Port.
  // PlatformAdminDirectory (Issue #827) ist der Empfaenger-Port fuer Betriebsmeldungen an alle
  // Plattform-Admins: Er gibt nur E-Mail-Adressen heraus, damit ein alarmierendes Modul die
  // Admins erreicht, ohne AppUserRepository oder PlatformRole zu sehen.
  // VorschauKontext, VorschauKontextLeser und VorschauVerborgenException (Issue #1918, Plan #1914
  // E6) sind wie PlatformAdminChecker ein Port samt Vokabular fuer die Rechtepruefung in project:
  // PermissionChecker liest den handelnden Admin der Vorschau „Ansicht als XY", ohne auth.web oder
  // den SecurityContext zu kennen, und wirft die Ablehnung, wenn der Admin selbst nichts saehe.
  // SitzungsEnde (Issue #1997, Plan #1989 E14, E20) ist das Vokabular der Anmeldung: Der Filter
  // legt es als Details an, und push liest daran ab, wie lange ein Abo auf diesem Geraet gilt.
  static final ArchRule AUTH_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.auth..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.auth.domain..")
          .as("auth.domain ist modulintern (Zugriff nur ueber die auth.application-Ports)");

  static final ArchRule AUTH_APPLICATION_IST_AUF_FASSADE_BEGRENZT =
      fassadeIstAufWhitelistBegrenzt(
          "auth",
          "nur ueber UserLookup/UserDisplayNameWriter/PlatformAdminChecker",
          "UserLookup",
          "UserSummary",
          "UserDisplayNameWriter",
          "PlatformAdminChecker",
          "PlatformAdminDirectory",
          "RegistrationApprovalPolicy",
          "AuthProperties",
          "AdminAccessDeniedException",
          "VorschauKontext",
          "VorschauKontextLeser",
          "VorschauVerborgenException",
          "SitzungsEnde",
          // KontoGesperrtEvent ist Vertrag (Issue #2104, Plan #2100 E4): accesstoken widerruft
          // darauf die Zugaenge der App, ohne dass auth das Modul kennt — analog
          // ProjectCreatedEvent.
          "KontoGesperrtEvent",
          // KitKontoService ist Vertrag (Issue #2313, Plan #2310 E1): accesstoken legt die Zugaenge
          // des Kits unter dem technischen Konto an, ohne dass auth das Modul kennt.
          "KitKontoService");

  // --- Modul-Grenze: project-Fassade (Issue #461, Whitelist seit #470) ------------------------
  // Die Projekt-/Mitgliedschafts-Persistenz-Ports sind modulintern. card darf vom project-Modul
  // abhaengen (die Umkehrung waere ein Zyklus), aber nur ueber die fachliche Fassade
  // PermissionChecker/ProjectService — sonst liest und schreibt ein fremdes Modul direkt am
  // Projekt-Aggregat vorbei an jeder Rechte- und Konsistenzregel. ProjectService ist seit #489
  // Vertrag: die projektuebergreifende Kartensuche braucht die Projekte, in denen der Aufrufer
  // lesen darf, samt Namen fuer die Ortsangabe — und ProjectService.list ist genau diese Sicht,
  // inklusive der Autorisierung, die jede seiner Methoden selbst vornimmt. Damit ist der Vertrag
  // eroeffnet, weil ihn jemand braucht; nicht vorsorglich.
  static final ArchRule PROJECT_APPLICATION_IST_AUF_FASSADE_BEGRENZT =
      fassadeIstAufWhitelistBegrenzt(
          "project",
          "nur ueber PermissionChecker/ProjectService",
          "PermissionChecker",
          "ProjectService",
          "NextCardNumberWriter",
          "InteractiveUsageSinceWriter",
          "InteractiveUsageSinceReader",
          "DashboardParticipationReader",
          "MonthlyBudgetReader",
          "KitStrictnessWriter",
          "KitStrictnessReader",
          "KitReviewVorReadyWriter",
          "KitReviewVorReadyReader",
          // BoardQuelle ist Vertrag (Issue #2156, Plan #2152 A10): card, comment, attachment,
          // kanbancompat und board fragen, ob das Board des Projekts in einem fremden System liegt;
          // umgesetzt in fremdboard.infrastructure, damit kein Modulzyklus entsteht.
          "BoardQuelle",
          // Die Ablehnung dazu (Issue #2161): dieselben Module werfen sie, der Fehlerhandler
          // beantwortet sie mit 409.
          "FremdesBoardException",
          "ProjectCreatedEvent",
          // MitgliedRolleVerlorenEvent ist Vertrag (Issue #2104, Plan #2100 E4): accesstoken
          // widerruft darauf die Zugaenge der App, ohne dass project das Modul kennt — analog
          // ProjectCreatedEvent.
          "MitgliedRolleVerlorenEvent",
          // MitgliedWirdViewerEvent ist Vertrag (Issue #2318, Plan #2310 E7): publishorder nimmt
          // darauf die Person von der Liste der Freigabeberechtigten — analog
          // MitgliedRolleVerlorenEvent.
          "MitgliedWirdViewerEvent",
          // ProjektDienstzugang ist Port (Issue #2314, Plan #2310 E2): accesstoken.web.security
          // nennt dem PermissionChecker Konto und gebundenes Projekt eines Zugangs des Kits —
          // umgekehrt wie bei VorschauKontextLeser, damit project accesstoken nicht kennt.
          "ProjektDienstzugang",
          "ProjectAccessDeniedException",
          // Exception-Vokabular als Vertrag, Plan #1694 (A4)
          "ProjectNotFoundException");

  // Gegenstueck zu CARD_/BOARD_/AUTH_DOMAIN_IST_MODULINTERN, mit einer bewussten Ausnahme:
  // Permission ist das Vokabular der Fassade selbst (Parametertyp von PermissionChecker.require/
  // hasPermission) und damit Teil des oeffentlichen Vertrags. Die uebrigen Domaentypen (Project,
  // ProjectMembership, ProjectRole) bleiben modulintern.
  static final ArchRule PROJECT_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.project..")
          .should()
          .dependOnClassesThat()
          // Negative Lookahead statt zweier verknuepfter Bedingungen: ArchUnit verknuepft
          // should()-Bedingungen je Klasse, nicht je Abhaengigkeit — die Ausnahme muss deshalb im
          // Zielklassen-Praedikat selbst stehen.
          .haveNameMatching("org\\.mwolff\\.manban\\.project\\.domain\\.(?!Permission\\b).*")
          .as(
              "project.domain ist modulintern (Zugriff nur ueber die project.application-Fassade; "
                  + "Ausnahme: Permission als Vokabular der Fassade)");

  // --- Modul-Grenze: outbox-Fassade (Issue #501) ----------------------------------------------
  // Die Outbox ist Querschnitt: Fachmodule planen Seiteneffekte ein (OutboxWriter/OutboxMessage)
  // und liefern Handler (OutboxHandler). Alles andere — Repository-Port, Abarbeitung, Konfiguration
  // — ist modulintern. Ohne diese Grenze koennte ein Fachmodul am Schreibweg vorbei direkt
  // Eintraege manipulieren oder den Dispatcher selbst antreiben und damit die Zusage aushebeln,
  // dass Vormerkung und fachliche Aenderung gemeinsam committen.
  static final ArchRule OUTBOX_APPLICATION_IST_AUF_FASSADE_BEGRENZT =
      fassadeIstAufWhitelistBegrenzt(
          "outbox",
          "nur ueber OutboxWriter/OutboxMessage/OutboxHandler",
          "OutboxWriter",
          "OutboxMessage",
          "OutboxHandler");

  // Gegenstueck zu CARD_/BOARD_/AUTH_DOMAIN_IST_MODULINTERN: Der Zustandsautomat des Eintrags
  // gehoert der Outbox. Fachmodule sehen weder Status noch Versuchszaehler.
  static final ArchRule OUTBOX_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.outbox..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.outbox.domain..")
          .as("outbox.domain ist modulintern (Zugriff nur ueber die outbox.application-Fassade)");

  // --- Modul-Grenze: ratelimit-Fassade (Issue #897, Plan #892 E16) ----------------------------
  // Die Zaehlbremse ist Querschnitt: Der Filter fragt die Fassade (RateLimiter) und benennt den
  // Vorgang (RateLimitedOperation). Alles andere — Speicher-Port, Adapter, Konfiguration — ist
  // modulintern. Insbesondere RateLimitProperties: Konfiguration ist kein Vertragsbestandteil.
  // Auch die Composition-Root ist nicht ausgenommen; baute sie den Filter mit den Properties
  // selbst, waere die Grenze stillschweigend geoeffnet. Deshalb beantwortet RateLimiter.isEnabled()
  // die einzige Frage, die ein Aufrufer an die Konfiguration haette.
  // Seit Issue #999 deckt dieselbe Whitelist die Durchsatzbremse ab: ThroughputProperties und der
  // Port PersonBudgetStore stehen nicht darauf und sind damit ebenso modulintern wie
  // RateLimitProperties. ThroughputLimiter bleibt vorerst draussen — sein einziger Aufrufer, der
  // ThroughputFilter, liegt in ratelimit.web und damit im Modul.
  static final ArchRule RATELIMIT_APPLICATION_IST_AUF_FASSADE_BEGRENZT =
      fassadeIstAufWhitelistBegrenzt(
          "ratelimit",
          "nur ueber RateLimiter/RateLimitedOperation",
          "RateLimiter",
          "RateLimitedOperation");

  // Gegenstueck zu OUTBOX_DOMAIN_IST_MODULINTERN: Die Zeitregeln der Sperre gehoeren der Bremse.
  // Fremde Module sehen weder Zaehlstand noch Sperrzeitpunkt.
  static final ArchRule RATELIMIT_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.ratelimit..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.ratelimit.domain..")
          .as(
              "ratelimit.domain ist modulintern (Zugriff nur ueber die "
                  + "ratelimit.application-Fassade)");

  // --- Modul-Grenze: benachrichtigung (Issue #2073, Plan #2070 E1) ----------------------------
  // Anlassart und Ruhezeit gehoeren dem Modul; fremde Module kennen sie nicht.
  static final ArchRule BENACHRICHTIGUNG_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.benachrichtigung..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.benachrichtigung.domain..")
          .as("benachrichtigung.domain ist modulintern");

  // --- Modul-Grenze: fremdboard (Issue #2156, Plan #2152 A10) --------------------------------
  // Verbindung und ihre Wertobjekte gehoeren dem Modul. Fremde Module fragen den Port
  // project.application.BoardQuelle, den fremdboard.infrastructure umsetzt — eine Fassade in
  // fremdboard.application gibt es nicht; kennte ein Fachmodul sie, schloesse sich ueber card der
  // Modulzyklus.
  static final ArchRule FREMDBOARD_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.fremdboard..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.fremdboard.domain..")
          .as("fremdboard.domain ist modulintern");

  static final ArchRule FREMDBOARD_APPLICATION_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.fremdboard..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.fremdboard.application..")
          .as(
              "fremdboard.application ist modulintern (fremde Module fragen den Port"
                  + " project.application.BoardQuelle)");

  // --- Modul-Grenze: publishorder (Issue #2317, Plan #2310 E15) --------------------------------
  // Die Liste der Freigabeberechtigten gehoert dem Modul. Kein fremdes Modul liest oder schreibt
  // sie: Domaene und Anwendungsschicht sind modulintern, eine Fassade gibt es erst, wenn jemand sie
  // braucht.
  static final ArchRule PUBLISHORDER_DOMAIN_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.publishorder..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.publishorder.domain..")
          .as("publishorder.domain ist modulintern");

  static final ArchRule PUBLISHORDER_APPLICATION_IST_MODULINTERN =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.publishorder..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.publishorder.application..")
          .as("publishorder.application ist modulintern (es gibt noch keine Fassade)");

  // --- Modul-Grenze: language ist nur ueber den Port in common erreichbar (Issue #1639) -------
  // Plan #1638 A3: Die Fachmodule (Server-Meldungen, Mails) brauchen die Sprache der Installation,
  // und language braucht auth (PlatformAdminChecker). Kennte ein Fachmodul language direkt,
  // schloesse
  // sich ueber auth der Modulzyklus. Darum fragen sie den Port common.i18n.SpracheQuelle, den
  // language.infrastructure implementiert — eine Fassade von language.application gibt es nicht.
  static final ArchRule LANGUAGE_IST_NUR_UEBER_COMMON_ERREICHBAR =
      noClasses()
          .that()
          .resideOutsideOfPackage("org.mwolff.manban.language..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban.language..")
          .as(
              "language ist modulintern (fremde Module fragen den Port"
                  + " common.i18n.SpracheQuelle)");

  // Gegenrichtung: common ist die unterste Ebene und kennt kein Fachmodul, auch language nicht.
  static final ArchRule COMMON_I18N_KENNT_KEIN_FACHMODUL =
      noClasses()
          .that()
          .resideInAPackage("org.mwolff.manban.common.i18n..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.mwolff.manban.language..",
              "org.mwolff.manban.auth..",
              "org.mwolff.manban.config..")
          .as("common.i18n kennt kein Fachmodul (der Port liegt unten, der Adapter in language)");

  // --- Composition-Root: verdrahten ja, Datenzugriff nein (Issue #470) ------------------------
  // org.mwolff.manban.config ist der einzige Ort im Projekt, der aus BOARD_CHANGED_EVENT_IST_
  // MODULINTERN und aus SCHICHTEN ausgenommen ist — und damit der wahrscheinlichste Landeplatz
  // fuer kuenftige Abkuerzungen. Die Ausnahme deckt genau eine Aufgabe: Adapter und Fassaden
  // verschiedener Module zusammenstecken (SecurityConfig, CardBoardActivityBridge). Sobald die
  // Composition-Root selbst ein Repository oder einen Domaenentyp anfasst, ist sie kein Wiring
  // mehr, sondern ein modulfreier Use-Case ohne Schichtregel.
  static final ArchRule CONFIG_KENNT_KEINE_DOMAENE =
      noClasses()
          .that()
          .resideInAPackage("org.mwolff.manban.config..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.mwolff.manban..domain..")
          .as("config verdrahtet nur: Domaenentypen gehoeren nicht in die Composition-Root");

  static final ArchRule CONFIG_KENNT_KEINE_REPOSITORIES =
      noClasses()
          .that()
          .resideInAPackage("org.mwolff.manban.config..")
          .should()
          .dependOnClassesThat()
          .haveNameMatching("org\\.mwolff\\.manban\\..*Repository")
          .as("config verdrahtet nur: Datenzugriff gehoert nicht in die Composition-Root");

  // --- §6.1: Schichtzugriff (hexagonal, domain innerste Schicht) ------------------------------
  // consideringOnlyDependenciesInLayers() macht die Regel robust gegenueber Modulen, die nicht
  // alle vier Schichten besitzen (z. B. kanbancompat ohne domain/infrastructure): Abhaengigkeiten
  // von/zu Klassen ausserhalb der definierten Schichten (config, common, ManbanApplication)
  // werden ignoriert. Insbesondere die Composition-Root config.SecurityConfig darf die Adapter
  // beider Seiten verdrahten, ohne die Schichtenregel zu verletzen.
  static final ArchRule SCHICHTEN =
      layeredArchitecture()
          .consideringOnlyDependenciesInLayers()
          .layer("Domain")
          .definedBy("..domain..")
          .layer("Application")
          .definedBy("..application..")
          .layer("Web")
          .definedBy("..web..")
          .layer("Infrastructure")
          .definedBy("..infrastructure..")
          .whereLayer("Web")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Infrastructure")
          .mayNotBeAccessedByAnyLayer()
          .whereLayer("Application")
          .mayOnlyBeAccessedByLayers("Web", "Infrastructure")
          .whereLayer("Domain")
          .mayOnlyBeAccessedByLayers("Application", "Web", "Infrastructure");

  // --- §6.1: web ist ein eingehender Adapter und kennt keine Infrastruktur --------------------
  // Redundant zur Schichtenregel, aber mit praeziser Fehlermeldung: Ein Web-Adapter, der einen
  // Infrastruktur-Typ direkt verwendet, bindet die HTTP-Schicht an ein Persistenz-/Krypto-Detail.
  // Der Weg fuehrt ueber einen Application-Port (z. B. auth.application.SessionTokens).
  static final ArchRule WEB_KENNT_KEINE_INFRASTRUCTURE =
      noClasses()
          .that()
          .resideInAPackage("..web..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..infrastructure..")
          .as("web darf infrastructure nicht kennen (Zugriff nur ueber Application-Ports)");

  // --- §6.5: Keine zyklischen Abhaengigkeiten zwischen den Fachmodulen ------------------------
  // Ohne ignoreDependency (Issue #438): Der Modulgraph ist vollstaendig zyklusfrei, seit die
  // Security-Verdrahtung in der Composition-Root ausserhalb der Fachmodule liegt.
  static final ArchRule KEINE_MODUL_ZYKLEN =
      SlicesRuleDefinition.slices().matching("org.mwolff.manban.(*)..").should().beFreeOfCycles();

  // --- Namen-Register: die Produktion arbeitet nur mit KitNamen.STANDARD (Issue #1584, E13) ----
  // KitNamen.aus baut ein Register aus eigenen Eintraegen und ist Tests vorbehalten, die einen
  // Zusatznamen einbringen. Ein Aufruf im Produktionscode schuefe eine zweite Namensliste neben
  // der des Kits; nur KitNamen selbst baut damit STANDARD.
  static final ArchRule NUR_KIT_NAMEN_RUFT_AUS_AUF =
      noClasses()
          .that()
          .doNotBelongToAnyOf(KitNamen.class)
          .should()
          .callMethod(KitNamen.class, "aus", List.class)
          .as("KitNamen.aus ist Tests vorbehalten: Produktionscode nutzt KitNamen.STANDARD");

  // --- §6.1: Controller liegen in web, JPA-Entities in infrastructure ------------------------

  static final ArchRule CONTROLLER_LIEGEN_IN_WEB =
      classes()
          .that()
          .areAnnotatedWith("org.springframework.stereotype.Controller")
          .or()
          .areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
          .should()
          .resideInAPackage("..web..")
          .as("@Controller/@RestController gehoeren in ..web..");

  static final ArchRule ENTITIES_LIEGEN_IN_INFRASTRUCTURE =
      classes()
          .that()
          .areAnnotatedWith("jakarta.persistence.Entity")
          .should()
          .resideInAPackage("..infrastructure..")
          .as("JPA-@Entity-Klassen gehoeren in ..infrastructure..");

  @Test
  void domainIstFrameworkFrei() {
    DOMAIN_IST_FRAMEWORK_FREI.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void keinJackson2AusserAnnotationen() {
    KEIN_JACKSON_2_AUSSER_ANNOTATIONEN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void domainKenntKeineAeusserenSchichten() {
    DOMAIN_KENNT_KEINE_AEUSSEREN_SCHICHTEN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void authHaengtNichtVonProjectAb() {
    AUTH_HAENGT_NICHT_VON_PROJECT_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void authHaengtNichtVonAccesstokenAb() {
    AUTH_HAENGT_NICHT_VON_ACCESSTOKEN_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void nightrunApplicationUndDomainHaengenNichtVonAccesstokenAb() {
    NIGHTRUN_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void deploymentApplicationUndDomainHaengenNichtVonAccesstokenAb() {
    DEPLOYMENT_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void codeanalyseApplicationUndDomainHaengenNichtVonAccesstokenAb() {
    CODEANALYSE_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void publishorderApplicationUndDomainHaengenNichtVonAccesstokenAb() {
    PUBLISHORDER_APPLICATION_UND_DOMAIN_HAENGEN_NICHT_VON_ACCESSTOKEN_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void publishorderDomainIstModulintern() {
    PUBLISHORDER_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void publishorderApplicationIstModulintern() {
    PUBLISHORDER_APPLICATION_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void cardHaengtNichtVonNightrunAb() {
    CARD_HAENGT_NICHT_VON_NIGHTRUN_AB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void cardDomainIstModulintern() {
    CARD_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void cardApplicationIstAufFassadeBegrenzt() {
    CARD_APPLICATION_IST_AUF_FASSADE_BEGRENZT.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void boardDomainIstModulintern() {
    BOARD_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void boardApplicationIstAufFassadeBegrenzt() {
    BOARD_APPLICATION_IST_AUF_FASSADE_BEGRENZT.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void boardChangedEventIstModulintern() {
    BOARD_CHANGED_EVENT_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void authDomainIstModulintern() {
    AUTH_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void authApplicationIstAufFassadeBegrenzt() {
    AUTH_APPLICATION_IST_AUF_FASSADE_BEGRENZT.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void projectApplicationIstAufFassadeBegrenzt() {
    PROJECT_APPLICATION_IST_AUF_FASSADE_BEGRENZT.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void projectDomainIstModulintern() {
    PROJECT_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void outboxApplicationIstAufFassadeBegrenzt() {
    OUTBOX_APPLICATION_IST_AUF_FASSADE_BEGRENZT.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void outboxDomainIstModulintern() {
    OUTBOX_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void benachrichtigungDomainIstModulintern() {
    BENACHRICHTIGUNG_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void fremdboardDomainIstModulintern() {
    FREMDBOARD_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void fremdboardApplicationIstModulintern() {
    FREMDBOARD_APPLICATION_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void languageIstNurUeberCommonErreichbar() {
    LANGUAGE_IST_NUR_UEBER_COMMON_ERREICHBAR.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void commonI18nKenntKeinFachmodul() {
    COMMON_I18N_KENNT_KEIN_FACHMODUL.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void ratelimitApplicationIstAufFassadeBegrenzt() {
    RATELIMIT_APPLICATION_IST_AUF_FASSADE_BEGRENZT.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void ratelimitDomainIstModulintern() {
    RATELIMIT_DOMAIN_IST_MODULINTERN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void configKenntKeineDomaene() {
    CONFIG_KENNT_KEINE_DOMAENE.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void configKenntKeineRepositories() {
    CONFIG_KENNT_KEINE_REPOSITORIES.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void schichtenWerdenEingehalten() {
    SCHICHTEN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void webKenntKeineInfrastructure() {
    WEB_KENNT_KEINE_INFRASTRUCTURE.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void keineZyklischenModulAbhaengigkeiten() {
    KEINE_MODUL_ZYKLEN.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void nurKitNamenRuftAusAuf() {
    NUR_KIT_NAMEN_RUFT_AUS_AUF.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void controllerLiegenInWeb() {
    CONTROLLER_LIEGEN_IN_WEB.check(PRODUKTIONSKLASSEN);
  }

  @Test
  void entitiesLiegenInInfrastructure() {
    ENTITIES_LIEGEN_IN_INFRASTRUCTURE.check(PRODUKTIONSKLASSEN);
  }
}
