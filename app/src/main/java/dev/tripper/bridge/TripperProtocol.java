package dev.tripper.bridge;

import java.util.UUID;

/** Wire layouts from the community Tripper Pod interoperability notes. */
public final class TripperProtocol {
    public static final UUID SERVICE = UUID.fromString("01ff0100-ba5e-f4ee-5ca1-eb1e5e4b1ce0");
    public static final UUID CHARACTERISTIC = UUID.fromString("01ff0101-ba5e-f4ee-5ca1-eb1e5e4b1ce0");
    public static byte[] packet(int... bytes) {
        byte[] p = new byte[20];
        for (int i = 0; i < Math.min(bytes.length, 18); i++) p[i] = (byte)bytes[i];
        int crc = 0xffff;
        for (int i = 0; i < 18; i++) {
            crc ^= (p[i] & 255) << 8;
            for (int bit = 0; bit < 8; bit++) crc = ((crc << 1) ^ ((crc & 0x8000) != 0 ? 0x1021 : 0)) & 0xffff;
        }
        p[18] = (byte)(crc >> 8); p[19] = (byte)crc;
        return p;
    }
    public static byte[] pin(String value) {
        if (value == null || !value.matches("[0-9]{6}")) throw new IllegalArgumentException("Enter the six digits displayed on the Tripper");
        return packet(0x20, value.charAt(0), value.charAt(1), value.charAt(2), value.charAt(3), value.charAt(4), value.charAt(5));
    }
    public static byte[] navigate(Navigation nav) {
        int unit = nav.meters > 999 ? 2 : 1;
        int distance = unit == 2 ? nav.meters / 100 : nav.meters;
        return packet(0x10, 0x11, nav.icon, distance >> 8, distance, unit, 0,
                0xff, 0xff, 0xff, 0x41, 0xff, 0xff, 0xff);
    }
}
