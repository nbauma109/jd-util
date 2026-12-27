/*
 * Copyright (c) 2008, 2019 Emmanuel Dupuy.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */
package org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor;

import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.api.printer.Printer;
import org.jd.core.v1.model.fragment.Fragment;
import org.jd.core.v1.model.javafragment.ImportsFragment;
import org.jd.core.v1.model.javafragment.LineNumberTokensFragment;
import org.jd.core.v1.model.javafragment.StartBlockFragment;
import org.jd.core.v1.model.javafragment.StartBodyFragment;
import org.jd.core.v1.model.javafragment.StartStatementsBlockFragment.Group;
import org.jd.core.v1.model.javafragment.TokensFragment;
import org.jd.core.v1.model.javasyntax.declaration.ExpressionVariableInitializer;
import org.jd.core.v1.model.javasyntax.declaration.ArrayVariableInitializer;
import org.jd.core.v1.model.javasyntax.declaration.BodyDeclaration;
import org.jd.core.v1.model.javasyntax.declaration.VariableInitializer;
import org.jd.core.v1.model.javasyntax.expression.ArrayExpression;
import org.jd.core.v1.model.javasyntax.expression.BaseExpression;
import org.jd.core.v1.model.javasyntax.expression.BinaryOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.BooleanExpression;
import org.jd.core.v1.model.javasyntax.expression.CastExpression;
import org.jd.core.v1.model.javasyntax.expression.ConstructorInvocationExpression;
import org.jd.core.v1.model.javasyntax.expression.ConstructorReferenceExpression;
import org.jd.core.v1.model.javasyntax.expression.DoubleConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.EnumConstantReferenceExpression;
import org.jd.core.v1.model.javasyntax.expression.Expression;
import org.jd.core.v1.model.javasyntax.expression.Expressions;
import org.jd.core.v1.model.javasyntax.expression.FieldReferenceExpression;
import org.jd.core.v1.model.javasyntax.expression.FloatConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.InstanceOfExpression;
import org.jd.core.v1.model.javasyntax.expression.IntegerConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.LambdaIdentifiersExpression;
import org.jd.core.v1.model.javasyntax.expression.LengthExpression;
import org.jd.core.v1.model.javasyntax.expression.LocalVariableReferenceExpression;
import org.jd.core.v1.model.javasyntax.expression.LongConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.MethodInvocationExpression;
import org.jd.core.v1.model.javasyntax.expression.MethodReferenceExpression;
import org.jd.core.v1.model.javasyntax.expression.NewArray;
import org.jd.core.v1.model.javasyntax.expression.NewExpression;
import org.jd.core.v1.model.javasyntax.expression.NewInitializedArray;
import org.jd.core.v1.model.javasyntax.expression.NoExpression;
import org.jd.core.v1.model.javasyntax.expression.NullExpression;
import org.jd.core.v1.model.javasyntax.expression.ObjectTypeReferenceExpression;
import org.jd.core.v1.model.javasyntax.expression.ParenthesesExpression;
import org.jd.core.v1.model.javasyntax.expression.PostOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.PreOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.QualifiedSuperExpression;
import org.jd.core.v1.model.javasyntax.expression.StringConstantExpression;
import org.jd.core.v1.model.javasyntax.expression.SuperConstructorInvocationExpression;
import org.jd.core.v1.model.javasyntax.expression.SuperExpression;
import org.jd.core.v1.model.javasyntax.expression.SwitchExpression;
import org.jd.core.v1.model.javasyntax.expression.SwitchExpression.Rule;
import org.jd.core.v1.model.javasyntax.pattern.Pattern;
import org.jd.core.v1.model.javasyntax.pattern.RecordPattern;
import org.jd.core.v1.model.javasyntax.pattern.TypePattern;
import org.jd.core.v1.model.javasyntax.expression.TernaryOperatorExpression;
import org.jd.core.v1.model.javasyntax.expression.ThisExpression;
import org.jd.core.v1.model.javasyntax.expression.TypeReferenceDotClassExpression;
import org.jd.core.v1.model.javasyntax.statement.BaseStatement;
import org.jd.core.v1.model.javasyntax.statement.Statement;
import org.jd.core.v1.model.javasyntax.type.BaseType;
import org.jd.core.v1.model.javasyntax.type.BaseTypeArgument;
import org.jd.core.v1.model.javasyntax.type.DiamondTypeArgument;
import org.jd.core.v1.model.javasyntax.type.InnerObjectType;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.model.token.BooleanConstantToken;
import org.jd.core.v1.model.token.CharacterConstantToken;
import org.jd.core.v1.model.token.EndBlockToken;
import org.jd.core.v1.model.token.KeywordToken;
import org.jd.core.v1.model.token.NumericConstantToken;
import org.jd.core.v1.model.token.ReferenceToken;
import org.jd.core.v1.model.token.StartBlockToken;
import org.jd.core.v1.model.token.StringConstantToken;
import org.jd.core.v1.model.token.TextToken;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.CharacterUtil;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.JavaFragmentFactory;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.StringUtil;
import org.jd.core.v1.util.DefaultList;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import static org.apache.bcel.Const.MAJOR_1_7;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_BOOLEAN;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_CHAR;
import static org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor.StatementVisitor.SWITCH;
import static org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor.StatementVisitor.DEFAULT;
import static org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor.StatementVisitor.CASE;
import static org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor.StatementVisitor.WHEN;

public class ExpressionVisitor extends TypeVisitor {

    /*
     * Binary operators in order for binary search
     */
    private static final String[] BIN_OPS = {"&", "&=", "^", "^=", "|", "|="};

    public static final KeywordToken CLASS = new KeywordToken("class");
    public static final KeywordToken FALSE = new KeywordToken("false");
    public static final KeywordToken INSTANCEOF = new KeywordToken("instanceof");
    public static final KeywordToken LENGTH = new KeywordToken("length");
    public static final KeywordToken NEW = new KeywordToken("new");
    public static final KeywordToken NULL = new KeywordToken("null");
    public static final KeywordToken THIS = new KeywordToken("this");
    public static final KeywordToken TRUE = new KeywordToken("true");
    public static final KeywordToken FINAL = new KeywordToken("final");

