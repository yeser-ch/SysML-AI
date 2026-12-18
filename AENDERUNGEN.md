# Änderungen WS 2026/27 – SysML AI Q&A

Branch: `feature/free-prompt-full-model` (Basis: Stand SoSe 2026, Commit 2606f7d)

## v3.7.2 – System-Prompt v1: Hinweis auf weggelassene Felder kommt an

- **Problem:** Seit Export v8.0 fehlen leere Felder. Der Hinweis dazu (*Fields without a value are omitted …*) stand nur in `resources/System_Prompt.md`, nicht in der eingebauten Standardfassung `PromptLoader.DEFAULT_V1`. Außerdem hatte eine im Fenster gespeicherte, unveränderte alte Fassung unter `Dokumente\SysML-AI-QA\prompts\` Vorrang. Requests gingen daher weiter mit dem alten Prompt raus.
- **Lösung:** `DEFAULT_V1` enthält den Hinweis. Die bisherige Standardfassung zählt als frühere Standardfassung. Eine gespeicherte eigene Fassung wird nur noch verwendet, wenn sie wirklich geändert wurde; eine unveränderte alte Fassung wird durch die aktuelle ersetzt.
- Selbst geänderte Prompts bleiben unberührt.

## v3.7.1 – Export: Design Constraints und andere Requirement-Typen werden exportiert

- **Problem:** Requirements vom Typ **Design Constraint** fehlten im Export (beim E-Scooter z. B. SUB-DRV-03 *Drive enable*, SUB-DRV-05 *Disc brake*, SUB-ENG-02 *BMS monitoring*). Sie tauchten nur als `target_id` bei Satisfy und Verify auf, die KI hielt sie deshalb für nicht vorhanden.
- **Ursache:** Die Whitelist in `sysml_flat_export.vm` prüfte nur, ob der Typname auf „Requirement“ endet. „Design Constraint“ tut das nicht. In `sysml_partial_export.vm` galt dasselbe für `requirement_text` und die Beziehungssuche der Element View.
- **Lösung:** Neue Methode `ExportHelper.isRequirement(…)`: true, wenn das Element den Stereotyp Requirement bzw. AbstractRequirement oder eine Spezialisierung davon trägt (Design Constraint, Interface Requirement, Extended Requirement …). Eingebaut an allen drei Stellen, die alte Namensprüfung bleibt zusätzlich bestehen.
- **Prüfskript:** `tools/export_pruefen.py` meldet beim Gesamtexport fehlende Ziele von Satisfy/Verify/Refine/Derive/Trace/Copy jetzt als Fehler und zählt Design Constraints bei den Requirements mit.

## v3.7.0 – Export v8.0: fehlerhafte Werte im SysML-v1-Export behoben

- **Ursache:** CATIA startet Velocity im Kompatibilitätsmodus zu Version 1.7. Darin übernahm ein Makro-Argument ohne Wert einen fremden Wert aus dem Kontext. Bis Export v7.4 standen deshalb bei vielen Elementen der eigene Name in `requirement_text`, `default_value`, `direction` und `multiplicity`, die eigene ID in `property_type_id`; `tagged_values` war immer leer, und Makro-Quelltext machte die Datei zu ungültigem JSON.
- **Lösung:** Die neue Klasse `data_extraction/ExportHelper` (im Template `$x`) liest alle Werte über die CATIA-API und escaped sie für JSON. Beide Templates (`sysml_flat_export.vm`, `sysml_partial_export.vm`) verwenden `$!x…` statt der alten Makros. `requirementText(…)` liest das Tag **Text** des Requirement-Stereotyps und seiner Spezialisierungen (z. B. Extended Requirement).
- **Leere Felder fehlen jetzt** statt `""`, `{}` oder `[]` zu enthalten. Hinweis dazu im v1-System-Prompt (`resources/System_Prompt.md`).
- **Whitelist erweitert:** Requirement-Varianten, Interface Block, Signal, Enumeration, Data Type, Operation, Parameter, Constraint, Events.
- **Ersetzt v3.6.2:** `DataExtractionService.RequirementTextReader` und `tools/export_vergleich.py` entfallen.
- **Exporte vor und nach v8.0 nicht direkt vergleichen** (Format ändert sich, neue `export_sha`). Ergebnisse mit Plugin < 3.7.0 beruhen auf fehlerhaften Exportwerten.
- **Prüfen:** Modell exportieren, dann `python tools/export_pruefen.py <export>.json`. Erwartet: `BESTANDEN`, alle Requirements `OK`.
- Doku: `docs/EXPORTFORMATE.md` §3.

## v3.6.2 – Export: requirement_text und multiplicity repariert (ersetzt durch v3.7.0)

- **requirement_text enthielt den Namen statt des Textes:** Das Makro `#getCleanText($elem.text)` gab z. B. bei *Vision* `"Vision"` aus statt *Why: We believe …*. Jetzt liest die neue Klasse `DataExtractionService.RequirementTextReader` das Tag **Text** des Requirement-Stereotyps direkt über `StereotypesHelper` und escaped den Text in Java für JSON. Ist kein Text lesbar, wird `""` exportiert, nie ein Ersatzwert. Das Feld steht jetzt bei jedem Requirement (bisher nur, wenn `$elem.text` gesetzt war).
- **Export war kein gültiges JSON:** Bei Properties, Ports und Value Properties stand in `multiplicity` wörtlich Template-Code (`$!txt.replaceAll(…)`), der Parser brach mit *Invalid \escape* ab. Jetzt werden `lower`/`upper` direkt ausgegeben (`-1` = `*`, wie es `SysmlV2Writer` bereits erwartet).
- Geändert sind nur diese zwei Stellen in `sysml_flat_export.vm` und `sysml_partial_export.vm`. Das Makro `#getCleanText` und alle anderen Felder bleiben unverändert.
- **Prüfen:** Modell vor und nach dem Update exportieren, dann `python tools/export_vergleich.py export_alt.json export_neu.json`. Erwartet: gültiges JSON, keine Unterschiede außerhalb von `requirement_text`/`multiplicity`, bei *Vision* Status `OK`.

