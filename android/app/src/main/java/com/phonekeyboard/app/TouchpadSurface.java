package com.phonekeyboard.app;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Relative touchpad; motion is batched, button reports retain ordering. */
public final class TouchpadSurface extends LinearLayout {
    public interface Sender { boolean send(byte[] frame,boolean motion); }
    private final Sender sender;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Button drag;
    private boolean dragging,active;
    private float dx,dy,scroll;
    private int buttons(){return dragging?1:0;}
    private final Runnable tick=new Runnable(){public void run(){
        if(!active)return;
        int x=clamp((int)dx),y=clamp((int)dy),w=clamp((int)scroll);
        if(x!=0||y!=0||w!=0||dragging){if(sender.send(MouseProtocol.report(buttons(),x,y,w,0),true)){dx-=x;dy-=y;scroll-=w;}}
        handler.postDelayed(this,20);
    }};
    private static int clamp(int v){return Math.max(-127,Math.min(127,v));}
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    public TouchpadSurface(Context context,Sender sender){
        super(context);this.sender=sender;setOrientation(VERTICAL);setTag("mouse-surface");
        addView(new Pad(context),new LayoutParams(-1,0,1));
        LinearLayout row=new LinearLayout(context);
        Button left=button("Левая",()->click(1));Button right=button("Правая",()->click(2));
        drag=button("Тянуть: выкл",()->{dragging=!dragging;dx=dy=scroll=0;if(!sender.send(MouseProtocol.report(buttons(),0,0,0,0),false))dragging=false;updateDrag();});
        for(Button b:new Button[]{left,right,drag,button("Колесо ↑",()->sender.send(MouseProtocol.report(buttons(),0,0,1,0),false)),button("Колесо ↓",()->sender.send(MouseProtocol.report(buttons(),0,0,-1,0),false))}){
            LayoutParams p=new LayoutParams(0,dp(34),1);p.setMargins(dp(2),dp(2),dp(2),0);row.addView(b,p);
        }addView(row,new LayoutParams(-1,dp(36)));
    }
    private Button button(String title,Runnable action){Button b=KeyboardTheme.button(getContext(),false,false);b.setText(title);b.setTextSize(11);b.setOnClickListener(v->action.run());return b;}
    private void updateDrag(){drag.setText(dragging?"Тянуть: вкл":"Тянуть: выкл");drag.setSelected(dragging);}
    private void click(int button){
        // A click also ends any active drag.
        dragging=false;updateDrag();sender.send(MouseProtocol.report(button,0,0,0,0),false);sender.send(MouseProtocol.report(0,0,0,0,0),false);
    }
    public void active(boolean value){if(active==value)return;active=value;handler.removeCallbacks(tick);if(value)handler.post(tick);else release();}
    public void release(){dx=dy=scroll=0;if(dragging)sender.send(MouseProtocol.report(0,0,0,0,0),false);dragging=false;updateDrag();}
    @Override protected void onDetachedFromWindow(){active(false);super.onDetachedFromWindow();}
    private final class Pad extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float x,y,startX,startY;private long began;private boolean moved,multi;
        Pad(Context c){super(c);setTag("touchpad");setContentDescription("Тачпад: один палец — курсор, тап — левый клик, два пальца — прокрутка или правый клик");setBackground(KeyboardTheme.surface(c,false,2));}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);paint.setColor(Color.rgb(75,115,120));paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(dp(18));canvas.drawText("Тачпад",getWidth()/2f,getHeight()/2f-dp(10),paint);paint.setTextSize(dp(12));canvas.drawText("Один палец — курсор · тап — клик",getWidth()/2f,getHeight()/2f+dp(14),paint);canvas.drawText("Два пальца — прокрутка · тап — правый клик",getWidth()/2f,getHeight()/2f+dp(34),paint);}
        private float mean(MotionEvent e,boolean horizontal){float sum=0;for(int i=0;i<e.getPointerCount();i++)sum+=horizontal?e.getX(i):e.getY(i);return sum/e.getPointerCount();}
        @Override public boolean onTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:x=startX=e.getX();y=startY=e.getY();began=e.getEventTime();moved=multi=false;return true;
                case MotionEvent.ACTION_POINTER_DOWN:multi=true;x=startX=mean(e,true);y=startY=mean(e,false);return true;
                case MotionEvent.ACTION_MOVE:
                    float nx=mean(e,true),ny=mean(e,false);float mx=nx-x,my=ny-y;
                    if(Math.abs(nx-startX)+Math.abs(ny-startY)>dp(6))moved=true;
                    if(e.getPointerCount()>1){multi=true;scroll=Math.max(-127,Math.min(127,scroll-my/dp(24f)));}else if(!multi){dx=Math.max(-254,Math.min(254,dx+mx/getResources().getDisplayMetrics().density));dy=Math.max(-254,Math.min(254,dy+my/getResources().getDisplayMetrics().density));}
                    x=nx;y=ny;return true;
                case MotionEvent.ACTION_POINTER_UP:return true;
                case MotionEvent.ACTION_UP:if(!moved&&e.getEventTime()-began<350){dx=dy=scroll=0;click(multi?2:1);performClick();}return true;
                case MotionEvent.ACTION_CANCEL:release();return true;
                default:return true;
            }
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
