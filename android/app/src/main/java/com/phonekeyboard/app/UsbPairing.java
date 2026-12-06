package com.phonekeyboard.app;

import android.app.PendingIntent;
import android.content.*;
import android.hardware.usb.*;
import android.net.Uri;
import android.os.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.regex.*;

/** Local CDC control channel only. Never claims the keyboard or mouse interfaces. */
public final class UsbPairing implements AutoCloseable {
    public interface Listener { void pin(String value); void error(String message); }
    private final Context context;
    private final UsbManager manager;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final UsbDiagnostics diagnostics = new UsbDiagnostics();
    private final String action;
    interface DeviceOpener { UsbCdcSession.Port open(UsbDevice device); }
    private final DeviceOpener opener;
    private UsbDevice pending;
    private PendingIntent permissionIntent;
    private Uri permissionUri;
    private boolean busy;
    private volatile boolean closed;
    private final Runnable permissionTimeout = () -> {
        if (pending != null && !closed) {
            diagnostics.event("permission timeout", 1);
            finishError("Нет ответа на запрос USB. Повторите привязку и разрешите доступ к плате");
        }
    };

    public UsbPairing(Context context, Listener listener) {
        this(context, listener, null);
    }
    UsbPairing(Context context, Listener listener, DeviceOpener opener) {
        this.context = context; this.listener = listener;
        manager = context.getSystemService(UsbManager.class);
        this.opener = opener != null ? opener : device -> UsbCdcSession.androidPort(manager.openDevice(device));
        action = context.getPackageName() + ".USB_PAIR_PERMISSION." + UUID.randomUUID();
        IntentFilter filter = new IntentFilter(action);
        filter.addDataScheme("phonekeyboard");
        // Immutable PendingIntent supplied by this package; never trusts broadcast extras.
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else context.registerReceiver(receiver, filter);
        diagnostics.reset();
    }
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (closed || pending == null || !action.equals(intent.getAction())
                    || !permissionUri.equals(intent.getData())) return;
            UsbDevice device = pending;
            boolean allowed = manager.hasPermission(device);
            diagnostics.event("permission result", allowed ? 1 : 0);
            if (allowed) run(device); else finishError("Не разрешён доступ к USB-плате. Повторите привязку и разрешите USB");
        }
    };
    public String diagnosticReport() { return diagnostics.report(); }

    public void start() {
        if (busy || closed) return;
        diagnostics.reset();
        busy = true;
        try {
            if (manager == null) throw new UsbCdcSession.Failure("На телефоне недоступен USB Host / OTG");
            UsbDevice found = null;
            diagnostics.event("attached devices", manager.getDeviceList().size());
            for (UsbDevice device : manager.getDeviceList().values()) {
                if (BoardProfile.identify(device.getVendorId(), device.getProductId(), device.getProductName()) == null) continue;
                diagnostics.device(device);
                if (found != null) throw new UsbCdcSession.Failure("Оставьте подключённой только одну плату PhoneKeyboard");
                found = device;
            }
            if (found == null) throw new UsbCdcSession.Failure("Подключите плату PhoneKeyboard к этому телефону через OTG");
            UsbCdcSession.select(found);
            boolean allowed = manager.hasPermission(found);
            diagnostics.event("permission existing", allowed ? 1 : 0);
            if (allowed) run(found);
            else {
                pending = found;
                permissionUri = Uri.parse("phonekeyboard://usb-permission/" + UUID.randomUUID());
                permissionIntent = PendingIntent.getBroadcast(context, 0, new Intent(action)
                        .setPackage(context.getPackageName()).setData(permissionUri), PendingIntent.FLAG_IMMUTABLE);
                main.postDelayed(permissionTimeout, 45000);
                diagnostics.event("permission requested", 1);
                manager.requestPermission(found, permissionIntent);
            }
        } catch (UsbCdcSession.Failure ex) { finishError(ex.getMessage()); }
        catch (RuntimeException ex) { diagnostics.event("USB discovery or permission exception", 1); finishError("Ошибка поиска или разрешения USB. Скопируйте USB-диагностику"); }
    }
    private void clearPermission() {
        pending = null;
        main.removeCallbacks(permissionTimeout);
        if (permissionIntent != null) { permissionIntent.cancel(); permissionIntent = null; }
        permissionUri = null;
    }
    private void checkActive(UsbDevice device) throws UsbCdcSession.Failure, InterruptedException {
        if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedException();
        UsbDevice attached = manager.getDeviceList().get(device.getDeviceName());
        if (attached == null || attached.getDeviceId() != device.getDeviceId()) {
            diagnostics.event("device detached", 1);
            throw new UsbCdcSession.Failure("USB-плата отключена. Переподключите OTG и повторите привязку");
        }
        if (!manager.hasPermission(device)) {
            diagnostics.event("permission lost", 1);
            throw new UsbCdcSession.Failure("Разрешение USB потеряно. Повторите привязку");
        }
    }
    private void run(UsbDevice device) {
        clearPermission();
        worker.execute(() -> {
            String resultPin = null, error = null;
            byte[] command = null, buffer = new byte[128];
            try {
                checkActive(device);
                try (UsbCdcSession session = new UsbCdcSession(UsbCdcSession.select(device), diagnostics)) {
                    session.open(() -> opener.open(device));
                    checkActive(device);
                    session.configure();
                    Thread.sleep(150);
                    for (int i = 0; i < 3; i++) if (session.read(buffer, 50) <= 0) break;
                    checkActive(device);
                    BoardProfile.Platform platform = BoardProfile.identify(device.getVendorId(), device.getProductId(), device.getProductName());
                    String suppliedPin = BoardProfile.createPin(platform);
                    command = BoardProfile.pairingCommand(platform, suppliedPin).getBytes(StandardCharsets.US_ASCII);
                    int count = session.write(command);
                    diagnostics.event("pair command complete", count == command.length ? 1 : 0);
                    if (count != command.length) throw new UsbCdcSession.Failure("Плата не приняла команду привязки");
                    Arrays.fill(command, (byte) 0);
                    StringBuilder response = new StringBuilder();
                    long until = SystemClock.elapsedRealtime() + 4000;
                    while (SystemClock.elapsedRealtime() < until) {
                        checkActive(device);
                        count = session.read(buffer, 200);
                        if (count <= 0) continue;
                        response.append(new String(buffer, 0, count, StandardCharsets.US_ASCII));
                        String pin = parsePin(response.toString());
                        if (pin != null) {
                            if (suppliedPin != null && !suppliedPin.equals(pin)) {
                                diagnostics.event("pair confirmation mismatch", 1);
                                throw new UsbCdcSession.Failure("Плата подтвердила другой PIN. Повторите привязку");
                            }
                            resultPin = pin;
                            diagnostics.event("pair confirmed", 1);
                            break;
                        }
                        if (response.length() > 512) break;
                    }
                    if (resultPin == null) {
                        diagnostics.event("pair response timeout or invalid", 1);
                        throw new UsbCdcSession.Failure("Плата не ответила корректным подтверждением. Проверьте OTG и защищённую прошивку 0.5+");
                    }
                }
            } catch (UsbCdcSession.Failure ex) { error = ex.getMessage(); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); diagnostics.event("cancelled", 1); error = "USB-привязка отменена"; }
            catch (RuntimeException ex) { diagnostics.event("USB operation exception", 1); error = "Ошибка обмена USB. Скопируйте USB-диагностику"; }
            finally { if (command != null) Arrays.fill(command, (byte) 0); Arrays.fill(buffer, (byte) 0); }
            // Cleanup precedes the callback so retries cannot race the old connection.
            String pin = resultPin, message = error;
            if (!closed) main.post(() -> {
                busy = false;
                if (closed) return;
                if (message != null) listener.error(message); else listener.pin(pin);
            });
        });
    }
    static String parsePin(String response) {
        Matcher match = Pattern.compile("(?:^|[\\r\\n])PKPAIR1 PIN=([0-9]{6}) TIMEOUT=60[\\r\\n]").matcher(response);
        return match.find() ? match.group(1) : null;
    }
    private void finishError(String message) { clearPermission(); busy = false; if (!closed) listener.error(message); }
    @Override public void close() {
        if (closed) return;
        closed = true; clearPermission();
        context.unregisterReceiver(receiver);
        // Worker owns release/close. Every transfer has a bounded timeout on cancellation.
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
