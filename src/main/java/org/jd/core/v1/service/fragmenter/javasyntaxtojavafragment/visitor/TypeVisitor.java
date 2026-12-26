/*
 * Copyright (c) 2008, 2019 Emmanuel Dupuy.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */
package org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor;

import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.api.printer.Printer;
import org.jd.core.v1.model.javafragment.ImportsFragment;
import org.jd.core.v1.model.javasyntax.AbstractJavaSyntaxVisitor;
import org.jd.core.v1.model.javasyntax.expression.Expression;
import org.jd.core.v1.model.javasyntax.reference.BaseAnnotationReference;
import org.jd.core.v1.model.javasyntax.type.BaseType;
import org.jd.core.v1.model.javasyntax.type.BaseTypeArgument;
import org.jd.core.v1.model.javasyntax.type.DiamondTypeArgument;
import org.jd.core.v1.model.javasyntax.type.GenericType;
import org.jd.core.v1.model.javasyntax.type.InnerObjectType;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.model.javasyntax.type.TypeArgumentVisitable;
import org.jd.core.v1.model.javasyntax.type.TypeArguments;
import org.jd.core.v1.model.javasyntax.type.TypeParameter;
import org.jd.core.v1.model.javasyntax.type.TypeParameterWithTypeBounds;
import org.jd.core.v1.model.javasyntax.type.TypeParameters;
import org.jd.core.v1.model.javasyntax.type.Types;
import org.jd.core.v1.model.javasyntax.type.WildcardExtendsTypeArgument;
import org.jd.core.v1.model.javasyntax.type.WildcardSuperTypeArgument;
import org.jd.core.v1.model.javasyntax.type.WildcardTypeArgument;
import org.jd.core.v1.model.token.KeywordToken;
import org.jd.core.v1.model.token.LineNumberToken;
import org.jd.core.v1.model.token.ReferenceToken;
import org.jd.core.v1.model.token.TextToken;
import org.jd.core.v1.model.token.Token;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.Utils;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker;
import org.jd.core.v1.util.DefaultList;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.apache.bcel.Const.MAJOR_1_5;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_BOOLEAN;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_BYTE;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_CHAR;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_DOUBLE;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_FLOAT;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_INT;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_LONG;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_SHORT;
import static org.jd.core.v1.model.javasyntax.type.PrimitiveType.FLAG_VOID;

public class TypeVisitor extends AbstractJavaSyntaxVisitor {
    public static final KeywordToken BOOLEAN = new KeywordToken("boolean");
    public static final KeywordToken BYTE = new KeywordToken("byte");
    public static final KeywordToken CHAR = new KeywordToken("char");
    public static final KeywordToken DOUBLE = new KeywordToken("double");
    public static final KeywordToken EXPORTS = new KeywordToken("exports");
    public static final KeywordToken EXTENDS = new KeywordToken("extends");
    public static final KeywordToken PERMITS = new KeywordToken("permits");
    public static final KeywordToken FLOAT = new KeywordToken("float");
    public static final KeywordToken INT = new KeywordToken("int");
    public static final KeywordToken LONG = new KeywordToken("long");
    public static final KeywordToken MODULE = new KeywordToken("module");
    public static final KeywordToken OPEN = new KeywordToken("open");
    public static final KeywordToken OPENS = new KeywordToken("opens");
    public static final KeywordToken PROVIDES = new KeywordToken("provides");
    public static final KeywordToken REQUIRES = new KeywordToken("requires");
    public static final KeywordToken SHORT = new KeywordToken("short");
    public static final KeywordToken SUPER = new KeywordToken("super");
    public static final KeywordToken TO = new KeywordToken("to");
    public static final KeywordToken TRANSITIVE = new KeywordToken("transitive");
    public static final KeywordToken USES = new KeywordToken("uses");
    public static final KeywordToken VOID = new KeywordToken("void");
    public static final KeywordToken WITH = new KeywordToken("with");

    public static final int UNKNOWN_LINE_NUMBER = Printer.UNKNOWN_LINE_NUMBER;

