/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** A named function declaration, with an optional body for a definition. */
public final class Function implements Statement {

    /** The shared syntax type of this node. */
    public static final Type TYPE = new FunctionType();

    private final Fragment fragment;
    private final String name;
    private final String returnTypeName;
    private final Block body;
    private final List<Parameter> parameters;
    private final List<Node> parameterNodes;
    private final List<Node> suffixNodes;
    private final List<Node> declaratorNodes;
    private final List<Node> typeIdentifierNodes;
    private final List<Node> aliasDeclaratorNodes;
    private final FunctionSuffix actualSuffix;
    private final boolean methodConst;
    private final Map<Property<?>, Object> properties;
    private final List<Node> bodyNodes;

    /**
     * Creates a named function definition with a written return type and a body.
     *
     * @param fragment the original source fragment, or {@code null} if absent
     * @param name the declared function name
     * @param returnTypeName the written return type
     * @param body the body block
     */
    public Function(final Fragment fragment, final String name, final String returnTypeName, final Block body) {
        this(fragment, name, returnTypeName, List.of(), false, Objects.requireNonNull(body, "body"));
    }

    /** Creates a named function with ordered parameters and a body only if written. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final List<Parameter> parameters, final boolean methodConst, final Block body) {
        this(fragment, name, returnTypeName, parameters, methodConst, body, NameOrder.ABSENT);
    }

    /** Creates a function with its optional preprocessed name and declaration boundary. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final List<Parameter> parameters, final boolean methodConst, final Block body,
                    final NameOrder order) {
        this(fragment, name, returnTypeName, parameters, methodConst, body, order, null);
    }

    /** Retains a canonical expanded result spelling independently of the written header. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final List<Parameter> parameters, final boolean methodConst, final Block body,
                    final NameOrder order, final String normalizedType) {
        this(fragment, name, returnTypeName, parameters, methodConst, body, order, normalizedType, null, null);
    }

    /** Retains explicitly written storage and the original declaration-specifier sequence. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final List<Parameter> parameters, final boolean methodConst, final Block body,
                    final NameOrder order, final String normalizedType, final StorageClass storage,
                    final String declSpecifierSpelling) {
        this(fragment, name, returnTypeName, parameters, methodConst, body, order, normalizedType, storage,
            declSpecifierSpelling, null, null, null, null, null, null, null);
    }

    /** Creates a function with one actual structural parameter clause. Legacy constructors omit it. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final FunctionSuffix suffix, final boolean methodConst, final Block body,
                    final NameOrder order, final String normalizedType, final StorageClass storage,
                    final String declSpecifierSpelling) {
        this(fragment, name, returnTypeName, List.of(), methodConst, body, order, normalizedType, storage,
            declSpecifierSpelling, Objects.requireNonNull(suffix), null, null, null, null, null, null);
    }

    /** A recursive written header; only a proved simple result has a legacy result spelling. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final ParameterDeclarator declarator, final String baseName, final String baseSpelling, final boolean methodConst,
                    final Block body, final NameOrder order, final String normalizedType, final StorageClass storage,
                    final String declSpecifierSpelling, final Identifier typeIdentifier) {
        this(fragment, name, returnTypeName, declarator, baseName, baseSpelling, methodConst,
            body, order, normalizedType, storage, declSpecifierSpelling, typeIdentifier, null);
    }

    /** Retains proven base qualification even when a macro obscures its written spelling. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final ParameterDeclarator declarator, final String baseName, final String baseSpelling, final boolean methodConst,
                    final Block body, final NameOrder order, final String normalizedType, final StorageClass storage,
                    final String declSpecifierSpelling, final Identifier typeIdentifier, final CvQualifiers baseQualifiers) {
        this(fragment, name, returnTypeName, declarator, baseName, baseSpelling, methodConst, body, order,
            normalizedType, storage, declSpecifierSpelling, typeIdentifier, baseQualifiers, null);
    }

    /** The optional written class-key is syntax metadata, not a declaration claim. */
    public Function(final Fragment fragment, final String name, final String returnTypeName,
                    final ParameterDeclarator declarator, final String baseName, final String baseSpelling, final boolean methodConst,
                    final Block body, final NameOrder order, final String normalizedType, final StorageClass storage,
                    final String declSpecifierSpelling, final Identifier typeIdentifier, final CvQualifiers baseQualifiers,
                    final String elaboratedClassKey) {
        this(fragment, name, returnTypeName, List.of(), methodConst, body, order, normalizedType, storage,
            declSpecifierSpelling, null, Objects.requireNonNull(declarator), Objects.requireNonNull(baseName),
            Objects.requireNonNull(baseSpelling), typeIdentifier, baseQualifiers, null, elaboratedClassKey);
    }

