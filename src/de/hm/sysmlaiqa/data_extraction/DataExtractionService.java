package de.hm.sysmlaiqa.data_extraction;

import com.nomagic.magicdraw.core.Application;
import com.nomagic.magicdraw.core.Project;
import com.nomagic.magicdraw.core.GUILog;
import de.hm.sysmlaiqa.core.CatiaLog;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Element;
import com.nomagic.magicdraw.plugins.Plugin;
import com.nomagic.magicdraw.plugins.PluginDescriptor;
import com.nomagic.magicdraw.plugins.PluginUtils;

import com.nomagic.magicreport.engine.ITemplateEngine;
import com.nomagic.magicreport.engine.velocity.TextEngine;
import com.nomagic.magicreport.Template;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class DataExtractionService {

    private static final String PLUGIN_ID = "de.hm.sysmlaiqa.plugin";
    private static final String DATA_EXTRACTION_DIR = "data_extraction";
    private static final String TEMPLATE_NAME_PARTIAL = "sysml_partial_export.vm";
    private static final String TARGET_SUBDIR = "exports";

    /** Ordner für temporäre Modell-Exporte (beschreibbar ohne Administratorrechte). Beim Schließen von CATIA geleert. */
    public static File getExportDirectory() {
        return new File(de.hm.sysmlaiqa.api.EvaluationLog.getBaseDir(), TARGET_SUBDIR);
    }

    private static final String TEMPLATE_NAME_FULL = "sysml_flat_export.vm";

    /** Welcher Teil des Modells an die KI geht. */
    public enum Scope {
        /** Gesamtes Primärmodell (ohne SysML/UML-Bibliotheken) – Standard. */
        FULL_MODEL,
        /** Ausgewählte Pakete oder Elemente, jeweils mit allem, was sie enthalten (FR1.2). */
        SELECTION,
        /** Nur das ausgewählte Element plus Umgebung mit einstellbarer Tiefe (FR1.3). */
        FOCUS_NEIGHBOURHOOD
    }

    /** Standardtiefen der Element-Umgebung (wie bisher fest eingestellt). */
    public static final int DEFAULT_RELATION_DEPTH = 5;
    public static final int DEFAULT_SIBLING_DEPTH = 3;

    /** Ältere Aufrufe: ganzes Modell bzw. Umgebung mit Standardtiefe. */
    public static File exportModel(Project currentProject, Element focusElement, Scope scope) {
        return exportModel(currentProject, focusElement, scope, null, DEFAULT_RELATION_DEPTH, DEFAULT_SIBLING_DEPTH);
    }

    /**
     * Entfernt Elemente, deren Besitzer (direkt oder indirekt) ebenfalls ausgewählt ist –
     * sonst stünden sie doppelt im Export.
     */
    public static java.util.List<Element> topLevelRoots(java.util.Collection<Element> selection) {
        java.util.Set<Element> set = new java.util.LinkedHashSet<>(selection);
        java.util.List<Element> out = new java.util.ArrayList<>();
        for (Element e : set) {
            boolean nested = false;
            for (Element o = e.getOwner(); o != null; o = o.getOwner()) {
                if (set.contains(o)) { nested = true; break; }
            }
            if (!nested) out.add(e);
        }
        return out;
    }

    /**
     * Exportiert Modelldaten als JSON-Datei.
     *
     * @param currentProject Das aktuell geöffnete Projekt.
     * @param focusElement   Ausgewähltes Element (nur für FOCUS_NEIGHBOURHOOD nötig, sonst ignoriert).
     * @param scope          FULL_MODEL, SELECTION oder FOCUS_NEIGHBOURHOOD.
     * @param roots          bei SELECTION: die ausgewählten Pakete/Elemente
     * @param relationDepth  bei FOCUS_NEIGHBOURHOOD: wie viele Beziehungsschritte vom Element aus verfolgt werden
     * @param siblingDepth   bei FOCUS_NEIGHBOURHOOD: über wie viele Besitzer-Ebenen Nachbarelemente gesammelt werden
     * @return die erzeugte Datei oder null bei einem Fehler.
     */
    public static File exportModel(Project currentProject, Element focusElement, Scope scope,
                                   java.util.List<Element> roots, int relationDepth, int siblingDepth) {
        // Meldungen gehen über CatiaLog: ohne das Meldungsfenster zu öffnen (sonst schiebt sich CATIA vor das Plugin-Fenster)
        GUILog log = Application.getInstance().getGUILog();

        if (currentProject == null) {
            CatiaLog.log("[DataExtractionService] Error: no active project.");
            return null;
        }
        if (scope == Scope.FOCUS_NEIGHBOURHOOD && focusElement == null) {
            CatiaLog.log("[DataExtractionService] No element selected - exporting the whole model instead.");
            scope = Scope.FULL_MODEL;
        }
        if (scope == Scope.SELECTION && (roots == null || roots.isEmpty())) {
            CatiaLog.log("[DataExtractionService] Nothing selected - exporting the whole model instead.");
            scope = Scope.FULL_MODEL;
        }

        try {
            File baseDir = getBaseDirectory(currentProject);
            boolean full = scope != Scope.FOCUS_NEIGHBOURHOOD;   // SELECTION nutzt das Flat-Template mit Startelementen
            String selectedTemplate = full ? TEMPLATE_NAME_FULL : TEMPLATE_NAME_PARTIAL;
            CatiaLog.log("[DataExtractionService] Starting JSON export (" + scope + ", Template " + selectedTemplate + ")");

            File templateFile = new File(baseDir, DATA_EXTRACTION_DIR + File.separator + selectedTemplate);
            if (!templateFile.exists()) {
                CatiaLog.log("[DataExtractionService] Error: template not found: " + templateFile.getAbsolutePath());
                return null;
            }

            // Exporte in den Benutzerordner schreiben (Dokumente/SysML-AI-QA/exports):
            // Der Plugin-Ordner liegt oft unter C:\Program Files und ist ohne Administratorrechte schreibgeschützt.
            File targetDir = getExportDirectory();
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                CatiaLog.log("[DataExtractionService] Error: could not create folder: " + targetDir.getAbsolutePath());
                return null;
            }

            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String kind = scope == Scope.FULL_MODEL ? "full_" : scope == Scope.SELECTION ? "selection_" : "focus_";
            File outputFile = new File(targetDir, "export_" + kind + timestamp + ".json");

            ITemplateEngine engine = new TextEngine();
            try {
                engine.addContext("project", currentProject);
                engine.addContext("stringUtil", new StringCleaner());
                engine.addContext("reqUtil", new RequirementTextReader());
                engine.addContext("debugUtil", new DebugLogger(log));

                if (scope == Scope.FULL_MODEL) {
                    // Kein "element" im Kontext -> das Flat-Template läuft über das gesamte Primärmodell.
                    CatiaLog.log("[DataExtractionService] Scope: whole model");
                } else if (scope == Scope.SELECTION) {
                    java.util.List<Element> top = topLevelRoots(roots);
                    engine.addContext("roots", top);
                    CatiaLog.log("[DataExtractionService] Scope: " + top.size() + " selected package(s)/element(s)");
                } else {
                    engine.addContext("centerElement", focusElement);
                    engine.addContext("maxDependencyDepth", Math.max(0, relationDepth));
                    engine.addContext("maxSiblingDepth", Math.max(0, siblingDepth));
                    engine.addContext("maxSiblingOwnedDepth", 0);
                    CatiaLog.log("[DataExtractionService] Scope: surroundings of " + focusElement.getHumanName());
                }

                Template template = engine.createTemplate(templateFile, outputFile);
                engine.setProperty("input.encoding", "UTF-8");
                engine.setProperty("output.encoding", "UTF-8");
                engine.evaluate(template);

                CatiaLog.log("[DataExtractionService] Done: " + outputFile.getAbsolutePath()
                        + " (" + String.format("%.2f", outputFile.length() / 1024.0) + " KB)");
            } finally {
                engine.destroy();
            }
            return outputFile;

        } catch (Exception e) {
            CatiaLog.log("[DataExtractionService] Export error: " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Ermittelt das Verzeichnis, in dem der Ordner 'data_extraction' liegt.
     * Priorität: 1. Plugin-Verzeichnis, 2. Projektverzeichnis, 3. Arbeitsverzeichnis.
     */
    private static File getBaseDirectory(Project project) {
        // 1. Versuche das Plugin-Verzeichnis zu ermitteln
        // Der einzig offizielle Weg ist ueber PluginUtils.getPlugins() zu iterieren.
        try {
            for (Plugin plugin : PluginUtils.getPlugins()) {
                PluginDescriptor descriptor = plugin.getDescriptor();
                if (descriptor != null && PLUGIN_ID.equals(descriptor.getID())) {
                    return descriptor.getPluginDirectory();
                }
            }
        } catch (Throwable t) {
            // Ignoriere Fehler
        }

        // 2. Fallback: Projektverzeichnis des aktuell geöffneten Projekts
        if (project != null) {
            try {
                String fileName = project.getFileName();
                if (fileName != null && !fileName.isEmpty()) {
                    File projectFile = new File(fileName);
                    if (projectFile.exists()) {
                        return projectFile.getParentFile();
                    }
                }
            } catch (Exception e) {
                // Ignoriere Fehler
            }
        }

        // 3. Letzter Fallback: MagicDraw Arbeitsverzeichnis
        return new File(System.getProperty("user.dir"), "plugins" + File.separator + PLUGIN_ID);
    }

    /**
     * Hilfsmethode für Velocity: Bereinigt String von Zeilenumbrüchen und Tabs
     * Ersetzt diese durch einzelne Leerzeichen für saubere JSON-Ausgabe
     */
    public static class StringCleaner {
        /**
         * Entfernt Zeilenumbrüche (\n, \r) und Tabs durch Leerzeichen
         * Reduziert mehrfache Leerzeichen auf eines
         * Filtert auch Java-Objektreferenzen (@...)
         */
        public String cleanWhitespace(Object input) {
            if (input == null) {
                return "";
            }
            String text = input.toString();
            
            // Java-Objektreferenzen filtern
            if (text.contains("@") || text.contains("impl.")) {
                return "";
            }
            
            // Zeilenumbrüche und Tabs durch Leerzeichen ersetzen
            text = text.replace("\n", " ")   // Newline
                       .replace("\r", " ")   // Carriage Return
                       .replace("\t", " ");  // Tab
            
            // Mehrfache Leerzeichen auf eines reduzieren
            text = text.replaceAll(" +", " ");
            
            return text.trim();
        }
    }

    /**
     * Liest den Requirement-Text (Tag "Text" des Requirement-Stereotyps) direkt über die API.
     * Ersetzt im Template #getCleanText($elem.text): Das Makro lieferte den Elementnamen
     * statt des Textes (z. B. "Vision" statt "Why: We believe ...").
     * Gibt den Text bereits JSON-sicher escaped zurück. Ist kein Text lesbar, kommt ""
     * zurück - nie ein Ersatzwert wie der Name.
     * Verwendung im Template: "$reqUtil.text($elem)"
     */
    public static class RequirementTextReader {
        public String text(Object input) {
            if (!(input instanceof Element)) {
                return "";
            }
            Element element = (Element) input;
            try {
                for (com.nomagic.uml2.ext.magicdraw.mdprofiles.Stereotype st
                        : com.nomagic.uml2.ext.jmi.helpers.StereotypesHelper.getStereotypes(element)) {
                    java.util.List<?> values = com.nomagic.uml2.ext.jmi.helpers.StereotypesHelper
                            .getStereotypePropertyValue(element, st, "Text");
                    if (values != null && !values.isEmpty() && values.get(0) != null) {
                        return toJsonString(values.get(0).toString());
                    }
                }
            } catch (Throwable t) {
                // Export darf an dieser Stelle nie abbrechen: lieber leer als falsch
            }
            return "";
        }

        /** Entfernt HTML-Formatierung und Zeilenumbrüche, escaped für einen JSON-String. */
        private static String toJsonString(String raw) {
            String text = raw;
            if (text.trim().toLowerCase().startsWith("<html")) {
                text = text.replaceAll("(?s)<[^>]*>", " ")
                           .replace("&nbsp;", " ").replace("&quot;", "\"")
                           .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
            }
            text = text.replaceAll("\\s+", " ").trim();
            StringBuilder out = new StringBuilder(text.length() + 16);
            for (char c : text.toCharArray()) {
                if (c == '"' || c == '\\') {
                    out.append('\\').append(c);
                } else if (c < 0x20) {
                    out.append(' ');
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }
    }

    /**
     * Debug-Logger für Velocity-Templates: Gibt Meldungen in MagicDraw GUILog aus
     * Verwendung im Template: $debugUtil.log("Nachricht: " + $variable)
     */
    public static class DebugLogger {
        private final GUILog log;

        public DebugLogger(GUILog log) {
            this.log = log;
        }

        /**
         * Gibt eine Debug-Nachricht im GUILog aus
         * Prefix: [VELOCITY_DEBUG]
         */
        public String log(Object message) {
            if (message != null) {
                String msg = "[VELOCITY_DEBUG] " + message.toString();
                CatiaLog.log(msg);
                return "";  // Velocity erwartet Rückgabewert, gibt aber nichts aus
            }
            return "";
        }

        /**
         * Gibt einen Wert aus und gibt ihn weiter (für Inline-Nutzung)
         * Verwendung: $debugUtil.logAndReturn("label", $value)
         */
        public Object logAndReturn(String label, Object value) {
            if (value != null) {
                String msg = "[VELOCITY_DEBUG] " + label + ": " + value.toString();
                CatiaLog.log(msg);
            }
            return value;
        }

        /**
         * Gibt die Größe einer Collection aus
         */
        public int logSize(String label, java.util.Collection<?> collection) {
            int size = collection != null ? collection.size() : 0;
            CatiaLog.log("[VELOCITY_DEBUG] " + label + " size: " + size);
            return size;
        }
    }
}
