package com.phonekeyboard.app;

import android.hardware.usb.*;
import android.os.Build;
import java.util.Locale;

/** Memory-only, allowlisted events. Never accepts USB payloads or exception messages. */
final class UsbDiagnostics {
    private final StringBuilder events = new StringBuilder();
    synchronized void reset() {
        events.setLength(0);
        events.append("PhoneKeyboard ").append(BuildConfig.DISPLAY_VERSION)
                .append("\nAndroid API ").append(Build.VERSION.SDK_INT)
                .append("\nPhone: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append("\nUSB report: no PIN, serial number, BLE identity or USB payloads\n");
    }
    synchronized void event(String stage, int value) {
        if (events.length() < 16000) events.append(stage).append('=').append(value).append('\n');
    }
    synchronized void device(UsbDevice device) {
        events.append(String.format(Locale.ROOT, "USB VID:PID=%04X:%04X configurations=%d\n",
                device.getVendorId(), device.getProductId(), device.getConfigurationCount()));
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface face = device.getInterface(i);
            event("interface " + face.getId() + " class/subclass/protocol " + face.getInterfaceClass()
                    + "/" + face.getInterfaceSubclass() + "/" + face.getInterfaceProtocol() + " alt", face.getAlternateSetting());
            for (int e = 0; e < face.getEndpointCount(); e++) {
                UsbEndpoint ep = face.getEndpoint(e);
                event("endpoint " + ep.getAddress() + " type " + ep.getType() + " packet", ep.getMaxPacketSize());
            }
        }
    }
    synchronized String report() { return events.toString(); }
}
