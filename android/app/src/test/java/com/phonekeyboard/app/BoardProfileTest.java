package com.phonekeyboard.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BoardProfileTest {
    @Test public void supportsCh573WithoutAcceptingStockIspForPairing() {
        assertEquals(BoardProfile.Platform.CH573F, BoardProfile.identify(0x1A86,0x8040,"PhoneKeyboard CH573F"));
        assertNull(BoardProfile.identify(0x4348,0x55E0,"PhoneKeyboard CH573F"));
        assertEquals("PAIR 012345\n",BoardProfile.pairingCommand(BoardProfile.Platform.CH573F,"012345"));
        assertTrue(BoardProfile.createPin(BoardProfile.Platform.CH573F).matches("[0-9]{6}"));
        try { BoardProfile.pairingCommand(BoardProfile.Platform.CH573F,"12345\n"); fail("Malformed PIN accepted"); }
        catch(IllegalArgumentException expected) { }
    }
    @Test public void preservesNordicIdentityAndPairingCommand() {
        assertEquals(BoardProfile.Platform.NRF52840, BoardProfile.identify(0x239A,0x8029,"PhoneKeyboard"));
        assertEquals(BoardProfile.Platform.NRF52840, BoardProfile.identify(0x239A,0x8029,null));
        assertEquals("PAIR\n", BoardProfile.pairingCommand(BoardProfile.Platform.NRF52840,null));
        assertNull(BoardProfile.createPin(BoardProfile.Platform.NRF52840));
    }
    @Test public void recognizesOnlyPhoneKeyboardWchApplication() {
        assertEquals(BoardProfile.Platform.CH582F, BoardProfile.identify(0x1A86,0x8040,"PhoneKeyboard CH582F"));
        assertNull(BoardProfile.identify(0x1A86,0x8040,"USB CDC"));
        assertNull(BoardProfile.identify(0x1A86,0x8040,null));
        assertNull(BoardProfile.identify(0x4348,0x55E0,"PhoneKeyboard CH582F")); // ISP is never the pairing interface.
        assertNull(BoardProfile.identify(0x1A86,0x8041,"PhoneKeyboard CH582F"));
    }
    @Test public void sendsLocalPinOnlyForWch() {
        assertEquals("PAIR 012345\n", BoardProfile.pairingCommand(BoardProfile.Platform.CH582F,"012345"));
        for (String invalid : new String[]{null,"12345","1234567","12345\n","１２３４５６","abcdef"}) {
            try { BoardProfile.pairingCommand(BoardProfile.Platform.CH582F,invalid); fail("Accepted malformed PIN"); }
            catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void pinUsesSixAsciiDigitsRegardlessOfLocale() {
        java.util.Locale previous=java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar"));
            for(int i=0;i<32;i++) assertTrue(BoardProfile.createPin(BoardProfile.Platform.CH582F).matches("[0-9]{6}"));
        } finally { java.util.Locale.setDefault(previous); }
    }
}
