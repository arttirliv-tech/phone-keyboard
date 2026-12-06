package com.phonekeyboard.app;

import android.hardware.usb.*;
import android.os.Parcelable;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

final class UsbTestDevices {
    static UsbInterface face(int id, int cls, int sub, UsbEndpoint... endpoints) {
        UsbInterface face = ReflectionHelpers.callConstructor(UsbInterface.class,
                from(int.class,id),from(int.class,0),from(String.class,"secret-interface"),
                from(int.class,cls),from(int.class,sub),from(int.class,1));
        ReflectionHelpers.setField(face,"mEndpoints",endpoints);
        return face;
    }
    static UsbEndpoint endpoint(int address, int type, int packet) {
        return ReflectionHelpers.callConstructor(UsbEndpoint.class,from(int.class,address),
                from(int.class,type),from(int.class,packet),from(int.class,0));
    }
    static UsbDevice device(String product, UsbInterface... faces) {
        UsbConfiguration config = ReflectionHelpers.callConstructor(UsbConfiguration.class,
                from(int.class,1),from(String.class,"secret-config"),from(int.class,0x80),from(int.class,50));
        ReflectionHelpers.setField(config,"mInterfaces",faces);
        UsbDevice device = Shadow.newInstanceOf(UsbDevice.class);
        ReflectionHelpers.setField(device,"mName","/dev/bus/usb/001/002");
        ReflectionHelpers.setField(device,"mVendorId",product.equals("PhoneKeyboard")?0x239A:0x1A86);
        ReflectionHelpers.setField(device,"mProductId",product.equals("PhoneKeyboard")?0x8029:0x8040);
        ReflectionHelpers.setField(device,"mProductName",product);
        ReflectionHelpers.setField(device,"mManufacturerName","secret-manufacturer");
        ReflectionHelpers.setField(device,"mConfigurations",new UsbConfiguration[]{config});
        return device;
    }
    static UsbDevice board(String product) {
        return device(product,face(0,3,1,endpoint(0x81,3,8)),face(1,3,1,endpoint(0x82,3,5)),
                face(2,2,2,endpoint(0x84,3,8)),face(3,10,0,endpoint(3,2,64),endpoint(0x83,2,64)));
    }
}
