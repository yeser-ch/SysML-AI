package de.hm.sysmlaiqa.core;

import com.nomagic.magicdraw.core.Application;

import javax.swing.SwingUtilities;
import java.lang.reflect.Method;

/**
 * Meldungen ins CATIA-Meldungsfenster schreiben, OHNE das Fenster zu öffnen.
 *
 * GUILog.log(String) öffnet bzw. zeigt das Meldungsfenster bei jeder Meldung. Dabei wird das CATIA-Hauptfenster
 * aktiv und schiebt sich vor das Plugin-Fenster – beim Export und im Testlauf kommen viele Meldungen.
 * Deshalb wird hier die Variante mit "nicht öffnen" benutzt: log(String, false), in manchen Versionen
 * writeLogText(String, false). Gibt es keine davon, wird wie bisher log(String) benutzt.
 * Die Meldungen stehen weiterhin im Meldungsfenster (Window → Message Window / Notifications).
 */
public final class CatiaLog {

    private static volatile Method quiet;      // log(String, boolean) oder writeLogText(String, boolean)
    private static volatile boolean resolved;

    private CatiaLog() { }

    /** Thread-sicher; die Meldung wird auf dem Swing-Thread geschrieben (Reihenfolge bleibt erhalten). */
    public static void log(String msg) {
        if (msg == null) return;
        if (SwingUtilities.isEventDispatchThread()) {
            write(msg);
        } else {
            try {
                SwingUtilities.invokeLater(() -> write(msg));
            } catch (Throwable t) {
                System.out.println(msg);
            }
        }
    }

    private static void write(String msg) {
        Object guiLog;
        try {
            guiLog = Application.getInstance().getGUILog();
        } catch (Throwable t) {
            System.out.println(msg);
            return;
        }
        if (guiLog == null) {
            System.out.println(msg);
            return;
        }
        Method m = quietMethod(guiLog.getClass());
        try {
            if (m != null) {
                m.invoke(guiLog, msg, Boolean.FALSE);
                return;
            }
        } catch (Throwable ignored) {
            quiet = null;   // Variante funktioniert nicht – ab jetzt die normale benutzen
        }
        try {
            Application.getInstance().getGUILog().log(msg);
        } catch (Throwable t) {
            System.out.println(msg);
        }
    }

    private static Method quietMethod(Class<?> c) {
        if (resolved) return quiet;
        for (String name : new String[]{"log", "writeLogText"}) {
            try {
                quiet = c.getMethod(name, String.class, boolean.class);
                break;
            } catch (Throwable ignored) { }
        }
        resolved = true;
        return quiet;
    }
}