    protected static final int UNKNOWN_LINE_NUMBER = Printer.UNKNOWN_LINE_NUMBER;

    protected final LinkedList<Context> contextStack = new LinkedList<>();
    protected Fragments fragments = new Fragments();
    protected boolean inExpressionFlag;
    protected boolean inInvokeNewFlag;
    protected boolean inVarArgMethod;
    // The only expression which may be expanded or omitted: the array passed as the varargs argument
    private Expression varArgArgument;
    protected int parameterTypeCount;
    protected Set<String> currentMethodParamNames = new HashSet<>();
    protected String currentTypeName;
    protected String currentMethodName;
    private final HexaExpressionVisitor hexaExpressionVisitor = new HexaExpressionVisitor();
    private final int majorVersion;


    public ExpressionVisitor(Loader loader, String mainInternalTypeName, int majorVersion, ImportsFragment importsFragment) {
        super(loader, mainInternalTypeName, majorVersion, importsFragment);
        this.majorVersion = majorVersion;
    }

    public DefaultList<Fragment> getFragments() {
        return fragments;
    }

    public String getCurrentTypeInternalName() {
        return currentType == null ? null : currentType.getInternalName();
    }

    @Override
    protected boolean isInInvokeNew() {
        return inInvokeNewFlag;
    }

    @Override
    public void visit(ArrayExpression expression) {
        Expression array = expression.getExpression();
        // Without parentheses, the index of an access to "new int[2]" would be read as a second dimension
        visit(expression, array, array.isNewArray());
        tokens.add(StartBlockToken.START_ARRAY_BLOCK);
        expression.getIndex().accept(this);
        tokens.add(EndBlockToken.END_ARRAY_BLOCK);
    }

    @Override
    public void visit(BinaryOperatorExpression expression) {
        if (!usesIterativeBinaryTraversal()) {
            visitBinaryOperatorRecursively(expression);
            return;
        }

        // A left-associative source expression can contain thousands of binary nodes.
        // Keep the traversal on the heap, emitting tokens in the original in-order sequence.
        Deque<Runnable> pending = new ArrayDeque<>();
        scheduleBinaryOperator(expression, pending);
        while (!pending.isEmpty()) {
            pending.pop().run();
        }
    }

    /**
     * The built-in visitors do not override the binary visit or its operand helpers.
     * Custom subclasses retain the original virtual dispatch unless they opt in.
     */
    protected boolean usesIterativeBinaryTraversal() {
        Class<?> visitorClass = getClass();
        return visitorClass == ExpressionVisitor.class || visitorClass == StatementVisitor.class
                || visitorClass == CompilationUnitVisitor.class;
    }

    private void visitBinaryOperatorRecursively(BinaryOperatorExpression expression) {
        if (isHexaOperator(expression)) {
            visitHexa(expression, expression.getLeftExpression());
            writeBinaryOperator(expression);
            visitHexa(expression, expression.getRightExpression());
        } else {
            visit(expression, expression.getLeftExpression());
            writeBinaryOperator(expression);
            visit(expression, expression.getRightExpression(), isParenthesisNeeded(expression));
        }
    }

    private static boolean isHexaOperator(BinaryOperatorExpression expression) {
        return Arrays.binarySearch(BIN_OPS, expression.getOperator()) >= 0;
    }

    private void writeBinaryOperator(BinaryOperatorExpression expression) {
        tokens.add(TextToken.SPACE);
        tokens.add(newTextToken(expression.getOperator()));
        tokens.add(TextToken.SPACE);
    }

    private void scheduleBinaryOperator(BinaryOperatorExpression expression, Deque<Runnable> pending) {
        boolean hexa = isHexaOperator(expression);
        pending.push(() -> scheduleBinaryOperand(expression, expression.getRightExpression(), hexa,
                !hexa && isParenthesisNeeded(expression), pending));
        pending.push(() -> writeBinaryOperator(expression));
        pending.push(() -> scheduleBinaryOperand(expression, expression.getLeftExpression(), hexa, false, pending));
    }

    private void scheduleBinaryOperand(BinaryOperatorExpression parent, Expression child, boolean hexa,
            boolean alwaysUseParenthesis, Deque<Runnable> pending) {
        // Preserve accept() dispatch for custom expression implementations.
        if (child.getClass() != BinaryOperatorExpression.class) {
            visitBinaryOperand(parent, child, hexa, alwaysUseParenthesis);
            return;
        }

        // A nested binary expression uses its own operator to select hexadecimal rendering,
        // just as HexaExpressionVisitor delegates binary expressions back to this visitor.
        if (needsParentheses(parent, child, alwaysUseParenthesis)) {
            tokens.add(TextToken.LEFTROUNDBRACKET);
            pending.push(() -> tokens.add(TextToken.RIGHTROUNDBRACKET));
        }
        scheduleBinaryOperator((BinaryOperatorExpression) child, pending);
    }

    private void visitBinaryOperand(BinaryOperatorExpression parent, Expression child, boolean hexa,
            boolean alwaysUseParenthesis) {
        if (hexa) {
            visitHexa(parent, child);
        } else if (alwaysUseParenthesis) {
            visit(parent, child, true);
        } else {
            visit(parent, child);
        }
    }

    private static boolean needsParentheses(Expression parent, Expression child, boolean alwaysUseParenthesis) {
        return parent.getPriority() < child.getPriority()
                || parent.getPriority() == 14 && child.getPriority() == 13 || alwaysUseParenthesis;
    }

    private static boolean isParenthesisNeeded(BinaryOperatorExpression parent) {
        if (!(parent.getRightExpression() instanceof BinaryOperatorExpression rightChild)) {
            return false;
        }
        return switch (parent.getOperator()) {
            case "-" -> rightChild.getPriority() == parent.getPriority();
            case "/", "%" -> true;
            default -> false;
        };
    }

