"""
Prüft einen SysML-v1-JSON-Export auf die Fehler, die es bis Export v7.4 gab.

Aufruf:
    python tools/export_pruefen.py export.json

Prüft:
  1. Gültiges JSON?
  2. Exportversion (export_info)
  3. Ersatzwerte: Feld enthält den eigenen Namen bzw. die eigene ID
     (requirement_text, default_value, direction, multiplicity, property_type_id)
  4. Template-Quelltext im Export ("$x.", "$!txt", "#getClean") oder Java-Objekte ("Impl@")
  5. Beziehungsziele (target_id), die nicht im Export vorkommen. Beim Gesamtexport (Flat) sind
     fehlende Ziele von Satisfy/Verify/Refine/Derive/Trace/Copy ein Fehler (z. B. fehlender
     Design Constraint), alle anderen nur ein Hinweis.
  6. Requirements (inkl. Design Constraint usw.): OK (Text vorhanden) / PRÜFEN (kein Text)

Ergebnis: "BESTANDEN", wenn 1, 3, 4 und (beim Gesamtexport) 5 fehlerfrei sind.
"""
import json
import re
import sys


def main(pfad):
    roh = open(pfad, encoding="utf-8").read()
    fehler = 0

    try:
        daten = json.loads(roh)
        print("1. Gültiges JSON: ja")
    except json.JSONDecodeError as e:
        print(f"1. Gültiges JSON: NEIN ({e})")
        return False

    elemente = daten.get("elements", [])
    print(f"2. Export: {daten.get('global_context', {}).get('export_info', '?')}, {len(elemente)} Elemente")

    ersatz = []
    for e in elemente:
        name, eid = e.get("name", ""), e.get("id", "")
        for feld in ("requirement_text", "default_value", "direction"):
            if name and e.get(feld) == name:
                ersatz.append(f"{feld} = Name bei '{name}'")
        mult = e.get("multiplicity")
        if isinstance(mult, dict) and name and name in (mult.get("lower"), mult.get("upper")):
            ersatz.append(f"multiplicity = Name bei '{name}'")
        if eid and e.get("property_type_id") == eid:
            ersatz.append(f"property_type_id = eigene ID bei '{name}'")
    print(f"3. Ersatzwerte (Name/ID statt Wert): {len(ersatz) or 'keine'}")
    for z in ersatz[:10]:
        print("   ", z)
    fehler += len(ersatz)

    reste = sorted(set(re.findall(r'\$!?x\.\w+|\$!txt|#getClean\w*|\w+Impl@[0-9a-f]+', roh)))
    print(f"4. Template-Quelltext / Java-Objekte: {len(reste) or 'keine'}")
    for r in reste[:10]:
        print("   ", r)
    fehler += len(reste)

    ids = {e.get("id") for e in elemente}
    gesamt = "Flat" in str(daten.get("global_context", {}).get("export_info", ""))
    anf_bez = ("satisfy", "verify", "refine", "derive", "trace", "copy")
    fehlend, fehlend_anf = set(), set()
    for e in elemente:
        for r in e.get("outgoing_relations", []):
            z = r.get("target_id")
            if not z or z in ids:
                continue
            fehlend.add(z)
            art = (r.get("relation_type", "") + " " + " ".join(r.get("relation_stereotypes", []))).lower()
            if any(a in art for a in anf_bez):
                fehlend_anf.add(z)
    print(f"5. Beziehungsziele nicht im Export: {len(fehlend) or 'keine'}, "
          f"davon Ziele von Satisfy/Verify/Refine/Derive/Trace/Copy: {len(fehlend_anf) or 'keine'}")
    if gesamt and fehlend_anf:
        print("   FEHLER beim Gesamtexport, fehlende Ziel-IDs:", ", ".join(sorted(fehlend_anf)[:10]))
        fehler += len(fehlend_anf)

    reqs = [e for e in elemente
            if "Requirement" in e.get("type", "") or "requirement_text" in e
            or e.get("type", "") == "Design Constraint"]
    print(f"6. Requirements: {len(reqs)}")
    for e in reqs:
        text = e.get("requirement_text", "")
        status = "FEHLER" if text and text == e.get("name") else ("PRÜFEN" if not text else "OK")
        print(f"   {status:7} {e.get('name', '')} | {text[:70]}")

    print("\nBESTANDEN" if fehler == 0 else f"\nNICHT BESTANDEN ({fehler} Fehler)")
    return fehler == 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(2)
    sys.exit(0 if main(sys.argv[1]) else 1)
