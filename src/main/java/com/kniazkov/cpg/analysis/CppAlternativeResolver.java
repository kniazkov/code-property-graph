/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.algorithms.NodeReplacer;
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.AmbiguousParameter;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.CaseLabel;
import com.kniazkov.cpg.tree.DefaultLabel;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import com.kniazkov.cpg.tree.cpp.Typeid;
import com.kniazkov.cpg.tree.cpp.AmbiguousTypeid;
import com.kniazkov.cpg.tree.cpp.DivergentSizeof;
import com.kniazkov.cpg.tree.cpp.AmbiguousNew;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.concurrent.ExecutorService;

/** Commits supported C++03 name-dependent syntax alternatives before downstream passes run. */
public final class CppAlternativeResolver {

    private final Map<Node, Node> replacements = new IdentityHashMap<>();
    private final boolean protectElaborated;
    private final boolean protectMixed;
    private final boolean protectInline;
    private final Map<AmbiguousStatement, ElaboratedAlternativeClassifier.Category> proved;
    private final Set<AmbiguousStatement> withheld = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<AmbiguousStatement> headerWithheld = Collections.newSetFromMap(new IdentityHashMap<>());

    private final Set<AmbiguousStatement> mixedWithheld = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<AmbiguousStatement> inlineWithheld = Collections.newSetFromMap(new IdentityHashMap<>());

    private CppAlternativeResolver() {
        this(false,false,false,Map.of());
    }

    private CppAlternativeResolver(final boolean protectElaborated, final boolean protectMixed, final boolean protectInline,
                                   final Map<AmbiguousStatement, ElaboratedAlternativeClassifier.Category> proved) {
        this.protectElaborated=protectElaborated;
        this.protectMixed=protectMixed;
        this.protectInline=protectInline;
        this.proved=proved;
    }

    /** Resolves supported local alternatives on a prepared graph without running other passes. */
    public static Graph resolve(final Graph graph) {
        return new CppAlternativeResolver().run(graph);
    }

    /** Affected statement choices receive private exact category proof before commitment. */
    public static Graph resolve(final Graph syntax, final ExecutorService workers) throws InterruptedException {
        return resolve(syntax,workers,List.of());
    }

    /** Actual ordinary macro invocations per translation unit are a veto only for E3. */
    public static Graph resolve(final Graph syntax, final ExecutorService workers,
                                final List<List<Fragment>> macroInvocations) throws InterruptedException {
        final boolean mixed = mixedPotential(syntax);
        final boolean elaborated=ClassOccurrenceReplay.hasPublicPotential(syntax) || mixed;
        final boolean inline=NamedInlineDeclarationPass.hasLocalPotential(syntax);
        if (!elaborated && !inline) return resolve(syntax);
        final var first=new CppAlternativeResolver(elaborated,mixed,inline,Map.of());
        final Graph preliminary=first.run(syntax);
        if(first.withheld.isEmpty()) return preliminary;
        final var categories=ElaboratedAlternativeClassifier.classify(preliminary,first.withheld,first.headerWithheld,first.mixedWithheld,first.inlineWithheld,macroInvocations,workers);
        if(categories.values().stream().allMatch(category->category==ElaboratedAlternativeClassifier.Category.UNKNOWN)) return preliminary;
        // Deliberately run on the syntax snapshot, not the private proof graph.
        // Even an unchanged root would otherwise carry private derived facts.
        return new CppAlternativeResolver(elaborated,mixed,inline,categories).run(preliminary);
    }

    /** Raw alternatives may trigger the private phase, but cannot supply a declaration. */
    private static boolean mixedPotential(final Graph syntax) {
        for (final Node node : syntax.treeNodes()) {
            final List<? extends Node> items = node instanceof TranslationUnit unit
                ? unit.declarations() : node instanceof Block block ? block.statements() : List.of();
            final Set<String> classes = new HashSet<>();
            for (final Node item : items) {
                if (item instanceof CppClass clazz) classes.add(clazz.name());
            }
            if (classes.isEmpty()) continue;
            for (final Node item : items) {
                final Node candidate = item instanceof AmbiguousStatement choice ? choice.declarationAlternative() : item;
                if (candidate instanceof Declaration group && !group.isTypedef()
                    && group.declarators().stream().anyMatch(decl -> classes.contains(decl.name()))
                    || item instanceof Function function && classes.contains(function.name())) return true;
            }
        }
        return false;
    }

