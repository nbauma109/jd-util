/*
 * Copyright (c) 2026 GPLv3
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The source being patched, written from the original one, with the layout that the line number options of the decompiler
 * gave it: the {@code /* 12 *}{@code /} margin of each line, and the lines standing where their numbers say.
 */
final class PatchedSource {

    /** The margin that the printer writes at the start of each line: a line number, or blanks when it is unknown. */
    private static final Pattern MARGIN = Pattern.compile("^/\\*([ \\d]+)\\*/ ?", Pattern.MULTILINE);

    private static final Pattern BLANK_LINE = Pattern.compile("\r?\n(?:/\\* +\\*/)?[ \t]*(?=\r?\n)");

    private final String source;
    private final boolean realignLineNumbers;
    private final String lineSeparator;
    /** The number of digits of the margins of the source, or 0 if line numbers are not written. */
    private final int digits;
    private final StringBuilder patched = new StringBuilder();
    private int copied;

    PatchedSource(String source, boolean realignLineNumbers) {
        this.source = source;
        this.realignLineNumbers = realignLineNumbers;
        this.lineSeparator = source.contains("\r\n") ? "\r\n" : "\n";
        Matcher margin = MARGIN.matcher(source);
        this.digits = margin.lookingAt() ? margin.group(1).length() - 2 : 0;
    }

    boolean isReplaced(int offset) {
        return offset < copied;
    }

    /**
     * Replaces the part of the source between {@code start} and {@code end}.
     *
     * @param comment      written just before the replacement
     * @param replacement  the new body, from its opening to its closing brace
     * @param fallbackLine the line, counted from 0, where the body starts in the source that it comes from
     */
    void replace(int start, int end, String comment, String replacement, int fallbackLine) {
        patched.append(source, copied, start);
        int endLine = lineOf(source, end);
        if (realignLineNumbers && fallbackLine < endLine) {
            moveTo(fallbackLine);
        }
        patched.append(comment).append(withMargins(replacement));
        copied = end;
        if (realignLineNumbers) {
            addBlankLines(endLine - lineOf(patched, patched.length()));
            removeFollowingBlankLines(lineOf(patched, patched.length()) - endLine);
        }
    }

    String finish() {
        return patched.append(source, copied, source.length()).toString();
    }

    /** Makes the current line the given one, as far as blank lines allow. */
    private void moveTo(int line) {
        int current = lineOf(patched, patched.length());
        addBlankLines(line - current);
        for (int i = current; i > line; i--) {
            removePrecedingBlankLine();
        }
    }

    private void addBlankLines(int count) {
        for (int i = 0; i < count; i++) {
            patched.append(lineSeparator).append(digits == 0 ? "" : margin(""));
        }
    }

    private void removePrecedingBlankLine() {
        int currentLine = patched.lastIndexOf("\n");
        int previousLine = patched.lastIndexOf("\n", currentLine - 1);
        if (previousLine >= 0) {
            String line = patched.substring(previousLine, currentLine + 1);
            if (BLANK_LINE.matcher(line).lookingAt()) {
                patched.delete(previousLine, currentLine);
            }
        }
    }

    private void removeFollowingBlankLines(int count) {
        Matcher blankLine = BLANK_LINE.matcher(source);
        for (int i = 0; i < count && blankLine.region(copied, source.length()).lookingAt(); i++) {
            copied = blankLine.end();
        }
    }

    /** The replacement with the margins of the source, whatever the ones that it had. */
    private String withMargins(String replacement) {
        StringBuilder result = new StringBuilder();
        String[] lines = replacement.split("\r?\n", -1);
        // the first line starts with the opening brace, which follows the margin of the source
        result.append(lines[0]);
        for (int i = 1; i < lines.length; i++) {
            Matcher margin = MARGIN.matcher(lines[i]);
            boolean hasMargin = margin.lookingAt();
            result.append(lineSeparator);
            if (digits > 0) {
                result.append(margin(hasMargin ? margin.group(1).strip() : ""));
            }
            result.append(lines[i], hasMargin ? margin.end() : 0, lines[i].length());
        }
        return result.toString();
    }

    private String margin(String lineNumber) {
        return "/* " + " ".repeat(Math.max(digits - lineNumber.length(), 0)) + lineNumber + " */ ";
    }

    static int lineOf(CharSequence text, int offset) {
        int line = 0;
        for (int i = 0; i < offset; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }
}
