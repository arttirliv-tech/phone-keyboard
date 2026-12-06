package com.phonekeyboard.app;

import org.json.*;
import java.util.UUID;

/** A local reusable phrase. Selecting one inserts text; it never sends keystrokes by itself. */
public final class TextTemplate {
    public static final int MAX_COUNT=100;
    public final String id,name,text;
    public TextTemplate(String id,String name,String text) {
        if(id==null||id.isEmpty()||text==null||text.trim().isEmpty())throw new IllegalArgumentException("Введите текст шаблона");
        if(text.length()>TextProtocol.MAX_TEXT)throw new IllegalArgumentException("Шаблон — не больше 2000 символов");
        String title=name==null?"":name.trim();if(title.isEmpty())title=text.trim().replace('\n',' ');
        this.id=id;this.name=title.length()>60?title.substring(0,60):title;this.text=text;
    }
    public static TextTemplate create(String name,String text){return new TextTemplate(UUID.randomUUID().toString(),name,text);}
    public JSONObject json()throws JSONException{return new JSONObject().put("id",id).put("name",name).put("text",text);}
    public static TextTemplate parse(JSONObject json)throws JSONException{return new TextTemplate(json.getString("id"),json.getString("name"),json.getString("text"));}
    public static final class Insertion {
        public final String text;public final int cursor;
        Insertion(String text,int cursor){this.text=text;this.cursor=cursor;}
    }
    public static Insertion insert(String original,int selectionStart,int selectionEnd,String phrase,boolean spaces) {
        if(original==null||phrase==null)throw new IllegalArgumentException("Пустой текст");
        int start=selectionStart<0?original.length():Math.min(selectionStart,original.length());
        int end=selectionEnd<0?start:Math.min(selectionEnd,original.length());
        if(start>end){int swap=start;start=end;end=swap;}
        String value=phrase;
        if(spaces&&!value.isEmpty()){
            if(start>0&&!Character.isWhitespace(original.charAt(start-1))&&!Character.isWhitespace(value.charAt(0))
                &&"([{/@-".indexOf(original.charAt(start-1))<0&&".,;:!?)]}".indexOf(value.charAt(0))<0)value=" "+value;
            if(end<original.length()&&!Character.isWhitespace(original.charAt(end))&&!Character.isWhitespace(value.charAt(value.length()-1))
                &&".,;:!?)]}".indexOf(original.charAt(end))<0&&"([{/@-".indexOf(value.charAt(value.length()-1))<0)value+=" ";
        }
        String result=original.substring(0,start)+value+original.substring(end);
        if(result.length()>TextProtocol.MAX_TEXT)throw new IllegalArgumentException("Получается больше 2000 символов");
        return new Insertion(result,start+value.length());
    }
}
