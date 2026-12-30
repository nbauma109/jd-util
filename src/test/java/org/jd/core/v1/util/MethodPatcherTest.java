/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109)
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import org.jd.core.v1.parser.ParseException;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MethodPatcherTest {

    private static final String FAILED = MethodPatcher.DECOMPILATION_FAILED_AT_LINE;

    private static final String PATCHED = MethodPatcher.Fallback.JD_CORE_V0.comment();

    private static final String STUB = "assert false : \"" + FAILED + "1\";";

    private static final Pattern NUMBERED_LINE = Pattern.compile("/\\* *(\\d+) \\*/");

    /** Patches without touching the layout, for the tests of what is replaced and how. */
    private static String patch(String code, String fallback) throws ParseException {
        return MethodPatcher.patchCode(code, fallback, MethodPatcher.Fallback.JD_CORE_V0, false, true);
    }

    private static String source(String... members) {
        return "package demo;\n\npublic class Calc {\n" + String.join("", members) + "}\n";
    }

    private static String working(String signature, String body) {
        return "    " + signature + " {\n        " + body + "\n    }\n";
    }

    private static String failed(String signature) {
        return "    " + signature + " {\n        // " + FAILED + "12\n        throw new IllegalStateException();\n    }\n";
    }

    private static String replaced(String signature, String body) {
        return "    " + signature + " " + PATCHED + "{\n        " + body + "\n    }\n";
    }

    private static String file(String header, String... members) {
        return "package demo;\n" + header + "class Calc {\n" + String.join("", members) + "}\n";
    }

    /** The body of the only method of {@code result}, without the patch comment. */
    private static String patchedBody(String result) {
        return result.substring(result.indexOf(PATCHED) + PATCHED.length(), result.lastIndexOf("\n}"));
    }

    private static String header(String result) {
        return result.substring(0, result.indexOf("class Calc"));
    }

    private static String resource(String name, String lineSeparator) throws IOException {
        try (InputStream in = MethodPatcherTest.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\n", lineSeparator);
        }
    }

    /**
     * Patches real outputs, in the four combinations of the line number options. Both decompilers were asked to write line
     * numbers, with and without realignment ({@code rt} and {@code rf}); the expected results are named after the options
     * of the patcher. Every one of them compiles. Exercise both LF and CRLF regardless of the checkout's line endings.
     */
    private static void patchRealOutputs(String name, String source, String other, MethodPatcher.Fallback fallback)
            throws IOException, ParseException {
        for (String lineSeparator : List.of("\n", "\r\n")) {
            patchRealOutputs(name, source, other, fallback, lineSeparator);
        }
    }

    private static void patchRealOutputs(String name, String source, String other, MethodPatcher.Fallback fallback,
            String lineSeparator) throws IOException, ParseException {
        for (String input : List.of("rf", "rt")) {
            for (boolean write : new boolean[] { false, true }) {
                boolean realign = "rt".equals(input);
                String expected = name + '-' + input + (write ? "-wt" : "-wf") + ".patched.txt";

                String result = MethodPatcher.patchCode(resource(name + '-' + input + '.' + source + ".txt", lineSeparator),
                        resource(name + '-' + input + '.' + other + ".txt", lineSeparator), fallback, realign, write);

                assertEquals(expected, resource(expected, lineSeparator), result);
                assertEquals(expected, write, result.startsWith("/*"));
                if (write) {
                    assertTrue(expected, result.lines().allMatch(l -> l.matches("/\\*[ \\d]{4}\\*/.*")));
                }
                if (write && realign) {
                    assertRealigned(expected, result);
                }
            }
        }
    }

    /** Every numbered line stands on the line of that number. */
    private static void assertRealigned(String name, String result) {
        String[] lines = result.lines().toArray(String[]::new);
        int numbered = 0;
        for (int i = 0; i < lines.length; i++) {
            Matcher margin = NUMBERED_LINE.matcher(lines[i]);
            if (margin.lookingAt()) {
                assertEquals(name + ": " + lines[i], i + 1, Integer.parseInt(margin.group(1)));
                numbered++;
            }
        }
        assertTrue(name, numbered > 0);
    }

    /**
     * The outputs for this class, compiled by {@code javac} 25:
     *
     * <pre>{@code
     * package demo;
     *
     * import java.util.BitSet;
     *
     * public class TernaryCondition {
     *     public int test(String a, String b, int[] data) {
     *         BitSet bits = new BitSet();
     *         if (((a.isEmpty() && a == b) ? a.equals(b) : b == null) || a == null) {
     *             bits.set(data.length);
     *         }
     *         return bits.length();
     *     }
     *
     *     public int twice(int value) {
     *         return value * 2;
     *     }
     * }
     * }</pre>
     *
     * <p>JD-Core V1 at commit e2e4ce47 writes the bytecode of {@code test}, which keeps it from realigning the class; JD-Core
     * V0 at commit 490df4d6 decompiles it.</p>
     */
    @Test
    public void jdCoreV0FillsInForJdCoreV1() throws IOException, ParseException {
        patchRealOutputs("TernaryCondition", "jdcore-v1", "jdcore-v0", MethodPatcher.Fallback.JD_CORE_V0);
    }

    /**
     * The outputs for this class, compiled by {@code javac} 25:
     *
     * <pre>{@code
     * package demo;
     *
     * import java.util.Objects;
     * import java.util.function.Predicate;
     *
     * public class MethodRefArgument {
     *     static void apply(Object target, Class<?> type, Predicate<Object> filter) {
     *     }
     *
     *     void inject(Object target) {
     *         apply(target, target.getClass(), Objects::nonNull);
     *     }
     * }
     * }</pre>
     *
     * <p>JD-Core V0 0.8.31, naming the parameters of a failed method as in any other, writes the bytecode of {@code inject};
     * JD-Core 1.3.7 decompiles it.</p>
     */
    @Test
    public void jdCoreV1FillsInForJdCoreV0() throws IOException, ParseException {
        patchRealOutputs("MethodRefArgument", "jdcore-v0", "jdcore-v1", MethodPatcher.Fallback.JD_CORE_V1);
    }

    @Test
    public void aFallbackWhichFailedTooIsNotUsed() throws ParseException {
        String code = source(failed("void broken()"));
        String fallback = source(working("void broken()", MethodPatcher.BYTE_CODE + "\n        //   0: return"));

        assertEquals(code, patch(code, fallback));
    }

    @Test
    public void theErrorCommentOfAnotherMethodStays() throws ParseException {
        String lost = "    /* Error */\n    void lost() {\n        " + MethodPatcher.BYTE_CODE + "\n    }\n";
        String code = source(lost, "    /* Error */ void broken() {\n        " + MethodPatcher.BYTE_CODE + "\n    }\n");
        String fallback = source(working("void broken()", "run();"));

        assertEquals(source(lost, "     void broken() " + PATCHED + "{\n        run();\n    }\n"), patch(code, fallback));
    }

    @Test
    public void blankLinesAreAddedBeforeADeclarationRatherThanInside() throws ParseException {
        String code = "/*   */ class A {\n/*   */   int a;\n/*   */\n/*   */   void b() {\n/* 6 */     run();\n/*   */   }\n/*   */ }\n";

        String result = MethodPatcher.patchCode(code, "not Java", MethodPatcher.Fallback.JD_CORE_V0, true, false);

        assertEquals("class A {\n  int a;\n\n\n\n  void b() {\n    run();\n  }\n}\n".replace("\n\n\n\n", "\n\n\n"),
                result);
    }

    @Test
    public void blankLinesAreRemovedToMoveALineUp() throws ParseException {
        String code = "/*   */ class A {\n\n\n/*   */   void b() {\n/* 3 */     run();\n/*   */   }\n/*   */ }\n";

        assertEquals("class A {\n  void b() {\n    run();\n  }\n}\n",
                MethodPatcher.patchCode(code, "", MethodPatcher.Fallback.JD_CORE_V0, true, false));
    }

    @Test
    public void marginsAreGivenOneWidthAndTheLineSeparatorIsKept() throws ParseException {
        String code = "/* */ class A {\r\n/* 100 */   int a;\r\nint b;\r\n/* */ }";

        assertEquals("/*     */ class A {\r\n/* 100 */   int a;\r\n/*     */ int b;\r\n/*     */ }",
                MethodPatcher.patchCode(code, "", MethodPatcher.Fallback.JD_CORE_V0, false, true));
    }

    @Test
    public void overloadsAreMatchedByTheirParameterTypesHoweverTheyAreWritten() throws ParseException {
        String code = source(failed("void broken(int a)"), failed("void broken(java.lang.String s)"));
        String fallback = source(working("void broken(String s)", "s();"), working("void broken(int a)", "i();"));

        assertEquals(source(replaced("void broken(int a)", "i();"), replaced("void broken(java.lang.String s)", "s();")),
                patch(code, fallback));
    }

    @Test
    public void aSourceWithoutAFailedMethodIsReturnedWithoutReadingTheFallback() throws ParseException {
        String code = source(working("int ok()", "return 1;"));

        assertEquals(code, patch(code, "not Java"));
    }

    @Test
    public void aFailedMethodWithNoCounterpartStaysAsItIs() throws ParseException {
        String code = source(failed("void onlyHere()"));

        assertEquals(code, patch(code, source(working("void other()", "run();"))));
    }

    @Test
    public void anonymousClassesAreNotMatchedByTheirIndex() throws ParseException {
        String field = "    Object f = new Object() {\n void run() %s{\n %s\n }\n };\n";
        String local = "new Object() {\n void run() {\n a();\n }\n };";
        // the method could not be decompiled, so the anonymous class which it declares is missing
        String code = source(failed("void a()"), String.format(field, "", "// " + FAILED + "7"));
        String fallback = source(working("void a()", local), String.format(field, "", "b();"));

        String result = patch(code, fallback);

        assertEquals(source("    void a() " + PATCHED + "{\n        " + local + "\n    }\n",
                String.format(field, PATCHED, "b();")), result);
    }

    @Test
    public void aMethodPatchedAsAWholeIsNotPatchedAgainInside() throws ParseException {
        String local = "class Local {\n void run() {\n %s\n }\n }";
        String code = source(working("void outer()", String.format(local, "// " + FAILED + "4")));
        String fallback = source(working("void outer()", String.format(local, "go();")));

        assertEquals(source("    void outer() " + PATCHED + "{\n        "
                + String.format(local, "go();") + "\n    }\n"), patch(code, fallback));
    }

    @Test
    public void anUnparsableFallbackIsReported() {
        String code = source(failed("void broken()"));

        assertThrows(ParseException.class, () -> patch(code, "class {"));
    }

    @Test
    public void aMissingImportSharesTheLineOfTheLastOneOrOfThePackage() throws ParseException {
        String fallback = file("import java.util.Date;\nimport java.util.BitSet;\n", "void a() { new Date(); new BitSet(); }\n");

        assertEquals("package demo; import java.util.BitSet; import java.util.Date;\n",
                header(patch(file("", "void a() { " + STUB + " }\n"), fallback)));
        assertEquals("package demo;\nimport java.util.Date; import java.util.BitSet;\n",
                header(patch(file("import java.util.Date;\n", "void a() { " + STUB + " }\n"), fallback)));
    }

    @Test
    public void anImportIsAddedAtTheStartOfASourceWithoutAHeader() throws ParseException {
        String code = "class Calc {\n void a() { " + STUB + " }\n}\n";
        String fallback = "import java.util.Date;\nclass Calc {\n void a() { new Date(); }\n}\n";

        assertEquals("import java.util.Date; class Calc {\n void a() " + PATCHED + "{ new Date(); }\n}\n",
                patch(code, fallback));
    }

    @Test
    public void aNameImportedForAnotherTypeIsQualified() throws ParseException {
        String code = file("import java.awt.List;\n", "void a() { " + STUB + " }\n");
        String fallback = file("import java.util.List;\n", "void a() { List<String> l = null; x.List(); }\n");

        String result = patch(code, fallback);

        assertEquals("{ java.util.List<String> l = null; x.List(); }", patchedBody(result));
        assertEquals("package demo;\nimport java.awt.List;\n", header(result));
    }

    @Test
    public void aNameWhichTheSourceDeclaresOrUsesForAnotherTypeIsQualified() throws ParseException {
        String fallback = file("import java.util.Date;\n", "void a() { new Date(); }\n");

        String declared = patch(file("", "void a() { " + STUB + " }\n", "class Date {}\n"), fallback);
        // without an import, Date is here a type of the package
        String used = patch(file("", "Date d;\n", "void a() { " + STUB + " }\n"), fallback);

        assertTrue(declared, declared.contains("new java.util.Date();"));
        assertTrue(used, used.contains("new java.util.Date();"));
        assertFalse(used, used.contains("import"));
    }

    @Test
    public void typesOfJavaLangAndOfThePackageAreQualifiedWhenTheSourceImportsTheirNames() throws ParseException {
        String code = file("import other.String;\nimport other.Helper;\n", "void a() { " + STUB + " }\n");
        String fallback = file("", "void a() { String s = Helper.name(); }\n");

        assertEquals("{ java.lang.String s = demo.Helper.name(); }", patchedBody(patch(code, fallback)));
    }

    @Test
    public void typesWhichNeedNoImportGetNone() throws ParseException {
        String code = file("import static java.util.Objects.requireNonNull;\nimport java.io.*;\n", "void a() { " + STUB + " }\n");
        String fallback = file("import static java.util.Objects.hash;\nimport java.util.*;\nimport java.lang.Thread;\nimport demo.Helper;\n",
                "void a() { new Thread(); new Helper(); hash(); }\n");

        String result = patch(code, fallback);

        assertEquals("package demo;\nimport static java.util.Objects.requireNonNull;\nimport java.io.*;\n", header(result));
        assertEquals("{ new Thread(); new Helper(); hash(); }", patchedBody(result));
    }

    @Test
    public void namesWhichAlreadyMeanTheSameAreNotQualified() throws ParseException {
        String code = file("import java.lang.String;\nimport demo.Helper;\n", "void a() { " + STUB + " }\n");
        String fallback = file("", "void a() { String s; Helper.run(); Runnable r = Helper::run; @Deprecated int i; }\n");

        assertEquals("{ String s; Helper.run(); Runnable r = Helper::run; @Deprecated int i; }",
                patchedBody(patch(code, fallback)));
    }

    @Test
    public void aTypeOfTheDefaultPackageCannotBeQualified() throws ParseException {
        String code = "import other.Helper;\nclass Calc {\n void a() { " + STUB + " }\n}\n";
        String fallback = "class Calc {\n void a() { new Helper(); }\n}\n";

        assertEquals("{ new Helper(); }", patchedBody(patch(code, fallback)));
    }

    @Test
    public void aCompactConstructorIsReplacedByAnother() throws ParseException {
        String code = "record Range(int from) {\n Range {\n " + STUB + "\n }\n}\n";
        String fallback = "record Range(int from) {\n Range {\n check(from);\n }\n}\n";

        assertEquals("record Range(int from) {\n Range " + PATCHED + "{\n check(from);\n }\n}\n",
                patch(code, fallback));
    }

    @Test
    public void parametersAreMatchedHoweverTheirTypesAreWritten() throws ParseException {
        String code = source(failed("void a(java.util.Map<String, int[]> map, int[] sizes, int first[][]) throws Exception"));
        String fallback = source(working("void a(Map<String, int[]> map, int sizes[], int[][] first) throws Exception", "run();"));

        assertEquals("{\n        run();\n    }", patchedBody(patch(code, fallback)));
    }

    @Test
    public void aMethodWhoseParametersHaveOtherNamesIsNotReplaced() throws ParseException {
        String code = source(failed("void a(int first, int second)"));

        for (String signature : List.of("void a(int first, int other)", "void a(int second, int first)")) {
            assertEquals(signature, code, patch(code, source(working(signature, "run();"))));
        }
    }

    /** Sources as they come, so that the whole of a result can be given. */
    private static String layOut(String code) throws ParseException {
        return MethodPatcher.patchCode(code, "", MethodPatcher.Fallback.JD_CORE_V0, true, false);
    }

    @Test
    public void linesAreOnlyMovedWithinTheRoomWhichIsThere() throws ParseException {
        // no blank line above: the lines are added where the number asks for them
        assertEquals("class A {\n\nrun();\n}", layOut("class A {\n/* 3 */ run();\n}"));
        // no blank line to remove, at the start or since the last numbered line
        assertEquals("class A {\nrun();\n}", layOut("class A {\n/* 1 */ run();\n}"));
        assertEquals("a();\n\nb();\nc();", layOut("/* 1 */ a();\n\n/* 3 */ b();\n/* 3 */ c();"));
    }

    @Test
    public void anErrorCommentFollowingCodeKeepsItsLine() throws ParseException {
        String signature = "    @Deprecated /* Error */\n    void broken() ";
        String code = source(signature + "{\n        " + MethodPatcher.BYTE_CODE + "\n    }\n");

        assertEquals(source("    @Deprecated \n    void broken() " + PATCHED + "{\n        run();\n    }\n"),
                patch(code, source(working("void broken()", "run();"))));
    }

    @Test
    public void theErrorCommentOfAMethodAlreadyPatchedIsNotRemovedTwice() throws ParseException {
        String code = source("    /* Error */\n" + failed("void first()"), failed("void second()"));
        String fallback = source(working("void first()", "a();"), working("void second()", "b();"));

        assertEquals(source(replaced("void first()", "a();"), replaced("void second()", "b();")), patch(code, fallback));
    }

    @Test
    public void namesWhichTheFallbackDeclaresOrWhichAreNotTypesAreNotQualified() throws ParseException {
        String header = "import a.Local;\nimport a.value;\n";
        String body = "class Local {}\n        int value = 0;\n        use(new Local(), value);";

        String result = patch(file(header, failed("void broken()")), source(working("void broken()", body)));

        assertEquals("{\n        " + body + "\n    }", patchedBody(result));
    }

    @Test
    public void annotationsAndEveryKindOfDeclaredType() throws ParseException {
        String header = "import a.Tag;\nimport a.Kind;\nimport a.Shape;\nimport a.Point;\n";
        String members = "    interface Shape {}\n    enum Kind {}\n    record Point(int x) {}\n";
        String body = String.join("\n        ", "Object record = Kind.class;", "record = null;", "@Tag(1) Shape shape = null;",
                "Point point = null;");

        String result = patch(file("import b.Tag;\n", members, failed("void broken()")),
                file(header, working("void broken()", body)));

        assertTrue(result, patchedBody(result).contains("@a.Tag(1) a.Shape shape"));
    }

    @Test
    public void aCompactConstructorAfterOtherMembers() throws ParseException {
        for (String member : List.of("", "static int count;", "static void run() {}")) {
            String code = "record Range(int low) {\n" + member + "\nRange {\n" + STUB + "\n}\n}\n";
            String fallback = "record Range(int low) {\nRange {\ncheck(low);\n}\n}\n";

            assertTrue(member, patch(code, fallback).contains("Range " + PATCHED + "{\ncheck(low);\n}"));
        }
    }

    @Test
    public void aBlankLineIsAddedBetweenTwoNumberedLines() throws ParseException {
        assertEquals("a();\n\nb();", layOut("/* 1 */ a();\n/* 3 */ b();"));
    }

    @Test
    public void theErrorCommentOfAnUnpatchedMethodStaysWithIt() throws ParseException {
        String lost = "    /* Error */\n" + failed("void lost()");
        String code = source(lost, failed("void broken()"));

        assertEquals(source(lost, replaced("void broken()", "run();")),
                patch(code, source(working("void broken()", "run();"))));
    }

    @Test
    public void aCompactConstructorIsNotReplacedByTheExplicitForm() throws ParseException {
        String code = "record Range(int low) {\nRange {\n" + STUB + "\n}\n}\n";
        String fallback = "record Range(int low) {\nRange(int value) {\ncheck(value);\n}\n}\n";

        assertEquals(code, patch(code, fallback));
    }

    @Test
    public void aParameterWhichBearsTheNameOfAnImportedType() throws ParseException {
        String body = "Object copy = (Date) Date;\n        return Date;";
        String code = file("import java.sql.Date;\n", failed("Object broken(Object Date)"));

        // the cast and the parameter cannot both be written with the same name
        assertEquals(code, patch(code, file("import java.util.Date;\n", working("Object broken(Object Date)", body))));
        // nothing is to be qualified when both sources import the same type
        String result = patch(code, file("import java.sql.Date;\n", working("Object broken(Object Date)", body)));
        assertEquals("{\n        " + body + "\n    }", patchedBody(result));
    }

    @Test
    public void aNestedMethodIsNotPatchedWhenItsEnclosingMethodNamesItsParametersOtherwise() throws ParseException {
        String local = "class Local {\n int run() {\n %s\n }\n }";
        String code = source(working("void outer(int value)", String.format(local, "// " + FAILED + "4")));
        String fallback = source(working("void outer(int other)", String.format(local, "return other;")));

        assertEquals(code, patch(code, fallback));
    }

    @Test
    public void overloadsWithTheSameSimpleTypeNamesAreLeftAsTheyAre() throws ParseException {
        String code = source(failed("int m(java.util.Date date)"), failed("int m(java.sql.Date date)"));
        String fallback = source(working("int m(java.sql.Date date)", "return 2;"),
                working("int m(java.util.Date date)", "return 1;"));

        assertEquals(code, patch(code, fallback));
    }

    @Test
    public void aMethodNestedInAnAmbiguousOverloadIsLeftAsItIs() throws ParseException {
        String local = "class Local {\n void run() {\n %s\n }\n }";
        String code = source(working("void m(java.util.Date date)", String.format(local, "// " + FAILED + "4")),
                working("void m(java.sql.Date date)", "a();"));
        String fallback = source(working("void m(java.util.Date date)", String.format(local, "go();")),
                working("void m(java.sql.Date date)", "a();"));

        assertEquals(code, patch(code, fallback));
    }
}