## v3.6.1 – Plugin-Fenster verschwindet nicht mehr hinter CATIA (Export, Testlauf)

- **Ursache:** Das Plugin schrieb seine Statusmeldungen mit `GUILog.log(…)` in CATIAs Meldungsfenster. Diese Variante öffnet das Meldungsfenster bei jeder Meldung, dabei wird das CATIA-Hauptfenster aktiv und schiebt sich vor das Plugin-Fenster. Beim Export und im Testlauf kommen viele Meldungen (Export-Schritte, Senden, Warten bei Limits …).
- **Lösung:** Alle Meldungen laufen über die neue Klasse `core/CatiaLog`. Sie schreibt mit `log(text, false)` ins Meldungsfenster, also **ohne es zu öffnen**. Die Meldungen stehen weiterhin dort. Bietet eine CATIA-Version diese Variante nicht an, wird wie bisher `log(text)` benutzt.
- **Zusätzlich:** Wird das CATIA-Hauptfenster aktiv, holt sich das Plugin-Fenster jetzt auch kurz danach noch einmal nach vorn (nach 0,15 / 0,5 / 1,2 s), weil CATIA sich nach einem Export oft verzögert nach vorn holt. Das passiert nur, solange das CATIA-Hauptfenster aktiv ist und kein Menü offen ist: CATIA-Dialoge (Export, Fortschritt) und Kontextmenüs werden nicht verdeckt, CATIA behält den Fokus. Beim Start eines Testlaufs wird das Plugin-Fenster wieder aktiv.

## v3.6.0 – Testlauf: nur ID und Frage hochladen, nur ID, Frage und Antwort zurück

Bewertet wird in einer eigenen Excel-Tabelle. Das Plugin liefert deshalb nur noch, was dort hineinkopiert wird.

