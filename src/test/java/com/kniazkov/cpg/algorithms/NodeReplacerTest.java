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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NodeReplacerTest {

    private static IntegerLiteral integer(final int value) {
        return new IntegerLiteral(Optional.empty(), value);
    }

    private static Addition add(final Expression left, final Expression right) {
        return new Addition(Optional.empty(), left, right);
    }

    @Test
    void replacesSubtreeAndReusesUnchangedPart() {
        // Builds (1 + 2 + 3) + (4 + 5).
        final Expression one = integer(1);
        final Expression two = integer(2);
        final Expression three = integer(3);
        final Expression four = integer(4);
        final Expression five = integer(5);
        final Expression oneTwo = add(one, two);
        final Expression oneTwoThree = add(oneTwo, three);
        final Expression fourFive = add(four, five);
        final Expression root = add(oneTwoThree, fourFive);

        // Replaces (4 + 5) with 9, producing (1 + 2 + 3) + 9.
        final Map<Node, Node> replacements = new HashMap<>();
        replacements.put(fourFive, integer(9));

        final Node result = NodeReplacer.replace(root, replacements).orElseThrow();

        assertNotSame(root, result);
        final Addition sum = assertInstanceOf(Addition.class, result);
        // The unchanged left subtree is reused by reference.
        assertSame(oneTwoThree, sum.left());
        final IntegerLiteral nine = assertInstanceOf(IntegerLiteral.class, sum.right());
        assertEquals(9, nine.value());
    }

    @Test
    void emptyMapReturnsSameTree() {
        final Expression root = add(add(integer(1), integer(2)), integer(3));
        final Node result = NodeReplacer.replace(root, new HashMap<>()).orElseThrow();
        assertSame(root, result);
    }

    @Test
    void replacesLeafAndRebuildsPath() {
        final Expression one = integer(1);
        final Expression two = integer(2);
        final Expression root = add(one, two);
        final IntegerLiteral ten = integer(10);
        final Map<Node, Node> replacements = new HashMap<>();
        replacements.put(one, ten);

        final Node result = NodeReplacer.replace(root, replacements).orElseThrow();

        final Addition sum = assertInstanceOf(Addition.class, result);
        assertNotSame(root, sum);
        assertTrue(sum.fragment().isEmpty());
        assertSame(ten, sum.left());
        assertSame(two, sum.right());
    }

    @Test
    void replacesRootItself() {
        final Expression root = add(integer(1), integer(2));
        final IntegerLiteral seven = integer(7);
        final Map<Node, Node> replacements = new HashMap<>();
        replacements.put(root, seven);
        assertSame(seven, NodeReplacer.replace(root, replacements).orElseThrow());
    }

    @Test
    void ignoresUnknownKeys() {
        final Expression root = add(integer(1), integer(2));
        final Map<Node, Node> replacements = new HashMap<>();
        replacements.put(integer(99), integer(100));
        assertSame(root, NodeReplacer.replace(root, replacements).orElseThrow());
    }

    @Test
    void preservesZeroLengthFragmentWhenRebuilding() {
        final Fragment fragment = new StringSource("test.cpp", "1 + 2").fragment(0, 0);
        final Expression one = integer(1);
        final Expression two = integer(2);
        final Addition root = new Addition(Optional.of(fragment), one, two);
        final Map<Node, Node> replacements = new HashMap<>();
        replacements.put(one, integer(10));

        final Node result = NodeReplacer.replace(root, replacements).orElseThrow();

        assertSame(fragment, result.fragment().orElseThrow());
    }

    @Test
    void rejectsNonExpressionInExpressionSlot() {
        final Expression one = integer(1);
        final Expression two = integer(2);
        final Expression root = add(one, two);
        final Map<Node, Node> replacements = new HashMap<>();
        // A synthetic node is a Node but not an Expression, so the addition
        // builder must reject it and the whole replacement must fail.
        replacements.put(one, new SyntheticNode(Optional.empty()));

        final Optional<Node> result = NodeReplacer.replace(root, replacements);

        assertTrue(result.isEmpty());
    }

    @Test
    void allowsNonExpressionReplacementAtRoot() {
        final Expression root = add(integer(1), integer(2));
        final SyntheticNode synthetic = new SyntheticNode(Optional.empty());
        final Map<Node, Node> replacements = new HashMap<>();
        replacements.put(root, synthetic);

        // The root is just a Node, so no parent slot needs to accept it.
        assertSame(synthetic, NodeReplacer.replace(root, replacements).orElseThrow());
    }
}
