/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.CallLookupResult;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.tree.AddressOf;
import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.AdditionAssignment;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Assignment;
import com.kniazkov.cpg.tree.BinaryOperator;
import com.kniazkov.cpg.tree.Call;
import com.kniazkov.cpg.tree.CaseLabel;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.ComputedType.Kind;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Diagnostic;
import com.kniazkov.cpg.tree.Diagnostic.Phase;
import com.kniazkov.cpg.tree.Diagnostic.Severity;
import com.kniazkov.cpg.tree.EqualTo;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.GreaterThan;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.ImplicitConversion;
import com.kniazkov.cpg.tree.LessThan;
import com.kniazkov.cpg.tree.LessThanOrEqual;
import com.kniazkov.cpg.tree.LogicalAnd;
import com.kniazkov.cpg.tree.LogicalOr;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Negation;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.PreIncrement;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.AsmDeclaration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Types supported expressions without resolving call targets or changing the syntax tree. */
public final class ExpressionTypePass implements Pass {

    private final TypePool pool;
    private final boolean reportErrors;
    private final boolean resolveCalls;
    private final boolean requireLookup;
    private final PhaseSelection selection;
    private final boolean applyDefaults;

    enum PhaseSelection { ALL, DEFAULTS, ORDINARY }

    /** Creates a pass for a prepared graph with declaration types and name references. */
    public ExpressionTypePass() {
        this(null, true, false);
    }

    ExpressionTypePass(final TypePool pool, final boolean reportErrors, final boolean resolveCalls) {
        this(pool, reportErrors, resolveCalls, false);
    }

    ExpressionTypePass(final TypePool pool, final boolean reportErrors, final boolean resolveCalls,
                       final boolean requireLookup) {
        this(pool, reportErrors, resolveCalls, requireLookup, PhaseSelection.ALL);
    }

    ExpressionTypePass(final TypePool pool, final boolean reportErrors, final boolean resolveCalls,
                       final boolean requireLookup, final PhaseSelection selection) {
        this(pool, reportErrors, resolveCalls, requireLookup, selection, false);
    }

    ExpressionTypePass(final TypePool pool, final boolean reportErrors, final boolean resolveCalls,
                       final boolean requireLookup, final PhaseSelection selection, final boolean applyDefaults) {
        this.selection = selection;
        this.applyDefaults = applyDefaults;
        this.pool = pool;
        this.reportErrors = reportErrors;
        this.resolveCalls = resolveCalls;
        this.requireLookup = requireLookup;
    }

    @Override
    public void run(final Graph graph, final Writer writer) {
        final TypePool types = pool == null ? new TypePool() : pool;
        if (pool == null) {
            types.seedBuiltins(graph);
            types.seedPointers(graph);
        }
        final var run = new Typing(graph, writer, types, reportErrors, resolveCalls, requireLookup, applyDefaults);
        final var stack = new ArrayDeque<Visit>();
        stack.push(new Visit(graph.root(), false, false));
        while (!stack.isEmpty()) {
            final var visit = stack.pop();
            final Node node = visit.node();
            if (visit.childrenReady()) {
                if (node instanceof Expression expression
                    && (selection == PhaseSelection.ALL || visit.inDefault() == (selection == PhaseSelection.DEFAULTS))) {
                    run.add(expression);
                }
                continue;
            }
            // Visit independent child expressions even when the enclosing call cannot be typed.
            stack.push(new Visit(node, true, visit.inDefault()));
            final List<? extends Node> rejected = node instanceof AlternativeNode choice
                ? choice.alternatives() : List.of();
            for (final var role : new ArrayList<>(node.type().children()).reversed()) {
                for (final Node child : node.children(role.tag()).reversed()) {
                    if (rejected.stream().noneMatch(candidate -> candidate == child)) {
                        // Partition at the actual written child, not at the
                        // declaration's scope or the validity of the placement.
                        final boolean inDefault = visit.inDefault() || node instanceof Parameter parameter
                            && parameter.defaultArgument().orElse(null) == child;
                        if (selection != PhaseSelection.ORDINARY || !inDefault) {
                            stack.push(new Visit(child, false, inDefault));
                        }
                    }
                }
            }
        }
    }

    private record Visit(Node node, boolean childrenReady, boolean inDefault) {
    }

    private static final class Typing {

