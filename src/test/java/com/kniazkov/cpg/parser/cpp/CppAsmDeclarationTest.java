/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.dataflow.LocalReachingDefinitions;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.AsmDeclaration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CppAsmDeclarationTest {

    @Test
    void exactIssueFixturePreservesOpaqueDeclarationAndFollowingPrototype() throws Exception {
        final String text = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/declarations/asm.cpp"));
        assertEquals("asm(\"nop\"); int tail();\n", text);
        for (final var config : List.of(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build(),
            ParserConfiguration.builder(Language.CPP03).build())) {
            try (var parser = new Parser(config)) {
                final var original = parser.parse(text);
                for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                    final var unit = (TranslationUnit) graph.root();
                    assertEquals(2, unit.declarations().size());
                    final var asm = assertInstanceOf(AsmDeclaration.class, unit.declarations().getFirst());
                    assertEquals("nop", asm.operand().value());
                    assertEquals("\"nop\"", CppMacroArgumentCountStatementTest.text(text, asm.operand()));
                    assertEquals("asm(\"nop\");", CppMacroArgumentCountStatementTest.text(text, asm));
                    assertSame(asm, graph.parent(asm.operand()).orElseThrow());
                    assertEquals("tail", unit.functions().getFirst().name());
                    assertTrue(unit.functions().getFirst().bodyOptional().isEmpty());
                    assertTrue(graph.nodes().stream().flatMap(n -> graph.edges(n).stream()).noneMatch(e -> e.relation() == Relation.CALLS));
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void blockAsmStopsProofOfFlowButKeepsLaterNamesAndAdjacentStrings() throws Exception {
        final String text = "int f(){ int x=1; asm(\"no\" /* gap */ \"p\"); return x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var f = ((TranslationUnit) graph.root()).functions().getFirst();
                final var x = assertInstanceOf(Declaration.class, f.body().statements().getFirst()).declarators().getFirst();
                final var asm = assertInstanceOf(AsmDeclaration.class, f.body().statements().get(1));
                assertEquals("nop", asm.operand().value());
                assertEquals(2, asm.operand().parts().size());
                assertEquals("\"no\" /* gap */ \"p\"", CppMacroArgumentCountStatementTest.text(text, asm.operand()));
                final var returned = assertInstanceOf(Return.class, f.body().statements().getLast());
                final var read = assertInstanceOf(Variable.class, returned.expression().orElseThrow());
                assertSame(x, CppFunctionMacroExpansionStatementTest.only(graph, read, Relation.REFERS_TO));
                assertFalse(graph.incoming(asm, Relation.CFG_NEXT).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, asm, Relation.CFG_NEXT).isEmpty());
                assertTrue(DirectiveLifecycleChecks.targets(graph, asm, Relation.CFG_EVALUATES).isEmpty());
                assertTrue(graph.incoming(returned, Relation.CFG_NEXT).isEmpty());
                assertFalse(LocalReachingDefinitions.reads(graph, f).containsKey(read));
                assertTrue(DirectiveLifecycleChecks.targets(graph, read, Relation.DFG_READ).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void malformedAndOutsideProfileAsmRecoverWithoutSwallowingNextDeclaration() throws Exception {
        final String text = "asm(\"nop\"; int one(); asm(L\"nop\"); int two(); "
            + "asm(\"nop\" : : : \"memory\"); int three(); "
            + "int f(){ asm(\"nop\"; int x=1; asm volatile(\"nop\"); return x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var original = parser.parse(text);
            for (final var graph : List.of(original, DirectiveLifecycleChecks.roundTrip(original))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(List.of("one", "two", "three", "f"), unit.functions().stream().map(Function::name).toList());
                final var missing = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(0));
                assertEquals("expectedToken", missing.code());
                assertEquals(";", CppMacroArgumentCountStatementTest.text(text, missing.children(Identifiers.ERROR_LOCATION).getFirst()));
                final var wide = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(2));
                assertEquals("syntax.unsupportedAsmOperand", wide.code());
                assertEquals("L\"nop\"", CppMacroArgumentCountStatementTest.text(text, wide.children(Identifiers.ERROR_LOCATION).getFirst()));
                final var extended = assertInstanceOf(ErrorDeclaration.class, unit.declarations().get(4));
                assertEquals("expectedToken", extended.code());
                assertEquals(":", CppMacroArgumentCountStatementTest.text(text, extended.children(Identifiers.ERROR_LOCATION).getFirst()));
                final var body = unit.functions().getLast().body();
                assertInstanceOf(ErrorStatement.class, body.statements().get(0));
                assertInstanceOf(Declaration.class, body.statements().get(1));
                assertInstanceOf(ErrorStatement.class, body.statements().get(2));
                assertInstanceOf(Return.class, body.statements().get(3));
                assertEquals(5, DiagnosticCollector.collect(graph).size());
                assertTrue(graph.nodes().stream().noneMatch(AsmDeclaration.class::isInstance));
            }
        }
    }

    @Test
    void classMemberAsmAndMissingTerminatorsDoNotFabricateDeclarations() throws Exception {
        final String text = "class C { asm(\"nop\"); }; int tail(); asm(\"nop\") int next; "
            + "int f(){ asm(\"nop\") int x=1; return x; }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(text);
            final var root = (TranslationUnit) graph.root();
            assertTrue(root.classes().isEmpty());
            assertEquals(List.of("tail", "f"), root.functions().stream().map(Function::name).toList());
            assertTrue(root.declarations().stream().filter(Declaration.class::isInstance).map(Declaration.class::cast)
                .anyMatch(group -> group.declarators().getFirst().name().equals("next")));
            final var statements = root.functions().getLast().body().statements();
            assertInstanceOf(ErrorStatement.class, statements.getFirst());
            assertInstanceOf(Declaration.class, statements.get(1));
            assertInstanceOf(Return.class, statements.getLast());
            assertEquals(3, DiagnosticCollector.collect(graph).size());
        }
    }

    @Test
    void builderAndReplacementRetainOneOperandWithoutChangingOriginal() throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build())) {
            final var graph = parser.parse("asm(\"nop\"); class C {}; int f();");
            final var root = (TranslationUnit) graph.root();
            final var asm = assertInstanceOf(AsmDeclaration.class, root.declarations().getFirst());
            final var child = asm.type().children().iterator().next();
            assertEquals(Identifiers.OPERAND, child.tag());
            assertSame(StringLiteral.TYPE, child.type());
            final var builder = asm.type().builder();
            assertFalse(builder.valid());
            assertTrue(builder.setChildren(child.tag(), List.of(asm.operand())));
            assertSame(asm.operand(), assertInstanceOf(AsmDeclaration.class, builder.create()).operand());
            final var other = assertInstanceOf(AsmDeclaration.class, ((TranslationUnit) parser.parse("asm(\"\");").root()).declarations().getFirst());
            final var changed = assertInstanceOf(TranslationUnit.class, NodeReplacer.replace(root, Map.of(asm.operand(), other.operand())).orElseThrow());
            assertEquals("", assertInstanceOf(AsmDeclaration.class, changed.declarations().getFirst()).operand().value());
            assertEquals("nop", asm.operand().value());
            assertSame(root.classes().getFirst(), changed.classes().getFirst());
            assertSame(root.functions().getFirst(), changed.functions().getFirst());
        }
    }
}