    private final Loader loader;
    private final Map<String, Boolean> annotationsForDeclarations = new HashMap<>();
    protected final TypeMaker typeMaker;
    private final String internalPackageName;
    private final boolean genericTypesSupported;
    protected final ImportsFragment importsFragment;
    protected Tokens tokens;
    /**
     * Legacy guard, used when line numbers are not realigned. Members are already sorted by line number
     * (see {@code MergeMembersUtil} in jd-core, whatever the realignment setting), so this rarely rejects a whole
     * member. It rejects the out-of-order numbers of a statement (e.g. an inlined copy of a 'finally' block), which
     * would otherwise produce a negative {@code NewLineToken} when tokenizing, since nothing reorders fragments
     * when line numbers are not realigned.
     */
    private int maxLineNumber;
    /**
     * When line numbers are realigned, the layouter takes care of out-of-order statements (see
     * {@code LayoutFragmentProcessor}): only require the line numbers inside a statement to be non-decreasing.
     * A single out-of-order statement (e.g. a copy of a 'finally' block) must not hide the line numbers of
     * everything that follows.
     */
    private boolean realignLineNumbers;
    protected ObjectType currentType;
    protected boolean currentTypeIsRecord;
    /** The annotations of the type which is being visited: they are written in front of its name, after its qualifier if it has one */
    private BaseAnnotationReference typeAnnotations;
    /** Whether the name of the type of the annotations is written with its package */
    private boolean qualifiedTypeAnnotations;
    /** The annotations of an array type, which are written between its element type and its brackets: 'String @Nullable []' */
    private BaseAnnotationReference arrayAnnotations;
    private final Map<String, TextToken> textTokenCache = new HashMap<>();

    public TypeVisitor(Loader loader, String mainInternalTypeName, int majorVersion, ImportsFragment importsFragment) {
        this.loader = loader;
        this.typeMaker = new TypeMaker(loader);
        this.genericTypesSupported = majorVersion >= MAJOR_1_5;
        this.importsFragment = importsFragment;
        int index = mainInternalTypeName.lastIndexOf('/');
        this.internalPackageName = index == -1 ? "" : mainInternalTypeName.substring(0, index+1);
    }

    @Override
    public void visit(TypeArguments arguments) {
        buildTokensForList(arguments, TextToken.COMMA_SPACE);
    }

    @Override
    public void visit(DiamondTypeArgument argument) {
        // The enclosing type renders the diamond delimiters.
    }

    @Override
    public void visit(WildcardExtendsTypeArgument argument) {
        tokens.add(TextToken.QUESTIONMARK_SPACE);
        tokens.add(EXTENDS);
        tokens.add(TextToken.SPACE);

        BaseType type = argument.type();

        type.accept(this);
    }

    @Override
    public void visit(PrimitiveType type) {
        BaseAnnotationReference arrayAnnotationsOfType = takeArrayAnnotations();

        switch (type.getJavaPrimitiveFlags()) {
            case FLAG_BOOLEAN:
                tokens.add(BOOLEAN);
                break;
            case FLAG_CHAR:
                tokens.add(CHAR);
                break;
            case FLAG_FLOAT:
                tokens.add(FLOAT);
                break;
            case FLAG_DOUBLE:
                tokens.add(DOUBLE);
                break;
            case FLAG_BYTE:
                tokens.add(BYTE);
                break;
            case FLAG_SHORT:
                tokens.add(SHORT);
                break;
            case FLAG_INT:
                tokens.add(INT);
                break;
            case FLAG_LONG:
                tokens.add(LONG);
                break;
            case FLAG_VOID:
                tokens.add(VOID);
                break;
            default:
                // Nonconcrete primitive flags do not identify a keyword.
                break;
        }

        // Build token for dimension
        visitDimension(type.getDimension(), arrayAnnotationsOfType);
    }

    /** Visits a type with the annotations which are on the type: 'java.lang.@Nullable String', '@Nullable T', 'String @Nullable []' */
    protected void visitTypeWithAnnotations(BaseType type, BaseAnnotationReference annotations) {
        visitTypeWithAnnotations(type, annotations, false);
    }

