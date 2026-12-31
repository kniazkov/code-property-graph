/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppInjectedClassPointTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.ClassNameIndex;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.math.BigInteger;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4/3", title = "Injected-Class-Name as a Member", missing = {
    "The exact original S pointer member resolves to the injected class name, but object member access, assignment target and assertion execution remain unproved (tasks #392, #445); the analyzer uses a declaration-only cassert stub.",
    "General member hiding and lookup in qualified, nested, inherited or template contexts, including constructor name interpretation, remain deferred (tasks #390, #391, #393, #409, #415, #420, #547)."
})
class CppInjectedClassMemberTest {
    @Test
    void actualOriginalSelfMemberUsesInjectedNameNotInventedFieldAccess() throws Exception {
        checkOriginal("3.4-3/t_3_4_3_001.cpp","S","s",List.of("self"));
    }

    @Test
    void ownScopeHidesOuterMixedBucketWithoutExpandingExternalLookup() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("injected-class-hidden-outer.cpp"));
        assertEquals("int S; struct S { S* own; }; int tail;\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source+"S* outside;"))) {
                final var clazz = ((TranslationUnit)graph.root()).classes().getFirst();
                assertOwnPointer(graph,clazz,clazz,object(graph,"own"));
                final var value = object(graph,"S");
                assertEquals(ComputedType.Kind.INT,type(graph,value).kind());
                final var out = object(graph,"outside");
                assertTrue(targets(graph,base(graph,out),Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,out,Relation.HAS_TYPE).isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
            }
            final String aliasConflict = "typedef int S; struct S { S* blocked; };";
            for (final var graph : variants(parser.parse(aliasConflict))) {
                final var blocked = object(graph,"blocked");
                final var body = ((TranslationUnit)graph.root()).classes().getFirst();
                assertTrue(ClassNameIndex.injectedClassName(graph,graph.scope(body).orElseThrow(),base(graph,blocked)).isEmpty());
                assertTrue(targets(graph,base(graph,blocked),Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,blocked,Relation.HAS_TYPE).isEmpty());
            }
            final String elaborated = "int S; struct S { S* own; void f(){struct S* deferred;} };";
            for (final var graph : variants(parser.parse(elaborated))) {
                final var body = ((TranslationUnit)graph.root()).classes().getFirst();
                assertOwnPointer(graph,body,body,object(graph,"own"));
                final var deferred = object(graph,"deferred");
                assertTrue(targets(graph,base(graph,deferred),Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,deferred,Relation.HAS_TYPE).isEmpty());
            }
            final String collision = "struct C { int C; C* blocked; };";
            for (final var graph : variants(parser.parse(collision))) {
                final var blocked = object(graph,"blocked");
                assertTrue(targets(graph,base(graph,blocked),Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,blocked,Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void directOwnValueAndKnownBoundArrayFieldsAreIncompleteButWrappersRetainType() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("injected-class-own-field.cpp"));
        for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var classes = ((TranslationUnit)graph.root()).classes();
                    final var anchor = classes.getFirst();
                    final var body = classes.get(1);
                    final var self = type(graph,anchor);
                    assertSame(self,type(graph,body));
                    assertSame(self,type(graph,object(graph,"bad")));
                    assertSame(self,type(graph,object(graph,"alias")));
                    final var cv = type(graph,object(graph,"cv"));
                    assertEquals(CvQualifiers.CONST,cv.qualifiers());
                    assertEquals(List.of(self),targets(graph,cv,Relation.TYPE_UNQUALIFIED));
                    final var array = type(graph,object(graph,"badArray"));
                    assertEquals(BigInteger.TWO,array.arrayBound().orElseThrow());
                    assertSame(self,element(graph,array));
                    assertOwnPointer(graph,body,anchor,object(graph,"p"));
                    final var r = type(graph,object(graph,"r"));
                    assertEquals(ComputedType.Kind.REFERENCE,r.kind());
                    assertSame(self,element(graph,r));
                    assertSame(self,type(graph,object(graph,"staticValue")));
                    assertSame(self,type(graph,object(graph,"A")));
                    assertSame(self,type(graph,object(graph,"after")));
                    assertSame(type(graph,classes.get(2)),type(graph,object(graph,"unrelated")));
                    final var errors = DiagnosticCollector.collect(graph,level);
                    if (level == DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                    else {
                        assertEquals(List.of("bad","cv","badArray","alias"),errors.stream().map(d -> d.parameters().getFirst()).toList());
                        for (final var error : errors) {
                            final String name = error.parameters().getFirst();
                            assertEquals(DiagnosticCodes.INCOMPLETE_OBJECT_DEFINITION,error.code());
                            assertEquals(List.of(name,"S"),error.parameters());
                            assertEquals(name,text(source,error));
                            assertEquals(source.indexOf(name),error.fragment().orElseThrow().begin().offset());
                            assertEquals(List.of(error),targets(graph,object(graph,name),Relation.HAS_DIAGNOSTIC));
                        }
                    }
                }
            }
        }
    }

    @Test
    void oneFiniteGraphReferenceSurvivesJsonAndIndependentProducts() throws Exception {
        final String source = "struct N; struct N { N* next; N* prev; };";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit)graph.root()).classes();
                final var anchor = classes.getFirst();
                final var body = classes.getLast();
                final var next = object(graph,"next");
                final var prev = object(graph,"prev");
                assertOwnPointer(graph,body,anchor,next);
                assertOwnPointer(graph,body,anchor,prev);
                final var pointer = type(graph,next);
                assertSame(pointer,type(graph,prev));
                assertFalse(graph.treeNodes().contains(pointer));
                assertFalse(graph.treeNodes().contains(element(graph,pointer)));
                assertTrue(pointer.type().children().isEmpty());
                assertTrue(element(graph,pointer).type().children().isEmpty());
                final Set<Node> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                final var queue = new ArrayDeque<Node>();
                queue.add(body);
                while (!queue.isEmpty()) {
                    final var node = queue.removeFirst();
                    if (!visited.add(node)) continue;
                    for (final var desc : node.type().children()) queue.addAll(node.children(desc.tag()));
                    graph.edges(node).forEach(edge -> queue.add(edge.node()));
                }
                assertTrue(visited.contains(pointer));
                assertTrue(visited.contains(anchor));
                assertTrue(visited.contains(next));
                assertTrue(visited.size() <= graph.nodes().size());
                assertEquals(1,graph.incoming(body,Relation.DECLARES).size());
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.REFERS_TO).build())) {
            for (final var graph : variants(parser.parse(source))) {
                final var body = ((TranslationUnit)graph.root()).classes().getLast();
                final var use = base(graph,object(graph,"next"));
                assertSame(body,ClassNameIndex.injectedClassName(graph,graph.scope(body).orElseThrow(),use).orElseThrow());
                assertEquals(List.of(body),targets(graph,use,Relation.REFERS_TO));
                assertTrue(targets(graph,object(graph,"next"),Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }
}
