/*
 * Copyright (c) 2026 GPLv3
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Replaces the bodies of the methods which could not be decompiled by the ones of another decompilation of the same class.
 */
public final class MethodPatcher {

    /** The text that JD-Core writes in the body of a method that it could not decompile. */
    public static final String DECOMPILATION_FAILED_AT_LINE = "Decompilation failed at line #";

    public static final String PATCH_COMMENT = "/* Patched from JD-Core V0 */";

    private static final Pattern ANONYMOUS_INDEX = Pattern.compile("\\$\\d+(?=\\$|$)");

    private MethodPatcher() {
    }

    /**
     * Replaces, in {@code sourceCode}, the body of each method which failed to decompile by the body of the same method in
     * {@code fallbackSourceCode}. Nothing is decompiled here: the caller provides both sources.
     *
     * <p>A failed method is recognized by {@link #DECOMPILATION_FAILED_AT_LINE} in its body, and its counterpart by the names of
     * its class and method and the erased simple names of its parameter types. In the moved body, parameters are renamed to
     * the ones of {@code sourceCode}, the imports of the fallback which it needs are added to {@code sourceCode}, and a type
     * name which means something else there is written fully qualified.</p>
     *
     * <p>Prerequisites, which are not checked:</p>
     * <ul>
     * <li>both sources are whole compilation units, decompiled from the same class file with the same line number options;</li>
     * <li>both are syntactically valid Java, as the parser does not recover from errors;</li>
     * <li>the failed methods carry the marker. JD-Core V1 writes it from the line number table, so a class compiled without
     * line numbers gets no marker and is left as it is;</li>
     * <li>the types that the fallback does not find in its package or in {@code java.lang} are imported one by one, or written
     * fully qualified. Its wildcard and static imports are not carried over, and the wildcard imports of {@code sourceCode}
     * are not considered.</li>
     * </ul>
     *
     * <p>The layout follows the line number options of the decompilers:</p>
     * <ul>
     * <li>when line numbers are realigned, the lines of a moved body stand where they stand in the fallback, and blank lines are
     * added or removed around it so that what follows does not move;</li>
     * <li>otherwise no blank line is added;</li>
     * <li>when line numbers are written in the margin, which is recognized from the first line of {@code sourceCode}, every line
     * of the result has one, of the same width.</li>
     * </ul>
     *
     * <p>Added imports share the line of the last import, so that they move nothing.</p>
     *
     * @param sourceCode         the source whose failed methods are to be patched, typically from JD-Core V1
     * @param fallbackSourceCode the source of the same class from another decompiler, typically JD-Core V0
     * @param realignLineNumbers whether the sources were decompiled with their lines realigned on the line numbers
     * @return the patched source, or {@code sourceCode} itself if no method has to be replaced
     * @throws ParseException if one of the two sources is not valid Java, in which case the caller should keep
     *         {@code sourceCode}; a lexical error is thrown as an unchecked {@code TokenMgrException}
     */
    public static String patchCode(String sourceCode, String fallbackSourceCode, boolean realignLineNumbers)
            throws ParseException {
        if (!sourceCode.contains(DECOMPILATION_FAILED_AT_LINE)) {
            return sourceCode;
        }
        Map<String, MethodBodyRange> methods = methodsByKey(sourceCode);
        Map<String, MethodBodyRange> fallbacks = methodsByKey(fallbackSourceCode);
        CodeTransplanter transplanter = new CodeTransplanter(sourceCode, fallbackSourceCode);
        PatchedSource patched = new PatchedSource(sourceCode, realignLineNumbers);
        // in the order of the source, so that a method comes before the methods of the classes that it declares
        for (Map.Entry<String, MethodBodyRange> method : methods.entrySet()) {
            MethodBodyRange range = method.getValue();
            MethodBodyRange fallback = fallbacks.get(method.getKey());
            if (fallback != null && !patched.isReplaced(range.bodyStart())
                    && sourceCode.substring(range.bodyStart(), range.bodyEnd()).contains(DECOMPILATION_FAILED_AT_LINE)) {
                patched.replace(range.bodyStart(), range.bodyEnd(), PATCH_COMMENT,
                        transplanter.adapt(fallbackSourceCode, fallback.bodyStart(), fallback.bodyEnd(), range.bodyStart()),
                        PatchedSource.lineOf(fallbackSourceCode, fallback.bodyStart()));
            }
        }
        return transplanter.addImports(patched.finish());
    }

    /**
     * The method bodies, in the order of the source. Two decompilers may not number the anonymous classes alike, so their
     * methods are identified by the method that encloses them rather than by their index.
     */
    private static Map<String, MethodBodyRange> methodsByKey(String source) throws ParseException {
        List<MethodBodyRange> ranges = new ArrayList<>(JdJavaSourceParser.parseMethodBodyRanges(source));
        ranges.sort(Comparator.comparingInt(MethodBodyRange::bodyStart));
        Map<String, MethodBodyRange> methods = new LinkedHashMap<>();
        Map<String, Integer> occurrences = new HashMap<>();
        Deque<Map.Entry<String, MethodBodyRange>> enclosing = new ArrayDeque<>();
        for (MethodBodyRange range : ranges) {
            while (!enclosing.isEmpty() && enclosing.peek().getValue().bodyEnd() <= range.bodyStart()) {
                enclosing.pop();
            }
            String signature = (enclosing.isEmpty() ? "" : enclosing.peek().getKey() + '>')
                    + ANONYMOUS_INDEX.matcher(range.typeInternalName()).replaceAll("\\$")
                    + '#' + range.methodName() + '(' + String.join(",", range.parameterTypes()) + ')';
            String key = signature + '@' + occurrences.merge(signature, 1, Integer::sum);
            methods.put(key, range);
            enclosing.push(Map.entry(key, range));
        }
        return methods;
    }
}
