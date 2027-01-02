/*
 * Copyright 2027 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.cpp.CppLexer;
import com.kniazkov.cpg.parser.cpp.CppToken;
import com.kniazkov.cpg.tree.AlternativeNode;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Private temporal proof and independent replay; evaluates claims, never publishes or repairs them. */
final class MemberTypedefReplay {
    enum State { ABSENT, FOUND, INVALID, UNKNOWN }
    record Proof(State state, Node anchor) { }
    private record Mark(Node outer, CppClass clazz, Declaration group, Identifier token) { }

    private static final Proof UNKNOWN = new Proof(State.UNKNOWN,null);
    private static final Proof ABSENT = new Proof(State.ABSENT,null);
    private final Graph graph;
    private final List<Mark> marks = new ArrayList<>();
    private final Map<Identifier,Proof> proofs = new IdentityHashMap<>();
    private final Set<Identifier> active = Collections.newSetFromMap(new IdentityHashMap<>());

    MemberTypedefReplay(final Graph graph) {
        this.graph=graph;
        // Discover actual syntax even when an importer omitted its declaration
        // claim. A persisted DECLARES edge must never choose the lexical area.
        for (final Node node:graph.treeNodes()) {
            if (node instanceof Declaration group && group.memberElaboratedTypedefKey().isPresent()
                && group.typeIdentifier().isPresent()
                && graph.parent(group).orElse(null) instanceof CppClass clazz) {
                marks.add(new Mark(graph.parent(clazz).orElse(null),clazz,group,group.typeIdentifier().orElseThrow()));
            }
        }
    }

    Proof prove(final Identifier token) {
        if (proofs.containsKey(token)) return proofs.get(token);
        if (!active.add(token)) return UNKNOWN;
        Proof proof;
        try {
            final var site=MemberTypedefWitness.actual(graph,token);
            proof=site==null?UNKNOWN:inspect(site);
        } catch (final IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException malformed) {
            proof=UNKNOWN;
        } finally {
            active.remove(token);
        }
        proofs.put(token,proof);
        return proof;
    }

    /** A current claim is evidence only after the independent ABSENT verdict. */
    Proof replay(final Identifier token) {
        return ClassOccurrenceReplay.claimed(graph,token) && prove(token).state()==State.ABSENT
            ? new Proof(State.FOUND,token):UNKNOWN;
    }

    boolean accepted(final Identifier token) {
        return replay(token).state()==State.FOUND;
    }

    private Proof inspect(final MemberTypedefWitness.Site site) {
        final Identifier use=site.token();
        if (site.clazz().name().equals(use.name()) || unsupportedMember(site)) return UNKNOWN;
        final var frames=ElaboratedLookup.actualPath(graph,site.outer(),site.clazz());
        if (frames.isEmpty() || frames.getFirst().scope()!=site.outside()
            || frames.stream().anyMatch(frame->!(frame.owner() instanceof TranslationUnit
                || frame.owner() instanceof Block || frame.owner() instanceof Function))) return UNKNOWN;
        // A local class can see an already declared enclosing type. Only after
        // every supported enclosing lexical frame is proved empty is ABSENT safe.
        final var ordinals=new HashSet<Integer>();
        ordinals.add(use.property(Properties.TOKEN_ORDINAL).orElseThrow());
        for (final var frame:frames) {
            final Proof proof=prefix(site,frame,ordinals);
            if (proof.state()!=State.ABSENT) return proof;
        }
        return ABSENT;
    }

    /** Do not silently cross unresolved member-scope type lookup. The written
     * ordinary alias at the active site is not yet visible at its base token. */
    private boolean unsupportedMember(final MemberTypedefWitness.Site site) {
        final String name=site.token().name();
        for (final Node member:site.clazz().members()) {
            if (member==site.group()) continue;
            if (member instanceof SyntaxError || member instanceof AlternativeNode) return true;
            if (member.property(Properties.NAME).filter(name::equals).isPresent()) return true;
            if (member instanceof Declaration group
                && (group.namedClassSpecifier().filter(clazz->clazz.name().equals(name)).isPresent()
                    || group.declarators().stream().anyMatch(alias->alias.name().equals(name)))) return true;
        }
        return false;
    }

