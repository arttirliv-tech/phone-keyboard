package com.phonekeyboard.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class UsbPairingTest {
    @Test public void acceptsOnlyCompleteUsbPinResponse(){
        assertEquals("012345",UsbPairing.parsePin("PKPAIR1 PIN=012345 TIMEOUT=60\r\n"));
        assertEquals("654321",UsbPairing.parsePin("old status\r\nPKPAIR1 PIN=654321 TIMEOUT=60\n"));
        for(String invalid:new String[]{"PKPAIR1 PIN=123456 TIMEOUT=60","PKPAIR1 PIN=12345 TIMEOUT=60\n","PKPAIR1 PIN=1234567 TIMEOUT=60\n","PKPAIR1 PIN=abcdef TIMEOUT=60\n","PKPAIR1 ERROR=STORAGE\n","PKPAIR1 PIN=123456 TIMEOUT=600\n","noisePKPAIR1 PIN=123456 TIMEOUT=60\n"})assertNull(UsbPairing.parsePin(invalid));
    }
}
