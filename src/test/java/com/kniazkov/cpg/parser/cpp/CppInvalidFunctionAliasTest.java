/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CppInvalidFunctionAliasTest {

    @Test
    void exactIssueAndOriginalT2RetainActualHeaderBeforeAndAfterProof() throws Exception {
        final String input = Files.readString(Path.of("src/test/resources/fixtures/cpp/03/functions/invalid-function-alias.cpp"));
        assertEquals("typedef int F(int); F bad {} int tail();\n", input);
        final String corpus = Files.readString(Path.of("specifications/cpp/03/statements/8.3.5-7.md"));
        assertTrue(corpus.contains("| T2 | `F f { }` | ill-formed definition |"));
        // T2 is a literal Markdown test vector, not a separate source file.
        try (var raw = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var analyzed = new Parser(Language.CPP03)) {
            for (final String source : List.of(input, "typedef int F(int); F f { }")) {
                final String name = source.equals(input) ? "bad" : "f";
                final String body = source.equals(input) ? "{}" : "{ }";
                for (final boolean proof : List.of(false, true)) {
                    final var graph = (proof ? analyzed : raw).parse(source);
                    for (final var copy : List.of(graph, CppFunctionTypeTest.roundTrip(graph))) {
                        final var error = errors(copy).getFirst();
                        assertInstanceOf(ErrorDeclaration.class,error);
                        assertEquals(proof ? DiagnosticCodes.FUNCTION_ALIAS_DEFINITION : "expectedToken",error.code());
                        assertEquals(proof ? List.of("F", name) : List.of("COMMA or SEMICOLON","LEFT_BRACE"),error.parameters());
                        assertEquals("F " + name + " " + body,text(source,error));
                        assertEquals(proof ? body : "{",at(source,error.diagnosticFragment().orElseThrow()));
                        final var header = error.rejectedHeader().orElseThrow();
                        assertEquals(body,text(source,header));
                        assertEquals("F",text(source,header.typeIdentifier()));
                        assertEquals(name,text(source,header.name()));
                        assertSame(error,copy.parent(header).orElseThrow());
                        assertSame(header,copy.parent(header.name()).orElseThrow());
                        assertEquals(1,DiagnosticCollector.collect(copy).size());
                        assertTrue(named(copy,name).isEmpty());
                        assertTrue(copy.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast).noneMatch(f -> f.name().equals(name)));
                        assertTrue(copy.treeNodes().stream().noneMatch(node -> node instanceof Block));
                        assertTrue(copy.treeNodes().stream().allMatch(node -> targets(copy,node,Relation.CALLS).isEmpty()));
                        if (source.equals(input)) assertEquals("int tail();",text(source,function(copy,"tail")));
                    }
                }
            }
        }
    }

    @Test
    void initializerIsRejectedOnlyForProvedBareFunctionAliases() throws Exception {
        final String source = "typedef int F(int); typedef F Chain; typedef int Obj; "
            + "int fun(int); Obj normal=2; F *pointer=&fun; "
            + "Chain bad=fun(1); Unknown unknown=3; F also=2; int tail();";
        try (var raw = new Parser(ParserConfiguration.builder(Language.CPP03).syntaxOnly().build());
             var analyzed = new Parser(Language.CPP03)) {
            final var before = raw.parse(source);
            assertTrue(errors(before).isEmpty());
            assertTrue(object(before,"bad").initializer().isPresent());
            final var graph = analyzed.parse(source);
            for (final var copy : List.of(graph, CppFunctionTypeTest.roundTrip(graph))) {
                assertEquals(2,errors(copy).size());
                final var bad = errors(copy).stream().filter(e -> e.parameters().contains("bad")).findFirst().orElseThrow();
                assertEquals(DiagnosticCodes.FUNCTION_ALIAS_INITIALIZER,bad.code());
                assertEquals("Chain bad=fun(1);",text(source,bad));
                assertEquals("fun(1)",at(source,bad.diagnosticFragment().orElseThrow()));
                assertTrue(named(copy,"bad").isEmpty());
                assertTrue(named(copy,"also").isEmpty());
                assertEquals(ComputedType.Kind.INT,type(copy,object(copy,"normal")).kind());
                assertEquals(ComputedType.Kind.POINTER,type(copy,object(copy,"pointer")).kind());
                assertEquals("Unknown unknown=3;",text(source,copy.parent(object(copy,"unknown")).orElseThrow()));
                assertTrue(targets(copy,object(copy,"unknown"),Relation.HAS_TYPE).isEmpty());
                assertEquals("int tail();",text(source,function(copy,"tail")));
                assertTrue(copy.treeNodes().stream().noneMatch(node -> node instanceof NamedCall));
            }
        }
    }

    @Test
    void lexicalProofHandlesClassBlockShadowConflictAndLaterNames() throws Exception {
        final String source = "typedef int F(int); typedef F G; G global { { } } int tail(); "
            + "class C { F member { } int field; }; "
            + "void outer(){ F local { } int next; {typedef int F; F scalar=1; F object { }} "
            + "{int F; F shadow { }} F init=1; } "
            + "typedef int Conflict(int); typedef double Conflict(int); Conflict conflict { } "
            + "Later unknown { } typedef int Later(int); Later known { }";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var copy : List.of(graph, CppFunctionTypeTest.roundTrip(graph))) {
                final var proved = errors(copy).stream().filter(e -> e.code().equals(DiagnosticCodes.FUNCTION_ALIAS_DEFINITION)).toList();
                assertEquals(4,proved.size());
                assertEquals(List.of("global","known","local","member"),proved.stream().map(e -> e.parameters().getLast()).sorted().toList());
                assertTrue(proved.stream().anyMatch(ErrorStatement.class::isInstance));
                assertEquals(4,errors(copy).stream().filter(e -> e.code().equals("expectedToken")).count());
                assertEquals(1,errors(copy).stream().filter(e -> e.code().equals(DiagnosticCodes.FUNCTION_ALIAS_INITIALIZER)).count());
                assertEquals(ComputedType.Kind.INT,type(copy,object(copy,"scalar")).kind());
                assertEquals(ComputedType.Kind.INT,type(copy,object(copy,"field")).kind());
                assertEquals(ComputedType.Kind.INT,type(copy,object(copy,"next")).kind());
                assertTrue(copy.treeNodes().stream().allMatch(node -> targets(copy,node,Relation.CALLS).isEmpty()));
            }
        }
    }

    @Test
    void macroTokensAndOptionalTerminatorAreNotAReconstructedWrittenSignature() throws Exception {
        final String source = "typedef int F(int);\n#define TYPE F\n#define NAME bad\nTYPE NAME {}; int tail();";
        try (var parser = new Parser(Language.CPP03)) {
            final var graph = parser.parse(source);
            for (final var copy : List.of(graph, CppFunctionTypeTest.roundTrip(graph))) {
                assertEquals(1, errors(copy).size());
                final var error = errors(copy).getFirst();
                assertEquals(DiagnosticCodes.FUNCTION_ALIAS_DEFINITION,error.code());
                assertEquals("TYPE NAME {};",text(source,error));
                final var header = error.rejectedHeader().orElseThrow();
                assertEquals("TYPE",text(source,header.typeIdentifier()));
                assertEquals("NAME",text(source,header.name()));
                assertEquals("{}",text(source,header));
                assertEquals("int tail();",text(source,function(copy,"tail")));
            }
        }
    }

    private static String at(final String source, final Fragment fragment) {
        return source.substring(fragment.begin().offset(), fragment.end().offset());
    }

    private static List<SyntaxError> errors(final Graph graph) {
        return graph.treeNodes().stream().filter(SyntaxError.class::isInstance).map(SyntaxError.class::cast).toList();
    }
}