- **CSV mit den Fragen:** nur noch zwei Spalten, `id;question` (Vorlage angepasst). Ohne Kopfzeile gilt 1. Spalte = ID, 2. Spalte = Frage. Ältere Dateien mit `category`, `expected_answer`, `notes` funktionieren weiter, diese Spalten werden ignoriert.
- **Ergebnis des Testlaufs:** `runs/run_<datum-zeit>_<ki-modell>.csv` und `.xlsx` mit nur drei Spalten `id;question;answer`, **eine Datei pro KI-Modell** (bisher eine Datei für alle Modelle). Die .xlsx hat nur ein Blatt.
- **Gesamtprotokoll** `answers_log.csv/.xlsx`: Spalten `category`, `expected_answer`, `rating`, `rating_notes` entfernt. Alle Einstellungen, Tokens und Prüfsummen bleiben für die Nachvollziehbarkeit erhalten. Ein bestehendes Log mit den alten Spalten wird beim ersten Eintrag automatisch in `answers_log_old_<datum>.csv` umbenannt.
- **Bestätigungsdialog** nennt jetzt die Anzahl der Fragen (ohne Kategorien) und wohin das Ergebnis geschrieben wird. Er ist eine eigene Methode (`suiteForm`), damit das Handbuch-Bild `test-suite-confirm.png` jetzt ebenfalls von `tools/docs-screenshots` erzeugt wird.
- Handbuch-Bilder `test-suite-confirm.png`, `test-suite-running.png`, `test-suite-finished.png` neu erzeugt.

## v3.5.2 – Fenster bleibt vor CATIA, Einstellungen ganz sichtbar, ein SysML-v2-Format

- **Fenster verschwand hinter CATIA:** Seit 3.5.1 ist das Plugin-Fenster ein eigenes Fenster mit Minimieren und Maximieren. Beim Export (und bei jedem Klick in CATIA) holte sich CATIA den Vordergrund, das Plugin lag dahinter und musste über die Taskleiste zurückgeholt werden. Jetzt bleibt es vor CATIA wie ein Dialog, der zu CATIA gehört: Wird CATIA aktiv, kommt das Fenster wieder nach vorn, ohne CATIA den Fokus zu nehmen. Nach dem Export ist es wieder aktiv. Andere Programme verdeckt es nicht; ein selbst minimiertes Fenster bleibt minimiert.
- **Nur noch ein SysML-v2-Format:** Das Format *SysML v2 (converted from v1)* ist entfernt. Für SysML v2 gibt es nur noch **SysML v2 model (CATIA export)**, also das SysML-v2-Modell selbst. War das alte Format gespeichert, startet das Fenster mit *SysML v1 (JSON export)*. Ältere Messungen mit dem alten Format stehen im Log weiter als `export_format = sysml_v2_text`.
- **Einstellungen beim Öffnen ganz sichtbar:** Kopfzeile und Einstellungen stehen vollständig da, darunter die Schnellfragen (so weit Platz ist) und ein kleinerer Chat (mindestens etwa 160 Pixel). Das Fenster bleibt innerhalb des Bildschirms; die Trennlinie lässt sich weiter verschieben. Die bisher gespeicherte Fenstergröße wird einmal verworfen.

## v3.5.1 – Testlauf zuverlässig stoppen, Fenster passt auf den Laptop

