/**
 * workflow-yaml.mjs — liest YAML, soweit die Workflows unter .github/workflows/ es brauchen.
 *
 * Nur fuer die Strukturtests der Workflows (Issue #2367, #2370). Sie laufen auch im CI-Job `bezug`,
 * also ohne `npm ci`; ein YAML-Paket steht dort nicht bereit. Jeder Skalar bleibt ein Text.
 */

/** Ein Skalar ohne Anführungszeichen und Kommentar; Formen, die YAML anders liest, werfen. */
function skalar(roh) {
  const zitat = /^(?:'((?:[^']|'')*)'|"([^"\\]*)")\s*(?:#.*)?$/.exec(roh);
  if (zitat) return zitat[1]?.replaceAll("''", "'") ?? zitat[2];
  const wert = roh.replace(/(^|\s)#.*$/, '').trim();
  if (/^[&*{[|>!%@`"']/.test(wert)) throw new Error(`nicht lesbar: ${roh}`);
  return wert;
}

/** Der Workflow als Baum aus Abbildungen, Listen und Texten. Was hier nicht lesbar ist, wirft. */
export function yamlLesen(text) {
  const zeilen = text.split(/\r?\n/);
  let i = 0;
  const einzug = (z) => z.length - z.trimStart().length;
  /** Überspringt Leerzeilen und Kommentare, liefert den Einzug der nächsten Zeile. */
  const weiter = () => {
    while (i < zeilen.length && /^\s*(#.*)?$/.test(zeilen[i])) i += 1;
    return i < zeilen.length ? einzug(zeilen[i]) : -1;
  };
  const istPunkt = () => zeilen[i].trimStart().startsWith('- ');

  function wert(roh, tiefe) {
    if (/^(#.*)?$/.test(roh)) {
      const naechste = weiter();
      if (naechste > tiefe || (naechste === tiefe && istPunkt())) return istPunkt() ? liste(naechste) : abbildung(naechste);
      return null;
    }
    if (/^[|>][+-]?$/.test(roh)) {
      const block = [];
      for (; i < zeilen.length && (!zeilen[i].trim() || einzug(zeilen[i]) > tiefe); i += 1) block.push(zeilen[i].trim());
      return block.join(roh.startsWith('>') ? ' ' : '\n').trim();
    }
    const klammer = /^\[(.*)\]\s*(?:#.*)?$/.exec(roh);
    if (klammer) return klammer[1].split(',').map((e) => skalar(e.trim())).filter(Boolean);
    return skalar(roh);
  }

  function abbildung(tiefe) {
    const obj = {};
    while (weiter() === tiefe && !istPunkt()) {
      const treffer = /^(["']?)([\w.-]+)\1\s*:(?:\s+(.*))?$/.exec(zeilen[i].trim());
      if (!treffer) throw new Error(`nicht lesbar: ${zeilen[i]}`);
      i += 1;
      obj[treffer[2]] = wert(treffer[3] ?? '', tiefe);
    }
    if (weiter() > tiefe) throw new Error(`nicht lesbar: ${zeilen[i]}`);
    return obj;
  }

  function liste(tiefe) {
    const eintraege = [];
    while (weiter() === tiefe && istPunkt()) {
      const rest = zeilen[i].slice(tiefe + 2);
      if (/^(["']?)[\w.-]+\1\s*:(\s|$)/.test(rest)) {
        zeilen[i] = ' '.repeat(tiefe + 2) + rest;
        eintraege.push(abbildung(tiefe + 2));
      } else {
        i += 1;
        eintraege.push(wert(rest.trim(), tiefe));
      }
    }
    return eintraege;
  }

  const baum = weiter() < 0 ? {} : abbildung(0);
  if (weiter() >= 0) throw new Error(`nicht lesbar: ${zeilen[i]}`);
  return baum;
}