    private Proof prefix(final MemberTypedefWitness.Site site, final ElaboratedLookup.Frame frame,
                         final Set<Integer> ordinals) {
        final Identifier use=site.token();
        final String name=use.name();
        final Scope scope=frame.scope();
        final List<? extends Node> syntax=frame.owner() instanceof Function function
            ? function.parameters():ClassNameIndex.sequence(frame.owner());
        if (syntax==null || ClassNameIndex.scopeSyntax(graph,scope)!=frame.owner()
            || !ClassNameIndex.exactLocalPath(graph,use,scope)) return UNKNOWN;
        final int position=frame.owner() instanceof Function function
            ? function.bodyOptional().orElse(null)==frame.child()?syntax.size():-1
            : syntax.indexOf(frame.child());
        if (position<0 || !(frame.owner() instanceof Function) && position!=syntax.lastIndexOf(frame.child())
            || !physicalPrefix(frame,syntax,position,use)) return UNKNOWN;
        final var named=new ArrayList<Node>();
        final var visible=new ArrayList<Node>();
        final Set<Node> unique=Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i=0;i<syntax.size();i++) {
            final Node item=syntax.get(i);
            if (!unique.add(item) || graph.parent(item).orElse(null)!=frame.owner()) return UNKNOWN;
            if (i<position && (item instanceof SyntaxError || item instanceof AlternativeNode
                || item instanceof CppAnonymousUnion || item instanceof CppClass clazz && !ClassNameIndex.valid(graph,clazz))) return UNKNOWN;
            final var declarations=new ArrayList<Node>();
            if (item instanceof Declaration group) {
                if (i<position && group.declarators().size()!=group.initDeclarators().size()) return UNKNOWN;
                final var inline=group.namedClassSpecifier();
                if (inline.isPresent()) {
                    final CppClass clazz=inline.orElseThrow();
                    if (InlineClassWitness.committed(graph,clazz)!=null) declarations.add(clazz);
                    else if (i<position && clazz.name().equals(name)) return UNKNOWN;
                }
                // An earlier ordinary elaborated token or header could also
                // introduce this name. That separate replay is not G2's proof.
                if (i<position && group.elaboratedClassKey().isPresent()
                    && group.typeIdentifier().filter(token->token.name().equals(name)).isPresent()) return UNKNOWN;
                declarations.addAll(group.declarators());
            } else if (item instanceof CppClass || item instanceof Function || item instanceof Parameter) {
                declarations.add(item);
            }
            if (i<=position && item instanceof Function function
                && ElaboratedHeaderWitness.marked(function).stream().anyMatch(mark->mark.token().name().equals(name))) return UNKNOWN;
            for (final Node candidate:declarations) {
                final boolean matching=candidate.property(Properties.NAME).filter(name::equals).isPresent();
                if (!matching && (i>=position || candidate instanceof Parameter && candidate.property(Properties.NAME).isEmpty())) continue;
                if (!modern(candidate) || !ordinals.add(candidate.property(Properties.TOKEN_ORDINAL).orElseThrow())
                    || !graph.incoming(candidate,Relation.DECLARES).equals(Set.of(scope))) return UNKNOWN;
                final var at=DeclarationVisibility.at(graph,candidate,use,false);
                if (at==DeclarationVisibility.UNKNOWN || i<position && at!=DeclarationVisibility.VISIBLE
                    || i>position && at!=DeclarationVisibility.LATER) return UNKNOWN;
                if (!matching) continue;
                named.add(candidate);
                if (candidate instanceof CppClass clazz && !writtenClass(clazz)) return UNKNOWN;
                if (at==DeclarationVisibility.VISIBLE) {
                    final var kind=graph.declarationKind(candidate).orElse(null);
                    if (kind==null || candidate instanceof CppClass clazz && (!ClassNameIndex.valid(graph,clazz) || !writtenClass(clazz))
                        || candidate instanceof Declarator decl && (!(graph.parent(decl).orElse(null) instanceof Declaration group)
                            || group.isTypedef()!=(kind==DeclarationKind.TYPE_ALIAS))
                        || !(candidate instanceof CppClass) && !(candidate instanceof Declarator && kind==DeclarationKind.TYPE_ALIAS)
                            && kind.introducesTypeName()) return UNKNOWN;
                    visible.add(candidate);
                }
            }
        }
        final var indexed=graph.edges(scope).stream().filter(edge->edge.relation()==Relation.DECLARES)
            .map(edge->edge.node()).filter(node->!(node instanceof Identifier))
            .filter(node->node.property(Properties.NAME).filter(name::equals).isPresent()).toList();
        if (indexed.size()!=named.size() || !indexed.containsAll(named)) return UNKNOWN;
        final var classes=visible.stream().filter(CppClass.class::isInstance).map(CppClass.class::cast).toList();
        final var aliases=visible.stream().filter(node->graph.declarationKind(node).orElse(null)==DeclarationKind.TYPE_ALIAS).toList();

