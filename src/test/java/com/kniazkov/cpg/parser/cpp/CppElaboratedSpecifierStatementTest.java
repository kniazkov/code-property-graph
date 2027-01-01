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
import java.nio.file.Files;
import java.util.List;
import com.kniazkov.cpg.coverage.Statement;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "7.1.5.3/2", title = "Elaborated Type Specifier Lookup", missing = {
    "Positive enumeration-name elaborated lookup and broader member, qualified, friend and template contexts remain unproved (tasks #390, #395, #409, #422, #432, #434, #547, #550).",
    "The separate positive Markdown S example proves canonical class identity and object type; its member-access typing, assignment and assertion execution remain unproved (task #392)."
})
class CppElaboratedSpecifierStatementTest {
    @Test
    void separatePositiveMarkdownSProvesCanonicalObjectNotMemberExecution() throws Exception {
        final var file=CORPUS.resolve("statements/7.1.5.3-2.md");
        final String source=Files.readString(file).split("```cpp\n",2)[1].split("```",2)[0];
        try (var parser=originalParser()) {
            for (final var graph:variants(parser.parse(new StringSource("positive-S.cpp",source)))) {
                final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
                final var s=object(graph,"s");
                assertEquals("S",text(source,base(graph,s)));
                span(base(graph,s),source.indexOf("struct S s")+7,source.indexOf("struct S s")+8);
                ref(graph,s,clazz);
                assertSame(type(graph,clazz),type(graph,s));
                assertSame(clazz,target(graph,type(graph,s),Relation.TYPE_DECLARATION));
                assertTrue(graph.identifierDeclarationClaims().isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                noMemberExecutionProof(graph);
            }
        }
    }

    @Test
    void actualTypedefINegativeHasPreciseDiagnosticAndNoClassIdentity() throws Exception {
        negative("tests/7.1.5.3-2/t_7_1_5_3_2_001.fail.cpp",
            DiagnosticCodes.INVALID_ELABORATED_ALIAS,List.of("I","struct"),22,23);
    }

    @Test
    void ordinaryAndElaboratedClassShareCanonicalIdentityWithoutAliasFallback() throws Exception {
        final String source="class C {}; C ordinary; struct C elaborate; void f(){typedef int C; struct C* invalid;}";
        try (var parser=new Parser(Language.CPP03)) {
            for (final var graph:variants(parser.parse(source))) {
                final var clazz=((TranslationUnit)graph.root()).classes().getFirst();
                for (final String name:List.of("ordinary","elaborate")) {
                    final var o=object(graph,name);
                    ref(graph,o,clazz);
                    assertSame(type(graph,clazz),type(graph,o));
                }
                unproved(graph,object(graph,"invalid"));
                final var errors=DiagnosticCollector.collect(graph);
                assertEquals(1,errors.size());
                assertEquals(DiagnosticCodes.INVALID_ELABORATED_ALIAS,errors.getFirst().code());
                assertEquals(List.of("C","struct"),errors.getFirst().parameters());
                span(errors.getFirst(),source.lastIndexOf("struct C")+7,source.lastIndexOf("struct C")+8);
            }
        }
    }
}