- **Fenster passt auf den Bildschirm:** Bisher war das Fenster fest 800 × 900 Pixel groß. Auf Laptops mit Windows-Skalierung ragte es über den unteren Rand, Chat und Eingabefeld waren nicht zu sehen. Jetzt richtet sich die Größe nach dem freien Bildschirm (ohne Taskleiste). Größe und Position werden gespeichert, aber nur wiederhergestellt, wenn sie ganz auf den aktuellen Bildschirm passen.
- **Run test suite… ohne vorherigen Export:** Der Knopf ist nicht mehr grau, solange kein Export vorliegt. Ein Klick fragt *Export now … and then choose the test cases?*; mit *Yes* exportiert das Plugin den eingestellten Context und öffnet danach die Dateiauswahl für die CSV. *Send* bleibt bis zum Export gesperrt.
- **Ganzes Modell viel kleiner:** Der Export ließ die Einheitenbibliotheken **ISO-80000** und **QUDV** bisher drin (sie liegen in jedem SysML-Projekt von CATIA). Beim Babyphone-Modell waren das über 21 000 Bibliothekselemente gegenüber etwa 2 200 eigenen; der Export kam auf 2,8 Mio. Tokens und passte in kein Gemini-Modell. Beide Bibliotheken werden jetzt wie die SysML- und UML-Bibliotheken weggelassen. Neue `export_sha` – Exporte vor und nach 3.5.1 nicht direkt vergleichen.
- **Testlauf prüft die Größe vorher:** Passen die Modelldaten nicht in das Eingabelimit eines KI-Modells, überspringt der Testlauf dieses Modell, ohne Fragen zu senden. Scheitert eine Frage trotzdem an der Größe, werden die übrigen Fragen für dieses Modell übersprungen statt einzeln zu scheitern.
- **Testlauf mit Flash-Lite hing minutenlang:** Vor jeder Frage versuchte das Plugin, das Modell hochzuladen (*Upload model once*). Im Free Tier lehnt Google das für Flash-Lite mit HTTP 429 ab. Der Testlauf behandelte das wie ein Minutenlimit und wartete pro Frage bis zu 5 × 120 s, bevor er die Frage doch ohne Upload schickte; im Chat (kürzere Wartezeit) kam deshalb eine Antwort, im Testlauf scheinbar nichts. Jetzt: Meldet Google ein Kontingent von 0, versucht das Plugin den Upload für dieses KI-Modell nicht mehr (bis *Resend model*) und schickt das Modell sofort mit der Frage. Bei einem gewöhnlichen Minutenlimit wartet der Upload höchstens einmal 30 s.
- **Schnellfragen = Fragenkatalog:** Die bisherigen Vorlagen sind durch die acht Fragen A-01 … D-02 des Fragenkatalogs ersetzt (je zwei für Information Retrieval, Structural Reasoning, Semantic Reasoning, Uncertainty). Es gibt nur noch einen Satz; ist ein Element ausgewählt (*Selected element + surroundings*), wird sein Name in `<requirement ID>` bzw. `<component>` eingesetzt. Die Warnung vor nicht ausgefüllten Platzhaltern erkennt jetzt auch lange Platzhalter (bis 100 Zeichen).
- **Modell zu groß fürs Minutenlimit:** Meldet Google bei HTTP 429, dass das Minutenkontingent für Eingabe-Tokens kleiner ist als eine einzelne Anfrage (z. B. ganzes Modell mit 334.000 Tokens bei Flash-Lite ohne Upload), bricht das Plugin sofort mit einer klaren Meldung ab, statt minutenlang zu warten; im Testlauf werden die übrigen Fragen dieses KI-Modells übersprungen.
- **Überlastung im Testlauf:** Bei „high demand“ (HTTP 503) versucht der Testlauf es bis zu 8-mal (zusammen etwa 3 Minuten), der Chat weiterhin 3-mal.
- **Modellnamen prüfen:** Vor dem Testlauf fragt das Plugin jedes KI-Modell bei Google ab. Ein unbekannter Name (z. B. `gemini-3.5`) wird übersprungen und gemeldet, statt dass jede Frage mit HTTP 404 scheitert.
- **Token-Schätzung realistischer:** Die Schätzung in der Statuszeile (*~… tokens*) rechnet mit 2 statt 4 Zeichen pro Token (gemessen: JSON-Export 1,98, SysML-v2-Text 1,83). Die Spalte `export_tokens_est` im Log ist dadurch ab 3.5.1 etwa doppelt so groß wie vorher; maßgeblich bleibt `export_tokens_exact`.
- **INSTALL.md:** Menüeintrag *Ask AI…* statt der alten Einträge (Text und Bild `start-03-context-menu.png`), Fenster öffnet ohne Export, Hinweise zu Minutenlimit, Live-Status, HTTP 404 und 503.
- **Live-Status:** Rechts neben *Your question:* zeigt das Plugin mit Uhrzeit, was es gerade tut (z. B. *Question 2/5 (A-02) …*, *Uploading model …*, *per-minute rate limit, waiting 45 s*). Bisher standen Wartezeiten nur im CATIA-Log, ein Testlauf wirkte dann minutenlang eingefroren.
- **Minimieren, Maximieren, Schließen:** Das Fenster ist jetzt ein eigenes Programmfenster mit allen drei Knöpfen und eigenem Eintrag in der Taskleiste. Bisher hing es als Dialog am CATIA-Fenster und hatte nur *Schließen*. Folge: Klickt man in CATIA, kann das Fenster dahinter liegen; über die Taskleiste kommt es zurück.
- **Verschiebbare Trennlinie** zwischen Einstellungen und Chat; die Pfeile auf der Linie klappen die Einstellungen ein und aus. Die Einstellungen sind scrollbar.

