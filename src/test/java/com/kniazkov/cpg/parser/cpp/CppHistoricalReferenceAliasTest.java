/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppHistoricalReferenceAliasTest {
    @Test
    void exactFixturePlainAliasAndHistoricalCvFormsUseActualReferentTypes() throws Exception {
        final String fixture = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/lookup/reference-alias.cpp"));
        assertEquals("int n; typedef int &RI; RI r = n;\n", fixture);
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("plain.cpp", fixture)));
            final var ri = item(graph, "RI");
            final var r = item(graph, "r");
            assertSame(type(graph, ri), type(graph, r));
            assertSame(type(graph, item(graph, "n")), element(graph, type(graph, r)));
            refers(graph, baseName(graph, r), ri);
            assertEquals("RI", CppMacroArgumentCountStatementTest.text(fixture, baseName(graph, r)));

            final String source = "int n; typedef int &RI; RI plain=n; const RI bare=n; volatile RI barev=n; "
                + "const volatile RI barecv=n; RI& composed=n; const RI& c=n; volatile RI& v=n; "
                + "const volatile RI& cv=n; const int &dc=n; volatile int &dv=n; const volatile int &dcv=n; "
                + "typedef const int& CRI; volatile CRI& unioncv=n; const CRI& same=n; const CRI barec=n; "
                + "typedef volatile int& VRI; const VRI& reverse=n;";
            final var original = parser.parse(new StringSource("matrix.cpp", source));
            for (final var result : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var alias = item(result, "RI");
                final var reference = type(result, alias);
                for (final String name : List.of("plain", "bare", "barev", "barecv", "composed")) {
                    final var object = item(result, name);
                    refers(result, baseName(result, object), alias);
                    assertSame(reference, type(result, object));
                    assertEquals(CvQualifiers.NONE, type(result, object).qualifiers());
                    assertEquals(CvQualifiers.NONE, element(result, type(result, object)).qualifiers());
                }
                final var c = type(result, item(result, "c"));
                final var v = type(result, item(result, "v"));
                final var cv = type(result, item(result, "cv"));
                assertEquals(CvQualifiers.CONST, element(result, c).qualifiers());
                assertEquals(CvQualifiers.VOLATILE, element(result, v).qualifiers());
                assertEquals(CvQualifiers.CONST_VOLATILE, element(result, cv).qualifiers());
                assertSame(c, type(result, item(result, "dc")));
                assertSame(v, type(result, item(result, "dv")));
                assertSame(cv, type(result, item(result, "dcv")));
                assertSame(cv, type(result, item(result, "unioncv")));
                assertSame(cv, type(result, item(result, "reverse")));
                assertSame(c, type(result, item(result, "same")));
                assertSame(c, type(result, item(result, "barec")));
                for (final String name : List.of("c", "v", "cv", "unioncv", "reverse", "same", "barec")) {
                    assertEquals(CvQualifiers.NONE, type(result, item(result, name)).qualifiers());
                }
                final var constAlias = item(result, "CRI");
                refers(result, baseName(result, item(result, "unioncv")), constAlias);
                assertEquals("CRI", CppMacroArgumentCountStatementTest.text(source, baseName(result, item(result, "unioncv"))));
                assertTrue(DiagnosticCollector.collect(result).isEmpty());
            }
        }
    }

    @Test
    void pointerAndArrayReferentsQualifyAtTheHistoricalReferentLevel() throws Exception {
        final String source = "int n; int *p=&n; typedef int *&RIP; const RIP& cp=p; int *const &dp=p; "
            + "int a[3]; typedef int (&RA)[3]; const RA& ca=a; const int (&da)[3]=a; "
            + "typedef const RA& RCA; typedef RCA RCA; RCA same=a;";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("compound.cpp", source)));
            final var cp = item(graph, "cp");
            final var pointer = element(graph, type(graph, cp));
            assertEquals(ComputedType.Kind.POINTER, pointer.kind());
            assertEquals(CvQualifiers.CONST, pointer.qualifiers());
            assertEquals(CvQualifiers.NONE, element(graph, pointer).qualifiers());
            assertSame(type(graph, cp), type(graph, item(graph, "dp")));
            refers(graph, baseName(graph, cp), item(graph, "RIP"));
            final var ca = item(graph, "ca");
            final var array = element(graph, type(graph, ca));
            assertEquals(ComputedType.Kind.ARRAY, array.kind());
            assertEquals(java.math.BigInteger.valueOf(3), array.arrayBound().orElseThrow());
            assertEquals(CvQualifiers.NONE, array.qualifiers());
            assertEquals(CvQualifiers.CONST, element(graph, array).qualifiers());
            assertSame(type(graph, ca), type(graph, item(graph, "da")));
            final var aliases = graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
                .filter(d -> d.name().equals("RCA")).sorted(Comparator.comparingInt(d ->
                    graph.property(d, Properties.TOKEN_ORDINAL).orElseThrow())).toList();
            assertEquals(2, aliases.size());
            assertSame(type(graph, aliases.getFirst()), type(graph, aliases.getLast()));
            assertSame(type(graph, ca), type(graph, aliases.getFirst()));
            refers(graph, baseName(graph, item(graph, "same")), aliases.getFirst());
            assertSame(type(graph, item(graph, "same")), type(graph, ca));
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void onlyAliasMediatedReferenceCompositionIsAllowedAndUnknownTypeStaysUnknown() throws Exception {
        final String source = "typedef int &RI; RI *badp; RI badarray[2]; RI & &badr; int& const baddirect; "
            + "typedef Missing M; const M& unknown; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("bad.cpp", source)));
            final var types = DiagnosticCollector.collect(graph);
            assertEquals(List.of("type.invalidReferenceDeclarator", "type.invalidArrayElement",
                "type.invalidReferenceDeclarator", "syntax.qualifiedReference"),
                types.stream().map(d -> d.code()).toList());
            assertEquals(List.of(List.of("POINTER_TO_REFERENCE"), List.of("REFERENCE_ELEMENT"),
                List.of("REFERENCE_TO_REFERENCE"), List.of("const")), types.stream().map(d -> d.parameters()).toList());
            for (final String name : List.of("badp", "badarray", "badr", "unknown")) {
                final var object = item(graph, name);
                assertTrue(DirectiveLifecycleChecks.targets(graph, object, Relation.HAS_TYPE).isEmpty());
                refers(graph, baseName(graph, object), item(graph, name.equals("unknown") ? "M" : "RI"));
            }
            assertEquals(ComputedType.Kind.INT, type(graph, item(graph, "tail")).kind());
        }
    }

    @Test
    void typedHistoricalAliasDoesNotFabricateReferenceStorageOrExecution() throws Exception {
        final String source = "int f(){int i=1,j=2; typedef int& RI; const RI& r=i; r; return i+j;}";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = DirectiveLifecycleChecks.roundTrip(parser.parse(new StringSource("flow.cpp", source)));
            final var r = item(graph, "r");
            final var j = item(graph, "j");
            assertEquals(CvQualifiers.CONST, element(graph, type(graph, r)).qualifiers());
            assertTrue(graph.incoming(r, Relation.DFG_INITIALIZES).isEmpty());
            for (final Node node : graph.treeNodes()) {
                if (node instanceof com.kniazkov.cpg.tree.Variable variable) {
                    if (variable.name().equals("i") || variable.name().equals("r")) {
                        assertTrue(graph.incoming(variable, Relation.DFG_READ).isEmpty());
                    } else if (variable.name().equals("j")) {
                        assertEquals(java.util.Set.of(j), graph.incoming(variable, Relation.DFG_READ));
                    }
                }
            }
            refers(graph, r.initializer().orElseThrow(), item(graph, "i"));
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
        return assertInstanceOf(ComputedType.class, DirectiveLifecycleChecks.targets(graph, node, Relation.TYPE_ELEMENT).getFirst());
    }
    private static void refers(final Graph graph, final Node use, final Node target) {
        assertEquals(List.of(target), DirectiveLifecycleChecks.targets(graph, use, Relation.REFERS_TO));
    }
}
