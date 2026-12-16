/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.*;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GraphViewTest {
    private static final Type GROUP = new Type() {
        public String name() { return "test.customGroup"; }
        public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        public Set<ChildDescriptor> children() { return ChildDescriptor.builder().list(NodeType.INSTANCE, "customRole").create(); }
        public Builder builder() { throw new UnsupportedOperationException(); }
    };
    private record Group(List<Node> members) implements Node {
        public Type type() { return GROUP; }
        public Optional<Fragment> fragment() { return Optional.empty(); }
        public Map<Property<?>, Object> properties() { return Map.of(); }
        public List<Node> children(String tag) { return tag.equals("customRole") ? members : List.of(); }
    }

    @Test
    void unknownRolesKeepOrderAndGraphPropertiesCanSelectAnyRegisteredType() {
        TypeFactory.instance().register(GROUP);
        var first = new IntegerLiteral(null, 1);
        var second = new IntegerLiteral(null, 2);
        var root = new Group(List.of(first, second));
        var graph = Graph.builder().setRoot(root).addProperty(root, new Property<>("tag", String.class), "A<&>")
            .addEdge(first, second, Relation.CALLS).create();
        for (var template : ViewOptions.Template.values()) {
            var options = new ViewOptions(template, Set.of(Relation.CALLS), GROUP,
                List.of(new ViewOptions.Filter("tag", "A<&>")), 10);
            var view = new GraphView(graph, options);
            assertEquals(3, view.nodes().size());
            var ids = view.nodes();
            String dot = DotWriter.render(graph, options);
            String prefix = "n" + ids.indexOf(root) + " -> n";
            int firstEdge = dot.indexOf(prefix + ids.indexOf(first) + " [label=\"\u00a0customRole\"");
            int secondEdge = dot.indexOf(prefix + ids.indexOf(second) + " [label=\"\u00a0customRole\"");
            assertTrue(firstEdge >= 0 && secondEdge > firstEdge, dot);
            assertTrue(dot.contains("tag: <FONT COLOR=\"#1d4ed8\">A&lt;&amp;&gt;</FONT>"));
        }
    }

    @Test
    void folderShapeFollowsTheFinalSetOfHiddenChildren() {
        var inner = new NamedCall(null, "inner", List.of());
        var outer = new NamedCall(null, "outer", List.of(inner, new IntegerLiteral(null, 1)));
        var graph = Graph.builder().setRoot(outer).create();
        var rootsOnly = new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), CallType.INSTANCE, List.of(), 0);
        var folders = DotWriter.render(graph, rootsOnly).lines().filter(line -> line.contains("shape=folder")).toList();
        assertEquals(1, folders.size());
        assertTrue(folders.getFirst().contains(">outer</FONT>"));
        assertTrue(folders.getFirst().contains("… (+1)"));

        var expanded = new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), CallType.INSTANCE, List.of(), 1);
        assertFalse(DotWriter.render(graph, expanded).contains("shape=folder"));
    }

    @Test
    void boundaryHidesIncomingAndOutgoingRelationsButKeepsEdgesAcrossVisibleRoots() {
        var first = new NamedCall(null, "a", List.of());
        var second = new NamedCall(null, "b", List.of());
        var outside = new IntegerLiteral(null, 1);
        var graph = Graph.builder().setRoot(new Group(List.of(first, second, outside)))
            .addEdge(first, second, Relation.CALLS).addEdge(first, outside, Relation.CALLS)
            .addEdge(outside, second, Relation.CALLS).create();
        var options = new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(Relation.CALLS),
            CallType.INSTANCE, List.of(), 0);
        var view = new GraphView(graph, options);
        assertEquals(2, view.nodes().size());
        assertEquals(1, DotWriter.render(graph, options).lines().filter(l -> l.contains(" -> ")).count());
        var empty = new GraphView(graph, new ViewOptions(ViewOptions.Template.SUBTREES, Set.of(), GROUP,
            List.of(new ViewOptions.Filter("absent", "")), 0));
        var nothing = empty.nodes().getFirst();
        assertEquals("∅", nothing.type().name());
        assertTrue(nothing.properties().isEmpty() && nothing.fragment().isEmpty() && nothing.type().children().isEmpty());
        assertFalse(graph.nodes().contains(nothing));
    }
}
