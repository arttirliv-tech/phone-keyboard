package com.phonekeyboard.app;

import android.animation.*;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Keep native selection/confirmation behavior while sharing the app's visual language. */
public final class SunnyDialogs {
    private SunnyDialogs(){}
    public static final class Builder extends AlertDialog.Builder {
        public Builder(Context context){super(context,R.style.SunnyDialogTheme);}
        @Override public AlertDialog create(){AlertDialog dialog=super.create();dialog.setOnShowListener(d->style(dialog));return dialog;}
    }
    public static void style(AlertDialog dialog){
        Window window=dialog.getWindow();if(window==null)return;
        Context context=dialog.getContext();float density=context.getResources().getDisplayMetrics().density;
        GradientDrawable frame=new GradientDrawable();frame.setColor(KeyboardTheme.PAPER);frame.setCornerRadius(14*density);frame.setStroke(Math.max(1,Math.round(2*density)),KeyboardTheme.INK);window.setBackgroundDrawable(frame);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.38f);window.getDecorView().setClipToOutline(true);
        colors(window.getDecorView());ListView list=dialog.getListView();
        if(list!=null){list.setSelector(context.getDrawable(R.drawable.sunny_list_selector));list.setDrawSelectorOnTop(false);list.setDivider(new android.graphics.drawable.ColorDrawable(0xFFEADDBA));list.setDividerHeight(Math.max(1,Math.round(density)));list.setCacheColorHint(KeyboardTheme.PAPER);}
        for(int id:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}){
            Button button=dialog.getButton(id);if(button==null)continue;
            button.setAllCaps(false);button.setTypeface(Typeface.DEFAULT,Typeface.BOLD);button.setTextColor(KeyboardTheme.INK);
            android.graphics.drawable.StateListDrawable backgrounds=new android.graphics.drawable.StateListDrawable();backgrounds.addState(new int[]{android.R.attr.state_pressed},KeyboardTheme.surface(context,true,1));backgrounds.addState(new int[]{},KeyboardTheme.surface(context,id==AlertDialog.BUTTON_POSITIVE,0));button.setBackground(backgrounds);
            button.setPadding(Math.round(14*density),0,Math.round(14*density),0);
            StateListAnimator press=new StateListAnimator();press.addState(new int[]{android.R.attr.state_pressed},animation(button,.96f,.94f,2*density,65));press.addState(new int[]{},animation(button,1,1,0,130));button.setStateListAnimator(press);
            if(button.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams p=(ViewGroup.MarginLayoutParams)button.getLayoutParams();p.setMargins(Math.round(4*density),Math.round(4*density),Math.round(4*density),Math.round(4*density));button.setLayoutParams(p);}
        }
    }
    private static Animator animation(View view,float x,float y,float dy,int duration){AnimatorSet set=new AnimatorSet();set.playTogether(ObjectAnimator.ofFloat(view,"scaleX",x),ObjectAnimator.ofFloat(view,"scaleY",y),ObjectAnimator.ofFloat(view,"translationY",dy));set.setDuration(duration);return set;}
    private static void colors(View view){if(view instanceof TextView)((TextView)view).setTextColor(KeyboardTheme.INK);if(view instanceof ViewGroup){ViewGroup parent=(ViewGroup)view;for(int i=0;i<parent.getChildCount();i++)colors(parent.getChildAt(i));}}
}

