package com.phonekeyboard.app;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class CommandSpecTest {
    @Test public void olderSavedCommandsRoundTripWithoutChangingChord()throws Exception {CommandSpec old=CommandSpec.parse(new JSONObject("{\"name\":\"Моя команда\",\"mods\":3,\"keys\":[23]}"));assertEquals("Моя команда",old.name);assertArrayEquals(TextProtocol.chord(3,23),old.frame());assertArrayEquals(old.frame(),CommandSpec.parse(old.json()).frame());}
    @Test public void defaultsContainSixRequestedQuickCommands(){CommandSpec[] entries=CommandSpec.defaults();assertEquals(6,entries.length);assertArrayEquals(TextProtocol.chord(8,21),entries[0].frame());assertArrayEquals(TextProtocol.chord(4,43),entries[1].frame());assertEquals("Ctrl + Shift",entries[4].describe());}
    @Test public void malformedOrEmptySavedCommandCannotBeSent(){assertThrows(IllegalArgumentException.class,()->new CommandSpec("empty",0));assertThrows(IllegalArgumentException.class,()->new CommandSpec("bad",1,224));}
}
