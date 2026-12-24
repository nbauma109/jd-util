/*
 * Copyright (c) 2008, 2019 Emmanuel Dupuy.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */
package org.jd.core.v1.service.converter.classfiletojavasyntax.util;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.ClassFormatException;
import org.apache.bcel.classfile.ExceptionTable;
import org.apache.bcel.classfile.Field;
import org.apache.bcel.classfile.FieldOrMethod;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.classfile.Signature;
import org.apache.commons.lang3.Validate;
import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.loader.ClassPathLoader;
import org.jd.core.v1.model.classfile.ClassFile;
import org.jd.core.v1.model.javasyntax.expression.BaseExpression;
import org.jd.core.v1.model.javasyntax.expression.Expression;
import org.jd.core.v1.model.javasyntax.expression.LambdaIdentifiersExpression;
import org.jd.core.v1.model.javasyntax.type.BaseType;
import org.jd.core.v1.model.javasyntax.type.BaseTypeArgument;
import org.jd.core.v1.model.javasyntax.type.BaseTypeParameter;
import org.jd.core.v1.model.javasyntax.type.GenericType;
import org.jd.core.v1.model.javasyntax.type.InnerObjectType;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.PrimitiveType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.model.javasyntax.type.TypeArgument;
import org.jd.core.v1.model.javasyntax.type.TypeArguments;
import org.jd.core.v1.model.javasyntax.type.TypeParameter;
import org.jd.core.v1.model.javasyntax.type.TypeParameterWithTypeBounds;
import org.jd.core.v1.model.javasyntax.type.TypeParameters;
import org.jd.core.v1.model.javasyntax.type.UnmodifiableTypes;
import org.jd.core.v1.model.javasyntax.type.WildcardExtendsTypeArgument;
import org.jd.core.v1.model.javasyntax.type.WildcardSuperTypeArgument;
import org.jd.core.v1.model.javasyntax.type.WildcardTypeArgument;
import org.jd.core.v1.service.converter.classfiletojavasyntax.visitor.BindTypesToTypesVisitor;
import org.jd.core.v1.util.StringConstants;

import java.io.ByteArrayInputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.apache.bcel.Const.CONSTANT_Class;
import static org.apache.bcel.Const.CONSTANT_Double;
import static org.apache.bcel.Const.CONSTANT_Dynamic;
import static org.apache.bcel.Const.CONSTANT_Fieldref;
import static org.apache.bcel.Const.CONSTANT_Float;
import static org.apache.bcel.Const.CONSTANT_Integer;
import static org.apache.bcel.Const.CONSTANT_InterfaceMethodref;
import static org.apache.bcel.Const.CONSTANT_InvokeDynamic;
import static org.apache.bcel.Const.CONSTANT_Long;
import static org.apache.bcel.Const.CONSTANT_MethodHandle;
import static org.apache.bcel.Const.CONSTANT_MethodType;
import static org.apache.bcel.Const.CONSTANT_Methodref;
import static org.apache.bcel.Const.CONSTANT_Module;
import static org.apache.bcel.Const.CONSTANT_NameAndType;
import static org.apache.bcel.Const.CONSTANT_Package;
import static org.apache.bcel.Const.CONSTANT_String;
import static org.apache.bcel.Const.CONSTANT_Utf8;
import static org.jd.core.v1.model.javasyntax.type.ObjectType.TYPE_OBJECT;
import static org.jd.core.v1.model.javasyntax.type.ObjectType.TYPE_UNDEFINED_OBJECT;

import jd.core.CoreConstants;

/**
 * https://jcp.org/aboutJava/communityprocess/maintenance/jsr924/JVMS-SE5.0-Ch4-ClassFile.pdf
 *
 * https://docs.oracle.com/javase/tutorial/extra/generics/methods.html
 *
 * http://www.angelikalanger.com/GenericsFAQ/JavaGenericsFAQ.html
 */
public class TypeMaker {
    private static final Map<String, ObjectType> INTERNALNAME_TO_OBJECTPRIMITIVETYPE = new HashMap<>();

