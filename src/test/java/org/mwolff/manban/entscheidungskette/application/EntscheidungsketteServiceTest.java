package org.mwolff.manban.entscheidungskette.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mwolff.manban.auth.application.UserLookup;
import org.mwolff.manban.auth.application.UserSummary;
import org.mwolff.manban.card.application.Anbietersicht;
import org.mwolff.manban.card.application.CardNotFoundException;
import org.mwolff.manban.card.application.CardService;
import org.mwolff.manban.card.application.KartenKetteLeser;
import org.mwolff.manban.card.application.KartenKetteLeser.GliedZustand;
import org.mwolff.manban.card.application.KartenKetteLeser.KartenKette;
import org.mwolff.manban.card.application.KartenKetteLeser.KettenAktivitaet;
import org.mwolff.manban.card.application.KartenKetteLeser.KettenGlied;
import org.mwolff.manban.card.application.KartenKetteLeser.KettenKarte;
import org.mwolff.manban.card.application.KartenKetteLeser.KettenLabelEreignis;
import org.mwolff.manban.comment.application.CommentService;
import org.mwolff.manban.comment.application.CommentService.KettenKommentarView;
import org.mwolff.manban.common.KitMeldungen;
import org.mwolff.manban.common.KitMeldungen.Meldungsart;
import org.mwolff.manban.entscheidungskette.application.EntscheidungsketteView.AbschnittView;
import org.mwolff.manban.entscheidungskette.application.EntscheidungsketteView.AkteurView;
import org.mwolff.manban.entscheidungskette.application.EntscheidungsketteView.GliedView;
import org.mwolff.manban.entscheidungskette.domain.Akteurtyp;
import org.mwolff.manban.entscheidungskette.domain.Dokumentart;
import org.mwolff.manban.entscheidungskette.domain.Freigabefall;
import org.mwolff.manban.entscheidungskette.domain.Gliedart;
import org.mwolff.manban.entscheidungskette.domain.Hinweis;
import org.mwolff.manban.entscheidungskette.domain.Umsetzungsausgang;
import org.mwolff.manban.entscheidungskette.domain.Zustand;
import org.mwolff.manban.project.application.BoardQuelle;
import org.mwolff.manban.project.application.KitReviewVorReadyReader;
import org.mwolff.manban.project.application.KitReviewVorReadyReader.Meldung;
import org.mwolff.manban.project.application.PermissionChecker;
import org.mwolff.manban.project.application.ProjectNotFoundException;

/** Der Dienst der Entscheidungskette mit gestellten Fassaden (Issue #2117). */
// PMD.ExcessiveImports: Der Test stellt die Sichten von card, comment, project und auth und prüft
// die Ausgabe mit den Typen der Rechnung — die Importe zählen genau diese Grenze des Dienstes.
// PMD.CouplingBetweenObjects: aus demselben Grund; die Sicht des Anbieters (Issue #2214) ist eine
// weitere gestellte Fassade.
@SuppressWarnings({"PMD.ExcessiveImports", "PMD.CouplingBetweenObjects"})
class EntscheidungsketteServiceTest {

  private static final long NUTZER = 7;
  private static final long PROJEKT = 3;
  private static final long PAKET = 30;
  private static final long PLAN = 20;
  private static final long IDEE = 5;
  private static final long ERIKA = 41;
  private static final long GELOESCHT = 42;
  private static final String MODELL = "claude-opus-5-5";
  private static final Instant T0 = Instant.parse("2026-11-10T08:00:00Z");

  private final CardService cards = mock(CardService.class);
  private final PermissionChecker permissions = mock(PermissionChecker.class);
  private final KartenKetteLeser leser = mock(KartenKetteLeser.class);
  private final CommentService comments = mock(CommentService.class);
  private final KitReviewVorReadyReader reviewVorReady = mock(KitReviewVorReadyReader.class);
  private final UserLookup users = mock(UserLookup.class);
  private final BoardQuelle boardQuelle = mock(BoardQuelle.class);
  private final Anbietersicht anbieter = mock(Anbietersicht.class);
  private final EntscheidungsketteService service =
      new EntscheidungsketteService(
          cards, permissions, leser, comments, reviewVorReady, users, boardQuelle, anbieter);