    private Graph run(final Graph graph) {
        visitBodies(graph.root());
        return replacements.isEmpty() ? graph : GraphTreeReplacer.replace(graph,replacements).orElseThrow();
    }

    private void visitBodies(final Node node) {
        switch (node) {
            case TranslationUnit unit -> unit(unit);
            case Function function -> body(function, new Scope(null), true);
            case Constructor ctor -> constructor(ctor, new Scope(null));
            case CppClass clazz -> classBodies(clazz, new Scope(null), false);
            case Statement statement -> visit(statement, new Scope(null));
            case Expression expression -> inspect(expression, new Scope(null));
            default -> node.type().children().forEach(role -> node.children(role.tag()).forEach(this::visitBodies));
        }
    }

    private void unit(final TranslationUnit unit) {
        final var global = new Scope(null, unit.declarationSequenceKnown(), false, protectMixed && unit.declarationSequenceKnown());
        // The parser retains the actual preprocessed interleaving, including
        // declarations emitted by an include. Never compare physical offsets
        // or seed from a different translation unit.
        for (final Node occurrence : unit.declarations()) {
            final Scope visible = unit.declarationSequenceKnown() ? global : new Scope(null);
            switch (occurrence) {
                case Declaration declaration -> {
                    deferElaborated(declaration,visible);
                    declaration(declaration,visible);
                    visible.markNonType(declaration);
                }
                case Function function -> {
                    if (protectElaborated && unit.declarationSequenceKnown()) {
                        // A marker only withholds a choice; the private
                        // replay, never this syntax inventory, proves its category.
                        ElaboratedHeaderWitness.marked(function).forEach(mark -> visible.headerElaborated.add(mark.token().name()));
                    }
                    body(function, visible, true, unit.declarationSequenceKnown());
                }
                case CppAnonymousUnion union -> {
                    // Possible injected names prevent guessing an outer meaning;
                    // the members themselves belong to a separate syntax scope.
                    for (final Node member : union.members()) {
                        if (member instanceof Declaration declaration) declare(declaration, visible, NameKind.UNKNOWN);
                    }
                }
                case CppClass clazz -> {
                    visible.declare(clazz.name(), NameKind.TYPE);
                    visible.markClass(clazz);
                    classBodies(clazz, visible, ClassNameIndex.syntaxInjectedName(unit, clazz));
                }
                default -> { }
            }
        }
    }

    private void classBodies(final CppClass clazz, final Scope enclosing, final boolean injected) {
        final var scope = new Scope(enclosing, enclosing.complete, false);
        if (injected) scope.declare(clazz.name(), NameKind.TYPE);
        final Map<String, Integer> memberCounts = new HashMap<>();
        // Existing value lookup supports complete-class member visibility.
        // For a later type alias, that lookup is not yet established: stop
        // rather than guessing an outer meaning before the alias is reached.
        for (final Node member : clazz.members()) {
            switch (member) {
                case Declaration declaration -> {
                    declaration.declarators().forEach(d -> memberCounts.merge(d.name(), 1, Integer::sum));
                    if (declaration.isTypedef()) {
                        declaration.declarators().forEach(d -> scope.pendingTypes.add(d.name()));
                    } else {
                        declare(declaration, scope, NameKind.VALUE);
                    }
                }
                case Function method -> {
                    memberCounts.merge(method.name(), 1, Integer::sum);
                    scope.declare(method.name(), NameKind.VALUE);
                }
                case Constructor ctor -> {
                    memberCounts.merge(ctor.name(), 1, Integer::sum);
                    // The verified class's constructor is not an ordinary
                    // member hiding its injected type-name in this scope.
                    if (!injected || !ctor.name().equals(clazz.name())) scope.declare(ctor.name(), NameKind.UNKNOWN);
                }
                default -> { }
            }
        }
        for (final Node member : clazz.members()) {
            switch (member) {
                case Declaration declaration when declaration.memberElaboratedTypedefKey().isPresent() -> {
                    // The base can be introduced in the actual enclosing scope,
                    // not as a second class member. The alias category remains pending.
                    declaration.typeIdentifier().ifPresent(base->enclosing.deferInline(base.name()));
                    declaration.declarators().forEach(alias->scope.deferInline(alias.name()));
                }
                case Declaration declaration when declaration.isTypedef() -> declaration(declaration, scope);
                case Declaration declaration -> {
                    declaration.namedClassSpecifier().ifPresent(actual->scope.deferInline(actual.name()));
                    // Complete-class value lookup has one exception: an
                    // object's own array suffix precedes its declaration.
                    for (final Declarator item : declaration.declarators()) {
                        final var before = new Scope(scope.parent);
                        before.names.putAll(scope.names);
                        before.pendingTypes.addAll(scope.pendingTypes);
                        before.deferredInlineNames.addAll(scope.deferredInlineNames);
                        if (memberCounts.getOrDefault(item.name(), 0) == 1) {
                            before.names.remove(item.name());
                        } else {
                            before.names.put(item.name(), NameKind.UNKNOWN);
                        }
                        declaratorShape(item, before);
                        item.initializer().ifPresent(value -> inspect(value, scope));
                    }
                }
                case Function method -> body(method, scope, false);
                case Constructor ctor -> constructor(ctor, scope);
                default -> { }
            }
        }
    }

