/**
 * schnitt.mjs — entfernt Teile aus einer Kopie (Issue #2530, Plan #2527, E2, E3, E19).
 *
 * Die Reihenfolge ist fest: Pfade löschen, Marker auflösen, Ersatzdateien legen, Regeln anwenden. Was
 * zu einem Teil gehört, steht in `teile.mjs` und in Markern in den gemeinsamen Dateien:
 *
 *   // zuschnitt:anfang gitlab      ab hier gehört der Code zum Teil
 *   ladeVerbindung();
 *   // zuschnitt:statt              ab hier steht, was ohne den Teil gilt (darf fehlen)
 *   // ladeNichts();
 *   // zuschnitt:ende
 *
 * Ein Marker steht allein in seiner Zeile, in einer Kommentarform der Dateiart (`KOMMENTARFORMEN`).
 * Nach `statt` ist jede Zeile für sich auskommentiert. Fällt der Teil weg, verliert sie genau ein
 * Kommentarzeichen samt einem Leerzeichen und behält ihre Einrückung. Blöcke verschiedener Teile
 * lassen sich schachteln; in einem `statt`-Teil trägt jede Zeile je Ebene ein Kommentarzeichen.
 * In Testdateien ist `statt` verboten: Ein Test, der in der Kopie anders lautet, ist eine Ersatzdatei.
 *
 * Alles Unklare ist ein Fehler mit Datei und Zeile, auch wenn der betroffene Teil bleibt. Der Ordner
 * kann dann halb geschnitten sein; ihn zu kennzeichnen ist Sache des Aufrufers.
 */
import { lstatSync, mkdirSync, readFileSync, readdirSync, rmSync, rmdirSync, writeFileSync } from 'node:fs';
import { basename, dirname, extname, join } from 'node:path';

import { Ablehnung, dateienListen } from './kopie.mjs';

const ERSATZ_ORDNER = 'scripts/zuschnitt/ersatz';
const SCHRITT = {
  pfade: 'Pfade löschen', marker: 'Marker auflösen', ersatz: 'Ersatzdateien legen', regeln: 'Regeln anwenden',
};

function abbrechen(schritt, datei, zeile, grund) {
  throw new Ablehnung(`${schritt}: ${datei}${zeile ? `:${zeile}` : ''}: ${grund}`);
}

/** Führt einen Schritt aus. Ein Fehler des Dateisystems nennt seinen Pfad, aber nicht den Schritt. */
function imSchritt(schritt, ausfuehren) {
  try {
    return ausfuehren();
  } catch (fehler) {
    if (!fehler.syscall) throw fehler;
    throw new Ablehnung(`${schritt}: ${fehler.message}`, { cause: fehler });
  }
}

const istDatei = (pfad) => lstatSync(pfad, { throwIfNoEntry: false })?.isFile() ?? false;

/** Der Inhalt als Text. Was kein UTF-8 ist, käme verändert zurück und wird darum abgelehnt. */
function alsText(inhalt, schritt, datei) {
  const text = inhalt.toString('utf-8');
  if (!Buffer.from(text).equals(inhalt)) abbrechen(schritt, datei, null, 'Die Datei ist kein UTF-8.');
  return text;
}

/** Die Zeilen als `[Inhalt, Zeilenende]`; das Zeilenende der letzten darf leer sein. */
const zeilenVon = (text) => text.split(/(?<=\n)/).map((zeile) => {
  const ende = /\r?\n$/.exec(zeile)?.[0] ?? '';
  return [zeile.slice(0, zeile.length - ende.length), ende];
});
const alsInhalt = (zeilen) => zeilen.map((zeile) => zeile.join('')).join('');

// --- Pfade ------------------------------------------------------------------------------------

/** Die Dateien, auf die eine Pfadangabe zutrifft: Datei, Ordner mit `/` am Ende oder Muster mit `*`. */
function treffer(angabe, dateien, kennung) {
  const genau = (text) => text.replace(/[\\^$.+?()[\]{}|]/g, String.raw`\$&`);
  const muster = new RegExp(`^${angabe.split('*').map(genau).join('[^/]*')}${angabe.endsWith('/') ? '.+' : ''}$`);
  const gefunden = dateien.filter((datei) => muster.test(datei));
  if (gefunden.length === 0) abbrechen(SCHRITT.pfade, angabe, null, `Der Pfad im Teil „${kennung}“ ist ohne Treffer.`);
  return gefunden;
}