        // Reconcile existing Identifier claims against actual marked member
        // sites. A foreign or omitted earlier claim cannot manufacture ABSENT.
        for (int i=0;i<Math.min(position+1,syntax.size());i++) {
            if (syntax.get(i) instanceof CppClass clazz) {
                for (final Node member:clazz.members()) {
                    if (member instanceof Declaration group && group.memberElaboratedTypedefKey().isPresent()
                        && group.typeIdentifier().isEmpty()) return UNKNOWN;
                }
            }
        }
        final var introductions=new ArrayList<MemberTypedefWitness.Site>();
        final Set<Identifier> actualClaims=Collections.newSetFromMap(new IdentityHashMap<>());
        for (final Mark mark:marks) {
            if (mark.outer()!=frame.owner() || !mark.token().name().equals(name)) continue;
            final int index=syntax.indexOf(mark.clazz());
            final int member=mark.clazz().members().indexOf(mark.group());
            if (index<0 || member<0 || syntax.lastIndexOf(mark.clazz())!=index
                || mark.clazz().members().lastIndexOf(mark.group())!=member) return UNKNOWN;
            actualClaims.add(mark.token());
            if (mark.token()==use) continue;
            final boolean prior=index<position || index==position && mark.clazz()==site.clazz() && member<site.memberIndex();
            final boolean later=index>position || index==position && mark.clazz()==site.clazz() && member>site.memberIndex();
            final var witness=MemberTypedefWitness.actual(graph,mark.token());
            if (witness==null || !prior && !later
                || prior && witness.boundary()>use.property(Properties.TOKEN_ORDINAL).orElseThrow()
                || later && witness.boundary()<=use.property(Properties.TOKEN_ORDINAL).orElseThrow()) return UNKNOWN;
            if (!prior) continue;
            final Proof earlier=prove(mark.token());
            if (accepted(mark.token())) introductions.add(witness);
            else if (earlier.state()==State.ABSENT || earlier.state()==State.UNKNOWN
                || ClassOccurrenceReplay.claimed(graph,mark.token())) return UNKNOWN;
        }
        for (final Node claim:graph.incoming(use,Relation.DECLARES)) {
            if (claim==scope && !actualClaims.contains(use)) return UNKNOWN;
        }
        for (final Identifier claim:graph.identifierDeclarationClaims()) {
            if (claim.name().equals(name) && graph.incoming(claim,Relation.DECLARES).contains(scope)
                && !actualClaims.contains(claim)) return UNKNOWN;
        }