    private void body(final Function function, final Scope enclosing, final boolean declareFunction) {
        body(function, enclosing, declareFunction, false);
    }

    private void body(final Function function, final Scope enclosing, final boolean declareFunction, final boolean directTu) {
        final var scope = new Scope(enclosing, enclosing.complete, directTu, directTu && enclosing.mixedCategory);
        if (function.declarator().isPresent()) {
            final var shape = function.declarator().orElseThrow();
            // The grouping is written before this level's suffixes. Only the
            // name-adjacent parameter clause introduces names into the body.
            shape.group().ifPresent(group -> functionGroup(group, function, scope));
            shape.suffixes().forEach(suffix -> functionModifier(suffix, function, scope));
        } else {
            installParameters(function.parameters(), scope);
        }
        // A namespace-scope function's own name starts after the complete
        // header, not inside a parameter's preceding abstract declarator.
        if (declareFunction) enclosing.declare(function.name(), NameKind.VALUE);
        if (directTu && enclosing.mixedCategory) enclosing.directNonTypes.add(function.name());
        function.bodyOptional().ifPresent(body -> visitBody(body, scope));
    }

    private void functionGroup(final com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator group,
                               final Function function, final Scope scope) {
        final var levels = new java.util.ArrayList<com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator>();
        for (var current = group; current != null; current = current.group().orElse(null)) levels.add(current);
        for (final var level : levels.reversed()) {
            level.suffixes().forEach(suffix -> functionModifier(suffix, function, scope));
        }
    }

    private void functionModifier(final com.kniazkov.cpg.tree.DeclaratorSuffix suffix,
                                  final Function function, final Scope scope) {
        if (function.suffix().orElse(null) == suffix) {
            installParameters(function.parameters(), scope);
        } else {
            inspect(suffix, scope);
        }
    }

    private void constructor(final Constructor ctor, final Scope enclosing) {
        final var scope = parameters(ctor.parameters(), enclosing);
        ctor.initializers().forEach(initializer -> initializer.arguments().forEach(value -> inspect(value, scope)));
        visitBody(ctor.body(), scope);
    }

    private Scope parameters(final List<Parameter> parameters, final Scope enclosing) {
        final var scope = new Scope(enclosing);
        installParameters(parameters, scope);
        return scope;
    }

    private void installParameters(final List<Parameter> parameters, final Scope scope) {
        for (final Parameter parameter : parameters) {
            final Parameter selected;
            if (parameter instanceof AmbiguousParameter choice) {
                final NameKind kind = scope.parameterName(choice.ambiguousName());
                if (kind == NameKind.UNKNOWN) {
                    // It might introduce a name, but neither its declaration
                    // nor its function-shaped type is established.
                    scope.declare(choice.ambiguousName(), NameKind.UNKNOWN);
                    continue;
                }
                selected = kind == NameKind.TYPE ? choice.typeAlternative() : choice.nameAlternative().provedParenthesizedName();
            } else {
                selected = parameter;
            }
            selected.declarator().ifPresent(shape -> inspect(shape, scope));
            selected.name().ifPresent(name -> scope.declare(name, NameKind.VALUE));
            // Classification of syntax within the written expression uses
            // this declaration context, not a future call site. Semantic
            // binding and conversion are separate analysis work (#383).
            selected.defaultArgument().ifPresent(value -> inspect(value, scope));
            if (parameter instanceof AmbiguousParameter choice) replacements.put(choice, rebuilt(selected));
        }
    }

