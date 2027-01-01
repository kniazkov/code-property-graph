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
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.util.List;

final class CppElaboratedResidualCoverageChecks {
    void cvElaboratedClassBaseAndIncompatibleFundamentalRemainDistinct() throws Exception {
        final String source="class C {}; const class C* p; float int wrong; int tail;";
        try (var parser=new Parser(Language.CPP03)) {
            for (final var graph:variants(parser.parse(source))) {
                final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
                final var p=object(graph,"p");
                ref(graph,p,clazz);
                final var cv=element(graph,type(graph,p));
                assertEquals(CvQualifiers.CONST,cv.qualifiers());
                assertSame(type(graph,clazz),target(graph,cv,Relation.TYPE_UNQUALIFIED));
                assertSame(clazz,target(graph,cv,Relation.TYPE_DECLARATION));
                assertTrue(named(graph,"wrong").isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
                final var errors=DiagnosticCollector.collect(graph);
                assertEquals(1,errors.size());
                assertEquals("syntax.invalidTypeSpecifiers",errors.getFirst().code());
                assertEquals(List.of("float int","incompatibleTypeSpecifiers"),errors.getFirst().parameters());
            }
        }
    }

    void ordinarySimpleClassTypeUsesOnlyVisibleEarlierActualIdentity() throws Exception {
        final String source="C before; class C {}; C known; void f(){struct L* p; L* q;} L outside;";
        try (var parser=new Parser(Language.CPP03)) {
            for (final var graph:variants(parser.parse(source))) {
                unproved(graph,object(graph,"before"));
                unproved(graph,object(graph,"outside"));
                final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
                ref(graph,object(graph,"known"),clazz);
                assertSame(type(graph,clazz),type(graph,object(graph,"known")));
                final var anchor=CppElaboratedObjectDeclarationTest.assertIntroduced(graph,object(graph,"p"));
                ref(graph,object(graph,"q"),anchor);
                assertSame(type(graph,object(graph,"p")),type(graph,object(graph,"q")));
            }
        }
    }

    void bareElaboratedAndOrdinaryClassObjectTypesAreNotModified() throws Exception {
        final String source="class C {}; struct C obj; C ordinary; Missing outside; typedef C Alias; struct Alias invalid;";
        try (var parser=new Parser(Language.CPP03)) {
            for (final var graph:variants(parser.parse(source))) {
                final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
                for (final String name:List.of("obj","ordinary")) {
                    final var o=object(graph,name);
                    assertTrue(o.modifiers().isEmpty());
                    ref(graph,o,clazz);
                    assertSame(type(graph,clazz),type(graph,o));
                }
                unproved(graph,object(graph,"outside"));
                unproved(graph,object(graph,"invalid"));
                final var errors=DiagnosticCollector.collect(graph);
                assertEquals(1,errors.size());
                assertEquals(DiagnosticCodes.INVALID_ELABORATED_ALIAS,errors.getFirst().code());
                assertEquals(List.of("Alias","struct"),errors.getFirst().parameters());
            }
        }
    }
}