    @Override
    public void visit(BooleanExpression expression) {
        tokens.addLineNumberToken(expression);
        if (expression.isTrue()) {
            tokens.add(TRUE);
        } else {
            tokens.add(FALSE);
        }
    }

    @Override
    public void visit(CastExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(TextToken.LEFTROUNDBRACKET);

        BaseType type = expression.getType();

        type.accept(this);

        BaseType intersectType = expression.getIntersectType();
        if (intersectType != null) {
            tokens.add(TextToken.SPACE_AND_SPACE);
            intersectType.accept(this);
        }

        tokens.add(TextToken.RIGHTROUNDBRACKET);

        visit(expression, expression.getExpression());
    }

    /**
     * The last parameter of an invocation is not followed by another one, whatever the invocation is itself:
     * a block lambda then needs no separator after its closing brace ('m(() -> new Foo(x -> { ... }), 1)').
     */
    private void visitParameters(BaseExpression parameters) {
        boolean ief = inExpressionFlag;

        inExpressionFlag = false;
        parameters.accept(this);
        inExpressionFlag = ief;
    }

    @Override
    public void visit(ConstructorInvocationExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(THIS);
        tokens.add(StartBlockToken.START_PARAMETERS_BLOCK);

        BaseExpression parameters = expression.getParameters();

        if (parameters != null) {
            visitParameters(parameters);
        }

        tokens.add(EndBlockToken.END_PARAMETERS_BLOCK);
    }

    @Override
    public void visit(ConstructorReferenceExpression expression) {
        ObjectType ot = expression.getObjectType();

        tokens.addLineNumberToken(expression);
        if (ot.getTypeArguments() != null && ot.getDimension() == 0) {
            // 'Builder<K, V>::new': without the type arguments javac may infer Object (not for arrays)
            BaseType type = ot;

            type.accept(this);
        } else {
            tokens.add(newTypeReferenceToken(ot, currentType));
            visitDimension(expression.getObjectType().getDimension());
        }
        tokens.add(TextToken.COLON_COLON);
        tokens.add(NEW);
    }

    @Override
    public void visit(DoubleConstantExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(new NumericConstantToken(String.valueOf(expression.getDoubleValue()) + 'D'));
    }

    @Override
    public void visit(EnumConstantReferenceExpression expression) {
        tokens.addLineNumberToken(expression);

        ObjectType type = expression.getObjectType();

        tokens.add(new ReferenceToken(Printer.FIELD, type.getInternalName(), expression.getName(), type.getDescriptor(), currentType));
    }

    @Override
    public void visit(Expressions list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        int size = list.size();
        boolean ief = inExpressionFlag;
        Iterator<Expression> iterator = list.iterator();

        while (size-- > 1) {
            inExpressionFlag = !endsWithEmptyArray(list, size);
            acceptArgument(iterator.next(), list.size() - size);
            if (!tokens.isEmpty()) {
                tokens.add(TextToken.COMMA_SPACE);
            }
        }
        inExpressionFlag = false;
        acceptArgument(iterator.next(), list.size() - size);
        inExpressionFlag = ief;
    }

    private void acceptArgument(Expression argument, int position) {
        varArgArgument = inVarArgMethod && position >= parameterTypeCount ? argument : null;
        argument.accept(this);
    }

    // Only an empty array passed as the varargs argument is omitted, along with its separator
    private boolean endsWithEmptyArray(Expressions list, int remaining) {
        return remaining == 1 && inVarArgMethod && isEmptyArray(list.getLast());
    }

    private static boolean isEmptyArray(Expression expression) {
        if (expression instanceof NewInitializedArray newInitializedArray) {
            return newInitializedArray.getArrayInitializer().isEmpty();
        }
        return expression instanceof NewArray newArray && newArray.isEmptyNewArray();
    }

    @Override
    public void visit(FieldReferenceExpression expression) {
        if (expression.getExpression() == null) {
            tokens.addLineNumberToken(expression);
            tokens.add(new TextToken(expression.getName()));
        } else {
            tokens.addLineNumberToken(expression.getExpression());

            int delta = tokens.size();

            if ("this".equals(expression.getName()) && expression.getExpression() instanceof ObjectTypeReferenceExpression && expression.getExpression().getObjectType() instanceof InnerObjectType) {
                InnerObjectType innerObjectType = (InnerObjectType) expression.getExpression().getObjectType();
                InnerObjectType newObjectType = (InnerObjectType) innerObjectType.createType(innerObjectType.getTypeArguments());
                newObjectType.setOuterType(null);
                expression.setExpression(new ObjectTypeReferenceExpression(newObjectType));
            }
            visit(expression, expression.getExpression());
            delta -= tokens.size();
            tokens.addLineNumberToken(expression);

            if (delta != 0) {
                tokens.add(TextToken.DOT);
            }

            tokens.add(new ReferenceToken(Printer.FIELD, expression.getInternalTypeName(), expression.getName(), expression.getDescriptor(), currentType));
        }
    }

    @Override
    public void visit(FloatConstantExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(new NumericConstantToken(String.valueOf(expression.getFloatValue()) + 'F'));
    }

    @Override
    public void visit(IntegerConstantExpression expression) {
        tokens.addLineNumberToken(expression);

        PrimitiveType pt = (PrimitiveType)expression.getType();

        switch (pt.getJavaPrimitiveFlags()) {
            case FLAG_CHAR -> tokens.add(new CharacterConstantToken(CharacterUtil.escapeChar((char)expression.getIntegerValue()), getCurrentTypeInternalName()));
            case FLAG_BOOLEAN -> tokens.add(new BooleanConstantToken(expression.getIntegerValue() != 0));
            default -> tokens.add(new NumericConstantToken(String.valueOf(expression.getIntegerValue())));
        }
    }

    @Override
    public void visit(InstanceOfExpression expression) {
        expression.getExpression().accept(this);
        tokens.add(TextToken.SPACE);
        tokens.add(INSTANCEOF);
        tokens.add(TextToken.SPACE);
        writePattern(expression.getPattern());
    }

