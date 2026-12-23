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
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A collected function-like invocation, before substitution. */
public record MacroInvocation(Fragment range, String name, int expected, int actual, String status, String rawSpelling) implements Node {
    public static final Property<Integer> EXPECTED = new Property<>("expectedArguments", Integer.class);
    public static final Property<Integer> ACTUAL = new Property<>("actualArguments", Integer.class);
    public static final Property<String> STATUS = new Property<>("macroInvocationStatus", String.class);
    public static final Type TYPE = new InvocationType();

    public MacroInvocation(final Fragment range, final String name, final int expected, final int actual,
                           final String status) {
        this(range, name, expected, actual, status, null);
    }

    public MacroInvocation {
        // Equal spellings are already represented by NAME; keep historical JSON byte shape.
        if (name.equals(rawSpelling)) {
            rawSpelling = null;
        }
    }

    @Override public Type type() { return TYPE; }
    @Override public Optional<Fragment> fragment() { return Optional.of(range); }
    @Override public List<Node> children(final String tag) { return List.of(); }
    @Override public Map<Property<?>, Object> properties() {
        return rawSpelling == null ? Map.of(Properties.NAME, name, EXPECTED, expected, ACTUAL, actual, STATUS, status)
            : Map.of(Properties.NAME, name, EXPECTED, expected, ACTUAL, actual, STATUS, status,
                Properties.RAW_SPELLING, rawSpelling);
    }

    private static final class InvocationType implements Type {
        @Override public String name() { return "cpp.macroInvocation"; }
        @Override public Set<ChildDescriptor> children() { return Set.of(); }
        @Override public Set<Property<?>> properties() { return Set.of(Properties.NAME, EXPECTED, ACTUAL, STATUS, Properties.RAW_SPELLING); }
        @Override public Set<AbstractType> parents() { return Set.of(NodeType.INSTANCE); }
        @Override public Builder builder() {
            return new Builder() {
                private Fragment range;
                private String name;
                private Integer expected;
                private Integer actual;
                private String status;
                private String rawSpelling;

                @Override public void setFragment(final Fragment value) { range = value; }
                @Override public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (key.equals(Properties.NAME) && value instanceof String text) {
                        name = text;
                        return true;
                    }
                    if (key.equals(Properties.RAW_SPELLING) && value instanceof String text) {
                        rawSpelling = text;
                        return true;
                    }
                    if (key.equals(EXPECTED) && value instanceof Integer count && count >= 0) {
                        expected = count;
                        return true;
                    }
                    if (key.equals(ACTUAL) && value instanceof Integer count && count >= 0) {
                        actual = count;
                        return true;
                    }
                    if (key.equals(STATUS) && value instanceof String text) {
                        status = text;
                        return true;
                    }
                    return false;
                }
                @Override public boolean setChildren(final String tag, final List<Node> nodes) { return false; }
                @Override public boolean valid() {
                    return range != null && name != null && expected != null && actual != null && status != null;
                }
                @Override public Node create() { return new MacroInvocation(range, name, expected, actual, status, rawSpelling); }
            };
        }
    }
}
