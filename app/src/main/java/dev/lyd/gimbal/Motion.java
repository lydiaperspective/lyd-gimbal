package dev.lyd.gimbal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Motion {
    // Normalized sensor coordinates to mirrored portrait preview.
    static float[] preview(float x, float y, int rotation) {
        switch (rotation) {
            case 90: return new float[]{y, x};
            case 270: return new float[]{1-y, 1-x};
            case 180: return new float[]{x, 1-y};
            default: return new float[]{1-x, y};
        }
    }

    static int correction(float offset) {
        float error = Math.abs(offset) - .065f;
        if (error <= 0) return 0;
        return (offset < 0 ? -1 : 1) * Math.min(18, 2 + Math.round(error * 55));
    }

    private static int crc(byte[] data, int length, int value, int polynomial) {
        for (int i = 0; i < length; i++) {
            value ^= data[i] & 255;
            for (int bit = 0; bit < 8; bit++)
                value = (value >>> 1) ^ ((value & 1) == 0 ? 0 : polynomial);
        }
        return value;
    }

    // DUML gimbal 04/14. Relative yaw, ignored roll, pitch in tenths of a degree.
    static byte[] step(int sequence, int yaw, int pitch) {
        if (yaw < -20 || yaw > 20 || pitch < -20 || pitch > 20)
            throw new IllegalArgumentException("Step exceeds two degrees");
        ByteBuffer b = ByteBuffer.allocate(21).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{0x55,21,4});
        b.put((byte)crc(b.array(),3,0x77,0x8c));
        b.put((byte)2).put((byte)4).putShort((short)sequence);
        b.put(new byte[]{0,4,0x14});
        b.putShort((short)yaw).putShort((short)0).putShort((short)pitch);
        b.put((byte)4).put((byte)2);
        b.putShort((short)crc(b.array(),19,0x3692,0x8408));
        return b.array();
    }
}
