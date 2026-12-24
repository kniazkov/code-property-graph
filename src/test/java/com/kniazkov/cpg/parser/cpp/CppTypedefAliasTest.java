/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.parser.SourceProvider;
import com.kniazkov.cpg.parser.TranslationUnitOptions;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppTypedefAliasTest {
    @Test
    void exactFixtureTwoAliasesAndBareNamesShareCanonicalTypes() throws Exception {
        final String source = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/typedef-alias.cpp"));
        assertEquals("typedef int I, *IP; I n; IP p;\n", source);
        for (final var configuration : List.of(ParserConfiguration.builder(Language.CPP03).build(),
            ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build(),
            ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            try (var parser = new Parser(configuration)) {
                final var original = parser.parse(new StringSource("aliases.cpp", source));
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var aliases = (Declaration) unit.declarations().getFirst();
                    final var i = aliases.declarators().getFirst();
                    final var ip = aliases.declarators().getLast();
                    final var n = (Declaration) unit.declarations().get(1);
                    final var p = (Declaration) unit.declarations().get(2);
                    assertTrue(aliases.isTypedef());
                    assertTrue(aliases.typeIdentifier().isEmpty());
                    assertEquals(List.of("I", "IP"), aliases.declarators().stream().map(Declarator::name).toList());
                    final var ni = n.typeIdentifier().orElseThrow();
                    final var pi = p.typeIdentifier().orElseThrow();
                    assertEquals("I", n.typeName());
                    assertEquals("IP", p.typeName());
                    assertEquals("I", CppMacroArgumentCountStatementTest.text(source, ni));
                    assertEquals("IP", CppMacroArgumentCountStatementTest.text(source, pi));
                    assertTrue(graph.property(i, Properties.DECLARATION_ORDER).orElseThrow()
                        <= graph.property(ni, Properties.TOKEN_ORDINAL).orElseThrow());
                    assertTrue(graph.property(ip, Properties.DECLARATION_ORDER).orElseThrow()
                        <= graph.property(pi, Properties.TOKEN_ORDINAL).orElseThrow());
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.SYNTAX_ONLY) {
                        refers(graph, ni, null);
                        refers(graph, pi, null);
                    } else {
                        refers(graph, ni, i);
                        refers(graph, pi, ip);
                    }
                    if (configuration.analysisMode() == ParserConfiguration.AnalysisMode.FULL) {
                        final var base = type(graph, i);
                        final var pointer = type(graph, ip);
                        assertEquals(ComputedType.Kind.INT, base.kind());
                        assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                        assertSame(base, element(graph, pointer));
                        assertSame(base, type(graph, n.declarators().getFirst()));
                        assertSame(pointer, type(graph, p.declarators().getFirst()));
                    } else {
                        assertTrue(DirectiveLifecycleChecks.targets(graph, n.declarators().getFirst(), Relation.HAS_TYPE).isEmpty());
                    }
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void chainNestedScopeAndAmbiguousIncompatibleOrUnknownNamesDoNotGuess() throws Exception {
        final String source = "typedef int I; typedef I J; J n; "
            + "int f(){ typedef double I; I a; {int I; I b;} I c; return 0;} "
            + "I d; typedef I I; I e; Missing z; typedef Missing U; U w; "
            + "Later before; typedef int Later; Later after;";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("hiding.cpp", source)));
            final var aliases = graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                .filter(d -> d.name().equals("I") && ((Declaration) graph.parent(d).orElseThrow()).isTypedef()).toList();
            final var outer = aliases.stream().filter(d -> d.fragment().orElseThrow().begin().offset() == source.indexOf("I;")).findFirst().orElseThrow();
            final var inner = aliases.stream().filter(d -> d.fragment().orElseThrow().begin().offset() == source.indexOf("I; I a")).findFirst().orElseThrow();
            final var j = item(graph, "J");
            final var a = item(graph, "a");
            final var b = item(graph, "b");
            final var c = item(graph, "c");
            final var d = item(graph, "d");
            final var e = item(graph, "e");
            refers(graph, baseName(graph, j), outer);
            refers(graph, baseName(graph, item(graph, "n")), j);
            assertSame(type(graph, outer), type(graph, j));
            refers(graph, baseName(graph, a), inner);
            refers(graph, baseName(graph, c), inner);
            assertSame(type(graph, inner), type(graph, a));
            assertSame(type(graph, inner), type(graph, c));
            refers(graph, baseName(graph, b), null);
            assertNoType(graph, b);
            refers(graph, baseName(graph, d), outer);
            assertSame(type(graph, outer), type(graph, d));
            refers(graph, baseName(graph, e), outer);
            assertSame(type(graph, outer), type(graph, e)); // #366 proves the repeated typedef equivalent.
            final var z = item(graph, "z");
            refers(graph, baseName(graph, z), null);
            assertNoType(graph, z);
            final var w = item(graph, "w");
            refers(graph, baseName(graph, w), item(graph, "U"));
            assertNoType(graph, w);
            final var before = item(graph, "before");
            refers(graph, baseName(graph, before), null);
            assertNoType(graph, before);
            refers(graph, baseName(graph, item(graph, "after")), item(graph, "Later"));
        }
    }

    @Test
    void aliasesRetainMacroIncludeAndTranslationUnitIdentity() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("a.h", " ".repeat(220) + "typedef int I;\n"))).build();
        try (var parser = new Parser(configuration)) {
            final String source = "#include \"a.h\"\n#define ALIAS I\nALIAS n;\n";
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("macro.cpp", source)));
            final var alias = item(graph, "I");
            final var n = item(graph, "n");
            final var name = baseName(graph, n);
            assertEquals("I", name.name());
            assertEquals("ALIAS", CppMacroArgumentCountStatementTest.text(source, name));
            assertTrue(alias.fragment().orElseThrow().begin().offset() > name.fragment().orElseThrow().begin().offset());
            assertTrue(graph.property(alias, Properties.DECLARATION_ORDER).orElseThrow()
                <= graph.property(name, Properties.TOKEN_ORDINAL).orElseThrow());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, alias, Relation.FROM_INCLUDE).size());
            assertEquals(1, DirectiveLifecycleChecks.targets(graph, name, Relation.HAS_MACRO_EXPANSION).size());
            refers(graph, name, alias);
            assertSame(type(graph, alias), type(graph, n));
            final var project = parser.parseProjectUnits(List.of(
                new Parser.ProjectInput(new StringSource("same.cpp", "typedef int I; I a;"), TranslationUnitOptions.DEFAULT),
                new Parser.ProjectInput(new StringSource("same.cpp", "I b;"), TranslationUnitOptions.DEFAULT)));
            final var round = DirectiveLifecycleChecks.roundTrip(project);
            refers(round, baseName(round, item(round, "a")), item(round, "I"));
            refers(round, baseName(round, item(round, "b")), null);
            assertNoType(round, item(round, "b"));
        }
    }

    @Test
    void referencePointerAndArrayAliasesHaveExactCanonicalCv() throws Exception {
        final String source = "typedef const int CI; const CI scalar=1; const int direct=1; "
            + "typedef char *Pc; char c; const Pc pointer=&c; char *const directp=&c; "
            + "int n; typedef int &RI; RI r=n; int &directr=n; const RI deferred=n; const RI &deferred2=n; "
            + "typedef int A[2][3]; extern const A array; extern const int directarray[2][3];";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("cv.cpp", source)));
            final var scalar = item(graph, "scalar");
            final var ci = item(graph, "CI");
            refers(graph, baseName(graph, scalar), ci);
            assertSame(type(graph, ci), type(graph, scalar));
            assertSame(type(graph, scalar), type(graph, item(graph, "direct")));
            final var pointer = item(graph, "pointer");
            refers(graph, baseName(graph, pointer), item(graph, "Pc"));
            final var ptr = type(graph, pointer);
            assertEquals(CvQualifiers.CONST, ptr.qualifiers());
            assertEquals(CvQualifiers.NONE, element(graph, ptr).qualifiers());
            assertEquals(ComputedType.Kind.CHAR, element(graph, ptr).kind());
            assertSame(ptr, type(graph, item(graph, "directp")));
            final var ri = item(graph, "RI");
            final var r = item(graph, "r");
            refers(graph, baseName(graph, r), ri);
            assertSame(type(graph, ri), type(graph, r));
            assertSame(type(graph, r), type(graph, item(graph, "directr")));
            assertEquals(ComputedType.Kind.REFERENCE, type(graph, r).kind());
            final var topCv = item(graph, "deferred");
            final var composed = item(graph, "deferred2");
            refers(graph, baseName(graph, topCv), ri);
            refers(graph, baseName(graph, composed), ri);
            assertSame(type(graph, ri), type(graph, topCv));
            assertEquals(CvQualifiers.CONST, element(graph, type(graph, composed)).qualifiers());
            final var array = item(graph, "array");
            refers(graph, baseName(graph, array), item(graph, "A"));
            final var typed = type(graph, array);
            assertEquals(ComputedType.Kind.ARRAY, typed.kind());
            assertSame(typed, type(graph, item(graph, "directarray")));
            assertEquals(CvQualifiers.CONST, element(graph, element(graph, typed)).qualifiers());
            assertEquals(CvQualifiers.NONE, typed.qualifiers());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void legacyDeclarationWithoutIdentifierAndReplacementPreserveDeclaredSpelling() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse("typedef int I; I n;");
            final var unit = (TranslationUnit) graph.root();
            final var declaration = (Declaration) unit.declarations().getLast();
            final var name = declaration.typeIdentifier().orElseThrow();
            final var replacement = new Identifier(name.fragment().orElseThrow(), name.name());
            final var clone = assertInstanceOf(TranslationUnit.class,
                com.kniazkov.cpg.algorithms.NodeReplacer.replace(unit, Map.of(name, replacement)).orElseThrow());
            assertSame(replacement, ((Declaration) clone.declarations().getLast()).typeIdentifier().orElseThrow());
            final var legacy = new Declaration(declaration.fragment().orElseThrow(), "I", List.of(declaration.declarators().getFirst()));
            final var legacyGraph = DirectiveLifecycleChecks.roundTrip(Graph.builder().setRoot(legacy).create());
            assertTrue(((Declaration) legacyGraph.root()).typeIdentifier().isEmpty());
            assertEquals("I", ((Declaration) legacyGraph.root()).typeName());

            final var builder = Declaration.TYPE.builder();
            assertTrue(builder.setProperty(Properties.TYPE_NAME, "I"));
            assertTrue(builder.setChildren(Identifiers.DECLARATOR, declaration.initDeclarators()));
            assertTrue(builder.setChildren(Identifiers.TYPE_IDENTIFIER, List.of(new Identifier(null, "J"))));
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(Identifiers.TYPE_IDENTIFIER, List.of(name)));
            assertTrue(builder.valid());
        }
    }

    @Test
    void exactCorpusAndInvalidTypedefDefinitionRecoverWithNoInventedType() throws Exception {
        final var configuration = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(int);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(configuration)) {
            for (final String file : List.of("7.1.3-1/t_7_1_3_1_001.cpp", "8.1-2/t_8_1_2_001.cpp", "7.1.3-7/t_7_1_3_7_001.cpp")) {
                final String source = Files.readString(Path.of("specifications/cpp/03/tests", file));
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("corpus.cpp", source)));
                final String alias = file.startsWith("7.1.3-1") ? "MILES" : file.startsWith("8.1-2") ? "MyInt" : "RI";
                final String value = file.startsWith("7.1.3-1") ? "distance" : file.startsWith("8.1-2") ? "x" : "r";
                refers(graph, baseName(graph, item(graph, value)), item(graph, alias));
                assertSame(type(graph, item(graph, alias)), type(graph, item(graph, value)));
                if (file.startsWith("7.1.3-1")) {
                    refers(graph, baseName(graph, item(graph, "metricp")), item(graph, "KLICKSP"));
                    assertSame(type(graph, item(graph, "KLICKSP")), type(graph, item(graph, "metricp")));
                    assertSame(type(graph, item(graph, "MILES")), element(graph, type(graph, item(graph, "KLICKSP"))));
                }
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("invalid.cpp",
                "typedef int wrong(){return 0;} int valid(){return 1;}")));
            final var reports = DiagnosticCollector.collect(graph);
            assertEquals(1, reports.size());
            assertEquals("expectedToken", reports.getFirst().code());
            assertTrue(reports.getFirst().parameters().contains("supported typedef declarator"));
            assertEquals(1, DirectiveLifecycleChecks.value(graph, "valid").value());
            assertTrue(((TranslationUnit) graph.root()).functions().stream().noneMatch(f -> f.name().equals("wrong")));
        }
    }

    @Test
    void longAliasChainAndCyclesAreBoundedAndDoNotLeakAcrossTranslationUnits() throws Exception {
        final var source = new StringBuilder("typedef int T0; ");
        for (int i = 1; i < 600; i++) source.append("typedef T").append(i - 1).append(" T").append(i).append("; ");
        source.append("T599 value; typedef B A; typedef A B; B unknown;");
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(new StringSource("chain.cpp", source.toString()));
            assertSame(type(graph, item(graph, "T0")), type(graph, item(graph, "value")));
            refers(graph, baseName(graph, item(graph, "value")), item(graph, "T599"));
            refers(graph, baseName(graph, item(graph, "A")), null);
            refers(graph, baseName(graph, item(graph, "B")), item(graph, "A"));
            assertNoType(graph, item(graph, "unknown"));
        }
    }

    @Test
    void referenceAndArrayAliasTypesDoNotBecomeIndependentScalarStorage() throws Exception {
        final String source = "int f(){int i=1,j=2; typedef int& RI; RI r=i; r=3; r; "
            + "typedef int A[2]; A a; A b=a; a; return i+j;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("flow.cpp", source)));
            final var i = item(graph, "i");
            final var j = item(graph, "j");
            final var r = item(graph, "r");
            final var a = item(graph, "a");
            final var b = item(graph, "b");
            assertEquals(ComputedType.Kind.REFERENCE, type(graph, r).kind());
            assertEquals(ComputedType.Kind.ARRAY, type(graph, a).kind());
            assertSame(type(graph, a), type(graph, b));
            assertTrue(graph.incoming(r, Relation.DFG_INITIALIZES).isEmpty());
            // The currently unsupported array copy is preserved as syntax,
            // not published as a scalar initialization or an alias-storage fact.
            assertTrue(graph.incoming(b, Relation.DFG_INITIALIZES).isEmpty());
            for (final Node use : graph.treeNodes()) {
                if (use instanceof com.kniazkov.cpg.tree.Variable variable) {
                    if (List.of("i", "r", "a").contains(variable.name())) {
                        assertTrue(graph.incoming(use, Relation.DFG_READ).isEmpty());
                    } else if (variable.name().equals("j")) {
                        assertEquals(java.util.Set.of(j), graph.incoming(use, Relation.DFG_READ));
                    }
                }
            }
            assertSame(i, DirectiveLifecycleChecks.targets(graph, r.initializer().orElseThrow(), Relation.REFERS_TO).getFirst());
        }
    }

    @Test
    void equalAliasNamesInParallelTranslationUnitsRetainLocalBindingsAndTargetTypes() throws Exception {
        final var source = new StringSource("same.cpp", "typedef long I; I n; typedef I *IP; IP p;");
        final var models = List.of(com.kniazkov.cpg.parser.cpp.CppTargetDataModel.ILP32,
            com.kniazkov.cpg.parser.cpp.CppTargetDataModel.LP64, com.kniazkov.cpg.parser.cpp.CppTargetDataModel.ILP32);
        for (final int workers : new int[]{1, 2}) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).maxWorkers(workers).build())) {
                final var graph = DirectiveLifecycleChecks.roundTrip(parser.parseProjectUnits(models.stream().map(model ->
                    new Parser.ProjectInput(source, TranslationUnitOptions.DEFAULT.withCppDataModel(model))).toList()));
                final var units = ((com.kniazkov.cpg.tree.Project) graph.root()).translationUnits();
                final var longs = new java.util.ArrayList<ComputedType>();
                final var pointers = new java.util.ArrayList<ComputedType>();
                for (final var unit : units) {
                    final var alias = ((Declaration) unit.declarations().getFirst()).declarators().getFirst();
                    final var value = (Declaration) unit.declarations().get(1);
                    final var ptrAlias = ((Declaration) unit.declarations().get(2)).declarators().getFirst();
                    final var ptr = (Declaration) unit.declarations().getLast();
                    refers(graph, value.typeIdentifier().orElseThrow(), alias);
                    refers(graph, baseName(graph, ptrAlias), alias);
                    refers(graph, ptr.typeIdentifier().orElseThrow(), ptrAlias);
                    final var base = type(graph, alias);
                    final var pointer = type(graph, ptrAlias);
                    assertSame(base, type(graph, value.declarators().getFirst()));
                    assertSame(base, element(graph, pointer));
                    assertSame(pointer, type(graph, ptr.declarators().getFirst()));
                    longs.add(base);
                    pointers.add(pointer);
                }
                assertSame(longs.getFirst(), longs.getLast());
                assertNotSame(longs.getFirst(), longs.get(1));
                assertSame(pointers.getFirst(), pointers.getLast());
                assertNotSame(pointers.getFirst(), pointers.get(1));
            }
        }
    }

    @Test
    void arrayAliasCvVariantsPreserveBoundsElementsAndCanonicalUnqualifiedIdentity() throws Exception {
        final String source = "typedef int A[2]; A a; extern const A ca; extern volatile A va; extern const volatile A cva; "
            + "extern const int directc[2]; extern volatile int directv[2]; extern const volatile int directcv[2]; "
            + "typedef const int CA[2]; extern const CA same; typedef int *AP[2]; extern const AP cp; "
            + "extern int *const directp[2]; typedef int U[]; extern const U u; extern const int directu[];";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("array-cv.cpp", source)));
            final var unqualified = type(graph, item(graph, "a"));
            final var constArray = type(graph, item(graph, "ca"));
            final var volatileArray = type(graph, item(graph, "va"));
            final var constVolatileArray = type(graph, item(graph, "cva"));
            assertSame(type(graph, item(graph, "A")), unqualified);
            for (final var entry : Map.of(constArray, CvQualifiers.CONST, volatileArray, CvQualifiers.VOLATILE,
                constVolatileArray, CvQualifiers.CONST_VOLATILE).entrySet()) {
                final var type = entry.getKey();
                assertEquals(CvQualifiers.NONE, type.qualifiers());
                assertEquals(entry.getValue(), element(graph, type).qualifiers());
                assertEquals(List.of(unqualified), DirectiveLifecycleChecks.targets(graph, type, Relation.TYPE_UNQUALIFIED));
                assertEquals(java.math.BigInteger.TWO, type.arrayBound().orElseThrow());
            }
            assertSame(constArray, type(graph, item(graph, "directc")));
            assertSame(volatileArray, type(graph, item(graph, "directv")));
            assertSame(constVolatileArray, type(graph, item(graph, "directcv")));
            assertSame(constArray, type(graph, item(graph, "same")));
            final var cp = type(graph, item(graph, "cp"));
            assertSame(cp, type(graph, item(graph, "directp")));
            assertEquals(CvQualifiers.CONST, element(graph, cp).qualifiers());
            assertEquals(CvQualifiers.NONE, element(graph, element(graph, cp)).qualifiers());
            final var u = type(graph, item(graph, "u"));
            assertSame(u, type(graph, item(graph, "directu")));
            assertTrue(u.arrayBound().isEmpty());
            assertEquals(CvQualifiers.CONST, element(graph, u).qualifiers());
            assertEquals(List.of(type(graph, item(graph, "U"))), DirectiveLifecycleChecks.targets(graph, u, Relation.TYPE_UNQUALIFIED));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    private static Declarator item(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).findFirst().orElseThrow();
    }
    private static Identifier baseName(final Graph graph, final Declarator item) {
        return ((Declaration) graph.parent(item).orElseThrow()).typeIdentifier().orElseThrow();
    }
    private static ComputedType type(final Graph graph, final Node node) {
        final var types = DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE);
        assertEquals(1, types.size());
        return assertInstanceOf(ComputedType.class, types.getFirst());
    }
    private static ComputedType element(final Graph graph, final ComputedType node) {
        final var types = DirectiveLifecycleChecks.targets(graph, node, Relation.TYPE_ELEMENT);
        assertEquals(1, types.size());
        return assertInstanceOf(ComputedType.class, types.getFirst());
    }
    private static void assertNoType(final Graph graph, final Node node) {
        assertTrue(DirectiveLifecycleChecks.targets(graph, node, Relation.HAS_TYPE).isEmpty());
    }
    private static void refers(final Graph graph, final Node use, final Node target) {
        assertEquals(target == null ? List.of() : List.of(target), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
