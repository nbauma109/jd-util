/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109).
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor;

import org.jd.core.v1.loader.ClassPathLoader;
import org.jd.core.v1.model.javasyntax.declaration.ArrayVariableInitializer;
import org.jd.core.v1.model.javasyntax.declaration.ExpressionVariableInitializer;
import org.jd.core.v1.model.javasyntax.expression.BaseExpression;
import org.jd.core.v1.model.javasyntax.expression.Expression;
import org.jd.core.v1.model.javasyntax.expression.Expressions;
import org.jd.core.v1.model.javasyntax.expression.IntegerConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.MethodInvocationExpression;
import org.jd.core.v1.model.javasyntax.expression.NewArray;
import org.jd.core.v1.model.javasyntax.expression.NewExpression;
import org.jd.core.v1.model.javasyntax.expression.NewInitializedArray;
import org.jd.core.v1.model.javasyntax.expression.StringConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.ThisExpression;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.model.token.Token;
import org.jd.core.v1.printer.PlainTextPrinter;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.JavaFragmentFactory;
import org.jd.core.v1.service.writer.visitor.PrintTokenVisitor;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.apache.bcel.Const.ACC_VARARGS;
import static org.apache.bcel.Const.MAJOR_1_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * Verifies that {@link ExpressionVisitor#visit(NewExpression)} expands varargs array arguments
 * when {@link NewExpression#isVarArgs()} is true and keeps explicit array creations otherwise.
 */
public class ExpressionVisitorNewVarArgsTest {

    private static final ObjectType HOLDER = new ObjectType("test/Holder", "test.Holder", "Holder");
    private static final Type STRING_ARRAY = ObjectType.TYPE_STRING.createType(1);

    private static String print(Expression expression) {
        return print(expression, null);
    }

    private static String print(Expression expression, String currentMethodName) {
        StatementVisitor visitor = new StatementVisitor(new ClassPathLoader(), "test/Test", MAJOR_1_8, JavaFragmentFactory.newImportsFragment());
        visitor.tokens = visitor.new Tokens();
        visitor.currentMethodName = currentMethodName;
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
        return printer.toString().replaceAll("/\\*[^*]*\\*/", "").strip();
    }

    private static NewInitializedArray stringArray(String... values) {
        ArrayVariableInitializer initializer = new ArrayVariableInitializer(ObjectType.TYPE_STRING);
        for (String value : values) {
            initializer.add(new ExpressionVariableInitializer(new StringConstantExpression(value)));
        }
        return new NewInitializedArray(0, STRING_ARRAY, initializer);
    }

    private static NewArray emptyStringArray() {
        return new NewArray(0, STRING_ARRAY, new IntegerConstantExpression(PrimitiveType.TYPE_INT, 0));
    }

    private static NewExpression newHolder(boolean varArgs, BaseExpression parameters) {
        NewExpression ne = new NewExpression(0, HOLDER, "([Ljava/lang/String;)V", false, false);
        ne.setVarArgs(varArgs);
        ne.setParameters(parameters);
        return ne;
    }

    @Test
    public void varArgsConstructorExpandsInitializedArray() {
        assertEquals("new Holder(\"a\", \"b\")", print(newHolder(true, stringArray("a", "b"))));
        assertEquals("new Holder(\"only\")", print(newHolder(true, stringArray("only"))));
    }

    @Test
    public void varArgsConstructorExpandsEmptyArray() {
        assertEquals("new Holder()", print(newHolder(true, emptyStringArray())));

        Expressions args = new Expressions(List.of(new IntegerConstantExpression(PrimitiveType.TYPE_INT, 7), emptyStringArray()));
        assertEquals("new Holder(7)", print(newHolder(true, args)));
    }

    @Test
    public void varArgsConstructorKeepsNestedArrays() {
        Type stringArrayArray = ObjectType.TYPE_STRING.createType(2);
        ArrayVariableInitializer outer = new ArrayVariableInitializer(STRING_ARRAY);
        outer.add(new ExpressionVariableInitializer(stringArray("a")));
        outer.add(new ExpressionVariableInitializer(emptyStringArray()));

        String printed = print(newHolder(true, new NewInitializedArray(0, stringArrayArray, outer)));

        assertTrue(printed, printed.startsWith("new Holder(new String[]"));
        assertTrue(printed, printed.endsWith(", new String[0])"));
    }

    @Test
    public void arrayReceiverInsideVarArgsArgumentIsKept() {
        MethodInvocationExpression clone = new MethodInvocationExpression(STRING_ARRAY, emptyStringArray(),
                "[Ljava/lang/String;", "clone", "()Ljava/lang/Object;", null);

        assertEquals("new Holder(new String[0].clone())", print(newHolder(true, clone)));
    }

    @Test
    public void varArgsConstructorOmitsEmptyInitializer() {
        assertEquals("new Holder()", print(newHolder(true, stringArray())));

        Expressions args = new Expressions(List.of(new IntegerConstantExpression(PrimitiveType.TYPE_INT, 7), stringArray()));
        assertEquals("new Holder(7)", print(newHolder(true, args)));
    }

    @Test
    public void varArgsConstructorKeepsByteAndShortArrays() {
        for (PrimitiveType elementType : List.of(PrimitiveType.TYPE_BYTE, PrimitiveType.TYPE_SHORT)) {
            ArrayVariableInitializer initializer = new ArrayVariableInitializer(elementType);
            initializer.add(new ExpressionVariableInitializer(new IntegerConstantExpression(elementType, 1)));
            NewInitializedArray array = new NewInitializedArray(0, elementType.createType(1), initializer);

            String printed = print(newHolder(true, array));

            assertTrue(printed, printed.startsWith("new Holder(new " + elementType.getName() + "[]"));
        }
    }

    @Test
    public void nonVarArgsConstructorKeepsExplicitArray() {
        String initialized = print(newHolder(false, stringArray("a", "b")));
        assertTrue(initialized, initialized.startsWith("new Holder(new String[]"));
        assertNotEquals("new Holder(\"a\", \"b\")", initialized);

        assertEquals("new Holder(new String[0])", print(newHolder(false, emptyStringArray())));
    }

    @Test
    public void recursiveVarArgsInvocationKeepsExplicitArray() {
        TypeMaker.MethodTypes methodTypes = new TypeMaker.MethodTypes();
        methodTypes.setAccessFlags(ACC_VARARGS);
        MethodInvocationExpression invocation = new MethodInvocationExpression(0, PrimitiveType.TYPE_VOID,
                new ThisExpression(HOLDER), "test/Holder", "join", "([Ljava/lang/String;)V", stringArray("a", "b"), methodTypes);

        assertEquals("join(\"a\", \"b\")", print(invocation, "other"));
        String recursive = print(invocation, "join");
        assertTrue(recursive, recursive.startsWith("join(new String[]"));
    }

    @Test
    public void varArgsGetterSetterAndParameterTypeCount() {
        NewExpression ne = new NewExpression(0, HOLDER, "()V", false, false);
        assertFalse(ne.isVarArgs());
        assertEquals(0, ne.getParameterTypeCount());

        ne.setVarArgs(true);
        assertTrue(ne.isVarArgs());

        ne.setParameters(new Expressions(List.of(new StringConstantExpression("a"), new StringConstantExpression("b"))));
        assertEquals(2, ne.getParameterTypeCount());
    }
}
