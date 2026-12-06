package com.phonekeyboard.app;

import android.app.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=Application.class,qualifiers="w800dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CompactUiTest {
    private ActivityController<MainActivity> controller;private MainActivity activity;
    @Before public void launch(){RuntimeEnvironment.getApplication().getSharedPreferences("MainActivity",0).edit().clear().commit();controller=Robolectric.buildActivity(MainActivity.class).setup();activity=controller.get();measure(800,360);}
    @After public void close(){controller.pause().stop().destroy();}
    private void measure(int w,int h){View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);}
    private static int scrolls(View v){int count=v instanceof ScrollView?1:0;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)count+=scrolls(((ViewGroup)v).getChildAt(i));return count;}
    private static View text(View v,String value){if(v instanceof TextView&&value.equals(((TextView)v).getText().toString()))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=text(((ViewGroup)v).getChildAt(i),value);if(found!=null)return found;}return null;}
    private static Spinner spinner(View v){if(v instanceof Spinner)return (Spinner)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){Spinner found=spinner(((ViewGroup)v).getChildAt(i));if(found!=null)return found;}return null;}
    @Test public void categoryRowsKeepDarkTextAndYellowSelectionInAllStates(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-commands").performClick();Spinner categories=spinner(ShadowDialog.getLatestDialog().getWindow().getDecorView());LinearLayout preview=new LinearLayout(activity);preview.setOrientation(LinearLayout.VERTICAL);
        for(int state:new int[]{0,android.R.attr.state_pressed,android.R.attr.state_selected,android.R.attr.state_activated,android.R.attr.state_focused}){
            TextView item=(TextView)categories.getAdapter().getDropDownView(3,null,preview);item.getBackground().setState(state==0?new int[]{}:new int[]{state});assertEquals(KeyboardTheme.INK,item.getCurrentTextColor());assertEquals(activity.getColor(state==0?R.color.sunny_list_background:R.color.sunny_selection),((android.graphics.drawable.ColorDrawable)item.getBackground().getCurrent()).getColor());
        }
        for(int i=0;i<3;i++){TextView item=(TextView)categories.getAdapter().getDropDownView(i,null,preview);item.setText(new String[]{"Обычный пункт","Нажатый пункт","Выбранный пункт"}[i]);preview.addView(item,new LinearLayout.LayoutParams(-1,48));if(i==1)item.setPressed(true);if(i==2)item.setSelected(true);}
        preview.measure(View.MeasureSpec.makeMeasureSpec(530,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(144,View.MeasureSpec.EXACTLY));preview.layout(0,0,530,144);screenshotView(preview,"sunny-dropdown-states.png");
    }
    @Test public void repeatStopsWhenConnectionFailsInsideSendingCallback(){
        final KeyboardSurface[] keys={null};final int[] sends={0};keys[0]=new KeyboardSurface(activity,TextProtocol.Layout.EN,new KeyboardSurface.Listener(){public boolean send(byte[] f){if(++sends[0]==2){keys[0].ready(false);return false;}return true;}public void languageChanged(TextProtocol.Layout l){}public void feedback(String s){}});keys[0].ready(true);text(keys[0],"←").dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,1,1,0));ShadowLooper.idleMainLooper(1500,java.util.concurrent.TimeUnit.MILLISECONDS);assertEquals(2,sends[0]);
    }
    @Test public void arrowsRepeatOnlyWhileHeldAndKeepModifiersForSelection(){
        java.util.List<byte[]> frames=new java.util.ArrayList<>();KeyboardSurface keys=new KeyboardSurface(activity,TextProtocol.Layout.EN,new KeyboardSurface.Listener(){public boolean send(byte[] f){frames.add(f);return true;}public void languageChanged(TextProtocol.Layout l){}public void feedback(String s){}});keys.ready(true);
        View right=text(keys,"→");right.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,1,1,0));assertEquals(1,frames.size());ShadowLooper.idleMainLooper(399,java.util.concurrent.TimeUnit.MILLISECONDS);assertEquals(1,frames.size());right.dispatchTouchEvent(MotionEvent.obtain(0,399,MotionEvent.ACTION_UP,1,1,0));ShadowLooper.idleMainLooper(500,java.util.concurrent.TimeUnit.MILLISECONDS);assertEquals(1,frames.size());
        text(keys,"Shift").performClick();right=text(keys,"→");right.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,1,1,0));ShadowLooper.idleMainLooper(590,java.util.concurrent.TimeUnit.MILLISECONDS);assertTrue(frames.size()>=4);for(int i=1;i<frames.size();i++)assertArrayEquals(TextProtocol.chord(2,79),frames.get(i));right.dispatchTouchEvent(MotionEvent.obtain(0,600,MotionEvent.ACTION_CANCEL,1,1,0));int count=frames.size();ShadowLooper.idleMainLooper(1000,java.util.concurrent.TimeUnit.MILLISECONDS);assertEquals(count,frames.size());text(keys,"→").performClick();assertArrayEquals(TextProtocol.chord(0,79),frames.get(frames.size()-1));
        right=text(keys,"→");right.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,1,1,0));keys.ready(false);count=frames.size();ShadowLooper.idleMainLooper(1000,java.util.concurrent.TimeUnit.MILLISECONDS);assertEquals(count,frames.size());
    }
    @Test public void keyboardAndSixFavoritesFitWithoutMainScrolling(){
        View root=activity.findViewById(android.R.id.content);assertEquals(0,scrolls(root));
        LinearLayout keyboard=root.findViewWithTag("keyboard-surface");assertNotNull(keyboard);assertEquals(5,keyboard.getChildCount());
        LinearLayout favorites=root.findViewWithTag("favorite-strip");assertEquals(6,favorites.getChildCount());
        assertTrue(keyboard.getBottom()<=favorites.getTop());
        for(int i=0;i<5;i++){View row=keyboard.getChildAt(i);assertTrue(row.getHeight()>=35);assertTrue(row.getBottom()<=keyboard.getHeight());}
        screenshot("compact-keyboard.png");
    }
    @Test public void smallerLandscapeScreenStillFitsAllRows(){measure(640,280);LinearLayout keyboard=activity.findViewById(android.R.id.content).findViewWithTag("keyboard-surface");for(int i=0;i<5;i++)assertTrue(keyboard.getChildAt(i).getHeight()>=25);assertEquals(0,scrolls(activity.findViewById(android.R.id.content)));}
    @Test public void mouseModeReplacesOnlyKeyboardAndSurvivesRecreation(){
        View root=activity.findViewById(android.R.id.content);View toggle=root.findViewWithTag("toggle-mouse");ViewGroup header=(ViewGroup)toggle.getParent();assertEquals(header.indexOfChild(toggle)+1,header.indexOfChild(root.findViewWithTag("keyboard-layers")));
        toggle.performClick();measure(800,360);assertEquals(View.GONE,root.findViewWithTag("keyboard-surface").getVisibility());assertEquals(View.VISIBLE,root.findViewWithTag("mouse-surface").getVisibility());assertEquals(6,((ViewGroup)root.findViewWithTag("favorite-strip")).getChildCount());assertEquals(View.VISIBLE,root.findViewWithTag("open-text").getVisibility());assertEquals(View.VISIBLE,root.findViewWithTag("open-commands").getVisibility());screenshot("mouse-mode.png");
        controller.recreate();activity=controller.get();measure(640,280);root=activity.findViewById(android.R.id.content);assertEquals(View.VISIBLE,root.findViewWithTag("mouse-surface").getVisibility());assertEquals(0,scrolls(root));root.findViewWithTag("toggle-mouse").performClick();assertEquals(View.VISIBLE,root.findViewWithTag("keyboard-surface").getVisibility());assertEquals(View.GONE,root.findViewWithTag("mouse-surface").getVisibility());
    }
    @Test public void layerButtonsAreInlineAndSwitchBackFromMouse(){
        View root=activity.findViewById(android.R.id.content);View mouse=root.findViewWithTag("toggle-mouse");ViewGroup header=(ViewGroup)mouse.getParent();
        View letters=root.findViewWithTag("keyboard-layers"),symbols=root.findViewWithTag("keyboard-layer-1"),nav=root.findViewWithTag("keyboard-layer-2");
        assertEquals(header.indexOfChild(letters)+1,header.indexOfChild(symbols));assertEquals(header.indexOfChild(symbols)+1,header.indexOfChild(nav));assertEquals(header.indexOfChild(nav)+1,header.indexOfChild(root.findViewWithTag("open-text")));
        symbols.performClick();assertTrue(symbols.isSelected());assertFalse(letters.isSelected());assertNotNull(text(root,"@"));
        mouse.performClick();nav.performClick();assertEquals(View.VISIBLE,root.findViewWithTag("keyboard-surface").getVisibility());assertEquals(View.GONE,root.findViewWithTag("mouse-surface").getVisibility());assertNotNull(text(root,"F12"));
        letters.performClick();assertNotNull(text(root,"q"));measure(640,280);
        for(int i=0;i<header.getChildCount();i++){View child=header.getChildAt(i);assertTrue("Header control clipped",child.getRight()<=header.getWidth());assertTrue("Header control has no width",child.getWidth()>0);}
    }
    @Test public void touchpadClickDragReleaseAndMovementProduceReports(){
        java.util.List<byte[]> frames=new java.util.ArrayList<>();TouchpadSurface pad=new TouchpadSurface(activity,(f,m)->{frames.add(f);return true;});
        text(pad,"Правая").performClick();assertEquals(2,frames.get(0)[3]);assertEquals(0,frames.get(1)[3]);frames.clear();text(pad,"Тянуть: выкл").performClick();assertEquals(1,frames.get(0)[3]);pad.release();assertEquals(0,frames.get(1)[3]);
        frames.clear();pad.active(true);View surface=pad.findViewWithTag("touchpad");surface.dispatchTouchEvent(MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,30,30,0));surface.dispatchTouchEvent(MotionEvent.obtain(0,50,MotionEvent.ACTION_MOVE,60,45,0));ShadowLooper.idleMainLooper(20,java.util.concurrent.TimeUnit.MILLISECONDS);assertTrue(frames.stream().anyMatch(f->f[4]!=0&&f[5]!=0));pad.active(false);
    }
    @Test public void commandsOpenAsOverlayAndHavePagesInsteadOfScrolling(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-commands").performClick();Dialog dialog=ShadowDialog.getLatestDialog();assertTrue(dialog.isShowing());
        View root=dialog.getWindow().getDecorView();assertEquals(0,scrolls(root));assertNotNull(text(root,"1 / 1"));
        spinner(root).setSelection(1);ShadowLooper.idleMainLooper();assertNotNull(text(root,"1 / 3"));text(root,"→").performClick();assertNotNull(text(root,"2 / 3"));
        root.measure(View.MeasureSpec.makeMeasureSpec(530,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY));root.layout(0,0,530,340);screenshotView(root,"compact-commands.png");
        text(root,"Закрыть").performClick();assertFalse(dialog.isShowing());assertNotNull(activity.findViewById(android.R.id.content).findViewWithTag("keyboard-surface"));
    }
    private void screenshot(String name){screenshotView(activity.getWindow().getDecorView(),name);}
    private void screenshotView(View view,String name){
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(view.getWidth(),view.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));java.io.File dir=new java.io.File("build/ui-preview");dir.mkdirs();
        try(java.io.OutputStream out=new java.io.FileOutputStream(new java.io.File(dir,name))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}catch(java.io.IOException ex){throw new AssertionError(ex);}
    }
    @Test public void textAndSettingsAreSeparateFromKeyboard(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog textDialog=ShadowDialog.getLatestDialog();assertNotNull(textDialog.findViewById(android.R.id.content).findViewWithTag("text-draft"));textDialog.dismiss();
        activity.findViewById(android.R.id.content).findViewWithTag("open-settings").performClick();Dialog settings=ShadowDialog.getLatestDialog();assertEquals(1,scrolls(settings.getWindow().getDecorView()));assertNotNull(text(settings.getWindow().getDecorView(),"Найти плату"));assertNotNull(text(settings.getWindow().getDecorView(),"Релизы на GitHub"));assertEquals(0,scrolls(activity.findViewById(android.R.id.content)));
    }
    @Test public void newVersionsOpenGitHubReleasesInExternalBrowser(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-settings").performClick();View root=ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(text(root,"О приложении · "+BuildConfig.DISPLAY_VERSION));assertNull(text(root,"Проверить"));assertNull(text(root,"Обновить"));
        root.findViewWithTag("open-github-releases").performClick();android.content.Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(intent);assertEquals(android.content.Intent.ACTION_VIEW,intent.getAction());assertEquals("https://github.com/arttirliv-tech/phone-keyboard/releases/latest",intent.getDataString());
    }
    @Test public void usbDiagnosticReportCanBeCopiedFromSettings(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-settings").performClick();
        ShadowDialog.getLatestDialog().getWindow().getDecorView().findViewWithTag("usb-diagnostics").performClick();
        AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
        assertNotNull(text(dialog.getWindow().getDecorView(),"Копировать отчёт"));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        android.content.ClipboardManager clipboard=activity.getSystemService(android.content.ClipboardManager.class);
        String report=clipboard.getPrimaryClip().getItemAt(0).getText().toString();
        assertTrue(report.contains("PhoneKeyboard "+BuildConfig.DISPLAY_VERSION));assertFalse(report.contains("PKPAIR1"));
    }
    @Test public void keyboardLayersDoNotGrowAndStickyCtrlIsConsumedByOneKey(){
        final byte[][] sent={null};KeyboardSurface view=new KeyboardSurface(activity,TextProtocol.Layout.EN,new KeyboardSurface.Listener(){public boolean send(byte[] frame){sent[0]=frame;return true;}public void languageChanged(TextProtocol.Layout l){}public void feedback(String t){}});view.ready(true);
        text(view,"Ctrl").performClick();text(view,"c").performClick();assertArrayEquals(TextProtocol.chord(1,6),sent[0]);text(view,"c").performClick();assertArrayEquals(TextProtocol.chord(0,6),sent[0]);
        for(int layer=0;layer<3;layer++){view.layer(layer);assertEquals(5,view.getChildCount());}
        text(view,"Shift").performClick();text(view,"F4").performClick();assertArrayEquals(TextProtocol.chord(2,61),sent[0]);
    }
    @Test public void unfinishedTextIsSavedEvenWhileItsDialogIsOpen(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();
        Dialog dialog=ShadowDialog.getLatestDialog();EditText input=dialog.findViewById(android.R.id.content).findViewWithTag("text-draft");input.setText("Незаконченный текст");
        android.os.Bundle state=new android.os.Bundle();controller.saveInstanceState(state);assertEquals("Незаконченный текст",state.getString("draft"));
    }
    @Test public void favoriteEditorLetsUserReplaceSlotAndPersistsItAcrossRecreation(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-settings").performClick();Dialog settings=ShadowDialog.getLatestDialog();settings.findViewById(android.R.id.content).findViewWithTag("open-favorite-editor").performClick();
        Dialog editor=ShadowDialog.getLatestDialog();View editorRoot=editor.getWindow().getDecorView();editorRoot.measure(View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY));editorRoot.layout(0,0,620,340);screenshotView(editorRoot,"favorite-editor.png");editor.findViewById(android.R.id.content).findViewWithTag("favorite-slot-0").performClick();AlertDialog chooser=ShadowAlertDialog.getLatestAlertDialog();ShadowLooper.idleMainLooper();chooser.getListView().setScrollIndicators(0);View chooserRoot=chooser.getWindow().getDecorView();chooserRoot.measure(View.MeasureSpec.makeMeasureSpec(530,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY));chooserRoot.layout(0,0,530,300);screenshotView(chooserRoot,"sunny-command-picker.png");int target=-1;for(int i=0;i<ShortcutCatalog.ALL.length;i++)if(ShortcutCatalog.ALL[i].chord.equals("Ctrl + A"))target=i;assertTrue(target>=0);chooser.getListView().performItemClick(null,target,target);
        LinearLayout strip=activity.findViewById(android.R.id.content).findViewWithTag("favorite-strip");assertEquals("Ctrl + A",((TextView)strip.getChildAt(0)).getText().toString());
        controller.recreate();activity=controller.get();measure(800,360);strip=activity.findViewById(android.R.id.content).findViewWithTag("favorite-strip");assertEquals("Ctrl + A",((TextView)strip.getChildAt(0)).getText().toString());assertEquals(0,scrolls(activity.findViewById(android.R.id.content)));
    }
    @Test public void saveDraftTemplateIsOneTapAndPersistsAfterRecreation()throws Exception {
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog entry=ShadowDialog.getLatestDialog();EditText input=entry.findViewById(android.R.id.content).findViewWithTag("text-draft");input.setText("Готовая фраза\nВторая строка");entry.findViewById(android.R.id.content).findViewWithTag("save-template-from-text").performClick();assertSame(entry,ShadowDialog.getLatestDialog());assertTrue(entry.isShowing());org.json.JSONArray saved=new org.json.JSONArray(activity.getPreferences(0).getString("textTemplates","[]"));assertEquals(1,saved.length());assertEquals(input.getText().toString(),saved.getJSONObject(0).getString("text"));
        controller.recreate();activity=controller.get();activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();entry=ShadowDialog.getLatestDialog();entry.findViewById(android.R.id.content).findViewWithTag("open-templates").performClick();Dialog list=ShadowDialog.getLatestDialog();assertNotNull(list.findViewById(android.R.id.content).findViewWithTag("template-"+saved.getJSONObject(0).getString("id")));
    }
    @Test public void fnSwitchesDigitsToFunctionKeysAndBack(){
        java.util.List<byte[]> sent=new java.util.ArrayList<>();KeyboardSurface keys=new KeyboardSurface(activity,TextProtocol.Layout.EN,new KeyboardSurface.Listener(){public boolean send(byte[] f){sent.add(f);return true;}public void languageChanged(TextProtocol.Layout l){}public void feedback(String s){}});keys.ready(true);assertNotNull(text(keys,"1"));assertEquals(keys.getChildAt(3),((View)text(keys,"Fn").getParent()).getParent());text(keys,"Fn").performClick();assertNull(text(keys,"1"));assertNotNull(text(keys,"F1"));text(keys,"F12").performClick();assertArrayEquals(TextProtocol.chord(0,69),sent.get(0));assertTrue(text(keys,"Fn").isSelected());text(keys,"Fn").performClick();assertNotNull(text(keys,"1"));assertNull(text(keys,"F12"));assertEquals(5,keys.getChildCount());
    }
    @Test public void arrowClusterEnterAndQuotesFollowPhysicalKeyboardLayout(){
        final byte[][] frame={null};KeyboardSurface keys=new KeyboardSurface(activity,TextProtocol.Layout.EN,new KeyboardSurface.Listener(){public boolean send(byte[] f){frame[0]=f;return true;}public void languageChanged(TextProtocol.Layout l){}public void feedback(String s){}});keys.ready(true);keys.measure(View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(250,View.MeasureSpec.EXACTLY));keys.layout(0,0,640,250);
        android.graphics.Rect up=bounds(keys,text(keys,"↑")),down=bounds(keys,text(keys,"↓")),left=bounds(keys,text(keys,"←")),right=bounds(keys,text(keys,"→"));assertEquals(up.centerX(),down.centerX());assertTrue(up.bottom<=down.top);assertTrue(left.right<=down.left);assertTrue(down.right<=right.left);assertTrue(text(keys,"Enter ↵").getWidth()>text(keys,"a").getWidth()*2);ViewGroup modifiers=(ViewGroup)text(keys,"Ctrl").getParent();assertEquals(modifiers.indexOfChild(text(keys,"Ctrl"))+1,modifiers.indexOfChild(text(keys,"Win")));assertEquals(modifiers.indexOfChild(text(keys,"Win"))+1,modifiers.indexOfChild(text(keys,"Alt")));assertNotNull(text(keys,"Home"));assertNotNull(text(keys,"End"));text(keys,"Delete").performClick();assertArrayEquals(TextProtocol.chord(0,76),frame[0]);text(keys,"Shift").performClick();text(keys,"\"").performClick();assertArrayEquals(TextProtocol.character('"',TextProtocol.Layout.EN),frame[0]);
    }
    private static android.graphics.Rect bounds(ViewGroup root,View child){android.graphics.Rect rect=new android.graphics.Rect(0,0,child.getWidth(),child.getHeight());root.offsetDescendantRectToMyCoords(child,rect);return rect;}
    @Test public void tallPhoneKeyboardLeavesFocusedTextVisibleAndRestoresTemplates(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog dialog=ShadowDialog.getLatestDialog();LinearLayout body=(LinearLayout)((ViewGroup)dialog.findViewById(android.R.id.content)).getChildAt(0);ScrollView scroll=body.findViewWithTag("input-scroll");LinearLayout content=(LinearLayout)scroll.getChildAt(0);EditText input=body.findViewWithTag("text-draft");input.setText("Вижу, что набираю");input.setSelection(input.length());input.requestFocus();InputViewport viewport=new InputViewport(dialog,body,content);viewport.fit(90);
        body.measure(View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(110,View.MeasureSpec.EXACTLY));body.layout(0,0,620,110);assertEquals(View.GONE,body.getChildAt(0).getVisibility());screenshotView(body,"text-tall-ime.png");assertTrue("width="+input.getWidth(),input.getWidth()>500);assertTrue("height="+input.getHeight(),input.getHeight()>=60);android.graphics.Rect caret=new android.graphics.Rect(0,0,input.getWidth(),input.getHeight());body.offsetDescendantRectToMyCoords(input,caret);assertTrue("editor top="+caret.top,caret.top>=0);assertTrue("editor bottom="+caret.bottom,caret.bottom<=110);
        viewport.fit(320);body.measure(View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY));body.layout(0,0,620,340);assertEquals(View.VISIBLE,body.getChildAt(0).getVisibility());assertEquals(View.VISIBLE,body.findViewWithTag("inline-templates").getVisibility());assertEquals(View.VISIBLE,body.findViewWithTag("save-template-from-text").getVisibility());assertEquals("Вижу, что набираю",input.getText().toString());
    }
    @Test public void emptyDraftIsNotSavedAndInputRemainsReachableAboveKeyboard()throws Exception {
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog entry=ShadowDialog.getLatestDialog();EditText input=entry.findViewById(android.R.id.content).findViewWithTag("text-draft");entry.findViewById(android.R.id.content).findViewWithTag("save-template-from-text").performClick();assertNotNull(input.getError());assertEquals(0,new org.json.JSONArray(activity.getPreferences(0).getString("textTemplates","[]")).length());assertEquals(WindowManager.LayoutParams.MATCH_PARENT,entry.getWindow().getAttributes().height);assertEquals(0,entry.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_FULLSCREEN);assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,entry.getWindow().getAttributes().softInputMode&WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST);
        View decor=entry.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(180,View.MeasureSpec.EXACTLY));decor.layout(0,0,620,180);ScrollView scroll=decor.findViewWithTag("input-scroll");assertTrue(scroll.getHeight()>40);assertTrue(input.getHeight()>=100);input.setText("Текст остаётся доступным");input.setSelection(input.length());input.requestFocus();input.bringPointIntoView(input.getSelectionStart());ShadowLooper.idleMainLooper();screenshotView(decor,"text-above-keyboard.png");
    }
    @Test public void revisedKeyboardPlacesControlsAndSendsRequestedShiftSymbols(){
        java.util.List<byte[]> sent=new java.util.ArrayList<>();KeyboardSurface keys=new KeyboardSurface(activity,TextProtocol.Layout.EN,new KeyboardSurface.Listener(){public boolean send(byte[] f){sent.add(f);return true;}public void languageChanged(TextProtocol.Layout l){}public void feedback(String s){}});keys.ready(true);
        assertEquals(keys.getChildAt(0),text(keys,"Esc").getParent());assertEquals(keys.getChildAt(1),text(keys,"Tab").getParent());assertEquals(keys.getChildAt(2),text(keys,"Shift").getParent());
        for(String symbol:new String[]{"\\",",","-"}){text(keys,"Shift").performClick();text(keys,symbol).performClick();assertArrayEquals(TextProtocol.character(symbol.charAt(0),TextProtocol.Layout.EN),sent.get(sent.size()-1));}
        keys.layer(2);assertNull(text(keys,"Pause"));LinearLayout row=(LinearLayout)((ViewGroup)keys.getChildAt(3)).getChildAt(0);assertEquals("Num Lock",((TextView)row.getChildAt(3)).getText().toString());assertEquals("Enter ↵",((TextView)row.getChildAt(4)).getText().toString());text(keys,"Enter ↵").performClick();assertArrayEquals(TextProtocol.chord(0,40),sent.get(sent.size()-1));
    }
    @Test public void textPanelShowsTemplatesImmediatelyBesideEditableDraft()throws Exception{
        TextTemplate phrase=TextTemplate.create("Сразу в списке","Готовый текст");activity.getPreferences(0).edit().putString("textTemplates",new org.json.JSONArray().put(phrase.json()).toString()).commit();activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog dialog=ShadowDialog.getLatestDialog();ListView list=dialog.findViewById(android.R.id.content).findViewWithTag("inline-templates");assertNotNull(list);assertEquals(1,list.getCount());EditText input=dialog.findViewById(android.R.id.content).findViewWithTag("text-draft");input.setText("Черновик");list.performItemClick(null,0,0);assertEquals("Готовый текст",input.getText().toString());assertTrue(dialog.isShowing());assertNotNull(text(dialog.getWindow().getDecorView(),"Отправить на компьютер"));View decor=dialog.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY));decor.layout(0,0,620,340);screenshotView(decor,"text-inline-templates.png");
    }
    @Test public void phrasesCanBeSavedAndInsertedRepeatedlyWithoutSending(){
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog entry=ShadowDialog.getLatestDialog();EditText input=entry.findViewById(android.R.id.content).findViewWithTag("text-draft");entry.findViewById(android.R.id.content).findViewWithTag("open-templates").performClick();Dialog list=ShadowDialog.getLatestDialog();list.findViewById(android.R.id.content).findViewWithTag("new-text-template").performClick();Dialog editor=ShadowDialog.getLatestDialog();
        ((EditText)editor.findViewById(android.R.id.content).findViewWithTag("template-name")).setText("Приветствие");((EditText)editor.findViewById(android.R.id.content).findViewWithTag("template-content")).setText("Здравствуйте");editor.findViewById(android.R.id.content).findViewWithTag("commit-text-template").performClick();
        assertFalse(editor.isShowing());View listRoot=list.getWindow().getDecorView();listRoot.measure(View.MeasureSpec.makeMeasureSpec(620,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(340,View.MeasureSpec.EXACTLY));listRoot.layout(0,0,620,340);screenshotView(listRoot,"text-templates.png");View item=text(list.getWindow().getDecorView(),"Приветствие\nЗдравствуйте");assertNotNull(item);item.performClick();assertEquals("Здравствуйте",input.getText().toString());assertTrue(entry.isShowing());
        entry.findViewById(android.R.id.content).findViewWithTag("open-templates").performClick();list=ShadowDialog.getLatestDialog();text(list.getWindow().getDecorView(),"Приветствие\nЗдравствуйте").performClick();assertEquals("Здравствуйте",input.getText().toString());
        input.setText("Ручной ввод");entry.findViewById(android.R.id.content).findViewWithTag("open-templates").performClick();list=ShadowDialog.getLatestDialog();text(list.getWindow().getDecorView(),"Приветствие\nЗдравствуйте").performClick();assertEquals("Здравствуйте",input.getText().toString());
        entry.findViewById(android.R.id.content).findViewWithTag("open-templates").performClick();list=ShadowDialog.getLatestDialog();((CheckBox)list.findViewById(android.R.id.content).findViewWithTag("append-template")).setChecked(true);input.setSelection(0);text(list.getWindow().getDecorView(),"Приветствие\nЗдравствуйте").performClick();assertEquals("Здравствуйте Здравствуйте",input.getText().toString());assertTrue(activity.getPreferences(0).getBoolean("templateAppend",false));
    }
    @Test public void templateEditingAndDeletionWorkFromLongPress()throws Exception {
        TextTemplate phrase=TextTemplate.create("Name","old text");activity.getPreferences(0).edit().putString("textTemplates",new org.json.JSONArray().put(phrase.json()).toString()).commit();
        activity.findViewById(android.R.id.content).findViewWithTag("open-text").performClick();Dialog entry=ShadowDialog.getLatestDialog();entry.findViewById(android.R.id.content).findViewWithTag("open-templates").performClick();Dialog list=ShadowDialog.getLatestDialog();View item=list.findViewById(android.R.id.content).findViewWithTag("template-"+phrase.id);item.performLongClick();ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,0,0);Dialog editor=ShadowDialog.getLatestDialog();((EditText)editor.findViewById(android.R.id.content).findViewWithTag("template-content")).setText("new text");editor.findViewById(android.R.id.content).findViewWithTag("commit-text-template").performClick();
        TextTemplate edited=TextTemplate.parse(new org.json.JSONArray(activity.getPreferences(0).getString("textTemplates","[]")).getJSONObject(0));assertEquals(phrase.id,edited.id);assertEquals("new text",edited.text);
        item=list.findViewById(android.R.id.content).findViewWithTag("template-"+phrase.id);item.performLongClick();ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null,1,1);ShadowLooper.idleMainLooper();View confirmation=ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView();confirmation.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(190,View.MeasureSpec.EXACTLY));confirmation.layout(0,0,480,190);screenshotView(confirmation,"sunny-delete-confirmation.png");ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();ShadowLooper.idleMainLooper();assertEquals(0,new org.json.JSONArray(activity.getPreferences(0).getString("textTemplates","[]")).length());
    }
}






