package org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor;

import org.jd.core.v1.loader.ClassPathLoader;
import org.jd.core.v1.model.javasyntax.expression.BinaryOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.Expression;
import org.jd.core.v1.model.javasyntax.expression.IntegerConstantExpression;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.token.Token;
import org.jd.core.v1.printer.PlainTextPrinter;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.JavaFragmentFactory;
import org.jd.core.v1.service.writer.visitor.PrintTokenVisitor;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.apache.bcel.Const.MAJOR_1_5;
import static org.junit.Assert.assertEquals;

public class ExpressionVisitorBinaryOperatorTest {

    private static final int DEPTH = 10000;

    private static Expression integer(int value) {
        return new IntegerConstantExpression(PrimitiveType.TYPE_INT, value);
    }

    private static BinaryOperatorExpression binary(Expression left, String operator, Expression right) {
        return new BinaryOperatorExpression(0, PrimitiveType.TYPE_INT, left, operator, right);
    }

    private static String print(Expression expression) {
        return print(expression, new StatementVisitor(new ClassPathLoader(), "test/Test",
                MAJOR_1_5, JavaFragmentFactory.newImportsFragment()));
    }

    private static String print(Expression expression, ExpressionVisitor visitor) {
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
        return printer.toString().replaceAll("/\\*[^*]*\\*/", "").strip();
    }

    @Test
    public void deepLeftChainPreservesAllOperands() {
        Expression expression = integer(0);
        for (int i = 0; i < DEPTH; i++) {
            expression = binary(expression, "+", integer(1));
        }
        assertEquals("0" + " + 1".repeat(DEPTH), print(expression));
    }

    @Test
    public void deepRightChainPreservesParentheses() {
        Expression expression = integer(0);
        for (int i = 0; i < DEPTH; i++) {
            expression = binary(integer(1), "-", expression);
        }
        assertEquals("1 - (".repeat(DEPTH - 1) + "1 - 0" + ")".repeat(DEPTH - 1), print(expression));
    }

    @Test
    public void mixedOperatorsKeepPrecedenceAndHexadecimalRendering() {
        assertEquals("1 + 2 & 0x3", print(binary(binary(integer(1), "+", integer(2)), "&", integer(3))));
        assertEquals("1 + (0x2 & 0x3)", print(binary(integer(1), "+", binary(integer(2), "&", integer(3)))));
        assertEquals("0x1 | 0x2 & 0x3", print(binary(integer(1), "|", binary(integer(2), "&", integer(3)))));
        assertEquals("1 / (2 * 3)", print(binary(integer(1), "/", binary(integer(2), "*", integer(3)))));
        assertEquals("(1 + 2) * 3", print(binary(binary(integer(1), "+", integer(2)), "*", integer(3))));
    }

    @Test
    public void importSearchVisitsDeepTreesAndCountsEveryBinaryNode() {
        Expression left = integer(1);
        Expression right = new IntegerConstantExpression(DEPTH + 1, PrimitiveType.TYPE_INT, 1);
        for (int i = DEPTH; i > 0; i--) {
            left = new BinaryOperatorExpression(i, PrimitiveType.TYPE_INT, left, "+", integer(1));
            right = new BinaryOperatorExpression(i, PrimitiveType.TYPE_INT, integer(1), "+", right);
        }

        SearchImportsVisitor visitor = new SearchImportsVisitor(new ClassPathLoader(), "test/Test");
        left.accept(visitor);
        assertEquals(DEPTH, visitor.getMaxLineNumber());
        right.accept(visitor);
        assertEquals(DEPTH + 1, visitor.getMaxLineNumber());
    }

    @Test
    public void baseAndCompilationUnitVisitorsRenderBinaryExpressions() {
        Expression expression = binary(binary(integer(1), "+", integer(2)), "*", integer(3));
        ExpressionVisitor visitor = new ExpressionVisitor(new ClassPathLoader(), "test/Test",
                MAJOR_1_5, JavaFragmentFactory.newImportsFragment());
        assertEquals("(1 + 2) * 3", print(expression, visitor));
        CompilationUnitVisitor compilationVisitor = new CompilationUnitVisitor(new ClassPathLoader(), "test/Test",
                MAJOR_1_5, JavaFragmentFactory.newImportsFragment());
        assertEquals("(1 + 2) * 3", print(expression, compilationVisitor));
    }

    @Test
    public void customBinaryOperandKeepsAcceptDispatchAndRequiredParentheses() {
        List<String> visited = new ArrayList<>();
        BinaryOperatorExpression child = new BinaryOperatorExpression(42, PrimitiveType.TYPE_INT,
                integer(2), "*", integer(3)) {
            @Override
            public void accept(org.jd.core.v1.model.javasyntax.expression.ExpressionVisitor visitor) {
                visited.add(getOperator());
                super.accept(visitor);
            }
        };
        Expression expression = binary(integer(1), "/", child);
        assertEquals("1 / (2 * 3)", print(expression));
        assertEquals(List.of("*"), visited);

        SearchImportsVisitor searchVisitor = new SearchImportsVisitor(new ClassPathLoader(), "test/Test");
        expression.accept(searchVisitor);
        assertEquals(42, searchVisitor.getMaxLineNumber());
        assertEquals(List.of("*", "*"), visited);
    }

    @Test
    public void customVisitorsKeepRecursiveDispatch() {
        List<String> visited = new ArrayList<>();
        StatementVisitor visitor = new StatementVisitor(new ClassPathLoader(), "test/Test",
                MAJOR_1_5, JavaFragmentFactory.newImportsFragment()) {
            @Override
            public void visit(BinaryOperatorExpression expression) {
                visited.add("before " + expression.getOperator());
                super.visit(expression);
                visited.add("after " + expression.getOperator());
            }
        };

        Expression expression = binary(binary(integer(1), "+", integer(2)), "*", integer(3));
        assertEquals("(1 + 2) * 3", print(expression, visitor));
        assertEquals(List.of("before *", "before +", "after +", "after *"), visited);

        visited.clear();
        Expression bitwise = binary(integer(1), "&", binary(integer(2), "|", integer(3)));
        assertEquals("0x1 & (0x2 | 0x3)", print(bitwise, visitor));
        assertEquals(List.of("before &", "before |", "after |", "after &"), visited);

        visited.clear();
        SearchImportsVisitor searchVisitor = new SearchImportsVisitor(new ClassPathLoader(), "test/Test") {
            @Override
            public void visit(BinaryOperatorExpression binary) {
                visited.add("before " + binary.getOperator());
                super.visit(binary);
                visited.add("after " + binary.getOperator());
            }
        };
        expression.accept(searchVisitor);
        assertEquals(List.of("before *", "before +", "after +", "after *"), visited);
    }
}
