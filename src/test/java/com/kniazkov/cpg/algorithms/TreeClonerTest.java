/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.algorithms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionType;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Type;
import com.kniazkov.cpg.tree.Variable;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TreeClonerTest {

    @Test
    void clonesSharedLeafByOccurrenceAndKeepsItsFragment() {
        final StringSource source = new StringSource("test.cpp", "x + x");
        final Fragment fragment = source.fragment(0, 1);
        final Variable shared = new Variable(fragment, "x");
        final Addition original = new Addition(null, shared, shared);

        final Addition copy = assertInstanceOf(Addition.class, TreeCloner.clone(original));

        assertNotSame(original, copy);
        assertSame(original.type(), copy.type());
        assertTrue(copy.fragment().isEmpty());
        assertNotSame(shared, copy.left());
        assertNotSame(shared, copy.right());
        assertNotSame(copy.left(), copy.right());
        assertSame(fragment, copy.left().fragment().orElseThrow());
        assertSame(fragment, copy.right().fragment().orElseThrow());
        assertEquals(Optional.of("x"), copy.left().property(Properties.NAME_PROPERTY));
        assertEquals(Optional.of("x"), copy.right().property(Properties.NAME_PROPERTY));
    }

    @Test
    void clonesSharedSubtreesAndPreservesDistinctRangesAndRoles() {
        final StringSource source = new StringSource("test.cpp", "x + x");
        final Fragment left = source.fragment(0, 1);
        final Fragment right = source.fragment(4, 5);
        final Addition subtree = new Addition(
            source.fragment(0, 5), new Variable(left, "x"), new Variable(right, "x")
        );
        final Addition original = new Addition(null, subtree, subtree);

        final Addition copy = assertInstanceOf(Addition.class, TreeCloner.clone(original));
        final Addition first = assertInstanceOf(Addition.class, copy.left());
        final Addition second = assertInstanceOf(Addition.class, copy.right());

        assertNotSame(subtree, first);
        assertNotSame(subtree, second);
        assertNotSame(first, second);
        for (final Addition branch : List.of(first, second)) {
            assertSame(subtree.fragment().orElseThrow(), branch.fragment().orElseThrow());
            assertNotSame(subtree.left(), branch.left());
            assertNotSame(subtree.right(), branch.right());
            assertNotSame(branch.left(), branch.right());
            assertSame(left, branch.left().fragment().orElseThrow());
            assertSame(right, branch.right().fragment().orElseThrow());
        }
        assertNotSame(first.left(), second.left());
        assertNotSame(first.right(), second.right());
    }

    @Test
    void preservesListOrderAndOwnProperties() {
        final Declarator first = new Declarator(null, "a");
        final Declarator second = new Declarator(null, "b");
        final Declaration original = new Declaration(null, "int", List.of(first, second, first));

        final Declaration copy = assertInstanceOf(Declaration.class, TreeCloner.clone(original));

        assertEquals("int", copy.typeName());
        assertEquals(List.of("a", "b", "a"), copy.declarators().stream().map(Declarator::name).toList());
        assertNotSame(first, copy.declarators().get(0));
        assertNotSame(second, copy.declarators().get(1));
        assertNotSame(copy.declarators().get(0), copy.declarators().get(2));
    }

    @Test
    void rejectsCyclesBeforeInvokingAnyBuilder() {
        final IllegalArgumentException error = assertThrows(
            IllegalArgumentException.class, () -> TreeCloner.clone(new CyclicNode())
        );

        assertTrue(error.getMessage().contains("Cycle"));
    }

    private static final class CyclicNode implements Node {

        private static final Type TYPE = new Type() {
            private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
                .required(ExpressionType.INSTANCE, "self")
                .create();

            @Override
            public String name() {
                return "cycle";
            }

            @Override
            public Set<ChildDescriptor> children() {
                return CHILDREN;
            }

            @Override
            public Set<AbstractType> parents() {
                return Set.of(ExpressionType.INSTANCE);
            }

            @Override
            public Builder builder() {
                throw new AssertionError("A cyclic node must not be built");
            }
        };

        @Override
        public Type type() {
            return TYPE;
        }

        @Override
        public Optional<Fragment> fragment() {
            return Optional.empty();
        }

        @Override
        public Map<Property<?>, Object> properties() {
            return Collections.emptyMap();
        }

        @Override
        public List<Node> children(final String tag) {
            return "self".equals(tag) ? List.of(this) : Collections.emptyList();
        }
    }
}