    private void visitBody(final Block body, final Scope scope) {
        // The outermost function body cannot legally redeclare a parameter.
        // They share the category inventory; an inner block still shadows it.
        visitBlockStatements(body, scope);
    }

    private void visitBlockStatements(final Block block, final Scope scope) {
        for (final Statement statement : block.statements()) {
            if (statement instanceof CppClass clazz) {
                // The class occurrence is written in this exact block, not
                // inferred from an unresolved elaborated type specifier.
                scope.declare(clazz.name(), NameKind.TYPE);
                scope.markClass(clazz);
                classBodies(clazz, scope, ClassNameIndex.syntaxInjectedName(block, clazz));
            } else {
                if(statement instanceof Declaration declaration) deferElaborated(declaration,scope);
                if (statement instanceof AmbiguousStatement choice) choose(choice,scope,true);
                else {
                    visit(statement, scope);
                    if (statement instanceof Declaration declaration) {
                        scope.markNonType(declaration);
                        if (protectInline) scope.markLocalInline(declaration);
                    }
                    if (scope.mixedCategory && statement instanceof Function function) scope.directNonTypes.add(function.name());
                }
            }
        }
    }

    private void deferElaborated(final Declaration declaration, final Scope scope) {
        if(protectElaborated && !declaration.isTypedef()
            && declaration.elaboratedClassKey().filter(key->!"enum".equals(key)).isPresent()) {
            declaration.typeIdentifier().ifPresent(name->scope.elaborated.add(name.name()));
        }
    }

    private void declaration(final Declaration declaration, final Scope scope) {
        final boolean inline=declaration.namedClassSpecifier().isPresent();
        if (inline) declaration.namedClassSpecifier().ifPresent(actual->scope.deferInline(actual.name()));
        final NameKind kind = declaration.isTypedef() ? NameKind.TYPE : NameKind.VALUE;
        for (final Declarator item : declaration.declarators()) {
            // Each array bound precedes its complete declarator boundary;
            // the initializer instead sees the newly introduced name.
            declaratorShape(item, scope);
            if (inline && declaration.isTypedef()) scope.deferInline(item.name());
            else scope.declare(item.name(), kind);
            item.initializer().ifPresent(value -> inspect(value, scope));
        }
    }

    private void declaratorShape(final Declarator item, final Scope scope) {
        for (final var role : item.type().children()) {
            if (!Identifiers.INITIALIZER.equals(role.tag())) {
                item.children(role.tag()).forEach(child -> inspect(child, scope));
            }
        }
    }

    private void inspect(final Node node, final Scope scope) {
        if (node instanceof FunctionSuffix suffix) {
            // A recursive prototype has its own category inventory. Earlier
            // parameters can shadow a type in later bounds, but never outside.
            parameters(suffix.parameters(), scope);
            return;
        }
        if (node instanceof AmbiguousNew choice) {
            final NameKind kind = scope.lookup(choice.typePrefix().target().typeName());
            switch (kind) {
                case TYPE -> {
                    // Resolve any nested syntax only within the proved type branch.
                    inspect(choice.typePrefix(), scope);
                    replacements.put(choice, rebuilt(choice.typeAlternative()));
                }
                case VALUE -> {
                    // Placement syntax is recognized but not semantically modeled.
                    // Its actual group metadata survives, not speculative operands.
                    replacements.put(choice, choice.placementAlternative().opaqueError());
                }
                case UNKNOWN -> { }
            }
            return;
        }
        if (node instanceof DivergentSizeof choice) {
            final NameKind kind = scope.lookup(choice.typePrefix().typeId().orElseThrow().typeName());
            switch (kind) {
                case TYPE -> {
                    // Only the valid prefix is committed syntax; the consumed
                    // suffix survives as error data, not executable expressions.
                    inspect(choice.typePrefix(), scope);
                    replacements.put(choice, rebuilt(choice.typeAlternative()));
                }
                case VALUE -> {
                    inspect(choice.expressionAlternative(), scope);
                    replacements.put(choice, rebuilt(choice.expressionAlternative()));
                }
                case UNKNOWN -> { }
            }
            return;
        }
        if (node instanceof AmbiguousTypeid choice) {
            final NameKind kind = scope.lookup(choice.typeAlternative().typeId().orElseThrow().typeName());
            final Typeid selected = switch (kind) {
                case TYPE -> choice.typeAlternative();
                case VALUE -> choice.expressionAlternative();
                case UNKNOWN -> null;
            };
            if (selected != null) {
                inspect(selected, scope);
                replacements.put(choice, rebuilt(selected));
            }
            return;
        }
        if (node instanceof AmbiguousSizeof choice) {
            final NameKind kind = scope.lookup(choice.typeAlternative().typeId().orElseThrow().typeName());
            final Sizeof selected = switch (kind) {
                case TYPE -> choice.typeAlternative();
                case VALUE -> choice.expressionAlternative();
                case UNKNOWN -> null;
            };
            if (selected != null) {
                inspect(selected, scope);
                replacements.put(choice, rebuilt(selected));
            }
            return;
        }
        if (node instanceof AlternativeNode || node instanceof SyntaxError) return;
        node.type().children().forEach(role -> node.children(role.tag()).forEach(child -> inspect(child, scope)));
    }

