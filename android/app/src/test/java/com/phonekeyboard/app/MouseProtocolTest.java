package com.phonekeyboard.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class MouseProtocolTest {
    @Test public void signedMotionAndChecksum(){byte[] frame=MouseProtocol.report(1,127,-127,-1,1);assertEquals(11,frame.length);assertEquals(3,frame[2]);assertEquals(-127,frame[5]);int xor=0;for(int i=1;i<11;i++)xor^=frame[i]&255;assertEquals(0,xor);assertEquals(8,TextProtocol.transmissionDelay(frame));}
    @Test public void rejectsInvalidReports(){for(int[] values:new int[][]{{8,0,0,0,0},{0,128,0,0,0},{0,0,-128,0,0},{0,0,0,128,0}}){try{MouseProtocol.report(values[0],values[1],values[2],values[3],values[4]);fail();}catch(IllegalArgumentException expected){}}}
}
