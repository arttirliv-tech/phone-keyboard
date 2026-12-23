package com.phonekeyboard.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import java.util.*;

/** Five equal-height rows, no scroll container. Switching layers never changes the height. */
public final class KeyboardSurface extends LinearLayout {
    public interface Listener { boolean send(byte[] frame);default boolean repeat(byte[] frame){return send(frame);}void languageChanged(TextProtocol.Layout language);void feedback(String text); }
    private final Listener listener;
    private TextProtocol.Layout language;
    private int layer,modifiers;
    private boolean ready,fn;
    private final Handler repeats=new Handler(Looper.getMainLooper());
    private Button heldArrow;private byte[] heldFrame;private boolean refreshAfterHold,suppressClick;
    private final Runnable repeatArrow=new Runnable(){public void run(){if(heldArrow==null||!ready)return;byte[] frame=heldFrame;if(listener.repeat(frame)){refreshAfterHold|=modifiers!=0;modifiers=0;}if(heldArrow!=null&&heldFrame==frame)repeats.postDelayed(this,Math.max(90,TextProtocol.transmissionDelay(frame)+16));}};
    public void stopRepeating(){repeats.removeCallbacks(repeatArrow);if(heldArrow!=null)heldArrow.setPressed(false);heldArrow=null;heldFrame=null;if(refreshAfterHold){refreshAfterHold=false;render();}}
    @Override protected void onDetachedFromWindow(){stopRepeating();super.onDetachedFromWindow();}
    private final List<Button> typing=new ArrayList<>();
    private static final int KEY=Color.rgb(247,250,249),INK=Color.rgb(21,52,63),TEAL=Color.rgb(21,155,130),SOFT=Color.rgb(221,235,232);
    public KeyboardSurface(Context context,TextProtocol.Layout language,Listener listener){super(context);this.listener=listener;this.language=language;setOrientation(VERTICAL);setTag("keyboard-surface");setBackgroundColor(KeyboardTheme.INK);setPadding(dp(1),dp(1),dp(1),dp(1));render();}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable background(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(7));return d;}
    public void ready(boolean value){ready=value;if(!value)stopRepeating();for(Button key:typing){key.setEnabled(value);key.setAlpha(1f);}}
    public void layer(int value){layer=value;render();}
    public TextProtocol.Layout language(){return language;}
    public void clearModifiers(){if(modifiers!=0){modifiers=0;render();}}
    private LinearLayout row(){LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);addView(row,new LayoutParams(-1,0,1));return row;}
    private Button key(LinearLayout row,String text,float weight,Runnable action,boolean local,boolean selected){
        Button key=KeyboardTheme.button(getContext(),true,selected||text.equals("Shift")||text.equals("Enter ↵")||text.equals("Esc")||text.equals("Tab")||text.equals("Win"));key.setText(text);key.setAllCaps(false);key.setTextSize(text.length()>3?11:16);key.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        key.setMinWidth(0);key.setMinimumWidth(0);key.setMinHeight(0);key.setMinimumHeight(0);key.setPadding(0,0,0,0);key.setMaxLines(1);
        key.setSelected(selected);
        LayoutParams p=new LayoutParams(0,-1,weight);p.setMargins(0,0,0,0);row.addView(key,p);
        key.setOnClickListener(v->action.run());if(!local){typing.add(key);key.setEnabled(ready);key.setAlpha(1f);}return key;
    }
    private void modifier(LinearLayout row,String title,int mask,float weight){key(row,title,weight,()->{modifiers^=mask;render();listener.feedback(modifiers==0?"Готово к вводу":"Следующая клавиша: "+KeyCatalog.describe(modifiers,new int[0]));},true,(modifiers&mask)!=0);}
    private Button usage(LinearLayout row,String title,int code,float weight){
        Button button=key(row,title,weight,()->{if(!suppressClick)send(TextProtocol.chord(modifiers,code));},false,false);
        if(code>=79&&code<=82)button.setOnTouchListener((v,event)->{
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    if(!ready)return true;stopRepeating();heldArrow=button;heldFrame=TextProtocol.chord(modifiers,code);button.setPressed(true);
                    if(listener.repeat(heldFrame)){refreshAfterHold=modifiers!=0;modifiers=0;}
                    repeats.postDelayed(repeatArrow,400);return true;
                case MotionEvent.ACTION_MOVE:
                    if(event.getX()<0||event.getX()>button.getWidth()||event.getY()<0||event.getY()>button.getHeight())stopRepeating();return true;
                case MotionEvent.ACTION_UP:
                    suppressClick=true;button.performClick();suppressClick=false;stopRepeating();return true;
                case MotionEvent.ACTION_CANCEL:stopRepeating();return true;
                default:return true;
            }
        });return button;
    }
    private char shifted(char ch){
        if(ch=='\'')return '"';
        if(ch=='/')return '\\';
        if(ch=='_'||ch=='<')return '-';
        if(ch=='.')return ',';
        if(ch=='>')return '_';
        if(Character.isLetter(ch))return Character.toUpperCase(ch);
        String plain=language==TextProtocol.Layout.RU?"1234567890-.,":"1234567890-,./;";
        String upper=language==TextProtocol.Layout.RU?"!\"№;%:?*()_,,":"!@#$%^&*()_<>?:";
        int i=plain.indexOf(ch);return i>=0?upper.charAt(i):ch;
    }
    private void character(LinearLayout row,char ch){
        char output=(modifiers&TextProtocol.SHIFT)!=0?shifted(ch):ch;
        key(row,String.valueOf(output),1,()->{
            try{byte[] frame=TextProtocol.character(output,language);send(TextProtocol.chord((frame[3]&255)|(modifiers&~TextProtocol.SHIFT),frame[4]&255));}
            catch(IllegalArgumentException ex){listener.feedback(ex.getMessage());}
        },false,false);
    }
    private void chars(LinearLayout row,String value){for(char ch:value.toCharArray())character(row,ch);}
    private void send(byte[] frame){if(listener.send(frame))clearModifiers();}
    private void bottom(){
        LinearLayout outer=row(),row=new LinearLayout(getContext());outer.addView(row,new LayoutParams(0,-1,1));if(layer!=0){usage(row,"Esc",41,1);modifier(row,"Shift",2,1);}
        modifier(row,"Ctrl",1,1.1f);modifier(row,"Win",8,1);modifier(row,"Alt",4,1);
        if(layer==2)usage(row,"Tab",43,1.1f);
        key(row,language==TextProtocol.Layout.RU?"РУС":"EN",1.1f,()->{language=language==TextProtocol.Layout.RU?TextProtocol.Layout.EN:TextProtocol.Layout.RU;listener.languageChanged(language);render();},true,false);
        usage(row,"",44,3.3f).setContentDescription("Пробел");LinearLayout arrows=new LinearLayout(getContext());outer.addView(arrows,new LayoutParams(dp(156),-1));usage(arrows,"←",80,1);usage(arrows,"↓",81,1);usage(arrows,"→",79,1);
    }
    private LinearLayout rowWithArrowTop(){LinearLayout outer=row(),left=new LinearLayout(getContext()),arrows=new LinearLayout(getContext());outer.addView(left,new LayoutParams(0,-1,1));outer.addView(arrows,new LayoutParams(dp(156),-1));character(arrows,'.');usage(arrows,"↑",82,1);character(arrows,'_');return left;}
    private void render(){
        stopRepeating();
        removeAllViews();typing.clear();boolean ru=language==TextProtocol.Layout.RU;
        if(layer==2){
            for(int start=1;start<=12;start+=6){LinearLayout row=row();for(int f=start;f<start+6;f++)usage(row,"F"+f,57+f,1);}
            LinearLayout nav=row();for(String name:new String[]{"Home","End","Insert","Delete","Page Up","Page Down"})usage(nav,name,KeyCatalog.ALL.get(name),1);
            LinearLayout extra=rowWithArrowTop();for(String name:new String[]{"Caps Lock","Print Screen","Scroll Lock","Num Lock"})usage(extra,name,KeyCatalog.ALL.get(name),1);usage(extra,"Enter ↵",40,2.7f);
        }else if(layer==1){
            chars(row(),ru?"!\"№;%:?*()":"!@#$%^&*()");
            chars(row(),ru?"-=\\/_+":"-_=+[]{}\\|");
            chars(row(),ru?".,:;?!":";:'\",.<>/?");
            LinearLayout row=rowWithArrowTop();usage(row,"Tab",43,1.5f);chars(row,ru?"ёЁ":"`~");usage(row,"⌫",42,1.5f);usage(row,"Enter ↵",40,2.7f);
        }else{
            LinearLayout digits=row();usage(digits,"Esc",41,1);if(fn){for(int f=1;f<=12;f++)usage(digits,"F"+f,57+f,1);}else chars(digits,"1234567890");usage(digits,"⌫",42,1.5f);
            LinearLayout top=row();usage(top,"Tab",43,1.5f);chars(top,ru?"йцукенгшщзхъ":"qwertyuiop");if(!ru){usage(top,"Home",74,1);usage(top,"End",77,1);}
            LinearLayout middle=row();modifier(middle,"Shift",2,1.5f);chars(middle,ru?"фывапролджэ":"asdfghjkl;'");usage(middle,"Enter ↵",40,2.7f);
            LinearLayout lower=rowWithArrowTop();key(lower,"Fn",1.5f,()->{fn=!fn;render();},true,fn);chars(lower,ru?"ячсмитьбюё.,":"zxcvbnm/");usage(lower,"Delete",76,1.3f);
        }
        bottom();
    }
}