/** Alle Dateien der Teile, gemessen am Bestand vor dem ersten Löschen. */
function wegfallende(teile, dateien) {
  const weg = new Set();
  for (const { kennung, pfade } of teile) {
    for (const eintrag of pfade) {
      const { pfad, ausser = [] } = typeof eintrag === 'string' ? { pfad: eintrag } : eintrag;
      const bleibt = new Set(ausser.flatMap((ausnahme) => treffer(ausnahme, dateien, kennung)));
      for (const datei of treffer(pfad, dateien, kennung)) if (!bleibt.has(datei)) weg.add(datei);
    }
  }
  return weg;
}

/** Löscht die Dateien und jeden Ordner, der dadurch leer wird. */
function loeschen(ordner, dateien) {
  for (const datei of dateien) {
    rmSync(join(ordner, datei));
    for (let eltern = dirname(datei); eltern !== '.'; eltern = dirname(eltern)) {
      if (readdirSync(join(ordner, eltern)).length > 0) break;
      rmdirSync(join(ordner, eltern));
    }
  }
}

// --- Marker -----------------------------------------------------------------------------------

const DOPPELSTRICH = ['//', ''];
const RAUTE = ['#', ''];
const BLOCK = ['/*', '*/'];
const JSX = ['{/*', '*/}'];
const SPITZ = ['<!--', '-->'];

/** Kommentarformen nach Dateiendung, sonst nach Dateiname. */
const KOMMENTARFORMEN = {
  ...Object.fromEntries(['.java', '.ts', '.js', '.mjs', '.cjs'].map((art) => [art, [DOPPELSTRICH, BLOCK]])),
  ...Object.fromEntries(['.tsx', '.jsx'].map((art) => [art, [DOPPELSTRICH, BLOCK, JSX]])),
  ...Object.fromEntries(['.md', '.html', '.xml'].map((art) => [art, [SPITZ]])),
  ...Object.fromEntries(['.yml', '.yaml', '.properties', '.sh', '.conf', '.example'].map((art) => [art, [RAUTE]])),
  ...Object.fromEntries(['Dockerfile', 'Caddyfile', '.gitignore', '.gitattributes', '.dockerignore'].map((name) => [name, [RAUTE]])),
  '.css': [BLOCK],
};

/** Ein Wort direkt hinter dem Doppelpunkt: „Zuschnitt: …“ in einem Satz ist kein Marker. */
const MARKERVERDACHT = /zuschnitt:[\p{L}\p{N}]/u;
const MARKER = /^[ \t]*zuschnitt:(?:(anfang)[ \t]+(\S+)|(statt)|(ende))[ \t]*$/;
const TESTDATEI = /\.test\.[^.]+$|(?:Test|IT)\.java$/;

/** Die Zeile ohne ihr Kommentarzeichen, oder `null`, wenn sie nicht ganz auskommentiert ist. */
function einkommentieren(zeile, formen) {
  const einrueckung = /^[ \t]*/.exec(zeile)[0];
  for (const [auf, zu] of formen) {
    const rumpf = zu ? zeile.slice(einrueckung.length).replace(/[ \t]+$/, '') : zeile.slice(einrueckung.length);
    if (!rumpf.startsWith(auf) || !rumpf.endsWith(zu) || rumpf.length < auf.length + zu.length) continue;
    const innen = rumpf.slice(auf.length, rumpf.length - zu.length);
    if (zu && innen.includes(zu)) continue;
    const text = zu ? innen.replace(/^ /, '').replace(/ $/, '') : innen.replace(/^ /, '');
    return text === '' ? '' : einrueckung + text;
  }
  return null;
}

