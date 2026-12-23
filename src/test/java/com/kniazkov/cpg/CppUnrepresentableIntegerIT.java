/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppUnrepresentableIntegerIT extends CliTestSupport {
    @Test
    void packagedCliReportsSemanticFailureAtLiteralYetExportsExactTree() throws Exception {
        Files.copy(Path.of("src/test/resources/fixtures/cpp/03/literals/unrepresentable-integer.cpp"),
            temp.resolve("unrepresentable.cpp"));
        final var run = run("--language", "cpp03", "--cpp-data-model", "lp64", "unrepresentable.cpp", "--json", "bad.json");
        assertEquals(1, run.status(), run.error());
        assertEquals("unrepresentable.cpp:1:15: ERROR type.unrepresentableIntegerLiteral 18446744073709551616UL, UNSIGNED_LONG, 32, 64",
            run.error().strip());
        final var graph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("bad.json")));
        final var statements = assertInstanceOf(TranslationUnit.class, graph.root()).functions().getFirst().body().statements();
        final var call = assertInstanceOf(NamedCall.class,
            assertInstanceOf(ExpressionStatement.class, statements.getFirst()).expression().orElseThrow());
        final var literal = assertInstanceOf(IntegerLiteral.class, call.arguments().getFirst());
        assertEquals(BigInteger.ONE.shiftLeft(64), literal.exactValue());
        assertEquals("18446744073709551616UL", literal.spelling());
        final var report = DiagnosticCollector.collect(graph).getFirst();
        assertEquals(1, DiagnosticCollector.collect(graph).size());
        assertEquals(DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL, report.code());
        assertEquals(Diagnostic.Phase.SEMANTIC, report.phase());
        assertEquals(List.of("18446744073709551616UL", "UNSIGNED_LONG", "32", "64"), report.parameters());
        assertEquals(literal.fragment().orElseThrow().begin(), report.fragment().orElseThrow().begin());
        assertEquals(literal.fragment().orElseThrow().end(), report.fragment().orElseThrow().end());
        assertTrue(graph.edges(literal).stream().noneMatch(edge -> edge.relation() == Relation.HAS_TYPE));
        assertTrue(graph.property(literal, Properties.CONSTANT_VALUE).isEmpty());
        assertEquals(4, assertInstanceOf(IntegerLiteral.class, assertInstanceOf(Return.class,
            statements.getLast()).expression().orElseThrow()).value());
    }

    @Test
    void packagedCliDistinguishesProfileBoundaryAndMalformedToken() throws Exception {
        Files.writeString(temp.resolve("profile.cpp"), "int f() { return 4294967296UL; }\nint tail() { return 4; }\n");
        final var ilp = run("--language", "cpp03", "--cpp-data-model", "ilp32", "profile.cpp", "--json", "ilp32.json");
        assertEquals(1, ilp.status(), ilp.error());
        final var ilpGraph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("ilp32.json")));
        assertEquals(List.of("4294967296UL", "UNSIGNED_LONG", "32", "32"),
            DiagnosticCollector.collect(ilpGraph).getFirst().parameters());
        final var lp = run("--language", "cpp03", "--cpp-data-model", "lp64", "profile.cpp", "--json", "lp64.json");
        assertEquals(0, lp.status(), lp.error());
        final var lpGraph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("lp64.json")));
        assertTrue(DiagnosticCollector.collect(lpGraph).isEmpty());

        Files.writeString(temp.resolve("malformed.cpp"), "int f() { return 08; }\nint tail() { return 4; }\n");
        final var malformed = run("--language", "cpp03", "malformed.cpp", "--json", "malformed.json");
        assertEquals(1, malformed.status(), malformed.error());
        final var malformedGraph = GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("malformed.json")));
        final var report = DiagnosticCollector.collect(malformedGraph).getFirst();
        assertEquals(1, DiagnosticCollector.collect(malformedGraph).size());
        assertEquals("invalidInteger", report.code());
        assertEquals(Diagnostic.Phase.SYNTAX, report.phase());
        assertEquals(List.of("octalDigit"), report.parameters());
    }
}
