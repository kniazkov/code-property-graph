/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.ClassNameIndex;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.1/6", title = "Point of Declaration for Injected-Class-Name", missing = {
    "The original Node next/prev member types and injected-name scope are proved; external member accesses, assignments and assertions remain unproved (tasks #392, #445). Native execution is not CPG execution.",
    "The opening-brace proof covers direct named definitions and ordinary unqualified type use; nested or qualified class definitions, inheritance, templates and constructor-specific qualified name interpretations remain deferred (tasks #391, #409, #415, #420, #547).",
    "General complete-class member visibility and numeric class layout remain separate (tasks #393, #514)."
})
class CppInjectedClassPointTest {
    static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");
    static final Path CORPUS = Path.of("specifications/cpp/03/tests");

    @Test
    void exactGoatNameInsideClassUsesActualScopeAndCanonicalType() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("injected-class-name.cpp"));
        assertEquals("struct Node { Node *next; int value; };\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var clazz = ((TranslationUnit)graph.root()).classes().getFirst();
                assertOwnPointer(graph,clazz,clazz,object(graph,"next"));
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"value")).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualOriginalNodePointersKeepOneClassIdentityAndUnprovedMemberAccess() throws Exception {
        checkOriginal("3.3.1-6/t_3_3_1_6_001.cpp","Node","n",List.of("next","prev"));
    }

    @Test
    void actualOpeningBoundaryAndConstructorBodyKeepLocalShadowAndLaterVisibility() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("injected-class-constructor.cpp"));
        assertEquals("struct N; N* early; struct N { N* next; N(){ N*x; {int N=1,x=2; N*x;} } }; N* late;\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var classes = ((TranslationUnit)graph.root()).classes();
                final var anchor = classes.getFirst();
                final var body = classes.getLast();
                final var own = graph.scope(body).orElseThrow();
                final var next = object(graph,"next");
                assertOwnPointer(graph,body,anchor,next);
                final var ctor = body.members().stream().filter(Constructor.class::isInstance).map(Constructor.class::cast)
                    .findFirst().orElseThrow();
                final var local = assertInstanceOf(Declaration.class,ctor.body().statements().getFirst());
                final var x = local.declarators().getFirst();
                assertOwnPointer(graph,body,anchor,x);
                final var block = assertInstanceOf(Block.class,ctor.body().statements().getLast());
                final var fields = assertInstanceOf(Declaration.class,block.statements().getFirst()).declarators();
                final var product = assertInstanceOf(Multiplication.class,
                    assertInstanceOf(ExpressionStatement.class,block.statements().getLast()).expression().orElseThrow());
                assertEquals(List.of(fields.getFirst()),targets(graph,product.left(),Relation.REFERS_TO));
                assertEquals(List.of(fields.getLast()),targets(graph,product.right(),Relation.REFERS_TO));
                final var early = object(graph,"early");
                final var late = object(graph,"late");
                assertEquals(List.of(anchor),targets(graph,base(graph,early),Relation.REFERS_TO));
                assertEquals(List.of(body),targets(graph,base(graph,late),Relation.REFERS_TO));
                assertSame(type(graph,early),type(graph,late));
                assertSame(type(graph,early),type(graph,next));
                assertSame(type(graph,early),type(graph,x));
                assertTrue(ClassNameIndex.injectedClassName(graph,own,base(graph,early)).isEmpty());
                assertTrue(ClassNameIndex.injectedClassName(graph,own,base(graph,late)).isEmpty());
                assertTrue(ClassNameIndex.injectedClassName(graph,own,body).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void independentUnitsAndMalformedOwnScopeCannotInventInjection() throws Exception {
        try (var parser = new Parser(Language.CPP03)) {
            final var parsed = parser.parseProject(List.of(new StringSource("a.cpp","struct N; struct N { N* first; };"),
                new StringSource("b.cpp","struct N { N* second; };")));
            for (final var graph : variants(parsed)) {
                final var units = ((Project)graph.root()).translationUnits();
                final var left = units.getFirst().classes();
                final var right = units.getLast().classes().getFirst();
                assertOwnPointer(graph,left.getLast(),left.getFirst(),object(graph,"first"));
                assertOwnPointer(graph,right,right,object(graph,"second"));
                assertNotSame(type(graph,left.getFirst()),type(graph,right));
                assertNotSame(type(graph,object(graph,"first")),type(graph,object(graph,"second")));
                final var own = graph.scope(left.getLast()).orElseThrow();
                final var other = graph.scope(right).orElseThrow();
                assertTrue(ClassNameIndex.injectedClassName(graph,own,base(graph,object(graph,"second"))).isEmpty());
                assertTrue(ClassNameIndex.injectedClassName(graph,other,base(graph,object(graph,"first"))).isEmpty());
                final var foreign = graph.edit().addEdge(own,graph.scope(units.getLast()).orElseThrow(),Relation.PARENT_SCOPE).create();
                assertTrue(ClassNameIndex.injectedClassName(foreign,own,base(graph,object(graph,"first"))).isEmpty());
                final var duplicate = graph.edit().addEdge(right,own,Relation.HAS_SCOPE).create();
                assertTrue(ClassNameIndex.injectedClassName(duplicate,own,base(graph,object(graph,"first"))).isEmpty());
            }
            final String conflicting = "struct X; union X; struct X { X* field; };";
            for (final var graph : variants(parser.parse(conflicting))) {
                final var body = ((TranslationUnit)graph.root()).classes().getLast();
                final var use = base(graph,object(graph,"field"));
                assertTrue(ClassNameIndex.injectedClassName(graph,graph.scope(body).orElseThrow(),use).isEmpty());
                assertTrue(targets(graph,use,Relation.REFERS_TO).isEmpty());
            }
        }
    }

    static void checkOriginal(final String fileName, final String className, final String variable,
                              final List<String> fieldNames) throws Exception {
        final Path file = CORPUS.resolve(fileName);
        final String source = Files.readString(file);
        assertTrue(source.startsWith("#include <cassert>\n"));
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert","void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""),List.of(Path.of("headers")),List.of())).build();
        try (var parser = new Parser(config)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(),source)))) {
                final var clazz = ((TranslationUnit)graph.root()).classes().getFirst();
                assertEquals(className,clazz.name());
                final var instance = object(graph,variable);
                assertSame(type(graph,clazz),type(graph,instance));
                for (final String field : fieldNames) assertOwnPointer(graph,clazz,clazz,object(graph,field));
                final var accesses = graph.treeNodes().stream().filter(MemberAccess.class::isInstance)
                    .map(MemberAccess.class::cast).toList();
                assertEquals(fieldNames.size()*2,accesses.size());
                for (final var access : accesses) {
                    assertTrue(fieldNames.stream().anyMatch(field -> text(source,access).equals(variable+"."+field)));
                    assertEquals(List.of(instance),targets(graph,access.receiver(),Relation.REFERS_TO));
                    assertSame(type(graph,clazz),type(graph,access.receiver()));
                    assertTrue(targets(graph,access,Relation.REFERS_TO).isEmpty());
                    assertTrue(targets(graph,access,Relation.HAS_TYPE).isEmpty());
                }
                final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(call -> call.name().equals("assert")).toList();
                assertEquals(fieldNames.size(),calls.size());
                for (final var call : calls) assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                assertTrue(function(graph,"assert").bodyOptional().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    static void assertOwnPointer(final Graph graph, final CppClass body, final CppClass anchor, final Declarator field) {
        final var pointer = type(graph,field);
        final var clazz = type(graph,anchor);
        assertEquals(ComputedType.Kind.POINTER,pointer.kind());
        assertSame(clazz,element(graph,pointer));
        assertSame(clazz,type(graph,body));
        assertEquals(List.of(anchor),targets(graph,clazz,Relation.TYPE_DECLARATION));
        final var use = base(graph,field);
        assertEquals(List.of(body),targets(graph,use,Relation.REFERS_TO));
        final var scope = graph.scope(body).orElseThrow();
        assertSame(body,ClassNameIndex.injectedClassName(graph,scope,use).orElseThrow());
        assertTrue(use.property(Properties.TOKEN_ORDINAL).orElseThrow() > body.property(Properties.DECLARATION_ORDER).orElseThrow());
        final var outer = graph.incoming(body,Relation.DECLARES);
        assertEquals(1,outer.size());
        assertFalse(outer.contains(scope));
        assertEquals(Set.of(body),graph.incoming(scope,Relation.HAS_SCOPE));
    }

    static Identifier base(final Graph graph, final Declarator field) {
        return ((Declaration)graph.parent(field).orElseThrow()).typeIdentifier().orElseThrow();
    }

    static Declarator object(final Graph graph, final String name) {
        final var found = graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).sorted(Comparator.comparingInt(d -> d.fragment().orElseThrow().begin().offset())).toList();
        assertEquals(1,found.size(),name);
        return found.getFirst();
    }

    static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,CppFunctionTypeTest.roundTrip(graph));
    }
}
