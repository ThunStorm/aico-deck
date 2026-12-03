package local.aicodeck.pro8.cast;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Bounded line terminal for TERM=dumb. Escape sequences never become UI actions. */
final class TerminalOutput {
    private static final int HISTORY = 24 * 1024;
    private final StringBuilder text = new StringBuilder();
    private final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE);
    private final ByteBuffer bytes = ByteBuffer.allocate(32 * 1024 + 4);
    private final CharBuffer chars = CharBuffer.allocate(bytes.capacity());
    private int lineStart, cursor, escape;

    String append(byte[] chunk) {
        bytes.put(chunk).flip();
        decoder.decode(bytes, chars, false);
        bytes.compact();
        chars.flip();
        while (chars.hasRemaining()) accept(chars.get());
        chars.clear();
        if (text.length() > HISTORY) {
            int cut = text.length() - HISTORY;
            if (Character.isLowSurrogate(text.charAt(cut))) cut++;
            text.delete(0, cut);
            lineStart = Math.max(0, lineStart - cut);
            cursor = Math.max(0, cursor - cut);
        }
        return text.toString();
    }

    private void accept(char c) {
        if (escape == 1) {
            switch (c) {
                case '[': escape = 2; break;
                case ']': case 'P': case '_': case '^': case 'X': escape = 3; break;
                default: escape = c >= 0x20 && c <= 0x2f ? 5 : 0;
            }
        } else if (escape == 2 || escape == 5) {
            if (c == 27) escape = 1;
            else if (c >= (escape == 2 ? '@' : '0') && c <= '~') escape = 0;
        } else if (escape == 3 || escape == 4) {
            if (c == 7 || (escape == 4 && c == '\\')) escape = 0;
            else escape = c == 27 ? 4 : 3;
        } else if (c == 27) {
            escape = 1;
        } else if (c == '\r') {
            cursor = lineStart;
        } else if (c == '\n') {
            text.append(c);
            cursor = lineStart = text.length();
        } else if (c == '\b') {
            if (cursor > lineStart) {
                cursor--;
                if (cursor > lineStart && Character.isLowSurrogate(text.charAt(cursor))) cursor--;
            }
        } else if (c == '\t' || !Character.isISOControl(c)) {
            if (cursor == text.length()) text.append(c);
            else text.setCharAt(cursor, c);
            cursor++;
        }
    }
}
