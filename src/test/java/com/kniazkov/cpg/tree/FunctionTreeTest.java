/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.algorithms.TreeCloner;
import com.kniazkov.cpg.graph.Graph;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FunctionTreeTest {

    @Test
    void typedAndGenericBuildersDescribeTheSameTwoFunctions() throws Exception {
        final var zero = new IntegerLiteral(null, 0);
        final var main = new Function.FunctionBuilder().setName("main").setReturnTypeName("int")
            .setBody(new Block.BlockBuilder().setStatements(List.of(
                new Return.ReturnBuilder().setExpression(zero).create())).create()).create();
        final var bare = new Function.FunctionBuilder().setName("f").setReturnTypeName("void")
            .setBody(new Block.BlockBuilder().setStatements(List.of(new Return.ReturnBuilder().create()))
                .create()).create();
        final var typed = new TranslationUnit.TranslationUnitBuilder().setFunctions(List.of(main, bare)).create();

        final Builder unit = builder("translationUnit", TranslationUnit.TYPE);
        assertTrue(unit.setChildren("function", List.of(
            genericFunction("main", "int", List.of(zero)),
            genericFunction("f", "void", List.of()))));
        assertEquals(GraphSerializer.serialize(graph(typed)), GraphSerializer.serialize(graph(unit.create())));
        assertEquals(List.of(main, bare), typed.children("function"));
        assertEquals("int", main.property(Properties.RETURN_TYPE_NAME).orElseThrow());
        assertSame(zero, ((Return) main.body().statements().getFirst()).expression().orElseThrow());
        assertTrue(((Return) bare.body().statements().getFirst()).expression().isEmpty());

        assertRole(TranslationUnit.TYPE, "declaration", DeclarationOccurrenceType.INSTANCE, Cardinality.LIST);
        assertRole(Function.TYPE, "body", Block.TYPE, Cardinality.OPTIONAL);
        assertRole(Function.TYPE, "parameter", Parameter.TYPE, Cardinality.LIST);
        assertRole(Block.TYPE, "statement", StatementType.INSTANCE, Cardinality.LIST);
        assertRole(Return.TYPE, "expression", ExpressionType.INSTANCE, Cardinality.OPTIONAL);
        assertTrue(Block.TYPE.isSubtypeOf(StatementType.INSTANCE));
        assertTrue(Return.TYPE.isSubtypeOf(StatementType.INSTANCE));
    }

    @Test
    void incompatibleChildrenAndCardinalitiesAreRejectedWithoutChangingTheBuilder() {
        final var expression = new IntegerLiteral(null, 0);
        final var statement = new Return(null, expression);
        final var block = new Block(null, List.of(statement));
        final var function = new Function(null, "f", "int", block);

        final var unit = new TranslationUnit.TranslationUnitBuilder().setFunctions(List.of(function));
        assertFalse(unit.setChildren("function", List.of(function, block)));
        assertEquals(List.of(function), unit.create().functions());

        final var definition = new Function.FunctionBuilder().setName("f").setReturnTypeName("int");
        assertTrue(definition.valid());
        assertTrue(definition.create().bodyOptional().isEmpty());
        assertTrue(definition.setChildren("body", List.of(block)));
        assertFalse(definition.setChildren("body", List.of(statement)));
        assertFalse(definition.setChildren("body", List.of(block, block)));
        assertFalse(definition.setChildren("expression", List.of(expression)));
        assertSame(block, definition.create().body());
        assertTrue(definition.setChildren("body", List.of()));
        assertTrue(definition.create().bodyOptional().isEmpty());

        final var statements = new Block.BlockBuilder().setStatements(List.of(statement));
        assertFalse(statements.setChildren("statement", List.of(statement, expression)));
        assertEquals(List.of(statement), statements.create().statements());

        final var returning = new Return.ReturnBuilder().setExpression(expression);
        assertFalse(returning.setChildren("expression", List.of(block)));
        assertFalse(returning.setChildren("expression", List.of(expression, expression)));
        assertSame(expression, returning.create().expression().orElseThrow());
        assertTrue(returning.setChildren("expression", List.of()));
        assertTrue(returning.create().expression().isEmpty());
    }

    @Test
    void cloningAndJsonPreserveEmptyBlocksAndOrderedStatements() throws Exception {
        final var source = new StringSource("prototype.cpp", "void empty() {}\nint main() { return 2; return 1; }");
        final var first = new Return(null, new IntegerLiteral(null, 2));
        final var second = new Return(null, new IntegerLiteral(null, 1));
        final var list = new ArrayList<Statement>(List.of(first, second));
        final var nonempty = new Block(null, list);
        list.clear();
        assertEquals(List.of(first, second), nonempty.statements());
        assertThrows(UnsupportedOperationException.class, () -> nonempty.children("statement").clear());
        final var unit = new TranslationUnit(source.fragment(0, source.text().length()), List.of(
            new Function(null, "empty", "void", new Block(null, List.of())),
            new Function(null, "main", "int", nonempty)));

        final var original = graph(unit);
        final String json = GraphSerializer.serialize(original);
        final var clone = graph(TreeCloner.clone(unit));
        final var restored = GraphDeserializer.deserializeOrThrow(json);
        assertEquals(source.text(), source.text(clone.root().fragment().orElseThrow()));
        for (final Graph copy : List.of(clone, restored)) {
            final var root = (TranslationUnit) copy.root();
            assertNotSame(unit, root);
            // Graph JSON preserves coordinates and source names, not the source contents.
            final var range = root.fragment().orElseThrow();
            assertEquals(source.name(), range.source().name());
            assertEquals(source.text().length(), range.end().offset());
            assertEquals(json, GraphSerializer.serialize(copy));
            assertEquals(List.of("empty", "main"), root.functions().stream().map(Function::name).toList());
            assertTrue(root.functions().getFirst().body().statements().isEmpty());
            final var main = root.functions().getLast();
            assertEquals(List.of(2, 1), main.body().statements().stream().map(statement ->
                ((Return) statement).expression().orElseThrow().property(Properties.VALUE).orElseThrow())
                .toList());
            assertSame(root, copy.parent(main).orElseThrow());
            assertSame(main, copy.parent(main.body()).orElseThrow());
            for (final Statement statement : main.body().statements()) {
                final var value = ((Return) statement).expression().orElseThrow();
                assertSame(main.body(), copy.parent(statement).orElseThrow());
                assertSame(statement, copy.parent(value).orElseThrow());
                assertTrue(copy.edges(statement).isEmpty());
            }
            assertEquals(9, copy.treeNodes().size());
            assertEquals(copy.treeNodes(), copy.nodes());
            assertTrue(copy.parent(root).isEmpty());
            assertTrue(copy.edges(main).isEmpty());
        }
    }

    private static Node genericFunction(final String name, final String type, final List<Node> expression) {
        final Builder statement = builder("return", Return.TYPE);
        assertTrue(statement.setChildren("expression", expression));
        final Builder block = builder("block", Block.TYPE);
        assertTrue(block.setChildren("statement", List.of(statement.create())));
        final Builder function = builder("function", Function.TYPE);
        assertTrue(function.setProperty(Properties.NAME, name));
        assertTrue(function.setProperty(Properties.RETURN_TYPE_NAME, type));
        assertTrue(function.setChildren("body", List.of(block.create())));
        return function.create();
    }

    private static Builder builder(final String name, final Type expected) {
        final Type type = TypeFactory.instance().byName(name).orElseThrow();
        assertSame(expected, type);
        return type.builder();
    }

    private static void assertRole(
        final Type parent, final String tag, final AbstractType child, final Cardinality cardinality
    ) {
        final ChildDescriptor d = parent.children().stream().filter(item -> tag.equals(item.tag()))
            .findFirst().orElseThrow();
        assertSame(child, d.type());
        assertSame(cardinality, d.cardinality());
    }

    private static Graph graph(final Node root) {
        return Graph.builder().setRoot(root).create();
    }
}
