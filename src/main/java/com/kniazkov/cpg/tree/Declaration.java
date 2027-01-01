/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.tree;

import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppClassSpecifierType;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A declaration statement: a type name and a list of declarators.
 */
public final class Declaration implements Statement {

    /**
     * The type of a declaration statement.
     */
    public static final Type TYPE = new DeclarationType();

    private final Fragment fragment;
    private final String typeName;
    private final String typeSpelling;
    private final boolean constQualified;
    private final boolean volatileQualified;
    private final boolean typedef;
    private final List<Declarator> declarators;
    private final List<Node> childNodes;
    private final List<Node> typeIdentifierNodes;
    private final List<Node> classSpecifierNodes;
    private final Map<Property<?>, Object> properties;

    /**
     * Creates a declaration.
     *
     * @param fragment    the source fragment, or {@code null} if absent
     * @param typeName    the declared type name
     * @param declarators the declarators
     */
    public Declaration(
        final Fragment fragment,
        final String typeName,
        final List<? extends Node> declarators
    ) {
        this(fragment, typeName, typeName, false, declarators);
    }

    /** Creates a declaration keeping the parsed name and physical type spelling separately. */
    public Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                       final boolean constQualified, final List<? extends Node> declarators) {
        this(fragment, typeName, typeSpelling, constQualified, false, declarators);
    }

    /** Creates a written declaration, optionally marked with the typedef specifier. */
    public Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                       final boolean constQualified, final boolean typedef, final List<? extends Node> declarators) {
        this(fragment, typeName, typeSpelling, constQualified, false, typedef, declarators);
    }

    /** Creates a declaration with both written base qualifiers, without computing a qualified type. */
    public Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                       final boolean constQualified, final boolean volatileQualified, final boolean typedef,
                       final List<? extends Node> declarators) {
        this(fragment, typeName, typeSpelling, constQualified, volatileQualified, typedef, declarators, null, null);
    }

    /** Keeps written declaration specifiers separately from the base type and its qualifiers. */
    public Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                       final boolean constQualified, final boolean volatileQualified, final boolean typedef,
                       final List<? extends Node> declarators, final StorageClass storage,
                       final String declSpecifierSpelling) {
        this(fragment, typeName, typeSpelling, constQualified, volatileQualified, typedef, declarators,
            storage, declSpecifierSpelling, null);
    }

    /** A shared named base has one exact identifier occurrence before its independent declarators. */
    public Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                       final boolean constQualified, final boolean volatileQualified, final boolean typedef,
                       final List<? extends Node> declarators, final StorageClass storage,
                       final String declSpecifierSpelling, final Identifier typeIdentifier) {
        this(fragment, typeName, typeSpelling, constQualified, volatileQualified, typedef, declarators,
            storage, declSpecifierSpelling, typeIdentifier, null);
    }

    /** Preserves the written elaborated key separately from the exact name token. */
    public Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                       final boolean constQualified, final boolean volatileQualified, final boolean typedef,
                       final List<? extends Node> declarators, final StorageClass storage,
                       final String declSpecifierSpelling, final Identifier typeIdentifier, final String elaboratedClassKey) {
        this(fragment,Objects.requireNonNull(typeName,"typeName"),typeSpelling,constQualified,volatileQualified,typedef,declarators,storage,
            declSpecifierSpelling,typeIdentifier,elaboratedClassKey,null,null);
    }

    /** Creates a declaration whose single base is an actual written unnamed class-specifier. */
    public static Declaration withClassSpecifier(final Fragment fragment, final CppAnonymousClassSpecifier specifier,
                       final String typeSpelling, final boolean constQualified, final boolean volatileQualified,
                       final boolean typedef, final List<? extends Node> declarators, final StorageClass storage,
                       final String declSpecifierSpelling) {
        return new Declaration(fragment,null,typeSpelling,constQualified,volatileQualified,typedef,declarators,storage,
            declSpecifierSpelling,null,null,Objects.requireNonNull(specifier,"specifier"),null);
    }

    /** Creates a declaration whose base is the actual named inline body, without its own semicolon. */
    public static Declaration withNamedClassSpecifier(final Fragment fragment, final CppClass specifier,
                       final String typeSpelling, final boolean constQualified, final boolean volatileQualified,
                       final boolean typedef, final List<? extends Node> declarators, final StorageClass storage,
                       final String declSpecifierSpelling) {
        return new Declaration(fragment,null,typeSpelling,constQualified,volatileQualified,typedef,declarators,storage,
            declSpecifierSpelling,null,null,Objects.requireNonNull(specifier,"specifier"),null);
    }

    /** A written direct member elaborated typedef, with semantic introduction deferred. */
    public static Declaration withMemberElaboratedTypedef(final Fragment fragment, final String typeName,
                       final String typeSpelling, final boolean constQualified, final boolean volatileQualified,
                       final Declarator alias, final String declSpecifierSpelling, final Identifier typeIdentifier,
                       final String memberKey) {
        return new Declaration(fragment,Objects.requireNonNull(typeName,"typeName"),typeSpelling,constQualified,
            volatileQualified,true,List.of(alias),null,declSpecifierSpelling,typeIdentifier,null,null,memberKey);
    }

    private Declaration(final Fragment fragment, final String typeName, final String typeSpelling,
                        final boolean constQualified, final boolean volatileQualified, final boolean typedef,
                        final List<? extends Node> declarators, final StorageClass storage,
                        final String declSpecifierSpelling, final Identifier typeIdentifier, final String elaboratedClassKey,
                        final Node specifier, final String memberKey) {
        if ((typeName==null)==(specifier==null) || specifier!=null && (typeIdentifier!=null || elaboratedClassKey!=null || memberKey!=null)) {
            throw new IllegalArgumentException("Declaration requires exactly one written base");
        }
        if (elaboratedClassKey != null && (!validElaboratedKey(elaboratedClassKey) || typeIdentifier == null || typedef)) {
            throw new IllegalArgumentException("An elaborated object declaration requires a key and named base");
        }
        if (memberKey!=null && (!validMemberElaboratedKey(memberKey) || !typedef || typeIdentifier==null
            || elaboratedClassKey!=null || !directMemberAlias(declarators))) {
            throw new IllegalArgumentException("A member elaborated typedef requires one direct alias and written class key");
        }
        if (typedef && storage != null) {
            throw new IllegalArgumentException("Typedef has no storage class");
        }
        this.fragment = fragment;
        this.typeName = typeName;
        this.typeSpelling = Objects.requireNonNull(typeSpelling, "typeSpelling");
        if (specifier!=null && (typeSpelling.isBlank() || !validClassSpecifier(specifier))) {
            throw new IllegalArgumentException("Inline class-specifier requires a supported written definition and spelling");
        }
        if (typeIdentifier != null && !typeName.equals(typeIdentifier.name())) {
            throw new IllegalArgumentException("Type identifier does not match the canonical type name");
        }
        this.typeIdentifierNodes = typeIdentifier == null ? List.of() : List.of(typeIdentifier);
        this.classSpecifierNodes = specifier == null ? List.of() : List.of(specifier);
        this.constQualified = constQualified;
        this.volatileQualified = volatileQualified;
        this.typedef = typedef;
        this.childNodes = List.copyOf(declarators);
        if (!validOccurrences(childNodes)
            || elaboratedClassKey != null && !ordinaryElaboratedDeclarators(childNodes)
            || specifier!=null && !ordinaryClassSpecifierDeclarators(childNodes,typedef)) {
            throw new IllegalArgumentException("Invalid init-declarator occurrence");
        }
        this.declarators = childNodes.stream().filter(Declarator.class::isInstance).map(Declarator.class::cast).toList();
        // Older JSON needs neither a duplicate spelling nor an explicit false qualifier.
        final Map<Property<?>, Object> values = new HashMap<>();
        if (typeName!=null) values.put(Properties.TYPE_NAME, typeName);
        if (!Objects.equals(typeName,typeSpelling)) {
            values.put(Properties.TYPE_SPELLING, typeSpelling);
        }
        if (elaboratedClassKey != null) {
            values.put(Properties.ELABORATED_CLASS_KEY, elaboratedClassKey);
        }
        if (memberKey!=null) values.put(Properties.MEMBER_ELABORATED_TYPEDEF_KEY,memberKey);
        if (constQualified) {
            values.put(Properties.CONST, true);
        }
        if (volatileQualified) {
            values.put(Properties.VOLATILE, true);
        }
        if (typedef) {
            values.put(Properties.TYPEDEF, true);
        }
        if (storage != null) {
            values.put(Properties.STORAGE_CLASS, storage.name());
        }
        if (declSpecifierSpelling != null) {
            values.put(Properties.DECL_SPECIFIER_SPELLING, declSpecifierSpelling);
        }
        this.properties = Map.copyOf(values);
    }

    /**
     * Returns the historical named-base spelling, or null for an inline class-specifier.
     * Prefer namedType() when consuming declarations of both forms.
     *
     * @return the declared type name, if one was written
     */
    public String typeName() {
        return typeName;
    }

    /** The old named base, absent for a written inline class-specifier. */
    public Optional<String> namedType() {
        return Optional.ofNullable(typeName);
    }

    /** The historical typed accessor for the actual unnamed inline base. */
    public Optional<CppAnonymousClassSpecifier> classSpecifier() {
        return inlineClassSpecifier().filter(CppAnonymousClassSpecifier.class::isInstance)
            .map(CppAnonymousClassSpecifier.class::cast);
    }

    /** The actual named inline body, not an extra identifier for its class name. */
    public Optional<CppClass> namedClassSpecifier() {
        return inlineClassSpecifier().filter(CppClass.class::isInstance).map(CppClass.class::cast);
    }

    /** Both actual inline alternatives occupy the same single syntax role. */
    public Optional<Node> inlineClassSpecifier() {
        return classSpecifierNodes.isEmpty()?Optional.empty():Optional.of(classSpecifierNodes.getFirst());
    }

    /** Exact named-base syntax; fundamental names and historical nodes have no such child. */
    public Optional<Identifier> typeIdentifier() {
        return typeIdentifierNodes.isEmpty() ? Optional.empty() : Optional.of((Identifier) typeIdentifierNodes.getFirst());
    }

    /** The written key, present only in the supported elaborated object declaration form. */
    public Optional<String> elaboratedClassKey() {
        return property(Properties.ELABORATED_CLASS_KEY);
    }

    /** This syntax marker does not establish a class or typedef type. */
    public Optional<String> memberElaboratedTypedefKey() {
        return property(Properties.MEMBER_ELABORATED_TYPEDEF_KEY);
    }

    private static boolean validMemberElaboratedKey(final String key) {
        return "class".equals(key) || "struct".equals(key) || "union".equals(key);
    }

    private static boolean directMemberAlias(final List<? extends Node> nodes) {
        return nodes.size()==1 && nodes.getFirst() instanceof Declarator alias && alias.group().isEmpty()
            && alias.modifiers().isEmpty() && alias.suffixes().isEmpty() && alias.initializer().isEmpty();
    }

    private static boolean validClassSpecifier(final Node node) {
        return node instanceof CppAnonymousClassSpecifier
            || node instanceof CppClass clazz && clazz.isDefinition()
                && clazz.members().stream().allMatch(CppAnonymousClassSpecifier::supportedMember);
    }

    private static boolean ordinaryClassSpecifierDeclarators(final List<? extends Node> nodes,final boolean typedef) {
        return !nodes.isEmpty() && nodes.stream().allMatch(node->node instanceof Declarator decl
            && (!typedef || decl.initializer().isEmpty())
            && decl.modifiers().stream().noneMatch(FunctionSuffix.class::isInstance));
    }

    private static boolean ordinaryElaboratedDeclarators(final List<? extends Node> nodes) {
        return nodes.stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .allMatch(decl -> decl.group().isEmpty() && decl.modifiers().stream().allMatch(PointerSpecifier.class::isInstance));
    }

    private static boolean validElaboratedKey(final String key) {
        return "class".equals(key) || "struct".equals(key) || "union".equals(key) || "enum".equals(key);
    }

    /** Returns the original base type spelling, including any written qualifier. */
    public String typeSpelling() {
        return typeSpelling;
    }

    /** Returns whether the base type (rather than an individual pointer level) is const-qualified. */
    public boolean isConst() {
        return constQualified;
    }

    public boolean isVolatile() { return volatileQualified; }

    /** Returns whether the declaration used typedef, without resolving the alias. */
    public boolean isTypedef() {
        return typedef;
    }

    /** Returns only the explicitly written storage class, if any. */
    public Optional<StorageClass> storageClass() {
        return property(Properties.STORAGE_CLASS).map(StorageClass::valueOf);
    }

    /** Returns the original declaration-specifier sequence; old typedef syntax used a prefix. */
    public String declSpecifierSpelling() {
        return property(Properties.DECL_SPECIFIER_SPELLING).orElse(typedef ? "typedef " + typeSpelling : typeSpelling);
    }

    /** The full written list, including explicitly recovered invalid slots. */
    public List<Node> initDeclarators() {
        return childNodes;
    }

    /** The declared names, retaining the original instances and order. */

    public List<Declarator> declarators() {
        return declarators;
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
        if (Identifiers.DECLARATOR.equals(tag)) {
            return childNodes;
        }
        if (Identifiers.TYPE_IDENTIFIER.equals(tag)) {
            return typeIdentifierNodes;
        }
        if (Identifiers.CLASS_SPECIFIER.equals(tag)) return classSpecifierNodes;
        return Collections.emptyList();
    }

    private static boolean validOccurrences(final List<? extends Node> items) {
        // Historical syntax constructors allow a shared subtree for tree cloning;
        // attaching such a tree to a graph still requires one structural parent.
        return items.stream().allMatch(item -> item != null
            && item.type().isSubtypeOf(InitDeclaratorOccurrenceType.INSTANCE));
    }

    /**
     * The type descriptor of a declaration statement.
     */
    private static final class DeclarationType implements Type {

        private static final Set<ChildDescriptor> CHILDREN = ChildDescriptor.builder()
            .optional(Identifier.TYPE, Identifiers.TYPE_IDENTIFIER)
            .optional(CppClassSpecifierType.INSTANCE,Identifiers.CLASS_SPECIFIER)
            .list(InitDeclaratorOccurrenceType.INSTANCE, Identifiers.DECLARATOR)
            .create();

        private static final Set<AbstractType> PARENTS = Set.of(StatementType.INSTANCE, DeclarationOccurrenceType.INSTANCE);
        private static final Set<Property<?>> PROPERTIES = Set.of(
            Properties.TYPE_NAME, Properties.TYPE_SPELLING, Properties.CONST, Properties.VOLATILE, Properties.TYPEDEF,
            Properties.STORAGE_CLASS, Properties.DECL_SPECIFIER_SPELLING, Properties.ELABORATED_CLASS_KEY,
            Properties.MEMBER_ELABORATED_TYPEDEF_KEY);

        @Override
        public String name() {
            return Identifiers.DECLARATION;
        }

        @Override
        public Set<ChildDescriptor> children() {
            return CHILDREN;
        }

        @Override
        public Set<Property<?>> properties() {
            return PROPERTIES;
        }

        @Override
        public Set<AbstractType> parents() {
            return PARENTS;
        }

        @Override
        public Builder builder() {
            return new DeclarationBuilder();
        }
    }

    /**
     * Builds a declaration statement.
     */
    public static final class DeclarationBuilder implements Builder {

        private Fragment fragment;
        private String typeName;
        private String typeSpelling;
        private boolean constQualified;
        private boolean volatileQualified;
        private boolean typedef;
        private StorageClass storage;
        private String declSpecifierSpelling;
        private List<Node> declarators;
        private Identifier typeIdentifier;
        private String elaboratedClassKey;
        private String memberKey;
        private Node classSpecifier;

        /**
         * Sets the declared type name.
         *
         * @param typeName the declared type name
         * @return this builder
         */
        public DeclarationBuilder setTypeName(final String typeName) {
            this.typeName = typeName;
            return this;
        }

        /**
         * Sets the declarators.
         *
         * @param declarators the declarators
         * @return this builder
         */
        public DeclarationBuilder setDeclarators(final List<Declarator> declarators) {
            return setInitDeclarators(declarators);
        }

        public DeclarationBuilder setInitDeclarators(final List<? extends Node> items) {
            if (!validOccurrences(items)) {
                throw new IllegalArgumentException("Invalid init-declarator occurrence");
            }
            this.declarators = List.copyOf(items);
            return this;
        }

        @Override
        public void setFragment(final Fragment fragment) {
            this.fragment = Objects.requireNonNull(fragment, "fragment");
        }

        @Override
        public <T> boolean setProperty(final Property<T> key, final T value) {
            if (Properties.TYPE_NAME.equals(key) && value instanceof String name) {
                this.typeName = name;
            } else if (Properties.TYPE_SPELLING.equals(key) && value instanceof String spelling) {
                this.typeSpelling = spelling;
            } else if (Properties.MEMBER_ELABORATED_TYPEDEF_KEY.equals(key) && value instanceof String written) {
                if (!validMemberElaboratedKey(written)) return false;
                memberKey=written;
            } else if (Properties.ELABORATED_CLASS_KEY.equals(key) && value instanceof String written) {
                if (!validElaboratedKey(written)) return false;
                elaboratedClassKey = written;
            } else if (Properties.CONST.equals(key) && value instanceof Boolean qualifier) {
                this.constQualified = qualifier;
            } else if (Properties.VOLATILE.equals(key) && value instanceof Boolean qualifier) {
                this.volatileQualified = qualifier;
            } else if (Properties.TYPEDEF.equals(key) && value instanceof Boolean alias) {
                this.typedef = alias;
            } else if (Properties.STORAGE_CLASS.equals(key) && value instanceof String text) {
                storage = StorageClass.fromProperty(text);
                return storage != null;
            } else if (Properties.DECL_SPECIFIER_SPELLING.equals(key) && value instanceof String spelling) {
                declSpecifierSpelling = spelling;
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
            if (Identifiers.CLASS_SPECIFIER.equals(tag)) {
                if(nodes.isEmpty()) {classSpecifier=null;return true;}
                if(nodes.size()==1 && validClassSpecifier(nodes.getFirst())) {
                    classSpecifier=nodes.getFirst();return true;
                }
                return false;
            }
            if (!Identifiers.DECLARATOR.equals(tag)) {
                return false;
            }
            if (!validOccurrences(nodes)) {
                return false;
            }
            this.declarators = List.copyOf(nodes);
            return true;
        }

        @Override
        public boolean valid() {
            return declarators != null && !(typedef && storage != null)
                && (classSpecifier==null ? typeName!=null && (typeIdentifier==null || typeName.equals(typeIdentifier.name()))
                    && (elaboratedClassKey==null || typeIdentifier!=null && !typedef && ordinaryElaboratedDeclarators(declarators))
                    && (memberKey==null || typeIdentifier!=null && typedef && elaboratedClassKey==null && directMemberAlias(declarators))
                    : typeName==null && typeSpelling!=null && !typeSpelling.isBlank() && typeIdentifier==null && elaboratedClassKey==null && memberKey==null
                        && validClassSpecifier(classSpecifier) && ordinaryClassSpecifierDeclarators(declarators,typedef));
        }

        @Override
        public Node create() {
            if (!valid()) {
                throw new IllegalStateException(
                    "Declaration requires a type name and declarators"
                );
            }
            return new Declaration(fragment, typeName,
                typeSpelling == null ? typeName : typeSpelling, constQualified, volatileQualified, typedef, declarators,
                storage, declSpecifierSpelling, typeIdentifier, elaboratedClassKey,classSpecifier,memberKey);
        }
    }
}
