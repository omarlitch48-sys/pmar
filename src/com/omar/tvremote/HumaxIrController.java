package com.omar.tvremote;

import android.content.Context;
import android.hardware.ConsumerIrManager;

public class HumaxIrController {

    private static final int CARRIER_HZ = 38000;

    // Humax NEC command bytes (common across iCord / IRHD / HD-MINI series)
    public static final int CMD_POWER = 0x00;
    public static final int CMD_MENU = 0x0E;
    public static final int CMD_UP = 0x11;
    public static final int CMD_LEFT = 0x12;
    public static final int CMD_OK = 0x13;
    public static final int CMD_RIGHT = 0x14;
    public static final int CMD_DOWN = 0x15;
    public static final int CMD_EXIT = 0x16;
    public static final int CMD_MUTE = 0x18;
    public static final int CMD_GUIDE = 0x1B;
    public static final int CMD_VOL_UP = 0x1F;
    public static final int CMD_VOL_DOWN = 0x40;
    public static final int CMD_CH_UP = 0x49;
    public static final int CMD_CH_DOWN = 0x4A;

    // Two common Humax 16-bit NEC custom addresses (user can toggle if needed)
    public static final int[] ADDRESSES = new int[]{0x0031, 0x1000};
    public static final String[] ADDRESS_LABELS = new String[]{"كود Humax 1 (0x0031)", "كود Humax 2 (0x1000)"};

    private final ConsumerIrManager irManager;
    private int addressIndex = 0;

    public HumaxIrController(Context context) {
        ConsumerIrManager mgr = null;
        try {
            Object svc = context.getSystemService(Context.CONSUMER_IR_SERVICE);
            if (svc instanceof ConsumerIrManager) {
                mgr = (ConsumerIrManager) svc;
            }
        } catch (Throwable ignored) {
        }
        this.irManager = mgr;
    }

    public boolean hasIr() {
        try {
            return irManager != null && irManager.hasIrEmitter();
        } catch (Throwable t) {
            return false;
        }
    }

    public void setAddressIndex(int index) {
        if (index >= 0 && index < ADDRESSES.length) {
            this.addressIndex = index;
        }
    }

    public int getAddressIndex() {
        return addressIndex;
    }

    public String getCurrentAddressLabel() {
        return ADDRESS_LABELS[addressIndex];
    }

    public boolean send(int command) {
        if (!hasIr()) return false;
        try {
            int address = ADDRESSES[addressIndex];
            int[] pattern = encodeNec(address, command);
            irManager.transmit(CARRIER_HZ, pattern);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private int[] encodeNec(int address16, int command8) {
        int b0 = address16 & 0xFF;
        int b1 = (address16 >> 8) & 0xFF;
        int b2 = command8 & 0xFF;
        int b3 = (~b2) & 0xFF;

        int[] bytes = new int[]{b0, b1, b2, b3};
        // Leader (2) + 32 bits (64) + trailing mark + space (2) = 68 entries
        int[] pattern = new int[68];
        int p = 0;
        pattern[p++] = 9000;
        pattern[p++] = 4500;

        for (int val : bytes) {
            for (int bit = 0; bit < 8; bit++) {
                pattern[p++] = 560;
                pattern[p++] = ((val >> bit) & 1) == 1 ? 1690 : 560;
            }
        }

        pattern[p++] = 560;
        pattern[p] = 39000;
        return pattern;
    }
}