    /**
     * A proved function-type alias declares a function without writing its
     * parameter clause or result spelling. The actual declarator name token
     * and the written alias identifier remain separate source occurrences.
     */
    public static Function aliasDeclaration(final Fragment fragment, final Identifier typeIdentifier,
                                            final String baseSpelling, final Identifier declarator,
                                            final NameOrder order, final StorageClass storage,
                                            final String declSpecifierSpelling) {
        return new Function(fragment, declarator.name(), null, List.of(), false, null, order,
            null, storage, declSpecifierSpelling, null, null, typeIdentifier.name(),
            Objects.requireNonNull(baseSpelling), typeIdentifier, null, declarator);
    }

    private Function(final Fragment fragment, final String name, final String returnTypeName,
                     final List<Parameter> parameters, final boolean methodConst, final Block body,
                     final NameOrder order, final String normalizedType, final StorageClass storage,
                     final String declSpecifierSpelling, final FunctionSuffix suffix,
                     final ParameterDeclarator declarator, final String baseName, final String baseSpelling, final Identifier typeIdentifier,
                     final CvQualifiers baseQualifiers, final Identifier aliasDeclarator) {
        this(fragment, name, returnTypeName, parameters, methodConst, body, order, normalizedType, storage,
            declSpecifierSpelling, suffix, declarator, baseName, baseSpelling, typeIdentifier, baseQualifiers, aliasDeclarator, null);
    }

