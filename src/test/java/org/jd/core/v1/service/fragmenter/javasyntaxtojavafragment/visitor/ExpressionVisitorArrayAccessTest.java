/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109), with Claude Sonnet 5.5.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor;

import org.jd.core.v1.loader.ClassPathLoader;
import org.jd.core.v1.model.javasyntax.declaration.ArrayVariableInitializer;
import org.jd.core.v1.model.javasyntax.declaration.ExpressionVariableInitializer;
import org.jd.core.v1.model.javasyntax.expression.ArrayExpression;
import org.jd.core.v1.model.javasyntax.expression.BinaryOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.Expression;
import org.jd.core.v1.model.javasyntax.expression.Expressions;
import org.jd.core.v1.model.javasyntax.expression.IntegerConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.LengthExpression;
import org.jd.core.v1.model.javasyntax.expression.MethodInvocationExpression;
import org.jd.core.v1.model.javasyntax.expression.NewArray;
import org.jd.core.v1.model.javasyntax.expression.NewInitializedArray;
import org.jd.core.v1.model.javasyntax.expression.NoExpression;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.model.token.Token;
import org.jd.core.v1.printer.PlainTextPrinter;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker.MethodTypes;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.JavaFragmentFactory;
import org.jd.core.v1.service.writer.visitor.PrintTokenVisitor;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.apache.bcel.Const.MAJOR_1_5;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * An array access cannot be applied to an array creation without initializer: {@code new int[2][1]} creates a two
 * dimensional array, so the creation must be enclosed in parentheses.
 */
public class ExpressionVisitorArrayAccessTest {

    private static final Type INT_ARRAY = PrimitiveType.TYPE_INT.createType(1);

    private static String print(Expression expression) {
        StatementVisitor visitor = new StatementVisitor(new ClassPathLoader(), "test/Test", MAJOR_1_5, JavaFragmentFactory.newImportsFragment());
        visitor.tokens = visitor.new Tokens();
        expression.accept(visitor);

        List<Token> tokens = new ArrayList<>(visitor.tokens);
        PlainTextPrinter printer = new PlainTextPrinter();
        PrintTokenVisitor tokenPrinter = new PrintTokenVisitor();
        printer.start(0, 0, 0);
        printer.startLine(0);
        tokenPrinter.start(printer, tokens);
        tokens.forEach(token -> token.accept(tokenPrinter));
        tokenPrinter.end();
        printer.endLine();
        printer.end();
        // the printer starts each line with its line number in a comment
        return printer.toString().replaceAll("/\\*[^*]*\\*/", "").strip();
    }

    private static IntegerConstantExpression integer(int value) {
        return new IntegerConstantExpression(PrimitiveType.TYPE_INT, value);
    }

    private static NewArray newIntArray(int dimension, Expression... lengths) {
        Type type = PrimitiveType.TYPE_INT.createType(dimension);

        if (lengths.length > 1) {
            return new NewArray(0, type, new Expressions(List.of(lengths)));
        }
        return new NewArray(0, type, lengths[0]);
    }

    private static Expression access(Expression array) {
        return new ArrayExpression(array, integer(1));
    }

    @Test
    public void loadFromArrayCreationIsParenthesized() {
        assertEquals("(new int[2])[1]", print(access(newIntArray(1, integer(2)))));
        assertEquals("(new Object[2])[1]", print(access(new NewArray(0, ObjectType.TYPE_OBJECT.createType(1), integer(2)))));
    }

    @Test
    public void storeIntoArrayCreationIsParenthesized() {
        Expression store = new BinaryOperatorExpression(0, PrimitiveType.TYPE_INT,
                new ArrayExpression(newIntArray(1, integer(1)), integer(0)), "=", integer(2), 16);

        assertEquals("(new int[1])[0] = 2", print(store));
    }

    @Test
    public void accessToMultiDimensionalArrayCreationIsParenthesized() {
        assertEquals("(new int[2][3])[1]", print(access(newIntArray(2, integer(2), integer(3)))));
        assertEquals("(new int[2][])[1]", print(access(newIntArray(2, integer(2)))));
        assertEquals("(new int[2][3])[1][1]", print(access(access(newIntArray(2, integer(2), integer(3))))));
    }

    @Test
    public void arrayCreationWithoutAccessIsNotParenthesized() {
        assertEquals("new int[2][3]", print(newIntArray(2, integer(2), integer(3))));
        assertEquals("new int[2].length", print(new LengthExpression(newIntArray(1, integer(2)))));
    }

    @Test
    public void accessToInitializedArrayCreationIsNotParenthesized() {
        ArrayVariableInitializer initializer = new ArrayVariableInitializer(INT_ARRAY);
        initializer.add(new ExpressionVariableInitializer(integer(1)));

        // the braces of the initializer are written by fragments, not by tokens
        String source = print(access(new NewInitializedArray(0, INT_ARRAY, initializer)));

        assertTrue(source, source.startsWith("new int[]"));
        assertTrue(source, source.endsWith("[1]"));
        assertFalse(source, source.contains("("));
    }

    @Test
    public void accessPassedToVarArgsMethodKeepsItsArray() {
        Expression call = new MethodInvocationExpression(PrimitiveType.TYPE_VOID, NoExpression.NO_EXPRESSION, "test/Other", "m",
                "([I)V", access(newIntArray(1, integer(0))), new MethodTypes() {
                    @Override
                    public boolean isVarArgs() {
                        return true;
                    }
                });

        assertEquals("m((new int[0])[1])", print(call));
    }
}
