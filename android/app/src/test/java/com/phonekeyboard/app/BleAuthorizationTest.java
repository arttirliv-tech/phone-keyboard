package com.phonekeyboard.app;

import android.app.Application;
import android.bluetooth.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=Application.class)
public class BleAuthorizationTest {
    private static void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private static void read(BleController b,BluetoothGatt g,String uuid,byte[] value)throws Exception{Method m=BleController.class.getDeclaredMethod("acceptRead",BluetoothGatt.class,UUID.class,byte[].class,int.class);m.setAccessible(true);m.invoke(b,g,UUID.fromString(uuid),value,BluetoothGatt.GATT_SUCCESS);ShadowLooper.idleMainLooper();}
    private static final String VERSION="6e400004-b5a3-f393-e0a9-e50e24dcca9e",AUTH="6e400005-b5a3-f393-e0a9-e50e24dcca9e";
    @Test public void secureFirmwareCannotSendUntilProtectedOwnerConfirmation()throws Exception{
        Application app=RuntimeEnvironment.getApplication();BleController b=new BleController(app,new BleController.Listener(){public void onState(String s,boolean r,boolean busy){}public void onDevice(BluetoothDevice d,String n,int r){}public void onError(String s){fail(s);}public void onScanEnded(){}});
        try{
            BluetoothDevice device=BluetoothAdapter.getDefaultAdapter().getRemoteDevice("01:02:03:04:05:06");Shadows.shadowOf(device).setCreatedBond(true);BluetoothGatt g=ShadowBluetoothGatt.newInstance(device);set(b,"gatt",g);set(b,"pendingRx",new BluetoothGattCharacteristic(UUID.randomUUID(),BluetoothGattCharacteristic.PROPERTY_WRITE,0));read(b,g,VERSION,new byte[]{'P','K',4});assertFalse(b.ready());assertTrue(b.bonding());read(b,g,AUTH,new byte[]{0});assertFalse(b.ready());read(b,g,AUTH,new byte[]{1});assertTrue(b.ready());assertFalse(b.bonding());assertTrue(b.supportsMouse());assertEquals(device.getAddress(),app.getSharedPreferences("ble",0).getString("secureBoard",null));
            b.disconnect(false);read(b,g,AUTH,new byte[]{1});assertFalse(b.ready());
        }finally{b.close();}
    }
    @Test public void legacyFirmwareStillUsesPreviousKeyboardProtocol()throws Exception{
        BleController b=new BleController(RuntimeEnvironment.getApplication(),new BleController.Listener(){public void onState(String s,boolean r,boolean busy){}public void onDevice(BluetoothDevice d,String n,int r){}public void onError(String s){fail(s);}public void onScanEnded(){}});
        try{BluetoothGatt g=ShadowBluetoothGatt.newInstance(BluetoothAdapter.getDefaultAdapter().getRemoteDevice("01:02:03:04:05:07"));set(b,"gatt",g);set(b,"pendingRx",new BluetoothGattCharacteristic(UUID.randomUUID(),BluetoothGattCharacteristic.PROPERTY_WRITE,0));read(b,g,VERSION,new byte[]{'P','K',3});assertTrue(b.ready());assertFalse(b.bonding());}finally{b.close();}
    }
}
