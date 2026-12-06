package com.phonekeyboard.app;

import android.app.Application;
import android.hardware.usb.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=Application.class)
public class UsbCdcSessionTest {
    static class FakePort implements UsbCdcSession.Port {
        final List<String> calls = new ArrayList<>();
        final Set<String> failures = new HashSet<>();
        boolean releaseThrows;
        int coding=7, lines=0;
        public boolean claim(UsbInterface f, boolean force) {
            String key="claim "+f.getId()+" "+force; calls.add(key); return !failures.contains(key);
        }
        public boolean release(UsbInterface f) {
            calls.add("release "+f.getId()); if(releaseThrows)throw new IllegalStateException("secret"); return true;
        }
        public int control(int request,int value,int index,byte[] data,int length) {
            calls.add("control "+request+" "+index); return request==0x20?coding:lines;
        }
        public int bulk(UsbEndpoint endpoint,byte[] bytes,int length,int timeout) { return 0; }
        public void close() { calls.add("close"); }
    }
    private UsbDiagnostics diagnostics;
    private UsbCdcSession.Faces faces;
    @Before public void setup() throws Exception {
        diagnostics=new UsbDiagnostics();diagnostics.reset();
        faces=UsbCdcSession.select(UsbTestDevices.board("PhoneKeyboard CH573F"));
    }
    @Test public void normalClaimsDoNotDetachAnyDriverAndNeverTouchHid() throws Exception {
        FakePort port=new FakePort();
        try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){s.open(()->port);s.configure();}
        assertEquals(Arrays.asList("claim 2 false","claim 3 false","control 32 2","control 34 2","release 3","release 2","close"),port.calls);
    }
    @Test public void retriesEachBusyCdcInterfaceWithForce() throws Exception {
        FakePort port=new FakePort();port.failures.addAll(Arrays.asList("claim 2 false","claim 3 false"));
        try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){s.open(()->port);}
        assertEquals(Arrays.asList("claim 2 false","claim 2 true","claim 3 false","claim 3 true","release 3","release 2","close"),port.calls);
        assertTrue(diagnostics.report().contains("CDC data 3 claim force=1"));
    }
    @Test public void openFailureIsDistinctAndDoesNotClaim() throws Exception {
        try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){
            try{s.open(()->null);fail();}catch(UsbCdcSession.Failure ex){assertTrue(ex.getMessage().contains("не открыл USB"));}
        }
        assertTrue(diagnostics.report().contains("openDevice=0"));assertFalse(diagnostics.report().contains("claim normal"));
    }
    @Test public void controlFailureClosesWithoutReleasingUnclaimedInterfaces() throws Exception {
        FakePort port=new FakePort();port.failures.addAll(Arrays.asList("claim 2 false","claim 2 true"));
        try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){
            try{s.open(()->port);fail();}catch(UsbCdcSession.Failure ex){assertTrue(ex.getMessage().contains("CDC control"));}
        }
        assertEquals(Arrays.asList("claim 2 false","claim 2 true","close"),port.calls);
    }
    @Test public void dataFailureReleasesOnlyClaimedControlAndAllowsRetry() throws Exception {
        FakePort port=new FakePort();port.failures.addAll(Arrays.asList("claim 3 false","claim 3 true"));
        try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){
            try{s.open(()->port);fail();}catch(UsbCdcSession.Failure ex){assertTrue(ex.getMessage().contains("CDC data"));}
        }
        assertEquals(Arrays.asList("claim 2 false","claim 3 false","claim 3 true","release 2","close"),port.calls);
        port.calls.clear();port.failures.clear();
        try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){s.open(()->port);}
        assertEquals("close",port.calls.get(port.calls.size()-1));
    }
    @Test public void releaseExceptionsStillReleaseOtherInterfaceAndCloseOnce() throws Exception {
        FakePort port=new FakePort();port.releaseThrows=true;
        UsbCdcSession s=new UsbCdcSession(faces,diagnostics);s.open(()->port);s.close();s.close();
        assertEquals(Arrays.asList("claim 2 false","claim 3 false","release 3","release 2","close"),port.calls);
        assertFalse(diagnostics.report().contains("secret"));
    }
    @Test public void configurationFailuresAreSeparatedAndAlwaysCleanedUp() throws Exception {
        for(boolean coding:new boolean[]{true,false}){
            FakePort port=new FakePort();if(coding)port.coding=-1;else port.lines=-1;
            try(UsbCdcSession s=new UsbCdcSession(faces,diagnostics)){
                s.open(()->port);try{s.configure();fail();}catch(UsbCdcSession.Failure ex){assertTrue(ex.getMessage().contains(coding?"SET_LINE_CODING":"DTR/RTS"));}
            }
            assertEquals("close",port.calls.get(port.calls.size()-1));
        }
    }
    @Test public void cannotClaimHidEvenWhenCallerPassesWrongFaces() throws Exception {
        FakePort port=new FakePort();
        UsbCdcSession.Faces wrong=new UsbCdcSession.Faces(UsbTestDevices.face(0,3,1),faces.data,faces.in,faces.out);
        try(UsbCdcSession s=new UsbCdcSession(wrong,diagnostics)){
            try{s.open(()->port);fail();}catch(UsbCdcSession.Failure expected){}
        }
        assertTrue(port.calls.isEmpty());
    }
    @Test public void rejectsMissingBulkEndpointsAndAmbiguousCdc() throws Exception {
        for(UsbDevice device:new UsbDevice[]{
                UsbTestDevices.device("PhoneKeyboard CH573F",UsbTestDevices.face(2,2,2),UsbTestDevices.face(3,10,0,UsbTestDevices.endpoint(0x83,2,64))),
                UsbTestDevices.device("PhoneKeyboard CH573F",faces.control,faces.data,UsbTestDevices.face(4,2,2))}){
            try{UsbCdcSession.select(device);fail();}catch(UsbCdcSession.Failure expected){}
        }
    }
    @Test public void diagnosticDeviceInventoryExcludesDeviceStringsAndPayloads() {
        diagnostics.device(UsbTestDevices.board("PhoneKeyboard CH573F"));String report=diagnostics.report();
        assertTrue(report.contains("1A86:8040"));assertTrue(report.contains("interface 0 class/subclass/protocol 3/1/1"));
        assertFalse(report.contains("secret-"));assertFalse(report.contains("/dev/bus"));assertFalse(report.contains("PKPAIR1"));
    }
}
