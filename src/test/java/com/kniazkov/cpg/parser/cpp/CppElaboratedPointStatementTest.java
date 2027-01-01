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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.1/5", title = "Point of Declaration for Elaborated Class Specifiers", missing = {
    "Named namespace, nested class/member and function-prototype contexts, friend declarations, and template/specialization/instantiation contexts remain unproved (tasks #395, #390, #409, #432, #434, #547, #550).",
    "The exact combined original recovers at namespace geom and (void)p; the original Local and Temp introductions and assertion execution remain unproved. Separate direct translation-unit header and block witnesses do not replace that original."
})
class CppElaboratedPointStatementTest {
    @Test
    void exactCombinedOriginalRetainsNamespaceAndCastRecovery() throws Exception {
        final var file = CORPUS.resolve("tests/3.3.1-5/t_3_3_1_5_001.cpp");
        final String source = Files.readString(file);
        try (var parser = originalParser()) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                final var unit = (TranslationUnit) graph.root();
                assertEquals(1, unit.classes().size());
                final var shape = unit.classes().getFirst();
                assertEquals("Shape", shape.name());
                assertFalse(shape.isDefinition());
                final var namespace = unit.declarations().stream().filter(ErrorDeclaration.class::isInstance)
                    .map(ErrorDeclaration.class::cast).findFirst().orElseThrow();
                span(namespace,34,114);
                assertEquals(List.of("type name","NAMESPACE"), namespace.parameters());
                final var recovery = assertInstanceOf(ErrorStatement.class,
                    function(graph, "inner").body().statements().getLast());
                span(recovery,158,166);
                assertEquals(List.of("expression","VOID"), recovery.parameters());
                final var errors = DiagnosticCollector.collect(graph);
                assertEquals(2, errors.size());
                span(errors.getFirst(),34,43);
                span(errors.getLast(),158,166);
                assertEquals(List.of("expectedToken","expectedToken"),errors.stream().map(Diagnostic::code).toList());
                assertEquals("namespace", text(source, errors.getFirst()));
                assertEquals("(void)p;", text(source, errors.getLast()));
                final var temp = object(graph, "p");
                span(base(graph,temp),141,145);
                assertEquals("Temp",text(source,base(graph,temp)));
                unproved(graph,temp);
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertFalse(graph.treeNodes().stream().filter(Identifier.class::isInstance).map(Identifier.class::cast)
                    .anyMatch(id -> id.name().equals("Local")));
                final var s = object(graph,"s");
                span(base(graph,s),187,192);
                ref(graph,s,shape);
                assertSame(type(graph,shape),element(graph,type(graph,s)));
                assertTrue(targets(graph,graph.treeNodes().stream().filter(NamedCall.class::isInstance)
                    .map(NamedCall.class::cast).filter(call -> call.name().equals("assert")).findFirst().orElseThrow(),
                    Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void exactGoatBlockIntroducesOnlyLocalAndDoesNotLeakOutside() throws Exception {
        final String goat = "struct T; void f() { struct T *p; struct Local *q; }";
        try (var parser = new Parser(Language.CPP03)) {
            for (final String source : List.of(goat,goat+" Local* outside;")) {
                for (final var graph : variants(parser.parse(source))) {
                    final var unit = (TranslationUnit) graph.root();
                    final var p=object(graph,"p");
                    final var q=object(graph,"q");
                    ref(graph,p, unit.classes().getFirst());
                    final var anchor=CppElaboratedObjectDeclarationTest.assertIntroduced(graph,q);
                    span(anchor,source.indexOf("Local"),source.indexOf("Local")+5);
                    assertEquals(List.of(anchor),graph.identifierDeclarationClaims());
                    assertNotEquals(graph.scope(unit),graph.scope(anchor));
                    if (source.endsWith("outside;")) unproved(graph,object(graph,"outside"));
                }
            }
        }
    }

    @Test
    void directHeaderReturnSlotsBodyAndLaterUsesShareActualAnchors() throws Exception {
        final String source="class A* h(A*,class B* p,B* other){A* a; B* b; return 0;} A* after; B* later; struct A{}; struct B{}; A av; B bv;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit=(TranslationUnit)graph.root();
                final var h=function(graph,"h");
                final var a=h.typeIdentifier().orElseThrow();
                final var b=h.parameters().get(1).typeIdentifier().orElseThrow();
                assertEquals(Set.of(a,b),Set.copyOf(graph.identifierDeclarationClaims()));
                span(a,6,7);
                span(b,source.indexOf("class B")+6,source.indexOf("class B")+7);
                actualHeaderAnchor(graph,a,unit);
                actualHeaderAnchor(graph,b,unit);
                assertEquals(List.of(a),targets(graph,h.parameters().getFirst().typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                assertEquals(List.of(b),targets(graph,h.parameters().getLast().typeIdentifier().orElseThrow(),Relation.REFERS_TO));
                for (final String name : List.of("a","after")) {
                    ref(graph,object(graph,name),a);
                    assertSame(type(graph,h),type(graph,object(graph,name)));
                }
                for (final String name : List.of("b","later")) {
                    ref(graph,object(graph,name),b);
                    assertSame(type(graph,h.parameters().get(1)),type(graph,object(graph,name)));
                }
                assertSame(type(graph,a),type(graph,object(graph,"av")));
                assertSame(type(graph,b),type(graph,object(graph,"bv")));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void siblingScopesAndEarlierUsesNeverAcquireAnotherLocalIdentity() throws Exception {
        final String source="void f(){Local before; struct Local* first; Local* middle; struct Local{}; Local late; {struct Other* a;} {struct Other* b;} } Local noLeak;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                unproved(graph,object(graph,"before"));
                unproved(graph,object(graph,"noLeak"));
                final var first=CppElaboratedObjectDeclarationTest.assertIntroduced(graph,object(graph,"first"));
                ref(graph,object(graph,"middle"),first);
                assertSame(type(graph,first),type(graph,object(graph,"late")));
                final var a=CppElaboratedObjectDeclarationTest.assertIntroduced(graph,object(graph,"a"));
                final var b=CppElaboratedObjectDeclarationTest.assertIntroduced(graph,object(graph,"b"));
                assertNotSame(type(graph,a),type(graph,b));
                assertNotEquals(graph.scope(a),graph.scope(b));
            }
        }
    }
}