    private void visit(final Statement statement, final Scope scope) {
        switch (statement) {
            case Block block -> {
                final var local = new Scope(scope);
                // Update visibility only after visiting a statement, in written order.
                visitBlockStatements(block, local);
            }
            case Declaration declaration -> declaration(declaration, scope);
            case Function function -> body(function, scope, true);
            case ExpressionStatement expression -> expression.expression().ifPresent(value -> inspect(value, scope));
            case Return returned -> returned.expression().ifPresent(value -> inspect(value, scope));
            case AmbiguousStatement choice -> choose(choice, scope, false);
            case For loop -> {
                final var local = new Scope(scope);
                loop.initializer().ifPresent(initializer -> visit(initializer, local));
                loop.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                loop.condition().ifPresent(value -> inspect(value, local));
                final Node selected = select(loop.conditionAmbiguity().orElse(null), local);
                loop.step().ifPresent(value -> inspect(value, local));
                visit(loop.body(), new Scope(local));
                if (selected != null) {
                    final var initializer = rebuild(loop.initializer().orElse(null));
                    final var body = rebuild(loop.body());
                    final var range = loop.fragment().orElse(null);
                    final var step = (Expression) rebuilt(loop.step().orElse(null));
                    replacements.put(loop, selected instanceof Declaration declaration
                        ? For.withDeclaration(range, initializer, declaration, step, body)
                        : new For(range, initializer, (Expression) selected, step, body));
                }
            }
            case Switch branch -> {
                final var local = new Scope(scope);
                branch.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                branch.conditionExpression().ifPresent(value -> inspect(value, local));
                final Node selected = select(branch.conditionAmbiguity().orElse(null), local);
                visit(branch.body(), new Scope(local));
                if (selected != null) {
                    final var body = rebuild(branch.body());
                    final var range = branch.fragment().orElse(null);
                    replacements.put(branch, selected instanceof Declaration declaration
                        ? Switch.withDeclaration(range, declaration, body)
                        : new Switch(range, (Expression) selected, body));
                }
            }
            case CaseLabel label -> {
                inspect(label.expression(), scope);
                visit(label.body(), scope);
            }
            case DefaultLabel label -> visit(label.body(), scope);
            case While loop -> {
                final var local = new Scope(scope);
                loop.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                loop.conditionExpression().ifPresent(value -> inspect(value, local));
                final Node selected = select(loop.conditionAmbiguity().orElse(null), local);
                visit(loop.body(), new Scope(local));
                if (selected != null) {
                    final var body = rebuild(loop.body());
                    final var range = loop.fragment().orElse(null);
                    replacements.put(loop, selected instanceof Declaration declaration
                        ? While.withDeclaration(range, declaration, body)
                        : new While(range, (Expression) selected, body));
                }
            }
            case If branch -> {
                final var local = new Scope(scope);
                branch.conditionDeclaration().ifPresent(declaration -> visit(declaration, local));
                branch.conditionExpression().ifPresent(value -> inspect(value, local));
                final Node selected = select(branch.conditionAmbiguity().orElse(null), local);
                visit(branch.thenBranch(), new Scope(local));
                branch.elseBranch().ifPresent(other -> visit(other, new Scope(local)));
                if (selected != null) {
                    final var positive = rebuild(branch.thenBranch());
                    final var negative = rebuild(branch.elseBranch().orElse(null));
                    final var range = branch.fragment().orElse(null);
                    replacements.put(branch, selected instanceof Declaration declaration
                        ? If.withDeclaration(range, declaration, positive, negative)
                        : new If(range, (Expression) selected, positive, negative));
                }
            }
            default -> {
                // No declarations escape other supported statements.
            }
        }
    }

