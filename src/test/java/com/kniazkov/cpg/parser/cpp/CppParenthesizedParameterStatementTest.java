/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppParenthesizedParameterTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.2/7", title = "Parenthesized Type-Name in Parameters", missing = {
    "T2: the exact original f(g) retains lexical g but no proved argument type or call result; implicit function-to-pointer conversion (#444, #468) and class-valued argument semantics remain unproved. Fixed indirect pointer calls with supported arguments are a separate proved subset.",
    "The exact g(C()) argument needs function-style construction/temporary and conversion semantics (#464, #451, #468); no runtime assertion is evaluated by CPG.",
    "Standalone bare function type-id computation, other recursive grouped/suffixed declarators and contextual type-id/cast forms beyond bare names and redundant grouping remain separate (#414, #464, #551); full error recovery for unproved types is not generalized."
})
class CppParenthesizedParameterStatementTest {
    private static final Path CORPUS = Path.of("specifications/cpp/03/tests/8.2-7/t_8_2_7_001.cpp");

    private static Parser parser() {
        // This preserves the original include and source. A stub permits
        // analysis without claiming the real assertion macro's semantics.
        return new Parser(ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).build());
    }

    @Test
    void t1ExactOriginalClassTypeNameBecomesFunctionPointerParameter() throws Exception {
        final String source = Files.readString(CORPUS);
        final String table = Files.readString(Path.of("specifications/cpp/03/statements/8.2-7.md"));
        assertTrue(table.contains("| T1 | `void f(int(C))` | parameter is a function pointer |"));
        try (var parser = parser()) {
            final var raw = parser.parse(new StringSource(CORPUS.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var c = ((TranslationUnit)graph.root()).classes().getFirst();
                final var f = function(graph,"f");
                final var g = function(graph,"g");
                final var param = f.parameters().getFirst();
                assertEquals("int(C)",text(source,param));
                assertTrue(param.name().isEmpty());
                final var token = inner(param).typeIdentifier().orElseThrow();
                assertEquals("C",text(source,token));
                assertEquals(List.of(c),targets(graph,token,Relation.REFERS_TO));
                final var pointer = type(graph,param);
                assertEquals(ComputedType.Kind.POINTER,pointer.kind());
                assertSame(graph.functionType(g).orElseThrow(),element(graph,pointer));
                assertSame(element(graph,pointer),target(graph,param,Relation.HAS_WRITTEN_TYPE));
                final var signature = graph.functionSignature(element(graph,pointer)).orElseThrow();
                assertEquals(ComputedType.Kind.INT,signature.result().kind());
                assertEquals(List.of(type(graph,c)),signature.parameters());
                assertEquals(List.of(pointer),CppFunctionTypeTest.signature(graph,f).parameters());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void t2ExactOriginalFunctionArgumentAndConstructorSyntaxDoNotInventConversions() throws Exception {
        final String source = Files.readString(CORPUS);
        final String table = Files.readString(Path.of("specifications/cpp/03/statements/8.2-7.md"));
        assertTrue(table.contains("| T2 | `f(g)` | passes a function |"));
        try (var parser = parser()) {
            final var raw = parser.parse(new StringSource(CORPUS.toString(),source));
            for (final var graph : List.of(raw,CppFunctionTypeTest.roundTrip(raw))) {
                final var call = call(graph,"f");
                assertEquals("f(g)",text(source,call));
                final var arg = assertInstanceOf(Variable.class,call.arguments().getFirst());
                assertEquals("g",text(source,arg));
                assertEquals(List.of(function(graph,"g")),targets(graph,arg,Relation.REFERS_TO));
                assertTrue(targets(graph,arg,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                final var nested = call(graph,"g");
                assertEquals("g(C())",text(source,nested));
                assertEquals("C()",text(source,nested.arguments().getFirst()));
                assertTrue(targets(graph,nested,Relation.CALLS).isEmpty());
                assertTrue(targets(graph,nested,Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void independentRuleWitnessesCoverLexicalChoiceAndAbstractTypeId() throws Exception {
        final var evidence = new CppParenthesizedParameterTest();
        evidence.exactIssueHasTwoActualSyntaxAlternativesAndOneCommittedFunctionParameter();
        evidence.knownTypeExtraGroupingPrototypeAndDefinitionShareSignatureAndSelectVisibleDefinition();
        evidence.valueAbsentLaterAndEarlierParameterNamesChooseGroupedDeclaration();
        evidence.conflictingCategoryRetainsAlternativesAndPossibleNameShadowsWithoutFakeType();
        evidence.macroRangeAndSelectiveReferencesKeepRealInnerTypeName();
        evidence.existingAbstractTypeIdsUseTypeNamesNotParameterNames();
        evidence.legacyUnorderedAndUnprovedGroupedSyntaxCannotClaimATypeOrCall();
    }
}
