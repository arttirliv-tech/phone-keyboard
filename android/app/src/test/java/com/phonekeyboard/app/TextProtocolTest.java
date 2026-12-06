package com.phonekeyboard.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.HashSet;

public class TextProtocolTest {
    @Test public void preservesPrintableAsciiIncludingShiftedSymbols() {
        for(char ch=32;ch<=126;ch++) {
            byte[] frame=TextProtocol.character(ch,TextProtocol.Layout.EN);
            assertEquals(11,frame.length);assertTrue((frame[4]&255)>=4);
            int xor=0;for(int i=1;i<11;i++)xor^=frame[i]&255;assertEquals(0,xor);
        }
    }
    @Test public void preservesControlsUnderstoodByFirmware() {
        byte[] all=TextProtocol.encode("\r\n\t\b\u001b");
        assertEquals(44,all.length);
        assertEquals(40,all[4]);assertEquals(43,all[15]);assertEquals(42,all[26]);assertEquals(41,all[37]);
    }
    @Test public void refusesMismatchedLayoutsAndUnsupportedUnicodeBeforeSending() {
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode("Привет",TextProtocol.Layout.EN));
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode("Hello",TextProtocol.Layout.RU));
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode("Привет 😃",TextProtocol.Layout.RU));
    }
    @Test public void preventsOversizedOrEmptySends() {
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode(""));
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode(null));
        assertEquals(22000, TextProtocol.encode("a".repeat(2000)).length);
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode("a".repeat(2001)));
    }
    @Test public void blocksUnsupportedControlBytes() {
        assertThrows(IllegalArgumentException.class, () -> TextProtocol.encode("a\u0000b"));
    }
    @Test public void mapsAllRussianLettersToDistinctPhysicalKeys() {
        HashSet<Integer> used=new HashSet<>();
        for(char ch:"абвгдеёжзийклмнопрстуфхцчшщъыьэюя".toCharArray()) {
            byte[] lower=TextProtocol.character(ch,TextProtocol.Layout.RU);
            byte[] upper=TextProtocol.character(Character.toUpperCase(ch),TextProtocol.Layout.RU);
            assertEquals(0,lower[3]);assertEquals(2,upper[3]);assertEquals(lower[4],upper[4]);
            assertTrue(used.add(lower[4]&255));
        }
        assertEquals(33,used.size());
        assertEquals(20,TextProtocol.character('й',TextProtocol.Layout.RU)[4]);
        assertEquals(53,TextProtocol.character('ё',TextProtocol.Layout.RU)[4]);
        assertEquals(51,TextProtocol.character('Ж',TextProtocol.Layout.RU)[4]);
    }
    @Test public void mapsRussianPunctuationUsingRussianPhysicalLayout() {
        assertArrayEquals(TextProtocol.chord(0,56),TextProtocol.character('.',TextProtocol.Layout.RU));
        assertArrayEquals(TextProtocol.chord(2,56),TextProtocol.character(',',TextProtocol.Layout.RU));
        assertArrayEquals(TextProtocol.chord(2,32),TextProtocol.character('№',TextProtocol.Layout.RU));
        assertArrayEquals(TextProtocol.chord(2,31),TextProtocol.character('"',TextProtocol.Layout.RU));
        assertEquals(6*11,TextProtocol.encode("Привет",TextProtocol.Layout.RU).length);
    }
    @Test public void encodesAltF4GoldenFrame() {
        assertArrayEquals(new byte[]{0,(byte)165,2,4,61,0,0,0,0,0,(byte)158},TextProtocol.chord(4,61));
    }
    @Test public void allowsModifierOnlyChordAndSixKeys() {
        assertArrayEquals(new byte[]{0,(byte)165,2,3,0,0,0,0,0,0,(byte)164},TextProtocol.chord(3));
        assertEquals(11,TextProtocol.chord(15,4,5,6,7,8,9).length);
        assertThrows(IllegalArgumentException.class,()->TextProtocol.chord(1,4,5,6,7,8,9,10));
        assertThrows(IllegalArgumentException.class,()->TextProtocol.chord(0,4,4));
        assertThrows(IllegalArgumentException.class,()->TextProtocol.chord(0,224));
    }
    @Test public void catalogProvidesCorrectFunctionAndNavigationCodes() {
        assertEquals(Integer.valueOf(61),KeyCatalog.ALL.get("F4"));
        assertEquals(Integer.valueOf(76),KeyCatalog.ALL.get("Delete"));
        assertEquals("Ctrl + Shift",KeyCatalog.describe(3,new int[0]));
        assertEquals("Alt + F4",KeyCatalog.describe(4,new int[]{61}));
    }
}
