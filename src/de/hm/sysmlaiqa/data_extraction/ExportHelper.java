package de.hm.sysmlaiqa.data_extraction;

import com.nomagic.uml2.ext.jmi.helpers.ValueSpecificationHelper;
import com.nomagic.uml2.ext.magicdraw.classes.mddependencies.Dependency;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Classifier;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Comment;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Constraint;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Namespace;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Parameter;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Generalization;
import com.nomagic.uml2.ext.magicdraw.mdprofiles.Stereotype;
import com.nomagic.uml2.ext.magicdraw.mdusecases.Extend;
import com.nomagic.uml2.ext.magicdraw.mdusecases.Include;
import com.nomagic.uml2.ext.magicdraw.mdusecases.UseCase;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Element;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.MultiplicityElement;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.NamedElement;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Property;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.TaggedValue;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.Type;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.TypedElement;
import com.nomagic.uml2.ext.magicdraw.classes.mdkernel.ValueSpecification;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Wertauslese und JSON-Escaping für die Export-Templates (im Template als {@code $x}).
 *
 * Warum in Java statt als Velocity-Makro: CATIA startet Velocity 2.4 mit {@code velocimacro.enable_bc_mode=true}.
 * Ist ein Makro-Argument {@code null} (z. B. {@code $elem.lower} bei einem Paket), greift das Makro auf einen
 * gleichnamigen Wert aus dem umgebenden Kontext zurück – im Export standen dadurch fremde Werte (meist der
 * Elementname) in {@code multiplicity}, {@code default_value}, {@code direction}, {@code property_type_*} und
 * {@code requirement_text}. Außerdem schrieb das alte Makro {@code getCleanText} bei manchen Werten seinen eigenen
 * Quelltext in die Ausgabe (ungültiges JSON). Diese Methoden geben nie {@code null} zurück, nur "" für "kein Wert".
 *
 * Alle Methoden, die Text liefern, liefern ihn bereits JSON-escaped (ohne umgebende Anführungszeichen).
 */
public class ExportHelper {

    /** Tag-Namen, die als eigenes Feld exportiert werden und deshalb nicht in tagged_values doppelt stehen. */
    private static final String TAG_TEXT = "Text";
    private static final String TAG_DIRECTION = "direction";

    /** ID eines Elements; bei einer Liste die des ersten Elements mit ID. */
    public String id(Object o) {
        if (o instanceof Element) return esc(((Element) o).getID());
        if (o instanceof Collection) {
            for (Object item : (Collection<?>) o) {
                if (item instanceof Element) return esc(((Element) item).getID());
            }
        }
        return "";
    }

    /** Lesbarer Text eines Werts (Name, Wert einer ValueSpecification, String, Zahl, Enum), JSON-escaped. */
    public String text(Object o) {
        return esc(plain(o));
    }

    /** Typ eines typisierten Elements (Property, Port, Pin …): ID bzw. Name; "" ohne Typ. */
    public String typeId(Object o) {
        Type t = type(o);
        return t == null ? "" : esc(t.getID());
    }

    public String typeName(Object o) {
        Type t = type(o);
        return t == null ? "" : esc(t.getName());
    }

    /** Defaultwert einer Property als Text; "" ohne Defaultwert. */
    public String defaultValue(Object o) {
        if (!(o instanceof Property)) return "";
        return esc(plain(((Property) o).getDefaultValue()));
    }

    /** Multiplizität als fertiges JSON-Objekt {"lower":"0","upper":"*"}; "" wenn im Modell keine angegeben ist. */
    public String multiplicityJson(Object o) {
        if (!(o instanceof MultiplicityElement)) return "";
        MultiplicityElement m = (MultiplicityElement) o;
        if (m.getLowerValue() == null && m.getUpperValue() == null) return "";
        int lo = m.getLower();
        int up = m.getUpper();
        return "{\"lower\":\"" + lo + "\",\"upper\":\"" + (up < 0 ? "*" : String.valueOf(up)) + "\"}";
    }

