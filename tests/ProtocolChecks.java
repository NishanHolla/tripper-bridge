package dev.tripper.bridge;

import java.util.HexFormat;

public final class ProtocolChecks {
    private static int checks;
    private static void check(boolean condition, String message) {
        checks++; if (!condition) throw new AssertionError(message);
    }
    private static void parse(String title, String text, int icon, int meters) {
        Navigation n = Navigation.parse(title, text);
        check(n != null && n.icon == icon && n.meters == meters, title + " / " + text);
    }
    public static void main(String[] args) {
        // Independently published, complete packet fixtures, including CRC bytes.
        check(HexFormat.of().formatHex(TripperProtocol.packet(0x21, 1)).equals("21010000000000000000000000000000000050a7"), "show PIN fixture");
        check(HexFormat.of().formatHex(TripperProtocol.packet(0x21, 0)).equals("2100000000000000000000000000000000004045"), "resume fixture");
        check(HexFormat.of().formatHex(TripperProtocol.packet(0x03)).equals("03000000000000000000000000000000000045d9"), "keepalive fixture");
        parse("200 m", "Turn right onto Main Road", 0x15, 200);
        parse("1.2 km · Turn left", "Main Road", 0x14, 1200);
        parse("Turn right", "500 ft · Main Road", 0x15, 152);
        parse("1,000 ft", "Turn left onto Main Road", 0x14, 305);
        parse("0.5 mi — Keep left", "Exit 10", 0x18, 805);
        parse("300 m", "Turn right onto Turn Left Road", 0x15, 300);
        parse("80 m", "Make a U-turn", 0x3d, 80);
        parse("Rerouting…", "", 0x1c, 0);
        check(Navigation.parse("Main Road", "12 min · 4 km · 10:20") == null, "route summary must not become maneuver");
        check(Navigation.parse("200 m", "At the roundabout take the third exit") == null, "roundabouts require samples");
        check(Navigation.parse("Turn right", "") == null, "missing distance must not reuse previous distance");
        check(Navigation.parse("200 m", "Slight Right Avenue") == null, "street names must not become directions");
        check(Navigation.parse("Navigation ended", "") == null, "completion clears display");
        byte[] close = TripperProtocol.navigate(new Navigation(0x14, 999, ""));
        check((close[3] & 255) == 3 && (close[4] & 255) == 231 && close[5] == 1, "999m boundary");
        byte[] far = TripperProtocol.navigate(new Navigation(0x15, 22900, ""));
        check((far[4] & 255) == 229 && far[5] == 2 && far[7] == (byte)255, "22.9km and absent next maneuver");
        boolean rejected = false;
        try { TripperProtocol.pin("123"); } catch (IllegalArgumentException e) { rejected = true; }
        check(rejected, "invalid PIN rejected");
        check(RecoveryPolicy.restore(true, "00:60:37:12:AB:CD"), "active verified ride restores after process recreation");
        check(!RecoveryPolicy.restore(false, "00:60:37:12:AB:CD"), "explicit stop must prevent restart");
        check(!RecoveryPolicy.restore(true, ""), "unverified pairing cannot be restored");
        check(!RecoveryPolicy.restore(true, null), "absent saved device cannot be restored");
        check(!RecoveryPolicy.restore(true, "not-a-device"), "corrupt device identity cannot be restored");
        check(RecoveryPolicy.retryDelay(0) == 2000, "first reconnect should not spin immediately");
        check(RecoveryPolicy.retryDelay(5) == 30000, "last retry respects backoff ceiling");
        check(RecoveryPolicy.retryDelay(6) == -1, "out-of-range device cannot trigger unlimited retries");
        check(RecoveryPolicy.retryDelay(-1) == -1, "invalid retry counter stops");
        System.out.println(checks + " parser, protocol and recovery policy checks passed.");
    }
}
