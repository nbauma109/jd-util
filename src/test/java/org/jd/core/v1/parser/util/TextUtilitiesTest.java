/*
 * Copyright (c) 2008, 2019 Emmanuel Dupuy.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.parser.util;

import org.jd.core.v1.parser.ParseException;
import org.jd.core.v1.parser.Token;
import org.junit.Test;

import static org.jd.core.v1.parser.JdJavaSourceParserConstants.GT;
import static org.jd.core.v1.parser.JdJavaSourceParserConstants.IDENTIFIER;
import static org.jd.core.v1.parser.JdJavaSourceParserConstants.RSHIFT;
import static org.jd.core.v1.parser.JdJavaSourceParserConstants.URSHIFT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

public class TextUtilitiesTest {

    @Test
    public void splitShiftTokenPreservesSourcePositionsAndSuccessor() {
        Token shiftToken = Token.newToken(RSHIFT, ">>");
        shiftToken.beginLine = 3;
        shiftToken.beginColumn = 7;
        shiftToken.endLine = 3;
        shiftToken.endColumn = 8;
        Token successor = Token.newToken(IDENTIFIER, "value");
        shiftToken.next = successor;

        TextUtilities.splitShiftTokenAsRightAngles(shiftToken, 2);

        assertEquals(GT, shiftToken.kind);
        assertEquals(">", shiftToken.image);
        Token injected = shiftToken.next;
        assertNotSame(successor, injected);
        assertRightAngle(injected, shiftToken);
        assertEquals(3, shiftToken.beginLine);
        assertEquals(7, shiftToken.beginColumn);
        assertEquals(3, shiftToken.endLine);
        assertEquals(8, shiftToken.endColumn);
        assertSame(successor, injected.next);
    }

    @Test
    public void splitUnsignedShiftTokenWithoutSuccessor() {
        Token shiftToken = Token.newToken(URSHIFT, ">>>");
        shiftToken.beginLine = 4;
        shiftToken.beginColumn = 2;
        shiftToken.endLine = 4;
        shiftToken.endColumn = 4;

        TextUtilities.splitShiftTokenAsRightAngles(shiftToken, 3);

        assertEquals(GT, shiftToken.kind);
        assertEquals(">", shiftToken.image);
        Token second = shiftToken.next;
        Token third = second.next;
        assertNotSame(shiftToken, second);
        assertNotSame(second, third);
        assertRightAngle(second, shiftToken);
        assertRightAngle(third, shiftToken);
        assertNull(third.next);
    }

    @Test
    public void splitShiftTokenIgnoresNullAndNonPositiveOrSingleCounts() {
        TextUtilities.splitShiftTokenAsRightAngles(null, 3);
        Token shiftToken = Token.newToken(RSHIFT, ">>");
        Token successor = Token.newToken(IDENTIFIER, "value");
        shiftToken.next = successor;

        for (int count : new int[] {-1, 0, 1}) {
            TextUtilities.splitShiftTokenAsRightAngles(shiftToken, count);

            assertEquals(RSHIFT, shiftToken.kind);
            assertEquals(">>", shiftToken.image);
            assertSame(successor, shiftToken.next);
        }
    }

    private void assertRightAngle(Token actual, Token source) {
        assertEquals(GT, actual.kind);
        assertEquals(">", actual.image);
        assertEquals(source.beginLine, actual.beginLine);
        assertEquals(source.beginColumn, actual.beginColumn);
        assertEquals(source.endLine, actual.endLine);
        assertEquals(source.endColumn, actual.endColumn);
    }

    @Test
    public void charLiterals() throws ParseException {
        assertEquals('a', TextUtilities.parseCharLiteral("'a'"));
        assertEquals('\n', TextUtilities.parseCharLiteral("'\\n'"));
    }

    @Test
    public void invalidCharLiterals() {
        assertThrows(ParseException.class, () -> TextUtilities.parseCharLiteral(null));
        assertThrows(ParseException.class, () -> TextUtilities.parseCharLiteral("''"));
        assertThrows(ParseException.class, () -> TextUtilities.parseCharLiteral("a'a'"));
        assertThrows(ParseException.class, () -> TextUtilities.parseCharLiteral("'ab'"));
    }

    @Test
    public void stringLiterals() throws ParseException {
        assertEquals("a\tb", TextUtilities.parseStringLiteral("\"a\\tb\""));
        assertEquals("", TextUtilities.parseStringLiteral(null));
    }

    @Test
    public void invalidStringLiterals() {
        assertThrows(ParseException.class, () -> TextUtilities.parseStringLiteral("a"));
        assertThrows(ParseException.class, () -> TextUtilities.parseStringLiteral("\"a"));
    }
}