    @Override
    public void visit(LambdaIdentifiersExpression expression) {
        List<String> parameters = expression.getParameterNames();
        List<Type> parameterTypes = expression.getParameterTypes();

        if (parameters == null) {
            tokens.add(TextToken.LEFTRIGHTROUNDBRACKETS);
        } else if (expression.isExplicitParameterTypes() && parameterTypes != null && parameterTypes.size() == parameters.size() && !parameters.isEmpty()) {
            // '(List params) -> ...': brackets are required with a type, even for one parameter
            tokens.add(TextToken.LEFTROUNDBRACKET);

            for (int i = 0; i < parameters.size(); i++) {
                if (i > 0) {
                    tokens.add(TextToken.COMMA_SPACE);
                }
                BaseType parameterType = parameterTypes.get(i);

                parameterType.accept(this);
                tokens.add(TextToken.SPACE);
                tokens.add(newTextToken(parameters.get(i)));
            }
            tokens.add(TextToken.RIGHTROUNDBRACKET);
        } else {
            int size = parameters.size();

            switch (size) {
                case 0:
                    tokens.add(TextToken.LEFTRIGHTROUNDBRACKETS);
                    break;
                case 1:
                    tokens.add(newTextToken(parameters.get(0)));
                    break;
                default:
                    tokens.add(TextToken.LEFTROUNDBRACKET);
                    tokens.add(newTextToken(parameters.get(0)));

                    for (int i = 1; i < size; i++) {
                        tokens.add(TextToken.COMMA_SPACE);
                        tokens.add(newTextToken(parameters.get(i)));
                    }
                    tokens.add(TextToken.RIGHTROUNDBRACKET);
                    break;
            }
        }

        visitLambdaBody(expression.getStatements());
    }

    protected void visitLambdaBody(BaseStatement statementList) {
        if (statementList != null) {
            tokens.add(TextToken.SPACE_ARROW_SPACE);

            if (statementList.isLambdaExpressionStatement()) {
                statementList.accept(this);
            } else {
                fragments.addTokensFragment(tokens);

                StartBlockFragment start = JavaFragmentFactory.addStartStatementsInLambdaBlock(fragments);

                tokens = new Tokens();
                statementList.accept(this);

                if (inExpressionFlag) {
                    JavaFragmentFactory.addEndStatementsInLambdaBlockInParameter(fragments, start);
                } else {
                    JavaFragmentFactory.addEndStatementsInLambdaBlock(fragments, start);
                }

                tokens = new Tokens();
            }
        }
    }

    @Override
    public void visit(LengthExpression expression) {
        visit(expression, expression.getExpression());
        tokens.add(TextToken.DOT);
        tokens.add(LENGTH);
    }

    @Override
    public void visit(LocalVariableReferenceExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(newTextToken(expression.getName()));
    }

    @Override
    public void visit(LongConstantExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(new NumericConstantToken(String.valueOf(expression.getLongValue()) + 'L'));
    }

    private void visitCallParameters(BaseExpression parameters, boolean varArgs, int parameterCount) {
        boolean ief = inExpressionFlag;
        boolean ivmf = inVarArgMethod;
        int ptc = parameterTypeCount;
        inExpressionFlag = false;
        inVarArgMethod = varArgs;
        parameterTypeCount = parameterCount;
        // A list of arguments designates its own varargs argument
        varArgArgument = varArgs && parameters instanceof Expression argument ? argument : null;
        parameters.accept(this);
        inExpressionFlag = ief;
        inVarArgMethod = ivmf;
        parameterTypeCount = ptc;
    }

    @Override
    public void visit(MethodInvocationExpression expression) {
        BaseTypeArgument nonWildcardTypeArguments = expression.getNonWildcardTypeArguments();
        BaseExpression parameters = expression.getParameters();
        boolean dot = printMethodReceiver(expression);

        tokens.addLineNumberToken(expression);

        if (nonWildcardTypeArguments != null && dot) {
            tokens.add(TextToken.LEFTANGLEBRACKET);
            nonWildcardTypeArguments.accept(this);
            tokens.add(TextToken.RIGHTANGLEBRACKET);
        }

        tokens.add(new ReferenceToken(Printer.METHOD, expression.getInternalTypeName(), expression.getName(), expression.getDescriptor(), currentType));
        tokens.add(StartBlockToken.START_PARAMETERS_BLOCK);

        if (parameters != null) {
            visitCallParameters(parameters,
                    expression.isVarArgs() && !expression.getName().equals(currentMethodName),
                    expression.getParameterTypeCount());
        }

        tokens.add(EndBlockToken.END_PARAMETERS_BLOCK);
    }

    private boolean printMethodReceiver(MethodInvocationExpression expression) {
        Expression receiver = expression.getExpression();
        if (receiver.isThisExpression()) {
            return false;
        }
        if (receiver.isObjectTypeReferenceExpression()) {
            ObjectType type = receiver.getObjectType();
            if (expression.getNonWildcardTypeArguments() == null
                    && type.getInternalName().equals(getCurrentTypeInternalName())) {
                return false;
            }
            visit(expression, receiver);
            tokens.addLineNumberToken(expression);
        } else {
            if (receiver == NoExpression.NO_EXPRESSION) {
                return false;
            }
            printInstanceReceiver(expression, receiver);
        }
        tokens.add(TextToken.DOT);
        return true;
    }

    private void printInstanceReceiver(MethodInvocationExpression expression, Expression receiver) {
        if (receiver.isFieldReferenceExpression() || receiver.isLocalVariableReferenceExpression()) {
            int receiverLineNumber = receiver.getLineNumber();
            if (receiverLineNumber != UNKNOWN_LINE_NUMBER && receiverLineNumber < expression.getLineNumber()) {
                // Preserve distinct line numbers for a receiver on an earlier source line.
                visit(expression, receiver);
                tokens.addLineNumberToken(expression);
            } else {
                tokens.addLineNumberToken(expression);
                visit(expression, receiver);
            }
            return;
        }
        if (receiver instanceof NewExpression newExpression) {
            newExpression.setDiamondPossible(false);
        }
        visit(expression, receiver);
        tokens.addLineNumberToken(expression);
    }