        private final Graph graph;
        private final Writer writer;
        private final TypePool pool;
        private final boolean reportErrors;
        private final ExactCallResolver calls;
        private final EffectiveCallSelection effectiveCalls;
        private final SizeofProof sizeof;
        private NameLookupPass.Lookup namedObjects;
        private final boolean publishCalls;
        private final Map<Expression, ComputedType> resolved = new IdentityHashMap<>();
        // New derived types can be consumed again before the writer publishes TYPE_ELEMENT.
        private final Map<ComputedType, ComputedType> typeElements = new IdentityHashMap<>();

        Typing(final Graph graph, final Writer writer, final TypePool pool, final boolean reportErrors,
               final boolean resolveCalls, final boolean requireLookup, final boolean applyDefaults) {
            this.graph = graph;
            this.sizeof = new SizeofProof(graph);
            this.writer = writer;
            this.pool = pool;
            this.reportErrors = reportErrors;
            this.publishCalls = resolveCalls;
            this.effectiveCalls = resolveCalls && applyDefaults ? new EffectiveCallSelection(graph, writer) : null;
            // An unevaluated call can still have a known result type. A constants-only
            // sizeof request must not manufacture executed call relations.
            this.calls = resolveCalls || DefaultNameContext.hasWrittenNamedCall(graph)
                || graph.treeNodes().stream().anyMatch(Sizeof.class::isInstance)
                ? new ExactCallResolver(graph, requireLookup) : null;
        }

        void add(final Expression expression) {
            final ComputedType type = switch (expression) {
                case IntegerLiteral literal -> integerType(literal);
                case FloatingLiteral literal -> floatingType(literal);
                case BooleanLiteral literal -> builtin(Kind.BOOL, literal);
                case CharacterLiteral literal -> builtin(literal.wide() ? Kind.WCHAR_T
                    : literal.characterCount() == 1 ? Kind.CHAR : Kind.INT, literal);
                case StringLiteral literal -> stringType(literal);
                case Variable variable -> variableType(variable);
                case Grouping group -> resolved.get(group.expression());
                case Dereference dereference -> dereference(dereference);
                case AddressOf address -> addressOf(address);
                case Negation negation -> promoted(resolved.get(negation.operand()), expression);
                case PreIncrement increment -> {
                    final ComputedType operand = resolved.get(increment.operand());
                    if (rejectLiteralWrite(increment, increment.operand(), operand, "PRE_INCREMENT")) {
                        yield null;
                    }
                    yield isInt(operand) && !operand.qualifiers().isConst() && place(increment.operand()) ? operand : null;
                }
                case Subscript subscript -> subscriptType(subscript);
                case BinaryOperator binary -> binaryType(binary);
                case Conditional choice -> conditional(choice);
                case Sizeof size -> sizeofType(size);
                case Call call -> callResult(call);
                default -> null; // Error nodes and unresolved calls do not get guessed types.
            };
            if (type != null) {
                resolved.put(expression, type);
                writer.addEdge(expression, type, Relation.HAS_TYPE);
            }
        }

        private ComputedType integerType(final IntegerLiteral literal) {
            final var selection = IntegerLiteralAnalysis.inspect(graph, literal);
            if (reportErrors && selection.unrepresentable() && literal.fragment().isPresent()
                && committedLiteral(literal)) {
                // A valid written magnitude without an admissible type remains an IntegerLiteral.
                // Report the actual candidate set and target widths, not a narrowed value or a syntax error.
                final String candidates = String.join(", ", selection.candidates().stream()
                    .map(CppIntegralType::name).toList());
                DiagnosticCollector.publish(graph, writer, literal, new Diagnostic(literal.fragment().orElseThrow(),
                    Phase.SEMANTIC, Severity.ERROR, DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL,
                    List.of(literal.spelling(), candidates, Integer.toString(selection.model().intBits()),
                        Integer.toString(selection.model().longBits()))));
            }
            return selection.kind().map(kind -> pool.builtin(kind, selection.model())).orElse(null);
        }

        private ComputedType floatingType(final FloatingLiteral literal) {
            final var selection = FloatingLiteralAnalysis.inspect(graph, literal);
            if (selection.outOfRange()) {
                if (reportErrors && literal.fragment().isPresent() && committedLiteral(literal)) {
                    DiagnosticCollector.publish(graph, writer, literal, new Diagnostic(literal.fragment().orElseThrow(),
                        Phase.SEMANTIC, Severity.ERROR, DiagnosticCodes.UNREPRESENTABLE_FLOATING_LITERAL,
                        List.of(literal.spelling(), selection.kind().name(), selection.format().name(), selection.reason())));
                }
                return null;
            }
            // The suffix still establishes the distinct language type if the numerical format is unknown.
            return builtin(selection.kind(), literal);
        }

