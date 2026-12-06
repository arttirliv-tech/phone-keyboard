package com.phonekeyboard.app;

import android.app.Dialog;
import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Give the focused editor the entire remaining viewport when a landscape IME is tall. */
final class InputViewport implements ViewTreeObserver.OnGlobalLayoutListener {
    private final Dialog dialog;
    private final LinearLayout body,content;
    private final View decor;
    private final Map<View,Integer> visibility=new IdentityHashMap<>(),heights=new IdentityHashMap<>();
    private View focused;
    InputViewport(Dialog dialog,LinearLayout body,LinearLayout content){this.dialog=dialog;this.body=body;this.content=content;decor=dialog.getWindow().getDecorView();body.getViewTreeObserver().addOnGlobalLayoutListener(this);body.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){}public void onViewDetachedFromWindow(View v){if(v.getViewTreeObserver().isAlive())v.getViewTreeObserver().removeOnGlobalLayoutListener(InputViewport.this);}});}
    @Override public void onGlobalLayout(){
        Rect visible=new Rect();decor.getWindowVisibleDisplayFrame(visible);int[] location=new int[2];decor.getLocationOnScreen(location);
        int height=decor.getHeight()-body.getPaddingTop()-body.getPaddingBottom();
        if(visible.bottom>location[1])height=Math.min(height,visible.bottom-location[1]-body.getPaddingTop()-dp(10));
        fit(Math.max(dp(40),height));
    }
    private int dp(int value){return Math.round(value*body.getResources().getDisplayMetrics().density);}
    void fit(int available){
        View input=dialog.getCurrentFocus();boolean compact=available<dp(220)&&input instanceof EditText;
        if(!compact){restore();return;}
        if(focused!=input){restore();focused=input;}
        hide(body.getChildAt(0));hide(body.getChildAt(1));
        View branch=input;
        while(branch.getParent() instanceof ViewGroup&&branch.getParent()!=body){
            ViewGroup parent=(ViewGroup)branch.getParent();
            if(parent==content||withinContent(parent))for(int i=0;i<parent.getChildCount();i++)if(parent.getChildAt(i)!=branch)hide(parent.getChildAt(i));
            if(parent==content){ViewGroup.LayoutParams p=branch.getLayoutParams();if(!heights.containsKey(branch))heights.put(branch,p.height);if(p.height!=available){p.height=available;branch.setLayoutParams(p);}break;}
            branch=parent;
        }
        final EditText editor=(EditText)input;editor.post(()->{if(editor.hasFocus())editor.bringPointIntoView(Math.max(0,editor.getSelectionEnd()));});
    }
    private boolean withinContent(View view){while(view.getParent() instanceof View){if(view==content)return true;view=(View)view.getParent();}return false;}
    private void hide(View view){if(!visibility.containsKey(view))visibility.put(view,view.getVisibility());if(view.getVisibility()!=View.GONE)view.setVisibility(View.GONE);}
    private void restore(){if(focused==null)return;for(Map.Entry<View,Integer> entry:visibility.entrySet())entry.getKey().setVisibility(entry.getValue());for(Map.Entry<View,Integer> entry:heights.entrySet()){ViewGroup.LayoutParams p=entry.getKey().getLayoutParams();p.height=entry.getValue();entry.getKey().setLayoutParams(p);}visibility.clear();heights.clear();focused=null;}
}

