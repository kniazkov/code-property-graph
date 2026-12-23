/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree.cpp;

import com.kniazkov.cpg.tree.AbstractType;
import com.kniazkov.cpg.tree.ChildDescriptor;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NodeType;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Property;
import com.kniazkov.cpg.tree.Type;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Detached provenance vertices, kept separate from C++ syntax. */
public abstract sealed class MacroOrigin implements Node
    permits MacroOrigin.MacroDefinition, MacroOrigin.MacroExpansion, MacroOrigin.MacroToken {
    public static final Property<String> MACRO_KIND = new Property<>("macroKind", String.class);
    public static final Property<Integer> TOKEN_INDEX = new Property<>("macroTokenIndex", Integer.class);

    private final Fragment range;
    private final String spelling;
    private final Integer index;

    private MacroOrigin(final Fragment range, final String spelling, final Integer index) {
        this.range = range;
        this.spelling = Objects.requireNonNull(spelling);
        this.index = index;
    }

    @Override
    public final Optional<Fragment> fragment() {
        return Optional.ofNullable(range);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return index == null ? Map.of(Properties.NAME, spelling)
            : Map.of(Properties.NAME, spelling, TOKEN_INDEX, index);
    }

    @Override
    public final List<Node> children(final String tag) {
        return List.of();
    }

    public static final class MacroDefinition extends MacroOrigin {
        public static final Type TYPE = new OriginType("cpp.macroDefinition", Shape.DEFINITION);

        private final String kind;

        public MacroDefinition(final Fragment range, final String name, final String kind) {
            super(range, name, null);
            this.kind = Objects.requireNonNull(kind);
        }

        @Override
        public Map<Property<?>, Object> properties() {
            return Map.of(Properties.NAME, super.properties().get(Properties.NAME), MACRO_KIND, kind);
        }

        @Override
        public Type type() {
            return TYPE;
        }
    }

    public static final class MacroExpansion extends MacroOrigin {
        public static final Type TYPE = new OriginType("cpp.macroExpansion", Shape.EXPANSION);

        private final String rawSpelling;

        public MacroExpansion(final Fragment range, final String name) {
            this(range, name, null);
        }

        public MacroExpansion(final Fragment range, final String name, final String rawSpelling) {
            super(range, name, null);
            this.rawSpelling = name.equals(rawSpelling) ? null : rawSpelling;
        }

        @Override
        public Map<Property<?>, Object> properties() {
            return rawSpelling == null ? super.properties()
                : Map.of(Properties.NAME, super.properties().get(Properties.NAME), Properties.RAW_SPELLING, rawSpelling);
        }

        @Override
        public Type type() {
            return TYPE;
        }
    }

    public static final class MacroToken extends MacroOrigin {
        public static final Type TYPE = new OriginType("cpp.macroToken", Shape.TOKEN);

        public MacroToken(final Fragment range, final String spelling, final int index) {
            super(range, spelling, index);
        }

        @Override
        public Type type() {
            return TYPE;
        }
    }

    private enum Shape { DEFINITION, EXPANSION, TOKEN }

    private record OriginType(String name, Shape shape) implements Type {
        @Override
        public Set<ChildDescriptor> children() {
            return Set.of();
        }

        @Override
        public Set<Property<?>> properties() {
            return switch (shape) {
                case TOKEN -> Set.of(Properties.NAME, TOKEN_INDEX);
                case DEFINITION -> Set.of(Properties.NAME, MACRO_KIND);
                case EXPANSION -> Set.of(Properties.NAME, Properties.RAW_SPELLING);
            };
        }

        @Override
        public Set<AbstractType> parents() {
            return Set.of(NodeType.INSTANCE);
        }

        @Override
        public com.kniazkov.cpg.tree.Builder builder() {
            return new com.kniazkov.cpg.tree.Builder() {
                private Fragment fragment;
                private String spelling;
                private String rawSpelling;
                private Integer index;
                private String kind = "objectLike";

                @Override
                public void setFragment(final Fragment range) {
                    fragment = Objects.requireNonNull(range);
                }

                @Override
                public <T> boolean setProperty(final Property<T> property, final T value) {
                    if (Properties.NAME.equals(property) && value instanceof String name) {
                        spelling = name;
                        return true;
                    }
                    if (shape == Shape.EXPANSION && Properties.RAW_SPELLING.equals(property)
                        && value instanceof String text) {
                        rawSpelling = text;
                        return true;
                    }
                    if (shape == Shape.DEFINITION && MACRO_KIND.equals(property) && value instanceof String text
                        && (text.equals("objectLike") || text.equals("functionLike") || text.equals("builtIn"))) {
                        kind = text;
                        return true;
                    }
                    if (shape == Shape.TOKEN && TOKEN_INDEX.equals(property) && value instanceof Integer position
                        && position >= 0) {
                        index = position;
                        return true;
                    }
                    return false;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    return false;
                }

                @Override
                public boolean valid() {
                    final boolean builtIn = shape == Shape.DEFINITION && kind.equals("builtIn");
                    // A compound generated argument may have no contiguous physical source interval.
                    return (builtIn ? fragment == null : shape == Shape.TOKEN || fragment != null) && spelling != null
                        && (shape != Shape.TOKEN || index != null);
                }

                @Override
                public Node create() {
                    return switch (shape) {
                        case DEFINITION -> new MacroDefinition(fragment, spelling, kind);
                        case EXPANSION -> new MacroExpansion(fragment, spelling, rawSpelling);
                        case TOKEN -> new MacroToken(fragment, spelling, index);
                    };
                }
            };
        }
    }
}
