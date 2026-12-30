/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109)
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import org.jd.core.v1.parser.JdJavaSourceParser;
import org.jd.core.v1.parser.MethodBodyRange;
import org.jd.core.v1.parser.ParseException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Replaces the bodies of the methods which could not be decompiled by the ones of another decompilation of the same class.
 */
public final class MethodPatcher {

    /** The decompiler whose output fills in for the failed methods of the other one. */
    public enum Fallback {
        JD_CORE_V0("/* Patched from JD-Core V0 */"),
        JD_CORE_V1("/* Patched from JD-Core V1 */");

        private final String comment;

        Fallback(String comment) {
            this.comment = comment;
        }

        /** What is written before each body taken from this decompiler. */
        public String comment() {
            return comment;
        }
    }

    /** Heads the bytecode which JD-Core V0 writes, as comments, in place of a method that it could not decompile. */
    public static final String BYTE_CODE = "// Byte code:";

    /** The text that JD-Core V1 writes, in {@code assert} statements, in a method that it could not decompile. */
    public static final String DECOMPILATION_FAILED_AT_LINE = "Decompilation failed at line #";

    /** What JD-Core V0 writes before the signature of a method that it could not decompile. */
    private static final String ERROR_COMMENT = "/* Error */";

    /** What may precede a comment which is alone on its line: blanks, after the margin if there is one. */
    private static final Pattern BEFORE_COMMENT = Pattern.compile("(?:/\\*[ \\d]+\\*/)?\\s*");

    private static final Pattern ANONYMOUS_INDEX = Pattern.compile("\\$\\d+(?=\\$|$)");

    private MethodPatcher() {
    }

    /**
     * Replaces, in {@code sourceCode}, the body of each method which failed to decompile by the body of the same method in
     * {@code fallbackSourceCode}, unless that one failed too or gives its parameters other names. Nothing is decompiled here:
     * the caller provides both sources.
     *
     * <p>A failed method is recognized by {@link #BYTE_CODE} or {@link #DECOMPILATION_FAILED_AT_LINE} in its body, and its
     * counterpart by the names of its class and method and the erased simple names of its parameter types; overloads which these
     * do not tell apart are left as they are. The imports of the
     * fallback which the moved body needs are added to {@code sourceCode}, and a type name which means something else there is
     * written fully qualified.</p>
     *
     * <p>Prerequisites, which are not checked:</p>
     * <ul>
     * <li>both sources are whole compilation units, decompiled from the same class file;</li>
     * <li><b>both are decompiled with line numbers written</b>, whatever {@code writeLineNumbers} is: the margins are what the
     * result is laid out from;</li>
     * <li>both are syntactically valid Java, as the parser does not recover from errors;</li>
     * <li>the types that the fallback does not find in its package or in {@code java.lang} are imported one by one, or written
     * fully qualified. Its wildcard and static imports are not carried over, and the wildcard imports of {@code sourceCode}
     * are not considered.</li>
     * </ul>
     *
     * <p>Once patched, the whole source is laid out again, as the bytecode of a failed method moves the lines which follow it.
     * With {@code realignLineNumbers}, blank lines are added or removed so that each numbered line stands on the line of its
     * number; a line stays lower when there are not enough blank lines before it to remove.</p>
     *
     * @param sourceCode         the source whose failed methods are to be patched
     * @param fallbackSourceCode the source of the same class from the other decompiler
     * @param fallback           the decompiler which produced {@code fallbackSourceCode}
     * @param realignLineNumbers whether the numbered lines of the result stand on the lines of their numbers
     * @param writeLineNumbers   whether the result keeps the margins with the line numbers
     * @return the patched source, laid out as asked
     * @throws ParseException if one of the two sources is not valid Java, in which case the caller should keep
     *         {@code sourceCode}; a lexical error is thrown as an unchecked {@code TokenMgrException}
     */
    public static String patchCode(String sourceCode, String fallbackSourceCode, Fallback fallback, boolean realignLineNumbers,
            boolean writeLineNumbers) throws ParseException {
        String patched = hasFailed(sourceCode) ? replaceFailedMethods(sourceCode, fallbackSourceCode, fallback) : sourceCode;
        return LineLayout.apply(patched, realignLineNumbers, writeLineNumbers);
    }

    private static boolean hasFailed(String code) {
        return code.contains(BYTE_CODE) || code.contains(DECOMPILATION_FAILED_AT_LINE);
    }

