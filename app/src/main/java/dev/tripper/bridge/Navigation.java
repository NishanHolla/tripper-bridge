package dev.tripper.bridge;

import java.util.Locale;
import java.util.regex.*;

/** Conservative parser for English Google Maps notification text. */
public final class Navigation {
    public final int icon, meters;
    public final String instruction;
    public Navigation(int icon, int meters, String instruction) {
        this.icon = icon; this.meters = meters; this.instruction = instruction;
    }
    private static String clean(String value) {
        return value.replaceFirst("^\\s*\\d+(?:[.,]\\d+)?\\s*(?:km|mi|m|ft)\\b", "")
                .replaceFirst("^[\\s·•:–—-]+", "");
    }
    private static boolean has(String value, String maneuver) {
        return Pattern.compile("(?m)^\\s*" + maneuver + "\\b").matcher(value).find();
    }
    private static final Pattern DISTANCE = Pattern.compile("(?<![\\w.])(\\d+(?:[.,]\\d+)?)\\s*(km|mi|m|ft)\\b", Pattern.CASE_INSENSITIVE);
    public static Navigation parse(String title, String text) {
        String combined = (clean(title) + "\n" + clean(text)).toLowerCase(Locale.ENGLISH);
        if (combined.contains("rerouting") || combined.contains("re-routing") || combined.contains("recalculating"))
            return new Navigation(0x1c, 0, "Recalculating");
        // Require a maneuver verb, rather than guessing from a street name containing 'left' or 'right'.
        int icon = -1;
        if (has(combined, "(make a u-turn|make a u turn|u-turn|u turn)")) icon = 0x3d;
        else if (has(combined, "(turn sharp left|turn sharply left)")) icon = 0x16;
        else if (has(combined, "(turn sharp right|turn sharply right)")) icon = 0x17;
        else if (has(combined, "(turn slightly left|turn slight left|keep left|bear left)")) icon = 0x18;
        else if (has(combined, "(turn slightly right|turn slight right|keep right|bear right)")) icon = 0x19;
        else if (has(combined, "turn left")) icon = 0x14;
        else if (has(combined, "turn right")) icon = 0x15;
        else if (has(combined, "(continue straight|head north|head south|head east|head west|head northeast|head northwest|head southeast|head southwest)")) icon = 0x09;
        // Roundabout handedness and exits need on-device samples; never guess an exit.
        if (combined.contains("roundabout") || combined.contains("round about")) return null;
        Matcher distance = DISTANCE.matcher(title);
        boolean found = distance.find();
        if (!found) { distance = DISTANCE.matcher(text); found = distance.find(); }
        if (icon < 0 || !found) return null;
        double value = Double.parseDouble(distance.group(1).replace(",", ""));
        double factor = switch (distance.group(2).toLowerCase(Locale.ENGLISH)) {
            case "km" -> 1000; case "mi" -> 1609.344; case "ft" -> 0.3048; default -> 1;
        };
        return new Navigation(icon, (int)Math.min(6553500, Math.round(value * factor)), title + " · " + text);
    }
}