    /** @param qualified true to write the name of the type with its package, so that the annotations follow it and cannot be taken for the ones of a declaration */
    protected void visitTypeWithAnnotations(BaseType type, BaseAnnotationReference annotations, boolean qualified) {
        if (Utils.isEmpty(annotations)) {
            type.accept(this);
        } else if (type instanceof Type arrayType && arrayType.getDimension() > 0) {
            // (the annotations of the array itself: the ones of its elements are in front of the name of their type)
            arrayAnnotations = annotations;
            type.accept(this);
            arrayAnnotations = null;
        } else if (type instanceof ObjectType) {
            typeAnnotations = annotations;
            qualifiedTypeAnnotations = qualified;
            type.accept(this);
            typeAnnotations = null;
            qualifiedTypeAnnotations = false;
        } else {
            // (a type variable or a primitive type has no qualifier)
            buildTokensForTypeAnnotations(annotations);
            type.accept(this);
        }
    }

    /**
     * @return true if the annotations of a declaration whose annotations are also on its type cannot be written once, on the type: the name of the type
     *         has a qualifier (the annotation is not in front of it) or the type is an array (the annotation is not on the same type)
     */
    protected boolean needsAnnotationsOfItsOwn(BaseType type) {
        if (type instanceof Type arrayType && arrayType.getDimension() > 0) {
            return true;
        }
        if (type instanceof InnerObjectType innerType) {
            BaseType outerType = innerType.getOuterType();

            return currentType == null || !currentType.getInternalName().equals(innerType.getInternalName()) && outerType != null
                    && !currentType.getInternalName().equals(outerType.getInternalName());
        }
        return type instanceof ObjectType objectType && newTypeReferenceToken(objectType, currentType).getName().indexOf('.') != -1;
    }

    /**
     * @return true if the annotation can also be on a declaration: its {@code @Target} has another element type than TYPE_USE and TYPE_PARAMETER. It is
     *         only known when the class of the annotation can be read: otherwise it is taken for an annotation of types.
     */
    protected boolean isAlsoForDeclarations(String annotationInternalName) {
        return annotationsForDeclarations.computeIfAbsent(annotationInternalName, this::readTargets);
    }

