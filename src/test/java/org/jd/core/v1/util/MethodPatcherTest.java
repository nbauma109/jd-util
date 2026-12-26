/*
 * Copyright (c) 2026 GPLv3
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MethodPatcherTest {

    private static final String FAILED = MethodPatcher.DECOMPILATION_FAILED_AT_LINE;

    private static String source(String... members) {
        return "package demo;\n\npublic class Calc {\n" + String.join("", members) + "}\n";
    }

    private static String working(String signature, String body) {
        return "    " + signature + " {\n        " + body + "\n    }\n";
    }

    private static String failed(String signature) {
        return "    " + signature + " {\n        // " + FAILED + "12\n        throw new IllegalStateException();\n    }\n";
    }

    /** A failed method of three lines and a body, once patched: one line is added to keep the line count. */
    private static String patched(String signature, String body) {
        return "    " + signature + " " + MethodPatcher.PATCH_COMMENT + "{\n        " + body + "\n    }\n\n";
    }

    @Test
    public void theFailedBodyIsReplacedAndPaddedToKeepTheNumberOfLines() throws ParseException {
        String code = source(working("public int ok()", "return 1;"), failed("public int broken(int a)"));
        String fallback = source(working("public int ok()", "return 99;"), working("public int broken(int a)", "return a * 2;"));

        assertEquals(source(working("public int ok()", "return 1;"), patched("public int broken(int a)", "return a * 2;")),
                MethodPatcher.patchCode(code, fallback));
    }

    @Test
    public void thePaddingUsesTheLineSeparatorOfTheSource() throws ParseException {
        String code = source(failed("void broken()")).replace("\n", "\r\n");
        String fallback = source(working("void broken()", "run();")).replace("\n", "\r\n");

        assertEquals(source(patched("void broken()", "run();")).replace("\n", "\r\n"), MethodPatcher.patchCode(code, fallback));
    }

    @Test
    public void aLongerReplacementIsNotPadded() throws ParseException {
        String code = source("    void broken() {\n        // " + FAILED + "3\n    }\n");
        String fallback = source(working("void broken()", "a();\n        b();"));

        assertEquals(source("    void broken() " + MethodPatcher.PATCH_COMMENT + "{\n        a();\n        b();\n    }\n"),
                MethodPatcher.patchCode(code, fallback));
    }

    @Test
    public void overloadsAreMatchedByTheirParameterTypesHoweverTheyAreWritten() throws ParseException {
        String code = source(failed("void broken(int a)"), failed("void broken(java.lang.String s)"));
        String fallback = source(working("void broken(String s)", "s();"), working("void broken(int a)", "i();"));

        assertEquals(source(patched("void broken(int a)", "i();"), patched("void broken(java.lang.String s)", "s();")),
                MethodPatcher.patchCode(code, fallback));
    }

    @Test
    public void aSourceWithoutAFailedMethodIsReturnedWithoutReadingTheFallback() throws ParseException {
        String code = source(working("int ok()", "return 1;"));

        assertEquals(code, MethodPatcher.patchCode(code, "not Java"));
    }

    @Test
    public void aFailedMethodWithNoCounterpartStaysAsItIs() throws ParseException {
        String code = source(failed("void onlyHere()"));

        assertEquals(code, MethodPatcher.patchCode(code, source(working("void other()", "run();"))));
    }

    @Test
    public void anonymousClassesAreNotMatchedByTheirIndex() throws ParseException {
        String field = "    Object f = new Object() {\n void run() %s{\n %s\n }\n };\n";
        String local = "new Object() {\n void run() {\n a();\n }\n };";
        // the method could not be decompiled, so the anonymous class which it declares is missing
        String code = source(failed("void a()"), String.format(field, "", "// " + FAILED + "7"));
        String fallback = source(working("void a()", local), String.format(field, "", "b();"));

        String result = MethodPatcher.patchCode(code, fallback);

        assertEquals(source("    void a() " + MethodPatcher.PATCH_COMMENT + "{\n        " + local + "\n    }\n",
                String.format(field, MethodPatcher.PATCH_COMMENT, "b();")), result);
    }

    @Test
    public void aMethodPatchedAsAWholeIsNotPatchedAgainInside() throws ParseException {
        String local = "class Local {\n void run() {\n %s\n }\n }";
        String code = source(working("void outer()", String.format(local, "// " + FAILED + "4")));
        String fallback = source(working("void outer()", String.format(local, "go();")));

        assertEquals(source("    void outer() " + MethodPatcher.PATCH_COMMENT + "{\n        "
                + String.format(local, "go();") + "\n    }\n"), MethodPatcher.patchCode(code, fallback));
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = MethodPatcherTest.class.getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * The outputs for {@code TernaryOperator} of the JD-Core test corpus, compiled by JDK 1.3.1: the one of JD-Core at commit
     * c2f5490e, the first to write failed methods as {@code assert false} statements, which gives up on two methods, and the
     * one of JD-Core V0 at commit 490df4d6. They are inputs only: how well each decompiler did is not what is tested.
     */
    @Test
    public void realOutputsOfJdCoreArePatched() throws IOException, ParseException {
        String result = MethodPatcher.patchCode(resource("TernaryOperator.jdcore-v1.txt"),
                resource("TernaryOperator.jdcore-v0.txt"));

        assertEquals(resource("TernaryOperator.patched.txt"), result);
    }

    private static String file(String header, String... members) {
        return "package demo;\n" + header + "class Calc {\n" + String.join("", members) + "}\n";
    }

    private static final String STUB = "assert false : \"" + FAILED + "1\";";

    /** The body of the only method of {@code result}, without the patch comment. */
    private static String patchedBody(String result) {
        return result.substring(result.indexOf(MethodPatcher.PATCH_COMMENT) + MethodPatcher.PATCH_COMMENT.length(),
                result.lastIndexOf("\n}"));
    }

    private static String header(String result) {
        return result.substring(0, result.indexOf("class Calc"));
    }

    @Test
    public void aMissingImportSharesTheLineOfTheLastOneOrOfThePackage() throws ParseException {
        String fallback = file("import java.util.Date;\nimport java.util.BitSet;\n", "void a() { new Date(); new BitSet(); }\n");

        assertEquals("package demo; import java.util.BitSet; import java.util.Date;\n",
                header(MethodPatcher.patchCode(file("", "void a() { " + STUB + " }\n"), fallback)));
        assertEquals("package demo;\nimport java.util.Date; import java.util.BitSet;\n",
                header(MethodPatcher.patchCode(file("import java.util.Date;\n", "void a() { " + STUB + " }\n"), fallback)));
    }

    @Test
    public void anImportIsAddedAtTheStartOfASourceWithoutAHeader() throws ParseException {
        String code = "class Calc {\n void a() { " + STUB + " }\n}\n";
        String fallback = "import java.util.Date;\nclass Calc {\n void a() { new Date(); }\n}\n";

        assertEquals("import java.util.Date; class Calc {\n void a() " + MethodPatcher.PATCH_COMMENT + "{ new Date(); }\n}\n",
                MethodPatcher.patchCode(code, fallback));
    }

    @Test
    public void aNameImportedForAnotherTypeIsQualified() throws ParseException {
        String code = file("import java.awt.List;\n", "void a() { " + STUB + " }\n");
        String fallback = file("import java.util.List;\n", "void a() { List<String> l = null; x.List(); }\n");

        String result = MethodPatcher.patchCode(code, fallback);

        assertEquals("{ java.util.List<String> l = null; x.List(); }", patchedBody(result));
        assertEquals("package demo;\nimport java.awt.List;\n", header(result));
    }

    @Test
    public void aNameWhichTheSourceDeclaresOrUsesForAnotherTypeIsQualified() throws ParseException {
        String fallback = file("import java.util.Date;\n", "void a() { new Date(); }\n");

        String declared = MethodPatcher.patchCode(file("", "void a() { " + STUB + " }\n", "class Date {}\n"), fallback);
        // without an import, Date is here a type of the package
        String used = MethodPatcher.patchCode(file("", "Date d;\n", "void a() { " + STUB + " }\n"), fallback);

        assertTrue(declared, declared.contains("new java.util.Date();"));
        assertTrue(used, used.contains("new java.util.Date();"));
        assertFalse(used, used.contains("import"));
    }

    @Test
    public void typesOfJavaLangAndOfThePackageAreQualifiedWhenTheSourceImportsTheirNames() throws ParseException {
        String code = file("import other.String;\nimport other.Helper;\n", "void a() { " + STUB + " }\n");
        String fallback = file("", "void a() { String s = Helper.name(); }\n");

        assertEquals("{ java.lang.String s = demo.Helper.name(); }", patchedBody(MethodPatcher.patchCode(code, fallback)));
    }

    @Test
    public void typesWhichNeedNoImportGetNone() throws ParseException {
        String code = file("import static java.util.Objects.requireNonNull;\nimport java.io.*;\n", "void a() { " + STUB + " }\n");
        String fallback = file("import static java.util.Objects.hash;\nimport java.util.*;\nimport java.lang.Thread;\nimport demo.Helper;\n",
                "void a() { new Thread(); new Helper(); hash(); }\n");

        String result = MethodPatcher.patchCode(code, fallback);

        assertEquals("package demo;\nimport static java.util.Objects.requireNonNull;\nimport java.io.*;\n", header(result));
        assertEquals("{ new Thread(); new Helper(); hash(); }", patchedBody(result));
    }

    @Test
    public void namesWhichAlreadyMeanTheSameAreNotQualified() throws ParseException {
        String code = file("import java.lang.String;\nimport demo.Helper;\n", "void a() { " + STUB + " }\n");
        String fallback = file("", "void a() { String s; Helper.run(); Runnable r = Helper::run; @Deprecated int i; }\n");

        assertEquals("{ String s; Helper.run(); Runnable r = Helper::run; @Deprecated int i; }",
                patchedBody(MethodPatcher.patchCode(code, fallback)));
    }

    @Test
    public void aTypeOfTheDefaultPackageCannotBeQualified() throws ParseException {
        String code = "import other.Helper;\nclass Calc {\n void a() { " + STUB + " }\n}\n";
        String fallback = "class Calc {\n void a() { new Helper(); }\n}\n";

        assertEquals("{ new Helper(); }", patchedBody(MethodPatcher.patchCode(code, fallback)));
    }

    @Test
    public void aCompactConstructorHasNoParametersToRename() throws ParseException {
        String code = "record Range(int from) {\n Range {\n " + STUB + "\n }\n}\n";
        String fallback = "record Range(int from) {\n Range {\n check(from);\n }\n}\n";

        assertEquals("record Range(int from) {\n Range " + MethodPatcher.PATCH_COMMENT + "{\n check(from);\n }\n}\n",
                MethodPatcher.patchCode(code, fallback));
    }

    @Test
    public void parametersTakeTheNamesOfTheSource() throws ParseException {
        String code = file("", "void a(java.util.Map<String, int[]> second, int first) throws Exception { " + STUB + " }\n");
        String fallback = file("import java.util.Map;\n",
                "void a(Map<String, int[]> first, int second) throws Exception { first.put(\"first\", new int[] { second + this.second }); }\n");

        assertEquals("{ second.put(\"first\", new int[] { first + this.second }); }",
                patchedBody(MethodPatcher.patchCode(code, fallback)));
    }

    @Test
    public void anUnparsableFallbackIsReported() {
        String code = source(failed("void broken()"));

        assertThrows(ParseException.class, () -> MethodPatcher.patchCode(code, "class {"));
    }
}
