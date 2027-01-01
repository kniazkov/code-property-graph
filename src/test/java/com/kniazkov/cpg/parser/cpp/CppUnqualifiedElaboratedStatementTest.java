/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppElaboratedCoverageChecks.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4.4/2", title = "Unqualified Elaborated Lookup", missing = {
    "General enumeration-name lookup and enumerator hiding, broader member and qualified/friend/template lookup contexts remain unproved (tasks #395, #409, #422, #424, #432, #434, #547, #550); direct ordinary hidden class/object/function identity is proved.",
    "The exact Node original proves the written injected class reference and canonical pointer type, not member-access typing, assignment or assertion execution (task #392)."
})
class CppUnqualifiedElaboratedStatementTest {
    @Test
    void actualNodeOriginalProvesInjectedNameNotMemberExecution() throws Exception {
        final var file=CORPUS.resolve("tests/3.4.4-2/t_3_4_4_2_001.cpp");
        final String source=Files.readString(file);
        try (var parser=originalParser()) {
            for (final var graph:variants(parser.parse(new StringSource(file.toString(),source)))) {
                final var unit=(TranslationUnit)graph.root();
                final var clazz=unit.classes().getFirst();
                final var next=object(graph,"next");
                final var n=object(graph,"n");
                span(base(graph,next),45,49);
                span(base(graph,n),78,82);
                assertSame(clazz,graph.parent(graph.parent(next).orElseThrow()).orElseThrow());
                ref(graph,next,clazz);
                ref(graph,n,clazz);
                assertSame(type(graph,clazz),element(graph,type(graph,next)));
                assertSame(type(graph,clazz),type(graph,n));
                assertSame(clazz,target(graph,type(graph,n),Relation.TYPE_DECLARATION));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                noMemberExecutionProof(graph);
            }
        }
    }

    @Test
    void actualMissingEnumHasSemanticDiagnosticNotAFakeClass() throws Exception {
        negative("tests/3.4.4-2/t_3_4_4_2_002.fail.cpp",
            DiagnosticCodes.MISSING_ELABORATED_ENUM,List.of("Missing"),5,12);
    }

    @Test
    void bareClassForwardDeclarationIsActualTypeDeclaration() throws Exception {
        final String source="class Forward; struct Forward* p;";
        try (var parser=new Parser(Language.CPP03)) {
            for (final var graph:variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();
                final var forward=unit.classes().getFirst();
                assertEquals("class Forward;",text(source,forward));
                assertFalse(forward.isDefinition());
                assertEquals(DeclarationKind.TYPE_DECLARATION,graph.declarationKind(forward).orElseThrow());
                assertEquals(Set.of(graph.scope(unit).orElseThrow()),graph.incoming(forward,Relation.DECLARES));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                ref(graph,object(graph,"p"),forward);
                assertSame(forward,target(graph,element(graph,type(graph,object(graph,"p"))),Relation.TYPE_DECLARATION));
            }
        }
    }

    @Test
    void nearestAliasAndWrongKeyStopButActualNonTypesAreSkipped() throws Exception {
        new CppElaboratedLookupTest().nearerAliasStopsLookupButActualValuesDoNotAndOrdinaryLookupIsUnchanged();
    }

    @Test
    void exactAbsenceIntroducesButUncertainRecoveryAndMacroSpellingDoNot() throws Exception {
        try (var parser=new Parser(Language.CPP03)) {
            for (final var graph:variants(parser.parse("void f(){Unknown*Maybe; struct Maybe* uncertain; struct Good* good;}"))) {
                unproved(graph,object(graph,"uncertain"));
                final var anchor=CppElaboratedObjectDeclarationTest.assertIntroduced(graph,object(graph,"good"));
                assertEquals(List.of(anchor),graph.identifierDeclarationClaims());
            }
            for (final var graph:variants(parser.parse("#define NAME P\nvoid f(class NAME*); struct P* later;"))) {
                final var slot=function(graph,"f").parameters().getFirst();
                assertEquals("class",slot.elaboratedClassKey().orElseThrow());
                assertTrue(targets(graph,slot,Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,slot.typeIdentifier().orElseThrow(),Relation.REFERS_TO).isEmpty());
                unproved(graph,object(graph,"later"));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
            }
        }
    }
    @Test
    void actualHiddenClassRemainsCanonicalBesideOrdinaryObjectAndFunction() throws Exception {
        CppHiddenElaboratedStatementTest.additionalUnqualifiedIdentity();
    }
}