    /**
     * Dokumentation und Kommentare eines Elements: alle eigenen Kommentare (ownedComment), mit " | " verbunden.
     * In CATIA ist die Dokumentation ein solcher Kommentar; Akzeptanzkriterien stehen ebenfalls als Kommentar am Element.
     */
    public String documentation(Object o) {
        if (!(o instanceof Element)) return "";
        List<String> parts = new ArrayList<>();
        for (Comment c : ((Element) o).getOwnedComment()) {
            String body = clean(c.getBody());
            if (!body.isEmpty()) parts.add(body);
        }
        return esc(String.join(" | ", parts));
    }

    /** Anforderungstext (Tag "Text" des Stereotyps Requirement bzw. einer Spezialisierung davon). */
    public String requirementText(Object o) {
        return esc(tag(o, TAG_TEXT));
    }

    /**
     * true, wenn das Element den Stereotyp Requirement bzw. AbstractRequirement oder eine Spezialisierung
     * davon trägt, z. B. Design Constraint, Interface Requirement, Extended Requirement. Erkennt damit auch
     * Anforderungstypen, deren Name nicht auf "Requirement" endet.
     */
    public boolean isRequirement(Object o) {
        if (!(o instanceof Element)) return false;
        try {
            for (Stereotype st : ((Element) o).getAppliedStereotype()) {
                if (isRequirementStereotype(st, new HashSet<>())) return true;
            }
        } catch (Throwable t) {
            // Export darf hier nie abbrechen
        }
        return false;
    }

    private static boolean isRequirementStereotype(Classifier c, Set<Classifier> seen) {
        if (c == null || !seen.add(c)) return false;
        String name = c.getName();
        if ("Requirement".equals(name) || "AbstractRequirement".equals(name)) return true;
        for (Generalization g : c.getGeneralization()) {
            if (isRequirementStereotype(g.getGeneral(), seen)) return true;
        }
        return false;
    }

    /** Richtung eines Parameters bzw. einer FlowProperty (Tag "direction"); "" wenn nicht gesetzt. */
    public String direction(Object o) {
        if (o instanceof Parameter) return esc(plain(((Parameter) o).getDirection()));
        return esc(tag(o, TAG_DIRECTION));
    }

    /**
     * Gleichung bzw. Bedingung: bei einem Constraint dessen Spezifikation, bei einem Constraint Block die seiner
     * Constraints, bei einer Constraint Property die ihres Typs; mehrere mit " | " verbunden.
     */
    public String constraintEquation(Object o) {
        if (o instanceof Constraint) return esc(plain(((Constraint) o).getSpecification()));
        Object owner = o instanceof Property ? ((Property) o).getType() : o;
        if (!(owner instanceof Namespace)) return "";
        List<String> parts = new ArrayList<>();
        for (Constraint c : ((Namespace) owner).getOwnedRule()) {
            String s = plain(c.getSpecification());
            if (!s.isEmpty()) parts.add(s);
        }
        return esc(String.join(" | ", parts));
    }

    /**
     * Alle gesetzten Tagged Values (Stereotyp-Eigenschaften) als fertiges JSON-Objekt, z. B. {"Id":"12","verifyMethod":"Test"};
     * "" wenn keine. "Text" und "direction" stehen in eigenen Feldern und fehlen hier.
     */
    public String taggedValuesJson(Object o) {
        if (!(o instanceof Element)) return "";
        StringBuilder sb = new StringBuilder();
        for (TaggedValue tv : ((Element) o).getTaggedValue()) {
            Property def = tv.getTagDefinition();
            String name = def == null ? "" : clean(def.getName());
            if (name.isEmpty() || name.equalsIgnoreCase(TAG_TEXT) || name.equalsIgnoreCase(TAG_DIRECTION)) continue;
            String value = plain(tv.getValue());
            if (value.isEmpty()) continue;
            sb.append(sb.length() == 0 ? "{" : ",").append('"').append(esc(name)).append("\":\"").append(esc(value)).append('"');
        }
        return sb.length() == 0 ? "" : sb.append('}').toString();
    }

