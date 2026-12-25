package org.lazuria.playtest;

/** The physical keys of a US keyboard, with the codes Minecraft's key bindings use. */
public enum Key {
    ESCAPE(1), DIGIT_1(2, '1'), DIGIT_2(3, '2'), DIGIT_3(4, '3'), DIGIT_4(5, '4'), DIGIT_5(6, '5'),
    DIGIT_6(7, '6'), DIGIT_7(8, '7'), DIGIT_8(9, '8'), DIGIT_9(10, '9'), DIGIT_0(11, '0'), MINUS(12, '-'),
    EQUALS(13, '='), BACK(14, '\b'), TAB(15, '\t'), Q(16, 'q'), W(17, 'w'), E(18, 'e'), R(19, 'r'),
    T(20, 't'), Y(21, 'y'), U(22, 'u'), I(23, 'i'), O(24, 'o'), P(25, 'p'), A(30, 'a'), S(31, 's'),
    D(32, 'd'), F(33, 'f'), G(34, 'g'), H(35, 'h'), J(36, 'j'), K(37, 'k'), L(38, 'l'), Z(44, 'z'),
    X(45, 'x'), C(46, 'c'), V(47, 'v'), B(48, 'b'), N(49, 'n'), M(50, 'm'), RETURN(28, '\r'),
    LEFT_CONTROL(29), SEMICOLON(39, ';'), APOSTROPHE(40, '\''), LEFT_SHIFT(42), COMMA(51, ','),
    PERIOD(52, '.'), SLASH(53, '/'), RIGHT_SHIFT(54), LEFT_ALT(56), SPACE(57, ' '), F1(59), F2(60), F3(61),
    F4(62), F5(63), F6(64), F7(65), F8(66), F9(67), F10(68), F11(87), F12(88), RIGHT_CONTROL(157),
    RIGHT_ALT(184), HOME(199), UP(200), PAGE_UP(201), LEFT(203), RIGHT(205), END(207), DOWN(208),
    PAGE_DOWN(209), INSERT(210), DELETE(211);

    private final int code;
    private final char character;

    Key(int code) { this(code, (char) 0); }
    Key(int code, char character) { this.code = code; this.character = character; }

    /** The LWJGL 2 key code, as stored in {@code options.txt}. */
    public int code() { return code; }

    /** What the key types without Shift, or 0. */
    public char character() { return character; }

    /** The key that types {@code character}, or null; the game's text fields only need the character. */
    static Key typing(char character) {
        if (character == '\n') return RETURN;
        for (Key key : values())
            if (key.character != 0 && key.character == Character.toLowerCase(character)) return key;
        return null;
    }
}
