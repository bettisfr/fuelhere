package it.fuelhere.app.map;

import java.util.Locale;
import java.util.Map;

/** A short display name for each brand of the registry, to fit a station's marker. */
public final class Brands {
    private static final Map<String, String> KNOWN = Map.ofEntries(
            Map.entry("agip eni", "Eni"), Map.entry("eni", "Eni"), Map.entry("api-ip", "IP"), Map.entry("ip", "IP"),
            Map.entry("q8", "Q8"), Map.entry("esso", "Esso"), Map.entry("tamoil", "Tamoil"), Map.entry("shell", "Shell"),
            Map.entry("lukoil", "Lukoil"), Map.entry("conad", "Conad"), Map.entry("repsol", "Repsol"),
            Map.entry("totalenergies", "TotalEnergies"));
    private static final String UNBRANDED = "pompe bianche";

    private Brands() {}

    /** The name to show, or null for unbranded stations ("pompe bianche"). */
    public static String name(String registryName) {
        if (registryName == null || registryName.isBlank()) return null;
        String key = registryName.trim().toLowerCase(Locale.ROOT);
        if (key.equals(UNBRANDED)) return null;
        String known = KNOWN.get(key);
        return known != null ? known : displayName(registryName.trim());
    }

    /** "KEROPETROL" reads as "Keropetrol"; names already in mixed case stay as the registry spells them. */
    static String displayName(String name) {
        if (!name.equals(name.toUpperCase(Locale.ROOT)) || name.length() <= 3) return name;
        StringBuilder result = new StringBuilder(name.length());
        boolean start = true;
        for (char c : name.toCharArray()) {
            result.append(start ? c : Character.toLowerCase(c));
            start = !Character.isLetterOrDigit(c);
        }
        return result.toString();
    }
}