    private Node select(final AmbiguousCondition choice, final Scope scope) {
        if (choice == null) return null;
        final Declaration declaration = choice.declaration();
        return switch (declaration.namedType().map(scope::lookup).orElse(NameKind.UNKNOWN)) {
            case TYPE -> {
                visit(declaration, scope);
                yield rebuilt(declaration);
            }
            case VALUE -> {
                inspect(choice.expression(), scope);
                yield rebuilt(choice.expression());
            }
            case UNKNOWN -> {
                // A possible condition-local name hides an outer category
                // only within the controlled region. It is not a declaration.
                declare(declaration, scope, NameKind.UNKNOWN);
                yield null;
            }
        };
    }

    private Statement rebuild(final Statement statement) {
        // A replacement of the owner skips its old descendants. Assemble all
        // already selected nested alternatives into the new owner first.
        return (Statement) rebuilt(statement);
    }

    private Node rebuilt(final Node node) {
        return node == null ? null : NodeReplacer.replace(node, replacements).orElseThrow();
    }

    private void choose(final AmbiguousStatement choice, final Scope scope, final boolean direct) {
        final Statement declaration = choice.declarationAlternative();
        // Both candidates begin with the same identifier. The actual base name,
        // not a computed callable result, selects the declaration interpretation.
        final String base = declaration instanceof Declaration group ? group.namedType().orElse(null)
            : ((Function) declaration).baseName().orElse("");
        final NameKind category;
        final boolean inlineAffected=base!=null && scope.deferredInlineAffected(base);
        final boolean headerAffected=base!=null && protectElaborated && scope.headerAffected(base);
        final boolean elaboratedAffected=base!=null && protectElaborated && (scope.affected(base) || headerAffected);
        final boolean mixedAffected=base!=null && direct && !elaboratedAffected && scope.mixedAffected(base);
        if(inlineAffected) {
            // Only the separate local-inline marker can request E3 proof.
            // TU/member/D2 and unsupported pending aliases stay unknown.
            if (direct && protectInline && scope.localInlineAffected(base)) {
                withheld.add(choice);
                inlineWithheld.add(choice);
                category=proved.getOrDefault(choice,ElaboratedAlternativeClassifier.Category.UNKNOWN)
                    ==ElaboratedAlternativeClassifier.Category.TYPE ? NameKind.TYPE : NameKind.UNKNOWN;
            } else category=NameKind.UNKNOWN;
        } else if(elaboratedAffected || mixedAffected) {
            withheld.add(choice);
            if(headerAffected) headerWithheld.add(choice);
            if(mixedAffected) mixedWithheld.add(choice);
            category=switch(proved.getOrDefault(choice,ElaboratedAlternativeClassifier.Category.UNKNOWN)) {
                case TYPE -> NameKind.TYPE;
                case VALUE -> NameKind.VALUE;
                case UNKNOWN -> NameKind.UNKNOWN;
            };
        } else category=base==null ? NameKind.UNKNOWN : scope.lookup(base);
        switch (category) {
            case TYPE -> {
                // Classification is final. Type validation is not a reason to retry the expression.
                visit(declaration, scope);
                if (direct && declaration instanceof Declaration group) scope.markNonType(group);
                replacements.put(choice, rebuilt(declaration));
            }
            case VALUE -> {
                visit(choice.expression(), scope);
                replacements.put(choice, rebuilt(choice.expression()));
            }
            case UNKNOWN -> {
                // A possible declaration does not introduce a binding, but it can hide an outer one.
                if (declaration instanceof Declaration group) declare(group, scope, NameKind.UNKNOWN);
                else scope.declare(((Function) declaration).name(), NameKind.UNKNOWN);
            }
        }
    }

    private static void declare(final Declaration declaration, final Scope scope, final NameKind kind) {
        declaration.declarators().forEach(declarator -> scope.declare(declarator.name(), kind));
    }

    private enum NameKind {
        TYPE, VALUE, UNKNOWN
    }

    private static final class Scope {

