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
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4.4/1", title = "Elaborated Type Specifiers and Hidden Names", missing = {
    "Elaborated enumeration-name lookup and hiding by enumerators remain unproved (tasks #422, #424); valid native enum cases are not positive CPG coverage.",
    "Broader member, namespace, qualified and dependent elaborated lookup contexts remain unproved.",
    "The exact corpus original proves canonical class/object type and plain Tag value identity, not member-access typing, assignment or assertion execution (task #392)."
})
class CppHiddenElaboratedStatementTest {
    @Test
    void actualOriginalSeparatesElaboratedClassAndPlainValueWithoutMemberExecutionProof() throws Exception {
        final var file=CORPUS.resolve("tests/3.4.4-1/t_3_4_4_1_001.cpp");
        final String source=Files.readString(file);
        try(var parser=originalParser()) {
            for(final var graph:variants(parser.parse(new StringSource(file.toString(),source)))) exactOriginal(graph,source,true);
        }
    }

    @Test
    void reversedObjectAndFunctionHideOnlyOrdinaryNames() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String reverse="int Tag=3; struct Tag{}; struct Tag* p; int f(){return Tag;}";
            for(final var graph:variants(parser.parse(reverse))) {
                final var clazz=actualClass(graph,"Tag");
                pointer(graph,object(graph,"p"),clazz);
                ordinaryValue(graph,use(graph,"Tag",reverse.lastIndexOf("Tag")),object(graph,"Tag"));
            }
            final String function="int Tag(int); struct Tag{}; struct Tag* p; int f(){return Tag(3);}";
            for(final var graph:variants(parser.parse(function))) {
                pointer(graph,object(graph,"p"),actualClass(graph,"Tag"));
                assertEquals(List.of(function(graph,"Tag")),targets(graph,call(graph,"Tag",function.lastIndexOf("Tag")),Relation.CALLS));
            }
        }
    }

    @Test
    void nearestAliasWrongKeyAndUncommittedShadowDoNotExposeClass() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("struct Tag{}; int Tag; void f(){typedef int Tag; struct Tag* p;}",
                "union Tag; int Tag; struct Tag* p;",
                "struct Tag{}; int Tag; void f(){Unknown*Tag; struct Tag* p;}")) {
                for(final var graph:variants(parser.parse(source))) {
                    unproved(graph,object(graph,"p"));
                    assertTrue(graph.identifierDeclarationClaims().isEmpty());
                    if(source.contains("typedef")) assertTrue(DiagnosticCollector.collect(graph).stream().anyMatch(d->d.code().equals(DiagnosticCodes.INVALID_ELABORATED_ALIAS)));
                    if(source.startsWith("union")) assertTrue(DiagnosticCollector.collect(graph).stream().anyMatch(d->d.code().equals(DiagnosticCodes.CONFLICTING_ELABORATED_CLASS_KEY)));
                }
            }
        }
    }

    @Test
    void actualEnumElaboratedUseAfterNonTypeIsStillRecoveryNotFabricatedType() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            for(final String source:List.of("enum Tag { A }; int Tag=3; enum Tag v=A; int f(){return Tag;}",
                "enum Tag { A }; int Tag(); enum Tag v=A; int f(){return Tag();}")) {
                for(final var graph:variants(parser.parse(source))) enumRecovery(graph,source,false);
            }
        }
    }

    static void additionalUnqualifiedIdentity() throws Exception {
        try(var parser=new Parser(Language.CPP03)) {
            final String source="struct Tag{}; int Tag; struct Tag* global; void f(){int Tag=1; struct Tag* local; return;}";
            for(final var graph:variants(parser.parse(source))) {
                final var clazz=actualClass(graph,"Tag");
                pointer(graph,object(graph,"global"),clazz);
                pointer(graph,object(graph,"local"),clazz);
                assertSame(type(graph,object(graph,"global")),type(graph,object(graph,"local")));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
            }
            final String function="struct Tag{}; int Tag(int); struct Tag* p; int f(){return Tag(3);}";
            for(final var graph:variants(parser.parse(function))) {
                pointer(graph,object(graph,"p"),actualClass(graph,"Tag"));
                assertEquals(List.of(function(graph,"Tag")),targets(graph,call(graph,"Tag",function.lastIndexOf("Tag")),Relation.CALLS));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
            }
        }
    }
}
