package com.lumacontrol.via;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Street names → comparable keys: "Cl. 10", "Calle 10" → "c10"; "Carrera 43A" → "k43a"; named roads → the word ("regional"). */
class Roads {
    private static final Pattern NUM = Pattern.compile("\\b(calle|cll?|cl|carrera|cra|kra|cr|kr|k|avenida|av|diagonal|dg|transversal|tv|tr|circular|cq)\\.?\\s*(\\d{1,3})\\s*([a-d])?\\b");
    private static final String[] NAMED = {"regional", "autopista", "palmas", "poblado", "oriental", "guayabal", "ferrocarril", "bolivariana", "nutibara",
        "colombia", "san juan", "las vegas", "industriales", "guayabal", "punto cero", "minorista", "las americas", "el tesoro", "80", "33", "30", "70", "65", "10",
        "envigado", "itagui", "sabaneta", "bello", "variante", "tunel", "santa elena", "pilarica", "barranquilla", "zaratustra"};
    static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
    static Set<String> keys(String text) {
        Set<String> out = new HashSet<>(); String t = norm(text);
        Matcher m = NUM.matcher(t);
        while (m.find()) {
            String ty = m.group(1);
            char c = ty.startsWith("c") && !ty.equals("cr") && !ty.equals("cra") && !ty.equals("cq") && !ty.equals("circular") ? 'c'
                : ty.startsWith("k") || ty.startsWith("cr") ? 'k' : ty.startsWith("a") ? 'a' : ty.startsWith("d") ? 'd' : ty.startsWith("t") ? 't' : 'q';
            out.add(c + m.group(2) + (m.group(3) == null ? "" : m.group(3)));
            out.add(c + m.group(2)); // "43A" also matches "43"
        }
        for (String w : NAMED) if (w.length() > 2 && t.contains(w)) out.add(w);
        return out;
    }
    private static final Pattern OPEN = Pattern.compile("\\b(ruta|pr|km|k\\d+|via|variante|troncal|tunel|palmas|doble calzada)\\b");
    /** Open road (long warning) or city street (short one). Inside the Medellín valley only the tunnel road and Las Palmas count as open road. */
    static boolean isRoad(Cams.Cam k) {
        String t = norm(k.name + " " + k.place + " " + k.address).replace("tramo de via", "");
        if (k.lat > 6.14 && k.lat < 6.345 && k.lon > -75.66 && k.lon < -75.54) return t.contains("via tunel") || t.contains("palmas") && k.lon > -75.555;
        return k.limit >= 70 || OPEN.matcher(t).find();
    }
    /** Limit for a camera without one: school zones 30, highways 80, else the city default. */
    static int limitFor(Cams.Cam k, int city) {
        if (k.limit > 0) return k.limit;
        String t = norm(k.name + " " + k.place + " " + k.address);
        if (t.matches(".*(escolar|colegio|escuela|universidad).*")) return 30;
        if (t.matches(".*(autopista|regional|variante|tunel|doble calzada|las palmas|via al|via a |carretera|km ).*")) return 80;
        return city;
    }
}
