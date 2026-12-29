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
        Integer second = ClassFileDeserializer.deserialize(loader, NAME + ".class", JavaClass::getMajor);
        assertEquals(Integer.valueOf(first.getMajorVersion()), second);
        assertEquals(1, loader.loads.get());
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
        assertNull(ClassFileDeserializer.deserialize(loader, NAME, JavaClass::getMajor));
        assertEquals(61, ClassFileReader.loadForDecompilation(loader, NAME).getMajor());
        assertEquals(61, ClassFileReader.load(loader, NAME + ".class").getMajor());
        assertEquals(3, reads.get());
    }
}