/** Löst die Marker eines Textes auf. `faelltWeg` sagt je bekanntem Teil, ob er wegfällt. */
function markerAufloesen(text, datei, faelltWeg) {
  const formen = KOMMENTARFORMEN[extname(datei)] ?? KOMMENTARFORMEN[basename(datei)] ?? [];
  const offen = [];
  const ergebnis = [];

  zeilenVon(text).forEach(([inhalt, zeilenende], index) => {
    const nummer = index + 1;
    const fehler = (grund) => abbrechen(SCHRITT.marker, datei, nummer, grund);

    if (MARKERVERDACHT.test(inhalt)) {
      const [treffer, anfang, teil, statt] = MARKER.exec(einkommentieren(inhalt, formen) ?? '') ?? [];
      if (treffer === undefined) fehler('Der Marker ist nicht lesbar. Er steht allein in seiner Zeile, in der Kommentarform der Datei.');
      if (anfang) {
        if (!faelltWeg.has(teil)) fehler(`Unbekannter Teil „${teil}“.`);
        if (offen.some((block) => block.teil === teil)) fehler(`Ein Block für „${teil}“ ist schon offen.`);
        offen.push({ teil, nummer, imStatt: false });
        return;
      }
      const block = offen.at(-1);
      if (!block) fehler(`„zuschnitt:${statt ?? 'ende'}“ ohne Anfang.`);
      if (!statt) {
        offen.pop();
        return;
      }
      if (TESTDATEI.test(datei)) fehler('„zuschnitt:statt“ ist in einer Testdatei verboten. Lege eine Ersatzdatei an.');
      if (block.imStatt) fehler('Ein zweites „zuschnitt:statt“ im selben Block.');
      block.imStatt = true;
      return;
    }

    let zeile = inhalt;
    for (const block of offen) {
      if (!block.imStatt || zeile.trim() === '') continue;
      zeile = einkommentieren(zeile, formen) ?? fehler('Die Zeile nach „zuschnitt:statt“ ist nicht auskommentiert.');
    }
    if (offen.every((block) => block.imStatt === faelltWeg.get(block.teil))) ergebnis.push([zeile, zeilenende]);
  });

  if (offen.length > 0) abbrechen(SCHRITT.marker, datei, offen.at(-1).nummer, `Der Block für „${offen.at(-1).teil}“ ist ohne Ende.`);
  return alsInhalt(ergebnis);
}

function alleMarkerAufloesen(ordner, dateien, faelltWeg) {
  for (const datei of dateien) {
    const pfad = join(ordner, datei);
    if (!istDatei(pfad)) continue;
    const inhalt = readFileSync(pfad);
    // Ein Nullbyte kennzeichnet eine Binärdatei, wie bei Git.
    if (!inhalt.includes('zuschnitt:') || inhalt.includes(0)) continue;
    if (!MARKERVERDACHT.test(inhalt.toString('utf-8'))) continue;
    writeFileSync(pfad, markerAufloesen(alsText(inhalt, SCHRITT.marker, datei), datei, faelltWeg));
  }
}

// --- Ersatzdateien ----------------------------------------------------------------------------

/** Liest die Ersatzdateien, bevor etwas wegfällt: Sie liegen beim Werkzeug, und das wird gelöscht. */
function ersatzLesen(ordner, teile) {
  return teile.flatMap(({ kennung, ersatz = [] }) => ersatz.map(({ von, nach }) => {
    const quelle = join(ordner, ERSATZ_ORDNER, von);
    if (!istDatei(quelle)) abbrechen(SCHRITT.ersatz, `${ERSATZ_ORDNER}/${von}`, null, `Die Ersatzdatei für den Teil „${kennung}“ fehlt.`);
    return { nach, inhalt: readFileSync(quelle), mode: lstatSync(quelle).mode & 0o777 };
  }));
}

function ersatzLegen(ordner, ersatz) {
  for (const { nach, inhalt, mode } of ersatz) {
    const ziel = join(ordner, nach);
    mkdirSync(dirname(ziel), { recursive: true });
    rmSync(ziel, { force: true });
    writeFileSync(ziel, inhalt, { mode });
  }
}

// --- Regeln -----------------------------------------------------------------------------------

/**
 * Der JSON-Wert ab `start` mit seiner Lage im Text und seinen Kindern. So bleibt beim Ändern jede
 * andere Stelle, wie sie ist; `JSON.stringify` schriebe die ganze Datei neu. Verlangt gültiges JSON.
 */
