package com.phonekeyboard.app;

/** Mouse extension: fixed 11-byte frames, separate from keyboard protocol 2. */
public final class MouseProtocol {
    private MouseProtocol() {}
    public static byte[] report(int buttons,int x,int y,int wheel,int pan){
        if(buttons<0||buttons>7)throw new IllegalArgumentException("Неизвестная кнопка мыши");
        for(int v:new int[]{x,y,wheel,pan})if(v< -127||v>127)throw new IllegalArgumentException("Слишком большое смещение мыши");
        byte[] frame={0,(byte)0xA5,3,(byte)buttons,(byte)x,(byte)y,(byte)wheel,(byte)pan,0,0,0};
        for(int i=1;i<10;i++)frame[10]^=frame[i];return frame;
    }
}
