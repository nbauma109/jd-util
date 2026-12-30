/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109)
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lays out decompiled source from the {@code /* 12 *}{@code /} margins that the line number printer writes: each margin says on
 * which line its text belongs, wherever the text comes from.
 */
final class LineLayout {

    /** The margin at the start of a line: a line number, or blanks when it is unknown. */
    private static final Pattern MARGIN = Pattern.compile("^/\\*([ \\d]+)\\*/ ?");

    /** A line of source without its margin; {@code number} is 0 when unknown. */
    private record Line(int number, String text) {
        boolean isBlank() {
            return text.isBlank();
        }
    }

    private LineLayout() {
    }

    /**
     * @param source             source in which some lines start with a margin
     * @param realignLineNumbers whether to move the numbered lines to the lines of their numbers, as far as blank lines allow
     * @param writeLineNumbers   whether to keep the margins, then on every line and of the same width
     */
    static String apply(String source, boolean realignLineNumbers, boolean writeLineNumbers) {
        String lineSeparator = source.contains("\r\n") ? "\r\n" : "\n";
        List<Line> lines = new ArrayList<>();
        int digits = 0;
        for (String text : source.split("\r?\n", -1)) {
            Matcher margin = MARGIN.matcher(text);
            boolean hasMargin = margin.lookingAt();
            if (hasMargin) {
                digits = Math.max(digits, margin.group(1).length() - 2);
            }
            lines.add(hasMargin ? new Line(number(margin.group(1)), text.substring(margin.end())) : new Line(0, text));
        }
        if (realignLineNumbers) {
            lines = realign(lines);
        }
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                result.append(lineSeparator);
            }
            // what follows the last line separator is not a line
            boolean isEnd = i == lines.size() - 1 && lines.get(i).text().isEmpty();
            if (writeLineNumbers && digits > 0 && !isEnd) {
                result.append(margin(lines.get(i).number(), digits));
            }
            result.append(lines.get(i).text());
        }
        return result.toString();
    }

    private static int number(String margin) {
        return margin.isBlank() ? 0 : Integer.parseInt(margin.strip());
    }

    private static List<Line> realign(List<Line> lines) {
        List<Line> result = new ArrayList<>();
        for (Line line : lines) {
            if (line.number() > 0) {
                addBlankLines(result, line.number() - 1 - result.size());
                removeBlankLines(result, result.size() - line.number() + 1);
            }
            result.add(line);
        }
        return result;
    }

    /** Adds the lines to a blank one found since the last numbered line, so that a declaration stays with its body. */
    private static void addBlankLines(List<Line> lines, int count) {
        if (count <= 0) {
            return;
        }
        int position = lines.size();
        for (int i = lines.size() - 1; i >= 0 && lines.get(i).number() == 0; i--) {
            if (lines.get(i).isBlank()) {
                position = i;
                break;
            }
        }
        for (int i = 0; i < count; i++) {
            lines.add(position, new Line(0, ""));
        }
    }

    /** Removes blank lines found since the last numbered line. */
    private static void removeBlankLines(List<Line> lines, int count) {
        int excess = count;
        for (int i = lines.size() - 1; excess > 0 && i >= 0 && lines.get(i).number() == 0; i--) {
            if (lines.get(i).isBlank()) {
                lines.remove(i);
                excess--;
            }
        }
    }

    private static String margin(int number, int digits) {
        String text = number == 0 ? "" : Integer.toString(number);
        return "/* " + " ".repeat(Math.max(digits - text.length(), 0)) + text + " */ ";
    }
}