    private Function(final Fragment fragment, final String name, final String returnTypeName,
                     final List<Parameter> parameters, final boolean methodConst, final Block body,
                     final NameOrder order, final String normalizedType, final StorageClass storage,
                     final String declSpecifierSpelling, final FunctionSuffix suffix,
                     final ParameterDeclarator declarator, final String baseName, final String baseSpelling, final Identifier typeIdentifier,
                     final CvQualifiers baseQualifiers, final Identifier aliasDeclarator, final String elaboratedClassKey) {
        if (elaboratedClassKey != null && (!ElaboratedHeader.validKey(elaboratedClassKey)
            || !ElaboratedHeader.directFunction(declarator, methodConst)
            || !ElaboratedHeader.actualToken(typeIdentifier, order, true) || aliasDeclarator != null)) {
            throw new IllegalArgumentException("Inconsistent elaborated function result syntax");
        }
        this.fragment = fragment;
        this.name = Objects.requireNonNull(name, "name");
        if (aliasDeclarator != null) {
            if (declarator != null || suffix != null || !parameters.isEmpty() || body != null
                || methodConst || returnTypeName != null || normalizedType != null || baseQualifiers != null
                || !validAliasHeader(name, baseName, baseSpelling, typeIdentifier, aliasDeclarator, order)) {
                throw new IllegalArgumentException("Inconsistent written function alias declaration");
            }
        } else if (declarator == null) {
            Objects.requireNonNull(returnTypeName, "returnTypeName");
        } else if (!validHeader(declarator, returnTypeName, normalizedType)) {
            throw new IllegalArgumentException("Inconsistent function declarator or simple result");
        }
        if (typeIdentifier != null && !typeIdentifier.name().equals(baseName)) {
            throw new IllegalArgumentException("The named base token must match its base name");
        }
        this.typeIdentifierNodes = typeIdentifier == null ? List.of() : List.of(typeIdentifier);
        this.aliasDeclaratorNodes = aliasDeclarator == null ? List.of() : List.of(aliasDeclarator);
        this.returnTypeName = returnTypeName;
        // The last base-to-name modifier introduces the callable itself. Earlier
        // function suffixes describe result types, and own independent prototype scopes.
        this.actualSuffix = declarator == null ? suffix
            : (FunctionSuffix) declarator.modifiers().getLast();
        this.parameters = actualSuffix == null ? List.copyOf(parameters) : actualSuffix.parameters();
        this.parameterNodes = actualSuffix == null ? List.copyOf(this.parameters) : List.of();
        this.suffixNodes = suffix == null ? List.of() : List.of(suffix);
        this.declaratorNodes = declarator == null ? List.of() : List.of(declarator);
        this.methodConst = methodConst;
        this.body = body;
        // A trailing method qualifier is not part of the result type.
        final Map<Property<?>, Object> values = new HashMap<>();
        values.put(Properties.NAME, name);
        if (elaboratedClassKey != null) values.put(Properties.ELABORATED_CLASS_KEY, elaboratedClassKey);
        if (returnTypeName != null) {
            values.put(Properties.RETURN_TYPE_NAME, returnTypeName);
        }
        if (baseSpelling != null) {
            values.put(Properties.TYPE_NAME, baseName);
            values.put(Properties.TYPE_SPELLING, baseSpelling);
            if (baseQualifiers != null) {
                // Both flags are explicit: absent flags in historical headers
                // are not proof that a macro-expanded base was unqualified.
                values.put(Properties.BASE_CONST, baseQualifiers.isConst());
                values.put(Properties.BASE_VOLATILE, baseQualifiers.isVolatile());
            }
        }
        if (methodConst) {
            values.put(Properties.METHOD_CONST, true);
        }
        if (normalizedType != null && !normalizedType.equals(returnTypeName)) {
            values.put(Properties.NORMALIZED_TYPE_SPELLING, normalizedType);
        }
        if (storage != null) {
            values.put(Properties.STORAGE_CLASS, storage.name());
        }
        if (declSpecifierSpelling != null) {
            values.put(Properties.DECL_SPECIFIER_SPELLING, declSpecifierSpelling);
        }
        this.properties = order.properties(values, true);
        this.bodyNodes = body == null ? Collections.emptyList() : List.of(body);
    }

    private static boolean validAliasHeader(final String name, final String baseName, final String baseSpelling,
                                            final Identifier typeIdentifier, final Identifier aliasDeclarator,
                                            final NameOrder order) {
        // The declaration owns its single name; the identifier child only
        // exposes its physical token. Both coordinates must agree in JSON.
        if (baseName == null || baseSpelling == null || typeIdentifier == null
            || typeIdentifier == aliasDeclarator || !typeIdentifier.name().equals(baseName)
            || !aliasDeclarator.name().equals(name)
            || !Objects.equals(NameOrder.from(aliasDeclarator).ordinal(), order.ordinal())) return false;
        final Integer typeOrdinal = NameOrder.from(typeIdentifier).ordinal();
        return typeOrdinal == null || order.ordinal() == null || typeOrdinal < order.ordinal();
    }

    private static boolean validHeader(final ParameterDeclarator declarator, final String result,
                                       final String normalized) {
        final var modifiers = declarator.modifiers();
        return !modifiers.isEmpty() && modifiers.getLast() instanceof FunctionSuffix
            && (result == null ? normalized == null
                : modifiers.subList(0, modifiers.size() - 1).stream().allMatch(PointerSpecifier.class::isInstance));
    }

    /** Returns the declared function name. */
    public String name() {
        return name;
    }

