package com.phonekeyboard.app;
import org.json.*;

/** Uses the same persisted shape as versions 1.1–1.3. */
public final class CommandSpec {
    public final String name;public final int modifiers;public final int[] keys;
    public CommandSpec(String name,int modifiers,int... keys) {
        TextProtocol.chord(modifiers,keys);
        if(modifiers==0&&keys.length==0)throw new IllegalArgumentException("Выберите клавиши");
        this.name=name;this.modifiers=modifiers;this.keys=keys.clone();
    }
    public byte[] frame(){return TextProtocol.chord(modifiers,keys);}
    public String describe(){return KeyCatalog.describe(modifiers,keys);}
    public JSONObject json()throws JSONException {
        JSONArray array=new JSONArray();for(int key:keys)array.put(key);
        return new JSONObject().put("name",name).put("mods",modifiers).put("keys",array);
    }
    public static CommandSpec parse(JSONObject object)throws JSONException {
        JSONArray array=object.getJSONArray("keys");int[] keys=new int[array.length()];
        for(int i=0;i<keys.length;i++)keys[i]=array.getInt(i);
        return new CommandSpec(object.getString("name"),object.getInt("mods"),keys);
    }
    public static CommandSpec[] defaults(){return new CommandSpec[]{
        new CommandSpec("Win + R",8,21),new CommandSpec("Alt + Tab",4,43),
        new CommandSpec("Ctrl + C",1,6),new CommandSpec("Ctrl + V",1,25),
        new CommandSpec("Ctrl + Shift",3),new CommandSpec("Win + Space",8,44)};}
}
