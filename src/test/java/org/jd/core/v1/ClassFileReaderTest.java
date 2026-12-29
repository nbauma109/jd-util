package org.jd.core.v1;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Annotations;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.generic.ClassGen;
import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.model.classfile.ClassFile;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker;
import org.jd.core.v1.service.deserializer.classfile.ClassFileDeserializer;
import org.jd.core.v1.service.deserializer.classfile.ClassFileReader;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ClassFileReaderTest {

    private static final String NAME = "fixture/CachedClass";
    private static final String VERSIONED = "META-INF/versions/17/" + NAME;

    private static byte[] classBytes(int major) {
        ClassGen classGen = new ClassGen(NAME.replace('/', '.'), "java.lang.Object",
                "CachedClass.java", Const.ACC_PUBLIC, new String[0]);
        classGen.setMajor(major);
        classGen.setMinor(0);
        classGen.addEmptyConstructor(Const.ACC_PUBLIC);
        return classGen.getJavaClass().getBytes();
    }

    private static final class CountingLoader implements Loader {
        private final Map<String, byte[]> entries;
        private final AtomicInteger loads = new AtomicInteger();

        private CountingLoader(Map<String, byte[]> entries) {
            this.entries = entries;
        }

        private static String key(String entry) {
            return entry.endsWith(".class") ? entry.substring(0, entry.length() - 6) : entry;
        }

        @Override
        public boolean canLoad(String entry) {
            return entries.containsKey(key(entry));
        }

        @Override
        public byte[] load(String entry) {
            loads.incrementAndGet();
            return entries.get(key(entry));
        }
    }

    @Test
    public void typeMakerAndBothDeserializerEntryPointsShareOneRead() throws Exception {
        CountingLoader loader = new CountingLoader(Map.of(NAME, classBytes(61)));

        assertNotNull(new TypeMaker(loader).makeTypeTypes(NAME));
        ClassFile first = new ClassFileDeserializer().loadClassFile(loader, NAME);
        JavaClass second = ClassFileReader.loadForDecompilation(loader, NAME + ".class");
        assertEquals(first.getMajorVersion(), second.getMajor());
        assertEquals(1, loader.loads.get());
    }

    @Test
    public void sameDeserializerSupportsOptionalHierarchyLookups() throws Exception {
        CountingLoader loader = new CountingLoader(Map.of(NAME, classBytes(61)));
        ClassFileDeserializer deserializer = new ClassFileDeserializer();
        ClassFile first = deserializer.loadClassFile(loader, NAME);
        ClassFile second = deserializer.loadClassFile(loader, NAME + ".class", true);
        assertEquals(first.getClassNameIndex(), second.getClassNameIndex());
        assertEquals(first.getInterfaceIndices().length, second.getInterfaceIndices().length);
        assertNull(deserializer.loadClassFile(loader, "fixture/Missing", true));
        assertThrows(IllegalArgumentException.class, () -> deserializer.loadClassFile(loader, "fixture/Missing"));
        assertEquals(1, loader.loads.get());
    }

    private static class NestedFixture {
        private static class Child {
        }
    }

    @Test
    public void suffixedClassNamesResolveInnerClassesThroughTheSameDeserializer() throws Exception {
        String outer = NestedFixture.class.getName().replace('.', '/');
        String inner = outer + "$Child";
        Map<String, byte[]> entries = new java.util.HashMap<>();
        for (String name : List.of(outer, inner)) {
            try (InputStream input = ClassFileReaderTest.class.getResourceAsStream("/" + name + ".class")) {
                assertNotNull(input);
                entries.put(name + ".class", input.readAllBytes());
            }
        }
        AtomicInteger reads = new AtomicInteger();
        Loader loader = new Loader() {
            @Override
            public boolean canLoad(String name) {
                return entries.containsKey(name);
            }

            @Override
            public byte[] load(String name) {
                reads.incrementAndGet();
                return entries.get(name);
            }
        };

        ClassFileDeserializer deserializer = new ClassFileDeserializer();
        assertNull(deserializer.loadClassFile(loader, outer + ".class", true).getInnerClassFiles());
        assertEquals(1, reads.get());
        ClassFile root = deserializer.loadClassFile(loader, outer + ".class");
        assertEquals(1, root.getInnerClassFiles().size());
        assertEquals(inner, root.getInnerClassFiles().get(0).getInternalTypeName());
        assertEquals(root, root.getInnerClassFiles().get(0).getOuterClassFile());
        assertEquals(2, reads.get());
    }

    @Test
    public void decompilerModelsAreIndependentEvenWhenTheFirstOneIsMutated() throws Exception {
        CountingLoader loader = new CountingLoader(Map.of(NAME, classBytes(61)));
        JavaClass first = ClassFileReader.loadForDecompilation(loader, NAME + ".class");
        byte originalOpcode = first.getMethods()[0].getCode().getCode()[0];
        first.getMethods()[0].getCode().getCode()[0] = 0;
        first.setAccessFlags(0);

        ClassFile second = new ClassFileDeserializer().loadClassFile(loader, NAME);
        assertEquals(originalOpcode, second.getMethods()[0].getCode().getCode()[0]);
        assertTrue(second.isPublic());
        assertEquals(1, loader.loads.get());
    }

    @Deprecated
    private static class AnnotatedFixture {
    }

    @Test
    public void copiesDoNotShareAnnotationArrays() throws Exception {
        byte[] bytes;
        try (InputStream input = ClassFileReaderTest.class.getResourceAsStream("ClassFileReaderTest$AnnotatedFixture.class")) {
            assertNotNull(input);
            bytes = input.readAllBytes();
        }
        CountingLoader loader = new CountingLoader(Map.of(NAME, bytes));
        JavaClass first = ClassFileReader.load(loader, NAME);
        Annotations annotations = first.getAttribute(Const.ATTR_RUNTIME_VISIBLE_ANNOTATIONS);
        assertNotNull(annotations);
        annotations.getAnnotationEntries()[0] = null;

        JavaClass second = ClassFileReader.load(loader, NAME);
        Annotations secondAnnotations = second.getAttribute(Const.ATTR_RUNTIME_VISIBLE_ANNOTATIONS);
        assertEquals("Ljava/lang/Deprecated;", secondAnnotations.getAnnotationEntries()[0].getAnnotationType());
        assertEquals(1, loader.loads.get());
    }

    @Test
    public void loadersAndMultiReleaseEntriesAreIsolated() throws Exception {
        CountingLoader first = new CountingLoader(Map.of(NAME, classBytes(52), VERSIONED, classBytes(61)));
        CountingLoader second = new CountingLoader(Map.of(NAME, classBytes(55)));
        assertEquals(52, ClassFileReader.load(first, NAME).getMajor());
        assertEquals(61, ClassFileReader.load(first, VERSIONED + ".class").getMajor());
        assertEquals(55, ClassFileReader.load(second, NAME).getMajor());
        assertEquals(61, ClassFileReader.load(first, VERSIONED).getMajor());
        assertEquals(2, first.loads.get());
        assertEquals(1, second.loads.get());
    }

    @Test
    public void concurrentRequestsShareOneRead() throws Exception {
        CountingLoader loader = new CountingLoader(Map.of(NAME, classBytes(61)));
        ExecutorService executor = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<JavaClass>> futures = new ArrayList<>();
            for (int i = 0; i < 32; i++) {
                String entry = i % 2 == 0 ? NAME : NAME + ".class";
                futures.add(executor.submit(() -> {
                    start.await();
                    return ClassFileReader.load(loader, entry);
                }));
            }
            start.countDown();
            for (Future<JavaClass> future : futures) {
                assertEquals(61, future.get().getMajor());
            }
            assertEquals(1, loader.loads.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void missingAndFailedLoadsCanBeRetriedBeforeCachingASuccessfulParse() throws Exception {
        byte[] bytes = classBytes(61);
        AtomicInteger reads = new AtomicInteger();
        Loader loader = new Loader() {
            @Override
            public boolean canLoad(String entry) {
                return true;
            }

            @Override
            public byte[] load(String entry) throws IOException {
                int attempt = reads.incrementAndGet();
                if (attempt == 1) {
                    throw new IOException("Class source temporarily unavailable");
                }
                return attempt == 2 ? null : bytes;
            }
        };

        assertThrows(IOException.class, () -> ClassFileReader.loadForDecompilation(loader, NAME));
        assertNull(ClassFileReader.loadForDecompilation(loader, NAME));
        assertEquals(61, ClassFileReader.loadForDecompilation(loader, NAME).getMajor());
        assertEquals(61, ClassFileReader.load(loader, NAME + ".class").getMajor());
        assertEquals(3, reads.get());
    }
}