  @BeforeEach
  void stelle() {
    when(cards.requireProjectId(anyLong())).thenReturn(PROJEKT);
    when(leser.traegtKitKarte(PROJEKT)).thenReturn(true);
    when(reviewVorReady.meldung(PROJEKT)).thenReturn(Optional.empty());
    when(users.findById(ERIKA))
        .thenReturn(Optional.of(new UserSummary(ERIKA, "e@example.com", "Erika Muster", true)));
    when(users.findById(GELOESCHT)).thenReturn(Optional.empty());
  }

  @Test
  void einNichtmitgliedErfaehrtNichtsUeberDieKarte() {
    ProjectNotFoundException fremd = new ProjectNotFoundException();
    when(permissions.requireMembership(NUTZER, PROJEKT)).thenThrow(fremd);

    assertThatThrownBy(() -> service.kette(NUTZER, PAKET))
        .isInstanceOf(CardNotFoundException.class)
        .hasCause(fremd);
    verify(leser, never()).lade(anyLong());
  }

  @Test
  void eineUnbekannteKarteIstNichtGefunden() {
    when(cards.requireProjectId(PAKET)).thenThrow(new CardNotFoundException());

    assertThatThrownBy(() -> service.kette(NUTZER, PAKET))
        .isInstanceOf(CardNotFoundException.class);
    verify(permissions, never()).requireMembership(anyLong(), anyLong());
  }

  @Test
  void ohneKitGibtEsKeinenAbschnitt() {
    when(leser.lade(PAKET)).thenReturn(kette(karte(PAKET, 30, "Paket", "ARBEITSPAKET")));
    when(leser.traegtKitKarte(PROJEKT)).thenReturn(false);
    when(comments.projektTraegtKitKommentar(PROJEKT, KitMeldungen.festeAnfaenge()))
        .thenReturn(false);

    assertThat(service.kette(NUTZER, PAKET)).isEqualTo(EntscheidungsketteView.UNSICHTBAR);
    verify(comments, never()).kettenKommentare(anyLong(), anyLong(), anyCollection());
  }

  @Test
  void einKommentarDesKitsGenuegtAlsBelegFuerDasKit() {
    when(leser.lade(PAKET)).thenReturn(kette(karte(PAKET, 30, "Paket", "ARBEITSPAKET")));
    when(leser.traegtKitKarte(PROJEKT)).thenReturn(false);
    when(comments.projektTraegtKitKommentar(PROJEKT, KitMeldungen.festeAnfaenge()))
        .thenReturn(true);

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    assertThat(sicht.sichtbar()).isTrue();
    assertThat(sicht.art()).isEqualTo(Dokumentart.PAKET);
  }

  @Test
  void eineKitKarteMachtDieKommentarabfrageUeberfluessig() {
    when(leser.lade(PAKET)).thenReturn(kette(karte(PAKET, 30, "Paket", "ARBEITSPAKET")));

    assertThat(service.kette(NUTZER, PAKET).sichtbar()).isTrue();
    verify(comments, never()).projektTraegtKitKommentar(anyLong(), any());
  }

  @Test
  void anIdeeUndVorhabenGibtEsKeinenAbschnitt() {
    when(leser.lade(IDEE)).thenReturn(kette(karte(IDEE, 5, "[Idee] Einfall", "IDEE")));
    when(leser.lade(99L)).thenReturn(kette(karte(99, 99, "Vorhaben", "VORHABEN")));

    assertThat(service.kette(NUTZER, IDEE)).isEqualTo(EntscheidungsketteView.UNSICHTBAR);
    assertThat(service.kette(NUTZER, 99L)).isEqualTo(EntscheidungsketteView.UNSICHTBAR);
    verify(comments, never()).kettenKommentare(anyLong(), anyLong(), anyCollection());
  }

  /** Die Karte eines Stapels hat keine Kette; ihre Art ist der Rechnung bekannt (Issue #2387). */
  @Test
  void anEinerIntakeKarteGibtEsKeinenAbschnitt() {
    when(leser.lade(98L)).thenReturn(kette(karte(98, 98, "[Intake] Audit", "INTAKE")));

    assertThat(service.kette(NUTZER, 98L)).isEqualTo(EntscheidungsketteView.UNSICHTBAR);
    verify(comments, never()).kettenKommentare(anyLong(), anyLong(), anyCollection());
  }

