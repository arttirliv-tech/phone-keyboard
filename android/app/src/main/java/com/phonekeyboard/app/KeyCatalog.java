package com.phonekeyboard.app;
import java.util.LinkedHashMap;
import java.util.Map;

public final class KeyCatalog {
    public static final LinkedHashMap<String,Integer> ALL = new LinkedHashMap<>();
    static {
        for (char ch='A'; ch<='Z'; ch++) ALL.put(""+ch,4+ch-'A');
        for (int i=1;i<=9;i++) ALL.put(""+i,29+i);
        ALL.put("0",39);
        for (int i=1;i<=12;i++) ALL.put("F"+i,57+i);
        String[] names={"Enter","Esc","Backspace","Tab","Пробел","-","=","[","]","\\",";","'","`",",",".","/","Caps Lock","Print Screen","Scroll Lock","Pause","Insert","Home","Page Up","Delete","End","Page Down","→","←","↓","↑","Num Lock"};
        int[] codes={40,41,42,43,44,45,46,47,48,49,51,52,53,54,55,56,57,70,71,72,73,74,75,76,77,78,79,80,81,82,83};
        for(int i=0;i<names.length;i++) ALL.put(names[i],codes[i]);
    }
    private KeyCatalog() {}
    public static String name(int code) {
        for(Map.Entry<String,Integer> e:ALL.entrySet()) if(e.getValue()==code) return e.getKey();
        return "HID " + code;
    }
    public static String describe(int mods, int[] codes) {
        StringBuilder b=new StringBuilder();
        String[] names={"Ctrl","Shift","Alt","Win","R Ctrl","R Shift","R Alt","R Win"};
        for(int i=0;i<8;i++) if((mods&(1<<i))!=0) { if(b.length()>0)b.append(" + "); b.append(names[i]); }
        for(int code:codes) { if(b.length()>0)b.append(" + "); b.append(name(code)); }
        return b.length()==0 ? "Выберите модификаторы и клавиши" : b.toString();
    }
}
