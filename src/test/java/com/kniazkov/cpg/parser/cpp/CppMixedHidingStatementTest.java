/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppMixedCoverageChecks.*;
import static com.kniazkov.cpg.parser.cpp.CppElaboratedCoverageChecks.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.3.7/2", title = "Hiding of Class and Enumeration Names", missing = {
    "Enumeration names and enumerators participating in hiding remain unproved (tasks #422, #424); valid native enum cases are not positive CPG coverage.",
    "Class-name hiding beyond independently verified direct translation-unit and block lexical buckets, including member, namespace, qualified and dependent contexts, remains unproved.",
    "The exact corpus original proves ordinary value identity, not assertion execution."
})
class CppMixedHidingStatementTest {
    @Test
    void actualOriginalProvesOrdinaryObjectNotAssertionExecution() throws Exception {
        final var file=CORPUS.resolve("tests/3.3.7-2/t_3_3_7_2_001.cpp");
        final String source=Files.readString(file);
        try(var parser=originalParser()) {
            for(final var graph:variants(parser.parse(new StringSource(file.toString(),source)))) exactOriginal(graph,source,false);
        }
    }

    @Test
    void bothOrdersAndActualLocalMixedScopeKeepSeparateNames() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("struct Tag{}; int Tag=3; struct Tag* p; int f(){return Tag;}",
                "int Tag=3; struct Tag{}; struct Tag* p; int f(){return Tag;}",
                "int f(){struct Tag{}; int Tag=3; struct Tag* p; return Tag;}",
                "int f(){int Tag=3; struct Tag{}; struct Tag* p; return Tag;}")) {
                for(final var graph:variants(parser.parse(source))) {
                    final var clazz=actualClass(graph,"Tag");
                    final var value=object(graph,"Tag");
                    separateIdentities(graph,clazz,value);
                    pointer(graph,object(graph,"p"),clazz);
                    ordinaryValue(graph,use(graph,"Tag",source.lastIndexOf("Tag")),value);
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void actualOrdinaryFunctionHidesClassWithoutInventingPrototypeBody() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("struct Tag{}; int Tag(int); struct Tag* p; int f(){return Tag(3);}",
                "int Tag(int); struct Tag{}; struct Tag* p; int f(){return Tag(3);}")) {
                for(final var graph:variants(parser.parse(source))) {
                    final var clazz=actualClass(graph,"Tag");
                    final var function=function(graph,"Tag");
                    final var call=call(graph,"Tag",source.lastIndexOf("Tag"));
                    assertEquals(graph.incoming(clazz,Relation.DECLARES),graph.incoming(function,Relation.DECLARES));
                    pointer(graph,object(graph,"p"),clazz);
                    assertEquals(List.of(function),targets(graph,call,Relation.CALL_CANDIDATE));
                    assertEquals(List.of(function),targets(graph,call,Relation.CALLS));
                    assertTrue(targets(graph,call,Relation.REFERS_TO).isEmpty());
                    assertTrue(function.bodyOptional().isEmpty());
                    assertTrue(targets(graph,function,Relation.HAS_ENTRY).isEmpty());
                    assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                }
            }
        }
    }

    @Test
    void actualWrittenBeforeAndAfterChoiceIsNotSpeculativeExecution() throws Exception {
        final String source="struct Tag{}; void before(){Tag*x;} int Tag=3; int x; void after(){Tag*x;}";
        try(var raw=new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
            var parser=new Parser(Language.CPP03)) {
            final var graph=raw.parse(source);
            final var before=assertInstanceOf(AmbiguousStatement.class,function(graph,"before").bodyOptional().orElseThrow().statements().getFirst());
            final var after=assertInstanceOf(AmbiguousStatement.class,function(graph,"after").bodyOptional().orElseThrow().statements().getFirst());
            for(final var actual:variants(parser.parse(source))) {
                final var declaration=assertInstanceOf(Declaration.class,function(actual,"before").bodyOptional().orElseThrow().statements().getFirst());
                final var expression=assertInstanceOf(ExpressionStatement.class,function(actual,"after").bodyOptional().orElseThrow().statements().getFirst());
                assertEquals(before.declarationAlternative().fragment().orElseThrow().begin(),declaration.fragment().orElseThrow().begin());
                assertEquals(after.expression().fragment().orElseThrow().begin(),expression.fragment().orElseThrow().begin());
                assertEquals(before.declarationAlternative().fragment().orElseThrow().end(),declaration.fragment().orElseThrow().end());
                assertEquals(after.expression().fragment().orElseThrow().end(),expression.fragment().orElseThrow().end());
                final var object=declaration.declarators().getFirst();
                pointer(actual,object,actualClass(actual,"Tag"));
                ordinaryValue(actual,use(actual,"Tag",source.lastIndexOf("Tag")),object(actual,"Tag"));
                assertEquals(0,actual.edges(actual.scope(function(actual,"after").bodyOptional().orElseThrow()).orElseThrow()).stream()
                    .filter(e->e.relation()==Relation.DECLARES).count());
            }
        }
    }

    @Test
    void actualEnumObjectAndEnumeratorClassRecoveryIsNotPositiveCoverage() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("enum Tag { A }; int Tag=3; enum Tag v=A; int f(){return Tag;}",
                "int Tag=3; enum Tag { A }; enum Tag v=A; int f(){return Tag;}")) {
                for(final var graph:variants(parser.parse(source))) {
                    enumRecovery(graph,source,false);
                    ordinaryValue(graph,use(graph,"Tag",56),object(graph,"Tag"));
                }
            }
            for(final String source:List.of("struct Tag{}; enum E { Tag=3 }; struct Tag q; int f(){return Tag;}",
                "enum E { Tag=3 }; struct Tag{}; struct Tag q; int f(){return Tag;}")) {
                for(final var graph:variants(parser.parse(source))) enumRecovery(graph,source,true);
            }
        }
    }

    static void additionalSameRegionIdentity() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String valueSource="struct Tag{}; int Tag; struct Tag *p; int use(){return Tag;}";
            for(final var graph:variants(parser.parse(valueSource))) {
                final var clazz=actualClass(graph,"Tag");final var value=object(graph,"Tag");
                separateIdentities(graph,clazz,value);pointer(graph,object(graph,"p"),clazz);
                ordinaryValue(graph,use(graph,"Tag",valueSource.lastIndexOf("Tag")),value);
            }
            final String functionSource="struct Tag{}; int Tag(int); int Tag(double); struct Tag* p; int f(){return Tag(3);}";
            for(final var graph:variants(parser.parse(functionSource))) {
                final var clazz=actualClass(graph,"Tag");
                final var functions=((TranslationUnit)graph.root()).functions().stream().filter(f->f.name().equals("Tag")).toList();
                assertEquals(2,functions.size());
                for(final var f:functions) assertEquals(graph.incoming(clazz,Relation.DECLARES),graph.incoming(f,Relation.DECLARES));
                pointer(graph,object(graph,"p"),clazz);
                final var call=call(graph,"Tag",functionSource.lastIndexOf("Tag"));
                assertEquals(java.util.Set.copyOf(functions),java.util.Set.copyOf(targets(graph,call,Relation.CALL_CANDIDATE)));
                assertNotSame(functions.getFirst(),functions.getLast());
                assertTrue(graph.declarationEntity(clazz).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }
}