    static {
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_BOOLEAN.getInternalName(), ObjectType.TYPE_PRIMITIVE_BOOLEAN);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_BYTE.getInternalName(),    ObjectType.TYPE_PRIMITIVE_BYTE);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_CHAR.getInternalName(),    ObjectType.TYPE_PRIMITIVE_CHAR);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_DOUBLE.getInternalName(),  ObjectType.TYPE_PRIMITIVE_DOUBLE);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_FLOAT.getInternalName(),   ObjectType.TYPE_PRIMITIVE_FLOAT);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_INT.getInternalName(),     ObjectType.TYPE_PRIMITIVE_INT);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_LONG.getInternalName(),    ObjectType.TYPE_PRIMITIVE_LONG);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_SHORT.getInternalName(),   ObjectType.TYPE_PRIMITIVE_SHORT);
        INTERNALNAME_TO_OBJECTPRIMITIVETYPE.put(ObjectType.TYPE_PRIMITIVE_VOID.getInternalName(),    ObjectType.TYPE_PRIMITIVE_VOID);
    }

    /*
     * Loader-scoped caches so distinct Loaders (e.g. different versions of the same library)
     * never poison each other's class metadata, while repeated TypeMaker instances on the
     * same Loader share cached entries.
     */
    private static final Map<Loader, LoaderCache> LOADER_CACHES = Collections.synchronizedMap(new WeakHashMap<>());

    /*
     * These maps are shared by all the TypeMaker instances of a Loader, so the 'synchronized' methods
     * do not protect them. Only 'loaded' and 'signatureToType' are filled with computeIfAbsent: the
     * other maps are filled by recursive methods, and a ConcurrentHashMap must not be modified by its
     * own mapping function.
     *
     * A class is completely registered only when 'loaded' holds its name. Go through 'loaded' before
     * reading an entry which is built up member by member.
     */
    private static final class LoaderCache {
        private final Map<String, Boolean> loaded = new ConcurrentHashMap<>();
        private final Map<String, Type> signatureToType = new ConcurrentHashMap<>(1024);
        private final Map<String, Type> internalTypeNameFieldNameToType = new ConcurrentHashMap<>(1024);
        private final Map<String, ObjectType> descriptorToObjectType = new ConcurrentHashMap<>(1024);
        private final Map<String, ObjectType> internalTypeNameToObjectType = new ConcurrentHashMap<>(1024);
        private final Map<String, CachedTypeTypes> internalTypeNameToTypeTypes = new ConcurrentHashMap<>(1024);
        private final Map<String, Set<BaseType>> internalTypeNameMethodNameParameterCountToStaticParameterTypes = new ConcurrentHashMap<>(1024);
        private final Map<String, Set<BaseType>> internalTypeNameMethodNameParameterCountToDeclaredParameterTypes = new ConcurrentHashMap<>(1024);
        private final Map<String, Set<BaseType>> internalTypeNameMethodNameParameterCountToParameterTypes = new ConcurrentHashMap<>(1024);
        private final Map<String, MethodTypes> internalTypeNameMethodNameDescriptorToMethodTypes = new ConcurrentHashMap<>(1024);
        private final Map<String, String[]> hierarchy = new ConcurrentHashMap<>(1024);

        private LoaderCache() {
            signatureToType.put("B", PrimitiveType.TYPE_BYTE);
            signatureToType.put("C", PrimitiveType.TYPE_CHAR);
            signatureToType.put("D", PrimitiveType.TYPE_DOUBLE);
            signatureToType.put("F", PrimitiveType.TYPE_FLOAT);
            signatureToType.put("I", PrimitiveType.TYPE_INT);
            signatureToType.put("J", PrimitiveType.TYPE_LONG);
            signatureToType.put("S", PrimitiveType.TYPE_SHORT);
            signatureToType.put("V", PrimitiveType.TYPE_VOID);
            signatureToType.put("Z", PrimitiveType.TYPE_BOOLEAN);
            signatureToType.put("Ljava/lang/Class;", ObjectType.TYPE_CLASS);
            signatureToType.put("Ljava/lang/Exception;", ObjectType.TYPE_EXCEPTION);
            signatureToType.put(StringConstants.INTERNAL_OBJECT_SIGNATURE, TYPE_OBJECT);
            signatureToType.put("Ljava/lang/Throwable;", ObjectType.TYPE_THROWABLE);
            signatureToType.put("Ljava/lang/String;", ObjectType.TYPE_STRING);
            signatureToType.put("Ljava/lang/System;", ObjectType.TYPE_SYSTEM);

            descriptorToObjectType.put("Ljava/lang/Class;", ObjectType.TYPE_CLASS);
            descriptorToObjectType.put("Ljava/lang/Exception;", ObjectType.TYPE_EXCEPTION);
            descriptorToObjectType.put(StringConstants.INTERNAL_OBJECT_SIGNATURE, TYPE_OBJECT);
            descriptorToObjectType.put("Ljava/lang/Throwable;", ObjectType.TYPE_THROWABLE);
            descriptorToObjectType.put("Ljava/lang/String;", ObjectType.TYPE_STRING);
            descriptorToObjectType.put("Ljava/lang/System;", ObjectType.TYPE_SYSTEM);
        }
    }

    private final Map<String, MethodTypes> signatureToMethodTypes = new HashMap<>(1024);

    private final Map<Long, Boolean> assignableRawTypes = new HashMap<>(1024);
    private final Map<Long, ObjectType> superParameterizedObjectTypes = new HashMap<>(1024);

    private static final ClassPathLoader classPathLoader = new ClassPathLoader();
    private final Loader loader;
    private final LoaderCache cache;

    private static LoaderCache getLoaderCache(Loader loader) {
        return LOADER_CACHES.computeIfAbsent(loader, ignored -> new LoaderCache());
    }

    public TypeMaker() {
        this(classPathLoader);
    }

    public TypeMaker(Loader loader) {
        this.loader = loader;
        this.cache = getLoaderCache(loader);

        loadType(StringConstants.JAVA_LANG_BOOLEAN);
        loadType(StringConstants.JAVA_LANG_BYTE);
        loadType(StringConstants.JAVA_LANG_CHARACTER);
        loadType(StringConstants.JAVA_LANG_CLASS);
        loadType(StringConstants.JAVA_LANG_DOUBLE);
        loadType(StringConstants.JAVA_LANG_ENUM);
        loadType(StringConstants.JAVA_LANG_EXCEPTION);
        loadType(StringConstants.JAVA_LANG_FLOAT);
        loadType(StringConstants.JAVA_LANG_INTEGER);
        loadType(StringConstants.JAVA_LANG_ITERABLE);
        loadType(StringConstants.JAVA_LANG_LONG);
        loadType(StringConstants.JAVA_LANG_MATH);
        loadType(StringConstants.JAVA_LANG_NUMBER);
        loadType(StringConstants.JAVA_LANG_OBJECT);
        loadType(StringConstants.JAVA_LANG_RUNTIME_EXCEPTION);
        loadType(StringConstants.JAVA_LANG_SHORT);
        loadType(StringConstants.JAVA_LANG_STRING);
        loadType(StringConstants.JAVA_LANG_STRING_BUFFER);
        loadType(StringConstants.JAVA_LANG_STRING_BUILDER);
        loadType(StringConstants.JAVA_LANG_SYSTEM);
        loadType(StringConstants.JAVA_LANG_THREAD);
        loadType(StringConstants.JAVA_LANG_THROWABLE);
        loadType(StringConstants.JAVA_UTIL_DATE);

    }

    /**
     * Rules:
     *  ClassSignature: TypeParameters? SuperclassSignature SuperInterfaceSignature*
     *  SuperclassSignature: ClassTypeSignature
     *  SuperInterfaceSignature: ClassTypeSignature
     */
    public synchronized TypeTypes parseClassFileSignature(ClassFile classFile) {
        TypeTypes typeTypes = new TypeTypes();
        String internalTypeName = classFile.getInternalTypeName();

        typeTypes.setThisType(makeFromInternalTypeName(internalTypeName));

        Signature attributeSignature = classFile.getAttribute(Const.ATTR_SIGNATURE);

        if (attributeSignature == null) {
            populateRawClassFileTypes(classFile, typeTypes);
        } else {
            populateClassSignatureTypes(attributeSignature.getSignature(), typeTypes);
        }

        cache.internalTypeNameToTypeTypes.put(internalTypeName, new CachedTypeTypes(typeTypes));

        return typeTypes;
    }

    private void populateRawClassFileTypes(ClassFile classFile, TypeTypes typeTypes) {
        String superTypeName = classFile.getSuperTypeName();
        String[] interfaceTypeNames = classFile.getInterfaceTypeNames();

        if (superTypeName != null  && ! StringConstants.JAVA_LANG_OBJECT.equals(superTypeName)) {
            typeTypes.setSuperType(makeFromInternalTypeName(superTypeName));
        }

        if (interfaceTypeNames != null) {
            int length = interfaceTypeNames.length;

            if (length == 1) {
                typeTypes.setInterfaces(makeFromInternalTypeName(interfaceTypeNames[0]));
            } else {
                UnmodifiableTypes list = new UnmodifiableTypes(length);
                for (String interfaceTypeName : interfaceTypeNames) {
                    list.add(makeFromInternalTypeName(interfaceTypeName));
                }
                typeTypes.setInterfaces(list);
            }
        }
    }

    private void populateClassSignatureTypes(String signature, TypeTypes typeTypes) {
        // Parse 'signature' attribute
        SignatureReader signatureReader = new SignatureReader(signature);

        typeTypes.setTypeParameters(parseTypeParameters(signatureReader));
        typeTypes.setSuperType(parseClassTypeSignature(signatureReader, 0));

        Type firstInterface = parseClassTypeSignature(signatureReader, 0);

        if (firstInterface != null) {
            Type nextInterface = parseClassTypeSignature(signatureReader, 0);

            if (nextInterface == null) {
                typeTypes.setInterfaces(firstInterface);
            } else {
                UnmodifiableTypes list = new UnmodifiableTypes();

                list.add(firstInterface);

                do {
                    list.add(nextInterface);
                    nextInterface = parseClassTypeSignature(signatureReader, 0);
                } while (nextInterface != null);

                typeTypes.setInterfaces(list);
            }
        }
    }

    public synchronized MethodTypes parseMethodSignature(ClassFile classFile, Method method) {
        String key = classFile.getInternalTypeName() + ':' + method.getName() + method.getSignature();
        return parseMethodSignature(classFile.getInternalTypeName(), method, key);
    }

    private MethodTypes parseMethodSignature(String internalTypeName, Method method, String key) {
        Signature attributeSignature = getSignature(method);
        String[] exceptionTypeNames = getExceptionTypeNames(method).orElse(null);
        MethodTypes methodTypes;
        if (attributeSignature == null) {
            methodTypes = parseMethodSignature(internalTypeName, method.getName(), method.getSignature(), exceptionTypeNames);
        } else {
            methodTypes = parseMethodSignature(internalTypeName, method.getName(), method.getSignature(), attributeSignature.getSignature(), exceptionTypeNames);
        }

        // Keep the access flags: without ACC_VARARGS a call of this method prints its arguments as 'new T[] { a, b }'
        methodTypes = methodTypes.withAccessFlags(method.getAccessFlags());
        cache.internalTypeNameMethodNameDescriptorToMethodTypes.put(key, methodTypes);

        return methodTypes;
    }

    private static Optional<String[]> getExceptionTypeNames(Method method) {
        if (method != null) {
            ExceptionTable attributeExceptions = method.getExceptionTable();

            if (attributeExceptions != null) {
                int[] exceptionIndexTable = attributeExceptions.getExceptionIndexTable();
                String[] exceptionNames = new String[exceptionIndexTable.length];
                for (int i = 0; i < exceptionNames.length; i++) {
                    exceptionNames[i] = attributeExceptions.getConstantPool().getConstantString(exceptionIndexTable[i], CONSTANT_Class);
                }
                return Optional.of(exceptionNames);
            }
        }

        return Optional.empty();
    }

    public synchronized Type parseFieldSignature(ClassFile classFile, Field field) {
        String key = classFile.getInternalTypeName() + ':' + field.getName();
        Signature attributeSignature = getSignature(field);
        String signature = attributeSignature == null ? field.getSignature() : attributeSignature.getSignature();
        Type type = makeFromSignature(signature);

        putInternalTypeNameFieldNameToType(key, type);

        return type;
    }

    private static Signature getSignature(FieldOrMethod fm) {
        return (Signature) Stream.of(fm.getAttributes()).filter(Signature.class::isInstance).findAny().orElse(null);
    }

    public synchronized Type makeFromSignature(String signature) {
        return cache.signatureToType.computeIfAbsent(signature, this::parseReferenceTypeSignature);
    }

    public static synchronized int countDimension(String descriptor) {
        int count = 0;

        for (int i=0, len=descriptor.length(); i<len && descriptor.charAt(i)=='['; i++) {
            count++;
        }

        return count;
    }

    private MethodTypes parseMethodSignature(String internalTypeName, String methodName, String descriptor, String signature, String[] exceptionTypeNames) {
        if (signature == null) {
            return parseMethodSignature(internalTypeName, methodName, descriptor, exceptionTypeNames);
        }
        // Signature does not contain synthetic parameters like outer type name, for example.
        MethodTypes mtDescriptor = parseMethodSignature(internalTypeName, methodName, descriptor, exceptionTypeNames);
        MethodTypes mtSignature  = parseMethodSignature(internalTypeName, methodName, signature, exceptionTypeNames);

        if (mtDescriptor.getParameterTypes() != null) {
            if (mtSignature.getParameterTypes() == null) {
                MethodTypes mt = new MethodTypes();

                mt.setTypeParameters(mtSignature.getTypeParameters());
                mt.setParameterTypes(mtDescriptor.getParameterTypes());
                mt.setReturnedType(mtSignature.getReturnedType());
                mt.setExceptionTypes(mtSignature.getExceptionTypes());

                return mt;
            }
            if (mtDescriptor.getParameterTypes().size() != mtSignature.getParameterTypes().size()) {
                UnmodifiableTypes parameterTypes = new UnmodifiableTypes(mtDescriptor.getParameterTypes().getList().subList(
                    0, mtDescriptor.getParameterTypes().size() - mtSignature.getParameterTypes().size()));
                parameterTypes.addAll(mtSignature.getParameterTypes().getList());

                MethodTypes mt = new MethodTypes();

                mt.setTypeParameters(mtSignature.getTypeParameters());
                mt.setParameterTypes(parameterTypes);
                mt.setReturnedType(mtSignature.getReturnedType());
                mt.setExceptionTypes(mtSignature.getExceptionTypes());

                return mt;
            }
        }
        return mtSignature;
    }

    /**
     * Rules:
     *  MethodTypeSignature: TypeParameters? '(' ReferenceTypeSignature* ')' ReturnType ThrowsSignature*
     *  ReturnType: TypeSignature | VoidDescriptor
     *  ThrowsSignature: '^' ClassTypeSignature | '^' TypeVariableSignature
     */
    private MethodTypes parseMethodSignature(String internalTypeName, String methodName, String signature, String[] exceptionTypeNames) {
        String cacheKey = internalTypeName + '.' + methodName + signature;
        boolean containsThrowsSignature = signature.indexOf('^') != -1;

        if (!containsThrowsSignature && exceptionTypeNames != null) {
            StringBuilder sb = new StringBuilder(cacheKey);

            for (String exceptionTypeName : exceptionTypeNames) {
                sb.append("^L").append(exceptionTypeName).append(';');
            }

            cacheKey = sb.toString();
        }

        MethodTypes methodTypes = signatureToMethodTypes.get(cacheKey);

        if (methodTypes == null) {
            SignatureReader reader = new SignatureReader(signature);

            // Type parameters
            methodTypes = new MethodTypes();
            methodTypes.setTypeParameters(parseTypeParameters(reader));

            // Parameters
            ensureReadCharacter(reader, '(');

            Type firstParameterType = parseReferenceTypeSignature(reader);

            if (firstParameterType == null) {
                methodTypes.setParameterTypes(null);
            } else {
                Type nextParameterType = parseReferenceTypeSignature(reader);
                UnmodifiableTypes types = new UnmodifiableTypes();

                types.add(firstParameterType);

                while (nextParameterType != null) {
                    types.add(nextParameterType);
                    nextParameterType = parseReferenceTypeSignature(reader);
                }

                methodTypes.setParameterTypes(types);
            }

            ensureReadCharacter(reader, ')');

            // Result
            methodTypes.setReturnedType(parseReferenceTypeSignature(reader));

            populateExceptionTypes(reader, exceptionTypeNames, methodTypes);

            signatureToMethodTypes.put(cacheKey, methodTypes);
        }

        return methodTypes;
    }

    private void populateExceptionTypes(SignatureReader reader, String[] exceptionTypeNames, MethodTypes methodTypes) {
        Type firstException = parseExceptionSignature(reader);
        if (firstException == null) {
            populateDeclaredExceptions(exceptionTypeNames, methodTypes);
            return;
        }
        Type nextException = parseExceptionSignature(reader);
        if (nextException == null) {
            methodTypes.setExceptionTypes(firstException);
            return;
        }
        UnmodifiableTypes list = new UnmodifiableTypes();
        list.add(firstException);
        do {
            list.add(nextException);
            nextException = parseExceptionSignature(reader);
        } while (nextException != null);
        methodTypes.setExceptionTypes(list);
    }

    private void populateDeclaredExceptions(String[] exceptionTypeNames, MethodTypes methodTypes) {
        if (exceptionTypeNames == null) {
            return;
        }
        if (exceptionTypeNames.length == 1) {
            methodTypes.setExceptionTypes(makeFromInternalTypeName(exceptionTypeNames[0]));
            return;
        }
        UnmodifiableTypes list = new UnmodifiableTypes(exceptionTypeNames.length);
        for (String exceptionTypeName : exceptionTypeNames) {
            list.add(makeFromInternalTypeName(exceptionTypeName));
        }
        methodTypes.setExceptionTypes(list);
    }

    /** Rules: TypeParameters: '<' TypeParameter+ '>' */
    private BaseTypeParameter parseTypeParameters(SignatureReader reader) {
        if (reader.nextEqualsTo('<')) {
            // Skip '<'
            reader.index++;

            TypeParameter firstTypeParameter = parseTypeParameter(reader);

            requireNonNull(reader, firstTypeParameter);

            TypeParameter nextTypeParameter = parseTypeParameter(reader);
            BaseTypeParameter typeParameters;

            if (nextTypeParameter == null) {
                typeParameters = firstTypeParameter;
            } else {
                TypeParameters list = new TypeParameters();
                list.add(firstTypeParameter);

                do {
                    list.add(nextTypeParameter);
                    nextTypeParameter = parseTypeParameter(reader);
                } while (nextTypeParameter != null);

                typeParameters = list;
            }

            ensureReadCharacter(reader, '>');

            return typeParameters;
        }
        return null;
    }

    /**
     * Rules:
     *  TypeParameter: Identifier ClassBound InterfaceBound*
     *  ClassBound: ':' FieldTypeSignature?
     *  InterfaceBound: ':' FieldTypeSignature
     */
    TypeParameter parseTypeParameter(SignatureReader reader) {
        int firstIndex = reader.index;
        if (!reader.search(':')) {
            return null;
        }
        String identifier = reader.substring(firstIndex);
        UnmodifiableTypes bounds = new UnmodifiableTypes();
        while (reader.nextEqualsTo(':')) {
            reader.index++;
            Type bound = parseReferenceTypeSignature(reader);
            if (bound != null && !StringConstants.INTERNAL_OBJECT_SIGNATURE.equals(bound.getDescriptor())) {
                bounds.add(bound);
            }
        }
        if (bounds.isEmpty()) {
            return new TypeParameter(identifier);
        }
        if (bounds.size() == 1) {
            return new TypeParameterWithTypeBounds(identifier, bounds.getFirst());
        }
        return new TypeParameterWithTypeBounds(identifier, bounds);
    }

    /**
     * Rules:
     *  ThrowsSignature: '^' ClassTypeSignature | '^' TypeVariableSignature
     */
    private Type parseExceptionSignature(SignatureReader reader) {
        if (reader.nextEqualsTo('^')) {
            // Skip '^'
            reader.index++;

            return parseReferenceTypeSignature(reader);
        }
        return null;
    }

    /**
     * Rules:
     *  ClassTypeSignature: 'L' PackageSpecifier* SimpleClassTypeSignature ClassTypeSignatureSuffix* ';'
     *  SimpleClassTypeSignature: Identifier TypeArguments?
     *  ClassTypeSignatureSuffix: '.' SimpleClassTypeSignature
     */
    ObjectType parseClassTypeSignature(SignatureReader reader, int dimension) {
        if (reader.nextEqualsTo('L')) {
            // Skip 'L'. Parse 'PackageSpecifier* SimpleClassTypeSignature'
            int index = ++reader.index;
            char endMarker = ensureNonZeroEndMarker(reader);

            String internalTypeName = reader.substring(index);
            ObjectType ot = makeFromInternalTypeName(internalTypeName);

            if (endMarker == '<') {
                // Skip '<'
                reader.index++;
                ot = ot.createType(parseTypeArguments(reader));
                ensureReadCharacter(reader, '>');
            }

            String name;
            String qualifiedName;
            // Parse 'ClassTypeSignatureSuffix*'
            while (reader.nextEqualsTo('.')) {
                // Skip '.'
                index = ++reader.index;
                endMarker = ensureNonZeroEndMarker(reader);

                name = reader.substring(index);
                internalTypeName = String.join("$", internalTypeName, name);
                if (Character.isDigit(name.charAt(0))) {
                    name = extractLocalClassName(name);
                    qualifiedName = null;
                } else {
                    qualifiedName = ot.getQualifiedName() + '.' + name;
                }

                if (endMarker == '<') {
                    // Skip '<'
                    reader.index++;

                    BaseTypeArgument typeArguments = parseTypeArguments(reader);
                    ensureReadCharacter(reader, '>');

                    ot = new InnerObjectType(internalTypeName, qualifiedName, name, typeArguments, ot);
                } else {
                    ot = new InnerObjectType(internalTypeName, qualifiedName, name, ot);
                }
            }

            // Skip ';'
            reader.index++;

            return dimension==0 ? ot : (ObjectType)ot.createType(dimension);
        }
        return null;
    }

    private static char ensureNonZeroEndMarker(SignatureReader reader) {
        char endMarker = reader.searchEndMarker();
        if (endMarker == 0) {
            throw new SignatureFormatException(reader.signature);
        }
        return endMarker;
    }

    private static void ensureReadCharacter(SignatureReader reader, char closingCharacter) {
        if (reader.read() != closingCharacter) {
            throw new SignatureFormatException(reader.signature);
        }
    }

    /** Rules: TypeArguments: '<' TypeArgument+ '>' */
    private BaseTypeArgument parseTypeArguments(SignatureReader reader) {
        TypeArgument firstTypeArgument = parseTypeArgument(reader);

        requireNonNull(reader, firstTypeArgument);

        TypeArgument nextTypeArgument = parseTypeArgument(reader);

        if (nextTypeArgument == null) {
            return firstTypeArgument;
        }
        TypeArguments typeArguments = new TypeArguments();
        typeArguments.add(firstTypeArgument);

        do {
            typeArguments.add(nextTypeArgument);
            nextTypeArgument = parseTypeArgument(reader);
        } while (nextTypeArgument != null);

        return typeArguments;
    }

    private static void requireNonNull(SignatureReader reader, Object o) {
        if (o == null) {
            throw new SignatureFormatException(reader.signature);
        }
    }

    private Type parseReferenceTypeSignature(String signature) {
        return parseReferenceTypeSignature(new SignatureReader(signature));
    }

    /**
     * Rules:
     *  ReferenceTypeSignature: ClassTypeSignature | ArrayTypeSignature | TypeVariableSignature
     *  SimpleClassTypeSignature: Identifier TypeArguments?
     *  ArrayTypeSignature: '[' TypeSignature
     *  TypeSignature: '[' FieldTypeSignature | '[' BaseType
     *  BaseType: 'B' | 'C' | 'D' | 'F' | 'I' | 'J' | 'S' | 'Z'
     *  TypeVariableSignature: 'T' Identifier ';'
     */
    Type parseReferenceTypeSignature(SignatureReader reader) {
        if (reader.available()) {
            int dimension = 0;
            char c = reader.read();

            while (c == '[') {
                dimension++;
                c = reader.read();
            }

            switch (c) {
                case 'B':
                    return PrimitiveType.TYPE_BYTE.createType(dimension);
                case 'C':
                    return PrimitiveType.TYPE_CHAR.createType(dimension);
                case 'D':
                    return PrimitiveType.TYPE_DOUBLE.createType(dimension);
                case 'F':
                    return PrimitiveType.TYPE_FLOAT.createType(dimension);
                case 'I':
                    return PrimitiveType.TYPE_INT.createType(dimension);
                case 'J':
                    return PrimitiveType.TYPE_LONG.createType(dimension);
                case 'L':
                    // Unread 'L'
                    reader.index--;
                    return parseClassTypeSignature(reader, dimension);
                case 'S':
                    return PrimitiveType.TYPE_SHORT.createType(dimension);
                case 'T':
                    int index = reader.index;

                    if (!reader.search(';')) {
                        return null;
                    }

                    String identifier = reader.substring(index);

                    // Skip ';'
                    reader.index++;

                    return new GenericType(identifier, dimension);
                case 'V':
                    Validate.isTrue(dimension == 0);
                    return PrimitiveType.TYPE_VOID;
                case 'Z':
                    return PrimitiveType.TYPE_BOOLEAN.createType(dimension);
                default:
                    // Unread 'c'
                    reader.index--;
                    return null;
            }
        }
        return null;
    }

    /**
     * Rules:
     *  TypeArgument: WildcardIndicator? FieldTypeSignature | '*'
     *  WildcardIndicator: '+' | '-'
     */
    private TypeArgument parseTypeArgument(SignatureReader reader) {
        return switch (reader.read()) {
            case '+' -> new WildcardExtendsTypeArgument(parseReferenceTypeSignature(reader));
            case '-' -> new WildcardSuperTypeArgument(parseReferenceTypeSignature(reader));
            case '*' -> WildcardTypeArgument.WILDCARD_TYPE_ARGUMENT;
            default -> {
                // Unread 'c'
                reader.index--;
                yield parseReferenceTypeSignature(reader);
            }
        };
    }

    static boolean isAReferenceTypeSignature(SignatureReader reader) {
        if (reader.available()) {
            // Skip dimension
            char c = reader.read();

            while (c == '[') {
                c = reader.read();
            }

            return switch (c) {
                case 'B', 'C', 'D', 'F', 'I', 'J', 'S', 'V', 'Z' -> true;
                case 'L' -> {
                    // Unread 'L'
                    reader.index--;
                    yield isAClassTypeSignature(reader);
                }
                case 'T' -> {
                    reader.searchEndMarker();
                    yield true;
                }
                default -> {
                    // Unread 'c'
                    reader.index--;
                    yield false;
                }
            };
        }
        return false;
    }

    static boolean isAClassTypeSignature(SignatureReader reader) {
        if (reader.nextEqualsTo('L')) {
            // Skip 'L'
            reader.index++;

            // Parse 'PackageSpecifier* SimpleClassTypeSignature'
            char endMarker = ensureNonZeroEndMarker(reader);

            if (endMarker == '<') {
                // Skip '<'
                reader.index++;
                isATypeArguments(reader);
                ensureReadCharacter(reader, '>');
            }

            // Parse 'ClassTypeSignatureSuffix*'
            while (reader.nextEqualsTo('.')) {
                // Skip '.'
                reader.index++;

                endMarker = ensureNonZeroEndMarker(reader);

                if (endMarker == '<') {
                    // Skip '<'
                    reader.index++;
                    isATypeArguments(reader);
                    ensureReadCharacter(reader, '>');
                }
            }

            // Skip ';'
            reader.index++;

            return true;
        }
        return false;
    }

    private static boolean isATypeArguments(SignatureReader reader) {
        if (!isATypeArgument(reader)) {
            throw new SignatureFormatException(reader.signature);
        }

        while (isATypeArgument(reader)) {
            // read all type arguments
        }

        return true;
    }

    private static boolean isATypeArgument(SignatureReader reader) {
        return switch (reader.read()) {
            case '+', '-' -> isAReferenceTypeSignature(reader);
            case '*' -> true;
            default -> {
                // Unread 'c'
                reader.index--;
                yield isAReferenceTypeSignature(reader);
            }
        };
    }

    private static String extractLocalClassName(String name) {
        if (Character.isDigit(name.charAt(0))) {
            int i = 0;
            int len = name.length();

            while (i < len && Character.isDigit(name.charAt(i))) {
                i++;
            }

            return i == len ? null : name.substring(i);
        }

        return name;
    }

    public synchronized ObjectType makeFromDescriptorOrInternalTypeName(String descriptorOrInternalTypeName) {
        return descriptorOrInternalTypeName.charAt(0) == '[' ? makeFromDescriptor(descriptorOrInternalTypeName) : makeFromInternalTypeName(descriptorOrInternalTypeName);
    }

    public synchronized Type makeFromSignatureOrInternalTypeName(String signatureOrInternalTypeName) {
        if (signatureOrInternalTypeName == null) {
            throw new IllegalArgumentException("ObjectTypeMaker.makeFromSignatureOrInternalTypeName(signatureOrInternalTypeName) : invalid signatureOrInternalTypeName");
        }
        if (signatureOrInternalTypeName.charAt(0) == '[' || signatureOrInternalTypeName.endsWith(";")) {
            return makeFromSignature(signatureOrInternalTypeName);
        }
        return makeFromInternalTypeName(signatureOrInternalTypeName);
    }

    public synchronized ObjectType makeFromDescriptor(String descriptor) {
        ObjectType ot = cache.descriptorToObjectType.get(descriptor);

        if (ot == null) {
            if (descriptor.charAt(0) == '[') {
                int dimension = 1;

                while (descriptor.charAt(dimension) == '[') {
                    dimension++;
                }

                ot = (ObjectType)makeFromDescriptorWithoutBracket(descriptor.substring(dimension)).createType(dimension);
            } else {
                ot = makeFromDescriptorWithoutBracket(descriptor);
            }

            cache.descriptorToObjectType.put(descriptor, ot);
        }

        return ot;
    }

    private ObjectType makeFromDescriptorWithoutBracket(String descriptor) {
        ObjectType ot = INTERNALNAME_TO_OBJECTPRIMITIVETYPE.get(descriptor);

        if (ot == null) {
            ot = makeFromInternalTypeName(descriptor.substring(1, descriptor.length()-1));
        }

        return ot;
    }

    public synchronized ObjectType makeFromInternalTypeName(String internalTypeName) {
        if (internalTypeName == null || internalTypeName.endsWith(";")) {
            throw new IllegalArgumentException("ObjectTypeMaker.makeFromInternalTypeName(internalTypeName) : invalid internalTypeName");
        }

        ObjectType ot = loadType(internalTypeName);

        if (ot == null) {
            // File not found with the system class loader -> Create type from 'internalTypeName'
            ot = create(internalTypeName);
            cache.internalTypeNameToObjectType.put(internalTypeName, ot);
        }

        return ot;
    }

    public static synchronized ObjectType create(String internalTypeName) {

        if (internalTypeName == null) {
            return null;
        }

        int lastSlash = internalTypeName.lastIndexOf('/');
        int lastDollar = internalTypeName.lastIndexOf('$');
        ObjectType ot;

        if (lastSlash < lastDollar) {
            String outerTypeName = internalTypeName.substring(0, lastDollar);
            ObjectType outerSot = create(outerTypeName);
            String innerName = internalTypeName.substring(outerTypeName.length() + 1);

            if (innerName.isEmpty()) {
                String qualifiedName = internalTypeName.replace('/', '.');
                String name = qualifiedName.substring(lastSlash + 1);
                ot = new ObjectType(internalTypeName, qualifiedName, name);
            } else if (Character.isDigit(innerName.charAt(0))) {
                ot = new InnerObjectType(internalTypeName, null, extractLocalClassName(innerName), outerSot);
            } else {
                String qualifiedName = outerSot.getQualifiedName() + '.' + innerName;
                ot = new InnerObjectType(internalTypeName, qualifiedName, innerName, outerSot);
            }
        } else {
            String qualifiedName = internalTypeName.replace('/', '.');
            String name = qualifiedName.substring(lastSlash + 1);
            ot = new ObjectType(internalTypeName, qualifiedName, name);
        }

        return ot;
    }

    public synchronized ObjectType searchSuperParameterizedType(ObjectType superObjectType, ObjectType objectType) {
        if (superObjectType == TYPE_UNDEFINED_OBJECT || superObjectType.equals(TYPE_OBJECT) || superObjectType.equals(objectType)) {
            return objectType;
        }
        if (superObjectType.getDimension() > 0 || objectType.getDimension() > 0) {
            return null;
        }
        String superInternalTypeName = superObjectType.getInternalName();
        long superHashCode = superInternalTypeName.hashCode() * 31L;
        return searchSuperParameterizedType(superHashCode, superInternalTypeName, objectType);
    }

    public synchronized boolean isAssignable(Map<String, TypeArgument> typeBindings, Map<String, BaseType> typeBounds, ObjectType left, Type leftUnbound, ObjectType right) {
        if (left == TYPE_UNDEFINED_OBJECT || right == TYPE_UNDEFINED_OBJECT || left.equals(TYPE_OBJECT) || left.equals(right)) {
            return true;
        }
        int leftDim = left.getDimension();
        int rightDim = right.getDimension();
        if (leftDim <= 0 && rightDim <= 0) {
            String leftInternalTypeName = left.getInternalName();
            long leftHashCode = leftInternalTypeName.hashCode() * 31L;
            ObjectType ot = searchSuperParameterizedType(leftHashCode, leftInternalTypeName, right);

            if (ot != null && leftInternalTypeName.equals(ot.getInternalName())) {
                return left.getTypeArguments() == null || ot.getTypeArguments() == null
                        || left.getTypeArguments().isTypeArgumentAssignableFrom(this, typeBindings, typeBounds, ot.getTypeArguments())
                        || (leftUnbound instanceof ObjectType lt
                                && isAssignable(typeBindings, typeBounds, lt, right));
            }
        }
        if (leftDim == rightDim && leftDim > 0 && rightDim > 0) {
            Type leftType = left.createType(leftDim - 1);
            Type rightType = right.createType(rightDim - 1);
            if (leftType instanceof ObjectType lt && rightType instanceof ObjectType rt) {
                return isAssignable(typeBindings, typeBounds, lt, rt);
            }
        }
        return matchesWildcardBound(typeBindings, left, leftUnbound);
    }

    private static boolean matchesWildcardBound(Map<String, TypeArgument> typeBindings, ObjectType left, Type leftUnbound) {
        if (leftUnbound instanceof GenericType gt) {
            TypeArgument typeArgument = typeBindings.get(gt.getName());
            return typeArgument instanceof WildcardSuperTypeArgument wsta && wsta.type().equals(left);
        }
        return false;
    }

    public synchronized boolean isAssignable(Map<String, TypeArgument> typeBindings, Map<String, BaseType> typeBounds, ObjectType left, ObjectType right) {
        return isAssignable(typeBindings, typeBounds, left, null, right);
    }

    public synchronized boolean isAssignable(Map<String, BaseType> typeBounds, ObjectType left, ObjectType right) {
        return isAssignable(Collections.emptyMap(), typeBounds, left, right);
    }

    public synchronized boolean isAssignable(ObjectType left, ObjectType right) {
        return isAssignable(Collections.emptyMap(), left, right);
    }

    public synchronized ObjectType searchSuperParameterizedType(long leftHashCode, String leftInternalTypeName, ObjectType right) {
        if (right.equals(TYPE_OBJECT)) {
            return null;
        }

        Long key = leftHashCode + right.hashCode();

        if (superParameterizedObjectTypes.containsKey(key)) {
            return superParameterizedObjectTypes.get(key);
        }

        String rightInternalTypeName = right.getInternalName();

        if (leftInternalTypeName.equals(rightInternalTypeName)) {
            superParameterizedObjectTypes.put(key, right);
            return right;
        }

        TypeTypes rightTypeTypes = makeTypeTypes(rightInternalTypeName);

        if (rightTypeTypes != null) {
            ObjectType match = searchBoundSuperType(leftHashCode, leftInternalTypeName, right, rightTypeTypes);
            if (match != null) {
                superParameterizedObjectTypes.put(key, match);
                return match;
            }
        }

        superParameterizedObjectTypes.put(key, null);
        return null;
    }

    private ObjectType searchBoundSuperType(long leftHashCode, String leftInternalTypeName, ObjectType right, TypeTypes rightTypeTypes) {
        BindTypesToTypesVisitor visitor = new BindTypesToTypesVisitor();
        visitor.setBindings(createTypeBindings(rightTypeTypes.getTypeParameters(), right.getTypeArguments()));
        // An unbound type variable of a raw type is erased, not bound to Object.
        visitor.setKeepingObjectTypeArguments(right.getTypeArguments() != null);
        if (rightTypeTypes.getSuperType() != null) {
            ObjectType match = searchBoundType(leftHashCode, leftInternalTypeName, visitor, rightTypeTypes.getSuperType());
            if (match != null) {
                return match;
            }
        }
        if (rightTypeTypes.getInterfaces() != null) {
            for (Type interfaze : rightTypeTypes.getInterfaces()) {
                ObjectType match = searchBoundType(leftHashCode, leftInternalTypeName, visitor, interfaze);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private ObjectType searchBoundType(long leftHashCode, String leftInternalTypeName, BindTypesToTypesVisitor visitor, Type type) {
        visitor.init();
        type.accept(visitor);
        return searchSuperParameterizedType(leftHashCode, leftInternalTypeName, (ObjectType) visitor.getType());
    }

    private static Map<String, TypeArgument> createTypeBindings(BaseTypeParameter typeParameters, BaseTypeArgument typeArguments) {
        if (typeParameters == null || typeArguments == null) {
            return Collections.emptyMap();
        }
        Map<String, TypeArgument> bindings = new HashMap<>();
        if (typeParameters.isList() && typeArguments.isTypeArgumentList()) {
            Iterator<TypeParameter> iteratorTypeParameter = typeParameters.iterator();
            Iterator<TypeArgument> iteratorTypeArgument = typeArguments.getTypeArgumentList().iterator();
            while (iteratorTypeParameter.hasNext()) {
                bindings.put(iteratorTypeParameter.next().getIdentifier(), iteratorTypeArgument.next());
            }
        } else {
            bindings.put(typeParameters.getFirst().getIdentifier(), typeArguments.getTypeArgumentFirst());
        }
        return bindings;
    }

    public synchronized boolean isRawTypeAssignable(ObjectType left, ObjectType right) {
        if (left == TYPE_UNDEFINED_OBJECT || left.equals(TYPE_OBJECT) || left.equals(right)) {
            return true;
        }
        if (left.getDimension() > 0 || right.getDimension() > 0) {
            return false;
        }
        String leftInternalName = left.getInternalName();
        String rightInternalName = right.getInternalName();
        return leftInternalName.equals(rightInternalName) || isRawTypeAssignable(leftInternalName.hashCode() * 31L, leftInternalName, rightInternalName);
    }

    private boolean isRawTypeAssignable(long leftHashCode, String leftInternalName, String rightInternalName) {
        if (StringConstants.JAVA_LANG_OBJECT.equals(rightInternalName)) {
            return false;
        }

        Long key = leftHashCode + rightInternalName.hashCode();

        if (assignableRawTypes.containsKey(key)) {
            return assignableRawTypes.get(key);
        }

        String[] superClassAndInterfaceNames = cache.hierarchy.get(rightInternalName);

        if (superClassAndInterfaceNames == null) {
            loadType(rightInternalName);
            superClassAndInterfaceNames = cache.hierarchy.get(rightInternalName);
        }

        if (superClassAndInterfaceNames != null) {
            for (String name : superClassAndInterfaceNames) {
                if (leftInternalName.equals(name)) {
                    assignableRawTypes.put(key, Boolean.TRUE);
                    return true;
                }
            }

            for (String name : superClassAndInterfaceNames) {
                if (isRawTypeAssignable(leftHashCode, leftInternalName, name)) {
                    assignableRawTypes.put(key, Boolean.TRUE);
                    return true;
                }
            }
        }

        assignableRawTypes.put(key, Boolean.FALSE);
        return false;
    }

    public synchronized TypeTypes makeTypeTypes(String internalTypeName) {
        CachedTypeTypes cached = cache.internalTypeNameToTypeTypes.get(internalTypeName);

        if (cached != null) {
            return cached.typeTypes();
        }

        TypeTypes typeTypes = null;

        try {
            if (loader.canLoad(internalTypeName)) {
                typeTypes = makeTypeTypes(internalTypeName, loader.load(internalTypeName));
            } else if (classPathLoader.canLoad(internalTypeName)) {
                typeTypes = makeTypeTypes(internalTypeName, classPathLoader.load(internalTypeName));
            }
            cache.internalTypeNameToTypeTypes.put(internalTypeName, new CachedTypeTypes(typeTypes));
        } catch (Exception e) {
            assert ExceptionUtil.printStackTrace(e);
        }

        return typeTypes;
    }

    private TypeTypes makeTypeTypes(String internalTypeName, byte[] data) throws IOException {
        if (data == null) {
            return null;
        }

        try (DataInputStream reader = new DataInputStream(new ByteArrayInputStream(data))) {
            Object[] constants = loadClassFile(internalTypeName, reader);

            // Skip fields
            skipMembers(reader);

            // Skip methods
            skipMembers(reader);

            // Load attributes
            String signature = null;
            int count = reader.readUnsignedShort();

            int attributeNameIndex;
            int attributeLength;
            for (int j=0; j<count; j++) {
                attributeNameIndex = reader.readUnsignedShort();
                attributeLength = reader.readInt();

                if (StringConstants.SIGNATURE_ATTRIBUTE_NAME.equals(constants[attributeNameIndex])) {
                    signature = (String)constants[reader.readUnsignedShort()];
                    break;
                }
                reader.skipBytes(attributeLength);
            }

            String[] superClassAndInterfaceNames = cache.hierarchy.get(internalTypeName);
            TypeTypes typeTypes = new TypeTypes();

            typeTypes.setThisType(makeFromInternalTypeName(internalTypeName));

            if (signature == null) {
                populateRawHierarchyTypes(superClassAndInterfaceNames, typeTypes);
            } else {
                populateClassSignatureTypes(signature, typeTypes);
            }

            return typeTypes;
        }
    }

    private void populateRawHierarchyTypes(String[] superClassAndInterfaceNames, TypeTypes typeTypes) {
        String superTypeName = superClassAndInterfaceNames[0];

        typeTypes.setSuperType(superTypeName == null ? null : makeFromInternalTypeName(superTypeName));

        switch (superClassAndInterfaceNames.length) {
            case 0, 1:
                break;
            case 2:
                typeTypes.setInterfaces(makeFromInternalTypeName(superClassAndInterfaceNames[1]));
                break;
            default:
                int length = superClassAndInterfaceNames.length;
                UnmodifiableTypes list = new UnmodifiableTypes(length-1);
                for (int i=1; i<length; i++) {
                    list.add(makeFromInternalTypeName(superClassAndInterfaceNames[i]));
                }
                typeTypes.setInterfaces(list);
                break;
        }
    }

    public synchronized void setFieldType(String internalTypeName, String fieldName, Type type) {
        String key = internalTypeName + ':' + fieldName;
        putInternalTypeNameFieldNameToType(key, type);
    }

    public synchronized Type makeFieldType(String internalTypeName, String fieldName, String descriptor) {
        Type type = loadFieldType(internalTypeName, fieldName, descriptor);

        if (type == null) {
            String key = internalTypeName + ':' + fieldName;
            type = makeFromSignature(descriptor);
            putInternalTypeNameFieldNameToType(key, type);
        }

        return type;
    }

    private Type loadFieldType(String internalTypeName, String fieldName, String descriptor) {
        String key = internalTypeName + ':' + fieldName;
        Type type = cache.internalTypeNameFieldNameToType.get(key);

        // Load fields
        if (type == null && cache.loaded.computeIfAbsent(internalTypeName, this::loadFieldsAndMethods)) {
            type = cache.internalTypeNameFieldNameToType.get(key);

            if (type == null) {
                type = loadInheritedFieldType(makeTypeTypes(internalTypeName), fieldName, descriptor);
            }

            if (type != null) {
                putInternalTypeNameFieldNameToType(key, type);
            }
        }

        return type;
    }

    private Type loadInheritedFieldType(TypeTypes typeTypes, String fieldName, String descriptor) {
        if (typeTypes == null) {
            return null;
        }
        if (typeTypes.getSuperType() != null) {
            Type type = loadFieldType(typeTypes.getSuperType(), fieldName, descriptor);
            if (type != null) {
                return type;
            }
        }
        if (typeTypes.getInterfaces() != null) {
            for (Type interfaze : typeTypes.getInterfaces()) {
                Type type = loadFieldType((ObjectType) interfaze, fieldName, descriptor);
                if (type != null) {
                    return type;
                }
            }
        }
        return null;
    }

    private Type loadFieldType(ObjectType objectType, String fieldName, String descriptor) {
        String internalTypeName = objectType.getInternalName();
        BaseTypeArgument typeArguments = objectType.getTypeArguments();
        Type type = loadFieldType(internalTypeName, fieldName, descriptor);

        if (type != null && typeArguments != null) {
            TypeTypes typeTypes = makeTypeTypes(internalTypeName);

            if (typeTypes != null && typeTypes.getTypeParameters() != null) {
                BindTypesToTypesVisitor bindTypesToTypesVisitor = new BindTypesToTypesVisitor();
                Map<String, TypeArgument> bindings = createTypeBindings(typeTypes.getTypeParameters(), typeArguments);

                bindTypesToTypesVisitor.setBindings(bindings);

                bindTypesToTypesVisitor.init();
                type.accept(bindTypesToTypesVisitor);
                type = (Type) bindTypesToTypesVisitor.getType();
            }
        }

        return type;
    }

    public synchronized void setMethodReturnedType(String internalTypeName, String methodName, String descriptor, Type type) {
        makeMethodTypes(internalTypeName, methodName, descriptor).setReturnedType(type);
    }

    public synchronized MethodTypes makeMethodTypes(String internalTypeName, String methodName, String descriptor) {
        MethodTypes methodTypes = loadMethodTypes(internalTypeName, methodName, descriptor);

        if (methodTypes == null) {
            String key = internalTypeName + ':' + methodName + descriptor;
            methodTypes = parseMethodSignature(internalTypeName, methodName, descriptor, null);
            cache.internalTypeNameMethodNameDescriptorToMethodTypes.put(key, methodTypes);
        }

        return methodTypes;
    }

    private MethodTypes loadMethodTypes(String internalTypeName, String methodName, String descriptor) {
        String key = internalTypeName + ':' + methodName + descriptor;
        MethodTypes methodTypes = cache.internalTypeNameMethodNameDescriptorToMethodTypes.get(key);

        // Load method
        if (methodTypes == null && cache.loaded.computeIfAbsent(internalTypeName, this::loadFieldsAndMethods)) {
            methodTypes = cache.internalTypeNameMethodNameDescriptorToMethodTypes.get(key);

            if (methodTypes == null) {
                methodTypes = loadInheritedMethodTypes(makeTypeTypes(internalTypeName), methodName, descriptor);
            }

            if (methodTypes != null) {
                cache.internalTypeNameMethodNameDescriptorToMethodTypes.put(key, methodTypes);
            }
        }

        return methodTypes;
    }

    private MethodTypes loadInheritedMethodTypes(TypeTypes typeTypes, String methodName, String descriptor) {
        if (typeTypes == null) {
            return null;
        }
        if (typeTypes.getSuperType() != null) {
            MethodTypes methodTypes = loadMethodTypes(typeTypes.getSuperType(), methodName, descriptor);
            if (methodTypes != null) {
                return methodTypes;
            }
        }
        if (typeTypes.getInterfaces() != null) {
            for (Type interfaze : typeTypes.getInterfaces()) {
                MethodTypes methodTypes = loadMethodTypes((ObjectType) interfaze, methodName, descriptor);
                if (methodTypes != null) {
                    return methodTypes;
                }
            }
        }
        return null;
    }

    private MethodTypes loadMethodTypes(ObjectType objectType, String methodName, String descriptor) {
        String internalTypeName = objectType.getInternalName();
        BaseTypeArgument typeArguments = objectType.getTypeArguments();
        MethodTypes methodTypes = loadMethodTypes(internalTypeName, methodName, descriptor);

        if (methodTypes != null && typeArguments != null) {
            TypeTypes typeTypes = makeTypeTypes(internalTypeName);

            if (typeTypes != null && typeTypes.getTypeParameters() != null) {
                BindTypesToTypesVisitor bindTypesToTypesVisitor = new BindTypesToTypesVisitor();
                Map<String, TypeArgument> bindings = createTypeBindings(typeTypes.getTypeParameters(), typeArguments);
                MethodTypes newMethodTypes = new MethodTypes();

                bindTypesToTypesVisitor.setBindings(bindings);

                if (methodTypes.getParameterTypes() == null) {
                    newMethodTypes.setParameterTypes(null);
                } else {
                    bindTypesToTypesVisitor.init();
                    methodTypes.getParameterTypes().accept(bindTypesToTypesVisitor);
                    BaseType baseType = bindTypesToTypesVisitor.getType();

                    if (baseType.isList() && baseType.isTypes()) {
                        baseType = new UnmodifiableTypes(baseType.getList());
                    }

                    newMethodTypes.setParameterTypes(baseType);
                }

                bindTypesToTypesVisitor.init();
                methodTypes.getReturnedType().accept(bindTypesToTypesVisitor);
                newMethodTypes.setReturnedType((Type)bindTypesToTypesVisitor.getType());

                newMethodTypes.setTypeParameters(null);
                newMethodTypes.setExceptionTypes(methodTypes.getExceptionTypes());

                methodTypes = newMethodTypes;
            }
        }

        return methodTypes;
    }

    private ObjectType loadType(String internalTypeName) {
        ObjectType ot = cache.internalTypeNameToObjectType.get(internalTypeName);

        if (ot == null) {
            try {
                if (loader.canLoad(internalTypeName)) {
                    ot = loadType(internalTypeName, loader.load(internalTypeName));
                } else if (classPathLoader.canLoad(internalTypeName)) {
                    ot = loadType(internalTypeName, classPathLoader.load(internalTypeName));
                }
                cache.internalTypeNameToObjectType.put(internalTypeName, Optional.ofNullable(ot).orElse(TYPE_UNDEFINED_OBJECT));
            } catch (Exception e) {
                assert ExceptionUtil.printStackTrace(e);
            }
        }

        return ot;
    }

    private ObjectType loadType(String internalTypeName, byte[] data) throws IOException {

        try (DataInputStream reader = new DataInputStream(new ByteArrayInputStream(data))) {
            Object[] constants = loadClassFile(internalTypeName, reader);

            // Skip fields
            skipMembers(reader);

            // Skip methods
            skipMembers(reader);

            Set<String> innerTypeNames = new HashSet<>();
            String outerTypeName = readOuterTypeName(reader, constants, internalTypeName, innerTypeNames);
            ObjectType outerObjectType = null;
            if (outerTypeName != null) {
                outerObjectType = loadType(outerTypeName);
            }

            if (outerObjectType == null) {
                int lastSlash = internalTypeName.lastIndexOf('/');
                String qualifiedName = internalTypeName.replace('/', '.');
                String name = qualifiedName.substring(lastSlash + 1);

                return new ObjectType(internalTypeName, qualifiedName, name, innerTypeNames);
            }
            int index;

            if (outerTypeName != null && internalTypeName.length() > outerTypeName.length() + 1) {
                index = outerTypeName.length();
            } else {
                index = internalTypeName.lastIndexOf('$');
            }

            String innerName = internalTypeName.substring(index + 1);

            if (Character.isDigit(innerName.charAt(0))) {
                return new InnerObjectType(internalTypeName, null, extractLocalClassName(innerName), innerTypeNames, outerObjectType);
            }
            String qualifiedName = outerObjectType.getQualifiedName() + '.' + innerName;
            return new InnerObjectType(internalTypeName, qualifiedName, innerName, innerTypeNames, outerObjectType);
        }
    }

    private static String readOuterTypeName(DataInput reader, Object[] constants, String internalTypeName,
            Set<String> innerTypeNames) throws IOException {
        int count = reader.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            int attributeNameIndex = reader.readUnsignedShort();
            int attributeLength = reader.readInt();
            if ("InnerClasses".equals(constants[attributeNameIndex])) {
                return readInnerClasses(reader, constants, internalTypeName, innerTypeNames);
            }
            reader.skipBytes(attributeLength);
        }
        return null;
    }

    private static String readInnerClasses(DataInput reader, Object[] constants, String internalTypeName,
            Set<String> innerTypeNames) throws IOException {
        int innerClassesCount = reader.readUnsignedShort();
        for (int j = 0; j < innerClassesCount; j++) {
            int innerTypeIndex = reader.readUnsignedShort();
            int outerTypeIndex = reader.readUnsignedShort();
            reader.skipBytes(2 * 2);
            String innerTypeName = (String) constants[(Integer) constants[innerTypeIndex]];
            innerTypeNames.add(innerTypeName);
            if (innerTypeName.equals(internalTypeName)) {
                if (outerTypeIndex != 0) {
                    return (String) constants[(Integer) constants[outerTypeIndex]];
                }
                int lastDollar = internalTypeName.lastIndexOf('$');
                if (lastDollar != -1) {
                    return internalTypeName.substring(0, lastDollar);
                }
                return null;
            }
        }
        return null;
    }

    public synchronized boolean loadFieldsAndMethods(String internalTypeName) {
        try {
            if (loader.canLoad(internalTypeName)) {
                loadFieldsAndMethods(internalTypeName, loader.load(internalTypeName));
                return true;
            }
            if (classPathLoader.canLoad(internalTypeName)) {
                loadFieldsAndMethods(internalTypeName, classPathLoader.load(internalTypeName));
                return true;
            }
        } catch (Exception e) {
            assert ExceptionUtil.printStackTrace(e);
        }

        return false;
    }

    private void loadFieldsAndMethods(String internalTypeName, byte[] data) throws IOException {
        if (data != null) {
            try (DataInputStream reader = new DataInputStream(new ByteArrayInputStream(data))) {
                Object[] constants = loadClassFile(internalTypeName, reader);
                loadFields(internalTypeName, reader, constants);
                loadMethods(internalTypeName, reader, constants);
            }
        }
    }

    private void loadFields(String internalTypeName, DataInput reader, Object[] constants) throws IOException {
        int count = reader.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            reader.skipBytes(2);
            String name = (String) constants[reader.readUnsignedShort()];
            String descriptor = (String) constants[reader.readUnsignedShort()];
            String signature = readFieldSignature(reader, constants);
            String key = internalTypeName + ':' + name;
            putInternalTypeNameFieldNameToType(key, makeFromSignature(Optional.ofNullable(signature).orElse(descriptor)));
        }
    }

    private static String readFieldSignature(DataInput reader, Object[] constants) throws IOException {
        String signature = null;
        int attributeCount = reader.readUnsignedShort();
        for (int j = 0; j < attributeCount; j++) {
            int attributeNameIndex = reader.readUnsignedShort();
            int attributeLength = reader.readInt();
            if (StringConstants.SIGNATURE_ATTRIBUTE_NAME.equals(constants[attributeNameIndex])) {
                signature = (String) constants[reader.readUnsignedShort()];
            } else {
                reader.skipBytes(attributeLength);
            }
        }
        return signature;
    }

    private void loadMethods(String internalTypeName, DataInput reader, Object[] constants) throws IOException {
        int count = reader.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            loadMethod(internalTypeName, reader, constants);
        }
    }

    private void loadMethod(String internalTypeName, DataInput reader, Object[] constants) throws IOException {
        int accessFlags = reader.readUnsignedShort();
        String name = (String) constants[reader.readUnsignedShort()];
        String descriptor = (String) constants[reader.readUnsignedShort()];
        MethodAttributes attributes = readMethodAttributes(reader, constants);
        MethodTypes methodTypes = parseMethodSignature(internalTypeName, name, descriptor,
                attributes.signature(), Optional.ofNullable(attributes.exceptionTypeNames()).map(names -> names.toArray(String[]::new)).orElse(null));
        // Methods with the same signature share one cached MethodTypes: copy it before setting the flags.
        methodTypes = methodTypes.withAccessFlags(accessFlags);
        if ((accessFlags & Const.ACC_SYNTHETIC) == 0) {
            registerMethodTypes(internalTypeName, name, descriptor, accessFlags, methodTypes);
        }
    }

    private static MethodAttributes readMethodAttributes(DataInput reader, Object[] constants) throws IOException {
        String signature = null;
        List<String> exceptionTypeNames = null;
        int attributeCount = reader.readUnsignedShort();
        for (int j = 0; j < attributeCount; j++) {
            int attributeNameIndex = reader.readUnsignedShort();
            int attributeLength = reader.readInt();
            String name = (String) constants[attributeNameIndex];
            switch (name) {
                case StringConstants.SIGNATURE_ATTRIBUTE_NAME:
                    signature = (String) constants[reader.readUnsignedShort()];
                    break;
                case "Exceptions":
                    List<String> names = readExceptionTypeNames(reader, constants);
                    if (!names.isEmpty()) {
                        exceptionTypeNames = names;
                    }
                    break;
                default:
                    reader.skipBytes(attributeLength);
                    break;
            }
        }
        return new MethodAttributes(signature, exceptionTypeNames);
    }

    private static List<String> readExceptionTypeNames(DataInput reader, Object[] constants) throws IOException {
        int exceptionCount = reader.readUnsignedShort();
        List<String> exceptionTypeNames = new ArrayList<>(exceptionCount);
        for (int k = 0; k < exceptionCount; k++) {
            int exceptionClassIndex = reader.readUnsignedShort();
            exceptionTypeNames.add((String) constants[(Integer) constants[exceptionClassIndex]]);
        }
        return exceptionTypeNames;
    }

    /** The result of a class lookup, which is cached even when the class is not found */
    private record CachedTypeTypes(TypeTypes typeTypes) {
    }

    private record MethodAttributes(String signature, List<String> exceptionTypeNames) {
    }

    private void registerMethodTypes(String internalTypeName, String name, String descriptor, int accessFlags, MethodTypes methodTypes) {
        String key = internalTypeName + ':' + name + descriptor;
        cache.internalTypeNameMethodNameDescriptorToMethodTypes.put(key, methodTypes);

        int parameterCount = methodTypes.getParameterTypes() == null ? 0 : methodTypes.getParameterTypes().size();
        key = internalTypeName + ':' + name + ':' + parameterCount;

        if (parameterCount > 0) {
            cache.internalTypeNameMethodNameParameterCountToDeclaredParameterTypes.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(methodTypes.getParameterTypes());
            if ((accessFlags & Const.ACC_STATIC) != 0) {
                cache.internalTypeNameMethodNameParameterCountToStaticParameterTypes.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(methodTypes.getParameterTypes());
            }
        } else {
            cache.internalTypeNameMethodNameParameterCountToDeclaredParameterTypes.computeIfAbsent(key, k -> Collections.emptySet());
        }
    }

    private void putInternalTypeNameFieldNameToType(String key, Type value) {
        // An unreadable signature gives no type, and a ConcurrentHashMap holds no null value
        if (value == null) {
            cache.internalTypeNameFieldNameToType.remove(key);
        } else {
            cache.internalTypeNameFieldNameToType.put(key, value);
        }
    }

    private Object[] loadClassFile(String internalTypeName, DataInput reader) throws IOException {
        int magic = reader.readInt();

        if (magic != CoreConstants.JAVA_MAGIC_NUMBER) {
            throw new ClassFormatException("Invalid CLASS file");
        }

        // Skip 'minorVersion', 'majorVersion'
        reader.skipBytes(2 * 2);

        Object[] constants = loadConstants(reader);

        // Skip 'accessFlags' & 'thisClassIndex'
        reader.skipBytes(2 * 2);

        // Load super class name
        int superClassIndex = reader.readUnsignedShort();
        String superClassName;

        if (superClassIndex == 0) {
            superClassName = null;
        } else {
            superClassName = readConstantClassName(constants, superClassIndex);
        }

        // Load interface names
        int count = reader.readUnsignedShort();
        String[] superClassAndInterfaceNames = new String[count + 1];

        superClassAndInterfaceNames[0] = superClassName;

        for (int i = 1; i <= count; i++) {
            superClassAndInterfaceNames[i] = readConstantClassName(constants, reader.readUnsignedShort());
        }

        cache.hierarchy.put(internalTypeName, superClassAndInterfaceNames);

        return constants;
    }

    private static String readConstantClassName(Object[] constants, int index) {
        if (index <= 0 || index >= constants.length || !(constants[index] instanceof Integer nameIndex)) {
            throw new ClassFormatException("Invalid class constant pool index: " + index);
        }
        if (nameIndex <= 0 || nameIndex >= constants.length
                || !(constants[nameIndex] instanceof String name)) {
            throw new ClassFormatException("Invalid class name constant pool index: " + nameIndex);
        }
        return name;
    }

    private static void skipMembers(DataInput reader) throws IOException {
        int count = reader.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            // skip 'accessFlags', 'nameIndex', 'descriptorIndex'
            reader.skipBytes(3 * 2);
            skipAttributes(reader);
        }
    }

    private static Object[] loadConstants(DataInput reader) throws IOException {
        int count = reader.readUnsignedShort();

        if (count == 0) {
            throw new ClassFormatException("Zero-length constant pool");
        }

        Object[] constants = new Object[count];

        int tag;
        int i = 1;
        while (i < count) {
            tag = reader.readByte();
            switch (tag) {
                case CONSTANT_Utf8 -> constants[i] = reader.readUTF();
                case CONSTANT_Class -> constants[i] = Integer.valueOf(reader.readUnsignedShort());
                case CONSTANT_String, CONSTANT_MethodType, CONSTANT_Module, CONSTANT_Package -> reader.skipBytes(2);
                case CONSTANT_MethodHandle -> reader.skipBytes(3);
                case CONSTANT_Integer, CONSTANT_Float, CONSTANT_Fieldref, CONSTANT_Methodref, CONSTANT_InterfaceMethodref, CONSTANT_NameAndType, CONSTANT_Dynamic, CONSTANT_InvokeDynamic -> reader.skipBytes(4);
                case CONSTANT_Long, CONSTANT_Double -> {
                    reader.skipBytes(8);
                    i++;
                }
                default -> throw new ClassFormatException("Invalid constant pool entry");
            }
            i++;
        }

        return constants;
    }

    private static void skipAttributes(DataInput reader) throws IOException {
        int count = reader.readUnsignedShort();

        int attributeLength;
        for (int i = 0; i < count; i++) {
            // skip 'attributeNameIndex'
            reader.skipBytes(2);

            attributeLength = reader.readInt();

            reader.skipBytes(attributeLength);
        }
    }

    static class SignatureReader {
        private final String signature;
        private final char[] array;
        private final int length;
        int index;

        public SignatureReader(String signature) {
            this(signature, 0);
        }

        public SignatureReader(String signature, int index) {
            this.signature = signature;
            this.array = signature.toCharArray();
            this.length = array.length;
            this.index = index;
        }

        public synchronized char read() {
            return array[index++];
        }

        public synchronized boolean nextEqualsTo(char c) {
            return index < length && array[index] == c;
        }

        public synchronized boolean search(char c) {

            for (int i=index; i<array.length; i++) {
                if (array[i] == c) {
                    index = i;
                    return true;
                }
            }

            return false;
        }

        public synchronized char searchEndMarker() {

            char c;
            while (index < array.length) {
                c = array[index];

                if (c == ';' || c == '<' || c == '.') {
                    return c;
                }

                index++;
            }

            return 0;
        }

        public synchronized boolean available() {
            return index < length;
        }

        public synchronized String substring(int beginIndex) {
            return new String(array, beginIndex, index-beginIndex);
        }

        @Override
        public synchronized String toString() {
            return "SignatureReader{index=" + index + ", nextChars=" + new String(array, index, length-index) + "}";
        }
    }

    public synchronized int matchCount(String internalTypeName, String name, int parameterCount, boolean constructor) {
        String suffixKey = ":" + name + ':' + parameterCount;
        return getSetOfParameterTypes(internalTypeName, suffixKey, constructor).size();
    }

    public synchronized int matchCount(Map<String, TypeArgument> typeBindings, Map<String, BaseType> typeBounds, String internalTypeName, String name, BaseExpression parameters, boolean constructor) {
        int parameterCount = parameters.size();

        String suffixKey = ":" + name + ':' + parameterCount;
        Set<BaseType> setOfParameterTypes = getSetOfParameterTypes(internalTypeName, suffixKey, constructor);

        if (parameterCount == 0 || setOfParameterTypes.size() <= 1 || parameters instanceof LambdaIdentifiersExpression) {
            return setOfParameterTypes.size();
        }
        int counter = 0;

        for (BaseType parameterTypes : setOfParameterTypes) {
            if (match(typeBindings, typeBounds, parameterTypes, parameters)) {
                counter++;
            }
        }

        return counter;
    }

    /** The static methods of an interface are not inherited by the types which implement it */
    private Set<BaseType> inheritableParameterTypes(String interfaceInternalName, String suffixKey) {
        Set<BaseType> inheritable = new HashSet<>(getSetOfParameterTypes(interfaceInternalName, suffixKey, false));
        Set<BaseType> staticTypes = cache.internalTypeNameMethodNameParameterCountToStaticParameterTypes.get(interfaceInternalName + suffixKey);

        if (staticTypes != null) {
            inheritable.removeAll(staticTypes);
        }
        return inheritable;
    }

    @SuppressWarnings("all")
    private Set<BaseType> getSetOfParameterTypes(String internalTypeName, String suffixKey, boolean constructor) {
        String key = internalTypeName + suffixKey;
        Set<BaseType> setOfParameterTypes = cache.internalTypeNameMethodNameParameterCountToParameterTypes.get(key);

        if (setOfParameterTypes == null) {
            setOfParameterTypes = new HashSet<>();

            if (!constructor) {
                TypeTypes typeTypes = makeTypeTypes(internalTypeName);

                if (typeTypes != null) {
                    if (typeTypes.getSuperType() != null) {
                        setOfParameterTypes.addAll(getSetOfParameterTypes(typeTypes.getSuperType().getInternalName(), suffixKey, constructor));
                    }
                    if (typeTypes.getInterfaces() != null) {
                        for (Type interfaceType : typeTypes.getInterfaces()) {
                            setOfParameterTypes.addAll(inheritableParameterTypes(interfaceType.getInternalName(), suffixKey));
                        }
                    }
                }
            }

            // Wait for the class to be completely registered: another instance may still be adding its methods
            if (cache.loaded.computeIfAbsent(internalTypeName, this::loadFieldsAndMethods)) {
                Set<BaseType> declaredParameterTypes = cache.internalTypeNameMethodNameParameterCountToDeclaredParameterTypes.get(key);

                if (declaredParameterTypes != null) {
                    setOfParameterTypes.addAll(declaredParameterTypes);
                }
            }

            cache.internalTypeNameMethodNameParameterCountToParameterTypes.put(key, setOfParameterTypes);
        }

        return setOfParameterTypes;
    }

    private boolean match(Map<String, TypeArgument> typeBindings, Map<String, BaseType> typeBounds, BaseType parameterTypes, BaseExpression parameters) {
        if (parameterTypes.size() != parameters.size()) {
            return false;
        }

        switch (parameterTypes.size()) {
            case 0:
                return true;
            case 1:
                return match(typeBindings, typeBounds, parameterTypes.getFirst(), parameters.getFirst().getType());
            default:
                Iterator<Expression> iteratorExpression = parameters.getList().iterator();

                for (Type element : parameterTypes.getList()) {
                    if (!match(typeBindings, typeBounds, element, iteratorExpression.next().getType())) {
                        return false;
                    }
                }

                return true;
        }
    }

    boolean match(Map<String, TypeArgument> typeBindings, Map<String, BaseType> typeBounds, Type leftType, Type rightType) {
        if (ObjectType.TYPE_OBJECT.equals(leftType) || leftType.equals(rightType)) {
            return true;
        }

        if (leftType.isPrimitiveType() && rightType.isPrimitiveType()) {
            int flags = ((PrimitiveType)leftType).getFlags() | ((PrimitiveType)rightType).getFlags();
            return flags != 0;
        }

        if (!(rightType instanceof ObjectType otRight)) {
            return false;
        }
        if (leftType instanceof ObjectType otLeft) {
            return isAssignable(typeBindings, typeBounds, otLeft, otRight);
        }
        if (leftType instanceof GenericType gt) {
            return matchesGenericBound(typeBounds, gt, otRight);
        }
        return false;
    }

    private boolean matchesGenericBound(Map<String, BaseType> typeBounds, GenericType gt, ObjectType otRight) {
        if (otRight != ObjectType.TYPE_UNDEFINED_OBJECT && gt.getDimension() > otRight.getDimension()) {
            // 'E[]' accepts no argument which is not an array
            return false;
        }
        BaseType boundType = typeBounds.get(gt.getName());
        return boundType instanceof ObjectType ot && isAssignable(ot, otRight);
    }

    public static class TypeTypes {

        private ObjectType thisType;
        private BaseTypeParameter typeParameters;
        private ObjectType superType;
        private BaseType interfaces;

        public BaseTypeParameter getTypeParameters() {
            return typeParameters;
        }

        private void setTypeParameters(BaseTypeParameter typeParameters) {
            this.typeParameters = typeParameters;
        }

        public ObjectType getThisType() {
            return thisType;
        }

        private void setThisType(ObjectType thisType) {
            this.thisType = thisType;
        }

        public BaseType getInterfaces() {
            return interfaces;
        }

        private void setInterfaces(BaseType interfaces) {
            this.interfaces = interfaces;
        }


        public ObjectType getSuperType() {
            return superType;
        }

        private void setSuperType(ObjectType superType) {
            this.superType = superType;
        }
    }

    public static class MethodTypes {

        private BaseTypeParameter typeParameters;
        private BaseType parameterTypes;
        private Type returnedType;
        private BaseType exceptionTypes;
        private int accessFlags;

        public boolean isVarArgs() {
            return (accessFlags & Const.ACC_VARARGS) != 0;
        }

        public int getAccessFlags() {
            return accessFlags;
        }

        /** @return a copy with the given access flags (the instance may be shared by methods with the same signature) */
        MethodTypes withAccessFlags(int flags) {
            MethodTypes copy = new MethodTypes();
            copy.typeParameters = typeParameters;
            copy.parameterTypes = parameterTypes;
            copy.returnedType = returnedType;
            copy.exceptionTypes = exceptionTypes;
            copy.accessFlags = flags;
            return copy;
        }

        public void setAccessFlags(int accessFlags) {
            this.accessFlags = accessFlags;
        }

        public BaseType getParameterTypes() {
            return parameterTypes;
        }

        void setParameterTypes(BaseType parameterTypes) {
            this.parameterTypes = parameterTypes;
        }

        public Type getReturnedType() {
            return returnedType;
        }

        void setReturnedType(Type returnedType) {
            this.returnedType = returnedType;
        }

        public BaseType getExceptionTypes() {
            return exceptionTypes;
        }

        void setExceptionTypes(BaseType exceptionTypes) {
            this.exceptionTypes = exceptionTypes;
        }

        public BaseTypeParameter getTypeParameters() {
            return typeParameters;
        }

        private void setTypeParameters(BaseTypeParameter typeParameters) {
            this.typeParameters = typeParameters;
        }

        public void handlePolymorphicSignature(String typeName, String name) {
            if (!"java/lang/invoke/MethodHandle".equals(typeName) && !"java/lang/invoke/VarHandle".equals(typeName)) {
                return;
            }
            try {
                String fullyQualifiedName = typeName.replace('/', '.');
                Class<?> clazz = Class.forName(fullyQualifiedName);
                for (java.lang.reflect.Method method : clazz.getMethods()) {
                    if (method.getName().equals(name)) {
                        applyPolymorphicAnnotations(method);
                    }
                }
            } catch (SecurityException | ClassNotFoundException e) {
                assert ExceptionUtil.printStackTrace(e);
            }
        }

        private void applyPolymorphicAnnotations(java.lang.reflect.Method method) {
            for (Annotation annotation : method.getAnnotations()) {
                if (annotation.annotationType().getSimpleName().contains("PolymorphicSignature")) {
                    setReturnedType(new GenericType("XXX"));
                }
            }
        }
    }
}
