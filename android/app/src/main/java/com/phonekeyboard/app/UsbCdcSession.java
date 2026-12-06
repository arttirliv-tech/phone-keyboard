package com.phonekeyboard.app;

import android.hardware.usb.*;

/** One worker owns the connection and cleanup, including partially claimed sessions. */
final class UsbCdcSession implements AutoCloseable {
    interface Port {
        boolean claim(UsbInterface face, boolean force);
        boolean release(UsbInterface face);
        int control(int request, int value, int index, byte[] bytes, int length);
        int bulk(UsbEndpoint endpoint, byte[] bytes, int length, int timeout);
        void close();
    }
    interface Opener { Port open(); }
    static final class Failure extends Exception {
        Failure(String message) { super(message); }
    }
    static final class Faces {
        final UsbInterface control, data;
        final UsbEndpoint in, out;
        Faces(UsbInterface control, UsbInterface data, UsbEndpoint in, UsbEndpoint out) {
            this.control = control; this.data = data; this.in = in; this.out = out;
        }
    }
    static Faces select(UsbDevice device) throws Failure {
        UsbInterface control = null, data = null;
        UsbEndpoint in = null, out = null;
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface face = device.getInterface(i);
            if (face.getAlternateSetting() != 0) continue;
            if (face.getInterfaceClass() == UsbConstants.USB_CLASS_COMM && face.getInterfaceSubclass() == 2) {
                if (control != null) throw new Failure("У платы несколько CDC-каналов. Скопируйте USB-диагностику");
                control = face;
            } else if (face.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA) {
                if (data != null) throw new Failure("У платы несколько CDC-каналов. Скопируйте USB-диагностику");
                data = face;
                for (int e = 0; e < face.getEndpointCount(); e++) {
                    UsbEndpoint ep = face.getEndpoint(e);
                    if (ep.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                    if (ep.getDirection() == UsbConstants.USB_DIR_IN) in = ep; else out = ep;
                }
            }
        }
        if (control == null || data == null || in == null || out == null)
            throw new Failure("У платы нет полного интерфейса USB CDC. Скопируйте USB-диагностику");
        return new Faces(control, data, in, out);
    }
    static Port androidPort(UsbDeviceConnection connection) {
        if (connection == null) return null;
        return new Port() {
            public boolean claim(UsbInterface face, boolean force) { return connection.claimInterface(face, force); }
            public boolean release(UsbInterface face) { return connection.releaseInterface(face); }
            public int control(int request, int value, int index, byte[] bytes, int length) {
                return connection.controlTransfer(0x21, request, value, index, bytes, length, 1000);
            }
            public int bulk(UsbEndpoint ep, byte[] bytes, int length, int timeout) {
                return connection.bulkTransfer(ep, bytes, length, timeout);
            }
            public void close() { connection.close(); }
        };
    }
    private final UsbDiagnostics diagnostics;
    private final Faces faces;
    private Port port;
    private boolean controlClaimed, dataClaimed;
    UsbCdcSession(Faces faces, UsbDiagnostics diagnostics) { this.faces = faces; this.diagnostics = diagnostics; }
    void open(Opener opener) throws Failure {
        // Defense in depth: even caller-supplied Faces must never detach an HID driver.
        if (faces.control.getInterfaceClass() != UsbConstants.USB_CLASS_COMM
                || faces.control.getInterfaceSubclass() != 2
                || faces.data.getInterfaceClass() != UsbConstants.USB_CLASS_CDC_DATA)
            throw new Failure("Недопустимые интерфейсы USB CDC");
        diagnostics.event("openDevice requested", 1);
        port = opener.open();
        diagnostics.event("openDevice", port == null ? 0 : 1);
        if (port == null) throw new Failure("Android не открыл USB-устройство. Проверьте разрешение USB и OTG");
        controlClaimed = claim(faces.control, "CDC control");
        dataClaimed = claim(faces.data, "CDC data");
    }
    private boolean claim(UsbInterface face, String stage) throws Failure {
        diagnostics.event(stage + " " + face.getId() + " claim requested", 1);
        boolean result = port.claim(face, false);
        diagnostics.event(stage + " " + face.getId() + " claim normal", result ? 1 : 0);
        if (!result) {
            result = port.claim(face, true);
            diagnostics.event(stage + " " + face.getId() + " claim force", result ? 1 : 0);
        }
        if (!result) throw new Failure("Не удалось захватить " + stage + " (интерфейс " + face.getId()
                + "). Закройте другие USB-приложения и переподключите OTG");
        return true;
    }
    void configure() throws Failure {
        byte[] coding = {0, (byte) 0xC2, 1, 0, 0, 0, 8};
        int result = port.control(0x20, 0, faces.control.getId(), coding, coding.length);
        diagnostics.event("SET_LINE_CODING", result);
        if (result != 7) throw new Failure("Не удалось настроить CDC: SET_LINE_CODING");
        result = port.control(0x22, 3, faces.control.getId(), null, 0);
        diagnostics.event("SET_CONTROL_LINE_STATE", result);
        if (result < 0) throw new Failure("Не удалось настроить CDC: DTR/RTS");
    }
    int read(byte[] bytes, int timeout) { return port.bulk(faces.in, bytes, bytes.length, timeout); }
    int write(byte[] bytes) { return port.bulk(faces.out, bytes, bytes.length, 1000); }
    @Override public void close() {
        if (port == null) return;
        try { if (dataClaimed) release(faces.data, "CDC data"); }
        finally {
            try { if (controlClaimed) release(faces.control, "CDC control"); }
            finally {
                try { port.close(); diagnostics.event("connection closed", 1); }
                catch (RuntimeException ignored) { diagnostics.event("connection close error", 1); }
                port = null; dataClaimed = controlClaimed = false;
            }
        }
    }
    private void release(UsbInterface face, String stage) {
        try { diagnostics.event(stage + " released", port.release(face) ? 1 : 0); }
        catch (RuntimeException ignored) { diagnostics.event(stage + " release error", 1); }
    }
}
