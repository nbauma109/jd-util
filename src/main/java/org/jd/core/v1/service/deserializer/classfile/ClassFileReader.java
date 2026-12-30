/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109).
 * This project is distributed under the GPLv3 license.
 */
package org.jd.core.v1.service.deserializer.classfile;

import org.apache.bcel.classfile.AnnotationDefault;
import org.apache.bcel.classfile.Annotations;
import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.ClassParser;
import org.apache.bcel.classfile.Code;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.Field;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.classfile.ParameterAnnotations;
import org.apache.bcel.classfile.Record;
import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.util.StringConstants;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import jd.core.process.analyzer.instruction.bytecode.util.ByteCodeUtil;

/**
 * Shared BCEL class reader for both decompilers and their type resolution.
 * A loader represents a stable class source. Its cache is reclaimed with the loader.
 * Never expose the cached BCEL model: decompilation mutates code, attributes and flags.
 */
public final class ClassFileReader {

    private static final Map<Object, Map<String, JavaClass>> CACHES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ClassFileReader() {
    }

    /**
     * Returns an independent class model, or null if the loader returns no bytes.
     * The optional .class suffix is an alias; multi-release entry prefixes are not.
     * Concurrent requests for an entry share its successful parse.
     */
    public static JavaClass load(Loader loader, String entry) throws IOException {
        String key = entry.endsWith(StringConstants.CLASS_FILE_SUFFIX)
                ? entry.substring(0, entry.length() - StringConstants.CLASS_FILE_SUFFIX.length()) : entry;
        Map<String, JavaClass> cache = CACHES.computeIfAbsent(loader.getClassFileCacheKey(), ignored -> new ConcurrentHashMap<>());
        try {
            JavaClass parsed = cache.computeIfAbsent(key, ignored -> {
                try {
                    byte[] bytes = loader.load(entry);
                    if (bytes == null) {
                        return null;
                    }
                    // BCEL need not buffer a stream backed by an in-memory byte array.
                    try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
                        return new ClassParser(input, key).parse();
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            return parsed == null ? null : copy(parsed);
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static JavaClass copy(JavaClass parsed) throws IOException {
        JavaClass copy = parsed.copy();
        ConstantPool constantPool = copy.getConstantPool();
        detachAttributes(copy.getAttributes(), constantPool);
        for (Field field : copy.getFields()) {
            detachAttributes(field.getAttributes(), constantPool);
        }
        for (Method method : copy.getMethods()) {
            detachAttributes(method.getAttributes(), constantPool);
            Code code = method.getCode();
            if (code != null) {
                detachAttributes(code.getAttributes(), constantPool);
            }
        }
        return copy;
    }

    /**
     * BCEL's JavaClass.copy() clones these attributes only shallowly. Rebuild just the
     * affected attribute against the private constant pool, not the whole class.
     */
    private static void detachAttributes(Attribute[] attributes, ConstantPool constantPool) throws IOException {
        for (int i = 0; i < attributes.length; i++) {
            Attribute attribute = attributes[i];
            if (attribute instanceof Annotations || attribute instanceof ParameterAnnotations
                    || attribute instanceof AnnotationDefault || attribute instanceof Record) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (DataOutputStream output = new DataOutputStream(bytes)) {
                    attribute.dump(output);
                }
                try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                    attributes[i] = Attribute.readAttribute(input, constantPool);
                }
            }
        }
    }

    /** Both decompilers need the same bytecode cleanup, on their private models. */
    public static JavaClass loadForDecompilation(Loader loader, String entry) throws IOException {
        JavaClass javaClass = load(loader, entry);
        if (javaClass != null) {
            for (Method method : javaClass.getMethods()) {
                Code code = method.getCode();
                if (code != null) {
                    ByteCodeUtil.cleanUpByteCode(code.getCode());
                }
            }
        }
        return javaClass;
    }
}
