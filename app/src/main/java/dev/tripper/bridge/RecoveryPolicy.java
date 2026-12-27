package dev.tripper.bridge;

/** Bounded reconnect attempts; a stopped or unverified session is never restored. */
final class RecoveryPolicy {
    static boolean restore(boolean active, String verified) {
        return active && verified != null && verified.matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}");
    }
    static long retryDelay(int attempt) {
        if (attempt < 0 || attempt >= 6) return -1;
        return Math.min(30000L, 2000L << attempt);
    }
}
