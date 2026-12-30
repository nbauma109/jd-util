/*
 * Copyright (c) 2026 Nicolas Baumann (@nbauma109), with Claude Sonnet 5.6.
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */
package org.jd.core.v1.service.converter.classfiletojavasyntax.util;

import org.jd.core.v1.api.loader.Loader;
import org.jd.core.v1.model.javasyntax.type.ObjectType;
import org.jd.core.v1.model.javasyntax.type.Type;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker.MethodTypes;
import org.jd.core.v1.service.converter.classfiletojavasyntax.util.TypeMaker.TypeTypes;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TypeMakerLoaderIsolationTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void distinctLoadersDoNotPoisonMethodFieldTypeOrHierarchyCaches() throws Exception {
        String pkg = "fixture/isolation";
        String typeName = pkg + "/Sample";
        String builderDescriptor = "()L" + pkg + "/Sample$Builder;";

        Loader v1Loader = compileToLoader("v1", pkg + "/Sample.java", """
                package fixture.isolation;
                public class Sample extends FirstParent {
                    public String value;
                }
                class FirstParent {}
                """);

        Loader v2Loader = compileToLoader("v2", pkg + "/Sample.java", """
                package fixture.isolation;
                public class Sample<T> extends SecondParent {
                    public Integer value;
                    public static final class Builder<T> {}
                    public static <T> Builder<T> builder() { return new Builder<>(); }
                }
                class SecondParent {}
                """);

        // Populate v1 caches first (mirrors DiffBuilderTest loading an older library JAR
        // before JarFileToJavaSourceTest loads a newer version of the same library).
        TypeMaker v1Maker = new TypeMaker(v1Loader);
        assertNull(v1Maker.makeMethodTypes(typeName, "builder", builderDescriptor).getTypeParameters());
        assertEquals("java/lang/String", v1Maker.makeFieldType(typeName, "value", "Ljava/lang/String;").getInternalName());
        assertNull(v1Maker.makeTypeTypes(typeName).getTypeParameters());
        assertTrue(v1Maker.makeFromInternalTypeName(typeName).getInnerTypeNames().isEmpty());
        assertTrue(v1Maker.isRawTypeAssignable(
                v1Maker.makeFromInternalTypeName(pkg + "/FirstParent"), v1Maker.makeFromInternalTypeName(typeName)));

        // v2 must see its own generic factory method, field type, class type parameters, and inner class.
        TypeMaker v2Maker = new TypeMaker(v2Loader);
        MethodTypes builderMethod = v2Maker.makeMethodTypes(typeName, "builder", builderDescriptor);
        assertNotNull("Expected generic type parameter <T> from v2 loader", builderMethod.getTypeParameters());
        assertEquals("T", builderMethod.getTypeParameters().getFirst().getIdentifier());
        assertNotNull("Expected generic return type Builder<T>", ((ObjectType) builderMethod.getReturnedType()).getTypeArguments());

        Type v2FieldType = v2Maker.makeFieldType(typeName, "value", "Ljava/lang/Integer;");
        assertEquals("java/lang/Integer", v2FieldType.getInternalName());

        TypeTypes v2TypeTypes = v2Maker.makeTypeTypes(typeName);
        assertNotNull("Expected class type parameter <T> from v2 loader", v2TypeTypes.getTypeParameters());
        assertEquals("T", v2TypeTypes.getTypeParameters().getFirst().getIdentifier());

        ObjectType v2ObjectType = v2Maker.makeFromDescriptor("L" + typeName + ";");
        assertTrue("Expected Builder inner class from v2 loader",
                v2ObjectType.getInnerTypeNames().contains(typeName + "$Builder"));

        assertTrue("Expected the parent class from v2 loader",
                v2Maker.isRawTypeAssignable(v2Maker.makeFromInternalTypeName(pkg + "/SecondParent"), v2ObjectType));
        assertFalse("The parent class from v1 loader must not be reused",
                v2Maker.isRawTypeAssignable(v2Maker.makeFromInternalTypeName(pkg + "/FirstParent"), v2ObjectType));
    }

    @Test
    public void cachedMissingTypeDoesNotPoisonAnotherLoader() throws Exception {
        String typeName = "fixture/missing/AddedLater";
        Loader emptyLoader = new MapLoader(Map.of());
        Loader presentLoader = compileToLoader("added", typeName + ".java", """
                package fixture.missing;
                public class AddedLater<E> {}
                """);

        TypeMaker emptyMaker = new TypeMaker(emptyLoader);
        assertNull(emptyMaker.makeTypeTypes(typeName));

        TypeMaker presentMaker = new TypeMaker(presentLoader);
        TypeTypes typeTypes = presentMaker.makeTypeTypes(typeName);
        assertNotNull("Missing entry from another loader must not be reused", typeTypes);
        assertNotNull(typeTypes.getTypeParameters());
        assertEquals("E", typeTypes.getTypeParameters().getFirst().getIdentifier());
    }

    @Test
    public void unreadableFieldTypeIsNotCached() {
        TypeMaker maker = new TypeMaker(new MapLoader(Map.of()));
        String typeName = "fixture/missing/Holder";

        maker.setFieldType(typeName, "value", ObjectType.TYPE_STRING);
        maker.setFieldType(typeName, "value", null);

        assertEquals("java/lang/Integer", maker.makeFieldType(typeName, "value", "Ljava/lang/Integer;").getInternalName());
    }

    private Loader compileToLoader(String label, String relativeSourcePath, String source) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull("A JDK compiler is required for this test", compiler);

        Path root = temporaryFolder.newFolder(label).toPath();
        Path srcDir = root.resolve("src");
        Path outDir = root.resolve("out");
        Path sourceFile = srcDir.resolve(relativeSourcePath);
        Files.createDirectories(sourceFile.getParent());
        Files.createDirectories(outDir);
        Files.writeString(sourceFile, source, StandardCharsets.UTF_8);

        int exitCode = compiler.run(null, null, null, "-d", outDir.toString(), sourceFile.toString());
        assertEquals("Compilation failed for " + relativeSourcePath, 0, exitCode);

        Map<String, byte[]> classes = new HashMap<>();
        try (Stream<Path> walk = Files.walk(outDir)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".class")).toList()) {
                String internalName = outDir.relativize(file).toString()
                        .replace('\\', '/')
                        .replaceAll("\\.class$", "");
                classes.put(internalName, Files.readAllBytes(file));
            }
        }
        return new MapLoader(classes);
    }

    private static final class MapLoader implements Loader {
        private final Map<String, byte[]> classes;

        private MapLoader(Map<String, byte[]> classes) {
            this.classes = classes;
        }

        @Override
        public boolean canLoad(String internalName) {
            return classes.containsKey(internalName);
        }

        @Override
        public byte[] load(String internalName) {
            return classes.get(internalName);
        }
    }
}