- **Stop kam manchmal nicht an:** Jede neue Anfrage setzte den Abbruch zurück. Klickte man *Stop test run* zwischen zwei Testfällen, lief die nächste Frage trotzdem komplett durch (mit Upload und Wartezeiten bei Limits bis zu mehreren Minuten), obwohl der Knopf *Stopping…* zeigte. Der Abbruch wird jetzt nur noch beim Start einer neuen Frage bzw. eines neuen Testlaufs zurückgesetzt.
- **Send wird im Testlauf zu Stop:** Bisher war *Send* während des Laufs grau (*Busy…*), gestoppt werden konnte nur oben über *Stop test run*. Jetzt stoppt auch der Knopf unten den Lauf. Enter im Eingabefeld stoppt ihn nicht.
- Im Chat erscheint sofort *Stopping the test run …*.
- Beim Schließen des Fensters wird auch die gerade laufende Anfrage abgebrochen, nicht nur der Testlauf.
- **Trennlinie passt sich an:** Nach dem Export werden die Schnellfragen höher; die Trennlinie rückt jetzt automatisch nach, damit sie ganz zu sehen sind (für den Chat bleiben mindestens etwa 220 Pixel). Hat man die Linie selbst gezogen, bleibt sie. Die Einstellungen folgen der Fensterbreite und scrollen nur senkrecht (vorher erschien bei schmalem Fenster ein waagrechter Rollbalken).
- **Handbuch:** Fensterbilder neu (Trennlinie, Live-Status, Minimieren/Maximieren, *Stop* im Testlauf), neue Bilder `test-suite-running.png` und `test-suite-export-confirm.png`, Nummern 29 (Trennlinie) und 30 (Live-Status) in Kapitel 2. Die Bilder lassen sich mit `tools/docs-screenshots/make-screenshots.sh` ohne CATIA neu erzeugen.
- Log: `plugin_version = 3.5.1-ws2627`, sonst unverändert. `plugin.xml` auf 3.5.1 (stand noch auf 3.4).

## v3.5 – Export per Knopf, ein Menüeintrag

- **Export erst per Knopf:** Das Fenster exportiert beim Öffnen nichts mehr. Erst *Context* und *Format* wählen, dann **Export model** klicken. Nach dem ersten Export heißt der Knopf wieder **Resend model**. Wird *Context* oder *Depth* danach geändert, steht in der Statuszeile *Context changed – click 'Export model'*; *Send* und *Run test suite…* sind bis zum neuen Export gesperrt, damit das Protokoll zum gesendeten Modell passt. Der Wechsel zwischen *SysML v1 (JSON export)* und *SysML v2 (converted from v1)* braucht weiterhin keinen neuen Export.
- **Ein Menüeintrag „Ask AI…“** statt „Ask AI about the model…“, „Ask AI about this element…“ und „Ask AI about the selected element…“ (Rechtsklick und Menüleiste). Das angeklickte bzw. markierte Element wird mitgegeben und ist unter *Context* wählbar. Voreingestellt ist der zuletzt benutzte Context.
- **Fester Fenstertitel** „SysML AI Q&A“; er hing bisher vom Menüeintrag ab und stimmte nach einem Context-Wechsel nicht mehr.
- **Context ohne ausgewähltes Element:** *Selected element + surroundings* ist grau statt unsichtbar, beim Darüberfahren steht der Grund. Neuer Knopf **Take CATIA selection** übernimmt das in CATIA markierte Element, ohne das Fenster neu zu öffnen.
- Log unverändert (neue `plugin_version`). Die Fensterbilder im Handbuch sind neu; die Menübilder `start-03-context-menu.png` und `start-04-menu-bar.png` zeigen noch die alten Einträge.

## v3.4 – SysML-v2-Modelle aus CATIA

