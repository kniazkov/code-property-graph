/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.DefaultArgumentCorpusSupport.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.DefaultArguments;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Diagnostic;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "8.3.6/4", title = "Adding and Redefining Default Arguments", missing = {
    "T1 proves availability at the original declarations and identity omitted-argument application from the visible prefix. Nonidentity invocation conversions (#693), contextual evaluation and invocation data flow (#686, #687) remain unproved.",
    "Complete class/member and out-of-class contexts (#386, #415), namespace regions and qualified lookup (#395), and template declarations (#550) remain outside the supported prefix proof.",
    "Unbraced synthetic and labeled declaration scopes, unresolved alternatives and other unproved declaration/type histories do not establish a complete default set."
})
class CppDefaultArgumentAdditionStatementTest {
    @Test
    void t1OriginalCorpusLaterPrototypeSuppliesTheSameSlotToTheDefinition() throws Exception {
        final var corpus = original(4);
        for (final var view : corpus.views()) {
            final var graph = view.graph();
            final var fs = functions(graph,"f");
            assertEquals(3,fs.size());
            final var prototype = fs.getFirst();
            final var addition = fs.get(1);
            final var definition = fs.getLast();
            final var origin = addition.parameters().getLast();
            ownDefault(graph,corpus.source(),origin,"int = 7","7");
            assertEquals(corpus.path().toString(),origin.fragment().orElseThrow().source().name());
            assertTrue(prototype.parameters().stream().allMatch(p -> p.defaultArgument().isEmpty()));
            assertTrue(definition.parameters().stream().allMatch(p -> p.defaultArgument().isEmpty()));
            assertFalse(prototype.bodyOptional().isPresent());
            assertTrue(definition.bodyOptional().isPresent());
            assertTrue(available(graph,prototype,DefaultArguments.Status.COMPLETE).slots().isEmpty());
            for (final var owner : List.of(addition,definition)) {
                final var slots = available(graph,owner,DefaultArguments.Status.COMPLETE).slots();
                assertEquals(List.of(1),slots.stream().map(DefaultArguments.Slot::position).toList());
                assertSame(origin,slots.getFirst().parameter());
                assertSame(origin.defaultArgument().orElseThrow(),slots.getFirst().expression());
                assertSame(graph.functionType(prototype).orElseThrow(),graph.functionType(owner).orElseThrow());
            }
            final var signature = graph.functionSignature(graph.functionType(prototype).orElseThrow()).orElseThrow();
            assertEquals(2,signature.parameters().size());
            assertEquals(ComputedType.Kind.INT,signature.result().kind());
            assertTrue(signature.parameters().stream().allMatch(t -> t.kind() == ComputedType.Kind.INT));
            for (final var owner : fs) {
                assertEquals(signature.parameters(),owner.parameters().stream().map(p -> type(graph,p)).toList());
            }
            final var call = call(graph,"f");
            assertEquals("f(3)",text(corpus.source(),call));
            assertEquals(List.of("3"),call.arguments().stream().map(a -> text(corpus.source(),a)).toList());
            omitted(graph,call,fs,view.selected());
            assertTrue(DiagnosticCollector.collect(graph).isEmpty());
        }
    }

    @Test
    void t2TextualRedefinitionEvenOfIdenticalExpressionReportsOnlyTheSecondWrittenDefault() throws Exception {
        // The second vector describes an ill-formed repetition, with no .cpp in the corpus.
        final String source = "int f(int a = 1); int f(int a = 1); int f(int a); int tail(int a = 2);";
        for (final boolean selected : List.of(false,true)) {
            final var builder = ParserConfiguration.builder(Language.CPP03);
            if (selected) builder.analysis(AnalysisResult.DEFAULT_ARGUMENTS);
            try (var parser = new Parser(builder.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var fs = functions(graph,"f");
                    assertEquals(3,fs.size());
                    final var first = fs.getFirst().parameters().getFirst();
                    final var second = fs.get(1).parameters().getFirst();
                    ownDefault(graph,source,first,"int a = 1","1");
                    ownDefault(graph,source,second,"int a = 1","1");
                    assertNotSame(first.defaultArgument().orElseThrow(),second.defaultArgument().orElseThrow());
                    assertSame(first,available(graph,fs.getFirst(),DefaultArguments.Status.COMPLETE).slots().getFirst().parameter());
                    assertTrue(available(graph,fs.get(1),DefaultArguments.Status.UNPROVEN).slots().isEmpty());
                    assertTrue(available(graph,fs.getLast(),DefaultArguments.Status.UNPROVEN).slots().isEmpty());
                    assertTrue(graph.incoming(second,Relation.AVAILABLE_DEFAULT).isEmpty());
                    final var reports = DiagnosticCollector.findings(graph);
                    assertEquals(1,reports.size());
                    final var diagnostic = reports.getFirst().diagnostic();
                    assertEquals(List.of(second),reports.getFirst().anchors());
                    assertEquals(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT,diagnostic.code());
                    assertEquals(Diagnostic.Phase.SEMANTIC,diagnostic.phase());
                    assertEquals(List.of("1"),diagnostic.parameters());
                    assertEquals("1",text(source,diagnostic));
                    assertEquals(second.defaultArgument().orElseThrow().fragment().orElseThrow().begin(),
                        diagnostic.fragment().orElseThrow().begin());
                    assertEquals("2",text(source,available(graph,functions(graph,"tail").getFirst(),
                        DefaultArguments.Status.COMPLETE).slots().getFirst().expression()));
                }
            }
        }
    }

    @Test
    void exactGoatAndIndependentPrefixWitnessesProveOrderedOriginAndNoSubstitution() throws Exception {
        final var evidence = new DefaultArgumentPassTest();
        evidence.exactGoatAndIndependentSelectionRetainDistinctOrigins();
        evidence.prototypeDefinitionOverloadAndAliasUseTheExactSameCanonicalTypeOnly();
        evidence.duplicateAndGapReportsAnchorOnlyTheActualOffendingDeclaration();
        evidence.laterUnknownCannotPoisonEarlierProofUnknownAndInvalidNestedRemainUnproven();
        evidence.completeIdentityDefaultsSelectOmittedCallsWithoutExecutingTheirSourceAndNotAcrossUnits();
        evidence.otherSelectedProductsAndSyntaxOnlyDoNotIndexAvailabilityOrReportItsErrors();
        evidence.selectedPassPreservesMalformedImportedFactsWithoutFallbackAndIsIdempotent();
    }

    @Test
    void independentBlockHistoryWitnessesProveScopeSeparationAndConservativeRecovery() throws Exception {
        final var evidence = new CppLocalDefaultArgumentTest();
        evidence.eachActualBlockHasAnIndependentPrefixIncludingNestedAndSiblingScopes();
        evidence.localDuplicateGapOverloadAndUnknownLaterOnlyAffectTheirOwnPrefix();
        evidence.directShadowConflictAndHeaderConflictNeverSupplyDefaultButNestedShadowCan();
        evidence.labelledMemberAndOtherUnsupportedScopesDoNotBecomeSources();
        evidence.importedForeignSiblingLateOrCorruptOwnerCannotProveALocalSlot();
        evidence.writtenLocalDefaultsSupplyOnlyTheActualVisibleLocalDeclaration();
    }
}
