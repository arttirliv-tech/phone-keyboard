package com.phonekeyboard.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.widget.Button;

/** Shared sunny palette and tactile press feedback for keyboard, menus and mouse. */
public final class KeyboardTheme {
    public static final int INK=Color.rgb(15,40,63),YELLOW=Color.rgb(255,213,48),PAPER=Color.rgb(255,250,233),GREEN=Color.rgb(0,174,137);
    private KeyboardTheme(){}
    private static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    public static GradientDrawable surface(Context c,boolean accent,int stroke){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,accent?new int[]{0xFFFFE878,0xFFFFCD25}:new int[]{0xFFFFFEF8,0xFFFFF3D7});d.setCornerRadius(dp(c,8));if(stroke>0)d.setStroke(dp(c,stroke),INK);return d;
    }
    public static Button button(Context c,boolean key,boolean accent){return new PressButton(c,key,accent);}
    private static final class PressButton extends Button {
        PressButton(Context c,boolean key,boolean accent){
            super(c);setAllCaps(false);setTextColor(INK);setTypeface(Typeface.DEFAULT,Typeface.BOLD);setTextSize(13);
            setMinWidth(0);setMinimumWidth(0);setMinHeight(0);setMinimumHeight(0);setPadding(dp(c,6),0,dp(c,6),0);setStateListAnimator(null);
            StateListDrawable states=new StateListDrawable();states.addState(new int[]{android.R.attr.state_pressed},surface(c,true,key?2:1));states.addState(new int[]{android.R.attr.state_selected},surface(c,true,key?2:1));states.addState(new int[]{},surface(c,accent,key?2:0));setBackground(states);
            if(!key){setElevation(dp(c,1));}
        }
        @Override public void setPressed(boolean pressed){
            super.setPressed(pressed);if(!isEnabled())return;
            animate().cancel();animate().scaleX(pressed?.96f:1f).scaleY(pressed?.94f:1f).translationY(pressed?dp(getContext(),2):0).setDuration(pressed?65:130).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        @Override protected void onDetachedFromWindow(){animate().cancel();setScaleX(1);setScaleY(1);setTranslationY(0);super.onDetachedFromWindow();}
    }
}
