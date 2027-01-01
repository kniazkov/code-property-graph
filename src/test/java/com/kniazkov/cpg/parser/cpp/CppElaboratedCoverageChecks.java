/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CppElaboratedCoverageChecks {
    static final Path CORPUS = Path.of("specifications/cpp/03");

    private CppElaboratedCoverageChecks() {}

    static Parser originalParser() {
        // Declaration-only preprocessor fixture, not a native cassert implementation.
        return new Parser(ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build());
    }

    static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph, CppFunctionTypeTest.roundTrip(graph));
    }

    static Identifier base(final Graph graph, final Declarator object) {
        return assertInstanceOf(Declaration.class, graph.parent(object).orElseThrow()).typeIdentifier().orElseThrow();
    }

    static void span(final Node node, final int begin, final int end) {
        final var fragment = node.fragment().orElseThrow();
        assertEquals(begin, fragment.begin().offset());
        assertEquals(end, fragment.end().offset());
    }

    static void ref(final Graph graph, final Declarator object, final Node target) {
        assertEquals(List.of(target), targets(graph, base(graph, object), Relation.REFERS_TO));
    }

    static void unproved(final Graph graph, final Declarator object) {
        assertTrue(targets(graph, object, Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph, base(graph, object), Relation.REFERS_TO).isEmpty());
        assertFalse(graph.identifierDeclarationClaims().contains(base(graph, object)));
    }

    static void noMemberExecutionProof(final Graph graph) {
        final var accesses = graph.treeNodes().stream().filter(MemberAccess.class::isInstance).toList();
        assertFalse(accesses.isEmpty());
        assertTrue(accesses.stream().allMatch(access -> targets(graph, access, Relation.HAS_TYPE).isEmpty()));
        final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(call -> call.name().equals("assert")).toList();
        assertEquals(1, calls.size());
        assertTrue(targets(graph, calls.getFirst(), Relation.CALLS).isEmpty());
    }

    static void negative(final String relative, final String code, final List<String> args,
                         final int begin, final int end) throws Exception {
        final Path file = CORPUS.resolve(relative);
        final String source = Files.readString(file);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                final var unit = (TranslationUnit) graph.root();
                assertTrue(unit.classes().isEmpty());
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(1, errors.size());
                final var error = errors.getFirst();
                assertEquals(code, error.code());
                assertEquals(Diagnostic.Phase.SEMANTIC, error.phase());
                assertEquals(args, error.parameters());
                span(error, begin, end);
                assertEquals(args.getFirst(), text(source, error));
                final var p = object(graph, "p");
                unproved(graph, p);
                if (code.equals(DiagnosticCodes.INVALID_ELABORATED_ALIAS)) {
                    assertEquals(ComputedType.Kind.INT, type(graph, function(graph, "main")).kind());
                    assertEquals(1, graph.treeNodes().stream().filter(node -> graph.declarationKind(node)
                        .orElse(null) == DeclarationKind.TYPE_ALIAS).count());
                }
            }
        }
    }

    static void actualHeaderAnchor(final Graph graph, final Identifier token, final Node scope) {
        assertTrue(graph.identifierDeclarationClaims().contains(token));
        assertEquals(DeclarationKind.TYPE_DECLARATION, graph.declarationKind(token).orElseThrow());
        assertEquals(Set.of(graph.scope(scope).orElseThrow()), graph.incoming(token, Relation.DECLARES));
        assertEquals(token.property(Properties.TOKEN_ORDINAL).orElseThrow()+1,
            graph.property(token, Properties.DECLARATION_ORDER).orElseThrow());
        assertTrue(targets(graph, token, Relation.REFERS_TO).isEmpty());
        assertEquals(List.of(token), targets(graph, type(graph, token), Relation.TYPE_DECLARATION));
    }
}