- Neues Format **SysML v2 model (CATIA export)** für SysML-v2-Projekte: Das Plugin schickt die `.sysml`-Dateien, die CATIA selbst exportiert (*File → Export To → SysML v2 Textual Notation*). Knöpfe **Export in CATIA…** (öffnet den Export von CATIA) und **Files…** (Dateien oder Ordner wählen); **Resend model** liest die Dateien neu.
- Eigener System-Prompt (`System_Prompt_v2_native.md`), ID-Check über qualifizierte Namen, Schnellfragen aus dem SysML-v2-Text, Kennzahlen (Deklarationen, Beziehungen) in der Statuszeile.
- Das bisherige v2-Format heißt jetzt **SysML v2 (converted from v1)**.
- Findet der Export in einem Projekt keine SysML-v1-Elemente, weist das Plugin auf das neue Format hin.
- Log: `export_format = sysml_v2_native`, `scope = SYSML_V2_FILES`.
- Automatisches Release: GitHub baut das Plugin nach jedem Push und veröffentlicht es als neuestes Release (`.github/workflows/release.yml`). Kompiliert wird gegen die CATIA-Signaturen in `ci/catia-stubs`, erzeugt mit `tools/update-catia-stubs.bat`.

## v3.3.1 – Tokens und alle Einstellungen im Log

- Neue Spalten: `total_tokens` (insgesamt verbrauchte Tokens laut Google), `tool_tokens` (Google-Suche) sowie die bisher fehlenden Einstellungen `allow_fallback`, `upload_once`, `mention_focus`, `repetitions_set`, `pause_s`, `relation_depth`, `neighbour_depth`.
- Excel: Token-Spalten (Eingabe, Antwort, Denken, gesamt) sind vorne sichtbar; neues Blatt **Tokens** mit Summen je Modell und insgesamt. Unbekannte Werte sind leer statt `-1`.
- Im Chat steht hinter jeder Antwort zusätzlich die Gesamtzahl der Tokens.
- Ein vorhandenes `answers_log.csv` mit den alten Spalten wird wieder zu `answers_log_old_<Datum-Uhrzeit>.csv` umbenannt (plus `.xlsx`).

## v3.3 – Umsetzung des Lastenhefts V0.1

Zuordnung jeder Anforderung zur Umsetzung: [`docs/LASTENHEFT_ABDECKUNG.md`](docs/LASTENHEFT_ABDECKUNG.md).

- **Umfang (FR1):** neu *Selected packages / elements* mit **Choose…** (Modellbaum, Mehrfachauswahl). Bei *Selected element + surroundings* ist die Tiefe einstellbar (**Depth: relations / neighbours**).
- **SysML v2 (FR7):** **Format** *SysML v2 (textual notation)* schreibt dasselbe Modell in SysML-v2-Notation (eigener System-Prompt, IDs als Kurznamen). Beschreibung beider Formate: [`docs/EXPORTFORMATE.md`](docs/EXPORTFORMATE.md).
- **Größe (FR2):** exakte Tokenzahl der Modelldaten für das gewählte KI-Modell; Warnung, wenn das Eingabelimit überschritten wird.
- **Transparenz (FR3, NFR3):** **Show request…** zeigt und speichert genau, was gesendet wird. Das ausgewählte Element wird nur noch mit *Mention selected element* gesendet.
- **System-Prompt (FR9):** **System prompt…** zum Ansehen und Ändern je Format; eigene Fassungen liegen in `Dokumente\SysML-AI-QA\prompts`.
- **Abbrechen (NFR4):** *Send* wird während einer Anfrage zu **Stop**; *Stop test run* bricht auch die laufende Anfrage ab.
- **Fehlermeldungen (FR12):** konkrete Meldungen bei nicht erreichbarer API, zu großem Export und leerer Antwort (leere Antworten zählen nicht mehr als Erfolg).
- **Sprache (NFR5):** „Answer in the language of the question“ ist aus dem Standard-Prompt entfernt. Neue `system_prompt_sha` – Ergebnisse vor und nach 3.3 nicht direkt vergleichen.
- **Log (FR11):** neue Spalten `system_prompt_source`, `export_format`, `export_scope_detail`, `export_tokens_est`, `export_tokens_exact`, `previous_turns`, `user_message`. Ein altes `answers_log.csv` wird umbenannt (`_old_…`), es geht nichts verloren.
- Handbuch mit neuen Bildern auf Stand 3.3 gebracht (alle Bedienelemente nummeriert, neue Abschnitte „Umfang und Format wählen“ und „Sehen und ändern, was gesendet wird“).
- Eine unveränderte installierte Standardfassung des System-Prompts zählt als `default` (nicht als `installed`).
- Nicht in CATIA getestet, sondern gegen nachgebildete CATIA-Schnittstellen kompiliert und mit simuliertem Gemini-Server geprüft.