        private boolean committedLiteral(final Node literal) {
            for (Node current = literal; current != null; current = graph.parent(current).orElse(null)) {
                // Discarded macro arguments are recovered for lookup, never actual converted tokens
                // of a successful translation. Their preprocessing error is the primary report.
                if (current instanceof SyntaxError) {
                    return false;
                }
                if (current instanceof TranslationUnit) {
                    return true;
                }
            }
            return false; // detached historical/synthetic nodes are not source occurrences
        }

        private ComputedType stringType(final StringLiteral literal) {
            final var codes = literal.executionCodes().orElse(null);
            if (codes == null || !committedLiteral(literal) || graph.parent(literal).orElse(null) instanceof AsmDeclaration) {
                return null; // No guessed target representation for old, unmapped or recovered strings.
            }
            final var model = TypePool.model(graph, literal);
            final var layout = CppIntegralType.WCHAR_T.layout(model).orElseThrow();
            final int rawBits = literal.wide() ? layout.bits() - (layout.signedness() == CppIntegralType.Signedness.SIGNED ? 1 : 0)
                : model.charBits();
            if (codes.stream().anyMatch(code -> code.bitLength() > rawBits)) {
                return null; // Malformed historical evidence must not create a type.
            }
            final Kind kind = literal.wide() ? Kind.WCHAR_T : Kind.CHAR;
            final java.math.BigInteger bound = java.math.BigInteger.valueOf(codes.size());
            final var prior = graph.edges(literal).stream().filter(edge -> edge.relation() == Relation.HAS_TYPE).toList();
            if (!prior.isEmpty()) {
                if (prior.size() != 1 || !(prior.getFirst().node() instanceof ComputedType array)
                    || array.kind() != Kind.ARRAY || !array.arrayBound().filter(bound::equals).isPresent()) {
                    return null;
                }
                final ComputedType element = typeElement(array);
                return element != null && element.kind() == kind && element.qualifiers() == CvQualifiers.CONST ? array : null;
            }
            final var qualified = pool.qualify(pool.builtin(kind, model), CvQualifiers.CONST);
            writer.addEdge(qualified.type(), qualified.unqualified(), Relation.TYPE_UNQUALIFIED);
            final var array = pool.arrayShape(qualified.type(), bound);
            typeElements.put(array.type(), array.element());
            typeElements.put(array.unqualified(), array.unqualifiedElement());
            writer.addEdge(array.type(), array.element(), Relation.TYPE_ELEMENT);
            writer.addEdge(array.type(), array.unqualified(), Relation.TYPE_UNQUALIFIED);
            writer.addEdge(array.unqualified(), array.unqualifiedElement(), Relation.TYPE_ELEMENT);
            return array.type();
        }

        private ComputedType sizeofType(final Sizeof expression) {
            final var proof = sizeof.inspect(expression, resolved::get, this::typeElement);
            if (proof.error() != null && reportErrors) {
                final Node operand = expression.typeId().<Node>map(type -> type)
                    .orElseGet(() -> expression.expression().orElseThrow());
                DiagnosticCollector.publish(graph, writer, expression, new Diagnostic(
                    operand.fragment().orElse(expression.fragment().orElse(null)), Phase.SEMANTIC, Severity.ERROR,
                    DiagnosticCodes.INVALID_SIZEOF, List.of(proof.error())));
            }
            return proof.resultType() == null ? null : builtin(proof.resultType() == CppIntegralType.UNSIGNED_INT
                ? Kind.UNSIGNED_INT : Kind.UNSIGNED_LONG, expression);
        }

        private boolean suppressCallPublication(final Node node) {
            Node child = node;
            for (Node parent = graph.parent(child).orElse(null); parent != null; parent = graph.parent(child).orElse(null)) {
                if (parent instanceof Sizeof || parent instanceof com.kniazkov.cpg.tree.cpp.CppTypeId
                    || parent instanceof com.kniazkov.cpg.tree.cpp.NewExpression
                    || parent instanceof com.kniazkov.cpg.tree.cpp.Typeid
                    || parent instanceof CaseLabel label && label.expression() == child) {
                    // Unevaluated operands and case labels are not runtime call
                    // sites. Allocation/initialization and RTTI are instead
                    // unmodeled runtime contexts; a polymorphic typeid operand
                    // may be evaluated, so no unevaluated claim follows.
                    return true;
                }
                child = parent;
            }
            return false;
        }