        if (!aliases.isEmpty()) return aliases.size()==1 && classes.isEmpty() && introductions.isEmpty()
            ? new Proof(State.INVALID,aliases.getFirst()):UNKNOWN;
        if (introductions.size()>1) return UNKNOWN;
        if (classes.isEmpty() && introductions.isEmpty()) return ABSENT;
        final var ordered=ClassNameIndex.ordered(graph,classes);
        if (!classes.isEmpty() && ordered.isEmpty() || classes.stream().filter(CppClass::isDefinition).count()>1) return UNKNOWN;
        Node anchor;
        String key;
        if (introductions.isEmpty()) {
            anchor=ordered.getFirst();key=ordered.getFirst().key().spelling();
        } else {
            final var introduction=introductions.getFirst();
            anchor=introduction.token();key=introduction.key();
            if (ordered.stream().anyMatch(clazz->clazz.property(Properties.TOKEN_ORDINAL).orElse(-1)<introduction.boundary())) return UNKNOWN;
        }
        final String firstKey=key;
        if (classes.stream().anyMatch(clazz->!compatible(firstKey,clazz.key().spelling()))) return UNKNOWN;
        return new Proof(compatible(key,site.key())?State.FOUND:State.INVALID,anchor);
    }

    /** The ordered sibling list and raw source geometry are independent of
     * the logical token ordinal; a foreign or overlapping range is unproved. */
    private static boolean physicalPrefix(final ElaboratedLookup.Frame frame, final List<? extends Node> syntax,
                                          final int position, final Identifier use) {
        final Fragment outer=frame.owner().fragment().orElse(null), written=use.fragment().orElse(null);
        if (!contains(outer,written)) return false;
        int end=outer.begin().offset();
        for (int i=0;i<syntax.size();i++) {
            final Fragment range=syntax.get(i).fragment().orElse(null);
            if (!contains(outer,range) || range.begin().offset()<end
                || i<position && range.end().offset()>written.begin().offset()
                || i>position && range.begin().offset()<written.end().offset()
                || i==position && !contains(range,written)) return false;
            end=range.end().offset();
        }
        return true;
    }

    private static boolean contains(final Fragment outer, final Fragment inner) {
        if (outer==null || inner==null || outer.source()!=inner.source()
            || outer.begin().offset()>inner.begin().offset() || outer.end().offset()<inner.end().offset()) return false;
        if (inner.source() instanceof StringSource source) {
            return source.positionAt(inner.begin().offset()).equals(inner.begin())
                && source.positionAt(inner.end().offset()).equals(inner.end());
        }
        return inner.source() instanceof MetadataSource && (inner.end().line()>inner.begin().line()
            || inner.end().line()==inner.begin().line()
                && inner.end().column()-inner.begin().column()==inner.end().offset()-inner.begin().offset());
    }

    private boolean writtenClass(final CppClass clazz) {
        if (PendingInlineClassNames.isInline(graph,clazz)) return InlineClassWitness.committed(graph,clazz)!=null;
        final Fragment range=clazz.fragment().orElse(null);
        final int end=graph.property(clazz,Properties.DECLARATION_OFFSET).orElse(-1);
        if (!contains(range,range) || end<=range.begin().offset()+clazz.name().length()
            || end>range.end().offset() || clazz.property(Properties.DECLARATION_ORDER).orElse(-1)
                !=clazz.property(Properties.TOKEN_ORDINAL).orElse(-2)+1
            || !graph.property(clazz,Properties.CLASS_KEY).equals(clazz.property(Properties.CLASS_KEY))) return false;
        if (range.source() instanceof MetadataSource) return true;
        if (!(range.source() instanceof StringSource source)) return false;
        final var lex=CppLexer.lex(new StringSource(source.text(range)));
        final var tokens=lex.tokens();
        return lex.diagnostics().isEmpty() && tokens.size()>2
            && tokens.getFirst().kind().name().equals(clazz.key().name())
            && tokens.get(1).kind()==CppToken.Kind.IDENTIFIER && tokens.get(1).nameSpelling().equals(clazz.name())
            && range.begin().offset()+tokens.get(1).fragment().end().offset()==end;
    }

    private boolean modern(final Node node) {
        final int ordinal=node.property(Properties.TOKEN_ORDINAL).orElse(-1);
        return ordinal>=0 && ordinal<Integer.MAX_VALUE && node.property(Properties.DECLARATION_ORDER).orElse(-1)>ordinal
            && graph.property(node,Properties.TOKEN_ORDINAL).equals(node.property(Properties.TOKEN_ORDINAL))
            && graph.property(node,Properties.DECLARATION_ORDER).equals(node.property(Properties.DECLARATION_ORDER));
    }

    private static boolean compatible(final String first, final String second) {
        return "union".equals(first)=="union".equals(second);
    }
}
