/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppElaboratedObjectDeclarationTest {
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");

    @Test
    void exactGoatPreservesWrittenKeyNameAndRejectsOnlyProvedMismatch() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("elaborated-object-declaration.cpp"));
        assertEquals("class C {}; class C c; union C* p; int tail; enum E; int next;\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var clazz = unit.classes().getFirst();
                assertEquals(List.of(clazz), unit.classes());
                final var c = object(graph, "c");
                final var p = object(graph, "p");
                final var good = declaration(graph, c);
                final var bad = declaration(graph, p);
                assertEquals("class", good.elaboratedClassKey().orElseThrow());
                assertEquals("class C", good.typeSpelling());
                assertEquals("C", good.typeName());
                assertEquals("union", bad.elaboratedClassKey().orElseThrow());
                assertEquals("union C", bad.typeSpelling());
                assertEquals("C", bad.typeName());
                final var goodName = good.typeIdentifier().orElseThrow();
                final var badName = bad.typeIdentifier().orElseThrow();
                assertEquals("C", text(source, goodName));
                assertEquals("C", text(source, badName));
                assertEquals(source.indexOf("class C c") + 6, goodName.fragment().orElseThrow().begin().offset());
                assertEquals(source.indexOf("union C") + 6, badName.fragment().orElseThrow().begin().offset());
                assertEquals(List.of(clazz), targets(graph, goodName, Relation.REFERS_TO));
                assertSame(type(graph, clazz), type(graph, c));
                assertSame(clazz, target(graph, type(graph, c), Relation.TYPE_DECLARATION));
                assertTrue(targets(graph, badName, Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph, p, Relation.HAS_TYPE).isEmpty());
                assertEquals(1, p.modifiers().size());
                assertEquals("*", text(source, assertInstanceOf(PointerSpecifier.class, p.modifiers().getFirst())));
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "next")).kind());
                final var diagnostics = DiagnosticCollector.collect(graph);
                assertEquals(2, diagnostics.size());
                assertMismatch(source, diagnostics.getFirst(), "C", "union", "class", source.indexOf("union C") + 6);
                assertEquals("expectedToken", diagnostics.getLast().code());
                assertEquals(List.of("type name", "ENUM"), diagnostics.getLast().parameters());
                assertEquals("enum", text(source, diagnostics.getLast()));
            }
        }
    }

    @Test
    void compatibleClassStructUnionAndCvPointersUseCanonicalVisibleEarlierAnchor() throws Exception {
        final String source = "struct S; class S* before; class S {public:int x;}; struct S s; "
            + "const struct S *const a, *b; union U {int n;}; union U u; class U* bad; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                assertEquals(List.of(CppClass.Key.STRUCT, CppClass.Key.CLASS, CppClass.Key.UNION),
                    classes.stream().map(CppClass::key).toList());
                final var canonical = type(graph, classes.getFirst());
                assertSame(canonical, type(graph, classes.get(1)));
                final var before = object(graph, "before");
                final var s = object(graph, "s");
                assertSame(canonical, element(graph, type(graph, before)));
                assertReference(graph, before, classes.getFirst());
                assertSame(canonical, type(graph, s));
                assertReference(graph, s, classes.get(1));
                final var a = object(graph, "a");
                final var b = object(graph, "b");
                final var group = declaration(graph, a);
                assertSame(group, declaration(graph, b));
                assertEquals("const struct S", group.typeSpelling());
                assertEquals("struct", group.elaboratedClassKey().orElseThrow());
                assertTrue(group.isConst());
                final var ap = type(graph, a);
                final var bp = type(graph, b);
                assertEquals(CvQualifiers.CONST, ap.qualifiers());
                assertEquals(CvQualifiers.NONE, bp.qualifiers());
                assertSame(bp, target(graph, ap, Relation.TYPE_UNQUALIFIED));
                final var cv = element(graph, bp);
                assertSame(cv, element(graph, ap));
                assertEquals(CvQualifiers.CONST, cv.qualifiers());
                assertSame(canonical, target(graph, cv, Relation.TYPE_UNQUALIFIED));
                assertSame(classes.getFirst(), target(graph, cv, Relation.TYPE_DECLARATION));
                assertReference(graph, a, classes.get(1));
                final var u = object(graph, "u");
                assertSame(type(graph, classes.getLast()), type(graph, u));
                assertReference(graph, u, classes.getLast());
                assertTrue(targets(graph, object(graph, "bad"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, declaration(graph, object(graph, "bad")).typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                final var diagnostic = DiagnosticCollector.collect(graph);
                assertEquals(1, diagnostic.size());
                assertMismatch(source, diagnostic.getFirst(), "U", "class", "union", source.indexOf("class U") + 6);
            }
        }
    }

    @Test
    void exactAbsentNameIsIntroducedButHiddenAndAliasNamesAreNotGuessed() throws Exception {
        final String source = "struct S {}; typedef S Alias; class Alias* a; struct Missing* b;"
            + " void f(){int S; struct S* c; int tail;} struct S* after;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit) graph.root();
                final var clazz = unit.classes().getFirst();
                assertEquals(List.of(clazz), unit.classes());
                final var alias = object(graph, "a");
                assertTrue(declaration(graph, alias).elaboratedClassKey().isPresent());
                assertTrue(targets(graph, alias, Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph, declaration(graph, alias).typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                assertIntroduced(graph, object(graph, "b"));
                assertSame(type(graph, clazz), element(graph, type(graph, object(graph, "after"))));
                assertReference(graph, object(graph, "after"), clazz);
                assertEquals(ComputedType.Kind.INT, type(graph, object(graph, "tail")).kind());
                assertSame(type(graph, clazz), element(graph, type(graph, object(graph, "c"))));
                assertReference(graph, object(graph, "c"), clazz);
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1, errors.size());
                assertEquals(DiagnosticCodes.INVALID_ELABORATED_ALIAS, errors.getFirst().code());
                assertEquals("Alias", text(source, errors.getFirst()));
            }
        }
    }

    @Test
    void exactOriginalNegativeAndPositiveMarkdownWitnessesRemainSeparate() throws Exception {
        for (final String locator : List.of("7.1.5.3-1", "7.1.5.3-3")) {
            assertOriginalNegative(locator);
            assertPositiveMarkdown(locator);
        }
    }

    /** Preserve the original corpus file and check exactly its one diagnostic. */
    static void assertOriginalNegative(final String locator) throws Exception {
        final Path file = Path.of("specifications/cpp/03/tests", locator,
            "t_" + locator.replace('.', '_').replace('-', '_') + "_001.fail.cpp");
        final String original = Files.readString(file);
        final boolean enumCase = locator.endsWith("-1");
        try (var parser = new Parser(witnessConfiguration())) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), original)))) {
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1, errors.size());
                final var error = errors.getFirst();
                assertEquals(file.toString(), error.fragment().orElseThrow().source().name());
                assertEquals(ComputedType.Kind.INT, type(graph, function(graph, "main")).kind());
                if (enumCase) {
                    assertEquals("expectedToken", error.code());
                    assertEquals(List.of("type name", "ENUM"), error.parameters());
                    assertEquals("enum", text(original, error));
                    assertEquals(original.indexOf("enum E"), error.fragment().orElseThrow().begin().offset());
                    assertEquals(original.indexOf("enum E") + 4, error.fragment().orElseThrow().end().offset());
                    assertTrue(((TranslationUnit) graph.root()).classes().isEmpty());
                } else {
                    assertMismatch(original, error, "C", "union", "class", original.indexOf("union C") + 6);
                    final var p = object(graph, "p");
                    final var written = declaration(graph, p);
                    assertEquals("union", written.elaboratedClassKey().orElseThrow());
                    assertEquals("union C* p;", text(original, written));
                    final var identifier = written.typeIdentifier().orElseThrow();
                    assertEquals("C", text(original, identifier));
                    assertEquals(original.indexOf("union C") + 6, identifier.fragment().orElseThrow().begin().offset());
                    assertTrue(targets(graph, p, Relation.HAS_TYPE).isEmpty());
                    assertTrue(targets(graph, identifier, Relation.REFERS_TO).isEmpty());
                }
            }
        }
    }

    /** The real tested file is byte-for-byte the positive example in the corpus Markdown. */
    static void assertPositiveMarkdown(final String locator) throws Exception {
        final boolean enumCase = locator.endsWith("-1");
        final Path positive = FIXTURES.resolve(enumCase ? "elaborated-declaration-positive.cpp" : "elaborated-kind-positive.cpp");
        final String markdown = Files.readString(Path.of("specifications/cpp/03/statements", locator + ".md"));
        final String witness = Files.readString(positive);
        assertEquals(markdown.split("```cpp\n", 2)[1].split("```", 2)[0], witness);
        try (var parser = new Parser(witnessConfiguration())) {
            for (final var graph : variants(parser.parse(new StringSource(positive.toString(), witness)))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var value = object(graph, enumCase ? "s" : "c");
                assertSame(type(graph, classes.getFirst()), type(graph, value));
                assertReference(graph, value, classes.getLast());
                final var written = declaration(graph, value);
                assertEquals(enumCase ? java.util.Optional.empty() : java.util.Optional.of("class"), written.elaboratedClassKey());
                if (enumCase) {
                    assertEquals(2, classes.size());
                    assertEquals(List.of(CppClass.Key.STRUCT, CppClass.Key.STRUCT), classes.stream().map(CppClass::key).toList());
                    assertFalse(classes.getFirst().isDefinition());
                    assertTrue(classes.getLast().isDefinition());
                    assertEquals("struct S;", text(witness, classes.getFirst()));
                    assertEquals("struct S { int v; };", text(witness, classes.getLast()));
                    assertSame(type(graph, classes.getFirst()), type(graph, classes.getLast()));
                    assertSame(classes.getFirst(), target(graph, type(graph, value), Relation.TYPE_DECLARATION));
                    assertEquals("S s;", text(witness, written));
                } else {
                    assertEquals(1, classes.size());
                    assertEquals(CppClass.Key.CLASS, classes.getFirst().key());
                    assertEquals("class C c;", text(witness, written));
                    final var name = written.typeIdentifier().orElseThrow();
                    assertEquals("C", text(witness, name));
                    assertEquals(witness.indexOf("class C c") + 6, name.fragment().orElseThrow().begin().offset());
                    assertSame(classes.getFirst(), target(graph, type(graph, value), Relation.TYPE_DECLARATION));
                }
                final var access = graph.treeNodes().stream().filter(MemberAccess.class::isInstance)
                    .map(MemberAccess.class::cast).toList();
                assertEquals(2, access.size());
                assertTrue(access.stream().allMatch(node -> targets(graph, node, Relation.HAS_TYPE).isEmpty()));
                assertTrue(targets(graph, call(graph, "assert"), Relation.CALLS).isEmpty());
                assertEquals(ComputedType.Kind.INT, type(graph, function(graph, "main")).kind());
            }
        }
    }

    private static ParserConfiguration witnessConfiguration() {
        return ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
    }

    @Test
    void syntaxRoundTripSelectedProductsAndDiagnosticSuppressionRetainExactMismatchBoundary() throws Exception {
        final String source = "class C {}; struct C good; union C* bad; int tail;";
        try (var syntax = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = syntax.parse(source);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(graph.root())).create();
            assertEquals(GraphSerializer.serialize(graph), GraphSerializer.serialize(clone));
            for (final var variant : List.of(graph, clone, CppFunctionTypeTest.roundTrip(graph))) {
                final var good = object(variant, "good");
                final var bad = object(variant, "bad");
                assertEquals("struct", declaration(variant, good).elaboratedClassKey().orElseThrow());
                assertEquals("union", declaration(variant, bad).elaboratedClassKey().orElseThrow());
                assertTrue(targets(variant, bad, Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(variant).isEmpty());
            }
        }
        for (final AnalysisResult product : List.of(AnalysisResult.REFERS_TO, AnalysisResult.HAS_TYPE)) {
            for (final DiagnosticLevel level : List.of(DiagnosticLevel.INFO, DiagnosticLevel.OFF)) {
                try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03)
                    .analysis(product).diagnosticLevel(level).build())) {
                    for (final var graph : variants(parser.parse(source))) {
                        final var clazz = ((TranslationUnit) graph.root()).classes().getFirst();
                        assertReference(graph, object(graph, "good"), clazz);
                        final var bad = object(graph, "bad");
                        assertTrue(targets(graph, declaration(graph, bad).typeIdentifier().orElseThrow(), Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph, bad, Relation.HAS_TYPE).isEmpty());
                        assertEquals(product == AnalysisResult.HAS_TYPE, !targets(graph, object(graph, "good"), Relation.HAS_TYPE).isEmpty());
                        final var errors = DiagnosticCollector.collect(graph);
                        if (level == DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                        else {
                            assertEquals(1, errors.size());
                            assertMismatch(source, errors.getFirst(), "C", "union", "class", source.indexOf("union C") + 6);
                        }
                    }
                }
            }
        }
    }

    @Test
    void includePrefixAndLaterDeclarationRetainIntroducedFirstAnchor() throws Exception {
        final String source = "#include \"header.hpp\"\nconst struct C* before; class C {}; struct C after; "
            + "class Later* unproved; class Later {}; class Later* proved;";
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/header.hpp", "struct C;\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            for (final var graph : variants(parser.parse(new StringSource("included.cpp", source)))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                assertEquals(List.of("C", "C", "Later"), classes.stream().map(CppClass::name).toList());
                final var forward = classes.getFirst();
                final var c = classes.get(1);
                final var later = classes.getLast();
                assertEquals("headers/header.hpp", forward.fragment().orElseThrow().source().name());
                assertReference(graph, object(graph, "before"), forward);
                final var cv = element(graph, type(graph, object(graph, "before")));
                assertSame(type(graph, forward), target(graph, cv, Relation.TYPE_UNQUALIFIED));
                assertSame(forward, target(graph, cv, Relation.TYPE_DECLARATION));
                assertReference(graph, object(graph, "after"), c);
                assertSame(type(graph, forward), type(graph, object(graph, "after")));
                final var introduced = assertIntroduced(graph, object(graph, "unproved"));
                assertReference(graph, object(graph, "proved"), later);
                assertSame(type(graph,introduced),type(graph,later));
                assertSame(type(graph, later), element(graph, type(graph, object(graph, "proved"))));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void elaboratedMetadataRequiresExactActualNamedBaseWithoutTypedefOrArbitraryModifiers() {
        final var old = new Declaration(null, "C", List.of(new Declarator(null, "c")));
        assertTrue(old.elaboratedClassKey().isEmpty());
        final var builder = Declaration.TYPE.builder();
        assertTrue(builder.setProperty(Properties.TYPE_NAME, "C"));
        assertFalse(builder.setProperty(Properties.ELABORATED_CLASS_KEY, "invalid"));
        assertTrue(builder.setProperty(Properties.ELABORATED_CLASS_KEY, "class"));
        assertTrue(builder.setChildren(Identifiers.DECLARATOR, List.of(new Declarator(null, "c"))));
        assertFalse(builder.valid());
        assertTrue(builder.setChildren(Identifiers.TYPE_IDENTIFIER, List.of(new Identifier(null, "C"))));
        assertTrue(builder.valid());
        assertTrue(assertInstanceOf(Declaration.class, builder.create()).elaboratedClassKey().isPresent());
        assertTrue(builder.setProperty(Properties.TYPEDEF, true));
        assertFalse(builder.valid());
    }

    /** A class introduction is the actual written token, never a replacement CppClass. */
    static Identifier assertIntroduced(final Graph graph, final Declarator object) {
        final var introduced = declaration(graph, object).typeIdentifier().orElseThrow();
        assertTrue(graph.identifierDeclarationClaims().contains(introduced));
        assertEquals(Set.of(graph.scope(introduced).orElseThrow()),graph.incoming(introduced,Relation.DECLARES));
        assertEquals(DeclarationKind.TYPE_DECLARATION,graph.declarationKind(introduced).orElseThrow());
        assertEquals(introduced.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,
            graph.property(introduced,Properties.DECLARATION_ORDER).orElseThrow());
        assertTrue(targets(graph,introduced,Relation.REFERS_TO).isEmpty());
        assertEquals(List.of(introduced),targets(graph,type(graph,introduced),Relation.TYPE_DECLARATION));
        assertSame(type(graph,introduced),element(graph,type(graph,object)));
        return introduced;
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }

    private static Declaration declaration(final Graph graph, final Declarator node) {
        return assertInstanceOf(Declaration.class, graph.parent(node).orElseThrow());
    }

    private static void assertReference(final Graph graph, final Declarator use, final Node expected) {
        assertEquals(List.of(expected), targets(graph, declaration(graph, use).typeIdentifier().orElseThrow(), Relation.REFERS_TO));
    }

    private static void assertMismatch(final String source, final Diagnostic error, final String name,
                                       final String written, final String actual, final int offset) {
        assertEquals(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY, error.code());
        assertEquals(List.of(name, written, actual), error.parameters());
        assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
        assertEquals(name, text(source, error));
        assertEquals(offset, error.fragment().orElseThrow().begin().offset());
    }

    private static NamedCall call(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(n -> n.name().equals(name)).findFirst().orElseThrow();
    }
}
