package org.mwolff.manban.card.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.auth.application.AdminAccessDeniedException;
import org.mwolff.manban.auth.application.PlatformAdminChecker;
import org.mwolff.manban.board.application.BoardService;
import org.mwolff.manban.board.application.BoardService.BoardSummary;
import org.mwolff.manban.card.application.StandardLabelService.Bedeutung;
import org.mwolff.manban.card.application.StandardLabelService.Ergebnis;
import org.mwolff.manban.card.application.StandardLabelService.StandardLabel;
import org.mwolff.manban.common.KitNamen;
import org.mwolff.manban.common.KitNamen.Sache;

/** Der Standardsatz der Labels und sein Anlegen auf allen Boards (Issue #1485), Ports gemockt. */
class StandardLabelServiceTest {

  private static final long ADMIN = 1L;
  private static final long NUTZER = 2L;
  private static final int SATZ = 30;

  private LabelRepository labels;
  private BoardService boardService;
  private StandardLabelService service;

  @BeforeEach
  void setUp() {
    labels = mock(LabelRepository.class);
    boardService = mock(BoardService.class);
    PlatformAdminChecker admins = mock(PlatformAdminChecker.class);
    when(admins.isPlatformAdmin(ADMIN)).thenReturn(true);
    service =
        new StandardLabelService(
            labels, boardService, admins, projectId -> projectId == FREMDES_PROJEKT);
  }

  /** Projekt mit fremdem Board (Issue #2161). */
  private static final long FREMDES_PROJEKT = 77L;