    /** Written simple return type, or null for a recursive result or an alias-backed declaration. */
    public String returnTypeName() {
        return returnTypeName;
    }

    /** Expanded simple result spelling, absent for recursive results and alias-backed declarations. */
    public String normalizedReturnType() {
        return property(Properties.NORMALIZED_TYPE_SPELLING).orElse(returnTypeName);
    }

    /** Explicit function storage-class syntax, not inferred linkage. */
    public Optional<StorageClass> storageClass() {
        return property(Properties.STORAGE_CLASS).map(StorageClass::valueOf);
    }

    public Optional<String> declSpecifierSpelling() {
        return property(Properties.DECL_SPECIFIER_SPELLING);
    }

    /** Written parameters in source order, empty for an alias-backed declaration's unwritten clause. */
    public List<Parameter> parameters() {
        return parameters;
    }

    /** Written parameter clause, absent in a historical direct-parameter node. */
    public Optional<FunctionSuffix> suffix() {
        return Optional.ofNullable(actualSuffix);
    }

    /** The single recursive header, absent from legacy JSON. Its name belongs to this Function. */
    public Optional<ParameterDeclarator> declarator() {
        return declaratorNodes.isEmpty() ? Optional.empty() : Optional.of((ParameterDeclarator) declaratorNodes.getFirst());
    }

    /** The actual name token of a declaration made through a function-type alias. */
    public Optional<Identifier> aliasDeclarator() {
        return aliasDeclaratorNodes.isEmpty() ? Optional.empty() : Optional.of((Identifier) aliasDeclaratorNodes.getFirst());
    }

    /** Canonical base identifier or fundamental type name, without interpreting the derived type. */
    public Optional<String> baseName() {
        return property(Properties.TYPE_NAME);
    }

    /** Exact named result base token, absent for fundamental and legacy declarations. */
    public Optional<Identifier> typeIdentifier() {
        return typeIdentifierNodes.isEmpty() ? Optional.empty() : Optional.of((Identifier) typeIdentifierNodes.getFirst());
    }

    /** Written class-key in the actual result specifier; no semantic authority. */
    public Optional<String> elaboratedClassKey() {
        return property(Properties.ELABORATED_CLASS_KEY);
    }

    /** The written declaration type-specifiers, without the recursively written modifiers. */
    public Optional<String> baseSpelling() {
        return property(Properties.TYPE_SPELLING);
    }

    /** Expanded base qualifiers, absent from historical headers without this metadata. */
    public Optional<CvQualifiers> baseQualifiers() {
        return property(Properties.BASE_CONST).flatMap(c ->
            property(Properties.BASE_VOLATILE).map(v -> CvQualifiers.of(c, v)));
    }

    public boolean isVariadic() {
        return suffix().flatMap(FunctionSuffix::ellipsis).isPresent();
    }

    /** Returns whether this header ends in the method const qualifier. */
    public boolean isMethodConst() {
        return methodConst;
    }

    /**
     * Returns the body of a definition. Use {@link #bodyOptional()} if a declaration may be a prototype.
     *
     * @throws IllegalStateException if there is no body
     */
    public Block body() {
        if (body == null) {
            throw new IllegalStateException("Function prototype has no body");
        }
        return body;
    }

    /** Returns the written body, including an empty block if one was written. */
    public Optional<Block> bodyOptional() {
        return Optional.ofNullable(body);
    }

    @Override
    public Map<Property<?>, Object> properties() {
        return properties;
    }

    @Override
    public List<Node> children(final String tag) {
        if (Identifiers.TYPE_IDENTIFIER.equals(tag)) {
            return typeIdentifierNodes;
        }
        if (Identifiers.ALIAS_DECLARATOR.equals(tag)) {
            return aliasDeclaratorNodes;
        }
        if (Identifiers.DECLARATOR.equals(tag)) {
            return declaratorNodes;
        }
        if (Identifiers.FUNCTION_SUFFIX.equals(tag)) {
            return suffixNodes;
        }
        if (Identifiers.PARAMETER.equals(tag)) {
            return parameterNodes;
        }
        return Identifiers.BODY.equals(tag) ? bodyNodes : Collections.emptyList();
    }

