/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A written parameter declaration. Its name may be omitted. */
public sealed class Parameter implements Node permits AmbiguousParameter {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new ParameterType();

    private final Fragment fragment;
    private final String typeName;
    private final String typeSpelling;
    private final String name;
    private final List<Node> declaratorNodes;
    private final List<Node> typeIdentifierNodes;
    private final List<Node> defaultArgumentNodes;
    private final Map<Property<?>, Object> properties;

    /** Creates a parameter with its base name, full type spelling and optional parameter name. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling, final String name) {
        this(fragment, typeName, typeSpelling, name, NameOrder.ABSENT);
    }

    /** Creates a named or unnamed parameter; only named parameters can have name coordinates. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order) {
        this(fragment, typeName, typeSpelling, name, order, null);
    }

    /** Retains canonical expanded type syntax, including the supported pointer operators. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, null, null);
    }

    /** Keeps the explicit storage class out of the written and canonical type. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType,
                     final StorageClass storage, final String declSpecifierSpelling) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, storage, declSpecifierSpelling, null, CvQualifiers.NONE);
    }

    /** Recursive form; its name remains on the parameter, not on the structural child. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType,
                     final StorageClass storage, final String declSpecifierSpelling,
                     final ParameterDeclarator declarator, final CvQualifiers baseQualifiers) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, storage, declSpecifierSpelling,
            declarator, baseQualifiers, null);
    }

    /** Retains the actual named base token independently of the parameter name. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType,
                     final StorageClass storage, final String declSpecifierSpelling,
                     final ParameterDeclarator declarator, final CvQualifiers baseQualifiers,
                     final Identifier typeIdentifier) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, storage, declSpecifierSpelling,
            declarator, baseQualifiers, typeIdentifier, null);
    }

    /** Retains the written default expression independently of the declarator and function type. */
    public Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                     final String name, final NameOrder order, final String normalizedType,
                     final StorageClass storage, final String declSpecifierSpelling,
                     final ParameterDeclarator declarator, final CvQualifiers baseQualifiers,
                     final Identifier typeIdentifier, final Expression defaultArgument) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, storage, declSpecifierSpelling,
            declarator, baseQualifiers, typeIdentifier, defaultArgument, false);
    }

    private Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                      final String name, final NameOrder order, final String normalizedType,
                      final StorageClass storage, final String declSpecifierSpelling,
                      final ParameterDeclarator declarator, final CvQualifiers baseQualifiers,
                      final Identifier typeIdentifier, final Expression defaultArgument, final boolean groupedNameProved) {
        this(fragment, typeName, typeSpelling, name, order, normalizedType, storage, declSpecifierSpelling,
            declarator, baseQualifiers, typeIdentifier, defaultArgument, groupedNameProved, null);
    }

    private Parameter(final Fragment fragment, final String typeName, final String typeSpelling,
                      final String name, final NameOrder order, final String normalizedType,
                      final StorageClass storage, final String declSpecifierSpelling,
                      final ParameterDeclarator declarator, final CvQualifiers baseQualifiers,
                      final Identifier typeIdentifier, final Expression defaultArgument, final boolean groupedNameProved,
                      final String elaboratedClassKey) {
        if (elaboratedClassKey != null && (!ElaboratedHeader.validKey(elaboratedClassKey)
            || !ElaboratedHeader.actualToken(typeIdentifier, order, name != null)
            || !ElaboratedHeader.directParameter(declarator) || groupedNameProved)) {
            throw new IllegalArgumentException("Inconsistent elaborated parameter syntax");
        }
        if (groupedNameProved && (order.ordinal() == null || !groupedName(name, declarator))) {
            throw new IllegalArgumentException("A proved parenthesized name requires written grouping");
        }
        Objects.requireNonNull(baseQualifiers, "baseQualifiers");
        if (typeIdentifier != null && !typeName.equals(typeIdentifier.name())) {
            throw new IllegalArgumentException("Parameter type identifier disagrees with the base name");
        }
        if (declarator == null && baseQualifiers != CvQualifiers.NONE) {
            throw new IllegalArgumentException("Structural base qualifiers require a declarator");
        }
        if (name == null && order.ordinal() != null) {
            throw new IllegalArgumentException("An unnamed parameter has no name token");
        }
        this.fragment = fragment;
        this.typeName = Objects.requireNonNull(typeName, "typeName");
        this.typeSpelling = Objects.requireNonNull(typeSpelling, "typeSpelling");
        this.name = name;
        this.declaratorNodes = declarator == null ? List.of() : List.of(declarator);
        this.typeIdentifierNodes = typeIdentifier == null ? List.of() : List.of(typeIdentifier);
        this.defaultArgumentNodes = defaultArgument == null ? List.of() : List.of(defaultArgument);
        final Map<Property<?>, Object> values = new HashMap<>();
        values.put(Properties.TYPE_NAME, typeName);
        if (elaboratedClassKey != null) values.put(Properties.ELABORATED_CLASS_KEY, elaboratedClassKey);
        if (baseQualifiers.isConst()) {
            values.put(Properties.CONST, true);
        }
        if (baseQualifiers.isVolatile()) {
            values.put(Properties.VOLATILE, true);
        }
        if (!typeName.equals(typeSpelling)) {
            values.put(Properties.TYPE_SPELLING, typeSpelling);
        }
        if (normalizedType != null && !normalizedType.equals(typeSpelling)) {
            values.put(Properties.NORMALIZED_TYPE_SPELLING, normalizedType);
        }
        if (groupedNameProved) values.put(Properties.PARENTHESIZED_NAME_PROVED, true);
        if (name != null) {
            values.put(Properties.NAME, name);
        }
        if (storage != null) {
            values.put(Properties.STORAGE_CLASS, storage.name());
        }
        if (declSpecifierSpelling != null) {
            values.put(Properties.DECL_SPECIFIER_SPELLING, declSpecifierSpelling);
        }
        this.properties = order.properties(values, true);
    }

    static boolean groupedName(final String name, final ParameterDeclarator declarator) {
        if (name == null || declarator == null || declarator.group().isEmpty() || !declarator.suffixes().isEmpty()) return false;
        for (var group = declarator.group().orElse(null); group != null; group = group.group().orElse(null)) {
            if (!group.operators().isEmpty() || !group.suffixes().isEmpty()) return false;
        }
        return true;
    }

    /** Marks only the named branch committed by contextual name classification. */
    public Parameter provedParenthesizedName() {
        return new Parameter(fragment, typeName, typeSpelling, name, NameOrder.from(this), normalizedType(),
            storageClass().orElse(null), declSpecifierSpelling().orElse(null), declarator().orElse(null),
            structuralBaseQualifiers(), typeIdentifier().orElse(null), defaultArgument().orElse(null), true);
    }

    /** Attach syntax metadata to the same written base token and unchanged children. */
    public Parameter withElaboratedClassKey(final String key) {
        if (this instanceof AmbiguousParameter) throw new IllegalArgumentException("An alternative is not an actual slot");
        return new Parameter(fragment, typeName, typeSpelling, name, NameOrder.from(this), normalizedType(),
            storageClass().orElse(null), declSpecifierSpelling().orElse(null), declarator().orElse(null),
            structuralBaseQualifiers(), typeIdentifier().orElse(null), defaultArgument().orElse(null), isParenthesizedNameProved(),
            Objects.requireNonNull(key));
    }

    /** The actual written key; no lookup or introduction is implied. */
    public Optional<String> elaboratedClassKey() {
        return property(Properties.ELABORATED_CLASS_KEY);
    }

    /** Older JSON may store grouped syntax without proving the identifier category. */
    public boolean isParenthesizedNameProved() {
        return property(Properties.PARENTHESIZED_NAME_PROVED).orElse(false);
    }

    /** The historical tree did not record whether this bare name was a type. */
    public boolean isUnprovedParenthesizedName() {
        return groupedName(name, declarator().orElse(null)) && !isParenthesizedNameProved();
    }

    /** The expression written at this declaration, not an effective call argument. */
    public Optional<Expression> defaultArgument() {
        return defaultArgumentNodes.isEmpty() ? Optional.empty() : Optional.of((Expression) defaultArgumentNodes.getFirst());
    }

    /** Returns the written base type name without resolving it. */
    public String typeName() {
        return typeName;
    }

    /** Actual named base token; absent on historical and fundamental parameter nodes. */
    public Optional<Identifier> typeIdentifier() {
        return typeIdentifierNodes.isEmpty() ? Optional.empty() : Optional.of((Identifier) typeIdentifierNodes.getFirst());
    }

    /** Returns the written type specifiers and pointer operators. */
    public String typeSpelling() {
        return typeSpelling;
    }

    /** Canonical expanded type syntax; historical parameters keep their written spelling. */
    public String normalizedType() {
        return property(Properties.NORMALIZED_TYPE_SPELLING).orElse(typeSpelling);
    }

    public Optional<StorageClass> storageClass() {
        return property(Properties.STORAGE_CLASS).map(StorageClass::valueOf);
    }

    public Optional<String> declSpecifierSpelling() {
        return property(Properties.DECL_SPECIFIER_SPELLING);
    }

    /** Returns the parameter name if one was written. */
    public Optional<String> name() {
        return Optional.ofNullable(name);
    }

    /** Optional recursive syntax, absent from legacy simple parameters. */
    public Optional<ParameterDeclarator> declarator() {
        return declaratorNodes.isEmpty() ? Optional.empty() : Optional.of((ParameterDeclarator) declaratorNodes.getFirst());
    }

    /** Base qualifiers explicitly recorded for the structural form only. */
    public CvQualifiers structuralBaseQualifiers() {
        return CvQualifiers.of(property(Properties.CONST).orElse(false), property(Properties.VOLATILE).orElse(false));
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        return Identifiers.TYPE_IDENTIFIER.equals(tag) ? typeIdentifierNodes
            : Identifiers.PARAMETER_DECLARATOR.equals(tag) ? declaratorNodes
            : Identifiers.DEFAULT_ARGUMENT.equals(tag) ? defaultArgumentNodes : List.of();
    }

    private static final class ParameterType implements Type {

        private static final Set<AbstractType> PARENTS = Set.of(NodeType.INSTANCE);
        private static final Set<Property<?>> KEYS = Set.of(Properties.TYPE_NAME, Properties.TYPE_SPELLING, Properties.NORMALIZED_TYPE_SPELLING, Properties.NAME,
            Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER,
            Properties.STORAGE_CLASS, Properties.DECL_SPECIFIER_SPELLING, Properties.CONST, Properties.VOLATILE,
            Properties.PARENTHESIZED_NAME_PROVED, Properties.ELABORATED_CLASS_KEY);
        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(ParameterDeclarator.TYPE, Identifiers.PARAMETER_DECLARATOR)
            .optional(Identifier.TYPE, Identifiers.TYPE_IDENTIFIER)
            .optional(ExpressionType.INSTANCE, Identifiers.DEFAULT_ARGUMENT).create();

        @Override
        public String name() {
            return Identifiers.PARAMETER;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Set<Property<?>> properties() {
            return KEYS;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Builder builder() {
            return new Builder() {
                private final NameOrder.Builder order = new NameOrder.Builder(true);
                private Fragment fragment;
                private String typeName;
                private String spelling;
                private String normalizedType;
                private StorageClass storage;
                private String declSpecifierSpelling;
                private String name;
                private ParameterDeclarator declarator;
                private Identifier typeIdentifier;
                private Expression defaultArgument;
                private boolean constQualified;
                private boolean volatileQualified;
                private boolean groupedNameProved;
                private String elaboratedClassKey;

                @Override
                public void setFragment(final Fragment value) {
                    fragment = Objects.requireNonNull(value, "fragment");
                }

                @Override
                public <T> boolean setProperty(final Property<T> key, final T value) {
                    if (order.set(key, value)) {
                        return true;
                    }
                    if (Properties.CONST.equals(key) && value instanceof Boolean flag) {
                        constQualified = flag;
                        return true;
                    }
                    if (Properties.VOLATILE.equals(key) && value instanceof Boolean flag) {
                        volatileQualified = flag;
                        return true;
                    }
                    if (Properties.PARENTHESIZED_NAME_PROVED.equals(key) && value instanceof Boolean flag) {
                        groupedNameProved = flag;
                        return true;
                    }
                    if (!(value instanceof String text)) {
                        return false;
                    }
                    if (Properties.TYPE_NAME.equals(key)) {
                        typeName = text;
                    } else if (Properties.TYPE_SPELLING.equals(key)) {
                        spelling = text;
                    } else if (Properties.NORMALIZED_TYPE_SPELLING.equals(key)) {
                        normalizedType = text;
                    } else if (Properties.STORAGE_CLASS.equals(key)) {
                        storage = StorageClass.fromProperty(text);
                        return storage != null;
                    } else if (Properties.DECL_SPECIFIER_SPELLING.equals(key)) {
                        declSpecifierSpelling = text;
                    } else if (Properties.NAME.equals(key)) {
                        name = text;
                    } else if (Properties.ELABORATED_CLASS_KEY.equals(key)) {
                        if (!ElaboratedHeader.validKey(text)) return false;
                        elaboratedClassKey = text;
                    } else {
                        return false;
                    }
                    return true;
                }

                @Override
                public boolean setChildren(final String tag, final List<Node> nodes) {
                    if (Identifiers.TYPE_IDENTIFIER.equals(tag)) {
                        if (nodes.isEmpty()) {
                            typeIdentifier = null;
                            return true;
                        }
                        if (nodes.size() == 1 && nodes.getFirst() instanceof Identifier identifier) {
                            typeIdentifier = identifier;
                            return true;
                        }
                        return false;
                    }
                    if (Identifiers.DEFAULT_ARGUMENT.equals(tag)) {
                        if (nodes.isEmpty()) {
                            defaultArgument = null;
                            return true;
                        }
                        if (nodes.size() == 1 && nodes.getFirst() instanceof Expression expression) {
                            defaultArgument = expression;
                            return true;
                        }
                        return false;
                    }
                    if (!Identifiers.PARAMETER_DECLARATOR.equals(tag)) {
                        return false;
                    }
                    if (nodes.isEmpty()) {
                        declarator = null;
                        return true;
                    }
                    if (nodes.size() != 1 || !(nodes.getFirst() instanceof ParameterDeclarator shape)) {
                        return false;
                    }
                    declarator = shape;
                    return true;
                }

                @Override
                public boolean valid() {
                    return typeName != null && order.valid() && (name != null || order.create().ordinal() == null)
                        && (declarator != null || !constQualified && !volatileQualified)
                        && (typeIdentifier == null || typeName.equals(typeIdentifier.name()))
                        && (!groupedNameProved || order.create().ordinal() != null && groupedName(name, declarator))
                        && (elaboratedClassKey == null || ElaboratedHeader.actualToken(typeIdentifier, order.create(), name != null)
                            && ElaboratedHeader.directParameter(declarator) && !groupedNameProved);
                }

                @Override
                public Node create() {
                    if (!valid()) {
                        throw new IllegalStateException("Parameter requires a written type");
                    }
                    return new Parameter(fragment, typeName, spelling == null ? typeName : spelling, name, order.create(), normalizedType, storage, declSpecifierSpelling,
                        declarator, CvQualifiers.of(constQualified, volatileQualified), typeIdentifier, defaultArgument, groupedNameProved, elaboratedClassKey);
                }
            };
        }
    }
}
