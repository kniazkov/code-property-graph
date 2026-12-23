/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.DirectiveOccurrence;
import com.kniazkov.cpg.tree.cpp.InactiveCode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One public end-to-end acceptance sample, not another statement coverage group. */
class PreprocessorAcceptanceTest {
    static final Path FIXTURE = Path.of("src/test/resources/fixtures/cpp/03/PreprocessingAcceptance.cpp");

    @Test
    void completePreprocessingSampleRetainsBothStringOriginsAfterJson() throws Exception {
        final String source = Files.readString(FIXTURE);
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(new StringSource("acceptance.cpp", source));
            check(original, source);
            check(GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(original)), source);
        }
    }

    static void check(final Graph graph, final String source) {
        assertEquals(List.of(), DiagnosticCollector.collect(graph));
        final var functions = assertInstanceOf(TranslationUnit.class, graph.root()).functions();
        assertEquals(List.of("ok"), functions.stream().map(function -> function.name()).toList());
        final var body = functions.getFirst().body().statements();
        assertEquals(2, body.size());
        final var call = assertInstanceOf(NamedCall.class,
            assertInstanceOf(ExpressionStatement.class, body.getFirst()).expression().orElseThrow());
        assertEquals("log", call.name());
        assertEquals(1, call.arguments().size());
        final var literal = assertInstanceOf(StringLiteral.class, call.arguments().getFirst());
        assertFalse(literal.wide());
        assertEquals("tile:16", literal.value());
        assertEquals(List.of("tile:", "16"), literal.parts().stream().map(part -> part.value()).toList());
        assertEquals(List.of("\"tile:\"", "\"16\""), literal.parts().stream().map(part -> part.spelling()).toList());
        assertTrue(literal.parts().stream().noneMatch(part -> part.wide()));
        final var written = literal.parts().getFirst();
        final var generated = literal.parts().getLast();
        // The first token is physically written, the second comes from the exact macro emission.
        assertEquals("\"tile:\"", text(source, written));
        assertEquals("STR(16)", text(source, generated));
        assertTrue(graph.edges(written).stream().noneMatch(edge -> edge.relation() == Relation.STRING_PART_ORIGIN));
        final var token = only(graph, generated, Relation.STRING_PART_ORIGIN);
        assertEquals("\"16\"", graph.property(token, Properties.NAME).orElseThrow());
        final var expansion = only(graph, generated, Relation.HAS_MACRO_EXPANSION);
        assertEquals("STR", graph.property(expansion, Properties.NAME).orElseThrow());
        assertSame(expansion, only(graph, literal, Relation.HAS_MACRO_EXPANSION));
        assertEquals("#define STR(x) #x", text(source, only(graph, expansion, Relation.HAS_MACRO_DEFINITION)));
        final var argument = only(graph, generated, Relation.MACRO_ARGUMENT_ORIGIN);
        assertEquals("16", text(source, argument));
        assertSame(argument, only(graph, token, Relation.MACRO_ARGUMENT_ORIGIN));
        assertSame(argument, only(graph, only(graph, expansion, Relation.HAS_MACRO_INVOCATION), Relation.HAS_MACRO_ARGUMENT));
        assertEquals("#", text(source, only(graph, token, Relation.MACRO_TOKEN_ORIGIN)));
        final var result = assertInstanceOf(IntegerLiteral.class,
            assertInstanceOf(Return.class, body.getLast()).expression().orElseThrow());
        assertEquals(16, result.value());
        final var returnExpansion = only(graph, result, Relation.HAS_MACRO_EXPANSION);
        assertEquals("WIDTH", graph.property(returnExpansion, Properties.NAME).orElseThrow());
        assertEquals("WIDTH", text(source, result));
        final var condition = graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast).filter(directive -> directive.name().equals("if")).findFirst().orElseThrow();
        final var conditionExpansion = only(graph, condition, Relation.HAS_MACRO_EXPANSION);
        assertEquals("WIDTH", graph.property(conditionExpansion, Properties.NAME).orElseThrow());
        assertNotSame(conditionExpansion, returnExpansion);
        final var widthDefinition = only(graph, returnExpansion, Relation.HAS_MACRO_DEFINITION);
        assertEquals("#define WIDTH 16", text(source, widthDefinition));
        assertSame(widthDefinition, only(graph, conditionExpansion, Relation.HAS_MACRO_DEFINITION));
        final var inactive = graph.nodes().stream().filter(InactiveCode.class::isInstance).toList();
        assertEquals(1, inactive.size());
        assertEquals("#error wrong", text(source, inactive.getFirst()).strip());
        assertTrue(graph.nodes().stream().filter(DirectiveOccurrence.class::isInstance)
            .map(DirectiveOccurrence.class::cast).noneMatch(directive -> directive.name().equals("error")));
    }

    private static Node only(final Graph graph, final Node node, final Relation relation) {
        final var matches = graph.edges(node).stream().filter(edge -> edge.relation() == relation)
            .map(edge -> edge.node()).toList();
        assertEquals(1, matches.size(), relation.toString());
        return matches.getFirst();
    }

    private static String text(final String source, final Node node) {
        final var range = node.fragment().orElseThrow();
        return source.substring(range.begin().offset(), range.end().offset());
    }
}
