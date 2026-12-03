package local.aicodeck.pro8.cast;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class TerminalOutputTest {
    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static void equal(String actual, String expected) {
        if (!actual.equals(expected)) throw new AssertionError("unexpected terminal output");
    }

    public static void main(String[] args) {
        TerminalOutput output = new TerminalOutput();
        byte[] emoji = bytes("🙂");
        equal(output.append(Arrays.copyOfRange(emoji, 0, 2)), "");
        equal(output.append(Arrays.copyOfRange(emoji, 2, 4)), "🙂");
        equal(output.append(bytes("\r\nold\rNEW\b!\r\n")), "🙂\nNE!\n");
        equal(output.append(bytes("\033]52;c;ignored")), "🙂\nNE!\n");
        equal(output.append(bytes("\033\\\033[31m中文\033[0m")), "🙂\nNE!\n中文");

        byte[] burst = new byte[32 * 1024];
        Arrays.fill(burst, (byte) 'x');
        String bounded = output.append(burst);
        if (bounded.length() != 24 * 1024 || bounded.charAt(0) != 'x') {
            throw new AssertionError("scrollback limit");
        }
        System.out.println("Terminal UTF-8, line editing, escape filtering and scrollback passed");
    }
}
