/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.TokenCursor;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppFunctionHeaderTest {

    @Test
    void prototypesAndDefinitionsPreserveTypedParameterOrderAndOptionalNames() throws Exception {
        final var source = new StringSource("functions.cpp", """
            int f(int x, int y);
            void f(int);
            int f(int value, int step) { return value; }
            """);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var parsed = parser.parse(source);
            for (final var graph : CppDeclarationTest.roundTrip(parsed)) {
                final var root = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(3, root.functions().size());
                assertEquals(List.of("f", "f", "f"), root.functions().stream().map(Function::name).toList());

                final var named = root.functions().getFirst();
                assertTrue(named.bodyOptional().isEmpty());
                assertEquals("int", named.returnTypeName());
                assertEquals(List.of(Optional.of("x"), Optional.of("y")),
                    named.parameters().stream().map(Parameter::name).toList());
                assertEquals(List.of("int", "int"), named.parameters().stream().map(Parameter::typeName).toList());
                final var suffix = named.suffix().orElseThrow();
                assertTrue(named.children(Identifiers.PARAMETER).isEmpty());
                assertEquals(named.parameters(), suffix.children(Identifiers.PARAMETER));
                assertSame(named.declarator().orElseThrow(), graph.parent(suffix).orElseThrow());
                assertSame(named, graph.parent(named.declarator().orElseThrow()).orElseThrow());
                assertSame(suffix, graph.parent(named.parameters().getFirst()).orElseThrow());
                assertSame(suffix, graph.parent(named.parameters().getLast()).orElseThrow());
                assertRange(source, named, "int f(int x, int y);");
                assertRange(source, named.parameters().getFirst(), "int x");
                assertRange(source, named.parameters().getLast(), "int y");
                assertThrows(UnsupportedOperationException.class, named.parameters()::clear);

                final var unnamed = root.functions().get(1);
                assertEquals("void", unnamed.returnTypeName());
                assertTrue(unnamed.bodyOptional().isEmpty());
                assertEquals(1, unnamed.parameters().size());
                final var parameter = unnamed.parameters().getFirst();
                assertTrue(parameter.name().isEmpty());
                assertTrue(parameter.property(Properties.NAME).isEmpty());
                assertEquals("int", parameter.typeName());
                assertRange(source, unnamed, "void f(int);");
                assertRange(source, parameter, "int");

                final var definition = root.functions().getLast();
                assertEquals(List.of(Optional.of("value"), Optional.of("step")),
                    definition.parameters().stream().map(Parameter::name).toList());
                assertInstanceOf(Return.class, definition.body().statements().getFirst());
                assertRange(source, definition.body(), "{ return value; }");
                assertTrue(graph.nodes().stream().allMatch(node -> graph.edges(node).isEmpty()));
            }
        }
    }

    @Test
    void onlyDefinitionOwnsAnEmptyBlockAfterJsonAndCloning() throws Exception {
        final var source = new StringSource("body.cpp", "void f();\r\nvoid f() {}");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var original = parser.parse(source);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(original.root())).create();
            final var pair = CppDeclarationTest.roundTrip(original);
            assertNotSame(original.root(), clone.root());
            assertEquals(GraphSerializer.serialize(original), GraphSerializer.serialize(clone));
            for (final var graph : List.of(pair.getFirst(), pair.getLast(), clone)) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                final var prototype = functions.getFirst();
                final var definition = functions.getLast();
                assertTrue(prototype.bodyOptional().isEmpty());
                assertTrue(prototype.children(Identifiers.BODY).isEmpty());
                assertThrows(IllegalStateException.class, prototype::body);
                final var block = definition.bodyOptional().orElseThrow();
                assertTrue(block.statements().isEmpty());
                assertEquals(List.of(block), definition.children(Identifiers.BODY));
                assertRange(source, prototype, "void f();");
                assertRange(source, block, "{}");
            }
        }
    }

    @Test
    void isolatedMemberHeadersSeparateTrailingConstAndLeaveFollowingTokensUnread() throws Exception {
        final var source = new StringSource("members.cpp", "int get() const");
        final var get = CppParser.parseFunctionHeader(CppLexer.lex(source));
        assertEquals("get", get.name());
        assertEquals("int", get.returnType());
        assertTrue(get.methodConst());
        assertTrue(get.parameters().isEmpty());
        assertEquals(source.fragment(0, source.text().length()), get.fragment());

        final var addSource = new StringSource("void add(int n) {");
        final var tokens = new TokenCursor<>(CppLexer.lex(addSource).tokens());
        final var add = new CppParser(tokens).functionHeader(true);
        assertEquals("add", add.name());
        assertEquals("void", add.returnType());
        assertFalse(add.methodConst());
        assertEquals(1, add.parameters().size());
        assertEquals(Optional.of("n"), add.parameters().getFirst().name());
        assertEquals("int", add.parameters().getFirst().typeName());
        assertEquals(Kind.LEFT_BRACE, tokens.peek().kind());

        final var qualified = CppParser.parseFunctionHeader(CppLexer.lex(new StringSource("const int *get() const")));
        assertEquals("const int *", qualified.returnType());
        assertTrue(qualified.methodConst());
        final var method = new Function(get.fragment(), get.name(), get.returnType(),
            get.parameters(), get.methodConst(), null);
        for (final var graph : CppDeclarationTest.roundTrip(Graph.builder().setRoot(method).create())) {
            final var actual = assertInstanceOf(Function.class, graph.root());
            assertTrue(actual.isMethodConst());
            assertEquals("int", actual.returnTypeName());
            assertTrue(actual.bodyOptional().isEmpty());
        }
    }

    @Test
    void voidClauseAndWrittenPointerParameterTypesAreKeptDistinct() throws Exception {
        final var source = new StringSource("parameters.cpp", "void f(void); void g(const Item *p, void *);");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var functions = ((TranslationUnit) graph.root()).functions();
                assertTrue(functions.getFirst().parameters().isEmpty());
                final var parameters = functions.getLast().parameters();
                assertEquals(List.of("Item", "void"), parameters.stream().map(Parameter::typeName).toList());
                assertEquals(List.of("const Item *", "void *"), parameters.stream().map(Parameter::typeSpelling).toList());
                assertEquals(List.of(Optional.of("p"), Optional.empty()), parameters.stream().map(Parameter::name).toList());
                assertRange(source, parameters.getFirst(), "const Item *p");
                assertRange(source, parameters.getLast(), "void *");
            }
        }
    }

    @Test
    void freeFunctionCannotUseTrailingConstAndTrailingCommaIsNotAParameter() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var free = new StringSource("int f() const;");
            final var trailingConst = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(free)));
            assertEquals(free.fragment(8, 13), trailingConst.fragment());
            final var comma = new StringSource("void f(int,);");
            final var missing = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(comma)));
            assertEquals(comma.fragment(11, 12), missing.fragment());
            for (final var source : List.of(free, comma)) {
                final var unit = (TranslationUnit) parser.parse(source).root();
                final var errorNode = assertInstanceOf(com.kniazkov.cpg.tree.ErrorDeclaration.class, unit.declarations().getFirst());
                assertEquals(source == free ? trailingConst.fragment() : missing.fragment(),
                    errorNode.diagnosticFragment().orElseThrow());
            }
        }
    }

    private static void assertRange(final StringSource source, final Node node, final String text) {
        final var fragment = node.fragment().orElseThrow();
        final int start = fragment.begin().offset();
        assertEquals(source.name(), fragment.source().name());
        assertEquals(text, source.text().substring(start, fragment.end().offset()));
        assertEquals(source.positionAt(start), fragment.begin());
        assertEquals(source.positionAt(start + text.length()), fragment.end());
    }
}
