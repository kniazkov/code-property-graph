/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.Builder;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A decoded preprocessing operand; not a claim about evaluation of the containing condition. */
public record ConditionOperand(Fragment range, String spelling, BigInteger value, boolean unsigned,
                               String kind, int index) implements Node {
    public static final Property<String> SPELLING = new Property<>("conditionOperandSpelling", String.class);
    public static final Property<String> VALUE = new Property<>("conditionOperandValue", String.class);
    public static final Property<Boolean> UNSIGNED = new Property<>("conditionOperandUnsigned", Boolean.class);
    public static final Property<String> KIND = new Property<>("conditionOperandKind", String.class);
    public static final Property<Integer> INDEX = new Property<>("conditionOperandIndex", Integer.class);
    public static final Type TYPE = new OperandType();

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.of(range); }
    @Override public List<Node> children(final String tag) { return List.of(); }
    @Override public Map<Property<?>, Object> properties() {
        // Use a decimal string so JSON consumers cannot round a u64 to a binary floating-point value.
        return Map.of(SPELLING, spelling, VALUE, value.toString(), UNSIGNED, unsigned, KIND, kind, INDEX, index);
    }

    private static final class OperandType implements Type {
        @Override public String name() { return "cpp.conditionOperand"; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return Set.of(SPELLING, VALUE, UNSIGNED, KIND, INDEX); }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Builder builder() { return new OperandBuilder(); }
    }

    private static final class OperandBuilder implements Builder {
        private Fragment range;
        private String spelling;
        private BigInteger value;
        private Boolean unsigned;
        private String kind;
        private Integer index;

        @Override public void setFragment(final Fragment fragment) { range = fragment; }
        @Override public <T> boolean setProperty(final Property<T> key, final T item) {
            if (SPELLING.equals(key) && item instanceof String text) {
                spelling = text;
            } else if (VALUE.equals(key) && item instanceof String text) {
                value = new BigInteger(text);
            } else if (UNSIGNED.equals(key) && item instanceof Boolean flag) {
                unsigned = flag;
            } else if (KIND.equals(key) && item instanceof String text) {
                kind = text;
            } else if (INDEX.equals(key) && item instanceof Integer number && number >= 0) {
                index = number;
            } else {
                return false;
            }
            return true;
        }
        @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
        @Override public boolean valid() {
            return range != null && spelling != null && value != null && unsigned != null && kind != null && index != null;
        }
        @Override public Node create() {
            if (!valid()) {
                throw new IllegalStateException("Incomplete condition operand");
            }
            return new ConditionOperand(range, spelling, value, unsigned, kind, index);
        }
    }
}
