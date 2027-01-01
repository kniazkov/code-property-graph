/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppDeclarationSpecifierTest {

    @Test
    void sharedStorageAndTypedefApplyToEachValidNameWithoutMovingInitializers() throws Exception {
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/shared-specifiers.cpp"));
                assertEquals("static int a = 1, b; extern int c;\n", fixture);
                final var original = parser.parse(fixture + "typedef int A,B; static int *p,x;");
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var group = CppGlobalDeclarationsTest.global(graph, 0);
                    assertEquals(List.of("a", "b"), CppGlobalDeclarationsTest.names(group));
                    assertEquals(StorageClass.STATIC, group.storageClass().orElseThrow());
                    assertEquals("static int", group.declSpecifierSpelling());
                    assertEquals("int", group.typeSpelling());
                    assertEquals("int", group.typeName());
                    assertTrue(group.declarators().getFirst().initializer().isPresent());
                    assertTrue(group.declarators().getLast().initializer().isEmpty());
                    final var external = CppGlobalDeclarationsTest.global(graph, 1);
                    assertEquals(StorageClass.EXTERN, external.storageClass().orElseThrow());
                    final var aliases = CppGlobalDeclarationsTest.global(graph, 2);
                    assertTrue(aliases.isTypedef());
                    assertTrue(aliases.storageClass().isEmpty());
                    assertEquals("typedef int", aliases.declSpecifierSpelling());
                    final var pointer = CppGlobalDeclarationsTest.global(graph, 3);
                    final boolean analyzed = config.analysisMode() != ParserConfiguration.AnalysisMode.SYNTAX_ONLY;
                    for (final var item : group.declarators()) {
                        assertSame(group, graph.parent(item).orElseThrow());
                        assertTrue(item.property(Properties.STORAGE_CLASS).isEmpty());
                        assertEquals(analyzed ? "STATIC" : null, graph.property(item, Properties.STORAGE_CLASS).orElse(null));
                        if (analyzed) {
                            assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, item));
                        }
                    }
                    assertEquals(analyzed ? "EXTERN" : null, graph.property(external.declarators().getFirst(), Properties.STORAGE_CLASS).orElse(null));
                    for (final var item : aliases.declarators()) {
                        assertEquals(analyzed ? Boolean.TRUE : null, graph.property(item, Properties.TYPEDEF).orElse(null));
                    }
                    if (analyzed) {
                        assertEquals(ComputedType.Kind.POINTER, CppLiteralKindsStatementTest.kind(graph, pointer.declarators().getFirst()));
                        assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, pointer.declarators().getLast()));
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void writtenOrderAndCanonicalBaseRemainIndependentAcrossMacrosFunctionsAndParameters() throws Exception {
        final String source = "#define WORDS unsigned static long\nWORDS int n; int /*b*/ extern unsigned u; "
            + "unsigned typedef long Alias; static const volatile int c=1,*q; int static f(register int p) { "
            + "auto int a; register int b; static int c; extern int d; return 0; } class C { mutable int m; };";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var macro = CppGlobalDeclarationsTest.global(graph, 0);
                assertEquals("WORDS int", macro.declSpecifierSpelling());
                assertEquals(StorageClass.STATIC, macro.storageClass().orElseThrow());
                assertEquals("unsigned long int", macro.typeSpelling());
                assertEquals("unsigned long", macro.typeName());
                final var interleaved = CppGlobalDeclarationsTest.global(graph, 1);
                assertEquals("int /*b*/ extern unsigned", interleaved.declSpecifierSpelling());
                assertEquals("int unsigned", interleaved.typeSpelling());
                assertEquals("unsigned int", interleaved.typeName());
                assertEquals("unsigned typedef long", CppGlobalDeclarationsTest.global(graph, 2).declSpecifierSpelling());
                final var qualified = CppGlobalDeclarationsTest.global(graph, 3);
                assertTrue(qualified.isConst());
                assertEquals("const volatile int", qualified.typeSpelling());
                assertTrue(qualified.isVolatile());
                assertEquals("int", qualified.typeName());
                for (final var item : qualified.declarators()) {
                    assertEquals(Boolean.TRUE, graph.property(item, Properties.BASE_CONST).orElseThrow());
                    assertEquals(Boolean.TRUE, graph.property(item, Properties.BASE_VOLATILE).orElseThrow());
                    final var actual = CppGlobalDeclarationsTest.type(graph, item);
                    final var base = item.pointers().isEmpty() ? actual
                        : assertInstanceOf(ComputedType.class, CppFunctionMacroExpansionStatementTest.only(graph, actual, Relation.TYPE_ELEMENT));
                    assertEquals(CvQualifiers.CONST_VOLATILE, base.qualifiers());
                    assertEquals(item.pointers().isEmpty() ? CvQualifiers.CONST_VOLATILE : CvQualifiers.NONE, actual.qualifiers());
                }
                final var unit = (TranslationUnit) graph.root();
                final var f = unit.functions().getFirst();
                assertEquals("int", f.returnTypeName());
                assertEquals("int static", f.declSpecifierSpelling().orElseThrow());
                assertEquals(StorageClass.STATIC, f.storageClass().orElseThrow());
                assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, f));
                final var parameter = f.parameters().getFirst();
                assertEquals("register int", parameter.declSpecifierSpelling().orElseThrow());
                assertEquals(StorageClass.REGISTER, parameter.storageClass().orElseThrow());
                assertEquals("int", parameter.typeSpelling());
                assertEquals(ComputedType.Kind.INT, CppLiteralKindsStatementTest.kind(graph, parameter));
                final var locals = f.body().statements().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast).toList();
                assertEquals(List.of(StorageClass.AUTO, StorageClass.REGISTER, StorageClass.STATIC, StorageClass.EXTERN),
                    locals.stream().map(local -> local.storageClass().orElseThrow()).toList());
                final var member = unit.classes().getFirst().members().stream().filter(Declaration.class::isInstance)
                    .map(Declaration.class::cast).findFirst().orElseThrow();
                assertEquals(StorageClass.MUTABLE, member.storageClass().orElseThrow());
                assertEquals("MUTABLE", graph.property(member.declarators().getFirst(), Properties.STORAGE_CLASS).orElseThrow());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void macroSupplyingStorageAndPointerDoesNotLeakStorageIntoWrittenType() throws Exception {
        final String source = "#define RESULT static int *\nRESULT f(){ return 0; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var function = ((TranslationUnit) result.root()).functions().getFirst();
                assertEquals(StorageClass.STATIC, function.storageClass().orElseThrow());
                assertEquals("RESULT", function.declSpecifierSpelling().orElseThrow());
                assertEquals("int *", function.returnTypeName());
                assertEquals("int *", function.normalizedReturnType());
                assertEquals(ComputedType.Kind.POINTER, CppLiteralKindsStatementTest.kind(result, function));
            }
        }
    }

    @Test
    void descriptorBuilderKeepsOrderedDeclaratorsAndOptionalNamedBaseAndHistoricalSyntaxStillBuilds() {
        final var unit = CppParser.parse(CppLexer.lex(new StringSource("static int a,b;")));
        final var group = assertInstanceOf(Declaration.class, unit.declarations().getFirst());
        assertEquals(3, group.type().children().size());
        final var roles = List.copyOf(group.type().children());
        final var namedBase = roles.getFirst();
        assertEquals(com.kniazkov.cpg.tree.Identifiers.TYPE_IDENTIFIER, namedBase.tag());
        assertSame(com.kniazkov.cpg.tree.Identifier.TYPE, namedBase.type());
        assertEquals(com.kniazkov.cpg.tree.Cardinality.OPTIONAL, namedBase.cardinality());
        assertTrue(group.children(namedBase.tag()).isEmpty());
        final var classSpecifier = roles.get(1);
        assertEquals(com.kniazkov.cpg.tree.Identifiers.CLASS_SPECIFIER, classSpecifier.tag());
        assertSame(com.kniazkov.cpg.tree.cpp.CppClassSpecifierType.INSTANCE, classSpecifier.type());
        assertTrue(com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier.TYPE.isSubtypeOf(classSpecifier.type()));
        assertTrue(com.kniazkov.cpg.tree.cpp.CppClass.TYPE.isSubtypeOf(classSpecifier.type()));
        assertEquals(com.kniazkov.cpg.tree.Cardinality.OPTIONAL, classSpecifier.cardinality());
        assertTrue(group.children(classSpecifier.tag()).isEmpty());
        final var descriptor = roles.getLast();
        assertEquals("declarator", descriptor.tag());
        assertSame(com.kniazkov.cpg.tree.InitDeclaratorOccurrenceType.INSTANCE, descriptor.type());
        assertEquals(com.kniazkov.cpg.tree.Cardinality.LIST, descriptor.cardinality());
        assertSame(group.initDeclarators(), group.children(descriptor.tag()));
        final var builder = group.type().builder();
        group.properties().forEach((property, value) -> copyProperty(builder, property, value));
        assertTrue(builder.setChildren(descriptor.tag(), group.initDeclarators()));
        final var copy = assertInstanceOf(Declaration.class, builder.create());
        assertEquals(group.properties(), copy.properties());
        assertEquals(group.initDeclarators(), copy.initDeclarators());
        assertFalse(group.type().builder().setProperty(Properties.STORAGE_CLASS, "INVALID"));
        final var legacy = new Declaration(null, "int", group.declarators());
        assertTrue(legacy.storageClass().isEmpty());
        assertTrue(legacy.typeIdentifier().isEmpty());
        assertEquals("int", legacy.declSpecifierSpelling());
    }

    @Test
    void ordinaryStorageSpecifierCannotStandWithoutADeclarator() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("static int; extern int good;");
            for (final var result : List.of(graph, DirectiveLifecycleChecks.roundTrip(graph))) {
                final var unit = (TranslationUnit) result.root();
                final var error = assertInstanceOf(ErrorDeclaration.class, unit.declarations().getFirst());
                assertEquals("expectedToken", error.code());
                assertTrue(result.property(error, Properties.STORAGE_CLASS).isEmpty());
                assertEquals("good", CppGlobalDeclarationsTest.global(result, 1).declarators().getFirst().name());
                assertEquals(1, DiagnosticCollector.collect(result).size());
            }
        }
    }

    private static <T> void copyProperty(final com.kniazkov.cpg.tree.Builder builder,
                                         final com.kniazkov.cpg.tree.Property<T> key, final Object value) {
        assertTrue(builder.setProperty(key, key.valueType().cast(value)));
    }

    @Test
    void conflictsHaveOnePrimaryDiagnosticAndRecoveredSlotsNeverInheritStorage() throws Exception {
        final String source = "static extern int bad; typedef static int other; static static int dup; "
            + "static int a,,b; int f(){ register auto int wrong; return 0; } int good;";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(source);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                for (int index = 0; index < 3; index++) {
                    final var bad = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(index));
                    assertEquals("syntax.invalidDeclarationSpecifiers", bad.code());
                    assertEquals(List.of("static extern int", "typedef static int", "static static int").get(index), bad.parameters().getFirst());
                    assertEquals(List.of("multipleStorageClasses", "storageWithTypedef", "multipleStorageClasses").get(index), bad.parameters().getLast());
                    final var locus = bad.diagnosticFragment().orElseThrow();
                    assertEquals(bad.parameters().getFirst(), source.substring(locus.begin().offset(), locus.end().offset()));
                    assertTrue(DirectiveLifecycleChecks.targets(graph, bad, Relation.HAS_TYPE).isEmpty());
                }
                final var slots = CppGlobalDeclarationsTest.global(graph, 3);
                final var missing = assertInstanceOf(ErrorDeclarator.class, slots.initDeclarators().get(1));
                assertTrue(graph.property(missing, Properties.STORAGE_CLASS).isEmpty());
                for (final var item : slots.declarators()) {
                    assertEquals("STATIC", graph.property(item, Properties.STORAGE_CLASS).orElseThrow());
                }
                final var local = assertInstanceOf(ErrorStatement.class, unit.functions().getFirst().body().statements().getFirst());
                assertEquals("syntax.invalidDeclarationSpecifiers", local.code());
                assertEquals(List.of("register auto int", "multipleStorageClasses"), local.parameters());
                assertEquals("good", CppGlobalDeclarationsTest.global(graph, 5).declarators().getFirst().name());
                assertEquals(5, DiagnosticCollector.collect(graph).size());
                final var changed = assertInstanceOf(TranslationUnit.class,
                    NodeReplacer.replace(unit, Map.of(missing, new ErrorDeclarator(null, "test", List.of(), null))).orElseThrow());
                final var preserved = assertInstanceOf(Declaration.class, changed.declarations().get(3));
                assertEquals(StorageClass.STATIC, preserved.storageClass().orElseThrow());
                assertEquals("static int", preserved.declSpecifierSpelling());
            }
        }
        assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(new StringSource(source))));
    }
}
