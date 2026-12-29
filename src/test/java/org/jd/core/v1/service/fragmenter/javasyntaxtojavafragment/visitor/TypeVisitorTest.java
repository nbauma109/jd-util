package org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor;

import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.loader.ClassPathLoader;
import org.jd.core.v1.service.deserializer.classfile.ClassFileReader;
import org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.util.JavaFragmentFactory;
import org.junit.Test;

import java.io.IOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.apache.bcel.Const.MAJOR_1_5;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.jd.core.v1.service.fragmenter.javasyntaxtojavafragment.visitor.TypeVisitor.UNKNOWN_LINE_NUMBER;

public class TypeVisitorTest {

    @Test
    public void testShouldUseQualifiedTypeName() {
        TypeVisitor samePackageVisitor = new TypeVisitor(
                new ClassPathLoader(),
                "java/util/HashMap",
                MAJOR_1_5,
                JavaFragmentFactory.newImportsFragment()
        );
        samePackageVisitor.currentType = samePackageVisitor.typeMaker.makeFromInternalTypeName("java/util/HashMap");
        assertTrue(samePackageVisitor.shouldUseQualifiedTypeName("java/util/Map$Entry", "Entry"));

        TypeVisitor javaLangVisitor = new TypeVisitor(
                new ClassPathLoader(),
                "java/lang/StringBuilder",
                MAJOR_1_5,
                JavaFragmentFactory.newImportsFragment()
        );
        javaLangVisitor.currentType = javaLangVisitor.typeMaker.makeFromInternalTypeName("java/lang/StringBuilder");
        assertTrue(javaLangVisitor.shouldUseQualifiedTypeName("java/lang/Thread$State", "State"));

        TypeVisitor importedTypeVisitor = new TypeVisitor(
                new ClassPathLoader(),
                "java/util/HashMap",
                MAJOR_1_5,
                JavaFragmentFactory.newImportsFragment()
        );
        importedTypeVisitor.currentType = importedTypeVisitor.typeMaker.makeFromInternalTypeName("java/util/HashMap");
        assertTrue(importedTypeVisitor.shouldUseQualifiedTypeName("org/w3c/dom/Node", "Node"));
        assertFalse(importedTypeVisitor.shouldUseQualifiedTypeName("org/w3c/dom/Document", "Document"));
    }

    private static TypeVisitor newVisitor(boolean realignLineNumbers) {
        TypeVisitor visitor = new TypeVisitor(new ClassPathLoader(), "java/util/HashMap", MAJOR_1_5, JavaFragmentFactory.newImportsFragment());
        visitor.setRealignLineNumbers(realignLineNumbers);
        return visitor;
    }

    @Test
    public void testLineNumbersNeverDecreaseOverTheCompilationUnitWhenNotRealigning() {
        TypeVisitor visitor = newVisitor(false);

        TypeVisitor.Tokens first = visitor.new Tokens();
        first.addLineNumberToken(1201);
        TypeVisitor.Tokens second = visitor.new Tokens();
        second.addLineNumberToken(12);

        assertEquals(1, first.size());
        assertEquals(1201, first.getCurrentLineNumber());
        // Out of order: dropped
        assertEquals(0, second.size());
        assertEquals(UNKNOWN_LINE_NUMBER, second.getCurrentLineNumber());
    }

    @Test
    public void testLineNumbersOnlyNeverDecreaseInsideAStatementWhenRealigning() {
        TypeVisitor visitor = newVisitor(true);

        TypeVisitor.Tokens first = visitor.new Tokens();
        first.addLineNumberToken(1201);
        first.addLineNumberToken(12);
        TypeVisitor.Tokens second = visitor.new Tokens();
        second.addLineNumberToken(12);
        second.addLineNumberToken(13);

        // Inside a statement: still in order
        assertEquals(1, first.size());
        // The layouter takes care of the statements which are out of order
        assertEquals(2, second.size());
        assertEquals(13, second.getCurrentLineNumber());
    }

    @Target({ElementType.TYPE_USE, ElementType.FIELD})
    private @interface DeclarationAndTypeTarget {
    }

    @Target({ElementType.TYPE_USE, ElementType.TYPE_PARAMETER})
    private @interface TypeOnlyTarget {
    }

    @Test
    public void testAnnotationTargetsReuseTheSharedClassReader() throws IOException {
        ClassPathLoader classPath = new ClassPathLoader();
        Map<String, Integer> reads = new HashMap<>();
        Loader loader = new Loader() {
            @Override
            public boolean canLoad(String internalName) {
                return classPath.canLoad(internalName);
            }

            @Override
            public byte[] load(String internalName) throws IOException {
                String key = internalName.endsWith(".class")
                        ? internalName.substring(0, internalName.length() - 6) : internalName;
                reads.merge(key, 1, Integer::sum);
                return classPath.load(internalName);
            }
        };
        TypeVisitor visitor = new TypeVisitor(loader, "fixture/Example", MAJOR_1_5, JavaFragmentFactory.newImportsFragment());
        String declarationName = DeclarationAndTypeTarget.class.getName().replace('.', '/');
        String typeOnlyName = TypeOnlyTarget.class.getName().replace('.', '/');

        // TypeMaker initializes unrelated built-in types; count each annotation's own reads.
        assertFalse(reads.containsKey(declarationName));
        assertFalse(reads.containsKey(typeOnlyName));

        // Deserialization may already have loaded the annotation before its target is needed.
        assertNotNull(ClassFileReader.load(loader, declarationName + ".class"));
        assertTrue(visitor.isAlsoForDeclarations(declarationName));
        assertEquals(Integer.valueOf(1), reads.get(declarationName));

        // Check the reverse order too: annotation resolution may precede deserialization.
        assertFalse(visitor.isAlsoForDeclarations(typeOnlyName));
        assertNotNull(ClassFileReader.load(loader, typeOnlyName + ".class"));
        assertEquals(Integer.valueOf(1), reads.get(typeOnlyName));
    }

    @Test
    public void testUnavailableAnnotationIsNotAssumedToTargetDeclarations() {
        AtomicInteger reads = new AtomicInteger();
        Loader loader = new Loader() {
            @Override
            public boolean canLoad(String internalName) {
                return "fixture/Unavailable".equals(internalName);
            }

            @Override
            public byte[] load(String internalName) {
                reads.incrementAndGet();
                // An entry can disappear between checking its availability and reading it.
                return null;
            }
        };
        TypeVisitor visitor = new TypeVisitor(loader, "fixture/Example", MAJOR_1_5, JavaFragmentFactory.newImportsFragment());

        assertFalse(visitor.isAlsoForDeclarations("fixture/Missing"));
        assertEquals(0, reads.get());
        assertFalse(visitor.isAlsoForDeclarations("fixture/Unavailable"));
        assertEquals(1, reads.get());
    }
}