        private ComputedType callResult(final Call call) {
            // Bind a written default once at its declaration, without
            // publishing an execution edge. Stored calls never enter ordinary default selection.
            final Parameter owner = DefaultNameContext.writtenOwner(graph, call);
            if (owner != null) {
                if (!(call instanceof NamedCall named) || calls == null
                    || !DefaultNameContext.supportedCall(graph, named, owner)
                    || !DefaultNameContext.cleanExpression(graph, named)) return null;
                final Function target = calls.resolveDefault(named, resolved::get).orElse(null);
                if (target == null) return null;
                final ComputedType result = directResult(target);
                if (result == null) return null;
                final var existing = graph.edges(named).stream().filter(e -> e.relation() == Relation.DEFAULT_CALL_TARGET).toList();
                if (!existing.isEmpty() && (existing.size() != 1 || existing.getFirst().node() != target)) return null;
                writer.addEdge(named, target, Relation.DEFAULT_CALL_TARGET);
                return result;
            }
            if (call instanceof ExpressionCall indirect) {
                // Unlike direct selection, this proof does not require CALLS
                // or a callable declaration: the operand already has a type.
                if (!committedLiteral(call)) return null;
                return indirectResult(indirect, indirect.callee(), resolved.get(indirect.callee()));
            }
            if (call instanceof NamedCall named && graph.edges(named).stream()
                .anyMatch(edge -> edge.relation() == Relation.REFERS_TO)) {
                // A lexical binding is independent of direct function lookup.
                // Malformed imported binding facts must not fall through to
                // direct target selection or become an arbitrary object type.
                if (!committedLiteral(named)) return null;
                final Node object = onlyTarget(named, Relation.REFERS_TO);
                if (object == null) return null;
                if (namedObjects == null) namedObjects = new NameLookupPass.Lookup(graph);
                if (namedObjects.namedObject(named).orElse(null) != object) return null;
                if (graph.hasCallLookupFacts(named)) {
                    final var lookup = graph.callLookup(named).orElse(null);
                    if (lookup == null || lookup.status() != CallLookupResult.Status.HIDDEN
                        || lookup.scope().isEmpty() || !graph.incoming(object, Relation.DECLARES)
                            .contains(lookup.scope().orElseThrow())) return null;
                } else if (publishCalls) {
                    // The public CALLS pipeline requires its independent lookup
                    // product. The HAS_TYPE-only plan need not publish it.
                    return null;
                }
                final Node type = onlyTarget(object, Relation.HAS_TYPE);
                // NamedCall has no separate callee child/range. Anchor a
                // noncallable diagnostic to the entire actual written call.
                return type instanceof ComputedType value ? indirectResult(named, named, value) : null;
            }
            final boolean suppressed = suppressCallPublication(call);
            if (calls == null || !publishCalls && !suppressed) {
                return null;
            }
            // Arguments and receiver have already been visited; the result can feed an enclosing call.
            final var legacy = calls.resolve(call, resolved::get).orElse(null);
            final var target = !suppressed && effectiveCalls != null && call instanceof NamedCall named
                ? effectiveCalls.select(named, legacy, resolved::get, this::directResult) : legacy;
            if (target == null) {
                return null;
            }
            if (!suppressed) {
                writer.addEdge(call, target, Relation.CALLS);
            }
            return directResult(target);
        }

        private ComputedType directResult(final Function target) {
            final Node result = onlyTarget(target, Relation.HAS_TYPE);
            // Newly proved function types must agree with the historical
            // result edge. A damaged imported signature cannot establish
            // a value type; old snapshots without the new relation still work.
            if (graph.edges(target).stream().anyMatch(edge -> edge.relation() == Relation.HAS_FUNCTION_TYPE)
                && graph.functionType(target).isEmpty()) return null;
            // A reference result is a complete structural signature component,
            // not a proved reference expression or binding. Qualified result
            // value rules and function conversions also remain deferred.
            return result instanceof ComputedType type && type.qualifiers() == CvQualifiers.NONE
                && type.kind() != Kind.FUNCTION && type.kind() != Kind.REFERENCE ? type : null;
        }

        private ComputedType indirectResult(final Call call, final Node callee, final ComputedType type) {
            final var proof = new IndirectCallSignature(graph, this::typeElement)
                .inspect(call, callee, type, resolved::get);
            if (reportErrors && proof.error() != null) {
                DiagnosticCollector.publish(graph, writer, call, new Diagnostic(
                    proof.location().fragment().orElse(call.fragment().orElse(null)), Phase.SEMANTIC,
                    Severity.ERROR, proof.error(), proof.parameters()));
            }
            return proof.result();
        }

