package com.phonekeyboard.app;

import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,28,31,33,35},application=Application.class)
public class UsbPairingFlowTest {
    private Application app;
    private UsbManager manager;
    private UsbDevice board;
    private UsbPairing pairing;
    private final List<String> errors=new ArrayList<>(), pins=new ArrayList<>();
    private final ProtocolPort port=new ProtocolPort();
    private final UsbPairing.Listener listener=new UsbPairing.Listener(){
        public void error(String value){errors.add(value);}
        public void pin(String value){assertTrue("Callback must follow cleanup",port.closed);pins.add(value);}
    };
    private static class ProtocolPort extends UsbCdcSessionTest.FakePort {
        volatile boolean closed, sent, malformed, mismatch, crash, partial;
        volatile byte[] written;
        volatile CountDownLatch readEntered, waitForClose;
        private byte[] response;
        private int offset;
        @Override public boolean claim(UsbInterface f,boolean force){
            if(f.getInterfaceClass()==3)throw new AssertionError("HID claimed");return super.claim(f,force);
        }
        @Override public int bulk(UsbEndpoint ep,byte[] bytes,int length,int timeout){
            if(ep.getDirection()==UsbConstants.USB_DIR_OUT){
                if(crash)throw new IllegalStateException("PKPAIR1 PIN=987654 secret-token");
                written=bytes;String command=new String(bytes,0,length,StandardCharsets.US_ASCII);
                String pin=command.equals("PAIR\n")?"012345":command.substring(5,11);
                String reply=malformed?"PKPAIR1 ERROR=STORAGE\n":
                        "PKPAIR1 PIN="+(mismatch?(pin.equals("000000")?"999999":"000000"):pin)+" TIMEOUT=60\r\n";
                response=reply.getBytes(StandardCharsets.US_ASCII);sent=true;
                return partial?length-1:length;
            }
            if(!sent)return 0;
            if(readEntered!=null){readEntered.countDown();try{waitForClose.await(2,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}return 0;}
            if(offset<response.length){int count=Math.min(9,response.length-offset);System.arraycopy(response,offset,bytes,0,count);offset+=count;return count;}
            org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(timeout));return -1;
        }
        @Override public void close(){super.close();closed=true;}
    }
    @Before public void setup(){
        app=RuntimeEnvironment.getApplication();manager=app.getSystemService(UsbManager.class);
        board=UsbTestDevices.board("PhoneKeyboard CH573F");Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,false);
        pairing=new UsbPairing(app,listener,device->port);
    }
    @After public void close() throws Exception {
        pairing.close();pairing.close();
        ExecutorService worker=ReflectionHelpers.getField(pairing,"worker");
        assertTrue("Worker must stop",worker.awaitTermination(3,TimeUnit.SECONDS));
    }
    private PendingIntent permission(){return ReflectionHelpers.getField(pairing,"permissionIntent");}
    private void grant() throws Exception {
        Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);
        permission().send();ShadowLooper.idleMainLooper();
    }
    private void awaitResult() throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
        while(pins.isEmpty()&&errors.isEmpty()&&System.nanoTime()<until){Thread.sleep(10);ShadowLooper.idleMainLooper();}
        assertFalse("No completion callback",pins.isEmpty()&&errors.isEmpty());
    }
    @Test public void immutablePackageScopedPermissionDeliversAndPairsWithFragmentedResponse() throws Exception {
        pairing.start();PendingIntent pending=permission();assertNotNull(pending);
        Intent intent=Shadows.shadowOf(pending).getSavedIntent();
        assertEquals(app.getPackageName(),intent.getPackage());assertEquals("phonekeyboard",intent.getData().getScheme());
        assertTrue(Shadows.shadowOf(app).hasReceiverForIntent(intent));
        if(Build.VERSION.SDK_INT>=31)assertTrue(pending.isImmutable());
        grant();awaitResult();assertEquals(1,pins.size());assertTrue(errors.isEmpty());
        assertTrue(pairing.diagnosticReport().contains("pair confirmed=1"));
        assertFalse(pairing.diagnosticReport().contains(pins.get(0)));
        for(byte value:port.written)assertEquals(0,value);
        assertEquals(Arrays.asList("claim 2 false","claim 3 false","control 32 2","control 34 2","release 3","release 2","close"),port.calls);
    }
    @Test public void forgedGrantExtraCannotReplaceManagerPermission() throws Exception {
        pairing.start();PendingIntent pending=permission();pending.send(app,0,new Intent().putExtra(UsbManager.EXTRA_PERMISSION_GRANTED,true));
        ShadowLooper.idleMainLooper();assertEquals(1,errors.size());assertTrue(port.calls.isEmpty());
    }
    @Test public void timeoutAllowsRetryAndOldPermissionIntentIsCancelled() throws Exception {
        pairing.start();PendingIntent stale=permission();pairing.start();assertSame(stale,permission());
        ShadowLooper.idleMainLooper(46,TimeUnit.SECONDS);assertEquals(1,errors.size());
        pairing.start();assertNotEquals(stale,permission());
        try{stale.send();fail("Stale permission request survived");}catch(PendingIntent.CanceledException expected){}
        errors.clear();grant();awaitResult();assertEquals(1,pins.size());
    }
    @Test public void detachedBoardIsRejectedAfterPermissionResult() throws Exception {
        pairing.start();Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);
        PendingIntent pending=permission();Shadows.shadowOf(manager).removeUsbDevice(board);
        pending.send();ShadowLooper.idleMainLooper();awaitResult();assertTrue(pins.isEmpty());assertTrue(port.calls.isEmpty());
    }
    @Test public void mismatchCannotEnablePairing() throws Exception {
        port.mismatch=true;Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);
        pairing.start();awaitResult();assertTrue(pins.isEmpty());assertTrue(errors.get(0).contains("другой PIN"));assertTrue(port.closed);
    }
    @Test public void malformedResponseTimesOutWithoutExposingPayload() throws Exception {
        port.malformed=true;Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);
        pairing.start();awaitResult();assertTrue(pins.isEmpty());assertFalse(pairing.diagnosticReport().contains("STORAGE"));assertTrue(port.closed);
    }
    @Test public void exceptionAndPartialWritesWipeCommandAndNeverExposeSecrets() throws Exception {
        port.crash=true;Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);
        pairing.start();awaitResult();assertFalse(errors.get(0).contains("987654"));assertFalse(pairing.diagnosticReport().contains("secret-token"));assertTrue(port.closed);
    }
    @Test public void partialWriteWipesCommandAndCloses() throws Exception {
        port.partial=true;Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);
        pairing.start();awaitResult();assertTrue(pins.isEmpty());assertTrue(port.closed);for(byte value:port.written)assertEquals(0,value);
    }
    @Test public void closeDuringReadReleasesCdcAndSuppressesLateCallback() throws Exception {
        port.readEntered=new CountDownLatch(1);port.waitForClose=new CountDownLatch(1);
        Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);pairing.start();
        assertTrue(port.readEntered.await(3,TimeUnit.SECONDS));pairing.close();
        ExecutorService worker=ReflectionHelpers.getField(pairing,"worker");assertTrue(worker.awaitTermination(3,TimeUnit.SECONDS));
        ShadowLooper.idleMainLooper();assertTrue(port.closed);assertTrue(pins.isEmpty());assertTrue(errors.isEmpty());
    }
    @Test public void preservesNrfAndCh582PinProtocols() throws Exception {
        for(String product:new String[]{"PhoneKeyboard","PhoneKeyboard CH582F"}){
            pairing.close();Shadows.shadowOf(manager).removeUsbDevice(board);board=UsbTestDevices.board(product);
            Shadows.shadowOf(manager).addOrUpdateUsbDevice(board,true);ProtocolPort other=new ProtocolPort();
            List<String> received=new ArrayList<>();CountDownLatch done=new CountDownLatch(1);
            pairing=new UsbPairing(app,new UsbPairing.Listener(){public void error(String v){errors.add(v);done.countDown();}public void pin(String v){received.add(v);done.countDown();}},device->other);
            pairing.start();long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while(done.getCount()>0&&System.nanoTime()<until){Thread.sleep(10);ShadowLooper.idleMainLooper();}
            assertEquals(1,received.size());assertTrue(other.closed);if(product.equals("PhoneKeyboard"))assertEquals("012345",received.get(0));
        }
    }
}
