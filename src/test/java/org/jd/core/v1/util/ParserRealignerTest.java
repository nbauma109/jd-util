/*
 * Copyright (c) 2025 Nicolas Baumann (@nbauma109)
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.util;

import org.apache.commons.io.IOUtils;
import org.jd.core.v1.loader.ClassPathLoader;
import org.jd.core.v1.model.javasyntax.declaration.InterfaceDeclaration;
import org.jd.core.v1.model.javasyntax.expression.BinaryOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.IntegerConstantExpression;
import org.jd.core.v1.model.javasyntax.reference.AnnotationReference;
import org.jd.core.v1.model.javasyntax.reference.AnnotationReferences;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.parser.JavaParseResult;
import org.jd.core.v1.parser.JdJavaSourceParser;
import org.jd.core.v1.parser.ParseException;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.bcel.Const.ACC_SYNTHETIC;
import static org.junit.Assert.*;

public class ParserRealignerTest implements DefaultTest {

    @Rule
    public final TemporaryFolder classes = new TemporaryFolder();

    @Test
    public void testGrammarDeclarationPrefixes() throws ParseException {
        JavaParseResult result = JdJavaSourceParser.parse(
                """
                    @Deprecated package example; class Sample { void run() { \
                    @Deprecated final class Local {} \
                    record LocalRecord(int value) {} \
                    int record = 1; record++; } }""");
        assertEquals("example", result.packageName());
        assertEquals("example/Sample", result.getInternalTypeName());
    }

    @Test
    public void testGrammarAnnotatedPackageWithArrayValues() throws ParseException {
        for (String values : new String[] {"{}", "{1}", "{1, 2}", "{1, 2,}"}) {
            JavaParseResult result = JdJavaSourceParser.parse(
                    "@A(" + values + ") package example; class Sample {}");
            assertEquals("example", result.packageName());
            assertEquals("example/Sample", result.getInternalTypeName());
        }
    }

    @Test
    public void testGrammarAnnotatedLocalTypeWithArrayValues() throws ParseException {
        for (String values : new String[] {"{}", "{1}", "{1, 2}", "{1, 2,}"}) {
            String source = "class Sample { void run() { @A(" + values + ") class Local {} } }";
            JdJavaSourceParser.parse(source);
            String actual = new ParserRealigner().realign(source);
            assertTrue(actual, actual.contains("class Local"));
            JdJavaSourceParser.parse(actual);
        }
    }

    @Test
    public void testGrammarResourceSeparators() throws ParseException {
        assertEquals("Sample", JdJavaSourceParser.parse("""
            class Sample { void run(AutoCloseable first, AutoCloseable second) \
            throws Exception { try (first) {} try (first;) {} \
            try (first; second) {} try (first; second;) {} } }""").getInternalTypeName());
    }

    @Test(expected = ParseException.class)
    public void testGrammarRejectsRepeatedResourceSeparator() throws ParseException {
        JdJavaSourceParser.parse("class Sample { void run(AutoCloseable first) "
                + "throws Exception { try (first;;) {} } }");
    }

    @Test
    public void testNestedGenericClosersAndShiftOperatorsRoundTrip() throws ParseException {
        String source = """
                class Sample {
                    <T extends Comparable<java.util.List<T>>> void declarations() {
                        java.util.Map<String, java.util.List<java.util.List<Integer>>> nested = null;
                        java.util.List<java.util.List<Integer> /* closing angle */ > spaced = null;
                    }
                    int signed(int value) { return value >> 1; }
                    int unsigned(int value) { return value >>> 1; }
                    int left(int value) { return value << 1; }
                    int assignments(int value) {
                        value >>= 1;
                        value >>>= 1;
                        value <<= 1;
                        return value;
                    }
                    boolean relational(int value) {
                        return value > 1 && value >= 1 && value < 10 && value <= 10;
                    }
                }
                """;

        String actual = new ParserRealigner().realign(source);

        assertTrue(actual, actual.contains("return value >> 1"));
        assertTrue(actual, actual.contains("return value >>> 1"));
        assertTrue(actual, actual.contains("return value << 1"));
        assertTrue(actual, actual.contains("value >>= 1"));
        assertTrue(actual, actual.contains("value >>>= 1"));
        assertTrue(actual, actual.contains("value <<= 1"));
        assertTrue(actual, actual.contains("value > 1"));
        assertTrue(actual, actual.contains("value >= 1"));
        assertTrue(actual, actual.contains("value < 10"));
        assertTrue(actual, actual.contains("value <= 10"));
        JdJavaSourceParser.parse(actual);
    }

    @Test
    public void testNestedGenericDeclarationAndExpressionPrefixes() throws ParseException {
        assertEquals("Sample", JdJavaSourceParser.parse("""
                class Sample {
                    static class Resource<T> implements AutoCloseable {
                        public void close() {}
                    }
                    void run(Object value, Iterable<java.util.List<java.util.List<String>>> values)
                            throws Exception {
                        java.util.List<java.util.List<String>> local = null;
                        for (java.util.List<java.util.List<String>> item : values) {}
                        for (java.util.List<java.util.List<String>> item = local; item != null; item = null) {}
                        try (Resource<java.util.List<java.util.List<String>>> resource = null;) {}
                        Object cast = (java.util.List<java.util.List<String>>) value;
                        use((java.util.List<java.util.List<String>> item) -> item);
                        use((java.util.List<java.util.List<String>> first, int second) -> first);
                        use((first, second) -> first);
                        use(() -> value);
                        use(java.util.ArrayList<java.util.List<String>>::new);
                        int result = (1 + 2) * 3;
                        int primitiveCast = (int) -result;
                        int difference = (result) - 1;
                        int sum = (result) + 1;
                        int[][][] array = new int[1][2][];
                    }
                }
                """).getInternalTypeName());
    }

    @Test
    public void testNestedRecordPatternsAndContextualGuard() throws ParseException {
        assertEquals("Sample", JdJavaSourceParser.parse("""
                class Sample {
                    record Box<T>(T value) {}
                    record Point(int x, int y) {}
                    record Wrapper(Point point) {}
                    int describe(Object value) {
                        int when = 1;
                        switch (value) {
                            case Wrapper(Point(int x, int y)) when x > y -> when = x;
                            default -> when = 0;
                        }
                        return switch (value) {
                            case Box<java.util.List<String>>(java.util.List<String> items)
                                when items.size() > 0 -> items.size();
                            case Wrapper(Point(int x, int y)) when x > y -> x;
                            default -> when;
                        };
                    }
                    int describe(int value) {
                        return switch (value) {
                            case (int) 1 -> 1;
                            default -> 0;
                        };
                    }
                }
                """).getInternalTypeName());
    }

    @Test
    public void testRejectSeparatedRightShiftOperators() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse(
                "class Sample { int shift(int value) { return value > > 1; } }"));
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse(
                "class Sample { int shift(int value) { return value > /* gap */ > 1; } }"));
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse(
                "class Sample { int shift(int value) { return value >> > 1; } }"));
    }

    @Test
    public void testUnicodeEscapedRightAnglesRoundTrip() throws ParseException {
        String closingAngle = "\\u003e";
        String source = "class Sample { java.util.List<java.util.List<String" + closingAngle + closingAngle
                + " nested; int shift(int value) { return value " + closingAngle + closingAngle + " 1; } }";

        String actual = new ParserRealigner().realign(source);

        assertTrue(actual, actual.contains("return value >> 1"));
        JdJavaSourceParser.parse(actual);
    }

    @Test
    public void testRealignCompact() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestCompact_input.txt", "/txt/TestCompact_output.txt");
    }

    @Test
    public void testRealignMediumCompact() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestMediumCompact_input.txt", "/txt/TestMediumCompact_output.txt");
    }

    @Test
    public void testRealignMediumExpanded() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestMediumExpanded_input.txt", "/txt/TestMediumExpanded_output.txt");
    }

    @Test
    public void testRealignFullyExpanded() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestFullyExpanded_input.txt", "/txt/TestFullyExpanded_output.txt");
    }

    @Test
    public void testRealignUltraCompact() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestUltraCompact_input.txt", "/txt/TestUltraCompact_output.txt");
    }

    @Test
    public void testRealignUltraCompactMini() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestUltraCompactMini_input.txt", "/txt/TestUltraCompactMini_output.txt");
    }

    @Test
    public void testRealignCompactFor() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestCompactFor_input.txt", "/txt/TestCompactFor_output.txt");
    }

    @Test
    public void testRealignCompactIfElse() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TestCompactIfElse_input.txt", "/txt/TestCompactIfElse_output.txt");
    }

    @Test
    public void testParseAllJavaSyntaxes() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/AllJavaSyntaxes_input.txt", "/txt/AllJavaSyntaxes_output.txt");
    }

    @Test
    public void testParseUnusualComment() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/UnusualComment_input.txt", "/txt/UnusualComment_output.txt");
    }

    @Test
    public void testParseTryCatchFinally370() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TryCatchFinally370_input.txt", "/txt/TryCatchFinally370_output.txt");
    }

    @Test
    public void testParseModule() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/Module_input.txt", "/txt/Module_output.txt");
    }

    @Test
    public void testParseOuter() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/Outer_input.txt", "/txt/Outer_output.txt");
    }

    @Test
    public void testParseOpenModule() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/OpenModule_input.txt", "/txt/OpenModule_output.txt");
    }

    @Test
    public void testParsePackageInfo() throws Exception {
        assertNotNull(JdJavaSourceParser.parse("package a.b;"));
        assertNotNull(JdJavaSourceParser.parse("""
                @Deprecated
                package a.b;

                import java.util.List;
                """));
        assertNotNull(JdJavaSourceParser.parse("""
                @ParametersAreNonnullByDefault
                @ReturnValuesAreNonnullByDefault
                package a.b;
                """));
        assertNotNull(JdJavaSourceParser.parse("""
                @com.acme.annotations.Version(major = 1, minor = 2)
                package com.acme.foo.bar;
                """));
    }

    @Test
    public void testFormatAnnotatedPackageInfo() throws ParseException {
        AnnotationReferences<AnnotationReference> packageAnnotations = new AnnotationReferences<>(1);
        packageAnnotations.add(
                new AnnotationReference(new ObjectType("java/lang/Deprecated", "java.lang.Deprecated", "Deprecated"))
        );

        InterfaceDeclaration packageInfo = new InterfaceDeclaration(
                packageAnnotations,
                ACC_SYNTHETIC,
                "a/b/package-info",
                "package-info",
                null,
                null,
                null
        );

        String realigned = new ParserRealigner().format(new JavaParseResult("a.b", Collections.emptyList(), packageInfo));

        int annotationIndex = realigned.indexOf("@Deprecated");
        if (annotationIndex < 0) {
            annotationIndex = realigned.indexOf("@java.lang.Deprecated");
        }

        int packageIndex = realigned.indexOf("package a.b;");

        assertTrue("Expected package annotation in output, got:\n" + realigned, annotationIndex >= 0);
        assertTrue("Expected package declaration in output, got:\n" + realigned, packageIndex >= 0);
        assertTrue("Package annotation should precede package declaration, got:\n" + realigned, annotationIndex < packageIndex);
        assertFalse("Synthetic package-info type should not be emitted, got:\n" + realigned,
                realigned.contains("interface package-info"));
        assertNotNull(JdJavaSourceParser.parse(realigned));
    }

    @Test
    public void testParseMultiTopLevelTypes() throws Exception {
        testParseRealign("/txt/MultiTopLevelTypes_input.txt", "/txt/MultiTopLevelTypes_output.txt");
    }

    @Test
    public void testParseTopLevelSemicolon() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TopLevelSemicolon_input.txt", "/txt/TopLevelSemicolon_output.txt");
    }

    @Test
    public void testParseMethodReferenceExpression() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/MethodReferenceExpression_input.txt", "/txt/MethodReferenceExpression_output.txt");
    }

    @Test
    public void testParseAnnotatedModifiers() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/AnnotatedModifiers_input.txt", "/txt/AnnotatedModifiers_output.txt");
    }

    @Test
    public void testParseEnumAnnotatedConstants() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/EnumAnnotatedConstants_input.txt", "/txt/EnumAnnotatedConstants_output.txt");
    }

    @Test
    public void testParseEnumKeywordConstants() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/EnumKeywordConstants_input.txt", "/txt/EnumKeywordConstants_output.txt");
    }

    @Test
    public void testParseFloatDoubleZeroLiteral() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/FloatDoubleZeroLiteral_input.txt", "/txt/FloatDoubleZeroLiteral_output.txt");
    }

    @Test
    public void testParseIntHexOverflow() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/IntHexOverflow_input.txt", "/txt/IntHexOverflow_output.txt");
    }

    @Test
    public void testParseRecordIdentifierCall() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/RecordIdentifierCall_input.txt", "/txt/RecordIdentifierCall_output.txt");
    }

    @Test
    public void testParseForInitWildcard() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/ForInitWildcard_input.txt", "/txt/ForInitWildcard_output.txt");
    }

    @Test
    public void testParseAnonymousClassArgumentComma() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/AnonymousClassArgumentComma_input.txt", "/txt/AnonymousClassArgumentComma_output.txt");
    }

    @Test
    public void testParseParenthesesExpressionInArgs() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/ParenthesesExpressionInArgs_input.txt", "/txt/ParenthesesExpressionInArgs_output.txt");
    }

    @Test
    public void testParseElseEmptyStatement() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/ElseEmptyStatement_input.txt", "/txt/ElseEmptyStatement_output.txt");
    }

    @Test
    public void testParseTryCatchEmptyBlock() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TryCatchEmptyBlock_input.txt", "/txt/TryCatchEmptyBlock_output.txt");
    }

    @Test
    public void testParseLargeNumericCommentIgnored() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/LargeNumericCommentIgnored_input.txt", "/txt/LargeNumericCommentIgnored_output.txt");
    }

    @Test
    public void testParseSwitchExpressionLabels() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/SwitchExpressionLabels_input.txt", "/txt/SwitchExpressionLabels_output.txt");
    }

    @Test
    public void testParseRecordInstanceOfPatternMatching() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/RecordInstanceOfPatternMatching_input.txt", "/txt/RecordInstanceOfPatternMatching_output.txt");
    }

    @Test
    public void testParseSealedSwitch() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/SealedSwitch_input.txt", "/txt/SealedSwitch_output.txt");
    }

    @Test
    public void testParseSwitchPatternMatching() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/SwitchPatternMatching_input.txt", "/txt/SwitchPatternMatching_output.txt");
    }

    @Test
    public void testParseSwitchPatternMatchingWhen() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/SwitchPatternMatchingWhen_input.txt", "/txt/SwitchPatternMatchingWhen_output.txt");
    }

    @Test
    public void testParseRecordSwitchPatternMatching() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/RecordSwitchPatternMatching_input.txt", "/txt/RecordSwitchPatternMatching_output.txt");
    }

    @Test
    public void testParseSwitchPatternMatchingMultiLabelsWhen() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/SwitchPatternMatchingMultiLabelsWhen_input.txt", "/txt/SwitchPatternMatchingMultiLabelsWhen_output.txt");
    }

    @Test
    public void testParseSwitchExpressionLabelsWhen() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/SwitchExpressionLabelsWhen_input.txt", "/txt/SwitchExpressionLabelsWhen_output.txt");
    }

    @Test
    public void testRejectVoidFieldType() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void f;
                }
                """));
    }

    @Test
    public void testRejectVoidLocalVariableType() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void m() {
                    void x;
                  }
                }
                """));
    }

    @Test
    public void testRejectVoidArrayFieldType() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void[] f;
                }
                """));
    }

    @Test
    public void testRejectVoidArrayLocalVariableType() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void m() {
                    void[] x;
                  }
                }
                """));
    }

    @Test
    public void testRejectVoidParameterType() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void m(void p) {}
                }
                """));
    }

    @Test
    public void testRejectVoidArrayParameterType() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void m(void[] p) {}
                }
                """));
    }

    @Test
    public void testRejectNonFinalLocalVariableModifier() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void m() {
                    volatile int x;
                  }
                }
                """));
    }

    @Test
    public void testRejectNonFinalParameterModifier() {
        assertThrows(ParseException.class, () -> JdJavaSourceParser.parse("""
                class T {
                  void m(volatile int p) {}
                }
                """));
    }

    @Test
    public void testParseLineCommentEof() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/LineCommentEof_input.txt", "/txt/LineCommentEof_output.txt");
    }

    @Test
    public void testParseTryStatementEmptyBlocks() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TryStatementEmptyBlocks_input.txt", "/txt/TryStatementEmptyBlocks_output.txt");
    }

    @Test
    public void testParseTryResourcesAutoCloseable() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TryResourcesAutoCloseable_input.txt", "/txt/TryResourcesAutoCloseable_output.txt");
    }

    @Test
    public void testParseTryResourcesGeneric() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/TryResourcesGeneric_input.txt", "/txt/TryResourcesGeneric_output.txt");
    }

    @Test
    public void testMissingLineNumbers() throws IOException, URISyntaxException, ParseException {
        testParseRealign("/txt/MissingLineNumbers_input.txt", "/txt/MissingLineNumbers_output.txt");
    }

    @Test
    public void testMemberWithLinesOnlyInAnAnonymousClassKeepsItsPlace() throws ParseException {
        String source = String.join("\n",
                "/*     */ package test;",
                "/*     */ public class T {",
                "/*     */   void first() {",
                "/*     */     new Thread(new Runnable() { public void run() {",
                "/*   5 */       System.gc();",
                "/*     */     }}).start();",
                "/*     */   }",
                "/*     */   void second() {",
                "/*   9 */     System.gc();",
                "/*     */   }",
                "/*     */ }",
                "");

        String actual = new ParserRealigner().realign(source);

        assertTrue(actual, actual.indexOf("first()") < actual.indexOf("second()"));
    }

    @Test
    public void testEnumWithoutConstantsKeepsTheLineOfItsFirstField() throws ParseException {
        String source = String.join("\n",
                "/*     */ package test;",
                "/*     */ enum E {",
                "/*     */   ;",
                "/*     */   static final int A = 1;",
                "/*   5 */   static final int B = System.getProperty(\"b\").length();",
                "/*     */ }",
                "");

        String actual = new ParserRealigner().realign(source);
        String[] lines = actual.split("\\R");
        int index = 0;

        while (!lines[index].contains("B =")) {
            index++;
        }

        // The ';' which ends the empty list of constants has its own line, which the layout knows about
        assertTrue(actual, lines[index].matches("/\\*\\s*5 \\*/.*"));
        assertEquals(actual, 5, index + 1);
    }

    @Test
    public void testLambdasWithTheTypesOfTheirParametersAndReferencesWithTypeArgumentsRoundTrip() throws ParseException {
        String source = String.join("\n",
                "/*     */ package test;",
                "/*     */ public class T {",
                "/*     */   void first() {",
                "/*   4 */     use((java.util.List a, String b) -> 1, (java.util.List a) -> 2, Builder<K, V>::new, Builder::<K, V>create, this::<K>log, super::<K>log, factory()::<K>log);",
                "/*     */   }",
                "/*     */ }",
                "");

        String actual = new ParserRealigner().realign(source);

        assertTrue(actual, actual.contains("(java.util.List a, String b) -> 1"));
        assertTrue(actual, actual.contains("(java.util.List a) -> 2"));
        assertTrue(actual, actual.contains("Builder::<K, V>create"));
        assertTrue(actual, actual.contains("this::<K>log"));
        assertTrue(actual, actual.contains("super::<K>log"));
        assertTrue(actual, actual.contains("factory()::<K>log"));
        JdJavaSourceParser.parse(actual);
    }

    @Test
    public void testFieldsWithoutLineNumbersStayAheadOfTheInitializersWhichReadThem() throws Exception {
        String source = String.join("\n",
                "class A {",
                "  static final Object FIRST = new Object();",
                "  static final Object SECOND;",
                "  static {",
                "    /* 5 */ System.out.println(FIRST);",
                "    /* 12 */ SECOND = new Object();",
                "  }",
                "  final Object fourth = new Object();",
                "  Object fifth;",
                "  {",
                "    /* 20 */ System.out.println(fourth);",
                "    /* 21 */ fifth = fourth;",
                "  }",
                "  static final Object SIXTH = new Object();",
                "  Object third = /* 30 */ new Object();",
                "}",
                "");

        String actual = new ParserRealigner().realign(source);

        assertCompiles(actual);
        String[] lines = actual.split("\\R");
        for (int number : new int[] {5, 12, 20, 21, 30}) {
            assertTrue(actual, lines[number - 1].matches("/\\*\\s*" + number + " \\*/.*"));
        }
    }

    @Test
    public void testLayoutDoesNotMoveFieldsAcrossTheInitializersWhichReadThem() throws Exception {
        for (String modifier : new String[] {"static ", ""}) {
            StringBuilder source = new StringBuilder("class A {\n");
            for (int i = 0; i < 6; i++) {
                source.append(modifier).append("final Object F").append(i).append(" = new Object();\n");
            }
            source.append(modifier).append("{\n/* 4 */ System.out.println(F0);\n/* 5 */ System.out.println(F5);\n}\n}\n");

            String actual = new ParserRealigner().realign(source.toString());

            assertCompiles(actual);
            String[] lines = actual.split("\\R");
            assertTrue(actual, lines[3].contains("System.out.println(F0)"));
            assertTrue(actual, lines[4].contains("System.out.println(F5)"));
        }
    }

    @Test
    public void testEnumConstantsStayFirstWhenFieldsArePinned() throws Exception {
        String source = String.join("\n",
                "enum A {",
                "  X(1), Y(2), Z(3);",
                "  static final Object F = new Object();",
                "  static final Object G = new Object();",
                "  private final int value;",
                "  static {",
                "    /* 4 */ System.out.println(F);",
                "    /* 5 */ System.out.println(G);",
                "  }",
                "  A(int value) {",
                "    /* 9 */ this.value = value;",
                "  }",
                "}",
                "");

        assertCompiles(new ParserRealigner().realign(source));
    }

    @Test
    public void testEnumConstantsStayAheadOfAnInitializerWithoutStaticFields() throws Exception {
        String source = String.join("\n",
                "enum A {",
                "  X, Y, Z;",
                "  static {",
                "    /* 2 */ System.out.println(1);",
                "    /* 3 */ System.out.println(2);",
                "  }",
                "}",
                "");

        assertCompiles(new ParserRealigner().realign(source));
    }

    @Test
    public void testImportsKeptWhenLinesAreShort() throws Exception {
        String source = """
            import java.util.ArrayList; import java.util.List; import java.util.concurrent.Callable; \
            class A { static final List<String> NAMES; static final Callable<String> TASK; \
            static { /* 5 */ NAMES = new ArrayList<String>(); TASK = null; } }""";

        String actual = new ParserRealigner().realign(source);

        assertTrue(actual, actual.contains("import java.util.ArrayList;"));
        assertTrue(actual, actual.contains("import java.util.List;"));
        assertTrue(actual, actual.contains("import java.util.concurrent.Callable;"));
        assertCompiles(actual);
    }

    @Test
    public void testRealignDeepStringConcatenation() throws ParseException {
        // Larger than CollationData_zh_TW in OpenJDK, without depending on the installed JDK.
        String expression = "\"start\"" + " + \"x\"".repeat(4096) + " + \"end\"";
        String source = "class A { String value() { return " + expression + "; } }";

        String actual = new ParserRealigner().realign(source);
        JdJavaSourceParser.parse(actual);
        // Possessive quantifiers prevent backtracking over the line-number margin.
        String normalized = actual.replaceAll("/\\*\\s*+\\d*+\\s*+\\*/", "").replaceAll("\\s++", " ");
        assertTrue("The entire concatenation must survive realignment", normalized.contains("return " + expression + ";"));
    }

    @Test
    public void testMaxLineNumberVisitorSubclassKeepsRecursiveDispatch() {
        List<String> visited = new ArrayList<>();
        ParserRealigner.MaxLineNumberVisitor visitor = new ParserRealigner.MaxLineNumberVisitor(new ClassPathLoader(), "A") {
            @Override
            public void visit(BinaryOperatorExpression expression) {
                visited.add("before " + expression.getOperator());
                super.visit(expression);
                visited.add("after " + expression.getOperator());
            }
        };

        IntegerConstantExpression one = new IntegerConstantExpression(PrimitiveType.TYPE_INT, 1);
        BinaryOperatorExpression nested = new BinaryOperatorExpression(20, PrimitiveType.TYPE_INT, one, "+", one);
        BinaryOperatorExpression root = new BinaryOperatorExpression(10, PrimitiveType.TYPE_INT, nested, "*", one);
        root.accept(visitor);

        assertEquals(20, visitor.getMaxLineNumber());
        assertEquals(List.of("before *", "before +", "after +", "after *"), visited);

        ParserRealigner.MaxLineNumberVisitor standardVisitor = new ParserRealigner.MaxLineNumberVisitor(new ClassPathLoader(), "A");
        root.accept(standardVisitor);
        assertEquals(20, standardVisitor.getMaxLineNumber());
    }

    private void assertCompiles(String source) throws IOException {
        JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///A.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        Boolean compiled = ToolProvider.getSystemJavaCompiler()
                .getTask(null, null, diagnostics, List.of("-d", classes.newFolder().getPath()), null, List.of(file))
                .call();
        assertTrue(diagnostics.getDiagnostics() + "\n" + source, compiled);
    }

    private void testParseRealign(String inputName, String outputName)
            throws IOException, URISyntaxException, ParseException {
        String input = toString(getClass().getResource(inputName));
        String expected = toString(getClass().getResource(outputName));
        ParserRealigner realigner = new ParserRealigner();
        String actual = realigner.realign(input);
        // re-parse output to validate
        JdJavaSourceParser.parse(actual);
        assertEqualsIgnoreEOL(expected, actual);
    }

    private String toString(URL resource) throws IOException, URISyntaxException {
        return IOUtils.toString(resource.toURI(), UTF_8);
    }
}