        private ComputedType variableType(final Variable variable) {
            // Lexical identity is independent of legality in an evaluated default.
            if (graph.property(variable, Properties.INVALID_DEFAULT_NAME).orElse(false)) return null;
            final Node target = onlyTarget(variable, Relation.REFERS_TO);
            if (target instanceof Function function) {
                // A function designator is proved only in its explicit address
                // context. A bare function use must not imply pointer decay.
                return explicitAddressOperand(variable) ? addressableFunction(function) : null;
            }
            if (!(target instanceof Declarator || target instanceof Parameter)) {
                return null;
            }
            // Reference declarations have a structural referent type, not yet a resolved
            // expression or binding. Do not expose a reference as a scalar object value.
            if (!(onlyTarget(target, Relation.HAS_TYPE) instanceof ComputedType type) || type.kind() == Kind.REFERENCE) {
                return null;
            }
            // Preserve the original array type at the actual subscript operand.
            // Other value/decay contexts retain the deferred array contract.
            return type.kind() != Kind.ARRAY || subscriptOperand(variable) ? type : null;
        }

        private boolean explicitAddressOperand(final Variable variable) {
            Node operand = variable;
            Node parent = graph.parent(operand).orElse(null);
            while (parent instanceof Grouping) {
                operand = parent;
                parent = graph.parent(operand).orElse(null);
            }
            return parent instanceof AddressOf address && address.operand() == operand;
        }

        private ComputedType addressableFunction(final Function function) {
            // Both written and alias-backed functions require a complete
            // canonical signature. The unique lexical REFERS_TO edge has
            // already established the designator, not an overload choice.
            final Node owner = graph.parent(function).orElse(null);
            // A non-static member has pointer-to-member semantics, not an
            // ordinary function address. Member and qualified lookup remain
            // separate even if their written signature is known.
            if (!(owner instanceof TranslationUnit || owner instanceof Block)) return null;
            return graph.functionType(function).orElse(null);
        }

        private boolean subscriptOperand(final Expression expression) {
            Node operand = expression;
            Node parent = graph.parent(operand).orElse(null);
            while (parent instanceof Grouping) {
                operand = parent;
                parent = graph.parent(operand).orElse(null);
            }
            return parent instanceof Subscript subscript && (subscript.left() == operand || subscript.right() == operand);
        }

        private ComputedType subscriptType(final Subscript subscript) {
            final ComputedType left = resolved.get(subscript.left());
            final ComputedType right = resolved.get(subscript.right());
            if (left == null || right == null || left.kind() == Kind.CLASS || right.kind() == Kind.CLASS) {
                return null; // Unknown names, dependent types or possible overloaded operator[].
            }
            final boolean leftAddress = addressOperand(left);
            final boolean rightAddress = addressOperand(right);
            if (leftAddress == rightAddress) {
                reportSubscript(subscript, subscript, leftAddress ? "TWO_ADDRESS_OPERANDS" : "NO_ARRAY_OR_POINTER", left, right);
                return null;
            }
            final Expression address = leftAddress ? subscript.left() : subscript.right();
            final Expression index = leftAddress ? subscript.right() : subscript.left();
            final ComputedType addressType = leftAddress ? left : right;
            final ComputedType indexType = leftAddress ? right : left;
            if (!integralIndex(indexType)) {
                reportSubscript(subscript, index, "NON_INTEGRAL_INDEX", left, right);
                return null;
            }
            final ComputedType element = typeElement(addressType);
            if (element == null || element.kind() == Kind.CLASS || element.kind() == Kind.REFERENCE) {
                // Class completeness and dependent element restrictions remain later work.
                return null;
            }
            if (element.kind() == Kind.VOID) {
                reportSubscript(subscript, address, "VOID_ELEMENT", left, right);
                return null;
            }
            if (element.kind() == Kind.ARRAY && element.arrayBound().isEmpty()) {
                reportSubscript(subscript, address, "INCOMPLETE_ELEMENT", left, right);
                return null;
            }
            if (addressType.kind() == Kind.ARRAY) {
                recordArrayDecay(subscript, address, element);
            }
            // Exactly one outer dimension is removed. A row is still an array
            // until a subsequent consumer requires its own pointer conversion.
            return element;
        }

