/*
 * Copyright (c) 2026 GPLv3
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import org.jd.core.v1.parser.JavaToken;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Moves a method body from one source file to another without changing the meaning of its names: the imports that it needs
 * are added to the target, and a type name which means something else there is qualified. The parameters are not renamed, so
 * the two methods must give them the same names.
 */
final class CodeTransplanter {

    private final Names target;
    private final Names origin;
    private final Set<String> added = new TreeSet<>();

    CodeTransplanter(String targetSource, String originSource) {
        this.target = new Names(JavaToken.scan(targetSource));
        this.origin = new Names(JavaToken.scan(originSource));
    }

    /**
     * Whether {@link #adapt} can move the body found at {@code start} in the origin source to the method whose body starts at
     * {@code targetStart} in the target source: both must give their parameters the same names, in the same order. A compact
     * constructor lists none, unlike the explicit form of the same constructor, and the body of one is not valid in the other.
     */
    boolean canAdapt(int start, int targetStart) {
        return origin.parameterNames(start).equals(target.parameterNames(targetStart));
    }

    /**
     * The body found between {@code start} and {@code end} in the origin source, ready to replace one of the target source.
     */
    String adapt(String originSource, int start, int end) {
        Set<String> parameters = new HashSet<>(origin.parameterNames(start));
        StringBuilder adapted = new StringBuilder();
        int copied = start;
        for (int i = 0; i < origin.tokens.size(); i++) {
            JavaToken token = origin.tokens.get(i);
            boolean isInBody = token.start() >= start && token.end() <= end;
            boolean isType = isInBody && origin.mayNameAType(i)
                    && (!parameters.contains(token.image()) || origin.isUsedAsAType(i));
            String replacement = isType ? qualifiedNameIfNeeded(token.image()) : null;
            if (replacement != null) {
                adapted.append(originSource, copied, token.start()).append(replacement);
                copied = token.end();
            }
        }
        return adapted.append(originSource, copied, end).toString();
    }

    /** The name to write instead of {@code simpleName}, or {@code null} to keep it, after noting the import it may need. */
    private String qualifiedNameIfNeeded(String simpleName) {
        String imported = origin.imports.get(simpleName);
        return imported == null ? qualifiedImplicitName(simpleName) : qualifiedImportedName(simpleName, imported);
    }

    private String qualifiedImportedName(String simpleName, String imported) {
        String targetImport = target.imports.get(simpleName);
        if (imported.equals(targetImport)) {
            return null;
        }
        if (targetImport != null || target.declared.contains(simpleName)) {
            return imported;
        }
        String packageName = imported.substring(0, imported.lastIndexOf('.'));
        if ("java.lang".equals(packageName) || packageName.equals(target.packageName)) {
            return null;
        }
        // the target already uses this name for a type of its package or of java.lang
        if (target.used.contains(simpleName)) {
            return imported;
        }
        added.add(imported);
        return null;
    }

    private String qualifiedImplicitName(String simpleName) {
        // without an import, the name is the one of a type of java.lang or of the package, unless the origin declares it
        String targetImport = target.imports.get(simpleName);
        if (targetImport == null || origin.declared.contains(simpleName) || !Character.isUpperCase(simpleName.charAt(0))) {
            return null;
        }
        String qualifiedName;
        if (isInJavaLang(simpleName)) {
            qualifiedName = "java.lang." + simpleName;
        } else if (!origin.packageName.isEmpty()) {
            qualifiedName = origin.packageName + '.' + simpleName;
        } else {
            return null;
        }
        return qualifiedName.equals(targetImport) ? null : qualifiedName;
    }