    private static String replaceFailedMethods(String sourceCode, String fallbackSourceCode, Fallback fallback)
            throws ParseException {
        Set<String> ambiguous = new HashSet<>();
        Map<String, MethodBodyRange> methods = methodsByKey(sourceCode, ambiguous);
        Map<String, MethodBodyRange> counterparts = methodsByKey(fallbackSourceCode, ambiguous);
        counterparts.keySet().removeAll(ambiguous);
        CodeTransplanter transplanter = new CodeTransplanter(sourceCode, fallbackSourceCode);
        StringBuilder patched = new StringBuilder();
        int copied = 0;
        // in the order of the source, so that a method comes before the methods of the classes that it declares
        for (Map.Entry<String, MethodBodyRange> method : methods.entrySet()) {
            MethodBodyRange range = method.getValue();
            MethodBodyRange counterpart = counterparts.get(method.getKey());
            if (counterpart != null && range.bodyStart() >= copied
                    && hasFailed(sourceCode.substring(range.bodyStart(), range.bodyEnd()))
                    && !hasFailed(fallbackSourceCode.substring(counterpart.bodyStart(), counterpart.bodyEnd()))
                    && canAdapt(transplanter, range, methods, counterparts)) {
                appendUntilBody(patched, sourceCode, copied, range.bodyStart());
                patched.append(fallback.comment()).append(transplanter.adapt(fallbackSourceCode, counterpart.bodyStart(),
                        counterpart.bodyEnd()));
                copied = range.bodyEnd();
            }
        }
        return transplanter.addImports(patched.append(sourceCode, copied, sourceCode.length()).toString());
    }

    /**
     * Whether the body of the method found at {@code range} may be replaced: a method of a local or anonymous class may use the
     * parameters of the methods which enclose it, so these must be named alike too.
     */
    private static boolean canAdapt(CodeTransplanter transplanter, MethodBodyRange range, Map<String, MethodBodyRange> methods,
            Map<String, MethodBodyRange> counterparts) {
        for (Map.Entry<String, MethodBodyRange> method : methods.entrySet()) {
            MethodBodyRange other = method.getValue();
            if (other.bodyStart() <= range.bodyStart() && other.bodyEnd() >= range.bodyEnd()) {
                MethodBodyRange counterpart = counterparts.get(method.getKey());
                if (counterpart == null || !transplanter.canAdapt(counterpart.bodyStart(), other.bodyStart())) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Copies the source up to the body of a method, without the comment which says that it failed. */
    private static void appendUntilBody(StringBuilder patched, String sourceCode, int from, int bodyStart) {
        int error = sourceCode.lastIndexOf(ERROR_COMMENT, bodyStart);
        // the comment belongs to this method if only its signature lies in between
        if (error < from || sourceCode.substring(error, bodyStart).chars().anyMatch(c -> "{};".indexOf(c) >= 0)) {
            patched.append(sourceCode, from, bodyStart);
            return;
        }
        int start = error;
        int end = error + ERROR_COMMENT.length();
        // the whole line goes when the comment is alone on it
        int lineStart = sourceCode.lastIndexOf('\n', error) + 1;
        int lineEnd = sourceCode.indexOf('\n', end);
        if (BEFORE_COMMENT.matcher(sourceCode.substring(lineStart, error)).matches() && sourceCode.substring(end, lineEnd).isBlank()) {
            start = lineStart;
            end = lineEnd + 1;
        }
        patched.append(sourceCode, from, start).append(sourceCode, end, bodyStart);
    }

    /**
     * The method bodies, in the order of the source. Two decompilers may not number the anonymous classes alike, so their
     * methods are identified by the method that encloses them rather than by their index.
     *
     * @param ambiguous receives the keys of the overloads whose parameter types have the same simple names, which cannot be
     *                  told apart, as two decompilers may not write them in the same order
     */
    private static Map<String, MethodBodyRange> methodsByKey(String source, Set<String> ambiguous) throws ParseException {
        List<MethodBodyRange> ranges = new ArrayList<>(JdJavaSourceParser.parseMethodBodyRanges(source));
        ranges.sort(Comparator.comparingInt(MethodBodyRange::bodyStart));
        Map<String, MethodBodyRange> methods = new LinkedHashMap<>();
        Map<String, Integer> occurrences = new HashMap<>();
        Map<String, String> overloads = new HashMap<>();
        Deque<Map.Entry<String, MethodBodyRange>> enclosing = new ArrayDeque<>();
        for (MethodBodyRange range : ranges) {
            while (!enclosing.isEmpty() && enclosing.peek().getValue().bodyEnd() <= range.bodyStart()) {
                enclosing.pop();
            }
            String prefix = enclosing.isEmpty() ? "" : enclosing.peek().getKey() + '>';
            String method = '#' + range.methodName() + '(' + String.join(",", range.parameterTypes()) + ')';
            String signature = prefix + ANONYMOUS_INDEX.matcher(range.typeInternalName()).replaceAll("\\$") + method;
            String key = signature + '@' + occurrences.merge(signature, 1, Integer::sum);
            // with its index, an anonymous class only shares a method with itself
            String other = overloads.put(prefix + range.typeInternalName() + method, key);
            if (other != null) {
                ambiguous.add(other);
                ambiguous.add(key);
            }
            methods.put(key, range);
            enclosing.push(Map.entry(key, range));
        }
        return methods;
    }
}