function jsonLesen(text, start) {
  const weiter = (stelle) => {
    const leerraum = /\s*/y;
    leerraum.lastIndex = stelle;
    return stelle + leerraum.exec(text)[0].length;
  };
  const istObjekt = text[start] === '{';
  if (!istObjekt && text[start] !== '[') {
    const einfach = /"(?:[^"\\]|\\.)*"|[^\s,\]}]+/y;
    einfach.lastIndex = start;
    const quelle = einfach.exec(text)[0];
    return { start, ende: start + quelle.length, wert: JSON.parse(quelle) };
  }
  const kinder = [];
  let stelle = weiter(start + 1);
  while (text[stelle] !== '}' && text[stelle] !== ']') {
    const schluessel = istObjekt ? jsonLesen(text, stelle) : null;
    const inhalt = jsonLesen(text, schluessel ? weiter(weiter(schluessel.ende) + 1) : stelle);
    kinder.push({ start: stelle, ende: inhalt.ende, schluessel: schluessel?.wert, inhalt });
    stelle = weiter(inhalt.ende);
    if (text[stelle] === ',') stelle = weiter(stelle + 1);
  }
  return { start, ende: stelle + 1, istListe: !istObjekt, kinder };
}

const unterSchluessel = (knoten, name) => knoten?.kinder?.find((kind) => kind.schluessel === name)?.inhalt;

/** `wert` als JSON-Text, eingerückt wie die Umgebung von `stelle`. */
function jsonText(wert, text, stelle) {
  const zeilenende = text.includes('\r\n') ? '\r\n' : '\n';
  const einheit = /\n([ \t]+)/.exec(text)?.[1] ?? '  ';
  const einrueckung = /^[ \t]*/.exec(text.slice(text.lastIndexOf('\n', stelle - 1) + 1))[0];
  return JSON.stringify(wert, null, einheit).replaceAll('\n', zeilenende + einrueckung);
}

/** Der Text nach einer JSON-Regel, oder `null` ohne Treffer. */
function jsonAendern(text, regel) {
  const { stelle, feld, eintrag } = regel;
  const nachEintrag = eintrag !== undefined;
  const wurzel = jsonLesen(text, /^\s*/.exec(text)[0].length);
  const behaelter = (nachEintrag ? stelle : stelle.slice(0, -1)).reduce(unterSchluessel, wurzel);
  if (!behaelter?.kinder || (nachEintrag && !behaelter.istListe)) return null;

  const passt = (wert) => (eintrag instanceof RegExp ? typeof wert === 'string' && wert.search(eintrag) !== -1 : wert === eintrag);
  const trifft = ({ schluessel, inhalt }) => {
    if (!nachEintrag) return schluessel === stelle.at(-1);
    const knoten = feld === undefined ? inhalt : unterSchluessel(inhalt, feld);
    return knoten !== undefined && !knoten.kinder && passt(knoten.wert);
  };

  const { kinder } = behaelter;
  if (!kinder.some(trifft)) return null;
  const teile = kinder.flatMap((kind, index) => {
    const davor = index === 0 ? '' : text.slice(kinder[index - 1].ende, kind.start);
    if (!trifft(kind)) return [{ davor, selbst: text.slice(kind.start, kind.ende) }];
    if (!('durch' in regel)) return [];
    return [{ davor, selbst: text.slice(kind.start, kind.inhalt.start) + jsonText(regel.durch, text, kind.start) }];
  });
  if (teile.length === 0) return `${text.slice(0, behaelter.start + 1)}${text.slice(behaelter.ende - 1)}`;
  const mitte = teile.map(({ davor, selbst }, index) => (index === 0 ? selbst : davor + selbst)).join('');
  return text.slice(0, kinder[0].start) + mitte + text.slice(kinder.at(-1).ende);
}

function zeilenEntfernen(text, muster) {
  const zeilen = zeilenVon(text);
  const bleiben = zeilen.filter(([inhalt]) => inhalt.search(muster) === -1);
  return bleiben.length === zeilen.length ? null : alsInhalt(bleiben);
}

