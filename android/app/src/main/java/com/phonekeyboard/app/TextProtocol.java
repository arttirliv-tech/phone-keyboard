package com.phonekeyboard.app;

import java.io.ByteArrayOutputStream;
import java.util.LinkedHashSet;

/** Protocol 2: 00 A5 02 modifiers key[6] xor. Each frame is a tap + release. */
public final class TextProtocol {
    public static final int FRAME_SIZE = 11, MAX_TEXT = 2000;
    public static final int CTRL = 1, SHIFT = 2, ALT = 4, WIN = 8;
    public enum Layout { EN, RU }
    private TextProtocol() {}
    public static long transmissionDelay(byte[] frame) {
        if(frame.length!=FRAME_SIZE)throw new IllegalArgumentException("Неполный кадр клавиатуры");
        if(frame[2]==3)return 8;
        // Firmware 0.3: 32 + 16 ms per modifier; add transport/scheduling margin.
        return 48L+16L*Integer.bitCount(frame[3]&255);
    }
    public static byte[] chord(int modifiers, int... keys) {
        if (modifiers < 0 || modifiers > 255 || keys.length > 6)
            throw new IllegalArgumentException("В сочетании может быть до 6 клавиш и модификаторы");
        byte[] frame = new byte[FRAME_SIZE];
        frame[1] = (byte)0xA5; frame[2] = 2; frame[3] = (byte)modifiers;
        LinkedHashSet<Integer> unique = new LinkedHashSet<>();
        for (int key : keys) {
            if (key < 4 || key > 0xA4) throw new IllegalArgumentException("Неизвестный код клавиши");
            if (!unique.add(key)) throw new IllegalArgumentException("Клавиша уже добавлена");
        }
        int i = 4; for (int key : unique) frame[i++] = (byte)key;
        for (i = 1; i < FRAME_SIZE - 1; i++) frame[10] ^= frame[i];
        return frame;
    }
    public static byte[] encode(String text) { return encode(text, Layout.EN); }
    public static byte[] encode(String text, Layout layout) {
        if (text == null || text.isEmpty()) throw new IllegalArgumentException("Введите текст");
        if (text.length() > MAX_TEXT) throw new IllegalArgumentException("За один раз — не больше 2000 символов");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean previousCR = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n' && previousCR) { previousCR = false; continue; }
            previousCR = ch == '\r';
            byte[] frame = character(ch, layout);
            out.write(frame, 0, frame.length);
        }
        return out.toByteArray();
    }
    public static byte[] character(char ch, Layout layout) {
        if (ch == '\r' || ch == '\n') return chord(0, 40);
        if (ch == '\t') return chord(0, 43);
        if (ch == '\b') return chord(0, 42);
        if (ch == 27) return chord(0, 41);
        if (ch == ' ') return chord(0, 44);
        char lower = Character.toLowerCase(ch);
        if (layout == Layout.RU) {
            String russian = "йцукенгшщзхъфывапролджэячсмитьбюё";
            String physical = "qwertyuiop[]asdfghjkl;'zxcvbnm,.`";
            int pos = russian.indexOf(lower);
            if (pos >= 0) {
                byte[] mapped = character(physical.charAt(pos), Layout.EN);
                return chord(Character.isUpperCase(ch) ? SHIFT : 0, mapped[4] & 255);
            }
            if (ch >= '0' && ch <= '9') return chord(0, ch == '0' ? 39 : 30 + ch - '1');
            String plain = "-=\\.";
            int[] plainKeys = {45,46,49,56};
            pos = plain.indexOf(ch);
            if (pos >= 0) return chord(0, plainKeys[pos]);
            String upper = "!\"№;%:?*()_+/,";
            int[] upperKeys = {30,31,32,33,34,35,36,37,38,39,45,46,49,56};
            pos = upper.indexOf(ch);
            if (pos >= 0) return chord(SHIFT, upperKeys[pos]);
        } else {
            if (lower >= 'a' && lower <= 'z') return chord(Character.isUpperCase(ch) ? SHIFT : 0, 4 + lower - 'a');
            if (ch >= '0' && ch <= '9') return chord(0, ch == '0' ? 39 : 30 + ch - '1');
            String plain = "-=[]\\;'`,./";
            String upper = "_+{}|:\"~<>?";
            int[] usages = {45,46,47,48,49,51,52,53,54,55,56};
            int pos = plain.indexOf(ch);
            if (pos >= 0) return chord(0, usages[pos]);
            pos = upper.indexOf(ch);
            if (pos >= 0) return chord(SHIFT, usages[pos]);
            pos = "!@#$%^&*()".indexOf(ch);
            if (pos >= 0) return chord(SHIFT, pos == 9 ? 39 : 30 + pos);
        }
        throw new IllegalArgumentException("Символ «" + ch + "» не входит в раскладку " + layout
                + ". Выберите EN или RU под текст и ту же раскладку на принимающем устройстве.");
    }
}
