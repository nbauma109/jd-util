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
import org.jd.core.v1.model.javasyntax.expression.LambdaIdentifiersExpression;
import org.jd.core.v1.model.javasyntax.expression.MethodInvocationExpression;
import org.jd.core.v1.model.javasyntax.expression.NewArray;
import org.jd.core.v1.model.javasyntax.expression.NewExpression;
import org.jd.core.v1.model.javasyntax.expression.NewInitializedArray;
import org.jd.core.v1.model.javasyntax.expression.NullExpression;
import org.jd.core.v1.model.javasyntax.expression.StringConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.ThisExpression;
import org.jd.core.v1.model.javasyntax.statement.ExpressionStatement;
import org.jd.core.v1.model.javasyntax.statement.Statements;
import org.jd.core.v1.model.javasyntax.type.GenericType;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.model.message.DecompileContext;
import org.jd.core.v1.printer.PlainTextPrinter;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.JavaFragmentFactory;
import org.jd.core.v1.service.layouter.LayoutFragmentProcessor;
import org.jd.core.v1.service.tokenizer.javafragmenttotoken.JavaFragmentToTokenProcessor;
import org.jd.core.v1.service.writer.WriteTokenProcessor;
import org.junit.Test;

import java.util.Collections;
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
        CompilationUnitVisitor visitor = new CompilationUnitVisitor(new ClassPathLoader(), "test/Test", MAJOR_1_8, JavaFragmentFactory.newImportsFragment());
        visitor.tokens = visitor.new Tokens();
        visitor.currentMethodName = currentMethodName;
        expression.accept(visitor);
        visitor.fragments.addTokensFragment(visitor.tokens);

        PlainTextPrinter printer = new PlainTextPrinter();
        DecompileContext context = new DecompileContext();
        context.setBody(visitor.getFragments());
        context.setPrinter(printer);
        context.setConfiguration(Collections.emptyMap());
        context.setMainInternalTypeName("test/Test");
        context.setMajorVersion(MAJOR_1_8);
        new LayoutFragmentProcessor().process(context);
        context.setTokens(new JavaFragmentToTokenProcessor().process(context.getBody()));
        new WriteTokenProcessor().process(context);
        return printer.toString().replaceAll("/\\*[^*]*\\*/", "").replaceAll("\\s+", " ").strip();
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

    private static NewInitializedArray arrayOf(Type elementType, int dimension, Expression... elements) {
        ArrayVariableInitializer initializer = new ArrayVariableInitializer(elementType.createType(dimension - 1));
        for (Expression element : elements) {
            initializer.add(new ExpressionVariableInitializer(element));
        }
        return new NewInitializedArray(0, elementType.createType(dimension), initializer);
    }

    @Test
    public void varArgsConstructorKeepsSoleElementWhichWouldBeReadAsTheArray() {
        assertEquals("new Holder(new String[] { null })",
                print(newHolder(true, arrayOf(ObjectType.TYPE_STRING, 1, new NullExpression(ObjectType.TYPE_STRING)))));
        assertEquals("new Holder(new Object[] { new String[0] })",
                print(newHolder(true, arrayOf(ObjectType.TYPE_OBJECT, 1, emptyStringArray()))));
        NewArray ints = new NewArray(0, PrimitiveType.TYPE_INT.createType(1), new IntegerConstantExpression(PrimitiveType.TYPE_INT, 1));
        assertEquals("new Holder(new int[1])", print(newHolder(true, arrayOf(ObjectType.TYPE_OBJECT, 1, ints))));
        NewArray rows = new NewArray(0, ObjectType.TYPE_STRING.createType(2), new IntegerConstantExpression(PrimitiveType.TYPE_INT, 1));
        assertTrue(print(newHolder(true, arrayOf(ObjectType.TYPE_OBJECT, 1, rows))).startsWith("new Holder(new Object[] {"));
        NullExpression generic = new NullExpression(new GenericType("T", 1)) {
            @Override
            public boolean isNullExpression() {
                return false;
            }
        };
        assertTrue(print(newHolder(true, arrayOf(ObjectType.TYPE_OBJECT, 1, generic))).startsWith("new Holder(new Object[] {"));
        assertEquals("new Holder(null, null)", print(newHolder(true, arrayOf(ObjectType.TYPE_STRING, 1,
                new NullExpression(ObjectType.TYPE_STRING), new NullExpression(ObjectType.TYPE_STRING)))));
    }

    @Test
    public void varArgsConstructorKeepsArrayOfBareInitializers() {
        ArrayVariableInitializer row = new ArrayVariableInitializer(PrimitiveType.TYPE_INT);
        row.add(new ExpressionVariableInitializer(new IntegerConstantExpression(PrimitiveType.TYPE_INT, 1)));
        ArrayVariableInitializer rows = new ArrayVariableInitializer(PrimitiveType.TYPE_INT.createType(1));
        rows.add(row);

        String printed = print(newHolder(true, new NewInitializedArray(0, PrimitiveType.TYPE_INT.createType(2), rows)));

        assertTrue(printed, printed.startsWith("new Holder(new int[][] {"));
    }

    @Test
    public void nonVarArgsInvocationSeparatesBlockLambdaFromRetainedEmptyArray() {
        ThisExpression receiver = new ThisExpression(HOLDER);
        MethodInvocationExpression work = new MethodInvocationExpression(0, PrimitiveType.TYPE_VOID, receiver,
                "test/Holder", "work", "()V", null, new TypeMaker.MethodTypes());
        Statements statements = new Statements();
        statements.add(new ExpressionStatement(work));
        statements.add(new ExpressionStatement(work));
        LambdaIdentifiersExpression lambda = new LambdaIdentifiersExpression(0,
                new ObjectType("java/lang/Runnable", "java.lang.Runnable", "Runnable"), PrimitiveType.TYPE_VOID, List.of(), statements);

        for (Expression array : List.of(stringArray(), emptyStringArray())) {
            MethodInvocationExpression invocation = new MethodInvocationExpression(0, PrimitiveType.TYPE_VOID, receiver,
                    "test/Holder", "run", "(Ljava/lang/Runnable;[Ljava/lang/String;)V",
                    new Expressions(List.of(lambda, array)), new TypeMaker.MethodTypes());

            String printed = print(invocation);

            assertTrue(printed, printed.contains("}, new String["));
        }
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
