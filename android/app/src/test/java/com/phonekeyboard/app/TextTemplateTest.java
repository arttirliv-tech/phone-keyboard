package com.phonekeyboard.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class TextTemplateTest {
    @Test public void templateRoundTripPreservesPhrasesNewlinesAndId()throws Exception {
        TextTemplate original=TextTemplate.create("Приветствие","Здравствуйте!\nСпасибо за обращение.");TextTemplate loaded=TextTemplate.parse(original.json());
        assertEquals(original.id,loaded.id);assertEquals(original.name,loaded.name);assertEquals(original.text,loaded.text);
        TextTemplate edited=new TextTemplate(original.id,"Новое название","Новый текст");assertEquals(original.id,edited.id);
    }
    @Test public void unnamedTemplateUsesContentAndRejectsEmptyOrOversizedText(){
        assertEquals("Добрый день",TextTemplate.create("","Добрый день").name);
        assertEquals(60,TextTemplate.create("x".repeat(80),"a").name.length());
        assertThrows(IllegalArgumentException.class,()->TextTemplate.create("empty"," \n "));
        assertThrows(IllegalArgumentException.class,()->TextTemplate.create("big","a".repeat(2001)));
    }
    @Test public void wordsAndPhrasesCanBeComposedWithAutomaticSpaces(){
        TextTemplate.Insertion first=TextTemplate.insert("Здравствуйте",12,12,"уважаемый клиент",true);
        assertEquals("Здравствуйте уважаемый клиент",first.text);assertEquals(first.text.length(),first.cursor);
        assertEquals("Hello new world",TextTemplate.insert("Hello world",6,6,"new",true).text);
        assertEquals("Hello new world",TextTemplate.insert("Hello old world",6,9,"new",true).text);
    }
    @Test public void punctuationWhitespaceAndExactModeArePreserved(){
        assertEquals("Hello.",TextTemplate.insert("Hello",5,5,".",true).text);
        assertEquals("(word)",TextTemplate.insert("()",1,1,"word",true).text);
        assertEquals("HelloWorld",TextTemplate.insert("Hello",5,5,"World",false).text);
        assertEquals("Line 1\nLine 2",TextTemplate.insert("Line 1\n",7,7,"Line 2",true).text);
    }
    @Test public void insertionCannotOverflowFirmwareTextLimit(){assertThrows(IllegalArgumentException.class,()->TextTemplate.insert("a".repeat(1999),1999,1999,"long phrase",true));}
}
