/*
 * Copyright (c) 2026 GPLv3
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import org.jd.core.v1.parser.JavaToken;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Moves a method body from one source file to another without changing the meaning of its names: its parameters take the
 * names of the target ones, the imports that it needs are added to the target, and a type name which means something else
 * there is qualified.
 */
final class CodeTransplanter {

    /** What may follow the name of a variable where it is declared. */
    private static final Set<String> DECLARATOR_ENDS = Set.of("=", ";", ",", ")", "[", ":");

    /** The keywords which may precede a name without declaring it. */
    private static final Set<String> STATEMENT_KEYWORDS = Set.of("return", "throw", "case", "yield", "else", "assert", "do");

    private final Names target;
    private final Names origin;
    private final Set<String> added = new TreeSet<>();

    CodeTransplanter(String targetSource, String originSource) {
        this.target = new Names(JavaToken.scan(targetSource));
        this.origin = new Names(JavaToken.scan(originSource));
    }

    /**
     * Whether {@link #adapt} can move the body found between {@code start} and {@code end} in the origin source to the method
     * whose body starts at {@code targetStart} in the target source. The two must list as many parameters: a compact
     * constructor lists none, unlike the explicit form of the same constructor, and the body of one is not valid in the other.
     * And the parameters which are renamed must not be confused with other names of the body.
     */
    boolean canAdapt(int start, int end, int targetStart) {
        List<String> from = origin.parameterNames(start);
        List<String> to = target.parameterNames(targetStart);
        if (from.size() != to.size()) {
            return false;
        }
        for (int i = 0; i < from.size(); i++) {
            String name = from.get(i);
            String newName = to.get(i);
            // renaming is lexical: it cannot tell a parameter from a declaration which hides it in a nested class
            boolean isAmbiguous = !name.equals(newName)
                    && (origin.isRedeclared(name, start, end) || !from.contains(newName) && origin.isUsed(newName, start, end));
            if (isAmbiguous) {
                return false;
            }
        }
        return true;
    }

    /**
     * The body found between {@code start} and {@code end} in the origin source, ready to replace the one which starts at
     * {@code targetStart} in the target source.
     */
    String adapt(String originSource, int start, int end, int targetStart) {
        Map<String, String> parameters = parameterRenames(origin.parameterNames(start), target.parameterNames(targetStart));
        StringBuilder adapted = new StringBuilder();
        int copied = start;
        for (int i = 0; i < origin.tokens.size(); i++) {
            JavaToken token = origin.tokens.get(i);
            String replacement = token.start() >= start && token.end() <= end ? replacement(i, parameters) : null;
            if (replacement != null) {
                adapted.append(originSource, copied, token.start()).append(replacement);
                copied = token.end();
            }
        }
        return adapted.append(originSource, copied, end).toString();
    }

    /** The text to write instead of the token at {@code i} of the origin, or {@code null} to keep it. */
    private String replacement(int i, Map<String, String> parameters) {
        if (!origin.mayNameAType(i)) {
            return null;
        }
        String name = origin.tokens.get(i).image();
        return parameters.containsKey(name) ? parameters.get(name) : qualifiedNameIfNeeded(name);
    }

    private static Map<String, String> parameterRenames(List<String> from, List<String> to) {
        Map<String, String> renames = new HashMap<>();
        for (int i = 0; i < from.size(); i++) {
            renames.put(from.get(i), to.get(i));
        }
        return renames;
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

        /** Whether {@code name} is written on its own, not as a member nor as a method, between the two offsets. */
        private boolean isUsed(String name, int start, int end) {
            for (int i = 0; i < tokens.size(); i++) {
                JavaToken token = tokens.get(i);
                if (token.start() >= start && token.end() <= end && token.is(name) && mayNameAType(i)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether a class declared between the two offsets declares {@code name} again. */
        private boolean isRedeclared(String name, int start, int end) {
            for (int i = 0; i < tokens.size(); i++) {
                JavaToken token = tokens.get(i);
                if (token.start() >= start && token.end() <= end) {
                    int body = classBody(i);
                    if (body >= 0 && declaresBetween(name, i, closingBrace(body))) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** The index of the brace which opens the class declared or instantiated at {@code i}, or -1 if there is none. */
        private int classBody(int i) {
            if (isDeclaration(i)) {
                int brace = i;
                while (!is(brace, "{")) {
                    brace++;
                }
                return brace;
            }
            // the new of a constructor reference instantiates nothing
            if (!is(i, "new") || is(i - 1, "::")) {
                return -1;
            }
            int next = argumentsOrDimensions(i + 1);
            if (is(next, "[")) {
                return -1;
            }
            int end = closing(next, "(", ")");
            return is(end + 1, "{") ? end + 1 : -1;
        }

        /** The index of what follows the type name which starts at {@code i}, whose type arguments may hold brackets. */
        private int argumentsOrDimensions(int i) {
            int next = i;
            int angles = 0;
            while (angles > 0 || !is(next, "(") && !is(next, "[")) {
                String image = tokens.get(next).image();
                if ("<".equals(image)) {
                    angles++;
                } else if (image.startsWith(">")) {
                    angles -= image.length();
                }
                next++;
            }
            return next;
        }

        private int closingBrace(int opening) {
            return closing(opening, "{", "}");
        }

        private int closing(int opening, String open, String close) {
            int depth = 0;
            int i = opening;
            do {
                if (is(i, open)) {
                    depth++;
                } else if (is(i, close)) {
                    depth--;
                }
                i++;
            } while (depth > 0);
            return i - 1;
        }

        private boolean declaresBetween(String name, int from, int to) {
            for (int i = from + 1; i < to; i++) {
                if (is(i, name) && followsAType(i) && DECLARATOR_ENDS.contains(tokens.get(i + 1).image())) {
                    return true;
                }
            }
            return false;
        }

        private boolean followsAType(int i) {
            JavaToken previous = tokens.get(i - 1);
            if (previous.isIdentifierOrKeyword()) {
                return !STATEMENT_KEYWORDS.contains(previous.image());
            }
            // the lexer reads the ellipsis of a variable arity parameter as three dots
            return previous.is("]") || previous.image().startsWith(">") || previous.is(".") && is(i - 2, ".");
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