        private void recordArrayDecay(final Subscript site, final Expression source, final ComputedType element) {
            final var conversions = graph.edges(site).stream().filter(edge -> edge.relation() == Relation.HAS_CONVERSION)
                .map(com.kniazkov.cpg.graph.Edge::node).toList();
            if (conversions.stream().anyMatch(existing -> graph.edges(existing).stream()
                .anyMatch(edge -> edge.relation() == Relation.CONVERSION_SOURCE && edge.node() == source))) {
                return; // Reanalysis must not duplicate an existing occurrence conversion.
            }
            final ComputedType pointer = pool.pointer(element, TypePool.model(graph, site));
            final var conversion = new ImplicitConversion(source.fragment().orElse(null));
            writer.addEdge(pointer, element, Relation.TYPE_ELEMENT);
            writer.addEdge(site, conversion, Relation.HAS_CONVERSION);
            writer.addEdge(conversion, source, Relation.CONVERSION_SOURCE);
            writer.addEdge(conversion, pointer, Relation.HAS_TYPE);
        }

        private void reportSubscript(final Subscript site, final Node location, final String reason,
                                     final ComputedType left, final ComputedType right) {
            if (reportErrors) {
                DiagnosticCollector.publish(graph, writer, site, new Diagnostic(location.fragment().orElse(null),
                    Phase.SEMANTIC, Severity.ERROR, DiagnosticCodes.INVALID_SUBSCRIPT, List.of(reason, left.kind().name(), right.kind().name())));
            }
        }

        private static boolean addressOperand(final ComputedType type) {
            return type.kind() == Kind.ARRAY || type.kind() == Kind.POINTER;
        }

        private static boolean integralIndex(final ComputedType type) {
            return switch (type.kind()) {
                case BOOL, CHAR, SIGNED_CHAR, UNSIGNED_CHAR, WCHAR_T, SHORT, UNSIGNED_SHORT, INT, UNSIGNED_INT, LONG, UNSIGNED_LONG -> true;
                default -> false;
            };
        }

        private ComputedType dereference(final Dereference node) {
            final ComputedType operand = resolved.get(node.operand());
            if (operand == null) {
                return null; // An unknown or erroneous child must not generate a second diagnostic.
            }
            final Node element = operand.kind() == Kind.POINTER ? typeElement(operand) : null;
            if (element instanceof ComputedType type && type.kind() != Kind.VOID) {
                return type;
            }
            if (reportErrors && (operand.kind() != Kind.POINTER || element instanceof ComputedType)) {
                // Rechecking an already prepared graph does not append another identical report.
                DiagnosticCollector.publish(graph, writer, node, new Diagnostic(node.fragment().orElse(null), Phase.SEMANTIC,
                    Severity.ERROR, DiagnosticCodes.INVALID_DEREFERENCE, List.of(operand.kind().name())));
            }
            return null;
        }

        private ComputedType typeElement(final ComputedType pointer) {
            final ComputedType created = typeElements.get(pointer);
            return created == null ? AddressCompatibility.related(graph, pointer, Relation.TYPE_ELEMENT) : created;
        }

        private AddressCompatibility.Result addressCompatibility(final ComputedType target, final ComputedType source) {
            return AddressCompatibility.compare(graph, target, source, this::typeElement,
                type -> AddressCompatibility.unqualified(graph, type));
        }

        private ComputedType addressOf(final AddressOf address) {
            final ComputedType operand = resolved.get(address.operand());
            if (operand == null) {
                return null;
            }
            final Expression place = AddressCompatibility.ungroup(address.operand());
            if (definiteTemporary(place)) {
                if (reportErrors && committedLiteral(address)) {
                    DiagnosticCollector.publish(graph, writer, address, new Diagnostic(address.fragment().orElse(null),
                        Phase.SEMANTIC, Severity.ERROR, DiagnosticCodes.INVALID_ADDRESS_OF, List.of(operand.kind().name())));
                }
                return null;
            }
            // Class operator& and expressions with unresolved value category are not proven builtin addresses.
            if (operand.kind() == Kind.CLASS || operand.kind() == Kind.VOID || !addressable(place)
                || operand.kind() == Kind.FUNCTION && !(place instanceof Variable variable
                    && onlyTarget(variable, Relation.REFERS_TO) instanceof Function function
                    && addressableFunction(function) == operand)) {
                return null;
            }
            final ComputedType pointer = pool.pointer(operand, TypePool.model(graph, address));
            typeElements.put(pointer, operand);
            writer.addEdge(pointer, operand, Relation.TYPE_ELEMENT);
            checkAddressInitializer(address, pointer);
            return pointer;
        }