    private boolean readTargets(String internalName) {
        try {
            if (!loader.canLoad(internalName)) {
                return false;
            }
            org.apache.bcel.classfile.JavaClass javaClass = new org.apache.bcel.classfile.ClassParser(new java.io.ByteArrayInputStream(loader.load(internalName)), internalName).parse();

            for (org.apache.bcel.classfile.AnnotationEntry entry : javaClass.getAnnotationEntries()) {
                if ("Ljava/lang/annotation/Target;".equals(entry.getAnnotationType()) && hasTargetOtherThanTypes(entry)) {
                    return true;
                }
            }
            return false;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static boolean hasTargetOtherThanTypes(org.apache.bcel.classfile.AnnotationEntry target) {
        for (org.apache.bcel.classfile.ElementValuePair pair : target.getElementValuePairs()) {
            if (pair.getValue() instanceof org.apache.bcel.classfile.ArrayElementValue array) {
                for (org.apache.bcel.classfile.ElementValue value : array.getElementValuesArray()) {
                    if (value instanceof org.apache.bcel.classfile.EnumElementValue element
                            && !"TYPE_USE".equals(element.getEnumValueString()) && !"TYPE_PARAMETER".equals(element.getEnumValueString())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private BaseAnnotationReference takeArrayAnnotations() {
        BaseAnnotationReference annotations = arrayAnnotations;

        arrayAnnotations = null;
        return annotations;
    }

    /** Adds the token of the name of a type, with the annotations of the type if it has some: they come after the qualifier of the name */
    private void addTypeReferenceToken(ReferenceToken token, ObjectType type) {
        BaseAnnotationReference annotations = typeAnnotations;

        typeAnnotations = null;
        if (annotations == null) {
            tokens.add(token);
            return;
        }
        String name = token.getName();
        int dot = name.lastIndexOf('.');

        if (dot == -1 && qualifiedTypeAnnotations && type.getQualifiedName() != null && type.getQualifiedName().indexOf('.') != -1) {
            name = type.getQualifiedName();
            dot = name.lastIndexOf('.');
        }

        if (dot == -1) {
            if (token instanceof TypeReferenceToken) {
                // the name is simple because of an import: if the layout cut it, the annotation would be in front of a qualified name
                importsFragment.keep(type.getInternalName());
            }
            buildTokensForTypeAnnotations(annotations);
            tokens.add(token);
        } else {
            tokens.add(newTextToken(name.substring(0, dot + 1)));
            buildTokensForTypeAnnotations(annotations);
            tokens.add(new ReferenceToken(Printer.TYPE, type.getInternalName(), name.substring(dot + 1), null, currentType));
        }
    }

    @Override
    public void visit(ObjectType type) {
        BaseAnnotationReference arrayAnnotationsOfType = takeArrayAnnotations();

        // Build token for type reference
        addTypeReferenceToken(newTypeReferenceToken(type, currentType), type);

        if (genericTypesSupported) {
            // Build token for type arguments
            BaseTypeArgument typeArguments = type.getTypeArguments();

            if (typeArguments != null) {
                visitTypeArgumentList(typeArguments);
            }
        }

        // Build token for dimension
        visitDimension(type.getDimension(), arrayAnnotationsOfType);
    }

    @Override
    public void visit(InnerObjectType type) {
        BaseAnnotationReference annotations = typeAnnotations;

        // (the type arguments and the outer type have none)
        typeAnnotations = null;

        // the outer type is written when the annotations must follow a qualifier, though the class is in the one it is declared in
        boolean forceOuterType = annotations != null && qualifiedTypeAnnotations;

        qualifiedTypeAnnotations = false;

        BaseAnnotationReference arrayAnnotationsOfType = takeArrayAnnotations();

        BaseType outerType = type.getOuterType();
        if (currentType == null || forceOuterType && outerType != null
                || !currentType.getInternalName().equals(type.getInternalName()) && outerType != null && !currentType.getInternalName().equals(outerType.getInternalName())) {

            safeAccept(outerType);
            tokens.add(TextToken.DOT);
        }

        // Build token for type reference
        if (annotations != null) {
            // (written in front of the name of the class, after the one of its outer type: 'Map.@Nullable Entry', which is valid for a
            // static class as well as for an inner class)
            buildTokensForTypeAnnotations(annotations);
        }
        tokens.add(new ReferenceToken(Printer.TYPE, type.getInternalName(), type.getName(), null, currentType));

        if (genericTypesSupported) {
            // Build token for type arguments
            BaseTypeArgument typeArguments = type.getTypeArguments();

            if (typeArguments != null) {
                visitTypeArgumentList(typeArguments);
            }
        }

        // Build token for dimension
        visitDimension(type.getDimension(), arrayAnnotationsOfType);
    }

    protected void visitTypeArgumentList(BaseTypeArgument arguments) {
        if (arguments != null) {
            tokens.add(TextToken.LEFTANGLEBRACKET);
            arguments.accept(this);
            tokens.add(TextToken.RIGHTANGLEBRACKET);
        }
    }

    protected void visitDimension(int dimension) {
        visitDimension(dimension, null);
    }

    protected void visitDimension(int dimension, BaseAnnotationReference annotations) {
        if (dimension > 0 && annotations != null) {
            tokens.add(TextToken.SPACE);
            buildTokensForTypeAnnotations(annotations);
        }
        switch (dimension) {
            case 0:
                break;
            case 1:
                tokens.add(TextToken.DIMENSION_1);
                break;
            case 2:
                tokens.add(TextToken.DIMENSION_2);
                break;
            default:
                tokens.add(newTextToken(new String(new char[dimension]).replace("\0", "[]")));
                break;
        }
    }

    @Override
    public void visit(WildcardSuperTypeArgument argument) {
        tokens.add(TextToken.QUESTIONMARK_SPACE);
        tokens.add(SUPER);
        tokens.add(TextToken.SPACE);

        BaseType type = argument.type();

        type.accept(this);
    }

    @Override
    public void visit(Types types) {
        buildTokensForList(types, TextToken.COMMA_SPACE);
    }

    @Override
    public void visit(TypeParameter parameter) {
        if (parameter.getAnnotationReferences() != null) {
            buildTokensForTypeAnnotations(parameter.getAnnotationReferences());
        }
        tokens.add(newTextToken(parameter.getIdentifier()));
    }

    @Override
    public void visit(TypeParameterWithTypeBounds parameter) {
        if (parameter.getAnnotationReferences() != null) {
            buildTokensForTypeAnnotations(parameter.getAnnotationReferences());
        }
        tokens.add(newTextToken(parameter.getIdentifier()));
        tokens.add(TextToken.SPACE);
        tokens.add(EXTENDS);
        tokens.add(TextToken.SPACE);

        BaseType types = parameter.getTypeBounds();

        if (types.isList()) {
            // the annotations are the ones of the first bound
            List<Type> bounds = types.getList();

            visitTypeWithAnnotations(bounds.get(0), parameter.getBoundAnnotations());
            for (int i = 1; i < bounds.size(); i++) {
                tokens.add(TextToken.SPACE_AND_SPACE);
                bounds.get(i).accept((org.jd.core.v1.model.javasyntax.type.TypeVisitor) this);
            }
        } else {
            visitTypeWithAnnotations(types.getFirst(), parameter.getBoundAnnotations());
        }
    }

    /** Prints the annotations of a type, with the space after them: only a visitor which prints annotations does */
    protected void buildTokensForTypeAnnotations(BaseAnnotationReference annotationReferences) {
        // no annotations by default
    }

    @Override
    public void visit(TypeParameters parameters) {
        int size = parameters.size();

        if (size > 0) {
            parameters.get(0).accept(this);

            for (int i=1; i<size; i++) {
                tokens.add(TextToken.COMMA_SPACE);
                parameters.get(i).accept(this);
            }
        }
    }

    @Override
    public void visit(GenericType type) {
        BaseAnnotationReference arrayAnnotationsOfType = takeArrayAnnotations();

        tokens.add(newTextToken(type.getName()));
        visitDimension(type.getDimension(), arrayAnnotationsOfType);
    }

    @Override
    public void visit(WildcardTypeArgument type) {
        tokens.add(TextToken.QUESTIONMARK);
    }

    protected <T extends TypeArgumentVisitable> void buildTokensForList(List<T> list, TextToken separator) {
        int size = list.size();

        if (size > 0) {
            list.get(0).accept(this);

            for (int i=1; i<size; i++) {
                tokens.add(separator);
                list.get(i).accept(this);
            }
        }
    }

    protected ReferenceToken newTypeReferenceToken(ObjectType ot, ObjectType ownerType) {
        String internalName = ot.getInternalName();
        String qualifiedName = ot.getQualifiedName();

        int printerType = isInInvokeNew() ? Printer.CONSTRUCTOR : Printer.TYPE;
        String name = ot.getName();
        boolean useQualifiedTypeName = shouldUseQualifiedTypeName(internalName, name);
        if (packageContainsType(internalPackageName, internalName)) {
            // In the current package
            if (ownerType != null && ownerType.getInnerTypeNames() != null) {
                String innerTypeName = ownerType.getInternalName() + '$' + name;
                if (ownerType.getInnerTypeNames().contains(innerTypeName)) {
                    return new QualifiedReferenceToken(printerType, internalName, qualifiedName, null, ownerType);
                }
            }
            if (useQualifiedTypeName) {
                return new QualifiedReferenceToken(printerType, internalName, qualifiedName, null, ownerType);
            }
            return new ReferenceToken(printerType, internalName, name, null, ownerType);
        }
        if (packageContainsType("java/lang/", internalName)) {
            // A 'java.lang' class
            String internalLocalTypeName = internalPackageName + name;

            if (loader.canLoad(internalLocalTypeName) || useQualifiedTypeName) {
                return new ReferenceToken(printerType, internalName, qualifiedName, null, ownerType);
            }
            return new ReferenceToken(printerType, internalName, name, null, ownerType);
        }
        if (useQualifiedTypeName) {
            return new QualifiedReferenceToken(printerType, internalName, qualifiedName, null, ownerType);
        }
        return new TypeReferenceToken(importsFragment, printerType, internalName, qualifiedName, name, ownerType);
    }

    boolean shouldUseQualifiedTypeName(String internalName, String simpleTypeName) {
        if (simpleTypeName == null) {
            return false;
        }
        if (isUnqualifiedSamePackageInnerType(internalName)) {
            return true;
        }
        if (currentType == null) {
            return false;
        }
        return containsMemberTypeNameInHierarchy(simpleTypeName, currentType.getInternalName(), new HashSet<>());
    }

    private boolean isUnqualifiedSamePackageInnerType(String internalName) {
        if (internalName == null || internalName.indexOf('$') == -1 || !packageContainsType(internalPackageName, internalName)) {
            return false;
        }
        if (currentType == null) {
            return true;
        }
        return !isInnerTypeAccessible(internalName, currentType.getInternalName(), new HashSet<>());
    }

    private boolean isInnerTypeAccessible(String targetInternalTypeName, String fromInternalTypeName, Set<String> visited) {
        if (targetInternalTypeName == null || fromInternalTypeName == null || !visited.add(fromInternalTypeName)) {
            return false;
        }
        if (sameTopLevelType(targetInternalTypeName, fromInternalTypeName)) {
            return true;
        }
        if (hasLocalInnerType(fromInternalTypeName, targetInternalTypeName)) {
            return true;
        }

        TypeMaker.TypeTypes typeTypes = typeMaker.makeTypeTypes(fromInternalTypeName);
        if (typeTypes == null) {
            return false;
        }
        if (typeTypes.getSuperType() != null
                && isInnerTypeAccessible(targetInternalTypeName, typeTypes.getSuperType().getInternalName(), visited)) {
            return true;
        }
        if (typeTypes.getInterfaces() != null) {
            for (BaseType interfaceType : typeTypes.getInterfaces()) {
                if (isInnerTypeAccessible(targetInternalTypeName, interfaceType.getInternalName(), visited)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean containsMemberTypeNameInHierarchy(String simpleTypeName, String fromInternalTypeName, Set<String> visited) {
        if (simpleTypeName == null || fromInternalTypeName == null || !visited.add(fromInternalTypeName)) {
            return false;
        }
        if (hasMemberTypeName(fromInternalTypeName, simpleTypeName)) {
            return true;
        }

        TypeMaker.TypeTypes typeTypes = typeMaker.makeTypeTypes(fromInternalTypeName);
        if (typeTypes == null) {
            return false;
        }
        if (typeTypes.getSuperType() != null
                && containsMemberTypeNameInHierarchy(simpleTypeName, typeTypes.getSuperType().getInternalName(), visited)) {
            return true;
        }
        if (typeTypes.getInterfaces() != null) {
            for (BaseType interfaceType : typeTypes.getInterfaces()) {
                if (containsMemberTypeNameInHierarchy(simpleTypeName, interfaceType.getInternalName(), visited)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasLocalInnerType(String ownerInternalTypeName, String targetInternalTypeName) {
        ObjectType objectType = typeMaker.makeFromInternalTypeName(ownerInternalTypeName);
        Set<String> innerTypeNames = objectType == null ? null : objectType.getInnerTypeNames();
        return innerTypeNames != null && innerTypeNames.contains(targetInternalTypeName);
    }

    private boolean hasMemberTypeName(String ownerInternalTypeName, String simpleTypeName) {
        ObjectType objectType = typeMaker.makeFromInternalTypeName(ownerInternalTypeName);
        Set<String> innerTypeNames = objectType == null ? null : objectType.getInnerTypeNames();

        if (Utils.isEmptyCollection(innerTypeNames)) {
            return false;
        }
        for (String innerTypeName : innerTypeNames) {
            if (simpleTypeName.equals(simpleInnerTypeName(innerTypeName))) {
                return true;
            }
        }
        return false;
    }

    private static String simpleInnerTypeName(String internalTypeName) {
        int index = internalTypeName.lastIndexOf('$');
        return index == -1 ? internalTypeName : internalTypeName.substring(index + 1);
    }

    private static boolean sameTopLevelType(String leftInternalTypeName, String rightInternalTypeName) {
        return topLevelTypeName(leftInternalTypeName).equals(topLevelTypeName(rightInternalTypeName));
    }

    private static String topLevelTypeName(String internalTypeName) {
        int index = internalTypeName.indexOf('$');
        return index == -1 ? internalTypeName : internalTypeName.substring(0, index);
    }

    protected boolean isInInvokeNew() {
        return false;
    }

    protected static boolean packageContainsType(String internalPackageName, String internalClassName) {
        return internalClassName.startsWith(internalPackageName) && internalClassName.indexOf('/', internalPackageName.length()) == -1;
    }

    private static final class TypeReferenceToken extends ReferenceToken {
        private final ImportsFragment importsFragment;
        private final String qualifiedName;

        public TypeReferenceToken(ImportsFragment importsFragment, int printerType, String internalTypeName, String qualifiedName, String name, ObjectType ownerType) {
            super(printerType, internalTypeName, name, null, ownerType);
            this.importsFragment = importsFragment;
            this.qualifiedName = qualifiedName;
        }

        @Override
        public String getName() {
            if (importsFragment.contains(internalTypeName)) {
                return name;
            }
            return qualifiedName;
        }
    }

    private static final class QualifiedReferenceToken extends ReferenceToken {
        private final String qualifiedName;

        public QualifiedReferenceToken(int printerType, String internalTypeName, String qualifiedName, String name, ObjectType ownerType) {
            super(printerType, internalTypeName, name, null, ownerType);
            this.qualifiedName = qualifiedName;
        }

        @Override
        public String getName() {
            return qualifiedName;
        }
    }

    protected boolean isRealignLineNumbers() {
        return realignLineNumbers;
    }

    public void setRealignLineNumbers(boolean realignLineNumbers) {
        this.realignLineNumbers = realignLineNumbers;
    }

    protected TextToken newTextToken(String text) {
        return textTokenCache.computeIfAbsent(text, TextToken::new);
    }

    public class Tokens extends DefaultList<Token> {
        private static final long serialVersionUID = 1L;
        private int currentLineNumber = UNKNOWN_LINE_NUMBER;
        /** Line numbers of the tokens of a statement must not decrease. */
        private int maxStatementLineNumber;

        public int getCurrentLineNumber() {
            return currentLineNumber;
        }

        @Override
        public boolean add(Token token) {
            if (token instanceof LineNumberToken) {
                throw new IllegalArgumentException("token instanceof LineNumberToken");
            }
            return super.add(token);
        }

        public void addLineNumberToken(Expression expression) {
            addLineNumberToken(expression.getLineNumber());
        }

        public void addLineNumberToken(int lineNumber) {
            if (lineNumber != UNKNOWN_LINE_NUMBER && lineNumber >= (realignLineNumbers ? maxStatementLineNumber : maxLineNumber)) {
                super.add(new LineNumberToken(lineNumber));
                maxLineNumber = maxStatementLineNumber = currentLineNumber = lineNumber;
            }
        }

        @Override
        public int hashCode() {
            return 31 * super.hashCode() + Objects.hash(getEnclosingInstance(), currentLineNumber);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!super.equals(obj) || getClass() != obj.getClass()) {
                return false;
            }
            Tokens other = (Tokens) obj;
            return getEnclosingInstance().equals(other.getEnclosingInstance()) && currentLineNumber == other.currentLineNumber;
        }

        private TypeVisitor getEnclosingInstance() {
            return TypeVisitor.this;
        }
    }
}
