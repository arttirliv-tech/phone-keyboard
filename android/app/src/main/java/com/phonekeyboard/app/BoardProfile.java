package com.phonekeyboard.app;

import java.security.SecureRandom;
import java.util.Locale;

/** USB identities are independent of the common BLE protocol and UI. */
final class BoardProfile {
    enum Platform { NRF52840, CH582F, CH573F }
    private static final SecureRandom random = new SecureRandom();

    static Platform identify(int vendorId, int productId, String productName) {
        if (vendorId == 0x239A && productId == 0x8029) return Platform.NRF52840;
        // 1A86:8040 is the WCH SDK development identity. Never accept unrelated CDC devices.
        if (vendorId == 0x1A86 && productId == 0x8040 && "PhoneKeyboard CH582F".equals(productName))
            return Platform.CH582F;
        if (vendorId == 0x1A86 && productId == 0x8040 && "PhoneKeyboard CH573F".equals(productName))
            return Platform.CH573F;
        return null;
    }

    static String createPin(Platform platform) {
        return platform == Platform.CH582F || platform == Platform.CH573F ? String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000)) : null;
    }

    static String pairingCommand(Platform platform, String pin) {
        if (platform == Platform.NRF52840) return "PAIR\n";
        if ((platform == Platform.CH582F || platform == Platform.CH573F) && pin != null && pin.matches("[0-9]{6}")) return "PAIR " + pin + "\n";
        throw new IllegalArgumentException("Unsupported board or invalid pairing PIN");
    }
}