    @Override
    public void visit(MethodReferenceExpression expression) {
        if (expression.getExpression().isCastExpression()) {
            tokens.add(TextToken.LEFTROUNDBRACKET);
        }
        expression.getExpression().accept(this);
        if (expression.getExpression().isCastExpression()) {
            tokens.add(TextToken.RIGHTROUNDBRACKET);
        }
        tokens.addLineNumberToken(expression);
        tokens.add(TextToken.COLON_COLON);
        // 'Builder::<K, V>create'
        if (expression.getNonWildcardTypeArguments() != null) {
            tokens.add(TextToken.LEFTANGLEBRACKET);
            expression.getNonWildcardTypeArguments().accept(this);
            tokens.add(TextToken.RIGHTANGLEBRACKET);
        }
        tokens.add(new ReferenceToken(Printer.METHOD, expression.getInternalTypeName(), expression.getName(), expression.getDescriptor(), currentType));
    }

    @Override
    public void visit(NewArray expression) {
        if (expression == varArgArgument && expression.isEmptyNewArray()) {
            removeTrailingComma();
            return;
        }
        tokens.addLineNumberToken(expression);
        tokens.add(NEW);
        tokens.add(TextToken.SPACE);

        BaseType type = expression.getType();

        type.accept(this);

        BaseExpression dimensionExpressionList = expression.getDimensionExpressionList();
        int dimension = expression.getType().getDimension();

        if (dimension > 0) {
            tokens.remove(tokens.size()-1);
        }

        if (dimensionExpressionList != null) {
            if (dimensionExpressionList.isList()) {
                Iterator<Expression> iterator = dimensionExpressionList.iterator();

                while (iterator.hasNext()) {
                    tokens.add(StartBlockToken.START_ARRAY_BLOCK);
                    iterator.next().accept(this);
                    tokens.add(EndBlockToken.END_ARRAY_BLOCK);
                    dimension--;
                }
            } else {
                tokens.add(StartBlockToken.START_ARRAY_BLOCK);
                dimensionExpressionList.accept(this);
                tokens.add(EndBlockToken.END_ARRAY_BLOCK);
                dimension--;
            }
        }

        visitDimension(dimension);
    }

    @Override
    public void visit(NewInitializedArray expression) {
        boolean expanded = expression == varArgArgument && isExpandable(expression);
        if (expanded && isEmptyArray(expression)) {
            removeTrailingComma();
            return;
        }
        tokens.addLineNumberToken(expression);
        if (expanded) {
            ArrayVariableInitializer arrayInitializer = expression.getArrayInitializer();
            if (arrayInitializer.isList()) {
                Iterator<VariableInitializer> iterator = arrayInitializer.getList().iterator();
                while (iterator.hasNext()) {
                    safeAccept(iterator.next());
                    if (iterator.hasNext()) {
                        tokens.add(TextToken.COMMA_SPACE);
                    }
                }
            } else {
                safeAccept(arrayInitializer.getFirst());
            }
        } else {
            tokens.add(NEW);
            tokens.add(TextToken.SPACE);

            BaseType type = expression.getType();

            type.accept(this);
            tokens.add(TextToken.SPACE);
            expression.getArrayInitializer().accept(this);
        }
    }

    /**
     * The elements of a byte or short array may be int constants, which only an array initializer
     * converts implicitly: passed as separate arguments, they would not compile. Neither would bare
     * nested initializers. A single element which is null, or an array which fits the type of the
     * varargs array, would be read as that array itself.
     */
    private static boolean isExpandable(NewInitializedArray expression) {
        ArrayVariableInitializer initializer = expression.getArrayInitializer();
        if (initializer.isEmpty()) {
            return true;
        }
        Type type = expression.getType();
        if (type.equals(PrimitiveType.TYPE_BYTE.createType(1)) || type.equals(PrimitiveType.TYPE_SHORT.createType(1))) {
            return false;
        }
        for (VariableInitializer element : initializer) {
            if (!(element instanceof ExpressionVariableInitializer)) {
                return false;
            }
        }
        if (initializer.size() > 1) {
            return true;
        }
        Expression sole = ((ExpressionVariableInitializer) initializer.getFirst()).getExpression();
        if (sole.isNullExpression()) {
            return false;
        }
        Type soleType = sole.getType();
        // An 'int[]' is no 'Object[]': it stays an element
        return soleType.getDimension() < type.getDimension()
                || soleType.getDimension() == type.getDimension() && isPrimitiveArray(soleType);
    }

    // The descriptor of a primitive array is its brackets followed by a single letter
    private static boolean isPrimitiveArray(Type type) {
        return type instanceof ObjectType objectType && objectType.getDescriptor().length() == objectType.getDimension() + 1;
    }

    private void removeTrailingComma() {
        if (!tokens.isEmpty() && TextToken.COMMA_SPACE.equals(tokens.get(tokens.size() - 1))) {
            tokens.remove(tokens.size() - 1);
        }
    }

