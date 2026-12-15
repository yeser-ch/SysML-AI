"""
Vergleicht zwei JSON-Exporte desselben Modells (vor und nach einer Änderung am Export).

Aufruf:
    python tools/export_vergleich.py export_alt.json export_neu.json

Prüft:
  1. Ist der neue Export gültiges JSON?
  2. Haben sich außerhalb der Felder requirement_text und multiplicity Zeilen geändert?
     (Erwartet: nein. Dann hat der Fix nichts anderes berührt.)
  3. Für jedes Requirement: OK (echter Text), FEHLER (Text = Name), PRÜFEN (leer -> in CATIA abgleichen)
"""
import json
import re
import sys

FELDER = ("requirement_text", "multiplicity")


def ohne_geaenderte_felder(zeile):
    zeile = re.sub(r',"requirement_text":"(?:[^"\\]|\\.)*"', "", zeile)
    zeile = re.sub(r',"multiplicity":\{.*?\}(?=,"[a-z_]+":)', "", zeile)
    return zeile


def main(alt_pfad, neu_pfad):
    alt = open(alt_pfad, encoding="utf-8").read().splitlines()
    neu_text = open(neu_pfad, encoding="utf-8").read()
    neu = neu_text.splitlines()

    try:
        json.loads(neu_text)
        print("1. Neuer Export ist gültiges JSON: ja")
    except json.JSONDecodeError as e:
        print(f"1. Neuer Export ist gültiges JSON: NEIN ({e})")

    print(f"2. Zeilen alt/neu: {len(alt)}/{len(neu)}")
    diff = [i + 1 for i, (a, b) in enumerate(zip(alt, neu))
            if ohne_geaenderte_felder(a) != ohne_geaenderte_felder(b)]
    if len(alt) != len(neu):
        print("   ACHTUNG: unterschiedliche Zeilenzahl, Vergleich nur bis zur kürzeren Datei")
    print("   Unterschiede außerhalb von " + ", ".join(FELDER) + ":",
          "keine" if not diff else f"{len(diff)} Zeilen, z. B. {diff[:10]}")

    print("3. Requirements:")
    for zeile in neu:
        m = re.search(r'"name":"((?:[^"\\]|\\.)*)".*"requirement_text":"((?:[^"\\]|\\.)*)"', zeile)
        if m:
            name, text = m.group(1), m.group(2)
            status = "FEHLER" if text == name else ("PRÜFEN" if not text else "OK")
            print(f"   {status:7} {name} | {text[:80]}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(1)
    main(sys.argv[1], sys.argv[2])