    private static boolean isInJavaLang(String simpleName) {
        try {
            Class.forName("java.lang." + simpleName, false, null);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Adds to {@code patched} the imports noted by {@link #adapt}. They share a line with the last import (or with the package
     * declaration), so that no line moves. {@code patched} must be identical to the target source up to that point.
     */
    String addImports(String patched) {
        if (added.isEmpty()) {
            return patched;
        }
        StringBuilder imports = new StringBuilder();
        for (String qualifiedName : added) {
            imports.append(target.headerEnd == 0 ? "" : " ").append("import ").append(qualifiedName).append(';')
                    .append(target.headerEnd == 0 ? " " : "");
        }
        // without a header, the first token comes after the margin of the first line, if any
        int offset = target.headerEnd == 0 ? target.tokens.get(0).start() : target.headerEnd;
        return new StringBuilder(patched).insert(offset, imports).toString();
    }

    /** What the simple names of a source file refer to. */
    private static final class Names {

        private final List<JavaToken> tokens;
        private final Map<String, String> imports = new LinkedHashMap<>();
        private final Set<String> declared = new HashSet<>();
        private final Set<String> used = new HashSet<>();
        private String packageName = "";
        /** Offset just after the last import, or after the package declaration, or 0. */
        private int headerEnd;

        private Names(List<JavaToken> tokens) {
            this.tokens = tokens;
            int i = 0;
            while (i < tokens.size()) {
                JavaToken token = tokens.get(i);
                if (token.is("package") || token.is("import")) {
                    i = readHeader(i);
                } else if (isDeclaration(i)) {
                    declared.add(tokens.get(i + 1).image());
                } else if (mayNameAType(i)) {
                    used.add(token.image());
                }
                i++;
            }
        }

        /** The names of the parameters of the method whose body starts at {@code bodyStart}. */
        private List<String> parameterNames(int bodyStart) {
            List<String> names = new ArrayList<>();
            int depth = 0;
            for (int i = closingParenthesisBefore(bodyStart), end = i; i >= 0; i--) {
                JavaToken token = tokens.get(i);
                if (token.is(")") || token.image().startsWith(">")) {
                    depth += token.image().length();
                } else if (token.is("(") || token.is("<")) {
                    depth--;
                }
                // a name is followed, after any array dimensions, by the closing parenthesis or by the comma before the next one
                int next = afterDimensions(i + 1);
                boolean isLast = next == end || depth == 1 && is(next, ",");
                if (isLast && token.isIdentifierOrKeyword()) {
                    names.add(0, token.image());
                }
                if (depth == 0) {
                    break;
                }
            }
            return names;
        }

        private int afterDimensions(int i) {
            int next = i;
            while (is(next, "[") || is(next, "]")) {
                next++;
            }
            return next;
        }

        /** The index of the token which ends the parameter list, before any throws clause, or -1 if there is no list. */
        private int closingParenthesisBefore(int bodyStart) {
            int i = 0;
            while (tokens.get(i).start() < bodyStart) {
                i++;
            }
            // the brace which opens the type ends the search at the latest
            for (i--; !is(i, "{") && !is(i, "}") && !is(i, ";"); i--) {
                if (is(i, ")")) {
                    return i;
                }
            }
            return -1;
        }

        /** Whether the name at {@code i}, which a variable also bears, is instantiated or declares a variable. */
        private boolean isUsedAsAType(int i) {
            return is(i - 1, "new") || tokens.get(i + 1).isIdentifierOrKeyword();
        }

        private int readHeader(int keyword) {
            StringBuilder name = new StringBuilder();
            boolean isStatic = false;
            int i = keyword + 1;
            for (; !tokens.get(i).is(";"); i++) {
                if (tokens.get(i).is("static")) {
                    isStatic = true;
                } else {
                    name.append(tokens.get(i).image());
                }
            }
            headerEnd = tokens.get(i).end();
            if (tokens.get(keyword).is("package")) {
                packageName = name.toString();
            } else if (!isStatic && name.indexOf("*") < 0) {
                imports.put(name.substring(name.lastIndexOf(".") + 1), name.toString());
            }
            return i;
        }

        private boolean isDeclaration(int i) {
            JavaToken token = tokens.get(i);
            return (token.is("class") || token.is("interface") || token.is("enum") || token.is("record"))
                    && !is(i - 1, ".") && tokens.get(i + 1).isIdentifierOrKeyword();
        }

        /** Whether the token at {@code i} is a name which is not a member of something, nor the name of a method. */
        private boolean mayNameAType(int i) {
            if (!tokens.get(i).isIdentifierOrKeyword() || is(i - 1, ".") || is(i - 1, "::")) {
                return false;
            }
            return !is(i + 1, "(") || is(i - 1, "new") || is(i - 1, "@");
        }

        private boolean is(int i, String text) {
            return i >= 0 && tokens.get(i).is(text);
        }
    }
}