    @Override
    public void visit(NewExpression expression) {
        inInvokeNewFlag = true;
        BodyDeclaration bodyDeclaration = expression.getBodyDeclaration();

        tokens.addLineNumberToken(expression);
        if (expression.getQualifier() != null) {
            expression.getQualifier().accept(this);
            tokens.add(TextToken.DOT);
        }
        tokens.add(NEW);
        tokens.add(TextToken.SPACE);

        ObjectType objectType = expression.getObjectType();

        if (objectType.getTypeArguments() != null && expression.isDiamondPossible() && majorVersion >= MAJOR_1_7) {
            objectType = objectType.createType(DiamondTypeArgument.DIAMOND);
        }

        if (objectType instanceof InnerObjectType innerObjectType && expression.getQualifier() != null) {
            InnerObjectType newObjectType = (InnerObjectType) innerObjectType.createType(innerObjectType.getTypeArguments());
            newObjectType.setOuterType(null);
            expression.setObjectType(newObjectType);
            objectType = expression.getObjectType();
        }

        BaseType type = objectType;

        type.accept(this);

        tokens.add(StartBlockToken.START_PARAMETERS_BLOCK);

        BaseExpression parameters = expression.getParameters();
        if (parameters != null) {
            visitCallParameters(parameters, expression.isVarArgs(), expression.getParameterTypeCount());
        }

        tokens.add(EndBlockToken.END_PARAMETERS_BLOCK);

        if (bodyDeclaration != null) {
            fragments.addTokensFragment(tokens);

            StartBodyFragment start = JavaFragmentFactory.addStartTypeBody(fragments);
            ObjectType ot = expression.getObjectType();

            storeContext();
            currentType = typeMaker.makeFromInternalTypeName(bodyDeclaration.getInternalTypeName());
            currentTypeName = ot.getName();
            boolean ief = inExpressionFlag;
            boolean ivmf = inVarArgMethod;
            int ptc = parameterTypeCount;
            inExpressionFlag = false;
            inVarArgMethod = false;
            parameterTypeCount = 0;
            bodyDeclaration.accept(this);
            inExpressionFlag = ief;
            inVarArgMethod = ivmf;
            parameterTypeCount = ptc;

            if (! tokens.isEmpty()) {
                tokens = new Tokens();
            }

            restoreContext();

            if (inExpressionFlag) {
                JavaFragmentFactory.addEndSubTypeBodyInParameter(fragments, start);
            } else {
                JavaFragmentFactory.addEndSubTypeBody(fragments, start);
            }

            tokens = new Tokens();
        }
        inInvokeNewFlag = false;
    }

    @Override
    public void visit(NullExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(NULL);
    }

    @Override
    public void visit(ObjectTypeReferenceExpression expression) {
        if (expression.isExplicit()) {
            tokens.addLineNumberToken(expression);

            BaseType type = expression.getType();

            type.accept(this);
        }
    }

    @Override
    public void visit(ParenthesesExpression expression) {
        tokens.add(StartBlockToken.START_PARAMETERS_BLOCK);
        boolean ief = inExpressionFlag;
        boolean ivmf = inVarArgMethod;
        int ptc = parameterTypeCount;
        inExpressionFlag = false;
        inVarArgMethod = false;
        parameterTypeCount = 0;
        expression.getExpression().accept(this);
        inExpressionFlag = ief;
        inVarArgMethod = ivmf;
        parameterTypeCount = ptc;
        tokens.add(EndBlockToken.END_PARAMETERS_BLOCK);
    }

    @Override
    public void visit(PostOperatorExpression expression) {
        visit(expression, expression.getExpression());
        tokens.add(newTextToken(expression.getOperator()));
    }

    @Override
    public void visit(PreOperatorExpression expression) {
        tokens.addLineNumberToken(expression.getExpression());
        tokens.add(newTextToken(expression.getOperator()));
        visit(expression, expression.getExpression());
    }

    @Override
    public void visit(StringConstantExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(new StringConstantToken(StringUtil.escapeString(expression.getStringValue()), getCurrentTypeInternalName()));
    }

    @Override
    public void visit(SuperConstructorInvocationExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(SUPER);
        tokens.add(StartBlockToken.START_PARAMETERS_BLOCK);

        BaseExpression parameters = expression.getParameters();

        if (parameters != null) {
            visitParameters(parameters);
        }

        tokens.add(EndBlockToken.END_PARAMETERS_BLOCK);
    }

    @Override
    public void visit(SuperExpression expression) {
        tokens.addLineNumberToken(expression);
        tokens.add(SUPER);
    }

    @Override
    public void visit(QualifiedSuperExpression expression) {
        tokens.addLineNumberToken(expression);
        ObjectType qualifierType = expression.getType();
        tokens.add(newTypeReferenceToken(qualifierType, qualifierType));
        tokens.add(TextToken.DOT);
        tokens.add(SUPER);
    }

    @Override
    public void visit(TernaryOperatorExpression expression) {
        tokens.addLineNumberToken(expression.getCondition());

        if (printBooleanConditional(expression)) {
            return;
        }

        if (expression.getTrueExpression() instanceof NewExpression newExpression) {
            newExpression.setDiamondPossible(newExpression.isDiamondPossible() && majorVersion > MAJOR_1_7);
        }

        if (expression.getFalseExpression() instanceof NewExpression newExpression) {
            newExpression.setDiamondPossible(newExpression.isDiamondPossible() && majorVersion > MAJOR_1_7);
        }

        printTernaryOperatorExpression(expression.getCondition());
        tokens.add(TextToken.SPACE_QUESTION_SPACE);
        printTernaryOperatorExpression(expression.getTrueExpression());
        tokens.add(TextToken.SPACE_COLON_SPACE);
        printTernaryOperatorExpression(expression.getFalseExpression(), inExpressionFlag);
    }

    private boolean printBooleanConditional(TernaryOperatorExpression expression) {
        if (!expression.getTrueExpression().isBooleanExpression()
                || !expression.getFalseExpression().isBooleanExpression()) {
            return false;
        }
        BooleanExpression whenTrue = (BooleanExpression) expression.getTrueExpression();
        BooleanExpression whenFalse = (BooleanExpression) expression.getFalseExpression();
        if (whenTrue.isTrue() && whenFalse.isFalse()) {
            printTernaryOperatorExpression(expression.getCondition());
            return true;
        }
        if (whenTrue.isFalse() && whenFalse.isTrue()) {
            if (expression.getCondition() instanceof PreOperatorExpression preOp && "!".equals(preOp.getOperator())) {
                printTernaryOperatorExpression(preOp.getExpression());
            } else {
                tokens.add(TextToken.EXCLAMATION);
                printTernaryOperatorExpression(expression.getCondition());
            }
            return true;
        }
        return false;
    }