  @Test
  void laesstBoardsVonProjektenMitFremdemBoardAus() {
    // Given: Board 12 gehört zu einem Projekt mit fremdem Board (Issue #2161, Plan #2152 A10)
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L), board(12L)));
    when(boardService.requireProjectId(12L)).thenReturn(FREMDES_PROJEKT);
    when(labels.insertIfAbsent(anyLong(), anyString(), anyString())).thenReturn(true);

    // When
    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, false);

    // Then: nur Board 10 zählt und bekommt Labels
    assertThat(ergebnis).isEqualTo(new Ergebnis(1, SATZ, 0, 0));
    verify(labels, never())
        .insertIfAbsent(org.mockito.ArgumentMatchers.eq(12L), anyString(), anyString());
  }

  /**
   * Die Zuordnung aus Issue #2381, ausgeschrieben statt aus dem Dienst gelesen. Die Farben stehen
   * auch im Frontend ({@code frontend/src/test/standardFarben.ts}); dort rechnet ein Test ihren
   * Kontrast zur Schrift des Labels nach. Wer hier einen Wert ändert, ändert ihn dort mit.
   */
  private static Map<Sache, Darstellung> zuordnung() {
    Map<Sache, Darstellung> tabelle = new LinkedHashMap<>();
    Darstellung hinweis = new Darstellung(Bedeutung.HINWEIS, "#1f75cb");
    tabelle.put(Sache.LAUF_LAEUFT, hinweis);
    tabelle.put(Sache.REPARATUR, hinweis);
    tabelle.put(Sache.REVIEW_BEFUND, hinweis);
    tabelle.put(Sache.SICHERHEITS_BEFUND, hinweis);
    tabelle.put(Sache.AUFTRAGSTREUE_BEFUND, hinweis);
    tabelle.put(Sache.ANBIETER, hinweis);
    tabelle.put(Sache.REVIEW_OFFEN, hinweis);
    Darstellung fehler = new Darstellung(Bedeutung.FEHLER, "#dd2b0e");
    tabelle.put(Sache.LAUF_ABGEBROCHEN, fehler);
    tabelle.put(Sache.HOTFIX, fehler);
    Darstellung erledigt = new Darstellung(Bedeutung.ERLEDIGT, "#108548");
    tabelle.put(Sache.REVIEW_FERTIG, erledigt);
    tabelle.put(Sache.GEKLAERT, erledigt);
    Darstellung wartet = new Darstellung(Bedeutung.WARTET, "#ab6100");
    tabelle.put(Sache.KLAEREN, wartet);
    tabelle.put(Sache.FREIGABE, wartet);
    tabelle.put(Sache.WARTET_EREIGNIS, wartet);
    tabelle.put(Sache.LAUF_WARTET, wartet);
    Darstellung freigabe = new Darstellung(Bedeutung.FREIGABE, "#6e49cb");
    tabelle.put(Sache.NIGHT, freigabe);
    tabelle.put(Sache.NIGHTRUN, freigabe);
    tabelle.put(Sache.DURCHZIEHEN, freigabe);
    tabelle.put(Sache.PRUEFEN, freigabe);
    tabelle.put(Sache.NIGHTPLAN, freigabe);
    tabelle.put(Sache.NIGHTREVIEW, freigabe);
    tabelle.put(Sache.NIGHTISSUES, freigabe);
    Darstellung einstellung = new Darstellung(Bedeutung.EINSTELLUNG, "#0b7285");
    tabelle.put(Sache.ZIEL_PLAN, einstellung);
    tabelle.put(Sache.ZIEL_PAKETE, einstellung);
    tabelle.put(Sache.ZIEL_UMSETZUNG, einstellung);
    tabelle.put(Sache.ZIEL_PUSH_VORBEREITET, einstellung);
    tabelle.put(Sache.PLANREVIEW_1, einstellung);
    tabelle.put(Sache.PLANREVIEW_2, einstellung);
    Darstellung sperre = new Darstellung(Bedeutung.SPERRE, "#737278");
    tabelle.put(Sache.GESCHUETZT, sperre);
    tabelle.put(Sache.MANUELL, sperre);
    return tabelle;
  }

  /** Erwartete Bedeutung und Farbe einer Sache. */
  private record Darstellung(Bedeutung gruppe, String farbe) {}

  @Test
  void dieZuordnungDesTestsKenntJedeSache() {
    assertThat(zuordnung()).containsOnlyKeys(Sache.values());
  }

  /** Geordnet nach Bedeutung: Eine Sache ohne Zuordnung fehlte im Satz und fiele hier auf. */
  @Test
  void derStandardsatzNenntJeSacheIhrenEnglischenNamenMitBedeutungUndFarbeInFesterReihenfolge() {
    List<StandardLabel> erwartet =
        zuordnung().entrySet().stream()
            .map(
                e -> {
                  List<String> namen = KitNamen.STANDARD.namen(e.getKey());
                  return new StandardLabel(
                      namen.get(namen.size() - 1), e.getValue().gruppe(), e.getValue().farbe());
                })
            .toList();

    List<StandardLabel> satz = service.standardsatz(ADMIN);

    assertThat(satz).hasSize(SATZ).containsExactlyElementsOf(erwartet);
    assertThat(satz)
        .contains(
            new StandardLabel("kit:night", Bedeutung.FREIGABE, "#6e49cb"),
            new StandardLabel("planreview:1", Bedeutung.EINSTELLUNG, "#0b7285"),
            new StandardLabel("review:offen", Bedeutung.HINWEIS, "#1f75cb"));
  }

  @Test
  void jedeSacheStehtGenauEinmalMitIhremLetztenNamenDa() {
    List<StandardLabel> satz = service.standardsatz(ADMIN);

    for (Sache sache : Sache.values()) {
      List<String> namen = KitNamen.STANDARD.namen(sache);
      assertThat(satz)
          .extracting(StandardLabel::name)
          .filteredOn(namen::contains)
          .containsExactly(namen.get(namen.size() - 1));
    }
  }

  @Test
  void keinerDerVierzehnDeutschenNamenStehtImSatz() {
    List<String> namen = service.standardsatz(ADMIN).stream().map(StandardLabel::name).toList();

    assertThat(namen)
        .doesNotContainAnyElementsOf(
            List.of(
                "kit:klaeren",
                "kit:geschuetzt",
                "kit:durchziehen",
                "kit:pruefen",
                "kit:geklaert",
                "kit:wartet",
                "lauf:laeuft",
                "lauf:abgebrochen",
                "lauf:wartet",
                "review:fertig",
                "ziel:plan",
                "ziel:pakete",
                "ziel:umsetzung",
                "ziel:push-vorbereitet"));
  }

  @Test
  void einDeutscherNameWirdWeiterAlsSeineSacheErkannt() {
    assertThat(KitNamen.STANDARD.sache("kit:klaeren")).contains(Sache.KLAEREN);
  }

  @Test
  void kitNightplanErscheintGenauEinmalUndOhneGegenstueck() {
    List<String> namen = service.standardsatz(ADMIN).stream().map(StandardLabel::name).toList();

    assertThat(namen).containsOnlyOnce("kit:nightplan");
    assertThat(namen.get(namen.indexOf("kit:nightplan") + 1)).isEqualTo("kit:nightreview");
    assertThat(KitNamen.STANDARD.namen(Sache.NIGHTPLAN)).containsExactly("kit:nightplan");
  }

  @Test
  void legtAufJedemAktivenBoardJedesLabelDesSatzesAn() {
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L), board(11L)));
    when(labels.insertIfAbsent(anyLong(), anyString(), anyString())).thenReturn(true);

    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, false);

    assertThat(ergebnis).isEqualTo(new Ergebnis(2, 2 * SATZ, 0, 0));
    verify(labels).insertIfAbsent(10L, "kit:night", "#6e49cb");
    verify(labels).insertIfAbsent(11L, "goal:implementation", "#0b7285");
    verify(labels, times(2 * SATZ)).insertIfAbsent(anyLong(), anyString(), anyString());
  }

  @Test
  void einVorhandenesLabelZaehltAlsUebersprungen() {
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L)));
    when(labels.insertIfAbsent(anyLong(), anyString(), anyString())).thenReturn(true);
    when(labels.insertIfAbsent(10L, "kit:night", "#6e49cb")).thenReturn(false);
    when(labels.insertIfAbsent(10L, "review:done", "#108548")).thenReturn(false);

    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, false);

    assertThat(ergebnis).isEqualTo(new Ergebnis(1, SATZ - 2, 0, 2));
    verify(labels, never()).setzeFarbe(anyLong(), anyString(), anyString());
  }

  /** Issue #2408: Die Labels der beiden Befunde fehlen auf Board 10, auf Board 11 sind sie da. */
  @Test
  void legtDieLabelsDerBefundeAnWoSieFehlenUndLaesstVorhandeneUnveraendert() {
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L), board(11L)));
    when(labels.insertIfAbsent(10L, "kit:security-finding", "#1f75cb")).thenReturn(true);
    when(labels.insertIfAbsent(10L, "kit:fidelity-finding", "#1f75cb")).thenReturn(true);

    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, false);

    assertThat(ergebnis).isEqualTo(new Ergebnis(2, 2, 0, 2 * SATZ - 2));
    verify(labels).insertIfAbsent(11L, "kit:security-finding", "#1f75cb");
    verify(labels).insertIfAbsent(11L, "kit:fidelity-finding", "#1f75cb");
    verify(labels, never()).setzeFarbe(anyLong(), anyString(), anyString());
  }

  @Test
  void mitDefaultfarbenZaehltEinUmgefaerbtesLabelGetrenntVomUnveraenderten() {
    // Given: zwei vorhandene Labels, eines davon trägt die Standardfarbe schon
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L)));
    when(labels.insertIfAbsent(anyLong(), anyString(), anyString())).thenReturn(true);
    when(labels.insertIfAbsent(10L, "kit:night", "#6e49cb")).thenReturn(false);
    when(labels.insertIfAbsent(10L, "review:done", "#108548")).thenReturn(false);
    when(labels.setzeFarbe(10L, "kit:night", "#6e49cb")).thenReturn(true);
    when(labels.setzeFarbe(10L, "review:done", "#108548")).thenReturn(false);

    // When
    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, true);

    // Then: nur die vorhandenen werden angefasst
    assertThat(ergebnis).isEqualTo(new Ergebnis(1, SATZ - 2, 1, 1));
    verify(labels, times(2)).setzeFarbe(anyLong(), anyString(), anyString());
  }

  @Test
  void mitDefaultfarbenBleibtEinFremdesBoardUnberuehrt() {
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L), board(12L)));
    when(boardService.requireProjectId(12L)).thenReturn(FREMDES_PROJEKT);
    when(labels.setzeFarbe(anyLong(), anyString(), anyString())).thenReturn(true);

    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, true);

    assertThat(ergebnis).isEqualTo(new Ergebnis(1, 0, SATZ, 0));
    verify(labels, never())
        .setzeFarbe(org.mockito.ArgumentMatchers.eq(12L), anyString(), anyString());
  }

  /**
   * Ein gleichzeitiger zweiter Aufruf stößt auf die Eindeutigkeitsbedingung; {@code insertIfAbsent}
   * meldet das als {@code false}, und der Lauf zählt das Label als übersprungen, statt abzubrechen.
   */
  @Test
  void einZusammenstossMitDerEindeutigkeitsbedingungZaehltAlsUebersprungenOhneFehler() {
    when(boardService.listAllActiveBoards()).thenReturn(List.of(board(10L), board(11L)));
    when(labels.insertIfAbsent(anyLong(), anyString(), anyString())).thenReturn(false);

    Ergebnis ergebnis = service.aufAlleBoardsAnlegen(ADMIN, false);

    assertThat(ergebnis).isEqualTo(new Ergebnis(2, 0, 0, 2 * SATZ));
  }

  @Test
  void ohneAktiveBoardsWirdNichtsAngelegt() {
    when(boardService.listAllActiveBoards()).thenReturn(List.of());

    assertThat(service.aufAlleBoardsAnlegen(ADMIN, false)).isEqualTo(new Ergebnis(0, 0, 0, 0));
    verify(labels, never()).insertIfAbsent(anyLong(), anyString(), anyString());
  }

  @Test
  void einNichtAdminDarfDenSatzNichtLesen() {
    assertThatThrownBy(() -> service.standardsatz(NUTZER))
        .isInstanceOf(AdminAccessDeniedException.class);
  }

  @Test
  void einNichtAdminLegtNichtsAn() {
    assertThatThrownBy(() -> service.aufAlleBoardsAnlegen(NUTZER, true))
        .isInstanceOf(AdminAccessDeniedException.class);
    verify(boardService, never()).listAllActiveBoards();
    verify(labels, never()).insertIfAbsent(anyLong(), anyString(), anyString());
  }

  private static BoardSummary board(long id) {
    return new BoardSummary(id, "Board " + id, false);
  }
}
