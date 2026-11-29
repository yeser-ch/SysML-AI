package de.hm.sysmlaiqa.api;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Protokolliert jede Frage/Antwort mit dem kompletten Versuchsaufbau.
 *
 * Ordner: Dokumente/SysML-AI-QA/
 *   answers_log.csv          – alle Antworten (Chat und Testläufe)
 *   answers_log.xlsx         – dieselben Daten formatiert für Excel (wird nach jeder Antwort neu erzeugt)
 *   runs/run_<id>_<modell>.csv/.xlsx – eine Datei pro Testlauf und KI-Modell, nur id;question;answer
 *                              (zum Herauskopieren in die eigene Bewertungstabelle)
 *   archive/prompts/<sha>.md – jeder verwendete System-Prompt im Wortlaut
 *   archive/exports/<sha>.json|.sysml – jeder verwendete Modell-Export (genau der übertragene Inhalt)
 *
 * CSV: Trennzeichen ";", UTF-8 mit BOM -> öffnet direkt in Excel.
 * Bewertet wird außerhalb des Plugins (eigene Excel-Tabelle). Das Gesamt-Log enthält deshalb keine Referenzantwort
 * und keine Bewertungsspalten, aber den kompletten Versuchsaufbau für die Reproduzierbarkeit.
 * Das Plugin hängt nur Zeilen an und liest die Dateien nie zurück – Zeilen/Dateien dürfen gelöscht werden.
 */
public final class EvaluationLog {

    static final String[] COLUMNS = {
            "run_id", "test_id", "repetition", "timestamp",
            "question", "answer",
            "model_requested", "model_used", "model_version", "success", "finish_reason",
            "temperature", "max_tokens", "thinking_level", "thinking_used", "grounding", "fresh_chat", "require_ids",
            "allow_fallback", "upload_once", "mention_focus", "repetitions_set", "pause_s", "scope",
            "relation_depth", "neighbour_depth",
            "focus_element", "system_prompt_sha", "system_prompt_source", "export_format", "export_scope_detail",
            "export_file", "export_sha", "export_kb",
            "export_elements", "export_relations", "export_tokens_est", "export_tokens_exact",
            "previous_turns", "user_message", "model_transfer", "prompt_tokens", "cached_tokens",
            "answer_tokens", "thoughts_tokens", "tool_tokens", "total_tokens", "duration_s", "rate_limit_wait_s",
            "ids_cited", "ids_found", "ids_unknown", "unknown_ids", "answer_sha", "plugin_version"
    };
    static final String HEADER = String.join(";", COLUMNS);

    /** Spalten der Datei eines Testlaufs: nur das, was in die eigene Bewertungstabelle kopiert wird. */
    static final String[] RUN_COLUMNS = {"id", "question", "answer"};
    static final String RUN_HEADER = String.join(";", RUN_COLUMNS);

    private EvaluationLog() { }

    public static File getBaseDir() {
        return new File(System.getProperty("user.home"), "Documents" + File.separator + "SysML-AI-QA");
    }

    public static File getLogFile() {
        return new File(getBaseDir(), "answers_log.csv");
    }

    /** Datei eines Testlaufs für ein KI-Modell, z. B. runs/run_20261129-143000_gemini-3.5-flash.csv */
    public static File newRunFile(String runId, String model) {
        String m = model == null ? "" : model.replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(getBaseDir(), "runs" + File.separator + "run_" + runId + (m.isEmpty() ? "" : "_" + m) + ".csv");
    }

    public static String newRunId() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
    }

    /**
     * Schreibt einen Datensatz ins Gesamt-Log und – falls angegeben – in die Datei des Testlaufs.
     * Ist eine Datei gesperrt (z. B. in Excel geöffnet), wird in eine Ersatzdatei "..._while-open.csv" geschrieben.
     *
     * @return Warnung für die Anzeige oder null, wenn alles normal gespeichert wurde
     */
    public static synchronized String append(EvaluationRecord r, File runFile) {
        StringBuilder warn = new StringBuilder();
        for (File f : runFile == null ? new File[]{getLogFile()} : new File[]{getLogFile(), runFile}) {
            boolean isRun = f == runFile;
            String header = isRun ? RUN_HEADER : HEADER;
            List<String> values = isRun ? r.runValues() : r.values();
            if (writeLine(f, header, values)) {
                // Lesbare Excel-Ansicht daneben neu erzeugen (die CSV bleibt die Rohdatenquelle)
                String xw = ExcelExport.writeFor(f);
                if (xw != null) warn.append(xw).append(' ');
                continue;
            }
            File alt = new File(f.getParentFile(), f.getName().replace(".csv", "_while-open.csv"));
            if (writeLine(alt, header, values)) {
                warn.append(f.getName()).append(" is open in another program – saved to ").append(alt.getName()).append(". ");
            } else {
                warn.append("Could not save to ").append(f.getName()).append(" (close it in Excel). ");
            }
        }
        return warn.length() == 0 ? null : warn.toString().trim();
    }

    /** Legt System-Prompt und Modell-Export einmalig im Archiv ab (Dateiname = Prüfsumme). */
    public static synchronized void archive(String systemPromptSha, String systemPrompt, ModelExport export) {
        try {
            File p = new File(getBaseDir(), "archive" + File.separator + "prompts" + File.separator + systemPromptSha + ".md");
            if (!p.exists()) {
                p.getParentFile().mkdirs();
                Files.writeString(p.toPath(), systemPrompt, StandardCharsets.UTF_8);
            }
            if (export != null) {
                File e = new File(getBaseDir(), "archive" + File.separator + "exports" + File.separator + export.sha + export.extension());
                if (!e.exists()) {
                    e.getParentFile().mkdirs();
                    Files.writeString(e.toPath(), export.content, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException ex) {
            System.err.println(de.hm.sysmlaiqa.core.SysmlAiQaPlugin.LOG_PREFIX + "Archiving failed: " + ex.getMessage());
        }
    }

    private static boolean writeLine(File f, String header, List<String> values) {
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            rotateIfOldFormat(f, header);
            boolean isNew = !f.exists();
            StringBuilder line = new StringBuilder();
            if (isNew) line.append('﻿').append(header).append("\r\n");
            for (int i = 0; i < values.size(); i++) {
                if (i > 0) line.append(';');
                line.append(csv(values.get(i)));
            }
            line.append("\r\n");
            Files.write(f.toPath(), line.toString().getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return true;
        } catch (IOException e) {
            System.err.println(de.hm.sysmlaiqa.core.SysmlAiQaPlugin.LOG_PREFIX + "Could not write log: " + e.getMessage());
            return false;
        }
    }

    /** Hat eine bestehende Datei andere Spalten (ältere Version), wird sie umbenannt statt vermischt. */
    private static void rotateIfOldFormat(File f, String header) throws IOException {
        if (!f.exists()) return;
        String first;
        try (java.io.BufferedReader br = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            first = br.readLine();
        }
        if (first == null) return;
        if (first.startsWith("﻿")) first = first.substring(1);
        if (!first.equals(header)) {
            File old = new File(f.getParentFile(), f.getName().replace(".csv", "_old_" + newRunId() + ".csv"));
            Files.move(f.toPath(), old.toPath());
            // Alte Zeilen bleiben erhalten – auch als lesbare Excel-Datei daneben
            ExcelExport.writeFor(old);
        }
    }

    private static String csv(String v) {
        if (v == null) return "";
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