/** Entfernt Abschnitte, unter deren Überschrift weder Text noch ein tieferer Abschnitt steht. */
function leereAbschnitteEntfernen(text) {
  const ebene = (abschnitt) => /^#+/.exec(abschnitt)?.[0].length ?? 0;
  const bleiben = [];
  for (const abschnitt of text.split(/^(?=#{2,} )/m).reverse()) {
    const hatText = abschnitt.slice(abschnitt.indexOf('\n') + 1).trim() !== '' && abschnitt.includes('\n');
    const hatTieferen = bleiben.length > 0 && ebene(bleiben[0]) > ebene(abschnitt);
    if (ebene(abschnitt) < 2 || hatText || hatTieferen) bleiben.unshift(abschnitt);
  }
  // Fällt der letzte Abschnitt weg, endet die Datei sonst mit seiner Leerzeile davor.
  return bleiben.join('').replace(/(\r?\n)(?:[ \t]*\r?\n)+$/, '$1');
}

/** Je Art eine Änderung des Textes; `null` heißt ohne Treffer. */
const REGELARTEN = {
  json: (text, regel, fehler) => {
    try {
      JSON.parse(text);
    } catch (ursache) {
      fehler(`Die Datei ist kein gültiges JSON: ${ursache.message}`);
    }
    return jsonAendern(text, regel);
  },
  zeilen: (text, { muster }) => zeilenEntfernen(text, muster),
  verlauf: (text, { muster }) => {
    const gekuerzt = zeilenEntfernen(text, muster);
    return gekuerzt === null ? text : leereAbschnitteEntfernen(gekuerzt);
  },
};

function regelnAnwenden(ordner, teile) {
  for (const { kennung, regeln = [] } of teile) {
    for (const regel of regeln) {
      const { art, datei, muster, stelle, eintrag } = regel;
      const fehler = (grund) => abbrechen(SCHRITT.regeln, datei, null, grund);
      const pfad = join(ordner, datei);
      if (!istDatei(pfad)) fehler(`Die Datei aus einer Regel im Teil „${kennung}“ gibt es nicht.`);
      if (!Object.hasOwn(REGELARTEN, art)) fehler(`Eine Regel im Teil „${kennung}“ hat die unbekannte Art „${art}“.`);
      const text = alsText(readFileSync(pfad), SCHRITT.regeln, datei);
      const neu = REGELARTEN[art](text, regel, fehler);
      if (neu === null) {
        const gesucht = [muster, stelle?.join(' → '), eintrag].filter((angabe) => angabe !== undefined).join(', ');
        fehler(`Die Regel „${art}“ im Teil „${kennung}“ ist ohne Treffer: ${gesucht}`);
      }
      if (neu !== text) writeFileSync(pfad, neu);
    }
  }
}

// --- Schnitt ----------------------------------------------------------------------------------

/**
 * Entfernt aus `ordner` die Teile, deren Kennung in `abgewaehlt` steht, und jeden nicht abwählbaren.
 * Ein Fehler endet mit `Ablehnung`; die Meldung nennt Schritt, Datei und, wo es eine gibt, Zeile.
 */
export function schneiden({ ordner, teile, abgewaehlt }) {
  const unbekannt = abgewaehlt.filter((kennung) => !teile.some((teil) => teil.kennung === kennung));
  if (unbekannt.length > 0) throw new Ablehnung(`Unbekannter Teil in der Abwahl: ${unbekannt.join(', ')}`);
  const faelltWeg = new Map(teile.map((teil) => [teil.kennung, !teil.abwaehlbar || abgewaehlt.includes(teil.kennung)]));
  const wegfallend = teile.filter((teil) => faelltWeg.get(teil.kennung));

  const dateien = dateienListen(ordner);
  const weg = wegfallende(wegfallend, dateien);
  const ersatz = imSchritt(SCHRITT.ersatz, () => ersatzLesen(ordner, wegfallend));

  imSchritt(SCHRITT.pfade, () => loeschen(ordner, weg));
  imSchritt(SCHRITT.marker, () => alleMarkerAufloesen(ordner, dateien.filter((datei) => !weg.has(datei)), faelltWeg));
  imSchritt(SCHRITT.ersatz, () => ersatzLegen(ordner, ersatz));
  imSchritt(SCHRITT.regeln, () => regelnAnwenden(ordner, wegfallend));
}
