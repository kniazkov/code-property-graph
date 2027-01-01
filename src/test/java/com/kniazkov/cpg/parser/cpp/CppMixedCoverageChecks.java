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
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.List;
import java.util.Set;

final class CppMixedCoverageChecks {
    private CppMixedCoverageChecks() {}

    static Variable use(final Graph graph, final String name, final int offset) {
        return graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
            .filter(v -> v.name().equals(name) && v.fragment().orElseThrow().begin().offset()==offset)
            .findFirst().orElseThrow();
    }

    static NamedCall call(final Graph graph, final String name, final int offset) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(v -> v.name().equals(name) && v.fragment().orElseThrow().begin().offset()==offset)
            .findFirst().orElseThrow();
    }

    static CppClass actualClass(final Graph graph, final String name) {
        final var classes=graph.treeNodes().stream().filter(CppClass.class::isInstance).map(CppClass.class::cast)
            .filter(c -> c.name().equals(name)).toList();
        assertEquals(1,classes.size());
        return classes.getFirst();
    }

    static void separateIdentities(final Graph graph, final CppClass clazz, final Declarator value) {
        assertEquals(DeclarationKind.TYPE_DEFINITION,graph.declarationKind(clazz).orElseThrow());
        assertEquals(DeclarationKind.DEFINITION,graph.declarationKind(value).orElseThrow());
        assertEquals(graph.incoming(clazz,Relation.DECLARES),graph.incoming(value,Relation.DECLARES));
        assertEquals(1,graph.incoming(clazz,Relation.DECLARES).size());
        assertEquals(ComputedType.Kind.CLASS,type(graph,clazz).kind());
        assertEquals(ComputedType.Kind.INT,type(graph,value).kind());
        assertNotSame(type(graph,clazz),type(graph,value));
        assertEquals(List.of(clazz),targets(graph,type(graph,clazz),Relation.TYPE_DECLARATION));
        assertTrue(graph.declarationEntity(clazz).isEmpty());
        assertTrue(graph.identifierDeclarationClaims().isEmpty());
    }

    static void ordinaryValue(final Graph graph, final Variable use, final Declarator value) {
        assertEquals(List.of(value),targets(graph,use,Relation.REFERS_TO));
        assertSame(type(graph,value),type(graph,use));
    }

    static void pointer(final Graph graph, final Declarator object, final CppClass clazz) {
        ref(graph,object,clazz);
        assertSame(type(graph,clazz),element(graph,type(graph,object)));
    }

    static void exactOriginal(final Graph graph, final String source, final boolean elaborated) {
        final var unit=(TranslationUnit)graph.root();
        final var clazz=actualClass(graph,"Tag");
        final var value=object(graph,"Tag");
        span(clazz,20,42);assertEquals("struct Tag { int v; };",text(source,clazz));
        assertEquals("Tag",source.substring(27,30));
        span(value,47,54);assertEquals("Tag = 3",text(source,value));
        assertEquals(7,clazz.property(Properties.TOKEN_ORDINAL).orElseThrow());
        assertEquals(15,value.property(Properties.TOKEN_ORDINAL).orElseThrow());
        separateIdentities(graph,clazz,value);
        assertEquals(Set.of(graph.scope(unit).orElseThrow()),graph.incoming(value,Relation.DECLARES));
        final int offset=elaborated?112:81;
        final var actual=use(graph,"Tag",offset);
        span(actual,offset,offset+3);assertEquals("Tag",text(source,actual));
        assertEquals(elaborated?36:26,actual.property(Properties.TOKEN_ORDINAL).orElseThrow());
        ordinaryValue(graph,actual,value);
        final var stub=function(graph,"assert");
        assertTrue(stub.bodyOptional().isEmpty());
        assertEquals(DeclarationKind.DECLARATION_ONLY,graph.declarationKind(stub).orElseThrow());
        final var first=call(graph,"assert",elaborated?105:74);
        assertEquals(List.of(stub),targets(graph,first,Relation.CALL_CANDIDATE));
        assertEquals(List.of(stub),targets(graph,first,Relation.CALLS));
        // Declaration-only lexical call evidence is not assertion execution.
        assertTrue(targets(graph,stub,Relation.HAS_ENTRY).isEmpty());
        assertTrue(targets(graph,stub,Relation.HAS_EXIT).isEmpty());
        if(elaborated) {
            final var t=object(graph,"t");
            span(base(graph,t),81,84);span(t,85,86);
            assertEquals(25,base(graph,t).property(Properties.TOKEN_ORDINAL).orElseThrow());
            assertEquals(26,t.property(Properties.TOKEN_ORDINAL).orElseThrow());
            ref(graph,t,clazz);assertSame(type(graph,clazz),type(graph,t));
            assertEquals(List.of(clazz),targets(graph,type(graph,t),Relation.TYPE_DECLARATION));
            final var access=graph.treeNodes().stream().filter(MemberAccess.class::isInstance).map(MemberAccess.class::cast).toList();
            assertEquals(2,access.size());
            for(final var member:access) {
                final int start=member.fragment().orElseThrow().begin().offset();
                assertTrue(start==92 || start==134);
                span(member,start,start+3);assertEquals("t.v",text(source,member));
                assertTrue(targets(graph,member,Relation.REFERS_TO).isEmpty());
                assertTrue(targets(graph,member,Relation.HAS_TYPE).isEmpty());
                assertEquals(List.of(t),targets(graph,use(graph,"t",start),Relation.REFERS_TO));
            }
            final var second=call(graph,"assert",127);
            span(second,127,143);
            assertEquals(List.of(stub),targets(graph,second,Relation.CALL_CANDIDATE));
            assertTrue(targets(graph,second,Relation.CALLS).isEmpty());
        }
        assertTrue(DiagnosticCollector.collect(graph).isEmpty());
    }

    static void enumRecovery(final Graph graph, final String source, final boolean explicitClass) {
        final var diagnostics=DiagnosticCollector.collect(graph);
        assertEquals(1,diagnostics.size());
        final var error=diagnostics.getFirst();
        assertEquals(Diagnostic.Phase.SYNTAX,error.phase());
        assertEquals("expectedToken",error.code());
        assertEquals(List.of("type name","ENUM"),error.parameters());
        final int offset=source.indexOf("enum");
        span(error,offset,offset+4);assertEquals("enum",text(source,error));
        assertTrue(graph.identifierDeclarationClaims().isEmpty());
        final var classes=((TranslationUnit)graph.root()).classes();
        assertEquals(explicitClass?1:0,classes.size());
        if(explicitClass) {
            final var clazz=classes.getFirst();
            assertEquals("Tag",clazz.name());assertEquals("struct Tag{};",text(source,clazz));
            assertEquals(List.of(clazz),targets(graph,type(graph,clazz),Relation.TYPE_DECLARATION));
            final var q=object(graph,"q");span(base(graph,q),39,42);unproved(graph,q);
            final var value=use(graph,"Tag",61);span(value,61,64);
            assertTrue(targets(graph,value,Relation.REFERS_TO).isEmpty());
            assertTrue(targets(graph,value,Relation.HAS_TYPE).isEmpty());
            assertEquals(1,graph.treeNodes().stream().filter(n -> n.property(Properties.NAME).filter("Tag"::equals).isPresent()
                && graph.declarationKind(n).isPresent()).count());
        } else {
            final var v=object(graph,"v");span(base(graph,v),32,35);unproved(graph,v);
            final var a=use(graph,"A",38);span(a,38,39);
            assertTrue(targets(graph,a,Relation.REFERS_TO).isEmpty());
            assertTrue(targets(graph,a,Relation.HAS_TYPE).isEmpty());
            assertTrue(graph.treeNodes().stream().noneMatch(n -> n.property(Properties.NAME).filter("A"::equals).isPresent()
                && graph.declarationKind(n).isPresent()));
        }
    }
}
