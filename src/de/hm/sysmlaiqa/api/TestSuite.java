package de.hm.sysmlaiqa.api;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lädt Testfälle aus einer CSV-Datei (Trennzeichen ";" oder "," – wird automatisch erkannt).
 *
 * Es werden nur zwei Spalten gebraucht:
 *   id (test_id)        – z. B. A-01
 *   question (frage)    – PFLICHT
 * Mit Kopfzeile werden die Spalten über ihren Namen gefunden (Groß-/Kleinschreibung egal, deutsche Namen gehen
 * auch), weitere Spalten werden ignoriert. Ohne Kopfzeile gilt: 1. Spalte = ID, 2. Spalte = Frage
 * (bei nur einer Spalte: Frage, die ID wird T01, T02 … vergeben).
 * Zeilen ohne Frage oder mit "#" am Anfang der ID werden übersprungen.
 */
public class TestSuite {

    public static class TestCase {
        public final String id;
        public final String question;

        public TestCase(String id, String question) {
            this.id = id;
            this.question = question;
        }
    }

    public final File file;
    public final List<TestCase> cases;

    private TestSuite(File file, List<TestCase> cases) {
        this.file = file;
        this.cases = cases;
    }

    public static TestSuite load(File f) throws IOException {
        String text = Files.readString(f.toPath(), StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        String firstLine = text.contains("\n") ? text.substring(0, text.indexOf('\n')) : text;
        char delim = count(firstLine, ';') >= count(firstLine, ',') ? ';' : ',';

        List<List<String>> rows = parseCsv(text, delim);
        if (rows.isEmpty()) throw new IOException("The file is empty.");

        Map<String, Integer> col = new LinkedHashMap<>();
        List<String> header = rows.get(0);
        for (int i = 0; i < header.size(); i++) {
            String h = normalize(header.get(i));
            col.putIfAbsent(h, i);
        }
        int qCol = find(col, "question", "frage", "questions", "fragen");
        int idCol = find(col, "id", "test_id", "testid", "testfall", "nr", "no");
        int firstData = 1;
        if (qCol < 0) {
            // Keine erkennbare Kopfzeile: 1. Spalte = ID, 2. Spalte = Frage (eine Spalte = nur Frage)
            boolean twoCols = header.size() >= 2;
            idCol = twoCols ? 0 : -1;
            qCol = twoCols ? 1 : 0;
            firstData = 0;
        }

        List<TestCase> cases = new ArrayList<>();
        for (int r = firstData; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String q = get(row, qCol);
            String id = get(row, idCol);
            if (q.isBlank() || id.startsWith("#")) continue;
            if (id.isBlank()) id = "T" + String.format("%02d", cases.size() + 1);
            cases.add(new TestCase(id, q));
        }
        if (cases.isEmpty()) throw new IOException("No questions found. Expected columns: id;question");
        return new TestSuite(f, cases);
    }

    private static String normalize(String h) {
        return h.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
    }

    private static int find(Map<String, Integer> col, String... names) {
        for (String n : names) if (col.containsKey(n)) return col.get(n);
        return -1;
    }

    private static String get(List<String> row, int idx) {
        return (idx < 0 || idx >= row.size()) ? "" : row.get(idx).trim();
    }

    private static int count(String s, char c) {
        int n = 0;
        for (char x : s.toCharArray()) if (x == c) n++;
        return n;
    }

    /** CSV-Parser mit Anführungszeichen, "" als Escape und Zeilenumbrüchen in Feldern. */
    static List<List<String>> parseCsv(String text, char delim) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else inQuotes = false;
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == delim) {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(field.toString());
                field.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) rows.add(row);
                row = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }
}