        private boolean addressable(final Expression expression) {
            if (expression instanceof Dereference) {
                return true;
            }
            if (!(expression instanceof Variable variable)) {
                return false;
            }
            final Node target = onlyTarget(variable, Relation.REFERS_TO);
            if (target instanceof Function function) return addressableFunction(function) != null;
            // A typedef name is not an object even if its declaration carries a computed type.
            return target instanceof Parameter || target instanceof Declarator
                && graph.parent(target).orElse(null) instanceof Declaration declaration && !declaration.isTypedef();
        }

        private static boolean definiteTemporary(final Expression expression) {
            return switch (expression) {
                case IntegerLiteral ignored -> true;
                case FloatingLiteral ignored -> true;
                case CharacterLiteral ignored -> true;
                case BooleanLiteral ignored -> true;
                case Negation ignored -> true;
                case Addition ignored -> true;
                case Subtraction ignored -> true;
                case Multiplication ignored -> true;
                case EqualTo ignored -> true;
                case LessThan ignored -> true;
                case LessThanOrEqual ignored -> true;
                case GreaterThan ignored -> true;
                case LogicalAnd ignored -> true;
                case LogicalOr ignored -> true;
                case AddressOf ignored -> true;
                default -> false;
            };
        }

        private void checkAddressInitializer(final AddressOf address, final ComputedType pointer) {
            Node current = address;
            Node parent = graph.parent(current).orElse(null);
            while (parent instanceof Grouping) {
                current = parent;
                parent = graph.parent(parent).orElse(null);
            }
            if (parent instanceof Declarator site && site.initializer().orElse(null) == current
                && onlyTarget(site, Relation.HAS_TYPE) instanceof ComputedType target) {
                final var result = addressCompatibility(target, pointer);
                if (result.rejected()) {
                    reportAddressConversion(site, address, result.name());
                }
            }
        }

        private boolean rejectLiteralWrite(final Expression site, final Expression target, final ComputedType type,
                                           final String operation) {
            if (type == null || !type.qualifiers().isConst()
                || !(AddressCompatibility.ungroup(target) instanceof Subscript subscript)) {
                return false;
            }
            final Expression left = AddressCompatibility.ungroup(subscript.left());
            final Expression right = AddressCompatibility.ungroup(subscript.right());
            final StringLiteral literal = left instanceof StringLiteral text ? text
                : right instanceof StringLiteral text ? text : null;
            if (literal == null) {
                return false; // Not a proven literal origin; general modifiable-place rules are separate.
            }
            final ComputedType array = resolved.get(literal);
            if (array == null || array.kind() != Kind.ARRAY || typeElement(array) != type) {
                return false;
            }
            // The written access is const-qualified, irrespective of the RHS type.
            // This is a type error, not a claim of executed undefined behavior after a cast.
            if (reportErrors && committedLiteral(site)) {
                DiagnosticCollector.publish(graph, writer, site, new Diagnostic(subscript.fragment().orElse(null),
                    Phase.SEMANTIC, Severity.ERROR, DiagnosticCodes.INVALID_STRING_LITERAL_WRITE,
                    List.of(operation, type.kind().name())));
            }
            return true;
        }

        private ComputedType assignmentType(final Assignment assignment, final ComputedType left, final ComputedType right) {
            if (left.kind() != Kind.POINTER || right.kind() != Kind.POINTER || !AddressCompatibility.address(assignment.right())) {
                // Same-kind char assignment needs no promotion or conversion.
                final boolean sameChar = left.kind() == Kind.CHAR && right.kind() == Kind.CHAR;
                return (sameChar || comparable(left, right)) && !left.qualifiers().isConst() && place(assignment.left()) ? left : null;
            }
            if (!place(assignment.left())) {
                return null;
            }
            if (left.qualifiers().isConst()) {
                reportAddressConversion(assignment, AddressCompatibility.ungroup(assignment.right()), "CONST_POINTER");
                return null;
            }
            final var result = addressCompatibility(left, right);
            if (result.rejected()) {
                reportAddressConversion(assignment, AddressCompatibility.ungroup(assignment.right()), result.name());
            }
            return result.compatible() ? left : null;
        }

        private void reportAddressConversion(final Node site, final Expression address, final String reason) {
            if (reportErrors && committedLiteral(address)) {
                DiagnosticCollector.publish(graph, writer, site, new Diagnostic(address.fragment().orElse(null),
                    Phase.SEMANTIC, Severity.ERROR, DiagnosticCodes.INVALID_ADDRESS_CONVERSION, List.of(reason)));
            }
        }

