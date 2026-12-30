/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109)
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.parser;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

/**
 * A token of a Java source file, comments excluded.
 *
 * @param image the text of the token, with its unicode escapes decoded
 * @param start offset in the source of its first character
 * @param end   offset in the source just after its last character
 */
public record JavaToken(String image, int start, int end) {

  public static List<JavaToken> scan(String source) {
    int[] lineStarts = MethodBodyRange.lineStartOffsets(source);
    JdJavaSourceParser lexer = new JdJavaSourceParser(new StringReader(source));
    List<JavaToken> tokens = new ArrayList<>();
    for (Token t = lexer.getNextToken(); t.kind != JdJavaSourceParserConstants.EOF; t = lexer.getNextToken()) {
      int start = MethodBodyRange.startOfEscape(source, lineStarts[t.beginLine - 1] + t.beginColumn - 1);
      tokens.add(new JavaToken(t.image, start, lineStarts[t.endLine - 1] + t.endColumn));
    }
    return tokens;
  }

  public boolean is(String text) {
    return image.equals(text);
  }

  public boolean isIdentifierOrKeyword() {
    return Character.isJavaIdentifierStart(image.charAt(0));
  }
}