    @Override
    public Type type() {
        return TYPE;
    }

    @Override
    public Optional<Fragment> fragment() {
        return Optional.ofNullable(fragment);
    }

    private static final class FunctionType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .list(Parameter.TYPE, Identifiers.PARAMETER).optional(FunctionSuffix.TYPE, Identifiers.FUNCTION_SUFFIX)
            .optional(Identifier.TYPE, Identifiers.TYPE_IDENTIFIER)
            .optional(Identifier.TYPE, Identifiers.ALIAS_DECLARATOR)
            .optional(ParameterDeclarator.TYPE, Identifiers.DECLARATOR)
            .optional(Block.TYPE, Identifiers.BODY).create();
        private static final Set<AbstractType> PARENTS = Set.of(DeclarationOccurrenceType.INSTANCE, StatementType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(
            Properties.NAME, Properties.RETURN_TYPE_NAME, Properties.METHOD_CONST, Properties.NORMALIZED_TYPE_SPELLING,
            Properties.TOKEN_ORDINAL, Properties.DECLARATION_ORDER,
            Properties.STORAGE_CLASS, Properties.DECL_SPECIFIER_SPELLING, Properties.TYPE_NAME, Properties.TYPE_SPELLING,
            Properties.BASE_CONST, Properties.BASE_VOLATILE, Properties.ELABORATED_CLASS_KEY);

        @Override
        public Set<Property<?>> properties() {
            return PROPERTIES;
        }

        @Override
        public String name() {
            return Identifiers.FUNCTION;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new FunctionBuilder();
        }
    }

    /** Builds a {@link Function}. */
    public static final class FunctionBuilder implements Builder {

        private final NameOrder.Builder order = new NameOrder.Builder(true);
        private Fragment fragment;
        private String name;
        private String returnTypeName;
        private String normalizedType;
        private StorageClass storage;
        private String declSpecifierSpelling;
        private Block body;
        private List<Parameter> parameters = Collections.emptyList();
        private FunctionSuffix suffix;
        private ParameterDeclarator declarator;
        private String baseName;
        private String baseSpelling;
        private Identifier typeIdentifier;
        private Identifier aliasDeclarator;
        private String elaboratedClassKey;
        private Boolean baseConst;
        private Boolean baseVolatile;
        private boolean methodConst;

