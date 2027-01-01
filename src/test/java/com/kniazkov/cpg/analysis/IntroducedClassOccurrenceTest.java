/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;

import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class IntroducedClassOccurrenceTest {
    private static final String SOURCE = "void f(){struct Local *q, *r; Local early; struct Local { int value; }; Local late;}";

    @Test
    void importedActualOccurrenceIsCanonicalWithoutSelfReference() throws Exception {
        final Graph indexed = indexed(SOURCE);
        final Identifier original = base(indexed, "q");
        final Graph claimed = register(indexed, original);
        for (final Graph graph : List.of(claimed, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(claimed)))) {
            final Identifier anchor = base(graph, "q");
            final CppClass body = graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast).findFirst().orElseThrow();
            assertSame(anchor, ClassNameIndex.anchor(graph, anchor));
            assertSame(anchor, ClassNameIndex.anchor(graph, body));
            final Graph analyzed = analyze(graph);
            assertTrue(targets(analyzed, anchor, Relation.REFERS_TO).isEmpty());
            final ComputedType type = type(analyzed, anchor);
            assertEquals(List.of(anchor), targets(analyzed, type, Relation.TYPE_DECLARATION));
            assertSame(type, type(analyzed, body));
            assertEquals(List.of(type), targets(analyzed, type(analyzed, object(analyzed, "q")), Relation.TYPE_ELEMENT));
            assertSame(type(analyzed, object(analyzed, "q")), type(analyzed, object(analyzed, "r")));
            assertEquals(List.of(anchor), targets(analyzed, base(analyzed, "early"), Relation.REFERS_TO));
            assertEquals(List.of(body), targets(analyzed, base(analyzed, "late"), Relation.REFERS_TO));
            assertSame(type, type(analyzed, object(analyzed, "early")));
            assertSame(type, type(analyzed, object(analyzed, "late")));
            assertEquals(ClassNameIndex.Completeness.INCOMPLETE, ClassNameIndex.completeness(analyzed, type, object(analyzed, "early")));
            assertEquals(ClassNameIndex.Completeness.COMPLETE, ClassNameIndex.completeness(analyzed, type, object(analyzed, "late")));
            assertSame(body, ClassNameIndex.visibleDefinition(analyzed, type, object(analyzed, "late")).orElseThrow());
        }
    }

    @Test
    void absentUnregisteredTokenRemainsUnproved() throws Exception {
        final var graph = analyze(indexed(SOURCE));
        assertTrue(targets(graph, base(graph, "q"), Relation.DECLARES).isEmpty());
        assertTrue(targets(graph, object(graph, "q"), Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(graph, base(graph, "q"), Relation.HAS_TYPE).isEmpty());
    }

    @Test
    void missingEarlierIntroductionDoesNotAllowLaterClaim() throws Exception {
        final var indexed = indexed("void f(){struct T *a; struct T *b; T later;}");
        final var graph = register(indexed, base(indexed, "b"));
        assertNull(ClassNameIndex.anchor(graph, base(graph, "b")));
        final Graph analyzed = analyze(graph);
        assertTrue(targets(analyzed, object(analyzed, "b"), Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(analyzed, object(analyzed, "later"), Relation.HAS_TYPE).isEmpty());
    }

    @Test
    void existingForwardAndWrongOwnerRejectClaim() throws Exception {
        for (final String source : List.of("struct T; void f(){struct T *q; T x;}", "void f(){struct T; struct T *q; T x;}")) {
            final var indexed = indexed(source);
            final var graph = register(indexed, base(indexed, "q"));
            assertNull(ClassNameIndex.anchor(graph, base(graph, "q")));
        }
    }

    @Test
    void malformedRoleBoundaryAndOwnerNeverBecomeClassIdentity() throws Exception {
        final var indexed = indexed("void f(){struct T *q; T x;}");
        final var name = base(indexed, "q");
        final var owner = indexed.scope(name).orElseThrow();
        final int order = name.property(Properties.TOKEN_ORDINAL).orElseThrow() + 1;
        final var foreign = indexed.nodes().stream().filter(Scope.class::isInstance).map(Scope.class::cast)
            .filter(scope -> scope != owner).findFirst().orElseThrow();
        final var variants = List.of(
            indexed.edit().addProperty(name, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(name, Properties.DECLARATION_ORDER, order).create(),
            indexed.edit().addEdge(owner, name, Relation.DECLARES)
                .addProperty(name, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(name, Properties.DECLARATION_ORDER, order + 1).create(),
            indexed.edit().addEdge(owner, name, Relation.DECLARES)
                .addProperty(name, Properties.DECLARATION_KIND, DeclarationKind.DEFINITION.name())
                .addProperty(name, Properties.DECLARATION_ORDER, order).create(),
            register(indexed, name).edit().addEdge(foreign, name, Relation.DECLARES).create(),
            register(indexed, name).edit().addEdge(name, name, Relation.REFERS_TO).create());
        for (final var graph : variants) {
            for (final Graph variant : List.of(graph, GraphDeserializer.deserializeOrThrow(GraphSerializer.serialize(graph)))) {
                assertNull(ClassNameIndex.anchor(variant, base(variant,"q")));
                final var analyzed = analyze(variant);
                assertTrue(targets(analyzed, object(analyzed,"q"), Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(analyzed, object(analyzed,"x"), Relation.HAS_TYPE).isEmpty());
            }
        }
    }

    @Test
    void actualOrdinaryAndEnumTokensCannotClaimAClassRole() throws Exception {
        for (final String source : List.of("void f(){T q; T x;}", "void f(){enum T *q; T x;}",
                "typedef int T; void f(){struct T *q; T x;}")) {
            final var indexed = indexed(source);
            final var graph = register(indexed, base(indexed, "q"));
            assertNull(ClassNameIndex.anchor(graph, base(graph, "q")));
        }
    }

    @Test
    void verifiedOrMalformedClaimBlocksOuterValueAndCallAtActualPosition() throws Exception {
        final var indexed = indexed("int T; void f(){int before=T; struct T *q; int after=T;}");
        for (final Graph graph : List.of(register(indexed, base(indexed,"q")),
                indexed.edit().addProperty(base(indexed,"q"), Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name()).create())) {
            final var analyzed = analyze(graph);
            final var before = (Variable) object(analyzed,"before").initializer().orElseThrow();
            final var after = (Variable) object(analyzed,"after").initializer().orElseThrow();
            assertEquals(List.of(object(analyzed,"T")), targets(analyzed,before,Relation.REFERS_TO));
            assertTrue(targets(analyzed, after, Relation.REFERS_TO).isEmpty());
        }
        try (var workers = Executors.newSingleThreadExecutor()) {
            // Preserve B2's prepared ordinary call result, before any public producer.
            final var graph = GraphPassGroup.run(indexed("int T(); void f(){T(); struct T *q; T();}"),
                List.of(new CallLookupPass()), workers);
            final var calls = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                .sorted(java.util.Comparator.comparingInt(call -> call.property(Properties.TOKEN_ORDINAL).orElseThrow())).toList();
            assertEquals(2,calls.size());
            final var first = calls.getFirst();
            final var last = calls.getLast();
            assertEquals(CallLookupResult.Status.FOUND, graph.callLookup(last).orElseThrow().status());
            final Identifier name = base(graph, "q");
            final var malformed = graph.edit().addProperty(name, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name())
                .addProperty(name, Properties.DECLARATION_ORDER, name.property(Properties.TOKEN_ORDINAL).orElseThrow()+1).create();
            assertEquals(CallLookupResult.Status.FOUND, malformed.callLookup(first).orElseThrow().status());
            assertTrue(malformed.callLookup(last).isEmpty());
            assertEquals(CallLookupResult.Status.UNPROVEN, new CalledNameLookup(malformed).find(last).status());
        }
    }

    @Test
    void separateActualBlocksAndUnrelatedClaimsDoNotShareAnAnchor() throws Exception {
        final var indexed = indexed("void f(){{struct T *a; T xa;} {struct T *b; T xb;} {struct T *c; T xc;}}");
        final var graph = register(register(indexed, base(indexed,"a")), base(indexed,"b"));
        final var a = base(graph,"a");
        final var b = base(graph,"b");
        assertSame(a, ClassNameIndex.anchor(graph,a));
        assertSame(b, ClassNameIndex.anchor(graph,b));
        final var analyzed = analyze(graph);
        assertNotSame(type(analyzed,a), type(analyzed,b));
        assertSame(type(analyzed,a),type(analyzed,object(analyzed,"xa")));
        assertSame(type(analyzed,b),type(analyzed,object(analyzed,"xb")));
        assertTrue(targets(analyzed, object(analyzed,"c"), Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(analyzed, object(analyzed,"xc"), Relation.HAS_TYPE).isEmpty());
    }

    @Test
    void laterElaboratedUseBindsActualOccurrenceAndConflictingKeyIsInvalid() throws Exception {
        final var indexed = indexed("struct T *a; class T *b; union T *bad; struct T {int value;}; T obj;");
        final var graph = register(indexed, base(indexed,"a"));
        final var analyzed = analyze(graph);
        final var anchor = base(analyzed,"a");
        assertEquals(List.of(anchor), targets(analyzed,base(analyzed,"b"),Relation.REFERS_TO));
        assertSame(type(analyzed,object(analyzed,"a")),type(analyzed,object(analyzed,"b")));
        assertTrue(targets(analyzed,object(analyzed,"bad"),Relation.HAS_TYPE).isEmpty());
        assertTrue(DiagnosticCollector.collect(analyzed).stream().anyMatch(
            diagnostic -> diagnostic.code().equals(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY)));
        assertSame(type(analyzed,anchor),type(analyzed,object(analyzed,"obj")));
    }

    @Test
    void duplicateLaterRegistrationCannotBootstrapOrReplaceFirst() throws Exception {
        final var indexed = indexed("struct T *a; struct T *b; T x;");
        final var graph = register(register(indexed,base(indexed,"a")),base(indexed,"b"));
        assertSame(base(graph,"a"),ClassNameIndex.anchor(graph,base(graph,"a")));
        assertNull(ClassNameIndex.anchor(graph,base(graph,"b")));
        final var analyzed = analyze(graph);
        assertTrue(targets(analyzed,object(analyzed,"b"),Relation.HAS_TYPE).isEmpty());
        assertTrue(targets(analyzed,object(analyzed,"x"),Relation.HAS_TYPE).isEmpty());
    }

    @Test
    void realMemberAndFunctionCompletenessUsesIntroducedAnchorWithoutExtendingLayout() throws Exception {
        final var indexed = indexed("struct T *pt; struct S *ps; struct S { S field; static S self(S s){return s;} "
            + "static T other(T t){return t;} }; struct T {}; T after(T t){return t;}");
        final var graph = register(register(indexed, base(indexed,"pt")),base(indexed,"ps"));
        final var s = base(graph,"ps");
        final var t = base(graph,"pt");
        final var self = function(graph,"self");
        final var other = function(graph,"other");
        final var after = function(graph,"after");
        assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.functionCompleteness(graph,s,self));
        assertEquals(ClassNameIndex.Completeness.INCOMPLETE,ClassNameIndex.functionCompleteness(graph,t,other));
        assertEquals(ClassNameIndex.Completeness.COMPLETE,ClassNameIndex.functionCompleteness(graph,t,after));
        assertEquals(ClassNameIndex.Completeness.UNKNOWN,ClassNameIndex.completeness(graph,s,self));
    }

    @Test
    void committedSizeofUsesActualIncompleteThenCompleteAnchorWithoutInventingClassSize() throws Exception {
        final var indexed = indexed("struct S *p; extern S s; int a=sizeof((s)); struct S{int value;}; int b=sizeof((s));");
        final var typed = analyze(register(indexed,base(indexed,"p")));
        try (var workers = Executors.newSingleThreadExecutor()) {
            final var expressionTypes = GraphPassGroup.run(typed,List.of(new ExpressionTypePass()),workers);
            final var sizes = expressionTypes.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast)
                .sorted(java.util.Comparator.comparingInt(node -> node.fragment().orElseThrow().begin().offset())).toList();
            assertEquals(2,sizes.size());
            assertTrue(targets(expressionTypes,sizes.getFirst(),Relation.HAS_TYPE).isEmpty());
            assertFalse(targets(expressionTypes,sizes.getLast(),Relation.HAS_TYPE).isEmpty());
            assertTrue(expressionTypes.property(sizes.getLast(),Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
            assertTrue(DiagnosticCollector.collect(expressionTypes).stream().anyMatch(d -> d.code().equals(DiagnosticCodes.INVALID_SIZEOF)));
        }
    }

    private static Function function(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).findFirst().orElseThrow();
    }

    private static Graph indexed(final String source) throws Exception {
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var workers = Executors.newSingleThreadExecutor()) {
            final var syntax = parser.parse(source);
            final var scoped = GraphPassGroup.run(syntax, List.of(new ScopePass()), workers);
            return GraphPassGroup.run(scoped, List.of(new DeclarationPass(false)), workers);
        }
    }

    private static Graph analyze(final Graph graph) throws Exception {
        try (var workers = Executors.newSingleThreadExecutor()) {
            return GraphPassGroup.run(graph, List.of(new NameLookupPass(), new DeclarationTypePass()), workers);
        }
    }

    private static Graph register(final Graph graph, final Identifier name) {
        return graph.edit().addEdge(graph.scope(name).orElseThrow(), name, Relation.DECLARES)
            .addProperty(name, Properties.DECLARATION_KIND, DeclarationKind.TYPE_DECLARATION.name())
            .addProperty(name, Properties.DECLARATION_ORDER, name.property(Properties.TOKEN_ORDINAL).orElseThrow() + 1).create();
    }

    private static Declarator object(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(decl -> decl.name().equals(name)).findFirst().orElseThrow();
    }

    private static Identifier base(final Graph graph, final String name) {
        return ((Declaration) graph.parent(object(graph, name)).orElseThrow()).typeIdentifier().orElseThrow();
    }

    private static List<Node> targets(final Graph graph, final Node node, final Relation relation) {
        return graph.edges(node).stream().filter(edge -> edge.relation() == relation).map(edge -> edge.node()).toList();
    }

    private static ComputedType type(final Graph graph, final Node node) {
        final var types = targets(graph, node, Relation.HAS_TYPE);
        assertEquals(1, types.size());
        return assertInstanceOf(ComputedType.class, types.getFirst());
    }
}
