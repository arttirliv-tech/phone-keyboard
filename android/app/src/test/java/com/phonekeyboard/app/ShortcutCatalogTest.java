package com.phonekeyboard.app;
import org.junit.Test;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class ShortcutCatalogTest {
    @Test public void everyPresetHasValidUniqueNameAndPhysicalKeys() {
        Set<String> names=new HashSet<>();int[] groups=new int[ShortcutCatalog.GROUPS.length];
        for(ShortcutCatalog.Entry item:ShortcutCatalog.ALL) {
            assertTrue(names.add(item.chord));assertTrue(item.group>=0&&item.group<groups.length);groups[item.group]++;
            assertFalse(item.title.isEmpty());assertEquals(11,TextProtocol.chord(item.modifiers,item.keys).length);
        }
        assertTrue(names.contains("Win + R"));assertTrue(names.contains("Alt + Tab"));
        for(int count:groups)assertTrue(count>=4);
    }
    @Test public void requestedShortcutsHaveCorrectModifierAndUsageCodes() {
        for(ShortcutCatalog.Entry item:ShortcutCatalog.ALL) {
            if(item.chord.equals("Win + R")) {assertEquals(8,item.modifiers);assertArrayEquals(new int[]{21},item.keys);}
            if(item.chord.equals("Alt + Tab")) {assertEquals(4,item.modifiers);assertArrayEquals(new int[]{43},item.keys);}
            if(item.chord.equals("Ctrl + Shift")) {assertEquals(3,item.modifiers);assertEquals(0,item.keys.length);}
        }
    }
    @Test public void transmissionPacingCoversAllModifierPlansAndKeepsFramesAtomic() {
        for(int mask=0;mask<256;mask++) {
            byte[] frame=TextProtocol.chord(mask,4);
            assertTrue(TextProtocol.transmissionDelay(frame)>=32+16*Integer.bitCount(mask)+16);
        }
        assertThrows(IllegalArgumentException.class,()->TextProtocol.transmissionDelay(new byte[20]));
    }
    @Test public void applicationIsRestrictedToBothLandscapeDirections()throws Exception {
        String manifest=new String(Files.readAllBytes(Paths.get("src/main/AndroidManifest.xml")),StandardCharsets.UTF_8);
        assertTrue(manifest.contains("android:screenOrientation=\"sensorLandscape\""));
    }
}