        private final Scope parent;
        private final boolean complete;
        private final boolean headerCategory;
        private final boolean mixedCategory;
        private final Set<String> explicitClasses = new HashSet<>();
        private final Set<String> directNonTypes = new HashSet<>();
        private final Map<String, NameKind> names = new HashMap<>();
        private final Set<String> pendingTypes = new HashSet<>();
        private final Set<String> deferredInlineNames = new HashSet<>();
        private final Set<String> localInlineNames = new HashSet<>();
        private final Set<String> elaborated = new HashSet<>();
        private final Set<String> headerElaborated = new HashSet<>();

        Scope(final Scope parent) {
            this(parent, parent != null && parent.complete, parent != null && parent.headerCategory,
                parent != null && parent.mixedCategory);
        }

        Scope(final Scope parent, final boolean complete) {
            this(parent, complete, false);
        }

        Scope(final Scope parent, final boolean complete, final boolean headerCategory) {
            this(parent,complete,headerCategory,false);
        }

        Scope(final Scope parent, final boolean complete, final boolean headerCategory, final boolean mixedCategory) {
            this.parent = parent;
            this.complete = complete;
            this.headerCategory = headerCategory;
            this.mixedCategory = mixedCategory;
        }

        void declare(final String name, final NameKind kind) {
            // Repeated names of one known syntactic category prove only the
            // category, never a unique binding or equivalent computed type.
            names.merge(name, kind, (old, next) -> old == next ? old : NameKind.UNKNOWN);
        }

        void deferInline(final String name) {
            deferredInlineNames.add(name);
            localInlineNames.remove(name);
            declare(name,NameKind.UNKNOWN);
        }

        void markLocalInline(final Declaration group) {
            group.namedClassSpecifier().filter(clazz -> group.declarators().stream()
                .noneMatch(d->d.name().equals(clazz.name()))).ifPresent(clazz -> {
                    localInlineNames.add(clazz.name());
                    if (group.isTypedef()) group.declarators().forEach(d->localInlineNames.add(d.name()));
                });
        }

        boolean localInlineAffected(final String name) {
            for (Scope current=this;current!=null;current=current.parent) {
                if(current.deferredInlineNames.contains(name)) return current.localInlineNames.contains(name);
                if(current.names.containsKey(name)) return false;
            }
            return false;
        }

        boolean deferredInlineAffected(final String name) {
            for (Scope current=this;current!=null;current=current.parent) {
                if(current.deferredInlineNames.contains(name)) return true;
                if(current.names.containsKey(name)) return false;
            }
            return false;
        }

        void markClass(final CppClass clazz) {
            if (mixedCategory) explicitClasses.add(clazz.name());
        }

        void markNonType(final Declaration group) {
            if (mixedCategory && !group.isTypedef()) group.declarators().forEach(decl -> directNonTypes.add(decl.name()));
        }

        boolean mixedAffected(final String name) {
            if (!mixedCategory) return false;
            for (Scope current=this;current!=null;current=current.parent) {
                if (current.pendingTypes.contains(name)) return false;
                final NameKind kind=current.names.get(name);
                if (kind!=null) return kind==NameKind.UNKNOWN && current.explicitClasses.contains(name)
                    && current.directNonTypes.contains(name);
            }
            return false;
        }

        boolean affected(final String name) {
            for(Scope current=this;current!=null;current=current.parent) {
                if(current.elaborated.contains(name)) return true;
            }
            return false;
        }

        boolean headerAffected(final String name) {
            if (!headerCategory) return false;
            for(Scope current=this;current!=null;current=current.parent) {
                if(current.headerElaborated.contains(name)) return true;
            }
            return false;
        }

        NameKind lookup(final String name) {
            return lookup(name, NameKind.UNKNOWN);
        }

        NameKind parameterName(final String name) {
            // In an ordered modern unit there is no type-name if the
            // declaration inventory contains no visible entry. Legacy or
            // conflicting inventories cannot establish that negative fact.
            return lookup(name, complete ? NameKind.VALUE : NameKind.UNKNOWN);
        }

        private NameKind lookup(final String name, final NameKind absent) {
            for (Scope current = this; current != null; current = current.parent) {
                if (current.deferredInlineNames.contains(name)) return NameKind.UNKNOWN;
                final NameKind kind = current.names.get(name);
                if (current.pendingTypes.contains(name) && kind != NameKind.TYPE) {
                    return NameKind.UNKNOWN;
                }
                if (kind != null) {
                    return kind;
                }
            }
            return absent;
        }
    }
}