  /** Als Vorfahr eines Pakets wird sie übergangen, statt die Kette scheitern zu lassen. */
  @Test
  void eineIntakeKarteAlsVorfahrLaesstDieKetteDesPaketsStehen() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte stapel = karte(98, 98, "[Intake] Audit", "INTAKE");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 98, stapel)),
                List.of(),
                List.of(),
                List.of(),
                List.of()));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    assertThat(sicht.sichtbar()).isTrue();
    assertThat(glieder(sicht, Dokumentart.PLAN, Gliedart.HERKUNFT))
        .extracting(g -> g.quelle().nummer(), GliedView::zustand)
        .containsExactly(tuple(null, Zustand.NICHT_ERFASST));
  }

  /**
   * Alle Karten der Kette im Bestand liefern ihre Kommentare; eine Karte im Papierkorb nicht. Die
   * Einstellung zur Prüfung vor Ready geht in die Rechnung ein.
   */
  @Test
  void kommentareKommenVonAllenKartenDerKetteImBestand() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    KettenKarte idee = karte(IDEE, 5, "[Idee] Einfall", "IDEE");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(
                    new KettenGlied(GliedZustand.VORHANDEN, 20, plan),
                    new KettenGlied(GliedZustand.PAPIERKORB, 10, null)),
                List.of(),
                List.of(idee),
                List.of(),
                List.of()));
    when(reviewVorReady.meldung(PROJEKT)).thenReturn(Optional.of(new Meldung(false, null)));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    // Ein Captor für Collection<Long> lässt sich nur über die rohe Klasse anlegen.
    @SuppressWarnings("unchecked")
    ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
    verify(comments).kettenKommentare(eq(NUTZER), eq(PROJEKT), ids.capture());
    assertThat(ids.getValue()).containsExactly(PAKET, PLAN, IDEE);
    assertThat(glieder(sicht, Dokumentart.PAKET, Gliedart.ISSUE_REVIEW))
        .extracting(GliedView::zustand)
        .containsExactly(Zustand.NICHT_VORGESEHEN);
    assertThat(glieder(sicht, Dokumentart.FACHPLAN, Gliedart.HERKUNFT))
        .extracting(g -> g.quelle().nummer(), GliedView::zustand)
        .containsExactly(tuple(10, Zustand.NICHT_ERFASST));
  }

  /** Ein Mensch erscheint mit Anzeigenamen, ein gelöschter Nutzer ohne; ein Modell mit Namen. */
  @Test
  void menschenErscheinenMitAnzeigenamen_geloeschteAlsNichtErfasst() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(),
                List.of(),
                List.of(
                    zug(PLAN, ERIKA, "CREATED", null, T0),
                    zug(PAKET, GELOESCHT, "CREATED", null, T0.plusSeconds(10)),
                    zug(PAKET, ERIKA, "MOVED", "READY", T0.plusSeconds(20)),
                    zug(PAKET, GELOESCHT, "MOVED", "IN_PROGRESS", T0.plusSeconds(30))),
                List.of()));
    when(comments.kettenKommentare(anyLong(), anyLong(), anyCollection()))
        .thenReturn(
            List.of(
                kommentar(
                    1,
                    PAKET,
                    "## Abschlussbericht Issue #30\n\nCommit: abc\nUmgesetzt von: " + MODELL + "\n",
                    T0.plusSeconds(40))));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    assertThat(glieder(sicht, Dokumentart.PLAN, Gliedart.HERKUNFT).getFirst().ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.MENSCH, "Erika Muster", null, false));
    assertThat(glieder(sicht, Dokumentart.PAKET, Gliedart.HERKUNFT).getFirst().ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.MENSCH, null, null, false));
    GliedView freigabe = glieder(sicht, Dokumentart.PAKET, Gliedart.FREIGABE).getFirst();
    assertThat(freigabe.freigegebenVon())
        .isEqualTo(new AkteurView(Akteurtyp.MENSCH, "Erika Muster", null, false));
    assertThat(freigabe.freigabe()).isNotNull();
    assertThat(freigabe.freigabe().fall()).isEqualTo(Freigabefall.ZUG_NACH_READY);
    assertThat(freigabe.umsetzung()).isNull();
    GliedView umsetzung = glieder(sicht, Dokumentart.PAKET, Gliedart.UMSETZUNG).getFirst();
    assertThat(umsetzung.ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.MODELL, "claude-opus-5-5", null, false));
    assertThat(umsetzung.umsetzung()).isNotNull();
    assertThat(umsetzung.umsetzung().ausgang()).isEqualTo(Umsetzungsausgang.ABGESCHLOSSEN);
    assertThat(umsetzung.umsetzung().commit()).isEqualTo("abc");
    assertThat(umsetzung.freigabe()).isNull();
    assertThat(umsetzung.codeReview()).isNull();
    assertThat(umsetzung.uebertragung()).isNull();
    assertThat(umsetzung.veroeffentlichung()).isNull();
    // Einmal je Person aufgelöst, auch wenn sie mehrfach vorkommt.
    verify(users, times(1)).findById(ERIKA);
  }

  /** Prüfrunde mit Einarbeitung, Code-Review, Übertragung und Veröffentlichung in ihrem Feld. */
  @Test
  void jedeArtTraegtIhreAngabenImEigenenFeld() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(),
                List.of(),
                List.of(),
                List.of()));
    when(comments.kettenKommentare(anyLong(), anyLong(), anyCollection()))
        .thenReturn(
            List.of(
                kommentar(
                    1, PLAN, "## Plan-Review, Runde 1\n\n### Reviewer 1: Prüfer, fable\n", T0),
                kommentar(2, PLAN, "## Einarbeitung, Runde 1\n", T0.plusSeconds(1)),
                kommentar(3, PAKET, "## Code-Review (Schritt 6)\n", T0.plusSeconds(2)),
                kommentar(
                    4,
                    PAKET,
                    "## Übertragung auf den Hauptzweig\n\nVersuch: 1\nAusgang: übertragen\n",
                    T0.plusSeconds(3)),
                kommentar(
                    5,
                    PAKET,
                    "## Veröffentlichung\n\nVersion: 1.2.3\nAusgang: veröffentlicht\n",
                    T0.plusSeconds(4))));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    GliedView runde = glieder(sicht, Dokumentart.PLAN, Gliedart.PRUEFRUNDE).getFirst();
    assertThat(runde.pruefung()).isNotNull();
    assertThat(runde.pruefung().art()).isEqualTo(Meldungsart.PLAN_REVIEW);
    assertThat(runde.pruefung().runde()).isEqualTo(1);
    assertThat(runde.pruefung().pruefer()).extracting(r -> r.modell()).containsExactly("fable");
    assertThat(runde.pruefung().einarbeitung().zustand()).isEqualTo(Zustand.ERFASST);
    assertThat(runde.pruefung().einarbeitung().ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, "Kit", "claude-opus-5-5", false));
    assertThat(runde.hinweise()).isEmpty();
    assertThat(glieder(sicht, Dokumentart.PAKET, Gliedart.CODE_REVIEW).getFirst().codeReview())
        .isNotNull();
    assertThat(glieder(sicht, Dokumentart.PAKET, Gliedart.UEBERTRAGUNG).getFirst().uebertragung())
        .isNotNull();
    GliedView veroeffentlichung =
        glieder(sicht, Dokumentart.PAKET, Gliedart.VEROEFFENTLICHUNG).getFirst();
    assertThat(veroeffentlichung.veroeffentlichung()).isNotNull();
    assertThat(veroeffentlichung.veroeffentlichung().version()).isEqualTo("1.2.3");
  }

  /** Ein Freigeber aus einer Kit-Meldung geht als gemeldet durch, mit seinem Namen. */
  @Test
  void einGemeldeterFreigeberBleibtGemeldet() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    when(leser.lade(PAKET))
        .thenReturn(new KartenKette(paket, List.of(), List.of(), List.of(), List.of(), List.of()));
    when(comments.kettenKommentare(anyLong(), anyLong(), anyCollection()))
        .thenReturn(
            List.of(
                kommentar(
                    1,
                    PAKET,
                    "## Übertragung auf den Hauptzweig\n\nVersuch: 1\nAusgang: übertragen\n"
                        + "Freigegeben von: Erika Muster, 2026-11-10T10:00:00Z\n"
                        + "Ausgeführt von: "
                        + MODELL
                        + ", 2026-11-10T11:00:00Z\n",
                    T0)));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    GliedView uebertragung = glieder(sicht, Dokumentart.PAKET, Gliedart.UEBERTRAGUNG).getFirst();
    assertThat(uebertragung.freigegebenVon())
        .isEqualTo(new AkteurView(Akteurtyp.MENSCH, "Erika Muster", null, true));
    assertThat(uebertragung.ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.MODELL, MODELL, null, false));
  }

  /** Nachfahren am Plan kommen mit; ein Hinweis bleibt am Glied stehen. */
  @Test
  void nachfahrenUndHinweiseGehenDurch() {
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    when(leser.lade(PLAN))
        .thenReturn(
            new KartenKette(
                plan,
                List.of(new KettenGlied(GliedZustand.ANDERES_PROJEKT, null, null)),
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 30, paket)),
                List.of(),
                List.of(),
                List.of(
                    new KettenLabelEreignis(
                        PLAN, "ziel:umsetzung", T0, ERIKA, "SESSION", null, null))));

    EntscheidungsketteView sicht = service.kette(NUTZER, PLAN);

    assertThat(sicht.art()).isEqualTo(Dokumentart.PLAN);
    assertThat(sicht.nachfahren()).extracting(n -> n.verweis().nummer()).containsExactly(30);
    assertThat(glieder(sicht, Dokumentart.FACHPLAN, Gliedart.HERKUNFT).getFirst().hinweise())
        .containsExactly(Hinweis.ANDERES_PROJEKT);
  }

  /**
   * Ein Lauf zieht das Paket nach Ready, am Plan davor liegt das Ziel „Umsetzung“: Das
   * Label-Ereignis kommt übersetzt in der Rechnung an und ist die Freigabe (Issue #2129).
   */
  @Test
  void einKennzeichenAmPlanIstDieFreigabe() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(),
                List.of(),
                List.of(
                    new KettenAktivitaet(
                        PAKET,
                        null,
                        "MOVED",
                        "",
                        T0.plusSeconds(60),
                        "TOKEN",
                        "Kit",
                        MODELL,
                        "READY",
                        T0.plusSeconds(30),
                        null)),
                List.of(
                    new KettenLabelEreignis(
                        PLAN, "ziel:umsetzung", T0, ERIKA, "SESSION", null, null))));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    GliedView freigabe = glieder(sicht, Dokumentart.PAKET, Gliedart.FREIGABE).getFirst();
    assertThat(freigabe.freigabe()).isNotNull();
    assertThat(freigabe.freigabe().fall()).isEqualTo(Freigabefall.KENNZEICHEN);
    assertThat(freigabe.freigegebenVon())
        .isEqualTo(new AkteurView(Akteurtyp.MENSCH, "Erika Muster", null, false));
    assertThat(freigabe.ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, "Kit", MODELL, false));
    assertThat(freigabe.zeitpunkt()).isEqualTo(T0);
    assertThat(freigabe.quelle().nummer()).isEqualTo(20);
  }

  /**
   * Einträge des Kit-Kontos heißen „Kit · &lt;Name des Zugangs&gt;“ (Issue #2316, Plan #2310 E4):
   * Zug, Label-Ereignis und Kommentar; ein gewöhnlicher Zugang behält seinen Namen.
   */
  @Test
  void eintraegeDesKitKontosHeissenKitMitDemNamenDesZugangs() {
    long kitKonto = 99;
    when(users.istSystemkonto(kitKonto)).thenReturn(true);
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(),
                List.of(),
                List.of(
                    new KettenAktivitaet(
                        PAKET,
                        kitKonto,
                        "MOVED",
                        "",
                        T0.plusSeconds(60),
                        "TOKEN",
                        "Keller",
                        MODELL,
                        "READY",
                        T0.plusSeconds(30),
                        null)),
                List.of(
                    new KettenLabelEreignis(
                        PLAN, "ziel:umsetzung", T0, ERIKA, "SESSION", null, null))));
    when(comments.kettenKommentare(anyLong(), anyLong(), anyCollection()))
        .thenReturn(
            List.of(
                new KettenKommentarView(
                    1,
                    PAKET,
                    "Kit",
                    "## Code-Review (Schritt 6)\n",
                    T0.plusSeconds(90),
                    "TOKEN",
                    "Keller",
                    MODELL,
                    null,
                    null,
                    true)));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    GliedView freigabe = glieder(sicht, Dokumentart.PAKET, Gliedart.FREIGABE).getFirst();
    assertThat(freigabe.ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, "Kit · Keller", MODELL, false));
    assertThat(glieder(sicht, Dokumentart.PAKET, Gliedart.CODE_REVIEW).getFirst().ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, "Kit · Keller", MODELL, false));
  }

  /** Ohne Namen des Zugangs bleibt der Name leer, statt „Kit · null“ zu heißen (Issue #2330). */
  @Test
  void einEintragDesKitKontosOhneNamenDesZugangsBleibtOhneNamen() {
    when(leser.lade(PAKET)).thenReturn(kette(karte(PAKET, 30, "Paket", "ARBEITSPAKET")));
    when(comments.kettenKommentare(anyLong(), anyLong(), anyCollection()))
        .thenReturn(
            List.of(
                new KettenKommentarView(
                    1,
                    PAKET,
                    "Kit",
                    "## Code-Review (Schritt 6)\n",
                    T0,
                    "TOKEN",
                    null,
                    MODELL,
                    null,
                    null,
                    true)));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    assertThat(glieder(sicht, Dokumentart.PAKET, Gliedart.CODE_REVIEW).getFirst().ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, null, MODELL, false));
  }

  @Test
  void einGewoehnlicherZugangBehaeltSeinenNamen_auchWennErKitHeisst() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(),
                List.of(),
                List.of(
                    new KettenAktivitaet(
                        PAKET,
                        ERIKA,
                        "MOVED",
                        "",
                        T0.plusSeconds(60),
                        "TOKEN",
                        "Kit",
                        MODELL,
                        "READY",
                        T0.plusSeconds(30),
                        null)),
                List.of(
                    new KettenLabelEreignis(
                        PLAN, "ziel:umsetzung", T0, ERIKA, "SESSION", null, null))));

    EntscheidungsketteView sicht = service.kette(NUTZER, PAKET);

    GliedView freigabe = glieder(sicht, Dokumentart.PAKET, Gliedart.FREIGABE).getFirst();
    assertThat(freigabe.ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, "Kit", MODELL, false));
  }

  /**
   * Bei fremdem Board ist der Zug des Kit-Kontos ohne Laufkennung die Ausführung, und der Benutzer
   * in GitLab, der das Ziel setzte, der Freigeber (Issue #2165, Plan #2152 A11).
   */
  @Test
  void beiFremdemBoardNenntDieFreigabeDenBenutzerImFremdenSystem() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    when(boardQuelle.istFremd(PROJEKT)).thenReturn(true);
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(),
                List.of(),
                List.of(
                    new KettenAktivitaet(
                        PAKET,
                        null,
                        "MOVED",
                        "",
                        T0.plusSeconds(60),
                        "TOKEN",
                        null,
                        null,
                        "READY",
                        null,
                        "kit-bot")),
                List.of(
                    new KettenLabelEreignis(
                        PLAN, "goal:implementation", T0, null, "SESSION", null, "erika"))));

    GliedView freigabe =
        glieder(service.kette(NUTZER, PAKET), Dokumentart.PAKET, Gliedart.FREIGABE).getFirst();

    assertThat(freigabe.freigabe().fall()).isEqualTo(Freigabefall.KENNZEICHEN);
    assertThat(freigabe.freigegebenVon())
        .isEqualTo(new AkteurView(Akteurtyp.MENSCH, "erika", null, true));
    assertThat(freigabe.ausgefuehrtVon())
        .isEqualTo(new AkteurView(Akteurtyp.WERKZEUG, "kit-bot", null, false));
    verify(users, never()).findById(anyLong());
  }

  @Test
  void eineVerborgeneKarteEndetWieEineUnbekannte() {
    // Issue #2214, Plan #2206 E2: ohne das Recht auf Störungen.
    doThrow(new CardNotFoundException()).when(anbieter).requireSichtbar(NUTZER, PAKET);

    assertThatThrownBy(() -> service.kette(NUTZER, PAKET))
        .isInstanceOf(CardNotFoundException.class);
    verify(leser, never()).lade(anyLong());
  }

  @Test
  void verborgeneKartenFehlenInDerKetteSamtKommentaren() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    KettenKarte reparatur = karte(40, 40, "Reparatur", "ARBEITSPAKET");
    when(leser.lade(PAKET))
        .thenReturn(
            new KartenKette(
                paket,
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 20, plan)),
                List.of(new KettenGlied(GliedZustand.VORHANDEN, 40, reparatur)),
                List.of(),
                List.of(),
                List.of()));
    when(anbieter.verborgeneNummern(NUTZER, PROJEKT)).thenReturn(Set.of(40));

    service.kette(NUTZER, PAKET);

    // Ein Captor für Collection<Long> lässt sich nur über die rohe Klasse anlegen.
    @SuppressWarnings("unchecked")
    ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
    verify(comments).kettenKommentare(eq(NUTZER), eq(PROJEKT), ids.capture());
    assertThat(ids.getValue()).containsExactly(PAKET, PLAN);
  }

  @Test
  void ohneVerborgene_streichtGliederIdeenVerlaufUndLabelsVerborgenerKarten() {
    KettenKarte paket = karte(PAKET, 30, "Paket", "ARBEITSPAKET");
    KettenKarte plan = karte(PLAN, 20, "[Plan] Weg", "PLAN");
    KettenKarte reparatur = karte(40, 40, "Reparatur", "ARBEITSPAKET");
    KettenKarte idee = karte(IDEE, 5, "[Idee] Einfall", "IDEE");
    KettenKarte verborgeneIdee = karte(6, 6, "[Idee] Störung", "IDEE");
    KettenGlied vorfahr = new KettenGlied(GliedZustand.VORHANDEN, 20, plan);
    KettenGlied fremd = new KettenGlied(GliedZustand.ANDERES_PROJEKT, null, null);
    KettenAktivitaet amPaket = zug(PAKET, ERIKA, "CREATED", null, T0);
    KettenLabelEreignis amPlan =
        new KettenLabelEreignis(PLAN, "kit:night", T0, null, "SESSION", null, null);
    KartenKette kette =
        new KartenKette(
            paket,
            List.of(
                new KettenGlied(GliedZustand.VORHANDEN, 41, karte(41, 41, "R", "PLAN")), vorfahr),
            List.of(
                new KettenGlied(GliedZustand.VORHANDEN, 40, reparatur),
                new KettenGlied(GliedZustand.PAPIERKORB, 42, null),
                fremd),
            List.of(verborgeneIdee, idee),
            List.of(zug(40, ERIKA, "CREATED", null, T0), amPaket, zug(6, ERIKA, "MOVED", null, T0)),
            List.of(
                new KettenLabelEreignis(41, "kit:repair", T0, null, "SESSION", null, null),
                amPlan));

    KartenKette ohne = EntscheidungsketteService.ohneVerborgene(kette, Set.of(40, 41, 42, 6));

    assertThat(ohne.karte()).isEqualTo(paket);
    assertThat(ohne.vorfahren()).containsExactly(vorfahr);
    assertThat(ohne.nachfahren()).containsExactly(fremd);
    assertThat(ohne.ideen()).containsExactly(idee);
    assertThat(ohne.aktivitaeten()).containsExactly(amPaket);
    assertThat(ohne.labelEreignisse()).containsExactly(amPlan);
    assertThat(EntscheidungsketteService.ohneVerborgene(kette, Set.of())).isSameAs(kette);
  }

  @Test
  void zweimalGerechnetErgibtDieselbeAntwort() {
    when(leser.lade(PAKET)).thenReturn(kette(karte(PAKET, 30, "Paket", "ARBEITSPAKET")));

    assertThat(service.kette(NUTZER, PAKET)).isEqualTo(service.kette(NUTZER, PAKET));
  }

  private static List<GliedView> glieder(
      EntscheidungsketteView sicht, Dokumentart dokument, Gliedart art) {
    return sicht.abschnitte().stream()
        .filter(a -> a.art() == dokument)
        .map(AbschnittView::glieder)
        .flatMap(List::stream)
        .filter(g -> g.art() == art)
        .toList();
  }

  private static KartenKette kette(KettenKarte karte) {
    return new KartenKette(karte, List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static KettenKarte karte(long id, int nummer, String titel, String art) {
    return new KettenKarte(id, nummer, titel, null, art, "Ready", "READY", false, null);
  }

  private static KettenAktivitaet zug(
      long karte, long person, String typ, @Nullable String spalte, Instant zeit) {
    return new KettenAktivitaet(
        karte, person, typ, "", zeit, "SESSION", null, null, spalte, null, null);
  }

  private static KettenKommentarView kommentar(long id, long karte, String text, Instant zeit) {
    return new KettenKommentarView(
        id, karte, "Kit", text, zeit, "TOKEN", "Kit", "claude-opus-5-5", null, null);
  }
}