        /** Sets the declared function name. */
        public FunctionBuilder setName(final String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        /** Sets the type as written in the declaration. */
        public FunctionBuilder setReturnTypeName(final String returnTypeName) {
            this.returnTypeName = Objects.requireNonNull(returnTypeName, "returnTypeName");
            return this;
        }

        /** Sets the body, or clears it for a prototype. */
        public FunctionBuilder setBody(final Block body) {
            this.body = body;
            return this;
        }

        /** Sets the ordered written parameters. */
        public FunctionBuilder setParameters(final List<Parameter> parameters) {
            this.parameters = List.copyOf(parameters);
            return this;
        }

        /** Sets the trailing method qualifier independently from the result type. */
        public FunctionBuilder setMethodConst(final boolean methodConst) {
            this.methodConst = methodConst;
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (order.set(key, value)) {
                return true;
            }
            if (Properties.METHOD_CONST.equals(key) && value instanceof Boolean qualifier) {
                setMethodConst(qualifier);
                return true;
            }
            if (Properties.BASE_CONST.equals(key) && value instanceof Boolean flag) {
                baseConst = flag;
                return true;
            }
            if (Properties.BASE_VOLATILE.equals(key) && value instanceof Boolean flag) {
                baseVolatile = flag;
                return true;
            }
            if (!(value instanceof String text)) {
                return false;
            }
            if (Properties.NAME.equals(key)) {
                setName(text);
            } else if (Properties.RETURN_TYPE_NAME.equals(key)) {
                setReturnTypeName(text);
            } else if (Properties.NORMALIZED_TYPE_SPELLING.equals(key)) {
                normalizedType = text;
            } else if (Properties.STORAGE_CLASS.equals(key)) {
                storage = StorageClass.fromProperty(text);
                return storage != null;
            } else if (Properties.TYPE_NAME.equals(key)) {
                baseName = text;
            } else if (Properties.TYPE_SPELLING.equals(key)) {
                baseSpelling = text;
            } else if (Properties.DECL_SPECIFIER_SPELLING.equals(key)) {
                declSpecifierSpelling = text;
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
            if (Identifiers.ALIAS_DECLARATOR.equals(tag)) {
                if (nodes.isEmpty()) {
                    aliasDeclarator = null;
                    return true;
                }
                if (nodes.size() == 1 && nodes.getFirst() instanceof Identifier identifier) {
                    aliasDeclarator = identifier;
                    return true;
                }
                return false;
            }
            if (Identifiers.DECLARATOR.equals(tag)) {
                if (nodes.isEmpty()) {
                    declarator = null;
                    return true;
                }
                if (nodes.size() == 1 && nodes.getFirst() instanceof ParameterDeclarator shape) {
                    declarator = shape;
                    return true;
                }
                return false;
            }
            if (Identifiers.PARAMETER.equals(tag)) {
                final var parsed = new ArrayList<Parameter>(nodes.size());
                for (final Node node : nodes) {
                    if (!(node instanceof Parameter parameter)) {
                        return false;
                    }
                    parsed.add(parameter);
                }
                setParameters(parsed);
                return true;
            }
            if (Identifiers.FUNCTION_SUFFIX.equals(tag)) {
                if (nodes.isEmpty()) {
                    suffix = null;
                    return true;
                }
                if (nodes.size() == 1 && nodes.getFirst() instanceof FunctionSuffix clause) {
                    suffix = clause;
                    return true;
                }
                return false;
            }
            if (!Identifiers.BODY.equals(tag)) {
                return false;
            }
            if (nodes.isEmpty()) {
                setBody(null);
                return true;
            }
            if (nodes.size() != 1 || !(nodes.getFirst() instanceof Block block)) {
                return false;
            }
            setBody(block);
            return true;
        }

        @Override
        public boolean valid() {
            if (name == null || !order.valid() || (baseConst == null) != (baseVolatile == null)) return false;
            if (elaboratedClassKey != null && (!ElaboratedHeader.directFunction(declarator, methodConst)
                || !ElaboratedHeader.actualToken(typeIdentifier, order.create(), true) || aliasDeclarator != null)) return false;
            if (aliasDeclarator != null) {
                return declarator == null && suffix == null && parameters.isEmpty() && body == null && !methodConst
                    && returnTypeName == null && normalizedType == null && baseConst == null
                    && validAliasHeader(name, baseName, baseSpelling, typeIdentifier, aliasDeclarator, order.create());
            }
            return declarator == null
                ? returnTypeName != null && baseName == null && baseSpelling == null && typeIdentifier == null
                    && baseConst == null && (suffix == null || parameters.isEmpty())
                : baseName != null && baseSpelling != null && suffix == null && parameters.isEmpty()
                    && validHeader(declarator, returnTypeName, normalizedType)
                    && (typeIdentifier == null || typeIdentifier.name().equals(baseName));
        }

        @Override
        public Function create() {
            if (!valid()) {
                throw new IllegalStateException("Function requires a name and a consistent written header");
            }
            return new Function(fragment, name, returnTypeName, parameters, methodConst, body, order.create(), normalizedType, storage, declSpecifierSpelling, suffix, declarator, baseName, baseSpelling, typeIdentifier,
                baseConst == null ? null : CvQualifiers.of(baseConst, baseVolatile), aliasDeclarator, elaboratedClassKey);
        }
    }
}