    /**
     * Ausgehende Beziehungen als fertiges JSON-Array; "" wenn keine. Enthält Abhängigkeiten mit diesem Element als
     * Client (DeriveReqt, Satisfy, Verify, Refine, Trace, Allocate, Usage, Realization …), Include/Extend von Use Cases
     * und Generalisierungen. Jeder Eintrag: relation_type, relation_stereotypes, target_id.
     */
    public String outgoingRelationsJson(Object o) {
        if (!(o instanceof Element)) return "";
        List<String> rels = new ArrayList<>();
        if (o instanceof NamedElement) {
            for (Dependency d : ((NamedElement) o).getClientDependency()) {
                rels.add(relation(d.getHumanType(), stereotypes(d), id(d.getSupplier())));
            }
        }
        if (o instanceof UseCase) {
            UseCase uc = (UseCase) o;
            for (Include inc : uc.getInclude()) rels.add(relation("Include", "", id(inc.getAddition())));
            for (Extend ext : uc.getExtend()) rels.add(relation("Extend", "", id(ext.getExtendedCase())));
        }
        if (o instanceof Classifier) {
            for (Generalization g : ((Classifier) o).getGeneralization()) rels.add(relation("Generalization", "", id(g.getGeneral())));
        }
        return rels.isEmpty() ? "" : "[" + String.join(",", rels) + "]";
    }

    // ------------------------------------------------------------------

    private String relation(String type, String stereotypes, String targetId) {
        return "{\"relation_type\":\"" + text(type) + "\",\"relation_stereotypes\":[" + stereotypes + "],\"target_id\":\"" + targetId + "\"}";
    }

    /** Namen der angewandten Stereotypen als JSON-Listeninhalt ("DeriveReqt","Trace"). */
    private String stereotypes(Element e) {
        List<String> names = new ArrayList<>();
        for (Stereotype st : e.getAppliedStereotype()) names.add("\"" + text(st) + "\"");
        return String.join(",", names);
    }

    private static Type type(Object o) {
        return o instanceof TypedElement ? ((TypedElement) o).getType() : null;
    }

    /** Wert eines Tags (Name ohne Groß-/Kleinschreibung), mehrere Werte mit ", " verbunden. */
    private static String tag(Object o, String tagName) {
        if (!(o instanceof Element)) return "";
        for (TaggedValue tv : ((Element) o).getTaggedValue()) {
            Property def = tv.getTagDefinition();
            if (def != null && tagName.equalsIgnoreCase(clean(def.getName()))) return plain(tv.getValue());
        }
        return "";
    }

    /** Text ohne Escaping. Unbekannte Objekte ergeben "" statt einer Java-Objektreferenz. */
    private static String plain(Object o) {
        if (o == null) return "";
        if (o instanceof String) return clean((String) o);
        if (o instanceof ValueSpecification) {
            String s = ValueSpecificationHelper.getValueString((ValueSpecification) o);
            return s == null ? "" : clean(s);
        }
        if (o instanceof NamedElement) return clean(((NamedElement) o).getName());
        if (o instanceof Number || o instanceof Boolean || o instanceof Enum) return clean(o.toString());
        if (o instanceof Collection) {
            List<String> parts = new ArrayList<>();
            for (Object item : (Collection<?>) o) {
                String s = plain(item);
                if (!s.isEmpty()) parts.add(s);
            }
            return String.join(", ", parts);
        }
        String s = o.toString();
        return s.contains("@") || s.contains("impl.") ? "" : clean(s);
    }

    /** Zeilenumbrüche und Tabs zu Leerzeichen, mehrfache Leerzeichen zu einem, außen getrimmt. */
    private static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\r\\n\\t]+", " ").replaceAll(" {2,}", " ").trim();
    }

    /** JSON-String-Inhalt escapen (ohne Anführungszeichen außen). */
    static String esc(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }
}