    protected void printTernaryOperatorExpression(Expression expression) {
        printTernaryOperatorExpression(expression, false);
    }

    /**
     * The last operand ends the ternary, so an array initializer or a block it ends with is the end of the parameter.
     */
    private void printTernaryOperatorExpression(Expression expression, boolean endsParameter) {
        boolean previousInExpressionFlag = inExpressionFlag;

        if (expression.getPriority() > 3) {
            tokens.add(TextToken.LEFTROUNDBRACKET);
            inExpressionFlag = false;
            expression.accept(this);
            tokens.add(TextToken.RIGHTROUNDBRACKET);
        } else {
            inExpressionFlag = endsParameter;
            expression.accept(this);
        }

        inExpressionFlag = previousInExpressionFlag;
    }

    @Override
    public void visit(ThisExpression expression) {
        if (expression.isExplicit()) {
            tokens.addLineNumberToken(expression);
            tokens.add(THIS);
        }
    }

    @Override
    public void visit(TypeReferenceDotClassExpression expression) {
        tokens.addLineNumberToken(expression);

        BaseType type = expression.getTypeDotClass();

        type.accept(this);
        tokens.add(TextToken.DOT);
        tokens.add(CLASS);
    }

    @Override
    public void visit(SwitchExpression expression) {
        tokens.add(SWITCH);
        tokens.add(TextToken.SPACE);
        tokens.add(StartBlockToken.START_PARAMETERS_BLOCK);

        expression.getSelector().accept(this);

        tokens.add(EndBlockToken.END_PARAMETERS_BLOCK);
        fragments.addTokensFragment(tokens);

        tokens.add(TextToken.SPACE);
        StartBlockFragment start = JavaFragmentFactory.addStartStatementsInSwitchExpressionBlock(fragments);

        tokens = new Tokens();

        Iterator<Rule> iterator = expression.getRules().iterator();

        if (iterator.hasNext()) {
            iterator.next().accept(this);

            while (iterator.hasNext()) {
                JavaFragmentFactory.addSpacerBetweenSwitchLabelBlock(fragments);
                iterator.next().accept(this);
            }
        }

        if (inExpressionFlag) {
            JavaFragmentFactory.addEndStatementsInSwitchExpressionBlockInParameter(fragments, start);
        } else {
            JavaFragmentFactory.addEndStatementsInSwitchExpressionBlock(fragments, start);
        }

        tokens = new Tokens();
    }

    @Override
    public void visit(SwitchExpression.RuleExpression expression) {
        writeSwitchExpressionLabels(expression.getLabels(), expression.getWhenCondition());
        expression.getExpression().accept(this);
        tokens.add(TextToken.SEMICOLON);
        fragments.addTokensFragment(tokens);
        tokens = new Tokens();
    }

    @Override
    public void visit(SwitchExpression.RuleStatement statement) {
        writeSwitchExpressionLabels(statement.getLabels(), statement.getWhenCondition());
        fragments.addTokensFragment(tokens);
        tokens = new Tokens();
        if (statement.getStatements().isList() || !isWrittenWithoutBlockInARule(statement.getStatements().getFirst())) {
            Group start = JavaFragmentFactory.addStartStatementsBlock(fragments);

            statement.getStatements().accept(this);

            JavaFragmentFactory.addEndStatementsBlock(fragments, start);

            tokens = new Tokens();

        } else {
            statement.getStatements().accept(this);
        }
    }

    /** Only an expression statement and a 'throw' can follow the arrow of a rule: any other statement (a 'try', an 'if') needs the braces of a block */
    private static boolean isWrittenWithoutBlockInARule(Statement statement) {
        return statement.isExpressionStatement() || statement.isThrowStatement();
    }

    @Override
    public void visit(SwitchExpression.DefaultLabel expression) {
        tokens = new Tokens();
        tokens.add(DEFAULT);
        tokens.add(TextToken.SPACE_ARROW_SPACE);
        fragments.addTokensFragment(tokens);
    }

    @Override
    public void visit(SwitchExpression.ExpressionLabel expression) {
        tokens = new Tokens();
        tokens.add(CASE);
        tokens.add(TextToken.SPACE);

        expression.getExpression().accept(this);

        tokens.add(TextToken.SPACE_ARROW_SPACE);
        fragments.addTokensFragment(tokens);
        tokens = new Tokens();
    }

    @Override
    public void visit(SwitchExpression.PatternLabel expression) {
        // Pattern labels are rendered by the enclosing switch expression.
    }

    private void writeSwitchExpressionLabels(List<SwitchExpression.Label> labels, Expression whenCondition) {
        tokens = new Tokens();

        boolean hasCase = labels.stream().anyMatch(label -> !(label instanceof SwitchExpression.DefaultLabel));
        if (hasCase) {
            tokens.add(CASE);
            tokens.add(TextToken.SPACE);
        }

        for (int i = 0; i < labels.size(); i++) {
            SwitchExpression.Label label = labels.get(i);
            if (label instanceof SwitchExpression.ExpressionLabel l) {
                Expression labelExpression = l.getExpression();
                labelExpression.accept(this);
            } else if (label instanceof SwitchExpression.PatternLabel l) {
                writePattern(l.pattern());
            } else {
                tokens.add(DEFAULT);
            }

            if (i < labels.size() - 1) {
                tokens.add(TextToken.COMMA_SPACE);
            }
        }

        if (whenCondition != NoExpression.NO_EXPRESSION) {
            tokens.add(TextToken.SPACE);
            tokens.add(WHEN);
            tokens.add(TextToken.SPACE);
            whenCondition.accept(this);
        }

        tokens.add(TextToken.SPACE_ARROW_SPACE);
    }

    protected void writePattern(Pattern pattern) {
        if (pattern instanceof RecordPattern recordPattern) {
            writeRecordPattern(recordPattern);
            return;
        }
        TypePattern typePattern = (TypePattern) pattern;
        writeTypePattern(typePattern);
    }

