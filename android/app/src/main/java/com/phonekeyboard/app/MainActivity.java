package com.phonekeyboard.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity implements BleController.Listener {
    private static final int NAVY=KeyboardTheme.YELLOW,INK=KeyboardTheme.INK,TEAL=Color.rgb(143,103,0),MUTED=Color.rgb(111,96,57),PAPER=KeyboardTheme.PAPER,BORDER=Color.rgb(236,208,139);
    private BleController ble;private KeyboardSurface keyboard;
    private UsbPairing usbPairing;private TextView pairingStatus;private String pairingMessage="Для первого подключения или смены телефона подключите плату к этому телефону через OTG.";
    private Dialog pairingPinDialog,usbDialog;private final Handler pairingUi=new Handler(Looper.getMainLooper());
    private TextView status,feedback;private Button settingsButton;private final Button[] layerButtons=new Button[3];
    private LinearLayout favorites;private CommandSpec[] pinned;
    private boolean connected,searching,busy;
    private String stateMessage="Подключите плату по USB",draft="";
    private int layer,commandGroup,commandPage;
    private boolean mouseMode,resumed;
    private TouchpadSurface touchpad;
    private Button pointerButton;
    private Dialog settingsDialog,commandsDialog,composerDialog,textDialog;
    private Dialog favoriteEditor,templatesDialog,templateEditor;
    private final Button[] favoriteSlots=new Button[6];
    private LinearLayout templateGrid;private TextView templatePageLabel;private Button templatePrevious,templateNext;
    private int templatePage;private EditText templateTarget;
    private LinearLayout deviceList,commandGrid;private TextView scanHint,connectionMessage,pageCounter;
    private Button scanButton,disconnectButton,previousPage,nextPage;
    private final Set<String> seen=new HashSet<>();private final List<BluetoothDevice> foundDevices=new ArrayList<>();
    private final List<Button> remoteButtons=new ArrayList<>(),menuButtons=new ArrayList<>();
    private final CheckBox[] modifierBoxes=new CheckBox[4];private final LinkedHashSet<Integer> commandKeys=new LinkedHashSet<>();private TextView commandPreview;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        ble=new BleController(this,this);pinned=loadFavorites();
        usbPairing=new UsbPairing(this,new UsbPairing.Listener(){public void error(String message){pairingUi.removeCallbacksAndMessages(null);if(pairingPinDialog!=null)pairingPinDialog.dismiss();pairingMessage=message;if(pairingStatus!=null)pairingStatus.setText(message);if(usbDialog!=null)usbDialog.dismiss();usbDialog=new SunnyDialogs.Builder(MainActivity.this).setTitle("USB-привязка").setMessage(message).setPositiveButton("USB-диагностика",(d,w)->showUsbDiagnostics()).setNegativeButton("Закрыть",null).show();}public void pin(String pin){pairingMessage="PIN: "+pin+" · действует 60 секунд. Нажмите «Найти плату» и введите PIN в системном запросе Bluetooth.";if(pairingStatus!=null)pairingStatus.setText(pairingMessage);pairingPinDialog=new SunnyDialogs.Builder(MainActivity.this).setTitle("PIN для Bluetooth: "+pin).setMessage("В течение 60 секунд выберите PhoneKeyboard через «Найти плату». Введите этот PIN в системном окне Android.\n\nДо успешной привязки прежний телефон сохраняется.").setPositiveButton("Найти плату",(d,w)->ensureScan()).setNegativeButton("Закрыть",null).show();pairingUi.removeCallbacksAndMessages(null);pairingUi.postDelayed(()->{pairingMessage="Время PIN истекло. Для новой попытки снова нажмите привязку через OTG.";if(pairingStatus!=null)pairingStatus.setText(pairingMessage);if(pairingPinDialog!=null)pairingPinDialog.dismiss();},60000);}});
        if(state!=null)draft=state.getString("draft","");
        mouseMode=getPreferences(MODE_PRIVATE).getBoolean("mouseMode",false);
        buildUi();refreshState();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView label(String text,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    private Button button(String text,boolean primary){Button b=KeyboardTheme.button(this,false,primary);b.setText(text);return b;}
    private LinearLayout vertical(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void gap(LinearLayout p,int size){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(size)));}
    private void weighted(LinearLayout p,View v,float weight,int height){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,height<0?height:dp(height),weight);lp.setMargins(dp(2),dp(2),dp(2),dp(2));p.addView(v,lp);}
    private TextProtocol.Layout language(){return keyboard==null?(getPreferences(MODE_PRIVATE).getBoolean("russian",false)?TextProtocol.Layout.RU:TextProtocol.Layout.EN):keyboard.language();}
    private void tell(String value){feedback.setText(value);}
    private void buildUi(){
        LinearLayout root=vertical();root.setTag("main-no-scroll");root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xFFFFE679,NAVY,0xFFFFDB3E}));root.setPadding(dp(8),dp(5),dp(8),dp(4));setContentView(root);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int left,right,top,bottom;
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());left=safe.left;right=safe.right;top=safe.top;bottom=safe.bottom;}
            else{left=insets.getSystemWindowInsetLeft();right=insets.getSystemWindowInsetRight();top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();}
            root.setPadding(left+dp(8),top+dp(5),right+dp(8),bottom+dp(4));return insets;
        });
        LinearLayout header=row();ImageView logo=new ImageView(this);logo.setImageResource(com.phonekeyboard.app.R.drawable.ic_keyboard);logo.setContentDescription("PhoneKeyboard");logo.setPadding(dp(3),dp(3),dp(3),dp(3));logo.setBackground(shape(INK,7));LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(30),dp(30));logoParams.rightMargin=dp(9);header.addView(logo,logoParams);status=label("○ Подключиться",12,INK,true);status.setMaxLines(1);status.setEllipsize(TextUtils.TruncateAt.END);status.setContentDescription(stateMessage);status.setOnClickListener(v->showSettings());
        header.addView(status,new LinearLayout.LayoutParams(0,-1,1));
        pointerButton=button("Мышь",false);pointerButton.setTag("toggle-mouse");pointerButton.setOnClickListener(v->{mouseMode=!mouseMode;getPreferences(MODE_PRIVATE).edit().putBoolean("mouseMode",mouseMode).apply();updateInputMode();if(mouseMode&&!ble.supportsMouse())tell("Для мыши нужна прошивка платы 0.4 и подключение по Bluetooth");});
        Button text=button("Текст",false);text.setTag("open-text");text.setOnClickListener(v->showText());
        Button commands=button("Команды ▾",true);commands.setTag("open-commands");commands.setOnClickListener(v->showCommands());
        settingsButton=button("⚙",false);settingsButton.setTag("open-settings");settingsButton.setContentDescription("Подключение и настройки");settingsButton.setOnClickListener(v->showSettings());
        String[] layerNames={"Буквы","Символы","Нав."};
        for(int i=0;i<3;i++){final int target=i;Button b=button(layerNames[i],false);b.setTag(i==0?"keyboard-layers":"keyboard-layer-"+i);b.setSelected(i==layer);b.setContentDescription(new String[]{"Буквенная клавиатура","Символы","F1–F12 и навигация"}[i]);b.setOnClickListener(v->selectLayer(target));layerButtons[i]=b;}
        for(Button b:new Button[]{pointerButton,layerButtons[0],layerButtons[1],layerButtons[2],text,commands,settingsButton}){b.setTextSize(11);b.setPadding(dp(4),0,dp(4),0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-1);lp.leftMargin=dp(3);header.addView(b,lp);}
        root.addView(header,new LinearLayout.LayoutParams(-1,dp(34)));
        keyboard=new KeyboardSurface(this,language(),new KeyboardSurface.Listener(){
            public boolean send(byte[] frame){return ble.send(frame);}
            public boolean repeat(byte[] frame){return !ble.busy()&&ble.send(frame);}
            public void languageChanged(TextProtocol.Layout value){getPreferences(MODE_PRIVATE).edit().putBoolean("russian",value==TextProtocol.Layout.RU).apply();tell("На принимающем устройстве выберите "+(value==TextProtocol.Layout.RU?"русскую":"английскую")+" раскладку");}
            public void feedback(String value){tell(value);}
        });
        LinearLayout.LayoutParams keyParams=new LinearLayout.LayoutParams(-1,0,1);keyParams.topMargin=dp(4);keyParams.bottomMargin=dp(3);root.addView(keyboard,keyParams);
        touchpad=new TouchpadSurface(this,(frame,motion)->ble.sendMouse(frame,motion));
        root.addView(touchpad,new LinearLayout.LayoutParams(keyParams));updateInputMode();
        favorites=row();favorites.setTag("favorite-strip");root.addView(favorites,new LinearLayout.LayoutParams(-1,dp(34)));renderFavorites();
        feedback=label("Готово к вводу",10,MUTED,false);feedback.setMaxLines(1);feedback.setEllipsize(TextUtils.TruncateAt.END);root.addView(feedback,new LinearLayout.LayoutParams(-1,dp(13)));
    }
    private void updateInputMode(){keyboard.stopRepeating();keyboard.setVisibility(mouseMode?View.GONE:View.VISIBLE);keyboard.clearModifiers();touchpad.setVisibility(mouseMode?View.VISIBLE:View.GONE);pointerButton.setText(mouseMode?"Клавиши":"Мышь");pointerButton.setContentDescription(mouseMode?"Переключить на клавиатуру":"Переключить на мышь");touchpad.active(resumed&&mouseMode&&ble.supportsMouse());}
    private void selectLayer(int value){layer=value;keyboard.layer(layer);if(mouseMode){mouseMode=false;getPreferences(MODE_PRIVATE).edit().putBoolean("mouseMode",false).apply();updateInputMode();}for(int i=0;i<layerButtons.length;i++)layerButtons[i].setSelected(i==layer);}
    private Dialog panel(String title,int width,boolean right){
        Dialog dialog=new Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body=vertical();body.setPadding(dp(12),dp(10),dp(12),dp(10));body.setBackground(shape(PAPER,14));
        LinearLayout header=row();TextView heading=label(title,17,INK,true);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));Button close=button("Закрыть",false);close.setOnClickListener(v->dialog.dismiss());header.addView(close,new LinearLayout.LayoutParams(-2,dp(34)));body.addView(header,new LinearLayout.LayoutParams(-1,dp(36)));gap(body,6);
        dialog.setContentView(body);Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.38f);w.setGravity(right?Gravity.END|Gravity.CENTER_VERTICAL:Gravity.CENTER);}
        dialog.setOnShowListener(d->{Window window=dialog.getWindow();if(window!=null)window.setLayout(width,Math.max(dp(190),getWindow().getDecorView().getHeight()-dp(16)));});
        return dialog;
    }
    private LinearLayout panelBody(Dialog dialog){return (LinearLayout)((ViewGroup)dialog.findViewById(android.R.id.content)).getChildAt(0);}
    /** Input dialogs resize above the IME; their fields/actions can scroll on short landscape screens. */
    private void showInputDialog(Dialog dialog){
        LinearLayout body=panelBody(dialog),content=vertical();
        while(body.getChildCount()>2){View child=body.getChildAt(2);body.removeViewAt(2);LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)child.getLayoutParams();p.weight=0;if(p.height==0)p.height=dp(132);content.addView(child,p);}
        ScrollView scroll=new ScrollView(this);scroll.setTag("input-scroll");scroll.setFillViewport(true);scroll.addView(content);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Window window=dialog.getWindow();window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|(Build.VERSION.SDK_INT>=30?WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING:WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE));
        dialog.show();window.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);window.setLayout(panelWidth(false),WindowManager.LayoutParams.MATCH_PARENT);
        new InputViewport(dialog,body,content);
        if(Build.VERSION.SDK_INT>=30){
            window.setDecorFitsSystemWindows(false);
            body.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());body.setPadding(dp(12)+safe.left,dp(10)+safe.top,dp(12)+safe.right,dp(10)+safe.bottom);View focused=dialog.getCurrentFocus();if(focused instanceof EditText)focused.post(()->((EditText)focused).bringPointIntoView(((EditText)focused).getSelectionStart()));return insets;});body.requestApplyInsets();
        }
    }
    private void saveDraftTemplate(EditText input){
        try{TextTemplate entry=TextTemplate.create("",input.getText().toString());List<TextTemplate> all=textTemplates();if(all.size()>=TextTemplate.MAX_COUNT){toast("Можно сохранить до 100 шаблонов");return;}all.add(entry);saveTextTemplates(all);renderTemplates();toast("Шаблон сохранён: "+entry.name);tell("Шаблон сохранён: "+entry.name);}catch(IllegalArgumentException ex){input.setError(ex.getMessage());}
    }
    private int panelWidth(boolean narrow){int width=getResources().getDisplayMetrics().widthPixels;return Math.min(width-dp(20),narrow?Math.max(dp(360),(int)(width*.67)):dp(620));}
    private void registerRemote(Button b){remoteButtons.add(b);b.setEnabled(connected);b.setAlpha(connected?1f:.45f);}
    private void unregister(List<Button> list){remoteButtons.removeAll(list);list.clear();}
    private void sendCommand(CommandSpec command){if(ble.send(command.frame())){keyboard.clearModifiers();tell(command.describe());if(commandsDialog!=null)commandsDialog.dismiss();}}
    private CommandSpec[] loadFavorites(){CommandSpec[] result=CommandSpec.defaults();try{JSONArray array=new JSONArray(getPreferences(MODE_PRIVATE).getString("favorites","[]"));for(int i=0;i<Math.min(6,array.length());i++)try{result[i]=CommandSpec.parse(array.getJSONObject(i));}catch(Exception ignored){}}catch(Exception ignored){}return result;}
    private void renderFavorites(){
        for(int i=0;i<favorites.getChildCount();i++)remoteButtons.remove(favorites.getChildAt(i));favorites.removeAllViews();
        for(int i=0;i<6;i++){final int slot=i;CommandSpec command=pinned[i];Button b=button(command.name,false);b.setTextSize(11);b.setPadding(dp(2),0,dp(2),0);b.setMaxLines(1);b.setEllipsize(TextUtils.TruncateAt.END);b.setOnClickListener(v->sendCommand(pinned[slot]));b.setOnLongClickListener(v->{chooseFavorite(slot);return true;});registerRemote(b);
            // Keep customization available while disconnected; only actual sending is guarded by BLE.
            b.setEnabled(true);b.setAlpha(connected?1f:.65f);weighted(favorites,b,1,-1);
        }
    }
    private List<CommandSpec> savedCommands(){List<CommandSpec> result=new ArrayList<>();try{JSONArray data=new JSONArray(getPreferences(MODE_PRIVATE).getString("commands","[]"));for(int i=0;i<data.length();i++)try{result.add(CommandSpec.parse(data.getJSONObject(i)));}catch(Exception ignored){}}catch(Exception ignored){}return result;}
    private void saveCommands(List<CommandSpec> entries){JSONArray array=new JSONArray();for(CommandSpec entry:entries)try{array.put(entry.json());}catch(JSONException ignored){}getPreferences(MODE_PRIVATE).edit().putString("commands",array.toString()).apply();}
    private void chooseFavorite(int slot){
        List<CommandSpec> choices=new ArrayList<>();for(ShortcutCatalog.Entry item:ShortcutCatalog.ALL)choices.add(new CommandSpec(item.chord,item.modifiers,item.keys));choices.addAll(savedCommands());
        String[] names=new String[choices.size()];for(int i=0;i<names.length;i++)names[i]=choices.get(i).name;
        new SunnyDialogs.Builder(this).setTitle("Быстрая кнопка "+(slot+1)).setItems(names,(d,index)->{
            pinned[slot]=choices.get(index);JSONArray array=new JSONArray();for(CommandSpec entry:pinned)try{array.put(entry.json());}catch(JSONException ignored){}
            getPreferences(MODE_PRIVATE).edit().putString("favorites",array.toString()).apply();renderFavorites();refreshFavoriteEditor();
        }).setNegativeButton("Отмена",null).show();
    }
    private void showFavoriteEditor(){
        favoriteEditor=panel("Настроить нижний ряд",panelWidth(false),false);LinearLayout body=panelBody(favoriteEditor);
        body.addView(label("Нажмите кнопку и выберите сочетание. Настройка сохраняется автоматически.",12,MUTED,false));gap(body,5);
        LinearLayout grid=vertical();body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        for(int r=0;r<3;r++){LinearLayout line=row();grid.addView(line,new LinearLayout.LayoutParams(-1,0,1));for(int c=0;c<2;c++){final int slot=r*2+c;Button b=button("",false);b.setTextSize(12);b.setMaxLines(2);b.setEllipsize(TextUtils.TruncateAt.END);b.setTag("favorite-slot-"+slot);b.setOnClickListener(v->chooseFavorite(slot));favoriteSlots[slot]=b;weighted(line,b,1,-1);}}
        LinearLayout actions=row();Button own=button("+ Своя команда",true);own.setOnClickListener(v->showComposer());Button reset=button("По умолчанию",false);reset.setOnClickListener(v->new SunnyDialogs.Builder(this).setMessage("Восстановить шесть стандартных сочетаний?").setPositiveButton("Восстановить",(d,w)->{pinned=CommandSpec.defaults();getPreferences(MODE_PRIVATE).edit().remove("favorites").apply();renderFavorites();refreshFavoriteEditor();}).setNegativeButton("Отмена",null).show());weighted(actions,own,1,36);weighted(actions,reset,1,36);body.addView(actions);favoriteEditor.show();refreshFavoriteEditor();
    }
    private void refreshFavoriteEditor(){for(int i=0;i<6;i++)if(favoriteSlots[i]!=null)favoriteSlots[i].setText((i+1)+". "+pinned[i].name+(pinned[i].name.equals(pinned[i].describe())?"":"\n"+pinned[i].describe()));}
    private void showCommands(){
        if(commandsDialog!=null&&commandsDialog.isShowing())return;
        commandsDialog=panel("Сочетания клавиш",panelWidth(true),true);LinearLayout body=panelBody(commandsDialog);
        Spinner category=new Spinner(new ContextThemeWrapper(this,R.style.SunnyPopupTheme));category.setPopupBackgroundDrawable(KeyboardTheme.surface(this,false,1));String[] names={"Избранное","Окна и Windows","Текст и правка","Браузер и вкладки","Язык и раскладка","Свои команды"};ArrayAdapter<String> categories=new ArrayAdapter<>(category.getContext(),android.R.layout.simple_spinner_item,names);categories.setDropDownViewResource(R.layout.sunny_dropdown_item);category.setAdapter(categories);body.addView(category,new LinearLayout.LayoutParams(-1,dp(34)));
        commandGrid=vertical();body.addView(commandGrid,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout pages=row();previousPage=button("←",false);nextPage=button("→",false);pageCounter=label("",12,MUTED,false);pageCounter.setGravity(Gravity.CENTER);
        previousPage.setOnClickListener(v->{commandPage--;renderCommandPage();});nextPage.setOnClickListener(v->{commandPage++;renderCommandPage();});weighted(pages,previousPage,1,30);weighted(pages,pageCounter,3,30);weighted(pages,nextPage,1,30);body.addView(pages,new LinearLayout.LayoutParams(-1,dp(34)));
        LinearLayout footer=row();Button editFavorites=button("Нижний ряд",false);editFavorites.setTag("edit-favorites");editFavorites.setOnClickListener(v->{commandsDialog.dismiss();showFavoriteEditor();});Button create=button("+ Собрать сочетание",true);create.setOnClickListener(v->{commandsDialog.dismiss();showComposer();});weighted(footer,editFavorites,1,34);weighted(footer,create,2,34);body.addView(footer,new LinearLayout.LayoutParams(-1,dp(38)));
        category.setSelection(commandGroup);category.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){commandGroup=position;commandPage=0;renderCommandPage();}public void onNothingSelected(AdapterView<?> p){}});
        commandsDialog.setOnDismissListener(d->unregister(menuButtons));commandsDialog.show();renderCommandPage();
    }
    private List<CommandSpec> currentCommands(){if(commandGroup==0)return new ArrayList<>(Arrays.asList(pinned));if(commandGroup==5)return savedCommands();List<CommandSpec> result=new ArrayList<>();for(ShortcutCatalog.Entry item:ShortcutCatalog.ALL)if(item.group==commandGroup-1)result.add(new CommandSpec(item.chord,item.modifiers,item.keys));return result;}
    private void renderCommandPage(){
        if(commandGrid==null)return;unregister(menuButtons);commandGrid.removeAllViews();List<CommandSpec> entries=currentCommands();int pages=Math.max(1,(entries.size()+5)/6);commandPage=Math.max(0,Math.min(commandPage,pages-1));
        for(int r=0;r<2;r++){LinearLayout line=row();commandGrid.addView(line,new LinearLayout.LayoutParams(-1,0,1));for(int c=0;c<3;c++){int index=commandPage*6+r*3+c;if(index>=entries.size()){weighted(line,new View(this),1,-1);continue;}CommandSpec item=entries.get(index);String title=item.name;for(ShortcutCatalog.Entry entry:ShortcutCatalog.ALL)if(entry.chord.equals(item.name)){title+="\n"+entry.title;break;}
            Button b=button(title,false);b.setTextSize(12);b.setMaxLines(3);b.setEllipsize(TextUtils.TruncateAt.END);b.setOnClickListener(v->sendCommand(item));registerRemote(b);menuButtons.add(b);weighted(line,b,1,-1);
            if(commandGroup==5){final int savedIndex=index;b.setOnLongClickListener(v->{new SunnyDialogs.Builder(this).setMessage("Удалить «"+item.name+"»?").setPositiveButton("Удалить",(d,w)->{List<CommandSpec> all=savedCommands();if(savedIndex<all.size())all.remove(savedIndex);saveCommands(all);renderCommandPage();}).setNegativeButton("Отмена",null).show();return true;});}
        }}
        pageCounter.setText(entries.isEmpty()?"Нет сохранённых команд":(commandPage+1)+" / "+pages);previousPage.setEnabled(commandPage>0);nextPage.setEnabled(commandPage+1<pages);
    }
    private void showComposer(){
        commandKeys.clear();
        composerDialog=panel("Собрать сочетание",panelWidth(false),false);LinearLayout body=panelBody(composerDialog);LinearLayout modifiers=row();
        String[] names={"Ctrl","Shift","Alt","Win"};for(int i=0;i<4;i++){CheckBox box=new CheckBox(this);box.setText(names[i]);box.setTextColor(INK);modifierBoxes[i]=box;box.setOnCheckedChangeListener((b,checked)->updatePreview());weighted(modifiers,box,1,36);}body.addView(modifiers);
        commandPreview=label("",16,TEAL,true);commandPreview.setMaxLines(2);body.addView(commandPreview,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout select=row();Button pick=button("Выбрать клавиши",false);pick.setOnClickListener(v->pickCommandKeys());Button reset=button("Сбросить",false);reset.setOnClickListener(v->{commandKeys.clear();for(CheckBox box:modifierBoxes)box.setChecked(false);updatePreview();});weighted(select,pick,2,38);weighted(select,reset,1,38);body.addView(select);
        LinearLayout actions=row();Button save=button("Сохранить",false);save.setOnClickListener(v->saveCommand());Button send=button("Отправить",true);send.setOnClickListener(v->{try{sendCommand(new CommandSpec("",commandModifiers(),selectedKeys()));if(connected)composerDialog.dismiss();}catch(IllegalArgumentException ex){toast(ex.getMessage());}});weighted(actions,save,1,38);weighted(actions,send,1,38);body.addView(actions);composerDialog.show();updatePreview();
    }
    private int commandModifiers(){int mods=0;for(int i=0;i<4;i++)if(modifierBoxes[i]!=null&&modifierBoxes[i].isChecked())mods|=1<<i;return mods;}
    private int[] selectedKeys(){int[] result=new int[commandKeys.size()];int i=0;for(int key:commandKeys)result[i++]=key;return result;}
    private void updatePreview(){if(commandPreview!=null)commandPreview.setText(KeyCatalog.describe(commandModifiers(),selectedKeys()));}
    private void pickCommandKeys(){String[] names=KeyCatalog.ALL.keySet().toArray(new String[0]);Integer[] codes=KeyCatalog.ALL.values().toArray(new Integer[0]);boolean[] checked=new boolean[codes.length];for(int i=0;i<codes.length;i++)checked[i]=commandKeys.contains(codes[i]);LinkedHashSet<Integer> selected=new LinkedHashSet<>(commandKeys);
        new SunnyDialogs.Builder(this).setTitle("До 6 обычных клавиш").setMultiChoiceItems(names,checked,(d,i,on)->{if(on&&selected.size()>=6){((AlertDialog)d).getListView().setItemChecked(i,false);toast("Максимум 6 клавиш");}else if(on)selected.add(codes[i]);else selected.remove(codes[i]);}).setPositiveButton("Выбрать",(d,w)->{commandKeys.clear();commandKeys.addAll(selected);updatePreview();}).setNegativeButton("Отмена",null).show();}
    private void saveCommand(){final CommandSpec entry;try{entry=new CommandSpec("",commandModifiers(),selectedKeys());}catch(IllegalArgumentException ex){toast(ex.getMessage());return;}EditText name=new EditText(this);name.setSingleLine(true);name.setText(entry.describe());name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        new SunnyDialogs.Builder(this).setTitle("Название команды").setView(name).setPositiveButton("Сохранить",(d,w)->{List<CommandSpec> all=savedCommands();if(all.size()>=50){toast("Можно сохранить до 50 команд");return;}String title=name.getText().toString().trim();all.add(new CommandSpec(title.isEmpty()?entry.describe():title,entry.modifiers,entry.keys));saveCommands(all);tell("Сохранено: "+entry.describe());if(composerDialog!=null)composerDialog.dismiss();}).setNegativeButton("Отмена",null).show();}
    private ListView inlineTemplateList;
    private void showText(){
        textDialog=panel("Текст и шаблоны",panelWidth(false),false);LinearLayout body=panelBody(textDialog);
        LinearLayout columns=row(),library=vertical(),editor=vertical();columns.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-1,1);left.rightMargin=dp(10);columns.addView(library,left);columns.addView(editor,new LinearLayout.LayoutParams(0,-1,1.3f));body.addView(columns,new LinearLayout.LayoutParams(-1,dp(244)));
        library.addView(label("Шаблоны · тап — выбрать",12,INK,true));
        CheckBox append=new CheckBox(this);append.setText("Добавлять к тексту");append.setTextSize(11);append.setTextColor(INK);append.setTag("inline-append-template");append.setChecked(getPreferences(MODE_PRIVATE).getBoolean("templateAppend",false));append.setOnCheckedChangeListener((b,on)->getPreferences(MODE_PRIVATE).edit().putBoolean("templateAppend",on).apply());library.addView(append,new LinearLayout.LayoutParams(-1,dp(32)));
        inlineTemplateList=new ListView(this);inlineTemplateList.setTag("inline-templates");inlineTemplateList.setSelector(getDrawable(R.drawable.sunny_list_selector));inlineTemplateList.setDividerHeight(dp(1));library.addView(inlineTemplateList,new LinearLayout.LayoutParams(-1,0,1));
        EditText input=new EditText(this);input.setTag("text-draft");input.setHint("Введите текст или выберите шаблон");input.setText(draft);input.setSelection(input.length());input.setTextSize(16);input.setTextColor(INK);input.setGravity(Gravity.TOP);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});input.setBackground(shape(Color.WHITE,8));editor.addView(input,new LinearLayout.LayoutParams(-1,0,1));
        TextView hint=label("Раскладка: "+language()+" — такая же на компьютере",11,MUTED,false);editor.addView(hint);gap(editor,4);
        Button send=button("Отправить на компьютер",true);send.setEnabled(connected&&!busy);send.setOnClickListener(v->{try{if(ble.send(TextProtocol.encode(input.getText().toString(),language()))){draft=input.getText().toString();InputMethodManager ime=getSystemService(InputMethodManager.class);if(ime!=null)ime.hideSoftInputFromWindow(input.getWindowToken(),0);textDialog.dismiss();tell("Текст передаётся на устройство");}}catch(IllegalArgumentException ex){toast(ex.getMessage());}});editor.addView(send,new LinearLayout.LayoutParams(-1,dp(36)));
        Button save=button("Сохранить как шаблон",false);save.setTag("save-template-from-text");save.setOnClickListener(v->saveDraftTemplate(input));editor.addView(save,new LinearLayout.LayoutParams(-1,dp(34)));
        Button manage=button("Управление шаблонами ▾",false);manage.setTag("open-templates");manage.setTextSize(11);manage.setOnClickListener(v->showTemplates(input));library.addView(manage,new LinearLayout.LayoutParams(-1,dp(34)));
        templateTarget=input;refreshInlineTemplates();textDialog.setOnDismissListener(d->draft=input.getText().toString());showInputDialog(textDialog);
    }
    private void applyTemplate(TextTemplate entry,EditText target){
        boolean adding=getPreferences(MODE_PRIVATE).getBoolean("templateAppend",false);String current=target.getText().toString();TextTemplate.Insertion insertion=TextTemplate.insert(current,adding?current.length():0,current.length(),entry.text,adding&&getPreferences(MODE_PRIVATE).getBoolean("templateSpaces",true));target.setText(insertion.text);target.setSelection(insertion.cursor);draft=insertion.text;
    }
    private void refreshInlineTemplates(){
        if(inlineTemplateList==null)return;List<TextTemplate> entries=textTemplates();String[] names=new String[entries.size()];for(int i=0;i<names.length;i++)names[i]=entries.get(i).name+"\n"+entries.get(i).text.replace('\n',' ');
        inlineTemplateList.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,names){@Override public View getView(int position,View convert,ViewGroup parent){TextView v=(TextView)super.getView(position,convert,parent);v.setTextColor(INK);v.setTextSize(12);v.setMaxLines(2);v.setEllipsize(TextUtils.TruncateAt.END);v.setPadding(dp(8),dp(8),dp(8),dp(8));v.setMinHeight(dp(50));return v;}});
        inlineTemplateList.setOnItemClickListener((parent,view,position,id)->{try{applyTemplate(entries.get(position),templateTarget);}catch(IllegalArgumentException ex){toast(ex.getMessage());}});
        inlineTemplateList.setOnItemLongClickListener((parent,view,position,id)->{editTemplate(entries.get(position),entries.get(position).text);return true;});
    }
    private List<TextTemplate> textTemplates(){List<TextTemplate> result=new ArrayList<>();try{JSONArray array=new JSONArray(getPreferences(MODE_PRIVATE).getString("textTemplates","[]"));for(int i=0;i<array.length();i++)try{result.add(TextTemplate.parse(array.getJSONObject(i)));}catch(Exception ignored){}}catch(Exception ignored){}return result;}
    private void saveTextTemplates(List<TextTemplate> entries){JSONArray array=new JSONArray();for(TextTemplate entry:entries)try{array.put(entry.json());}catch(JSONException ignored){}getPreferences(MODE_PRIVATE).edit().putString("textTemplates",array.toString()).apply();}
    private void showTemplates(EditText target){
        templateTarget=target;templatesDialog=panel("Шаблоны текста",panelWidth(false),false);LinearLayout body=panelBody(templatesDialog);
        LinearLayout options=row();CheckBox append=new CheckBox(this);append.setTag("append-template");append.setText("Добавлять к тексту");append.setTextColor(INK);append.setTextSize(12);append.setChecked(getPreferences(MODE_PRIVATE).getBoolean("templateAppend",false));CheckBox spaces=new CheckBox(this);spaces.setText("Пробел между фразами");spaces.setTextColor(INK);spaces.setTextSize(12);spaces.setChecked(getPreferences(MODE_PRIVATE).getBoolean("templateSpaces",true));spaces.setEnabled(append.isChecked());spaces.setOnCheckedChangeListener((b,on)->getPreferences(MODE_PRIVATE).edit().putBoolean("templateSpaces",on).apply());append.setOnCheckedChangeListener((b,on)->{getPreferences(MODE_PRIVATE).edit().putBoolean("templateAppend",on).apply();spaces.setEnabled(on);});weighted(options,append,1,30);weighted(options,spaces,1,30);body.addView(options,new LinearLayout.LayoutParams(-1,dp(34)));
        templateGrid=vertical();body.addView(templateGrid,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout pages=row();templatePrevious=button("←",false);templateNext=button("→",false);templatePageLabel=label("",12,MUTED,false);templatePageLabel.setGravity(Gravity.CENTER);templatePrevious.setOnClickListener(v->{templatePage--;renderTemplates();});templateNext.setOnClickListener(v->{templatePage++;renderTemplates();});weighted(pages,templatePrevious,1,30);weighted(pages,templatePageLabel,3,30);weighted(pages,templateNext,1,30);body.addView(pages,new LinearLayout.LayoutParams(-1,dp(34)));
        Button create=button("+ Новый шаблон",true);create.setTag("new-text-template");create.setOnClickListener(v->editTemplate(null,""));body.addView(create,new LinearLayout.LayoutParams(-1,dp(34)));templatesDialog.show();renderTemplates();
    }
    private void renderTemplates(){
        refreshInlineTemplates();if(templateGrid==null)return;templateGrid.removeAllViews();List<TextTemplate> entries=textTemplates();int pages=Math.max(1,(entries.size()+5)/6);templatePage=Math.max(0,Math.min(templatePage,pages-1));
        if(entries.isEmpty()){TextView empty=label("Сохраните слова и фразы. Тап вставляет текст, долгое нажатие — редактирование и удаление.",14,MUTED,false);empty.setGravity(Gravity.CENTER);templateGrid.addView(empty,new LinearLayout.LayoutParams(-1,-1));}
        else for(int r=0;r<2;r++){LinearLayout line=row();templateGrid.addView(line,new LinearLayout.LayoutParams(-1,0,1));for(int c=0;c<3;c++){int index=templatePage*6+r*3+c;if(index>=entries.size()){weighted(line,new View(this),1,-1);continue;}TextTemplate entry=entries.get(index);Button b=button(entry.name+"\n"+entry.text.replace('\n',' '),false);b.setTextSize(12);b.setMaxLines(3);b.setEllipsize(TextUtils.TruncateAt.END);b.setTag("template-"+entry.id);b.setOnClickListener(v->{try{boolean adding=getPreferences(MODE_PRIVATE).getBoolean("templateAppend",false);String current=templateTarget.getText().toString();TextTemplate.Insertion insertion=TextTemplate.insert(current,adding?current.length():0,current.length(),entry.text,adding&&getPreferences(MODE_PRIVATE).getBoolean("templateSpaces",true));templateTarget.setText(insertion.text);templateTarget.setSelection(insertion.cursor);draft=insertion.text;templatesDialog.dismiss();}catch(IllegalArgumentException ex){toast(ex.getMessage());}});
            b.setOnLongClickListener(v->{new SunnyDialogs.Builder(this).setTitle(entry.name).setItems(new String[]{"Редактировать","Удалить"},(dialog,choice)->{if(choice==0)editTemplate(entry,entry.text);else new SunnyDialogs.Builder(this).setMessage("Удалить шаблон «"+entry.name+"»?").setPositiveButton("Удалить",(d,w)->{List<TextTemplate> all=textTemplates();for(int i=all.size()-1;i>=0;i--)if(all.get(i).id.equals(entry.id))all.remove(i);saveTextTemplates(all);renderTemplates();}).setNegativeButton("Отмена",null).show();}).show();return true;});weighted(line,b,1,-1);
        }}
        templatePageLabel.setText(entries.isEmpty()?"Нет шаблонов":(templatePage+1)+" / "+pages);templatePrevious.setEnabled(templatePage>0);templateNext.setEnabled(templatePage+1<pages);
    }
    private void editTemplate(TextTemplate existing,String seed){
        templateEditor=panel(existing==null?"Новый шаблон":"Редактировать шаблон",panelWidth(false),false);LinearLayout body=panelBody(templateEditor);
        EditText name=new EditText(this);name.setTag("template-name");name.setHint("Название (необязательно)");name.setTextColor(INK);name.setTextSize(14);name.setSingleLine(true);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});if(existing!=null)name.setText(existing.name);body.addView(name,new LinearLayout.LayoutParams(-1,dp(40)));
        EditText content=new EditText(this);content.setTag("template-content");content.setHint("Слово, фраза или текст");content.setTextColor(INK);content.setTextSize(16);content.setGravity(Gravity.TOP);content.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);content.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);content.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});content.setText(seed);body.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        Button save=button("Сохранить шаблон",true);save.setTag("commit-text-template");save.setOnClickListener(v->{try{TextTemplate entry=existing==null?TextTemplate.create(name.getText().toString(),content.getText().toString()):new TextTemplate(existing.id,name.getText().toString(),content.getText().toString());List<TextTemplate> all=textTemplates();int old=-1;for(int i=0;i<all.size();i++)if(all.get(i).id.equals(entry.id))old=i;if(old>=0)all.set(old,entry);else{if(all.size()>=TextTemplate.MAX_COUNT){toast("Можно сохранить до 100 шаблонов");return;}all.add(entry);}saveTextTemplates(all);templateEditor.dismiss();renderTemplates();tell("Шаблон сохранён: "+entry.name);}catch(IllegalArgumentException ex){toast(ex.getMessage());}});body.addView(save,new LinearLayout.LayoutParams(-1,dp(36)));showInputDialog(templateEditor);
    }
    private LinearLayout section(LinearLayout parent,String title){LinearLayout panel=vertical();panel.setPadding(dp(12),dp(10),dp(12),dp(10));panel.setBackground(shape(Color.WHITE,10));panel.addView(label(title,16,INK,true));gap(panel,6);parent.addView(panel);gap(parent,10);return panel;}
    private void showSettings(){
        if(settingsDialog!=null&&settingsDialog.isShowing())return;settingsDialog=panel("Подключение и настройки",panelWidth(false),false);LinearLayout body=panelBody(settingsDialog);ScrollView scroll=new ScrollView(this);LinearLayout content=vertical();scroll.addView(content);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout connection=section(content,"Плата");connectionMessage=label(stateMessage,13,INK,false);connection.addView(connectionMessage);LinearLayout actions=row();scanButton=button("Найти плату",true);scanButton.setOnClickListener(v->ensureScan());disconnectButton=button("Отключить",false);disconnectButton.setOnClickListener(v->ble.disconnect(true));weighted(actions,scanButton,1,38);weighted(actions,disconnectButton,1,38);connection.addView(actions);
        deviceList=vertical();connection.addView(deviceList);scanHint=label("Для поиска включите Bluetooth",12,MUTED,false);connection.addView(scanHint);
        LinearLayout security=section(content,"Защищённая привязка · прошивка 0.5+");pairingStatus=label(pairingMessage,13,INK,false);security.addView(pairingStatus);Button pair=button("Привязать телефон через OTG",true);pair.setTag("usb-pairing");pair.setOnClickListener(v->{pairingUi.removeCallbacksAndMessages(null);if(pairingPinDialog!=null)pairingPinDialog.dismiss();ble.disconnect(false);usbPairing.start();});security.addView(pair,new LinearLayout.LayoutParams(-1,dp(40)));
        Button diagnostics=button("USB-диагностика",false);diagnostics.setTag("usb-diagnostics");diagnostics.setOnClickListener(v->showUsbDiagnostics());security.addView(diagnostics,new LinearLayout.LayoutParams(-1,dp(40)));
        LinearLayout favoriteSection=section(content,"Нижний ряд · 6 кнопок");Button configure=button("Настроить сочетания",true);configure.setTag("open-favorite-editor");configure.setOnClickListener(v->{settingsDialog.dismiss();showFavoriteEditor();});favoriteSection.addView(configure,new LinearLayout.LayoutParams(-1,dp(40)));
        LinearLayout about=section(content,"О приложении · "+BuildConfig.DISPLAY_VERSION);about.addView(label("Проверка новых версий открывает последний релиз в браузере. Откройте пользовательский репозиторий PhoneKeyboard. Скачайте APK из Assets и установите поверх текущей версии.",13,INK,false));Button releases=button("Релизы на GitHub",true);releases.setTag("open-github-releases");releases.setOnClickListener(v->openReleases());about.addView(releases,new LinearLayout.LayoutParams(-1,dp(40)));
        LinearLayout help=section(content,"Клавиатура");help.addView(label("EN/РУС меняет раскладку приложения. На принимающем устройстве выберите тот же язык.\n\nКнопки «Буквы», «Символы» и «Нав.» переключают клавиши без прокрутки.\n\nДолгое нажатие на быструю команду меняет её. В меню «Свои команды» долгое нажатие удаляет сохранённое сочетание.",13,MUTED,false));
        settingsDialog.setOnDismissListener(d->ble.stopScan());settingsDialog.show();refreshState();
    }
    private static final String RELEASES_URL="https://github.com/arttirliv-tech/phone-keyboard/releases/latest";
    private void openReleases(){try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(RELEASES_URL)));}catch(ActivityNotFoundException ex){new SunnyDialogs.Builder(this).setTitle("Релизы на GitHub").setMessage("Войдите в GitHub и откройте в браузере:\n"+RELEASES_URL).setPositiveButton("Копировать ссылку",(d,w)->copyReport("GitHub Releases",RELEASES_URL)).setNegativeButton("Закрыть",null).show();}}
    private void showUsbDiagnostics(){String report=usbPairing.diagnosticReport();if(usbDialog!=null)usbDialog.dismiss();usbDialog=new SunnyDialogs.Builder(this).setTitle("USB-диагностика").setMessage(report).setPositiveButton("Копировать отчёт",(d,w)->copyReport("PhoneKeyboard USB",report)).setNegativeButton("Закрыть",null).show();}
    private void copyReport(String title,String value){android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText(title,value));toast("Скопировано");}}
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private String[] neededPermissions(){return Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};}
    private void ensureScan(){
        for(String permission:neededPermissions())if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){requestPermissions(neededPermissions(),11);return;}
        BluetoothAdapter adapter=ble.adapter();if(adapter==null){onError("На этом телефоне Bluetooth LE недоступен");return;}
        try{if(!adapter.isEnabled()){startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),12);return;}}catch(SecurityException ex){onError("Разрешите доступ к Bluetooth");return;}
        if(Build.VERSION.SDK_INT<=30){LocationManager location=getSystemService(LocationManager.class);boolean enabled=location!=null&&(Build.VERSION.SDK_INT>=28?location.isLocationEnabled():location.isProviderEnabled(LocationManager.GPS_PROVIDER)||location.isProviderEnabled(LocationManager.NETWORK_PROVIDER));if(!enabled){new SunnyDialogs.Builder(this).setTitle("Включите геолокацию").setMessage("Android 11 и старше требуют геолокацию для поиска BLE. Координаты не сохраняются.").setPositiveButton("Настройки",(d,w)->startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))).setNegativeButton("Отмена",null).show();return;}}
        seen.clear();foundDevices.clear();if(deviceList!=null)deviceList.removeAllViews();searching=true;if(scanHint!=null)scanHint.setText("Ищем плату до 10 секунд…");ble.scan();refreshState();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);if(code!=11)return;boolean granted=results.length>0;for(int result:results)granted&=result==PackageManager.PERMISSION_GRANTED;if(granted)ensureScan();else new SunnyDialogs.Builder(this).setMessage("Разрешите Bluetooth / устройства поблизости; на Android 11 и старше — геолокацию.").setPositiveButton("Настройки приложения",(d,w)->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())))).setNegativeButton("Закрыть",null).show();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==12&&result==RESULT_OK)ensureScan();}
    @Override public void onState(String text,boolean ready,boolean sending){if(ready&&text.contains("защищённое")){pairingUi.removeCallbacksAndMessages(null);pairingMessage="Телефон привязан. Повторный ввод PIN не требуется.";if(pairingStatus!=null)pairingStatus.setText(pairingMessage);if(pairingPinDialog!=null)pairingPinDialog.dismiss();}connected=ready;busy=sending;stateMessage=text;refreshState();}
    private void refreshState(){
        if(touchpad!=null)touchpad.active(resumed&&mouseMode&&ble.supportsMouse());
        if(status==null)return;status.setText((connected?"● ":"○ ")+(connected?"Подключено":searching?"Поиск…":"Подключиться"));status.setTextColor(INK);android.text.SpannableString statusText=new android.text.SpannableString(status.getText());statusText.setSpan(new android.text.style.ForegroundColorSpan(connected?KeyboardTheme.GREEN:MUTED),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);status.setText(statusText);status.setContentDescription(stateMessage);keyboard.ready(connected);if(!connected)keyboard.clearModifiers();
        for(Button b:remoteButtons){b.setEnabled(connected);b.setAlpha(connected?1f:.45f);}for(int i=0;i<favorites.getChildCount();i++){favorites.getChildAt(i).setEnabled(true);favorites.getChildAt(i).setAlpha(connected?1f:.65f);}
        if(connectionMessage!=null)connectionMessage.setText(stateMessage);if(scanButton!=null)scanButton.setEnabled(!searching);if(disconnectButton!=null)disconnectButton.setEnabled(connected);
        if(feedback!=null&&busy)feedback.setText(stateMessage);
    }
    @Override @SuppressLint("MissingPermission") public void onDevice(BluetoothDevice device,String name,int rssi){if(!seen.add(device.getAddress()))return;foundDevices.add(device);if(deviceList==null)return;Button item=button(name+" · "+rssi+" dBm · Подключить",false);item.setOnClickListener(v->{ble.connect(device);if(settingsDialog!=null)settingsDialog.dismiss();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(44));lp.topMargin=dp(5);deviceList.addView(item,lp);if(scanHint!=null)scanHint.setText("Выберите найденную плату");}
    @Override public void onScanEnded(){searching=false;if(scanHint!=null)scanHint.setText(seen.isEmpty()?"Плата не найдена. Проверьте USB-питание.":"Выберите плату выше");refreshState();}
    @Override public void onError(String message){searching=false;connected=ble.ready();busy=ble.busy();stateMessage=message;refreshState();tell(message);toast(message);}
    @Override protected void onSaveInstanceState(Bundle out){
        if(textDialog!=null&&textDialog.isShowing()){
            EditText input=textDialog.findViewById(android.R.id.content).findViewWithTag("text-draft");
            if(input!=null)draft=input.getText().toString();
        }
        out.putString("draft",draft);super.onSaveInstanceState(out);
    }
    @Override protected void onStart(){super.onStart();ble.reconnectSaved();refreshState();}
    @Override protected void onPause(){resumed=false;keyboard.stopRepeating();touchpad.active(false);super.onPause();}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused&&keyboard!=null)keyboard.stopRepeating();}
    @Override protected void onStop(){super.onStop();if(!ble.bonding())ble.disconnect(true);}
    @Override protected void onResume(){super.onResume();resumed=true;refreshState();}
    @Override protected void onDestroy(){pairingUi.removeCallbacksAndMessages(null);if(pairingPinDialog!=null)pairingPinDialog.dismiss();if(usbPairing!=null)usbPairing.close();ble.close();for(Dialog dialog:new Dialog[]{usbDialog,templateEditor,templatesDialog,favoriteEditor,settingsDialog,commandsDialog,composerDialog,textDialog})if(dialog!=null)dialog.dismiss();super.onDestroy();}
}













