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
import com.kniazkov.cpg.tree.AccessSpecifier;
import com.kniazkov.cpg.tree.AccessSpecifierType;
import com.kniazkov.cpg.tree.AccessVisibility;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.AccessLabel.Visibility;
import com.kniazkov.json.Json;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class CppClassTest {

    @Test
    void counterKeepsMemberStructureOrderAndPhysicalRanges() throws Exception {
        final String code = """
            class Counter {
                int value;
            public:
                void add(int n) {
                    if (n > 0)
                        value += n;
                }
                int get() const { return value; }
            };

            int main() {
                Counter c;
                for (int i = -1; i <= 3; ++i)
                    c.add(i);
                return c.get();
            }
            """.replace("\n", "\r\n");
        final var source = new StringSource("counter.cpp", code);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var original = parser.parse(source);
            final var clone = Graph.builder().setRoot(TreeCloner.clone(original.root())).create();
            final var graphs = new ArrayList<>(CppDeclarationTest.roundTrip(original));
            graphs.add(clone);
            assertNotSame(original.root(), clone.root());
            assertEquals(GraphSerializer.serialize(original), GraphSerializer.serialize(clone));

            for (final var graph : graphs) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                assertEquals(1, unit.classes().size());
                final var counter = unit.classes().getFirst();
                assertEquals("Counter", counter.name());
                assertEquals(Visibility.PRIVATE, counter.defaultVisibility());
                assertEquals(List.of(counter), unit.children(Identifiers.CPP_CLASS));
                assertEquals(4, counter.members().size());
                assertEquals(counter.members(), counter.children(Identifiers.MEMBER));
                assertSame(unit, graph.parent(counter).orElseThrow());
                counter.members().forEach(member -> assertSame(counter, graph.parent(member).orElseThrow()));

                final var field = assertInstanceOf(Declaration.class, counter.members().get(0));
                assertEquals("int", field.typeName());
                assertEquals("value", field.declarators().getFirst().name());
                assertRange(source, field, "int value;");
                assertRange(source, field.declarators().getFirst(), "value");
                final var label = assertInstanceOf(AccessLabel.class, counter.members().get(1));
                assertEquals(Visibility.PUBLIC, label.visibility());
                final var access = assertInstanceOf(AccessSpecifier.class, counter.members().get(1));
                assertSame(label, access);
                assertEquals(AccessVisibility.PUBLIC, access.accessVisibility());
                assertEquals(Optional.of("public"), access.property(Properties.VISIBILITY));
                assertTrue(access.type().isSubtypeOf(AccessSpecifierType.INSTANCE));
                assertRange(source, label, "public:");
                final var add = assertInstanceOf(Function.class, counter.members().get(2));
                assertEquals("add", add.name());
                assertFalse(add.isMethodConst());
                assertEquals(Optional.of("n"), add.parameters().getFirst().name());
                assertRange(source, add.parameters().getFirst(), "int n");
                assertRange(source, add, "void add(int n) {\r\n        if (n > 0)\r\n"
                    + "            value += n;\r\n    }");
                final var branch = assertInstanceOf(If.class, add.body().statements().getFirst());
                assertRange(source, branch, "if (n > 0)\r\n            value += n;");
                final var get = assertInstanceOf(Function.class, counter.members().get(3));
                assertEquals("get", get.name());
                assertTrue(get.isMethodConst());
                assertEquals("int", get.returnTypeName());
                assertRange(source, get, "int get() const { return value; }");
                assertRange(source, counter, code.substring(0, code.indexOf("};") + 2));

                assertEquals(1, unit.functions().size());
                final var main = unit.functions().getFirst();
                assertEquals("main", main.name());
                assertSame(unit, graph.parent(main).orElseThrow());
                final var loop = assertInstanceOf(For.class, main.body().statements().get(1));
                assertRange(source, loop, "for (int i = -1; i <= 3; ++i)\r\n        c.add(i);");
                final var result = assertInstanceOf(Return.class, main.body().statements().getLast());
                assertInstanceOf(MemberCall.class, result.expression().orElseThrow());
                assertRange(source, main, code.substring(code.indexOf("int main()"), code.lastIndexOf('}') + 1));
                assertTrue(graph.nodes().stream().allMatch(node -> graph.edges(node).isEmpty()));
            }
        }
    }

    @Test
    void accessLabelRetainsItsConcreteTypeAndLegacyVisibilityEncoding() throws Exception {
        final var visibility = Visibility.PROTECTED;
        final var label = new AccessLabel(null, visibility);
        final var graph = Graph.builder().setRoot(label).create();
        final var root = Json.parse(GraphSerializer.serialize(graph)).objectValueOrThrow()
            .element("root").orElseThrow().objectValueOrThrow();
        assertEquals("cpp.accessLabel", root.element("type").orElseThrow().stringValueOrThrow());
        final var value = root.element("properties").orElseThrow().objectValueOrThrow()
            .element("visibility").orElseThrow().stringValueOrThrow();
        assertEquals("protected", value);

        for (final var copy : CppDeclarationTest.roundTrip(graph)) {
            final AccessLabel concrete = assertInstanceOf(AccessLabel.class, copy.root());
            assertEquals(visibility, concrete.visibility());
            assertEquals(AccessVisibility.PROTECTED, concrete.accessVisibility());
        }
    }

    @Test
    void classRequiresItsSemicolonAndDoesNotAcceptInheritance() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var missing = new StringSource("class X {} int main() {}");
            final var error = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(missing)));
            assertRange(missing, error.fragment(), "int");
            final var inherited = new StringSource("class X : public Y {};");
            final var inheritance = assertThrows(CppParser.SyntaxException.class, () -> CppParser.parse(CppLexer.lex(inherited)));
            assertRange(inherited, inheritance.fragment(), ":");
            for (final var source : List.of(missing, inherited)) {
                final var graph = parser.parse(source);
                final var errorNode = assertInstanceOf(com.kniazkov.cpg.tree.ErrorDeclaration.class,
                    ((TranslationUnit) graph.root()).declarations().getFirst());
                assertRange(source, errorNode.diagnosticFragment().orElseThrow(), source == missing ? "int" : ":");
            }
        }
    }

    private static void assertRange(final StringSource source, final Node node, final String text) {
        assertRange(source, node.fragment().orElseThrow(), text);
    }

    private static void assertRange(final StringSource source, final Fragment actual,
                                    final String text) {
        final int start = source.text().indexOf(text);
        final var expected = source.fragment(start, start + text.length());
        assertEquals(expected.source().name(), actual.source().name());
        assertEquals(expected.begin(), actual.begin());
        assertEquals(expected.end(), actual.end());
    }
}