## v3.2.1 – Fenster nicht mehr immer im Vordergrund

- Chat-Fenster und API-Key-Fenster waren „always on top“ und lagen über allen Programmen, auch bei minimiertem CATIA. Jetzt gehören sie zum CATIA-Hauptfenster: Sie bleiben über CATIA (man kann weiter im Modell klicken), werden mit CATIA minimiert und liegen nicht mehr über anderen Programmen.
- Dafür haben die Fenster keinen eigenen Minimieren-Knopf und keinen eigenen Eintrag in der Taskleiste mehr.

## v3.2 – Antwortstil entfernt

- Die Auswahl **Answer style (Basic/Expert)** ist entfernt: Für die Evaluation gibt es nur noch einen System-Prompt. Die Einstellungen sind neu angeordnet (Thinking neben AI model, Repetitions in der Evaluation-Zeile).
- Eine ältere `prompts/System_Prompt.md` mit dem Platzhalter `{answerStyle}` funktioniert weiter, der Platzhalter wird entfernt.
- Log: Spalte `detail_level` entfällt. Ein vorhandenes `answers_log.csv` mit den alten Spalten wird beim ersten Eintrag zu `answers_log_old_<Datum-Uhrzeit>.csv` umbenannt (plus `.xlsx`); es geht nichts verloren.
- Der System-Prompt ist dadurch ein anderer (neue `system_prompt_sha`) – Ergebnisse vor und nach v3.2 nicht direkt vergleichen.
- Das Bild `docs/images/settings-numbered.png` im Handbuch zeigt noch den alten Stand.

## Was ist neu

| Vorher | Jetzt |
|---|---|
| Rechtsklick → Untermenü → „Element View“ / „Model View“, danach RUN mit festem Prompt | Rechtsklick → **„Ask AI (SysML AI Q&A)“ → „Ask AI about the model…“**, oder Menüleiste **„Ask AI“**; Frage frei eintippen |
| Alter Projektname, Paket und Plugin-ID | Name **SysML AI Q&A**, Paket `de.hm.sysmlaiqa`, Plugin-ID `de.hm.sysmlaiqa.plugin`, JAR `sysml-ai-qa.jar`. API-Key und Einstellungen werden beim ersten Start übernommen, die alte Installation verschiebt `install.bat` ins Backup |
| 4 feste Prompt-Dateien (Basic/Expert × Element/Model View) | 1 editierbarer System-Prompt `prompts/System_Prompt.md` + eigene Frage (ab v3.2 ohne Antwortstil Basic/Expert) |
| Auch „Model View“ exportierte nur einen Ausschnitt (Tiefe 5) | Standard: **ganzes Modell** (`sysml_flat_export.vm`); Ausschnitt optional wählbar |
| Einstellungen verteilt (Tools → Settings), Modell/Temperatur fest im Code | **Alles in einem Fenster**: Modell, Kontext, Temperatur, Max Tokens, Grounding, neuer Chat pro Frage, Fallback |
| Grounding standardmäßig an, erzwingt `gemini-2.5-flash-lite` | Grounding standardmäßig **aus**, erzwingt kein Modell |
| Stiller Wechsel auf andere Modelle bei Überlastung | Nur wenn „Fallback model“ angehakt; antwortendes Modell wird immer angezeigt |
| – | **Schnellfragen** nach den Kategorien A–D der Aufgabenstellung, als Vorlagen mit Platzhaltern (`<add requirement>`, `<add element>`); bei „Ask AI about this element…“ ist das ausgewählte Element bzw. Requirement schon eingesetzt |
| – | **„Ask AI about this element…“**: Fragen zu einem Element, nur Element + Umgebung wird exportiert (kleiner, schneller); auch im Tools-Menü („…selected element…“, nimmt die aktuelle Auswahl) |
| – | **Thinking**: Denktiefe des Modells einstellbar (Model default / Minimal / Low / Medium / High) – weniger = schneller; wird geloggt |
| – | **Evaluations-Log** mit vollständigem Versuchsaufbau (Prüfsummen von Prompt, Export, Antwort; Archiv) in `Dokumente/SysML-AI-QA/` |
| – | **Testläufe aus CSV** („Run test suite…“), auch für mehrere Modelle nacheinander, mit Pause gegen Rate-Limits |
| – | **Wiederholungen** pro Frage (Konsistenz-Messung) |
| – | **ID-Check**: KI nennt Element-IDs, Plugin erkennt erfundene IDs |
| Modell wurde bei jeder Frage komplett mitgeschickt | **„Upload model once“**: Modell einmal als Gemini-Cache hochladen, danach nur Fragen; **„Resend model“** exportiert neu und lädt neu hoch |
| Feste Pause / Abbruch bei Rate-Limit | Automatisches Warten genau so lange wie Google verlangt; Tageslimit wird erkannt |
| Log zeigte nur die angefragte Modell-ID | Log zeigt auch die **tatsächliche Modellversion** (Google leitet z. B. `gemini-3.5-flash` auf `gemini-3.6-flash` um) |
| Standardmodell `gemini-3.5-flash` | Vorschlagsliste aktualisiert: `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite` (Stand Okt. 2026; „Refresh“ zeigt die echte Liste) |
| – | „Refresh“ lädt alle für den API-Key verfügbaren Gemini-Modelle (für den Vergleich der Modellgrößen) |

