package it.fuelhere.app.map;

import java.util.Locale;
import java.util.Map;

/**
 * A short name and a colour for each brand of the registry, so a station's marker can be recognised at a glance
 * without reproducing any logo. Brands not listed keep their name and get a steady colour from it.
 */
public final class Brands {
    /** {@code name} is null for unbranded stations ("pompe bianche"); {@code color} is #rrggbb. */
    public record Brand(String name, String color) {}

    private static final Map<String, Brand> KNOWN = Map.ofEntries(
            Map.entry("agip eni", new Brand("Eni", "#ffd100")),
            Map.entry("eni", new Brand("Eni", "#ffd100")),
            Map.entry("api-ip", new Brand("IP", "#0067b1")),
            Map.entry("ip", new Brand("IP", "#0067b1")),
            Map.entry("q8", new Brand("Q8", "#0a3d91")),
            Map.entry("esso", new Brand("Esso", "#e4002b")),
            Map.entry("tamoil", new Brand("Tamoil", "#f26522")),
            Map.entry("shell", new Brand("Shell", "#ffd500")),
            Map.entry("lukoil", new Brand("Lukoil", "#e31e24")),
            Map.entry("conad", new Brand("Conad", "#e30613")),
            Map.entry("repsol", new Brand("Repsol", "#ff8200")),
            Map.entry("totalenergies", new Brand("TotalEnergies", "#ed0000")),
            Map.entry("pompe bianche", new Brand(null, "#8a9593")));
    private static final String[] PALETTE = {"#2e7d6b", "#6a4c93", "#b5651d", "#1f6fa8", "#8e3b5a", "#4f7a28",
            "#a0522d", "#3d5a80"};

    private Brands() {}

    public static Brand of(String registryName) {
        if (registryName == null || registryName.isBlank()) return new Brand(null, PALETTE[0]);
        String key = registryName.trim().toLowerCase(Locale.ROOT);
        Brand known = KNOWN.get(key);
        if (known != null) return known;
        return new Brand(displayName(registryName.trim()), PALETTE[Math.floorMod(key.hashCode(), PALETTE.length)]);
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