        private ComputedType binaryType(final BinaryOperator binary) {
            final ComputedType left = resolved.get(binary.left());
            final ComputedType right = resolved.get(binary.right());
            if (binary instanceof Assignment && rejectLiteralWrite(binary, binary.left(), left, "ASSIGNMENT")
                || binary instanceof AdditionAssignment && rejectLiteralWrite(binary, binary.left(), left, "ADDITION_ASSIGNMENT")) {
                return null;
            }
            if (left == null || right == null) {
                return null;
            }
            return switch (binary) {
                case Addition ignored -> integerArithmetic(left, right, binary);
                case Subtraction ignored -> integerArithmetic(left, right, binary);
                case Multiplication ignored -> integerArithmetic(left, right, binary);
                case EqualTo ignored -> comparable(left, right) ? builtin(Kind.BOOL, binary) : null;
                case LessThan ignored -> comparable(left, right) ? builtin(Kind.BOOL, binary) : null;
                case LessThanOrEqual ignored -> comparable(left, right) ? builtin(Kind.BOOL, binary) : null;
                case GreaterThan ignored -> comparable(left, right) ? builtin(Kind.BOOL, binary) : null;
                case LogicalAnd ignored -> scalar(left) && scalar(right) ? builtin(Kind.BOOL, binary) : null;
                case LogicalOr ignored -> scalar(left) && scalar(right) ? builtin(Kind.BOOL, binary) : null;
                case AdditionAssignment ignored -> isInt(left) && isInt(right) && !left.qualifiers().isConst() && place(binary.left()) ? left : null;
                case Assignment assignment -> assignmentType(assignment, left, right);
                default -> null;
            };
        }

        private ComputedType conditional(final Conditional choice) {
            final ComputedType yes = resolved.get(choice.whenTrue());
            final ComputedType no = resolved.get(choice.whenFalse());
            if (!scalar(resolved.get(choice.condition())) || yes == null || no == null) {
                return null;
            }
            return yes == no ? yes : arithmetic(yes, no, choice);
        }

        private ComputedType promoted(final ComputedType type, final Expression anchor) {
            return unsigned(type) ? builtin(type.kind(), anchor) : !numeric(type) ? null
                : type.kind() == Kind.DOUBLE ? builtin(Kind.DOUBLE, anchor) : builtin(Kind.INT, anchor);
        }

        private ComputedType integerArithmetic(final ComputedType left, final ComputedType right, final Expression anchor) {
            // The two supported unsigned ranks need no promotion when the operand types match.
            // Mixed ranks and signed/unsigned conversions belong to the later conversion analysis.
            return left == right && unsigned(left) ? builtin(left.kind(), anchor) : arithmetic(left, right, anchor);
        }

        private ComputedType arithmetic(final ComputedType left, final ComputedType right, final Expression anchor) {
            if (!numeric(left) || !numeric(right)) {
                return null;
            }
            return builtin(left.kind() == Kind.DOUBLE || right.kind() == Kind.DOUBLE ? Kind.DOUBLE : Kind.INT, anchor);
        }

        private ComputedType builtin(final Kind kind, final Expression anchor) {
            return pool.builtin(kind, TypePool.model(graph, anchor));
        }

        private Node onlyTarget(final Node node, final Relation relation) {
            final var matches = graph.edges(node).stream().filter(edge -> edge.relation() == relation).toList();
            return matches.size() == 1 ? matches.getFirst().node() : null;
        }
    }

    private static boolean unsigned(final ComputedType type) {
        return type != null && (type.kind() == Kind.UNSIGNED_INT || type.kind() == Kind.UNSIGNED_LONG);
    }

    private static boolean numeric(final ComputedType type) {
        return type != null && (type.kind() == Kind.INT || type.kind() == Kind.BOOL || type.kind() == Kind.DOUBLE);
    }

    private static boolean scalar(final ComputedType type) {
        return numeric(type) || type != null && type.kind() == Kind.POINTER;
    }

    private static boolean comparable(final ComputedType left, final ComputedType right) {
        return numeric(left) && numeric(right) || left == right && left.kind() == Kind.POINTER;
    }

    private static boolean isInt(final ComputedType type) {
        return type != null && type.kind() == Kind.INT;
    }

    private static boolean place(final Expression expression) {
        Expression unwrapped = expression;
        while (unwrapped instanceof Grouping group) {
            unwrapped = group.expression();
        }
        return unwrapped instanceof Variable || unwrapped instanceof Dereference;
    }
}