## Geänderte Dateien
- `ui/ExplanationDialog.java` – neues Fenster (komplett neu)
- `ui/ShowExplanationAction.java`, `core/MenuConfigurator.java`, `core/SysmlAiQaPlugin.java` – ein Menüeintrag, neue Einstellungs-Keys
- `ui/SettingsDialog.java` – nur noch API-Key
- `api/GeminiExplanationService.java`, `api/ExplanationService.java`, `api/PromptLoader.java` – überarbeitet
- `api/AskSettings.java`, `api/EvaluationLog.java` – neu
- `api/Evaluation.java`, `api/EvaluationRecord.java`, `api/ModelExport.java`, `api/IdChecker.java`, `api/TestSuite.java`, `api/Hashing.java` – neu (Evaluation)
- `evaluation/README.md`, `evaluation/testcases_template.csv` – Anleitung und Vorlage für Testfälle
- `data_extraction/DataExtractionService.java` – `exportModel(...)` mit Scope ganzes Modell / Umgebung
- `resources/System_Prompt.md` – neuer System-Prompt (ersetzt die 4 festen Prompt-Dateien); der alte Installer-Ordner `installer/` wurde entfernt, installiert wird mit `install.bat`

## Evaluation
Siehe [`evaluation/README.md`](evaluation/README.md).

## Installieren
Ausführliche Anleitung: [`INSTALL.md`](INSTALL.md).

- **Nutzer:** fertiges Paket `SysML-AI-QA_v….zip` (GitHub → Releases) entpacken → CATIA schließen → `install.bat` doppelklicken. Kein Java nötig.
- **Entwickler:** `update.bat` (neuester Stand von GitHub) oder `build.bat` (eigener Ordner). Beide brauchen ein JDK 17+, bauen die JAR, legen das Paket für Nutzer unter `dist\` ab und installieren es mit `install.ps1`.

## Offene Punkte / Risiken
- **Nur gegen Platzhalter-Klassen kompiliert**, nicht in CATIA getestet. Das Build-Skript wurde mit PowerShell 7 gegen eine nachgebaute CATIA-Ordnerstruktur getestet, nicht auf Windows.
- Beim ersten Start nach dem Update wird Grounding einmalig ausgeschaltet (die alte Version hatte „an“ gespeichert).
- **Größe**: Das ganze Modell kann > 100 000 Tokens haben. Free-Tier-Limits (Tokens pro Minute) können zu HTTP 429 führen.
- **Cache**: Ob gecachte Tokens im Free Tier auf das Limit „Tokens pro Minute“ angerechnet werden, ist in Googles Doku nicht eindeutig – im Log (`cached_tokens`, `rate_limit_wait_s`) prüfen. Laut Preisliste ist Caching im Free Tier nicht für alle Modelle verfügbar (Flash-Lite nicht); dann wird automatisch inline gesendet.
- **System-Prompt ist eine Versuchsvariable** – Änderungen an `System_Prompt.md` dokumentieren.
- SysML v2 ist noch nicht unterstützt.
- Die README-Aussage „Model View = gesamtes Modell“ war schon vorher falsch (es war ein Ausschnitt).
