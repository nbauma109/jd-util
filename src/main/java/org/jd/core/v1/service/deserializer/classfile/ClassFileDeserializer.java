/*
 * Copyright (c) 2008, 2019 Emmanuel Dupuy.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */
package org.jd.core.v1.service.deserializer.classfile;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.InnerClass;
import org.apache.bcel.classfile.InnerClasses;
import org.apache.bcel.classfile.JavaClass;
import org.apache.commons.lang3.Validate;
import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.model.classfile.ClassFile;
import org.jd.core.v1.util.DefaultList;

import java.io.IOException;

import static org.apache.bcel.Const.ACC_SYNTHETIC;

public final class ClassFileDeserializer {

    public ClassFile loadClassFile(Loader loader, String internalTypeName) throws IOException {
        Validate.isTrue(loader.canLoad(internalTypeName), "Class %s could not be loaded", internalTypeName);

        return Validate.notNull(readClassFile(loader, internalTypeName, false),
                "Class %s could not be loaded", internalTypeName);
    }

    /**
     * Loads the same class model, optionally without inner classes.
     * Returns null for a missing class, allowing hierarchy lookups to be optional.
     */
    public ClassFile loadClassFile(Loader loader, String internalTypeName, boolean skipInnerClasses) throws IOException {
        return loader.canLoad(internalTypeName) ? readClassFile(loader, internalTypeName, skipInnerClasses) : null;
    }

    private ClassFile readClassFile(Loader loader, String internalTypeName, boolean skipInnerClasses) throws IOException {
        JavaClass javaClass = ClassFileReader.loadForDecompilation(loader, internalTypeName);
        if (javaClass == null) {
            return null;
        }
        ClassFile classFile = new ClassFile(javaClass);
        if (!skipInnerClasses) {
            loadInnerClasses(loader, internalTypeName, classFile);
        }
        return classFile;
    }

    private void loadInnerClasses(Loader loader, String internalTypeName, ClassFile classFile) throws IOException {
        InnerClasses innerClasses = classFile.getAttribute(Const.ATTR_INNER_CLASSES);
        if (innerClasses == null) {
            return;
        }

        // Resolve inner classes in the same multi-release directory, with fallback to the base entry.
        int versionedEnd = 0;
        if (internalTypeName.startsWith("META-INF/versions/")) {
            versionedEnd = internalTypeName.indexOf('/', "META-INF/versions/".length()) + 1;
        }
        String versionPrefix = internalTypeName.substring(0, versionedEnd);
        String baseInternalTypeName = internalTypeName.substring(versionedEnd);
        boolean suffixed = baseInternalTypeName.endsWith(".class");
        if (suffixed) {
            baseInternalTypeName = baseInternalTypeName.substring(0, baseInternalTypeName.length() - 6);
        }
        DefaultList<ClassFile> innerClassFiles = new DefaultList<>();
        for (InnerClass innerClass : innerClasses.getInnerClasses()) {
            ClassFile loaded = loadInnerClass(loader, classFile, innerClass, baseInternalTypeName, versionPrefix, suffixed);
            if (loaded != null) {
                innerClassFiles.add(loaded);
            }
        }
        if (!innerClassFiles.isEmpty()) {
            classFile.setInnerClassFiles(innerClassFiles);
        }
    }

    private ClassFile loadInnerClass(Loader loader, ClassFile classFile, InnerClass innerClass,
            String baseInternalTypeName, String versionPrefix, boolean suffixed) throws IOException {
        ConstantPool constantPool = classFile.getConstantPool();
        String innerTypeName = constantPool.getConstantString(innerClass.getInnerClassIndex(), Const.CONSTANT_Class);
        String outerTypeName = null;
        if (innerClass.getOuterClassIndex() != 0) {
            outerTypeName = constantPool.getConstantString(innerClass.getOuterClassIndex(), Const.CONSTANT_Class);
        }
        String innerTypePrefix = baseInternalTypeName + '$';
        if (baseInternalTypeName.equals(innerTypeName)
                || (!baseInternalTypeName.equals(outerTypeName) && !innerTypeName.startsWith(innerTypePrefix))) {
            return null;
        }
        String innerLookupKey = findLookupKey(loader, versionPrefix + innerTypeName, suffixed);
        if (innerLookupKey == null && !versionPrefix.isEmpty()) {
            innerLookupKey = findLookupKey(loader, innerTypeName, suffixed);
        }
        if (innerLookupKey == null) {
            return null;
        }
        ClassFile innerClassFile = readClassFile(loader, innerLookupKey, false);
        if (innerClassFile == null) {
            return null;
        }
        int flags = innerClass.getInnerAccessFlags();
        int length = innerTypeName.indexOf('$') + 1;
        if (innerTypeName.startsWith(innerTypePrefix)) {
            length = baseInternalTypeName.length() + 1;
        }
        if (Character.isDigit(innerTypeName.charAt(length))) {
            flags |= ACC_SYNTHETIC;
        }
        innerClassFile.setAccessFlags(flags);
        innerClassFile.setOuterClassFile(classFile);
        return innerClassFile;
    }

    private static String findLookupKey(Loader loader, String name, boolean suffixed) {
        String preferred = suffixed ? name + ".class" : name;
        if (loader.canLoad(preferred)) {
            return preferred;
        }
        String alternate = suffixed ? name : name + ".class";
        return loader.canLoad(alternate) ? alternate : null;
    }
}

