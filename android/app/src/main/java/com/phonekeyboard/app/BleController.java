package com.phonekeyboard.app;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.*;

/** All mutable state is confined to the main looper; GATT callbacks are marshalled to it. */
@SuppressLint("MissingPermission")
public final class BleController {
    public interface Listener {
        void onState(String message, boolean ready, boolean busy);
        void onDevice(BluetoothDevice device, String name, int rssi);
        void onError(String message);
        void onScanEnded();
    }
    private static final UUID SERVICE = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID VERSION = UUID.fromString("6e400004-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID AUTH = UUID.fromString("6e400005-b5a3-f393-e0a9-e50e24dcca9e");
    private boolean checkingAuthorization;private int authAttempts;
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx;
    private BluetoothGattCharacteristic pendingRx;
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private boolean scanning, pacing;
    private int protocol;
    public boolean supportsMouse(){return ready()&&protocol>=3;}
    private byte[] inFlight;
    private int queuedBytes;
    private Runnable writeTimeout, connectionTimeout;
    private final Runnable scanTimeout = () -> stopScan();

    public BleController(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        IntentFilter bonds=new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED);if(Build.VERSION.SDK_INT>=33)this.context.registerReceiver(bondReceiver,bonds,Context.RECEIVER_EXPORTED);else this.context.registerReceiver(bondReceiver,bonds);
    }
    private final BroadcastReceiver bondReceiver=new BroadcastReceiver(){public void onReceive(Context c,Intent intent){main.post(()->{if(gatt==null||!checkingAuthorization)return;BluetoothDevice device=intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);if(device==null||!device.equals(gatt.getDevice()))return;int state=device.getBondState();if(state==BluetoothDevice.BOND_BONDED)readAuthorization(gatt);else if(state==BluetoothDevice.BOND_NONE&&intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE,BluetoothDevice.BOND_NONE)==BluetoothDevice.BOND_BONDING)fail("Сопряжение отменено или PIN неверный. Откройте привязку через OTG заново");});}};
    private void readAuthorization(BluetoothGatt current){
        if(current!=gatt||!checkingAuthorization)return;BluetoothGattService service=current.getService(SERVICE);BluetoothGattCharacteristic auth=service==null?null:service.getCharacteristic(AUTH);if(auth==null||++authAttempts>20){fail("Плата не подтвердила владельца. Выполните привязку через OTG");return;}if(!current.readCharacteristic(auth))main.postDelayed(()->readAuthorization(current),150);
    }
    public BluetoothAdapter adapter() { return adapter; }
    public boolean ready() { return gatt != null && rx != null; }
    public boolean bonding(){return checkingAuthorization;}
    public void reconnectSaved(){if(gatt!=null||adapter==null)return;try{String address=context.getSharedPreferences("ble",0).getString("secureBoard",null);if(address!=null&&adapter.isEnabled())connect(adapter.getRemoteDevice(address));}catch(SecurityException|IllegalArgumentException ignored){}}
    public boolean busy() { return queuedBytes > 0 || pacing; }
    private void state(String text) { listener.onState(text, ready(), busy()); }

    public void scan() {
        disconnect(false);
        try {
            scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
            if (scanner == null) { listener.onError("Включите Bluetooth"); return; }
            scanning = true;
            scanner.startScan(Collections.singletonList(new ScanFilter.Builder()
                            .setServiceUuid(new ParcelUuid(SERVICE)).build()),
                    new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback);
            state("Ищем плату рядом…");
            main.postDelayed(scanTimeout, 10000);
        } catch (SecurityException | IllegalStateException ex) {
            stopScan();
            listener.onError("Не удалось запустить поиск. Проверьте Bluetooth и разрешения.");
        }
    }
    public void stopScan() {
        main.removeCallbacks(scanTimeout);
        boolean wasScanning = scanning;
        scanning = false;
        if (scanner != null) {
            try { scanner.stopScan(scanCallback); } catch (SecurityException | IllegalStateException ignored) {}
            scanner = null;
        }
        if (wasScanning) listener.onScanEnded();
    }
    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            main.post(() -> {
                if (!scanning) return;
                String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
                listener.onDevice(result.getDevice(), name == null ? "Плата BLE UART" : name, result.getRssi());
            });
        }
        @Override public void onScanFailed(int errorCode) {
            main.post(() -> {
                if (!scanning) return;
                stopScan(); listener.onError("Поиск Bluetooth завершился с ошибкой " + errorCode);
            });
        }
    };

    public void connect(BluetoothDevice device) {
        stopScan();
        disconnect(false);
        state("Подключаемся к плате…");
        try {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) { fail("Не удалось открыть соединение Bluetooth"); return; }
            BluetoothGatt current = gatt;
            connectionTimeout = () -> { if (gatt == current && !ready()) fail("Плата не ответила. Подключите её по USB и повторите."); };
            main.postDelayed(connectionTimeout, 15000);
        } catch (SecurityException | IllegalStateException ex) {
            fail("Не удалось подключиться. Проверьте разрешение Bluetooth.");
        }
    }
    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt deviceGatt, int status, int newState) {
            main.post(() -> {
                if (deviceGatt != gatt) return;
                if (status != BluetoothGatt.GATT_SUCCESS) { fail("Ошибка соединения (" + status + "). Повторите подключение."); return; }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    state("Проверяем сервис клавиатуры…");
                    if (!deviceGatt.discoverServices()) fail("Не удалось прочитать сервисы платы");
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    disconnect(false);
                    state("Связь с платой потеряна. Подключитесь снова.");
                }
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt deviceGatt, int status) {
            main.post(() -> {
                if (deviceGatt != gatt) return;
                BluetoothGattService service = status == BluetoothGatt.GATT_SUCCESS ? deviceGatt.getService(SERVICE) : null;
                BluetoothGattCharacteristic found = service == null ? null : service.getCharacteristic(RX);
                if (found == null || (found.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0) {
                    fail("На плате нет совместимой прошивки PhoneKeyboard"); return;
                }
                BluetoothGattCharacteristic version = service.getCharacteristic(VERSION);
                if (version == null) { fail("Обновите прошивку платы до PhoneKeyboard 0.2 для русской клавиатуры и сочетаний"); return; }
                pendingRx = found;
                state("Проверяем версию прошивки…");
                if (!deviceGatt.readCharacteristic(version)) fail("Не удалось проверить версию прошивки");
            });
        }
        @Override @SuppressWarnings("deprecation") public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            acceptRead(g, c.getUuid(), c.getValue(), status);
        }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
            acceptRead(g, c.getUuid(), value, status);
        }
        @Override public void onCharacteristicWrite(BluetoothGatt deviceGatt, BluetoothGattCharacteristic characteristic, int status) {
            main.post(() -> {
                if (deviceGatt != gatt || !characteristic.getUuid().equals(RX) || inFlight == null) return;
                if (writeTimeout != null) main.removeCallbacks(writeTimeout);
                if (status != BluetoothGatt.GATT_SUCCESS) { fail("Ошибка передачи. Часть текста могла попасть на компьютер."); return; }
                int length = inFlight.length;
                long pause=TextProtocol.transmissionDelay(inFlight);
                queuedBytes -= length;
                inFlight = null;
                pacing = true;
                state(queuedBytes == 0 ? "Передано плате" : "Передача · осталось " + queuedBytes + " байт");
                // GATT acknowledgement confirms buffering, not USB delivery. Allow the MCU to type.
                main.postDelayed(() -> {
                    if (deviceGatt != gatt) return;
                    pacing = false;
                    if (queuedBytes == 0) state("Подключено · можно печатать");
                    pump();
                }, pause);
            });
        }
    };
    private void acceptRead(BluetoothGatt deviceGatt, UUID uuid, byte[] value, int status) {
        main.post(() -> {
            if(deviceGatt==gatt&&AUTH.equals(uuid)&&checkingAuthorization){
                if(status==BluetoothGatt.GATT_SUCCESS&&value!=null&&value.length==1&&value[0]==1){checkingAuthorization=false;rx=pendingRx;pendingRx=null;context.getSharedPreferences("ble",0).edit().putString("secureBoard",deviceGatt.getDevice().getAddress()).apply();if(connectionTimeout!=null)main.removeCallbacks(connectionTimeout);state("Подключено · защищённое соединение");}
                else main.postDelayed(()->readAuthorization(deviceGatt),150);return;
            }
            if (deviceGatt != gatt || !VERSION.equals(uuid) || pendingRx == null) return;
            if(checkingAuthorization)return;
            if (status != BluetoothGatt.GATT_SUCCESS || value == null || value.length != 3
                    || value[0] != 'P' || value[1] != 'K' || (value[2] != 2&&value[2] != 3&&value[2] != 4)) {
                fail("Нужна прошивка PhoneKeyboard 0.2 (протокол 2)"); return;
            }
            protocol=value[2];
            if(protocol==4){checkingAuthorization=true;authAttempts=0;if(connectionTimeout!=null)main.removeCallbacks(connectionTimeout);BluetoothGatt current=gatt;connectionTimeout=()->{if(gatt==current&&!ready())fail("Истекло время сопряжения. Выполните привязку через OTG заново");};main.postDelayed(connectionTimeout,65000);state("Проверяем привязку. При запросе Android введите PIN с экрана OTG");try{BluetoothDevice device=gatt.getDevice();if(device.getBondState()==BluetoothDevice.BOND_BONDED)readAuthorization(gatt);else if(device.getBondState()==BluetoothDevice.BOND_NONE&&!device.createBond())fail("Не удалось начать сопряжение Bluetooth");}catch(SecurityException ex){fail("Разрешите подключение Bluetooth");}return;}
            rx = pendingRx; pendingRx = null;
            if (connectionTimeout != null) main.removeCallbacks(connectionTimeout);
            state("Подключено · можно печатать");
        });
    }

    public boolean send(byte[] data) {
        if (!ready()) { listener.onError("Сначала подключитесь к плате"); return false; }
        if (queuedBytes + data.length > TextProtocol.MAX_TEXT * TextProtocol.FRAME_SIZE + 1024) { listener.onError("Дождитесь окончания передачи"); return false; }
        // One complete 11-byte frame fits the default MTU and has its own typing budget.
        if(data.length%TextProtocol.FRAME_SIZE!=0) { listener.onError("Некорректная команда клавиатуры");return false; }
        for (int offset = 0; offset < data.length; offset += TextProtocol.FRAME_SIZE)
            queue.add(Arrays.copyOfRange(data, offset, offset+TextProtocol.FRAME_SIZE));
        queuedBytes += data.length;
        state("Передача · осталось " + queuedBytes + " байт");
        pump();
        return true;
    }
    public boolean sendMouse(byte[] frame,boolean motion){
        if(!supportsMouse())return false;
        // Never accumulate stale cursor movements behind text or a slow radio.
        if(motion&&queuedBytes>=44)return false;
        if(!motion){
            // Button transitions supersede unsent movement, but preserve earlier button transitions.
            java.util.Iterator<byte[]> it=queue.iterator();while(it.hasNext()){byte[] pending=it.next();if(pending[2]==3&&(pending[4]!=0||pending[5]!=0||pending[6]!=0||pending[7]!=0)){it.remove();queuedBytes-=pending.length;}}
        }
        return send(frame);
    }
    @SuppressWarnings("deprecation")
    private void pump() {
        if (!ready() || inFlight != null || pacing || queue.isEmpty()) return;
        inFlight = queue.removeFirst();
        BluetoothGatt current = gatt;
        boolean started;
        try {
            if (Build.VERSION.SDK_INT >= 33)
                started = gatt.writeCharacteristic(rx, inFlight, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS;
            else {
                rx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                rx.setValue(inFlight);
                started = gatt.writeCharacteristic(rx);
            }
        } catch (SecurityException | IllegalStateException ex) { started = false; }
        if (!started) { fail("Плата не приняла данные. Подключитесь снова."); return; }
        writeTimeout = () -> { if (gatt == current && inFlight != null) fail("Нет подтверждения передачи. Повторная отправка автоматически не выполняется."); };
        main.postDelayed(writeTimeout, 5000);
    }
    private void fail(String message) {
        disconnect(false);
        listener.onError(message);
    }
    public void disconnect(boolean announce) {
        stopScan();
        if (connectionTimeout != null) main.removeCallbacks(connectionTimeout);
        if (writeTimeout != null) main.removeCallbacks(writeTimeout);
        queue.clear(); queuedBytes = 0; inFlight = null; pacing = false; rx = null; pendingRx = null;protocol=0;checkingAuthorization=false;
        BluetoothGatt old = gatt; gatt = null;
        if (old != null) {
            try { old.disconnect(); old.close(); } catch (SecurityException ignored) {}
        }
        if (announce) state("Не подключено");
    }
    public void close() { disconnect(false);context.unregisterReceiver(bondReceiver); main.removeCallbacksAndMessages(null); }
}