    protected void writeTypePattern(TypePattern pattern) {
        if (pattern.fina1()) {
            tokens.add(FINAL);
            tokens.add(TextToken.SPACE);
        }
        BaseType type = pattern.type();
        type.accept(this);
        if (pattern.variableName() != null) {
            tokens.add(TextToken.SPACE);
            tokens.add(newTextToken(pattern.variableName()));
        }
    }

    protected void writeRecordPattern(RecordPattern pattern) {
        BaseType type = pattern.type();
        type.accept(this);
        tokens.add(TextToken.LEFTROUNDBRACKET);
        List<Pattern> componentPatterns = pattern.componentPatterns();
        for (int i = 0; i < componentPatterns.size(); i++) {
            writePattern(componentPatterns.get(i));
            if (i < componentPatterns.size() - 1) {
                tokens.add(TextToken.COMMA_SPACE);
            }
        }
        tokens.add(TextToken.RIGHTROUNDBRACKET);
    }

    protected void storeContext() {
        contextStack.add(new Context(currentType, currentTypeName, currentMethodName, currentMethodParamNames));
    }

    protected void restoreContext() {
        Context currentContext = contextStack.removeLast();
        currentType = currentContext.currentType;
        currentTypeName = currentContext.currentTypeName;
        currentMethodName = currentContext.currentMethodName;
        currentMethodParamNames = currentContext.currentMethodParamNames;
    }

    protected void visit(Expression parent, Expression child) {
        visit(parent, child, false);
    }

    protected void visit(Expression parent, Expression child, boolean alwaysUseParenthesis) {
        if (!(child instanceof LambdaIdentifiersExpression) && needsParentheses(parent, child, alwaysUseParenthesis)) {
            tokens.add(TextToken.LEFTROUNDBRACKET);
            child.accept(this);
            tokens.add(TextToken.RIGHTROUNDBRACKET);
        } else {
            child.accept(this);
        }
    }

    protected void visitHexa(Expression parent, Expression child) {
        if (needsParentheses(parent, child, false)) {
            tokens.add(TextToken.LEFTROUNDBRACKET);
            child.accept(hexaExpressionVisitor);
            tokens.add(TextToken.RIGHTROUNDBRACKET);
        } else {
            child.accept(hexaExpressionVisitor);
        }
    }

    protected static class Context {
        private final ObjectType currentType;
        private final String currentTypeName;
        private final String currentMethodName;
        private final Set<String> currentMethodParamNames;

        public Context(ObjectType currentType, String currentTypeName, String currentMethodName, Set<String> currentMethodParamNames) {
            this.currentType = currentType;
            this.currentTypeName = currentTypeName;
            this.currentMethodName = currentMethodName;
            this.currentMethodParamNames = new HashSet<>(currentMethodParamNames);
        }
    }

    protected static class Fragments extends DefaultList<Fragment> {
        private static final long serialVersionUID = 1L;

        public void addTokensFragment(Tokens tokens) {
            if (! tokens.isEmpty()) {
                if (tokens.getCurrentLineNumber() == UNKNOWN_LINE_NUMBER) {
                    super.add(new TokensFragment(tokens));
                } else {
                    super.add(new LineNumberTokensFragment(tokens));
                }
            }
        }
    }

    protected class HexaExpressionVisitor implements org.jd.core.v1.model.javasyntax.expression.ExpressionVisitor {
        @Override
        public void visit(IntegerConstantExpression expression) {
            tokens.addLineNumberToken(expression);

            PrimitiveType pt = (PrimitiveType)expression.getType();

            if (pt.getJavaPrimitiveFlags() == FLAG_BOOLEAN) {
                tokens.add(new BooleanConstantToken(expression.getIntegerValue() == 1));
            } else {
                tokens.add(new NumericConstantToken("0x" + Integer.toHexString(expression.getIntegerValue()).toUpperCase()));
            }
        }

        @Override
        public void visit(LongConstantExpression expression) {
            tokens.addLineNumberToken(expression);
            tokens.add(new NumericConstantToken("0x" + Long.toHexString(expression.getLongValue()).toUpperCase() + 'L'));
        }

        @Override
        public void visit(ArrayExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(BinaryOperatorExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(BooleanExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(CastExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(ConstructorInvocationExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(ConstructorReferenceExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(DoubleConstantExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(EnumConstantReferenceExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(Expressions expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(FieldReferenceExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(FloatConstantExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(InstanceOfExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(LambdaIdentifiersExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(LengthExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(LocalVariableReferenceExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(MethodInvocationExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(MethodReferenceExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(NewArray expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(NewExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(NewInitializedArray expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(NoExpression expression) {
            // An absent expression emits no tokens.
        }
        @Override
        public void visit(NullExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(ObjectTypeReferenceExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(ParenthesesExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(PostOperatorExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(PreOperatorExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(QualifiedSuperExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(StringConstantExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(SuperConstructorInvocationExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(SuperExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(SwitchExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(SwitchExpression.RuleExpression ruleExpression) { ExpressionVisitor.this.visit(ruleExpression); }
        @Override
        public void visit(SwitchExpression.RuleStatement ruleStatement) { ExpressionVisitor.this.visit(ruleStatement); }
        @Override
        public void visit(SwitchExpression.DefaultLabel defaultLabel) { ExpressionVisitor.this.visit(defaultLabel); }
        @Override
        public void visit(SwitchExpression.ExpressionLabel expressionLabel) { ExpressionVisitor.this.visit(expressionLabel); }
        @Override
        public void visit(SwitchExpression.PatternLabel patternLabel) { ExpressionVisitor.this.visit(patternLabel); }
        @Override
        public void visit(TernaryOperatorExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(ThisExpression expression) { ExpressionVisitor.this.visit(expression); }
        @Override
        public void visit(TypeReferenceDotClassExpression expression) { ExpressionVisitor.this.visit(expression); }
    }
}
