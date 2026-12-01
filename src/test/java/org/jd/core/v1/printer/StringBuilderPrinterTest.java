package org.jd.core.v1.printer;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collection;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

@RunWith(Parameterized.class)
public class StringBuilderPrinterTest {

    private final boolean unicodeEscape;
    private final String input;
    private final String expected;

    public StringBuilderPrinterTest(boolean unicodeEscape, String input, String expected) {
        this.unicodeEscape = unicodeEscape;
        this.input = input;
        this.expected = expected;
    }

    @Parameters(name = "{index}: unicodeEscape={0}")
    public static Collection<Object[]> parameters() {
        return Arrays.asList(new Object[][] {
            {true, "A\t\n\u0007\u00e9\uabcd", "A\t\\012\\007\\u00E9\\uABCD"},
            {true, " \u007f", " \u007f"},
            {false, "\n\u00e9", "\n\u00e9"},
            {true, null, "null"}
        });
    }

    @Test
    public void printsText() {
        StringBuilderPrinter printer = new StringBuilderPrinter();
        printer.setUnicodeEscape(unicodeEscape);
        printer.printText(input);
        assertEquals(expected, printer.toString());
    }
}
