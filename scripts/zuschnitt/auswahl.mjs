/**
 * auswahl.mjs — Teile wählen, Übersicht zeigen, bestätigen lassen (Issue #2531, Plan #2527, E9).
 *
 * Die Auswahl verändert nichts an der Kopie. Die Übersicht nennt alles, was wegfällt, auch das, was
 * in jeder Kopie wegfällt, und erscheint darum auch ohne abgewählten Teil.
 */

const zeile = (kopf, { name, beschreibung }) => `  ${kopf} ${name}: ${beschreibung}`;

function liste(waehlbar, abgewaehlt) {
  return [
    '',
    'Diese Teile lassen sich abwählen. [x] bleibt in der Kopie, [ ] fällt weg.',
    ...waehlbar.map((teil, index) => zeile(`${index + 1} [${abgewaehlt.has(teil.kennung) ? ' ' : 'x'}]`, teil)),
    'Eine Nummer schaltet um, die Eingabetaste allein führt zur Übersicht:',
  ].join('\n');
}

function uebersicht(wegfallend) {
  return [
    '',
    'Das fällt weg:',
    ...wegfallend.map((teil) => zeile('-', teil)),
    'Das lässt sich nicht zurücknehmen. Weiter nur mit „ja“, alles andere bricht ab:',
  ].join('\n');
}

/**
 * Gibt die Kennungen der abgewählten Teile zurück, oder `null` ohne Bestätigung. `lesen` liefert die
 * nächste Eingabezeile, am Ende der Eingabe `null`; `schreiben` gibt einen Text aus.
 */
export async function auswaehlen({ teile, lesen, schreiben }) {
  const waehlbar = teile.filter((teil) => teil.abwaehlbar);
  const abgewaehlt = new Set();
  for (;;) {
    schreiben(liste(waehlbar, abgewaehlt));
    const eingabe = await lesen();
    if (eingabe === null) return null;
    if (eingabe === '') break;
    const teil = /^[1-9]\d*$/.test(eingabe) ? waehlbar[Number(eingabe) - 1] : undefined;
    if (!teil) schreiben(`„${eingabe}“ ist keine Nummer aus der Liste.`);
    else if (!abgewaehlt.delete(teil.kennung)) abgewaehlt.add(teil.kennung);
  }
  schreiben(uebersicht(teile.filter((teil) => !teil.abwaehlbar || abgewaehlt.has(teil.kennung))));
  return (await lesen()) === 'ja' ? [...abgewaehlt] : null;
}
