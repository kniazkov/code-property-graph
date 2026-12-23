/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A call written with an ungrouped name, independent of the eventual target. */
public final class NamedCall extends Call {

    /** The shared syntax type of this node. */
    public static final Type TYPE = PostfixType.NAMED_CALL;

    private final String name;
    private final Map<Property<?>, Object> properties;

    /** Creates a call with its written name and arguments. */
    public NamedCall(final Fragment fragment, final String name, final List<? extends Expression> arguments) {
        this(fragment, name, arguments, NameOrder.ABSENT);
    }

    /** Creates a named syntax occurrence with optional preprocessed coordinates. */
    public NamedCall(final Fragment fragment, final String name, final List<? extends Expression> arguments, final NameOrder order) {
        super(fragment, arguments);
        this.name = Objects.requireNonNull(name, "name");
        this.properties = order.properties(Map.of(Properties.NAME, name), false);
    }

    /** Returns the written name, not a resolved function name. */
    public String name() {
        return name;
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }
}
