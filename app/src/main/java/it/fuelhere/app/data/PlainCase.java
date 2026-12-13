package it.fuelhere.app.data;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns registry text written in capitals, such as "VIA DEL POPOLO 13/A 06083, BASTIA UMBRA", into
 * ordinary Italian writing: "Via del Popolo 13/A 06083, Bastia Umbra". Text that already has small
 * letters is left as its station wrote it. Road codes, abbreviations and Roman numerals keep their capitals.
 */
public final class PlainCase {
    private static final Set<String> SMALL = Set.of("di", "del", "dello", "della", "dei", "degli", "delle", "da",
            "dal", "dallo", "dalla", "dai", "dagli", "dalle", "a", "al", "allo", "alla", "ai", "agli", "alle", "in",
            "nel", "nello", "nella", "nei", "negli", "nelle", "su", "sul", "sullo", "sulla", "sui", "sugli", "sulle",
            "e", "ed", "per", "con", "tra", "fra", "il", "lo", "la", "i", "gli", "le");
    private static final Set<String> CAPITALS = Set.of("SS", "SR", "SP", "SC", "SG", "SNC", "SN", "SPA", "SRL", "SAS",
            "A1", "A14", "GPL", "GNL", "IP", "Q8", "ENI", "API", "IES", "TAMOIL", "KM");
    private static final Pattern ROMAN = Pattern.compile("[IVXLC]+");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

    private PlainCase() {
    }

    public static String of(String text) {
        if (text == null || text.isEmpty() || !text.equals(text.toUpperCase(Locale.ITALIAN))
                || text.equals(text.toLowerCase(Locale.ITALIAN))) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        Matcher words = WORD.matcher(text);
        int last = 0;
        boolean first = true;
        while (words.find()) {
            out.append(text, last, words.start());
            String word = words.group();
            char before = words.start() > 0 ? text.charAt(words.start() - 1) : ' ';
            out.append(word(word, first, before));
            first = false;
            last = words.end();
        }
        return out.append(text.substring(last)).toString();
    }

    private static String word(String word, boolean first, char before) {
        if (word.equals("KM")) return "km";
        if (CAPITALS.contains(word)) return word;
        // Codes with digits, such as 13/A, SS75 or 06083, stay as written.
        if (word.chars().anyMatch(Character::isDigit)) return word;
        if (word.length() > 1 && ROMAN.matcher(word).matches() && !word.equals("DI") && !word.equals("CI")
                && !word.equals("LI") && !word.equals("VI") && !word.equals("IL")) {
            return word;
        }
        // A single letter after a slash or a number, such as the A of 13/A, stays a capital.
        if (word.length() == 1 && (before == '/' || Character.isDigit(before))) return word;
        String lower = word.toLowerCase(Locale.ITALIAN);
        // After an apostrophe ("DELL'ARTIGIANATO") the word starts again with a capital.
        if (!first && SMALL.contains(lower) && before != '\'' && before != '’') return lower;
        if (lower.equals("dell") || lower.equals("dall") || lower.equals("nell") || lower.equals("sull")
                || lower.equals("all") || lower.equals("l") || lower.equals("d")) {
            if (!first) return lower;
        }
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
