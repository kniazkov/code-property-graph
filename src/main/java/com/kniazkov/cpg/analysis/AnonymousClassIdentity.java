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
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.ComputedType;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.MetadataSource;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.Properties;
import com.kniazkov.cpg.tree.Scope;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Proves an actual unnamed class identity without entering its spelling into name lookup. */
public final class AnonymousClassIdentity {
    private AnonymousClassIdentity() { }

    static Declaration owner(final Graph graph, final CppAnonymousClassSpecifier specifier) {
        if (!(graph.parent(specifier).orElse(null) instanceof Declaration group)
            || group.classSpecifier().orElse(null)!=specifier || group.typeIdentifier().isPresent()
            || group.namedType().isPresent() || !graph.incoming(specifier,Relation.DECLARES).isEmpty()
            || graph.property(specifier,Properties.NAME).isPresent()
            || graph.property(specifier,Properties.TYPE_NAME).isPresent()
            || graph.property(specifier,Properties.DECLARATION_KIND).isPresent()
            || graph.property(group,Properties.NAME).isPresent()
            || !graph.property(specifier,Properties.CLASS_KEY).equals(specifier.property(Properties.CLASS_KEY))
            || !graph.property(group,Properties.TYPEDEF).equals(group.property(Properties.TYPEDEF))
            || !graph.property(group,Properties.TYPE_SPELLING).equals(group.property(Properties.TYPE_SPELLING))
            || !graph.property(group,Properties.DECL_SPECIFIER_SPELLING).equals(group.property(Properties.DECL_SPECIFIER_SPELLING))
            || !graph.property(group,Properties.CONST).equals(group.property(Properties.CONST))
            || !graph.property(group,Properties.VOLATILE).equals(group.property(Properties.VOLATILE))
            || !graph.property(group,Properties.STORAGE_CLASS).equals(group.property(Properties.STORAGE_CLASS))) return null;
        final Node enclosing=graph.parent(group).orElse(null);
        if (!(enclosing instanceof TranslationUnit unit && unit.declarationSequenceKnown() && unit.declarations().contains(group)
            || enclosing instanceof Block block && block.statements().contains(group)
            || enclosing instanceof CppClass clazz && clazz.isDefinition() && clazz.members().contains(group))) return null;
        final Scope outer=graph.scope(group).orElse(null);
        final Scope inner=graph.scope(specifier).orElse(null);
        if (outer==null || inner==null || outer==inner || ClassNameIndex.scopeSyntax(graph,outer)!=enclosing
            || ClassNameIndex.scopeSyntax(graph,inner)!=specifier || ClassNameIndex.single(graph,inner,Relation.PARENT_SCOPE)!=outer
            || !ClassNameIndex.exactLocalPath(graph,specifier,inner)) return null;
        final Fragment body=specifier.fragment().orElse(null);
        final Fragment whole=group.fragment().orElse(null);
        if (!inside(body,whole) || body.end().offset()>=whole.end().offset()
            || macro(graph,group) || macro(graph,specifier)) return null;
        if (!actualSpecifiers(group,specifier,whole,body)) return null;
        int previous=-1;
        int offset=body.begin().offset();
        int members=0;
        for (final Node member:specifier.members()) {
            final Fragment range=member.fragment().orElse(null);
            if (graph.parent(member).orElse(null)!=specifier || !inside(range,body)
                || range.begin().offset()<offset || macro(graph,member)) return null;
            offset=range.end().offset();
            if (member instanceof AccessLabel) continue;
            if (!(member instanceof Declaration field) || !CppAnonymousClassSpecifier.supportedMember(member)) return null;
            int memberOffset=range.begin().offset();
            for (final Declarator decl:field.declarators()) {
                if (!actualDeclarator(graph,field,decl,inner,previous,memberOffset,DeclarationKind.DEFINITION)) return null;
                previous=decl.property(Properties.DECLARATION_ORDER).orElseThrow();
                memberOffset=decl.fragment().orElseThrow().end().offset();
                members++;
            }
        }
        if (graph.edges(inner).stream().filter(edge->edge.relation()==Relation.DECLARES).count()!=members) return null;
        offset=body.end().offset();
        if (group.initDeclarators().size()!=group.declarators().size() || group.declarators().isEmpty()) return null;
        for (final Declarator decl:group.declarators()) {
            final DeclarationKind kind=group.isTypedef()?DeclarationKind.TYPE_ALIAS
                : group.storageClass().orElse(null)==StorageClass.STATIC && enclosing instanceof CppClass
                    || group.storageClass().orElse(null)==StorageClass.EXTERN && decl.initializer().isEmpty()
                    ? DeclarationKind.DECLARATION_ONLY : DeclarationKind.DEFINITION;
            if (!actualDeclarator(graph,group,decl,outer,previous,offset,kind)) return null;
            previous=decl.property(Properties.DECLARATION_ORDER).orElseThrow();
            offset=decl.fragment().orElseThrow().end().offset();
        }
        return group;
    }

    // Shared exact declarator geometry for actual named and unnamed class specifiers.
    static boolean actualDeclarator(final Graph graph, final Declaration group, final Declarator decl,
                                           final Scope scope, final int previous, final int offset,
                                           final DeclarationKind kind) {
        final Fragment range=decl.fragment().orElse(null);
        final int ordinal=decl.property(Properties.TOKEN_ORDINAL).orElse(-1);
        final int boundary=decl.property(Properties.DECLARATION_ORDER).orElse(-1);
        final int nameEnd=graph.property(decl,Properties.DECLARATION_OFFSET).orElse(-1);
        if (graph.parent(decl).orElse(null)!=group || graph.scope(decl).orElse(null)!=scope
            || !graph.incoming(decl,Relation.DECLARES).equals(Set.of(scope))
            || graph.declarationKind(decl).orElse(null)!=kind || !inside(range,group.fragment().orElse(null))
            || range.begin().offset()<offset || ordinal<0 || ordinal<previous || boundary<=ordinal
            || nameEnd<=range.begin().offset() || nameEnd>range.end().offset()
            || !graph.property(decl,Properties.NAME).equals(decl.property(Properties.NAME))
            || !graph.property(decl,Properties.TOKEN_ORDINAL).equals(decl.property(Properties.TOKEN_ORDINAL))
            || !graph.property(decl,Properties.DECLARATION_ORDER).equals(decl.property(Properties.DECLARATION_ORDER))
            || macro(graph,decl)) return false;
        try {
            return actualShape(graph,decl,range,ordinal,boundary,nameEnd);
        } catch (final IndexOutOfBoundsException invalid) {
            return false;
        }
    }

    /** Verify the stored specifier sequence and its literal source when present. */
    private static boolean actualSpecifiers(final Declaration group, final CppAnonymousClassSpecifier specifier,
                                            final Fragment whole, final Fragment body) {
        final var spelling=tokens(group.declSpecifierSpelling());
        int start=0;
        while (start<spelling.size() && declarationSpecifier(spelling.get(start).kind())) start++;
        if (start+2>=spelling.size() || !spelling.get(start).kind().name().equals(specifier.key().name())
            || spelling.get(start+1).kind()!=Kind.LEFT_BRACE) return false;
        int depth=0, end=start+1;
        for (;end<spelling.size();end++) {
            final Kind kind=spelling.get(end).kind();
            if (kind==Kind.LEFT_BRACE) depth++;
            else if (kind==Kind.RIGHT_BRACE && --depth==0) break;
        }
        if (end==spelling.size()) return false;
        final var outside=new java.util.ArrayList<CppToken>(spelling.subList(0,start));
        outside.addAll(spelling.subList(end+1,spelling.size()));
        if (outside.stream().anyMatch(token->!declarationSpecifier(token.kind()))
            || count(outside,Kind.TYPEDEF)!=(group.isTypedef()?1:0)
            || count(outside,Kind.CONST)!=(group.isConst()?1:0)
            || count(outside,Kind.VOLATILE)!=(group.isVolatile()?1:0)
            || outside.stream().filter(token->storage(token.kind())).count()!=(group.storageClass().isPresent()?1:0)
            || group.storageClass().filter(value->outside.stream().noneMatch(token->token.kind().name().equals(value.name()))).isPresent()) return false;
        // Remove storage/typedef only outside the actual class body.
        final var expectedType=new java.util.ArrayList<CppToken>();
        for (int i=0;i<spelling.size();i++) {
            final Kind kind=spelling.get(i).kind();
            if (i>=start && i<=end || kind!=Kind.TYPEDEF && !storage(kind)) expectedType.add(spelling.get(i));
        }
        if (!sameTokens(expectedType,tokens(group.typeSpelling()))) return false;
        if (body.source() instanceof MetadataSource) return true;
        final Fragment first=group.declarators().getFirst().fragment().orElse(null);
        if (!inside(first,whole)) return false;
        try {
            final var literal=tokens(body.source().text(body));
            final var written=tokens(whole.source().text(new Fragment(whole.source(),whole.begin(),first.begin())));
            return sameTokens(literal,spelling.subList(start,end+1)) && sameTokens(written,spelling);
        } catch (final IndexOutOfBoundsException invalid) {
            return false;
        }
    }

    private static boolean declarationSpecifier(final Kind kind) {
        return kind==Kind.TYPEDEF || kind==Kind.CONST || kind==Kind.VOLATILE || storage(kind);
    }

    private static boolean storage(final Kind kind) {
        return kind==Kind.STATIC || kind==Kind.EXTERN || kind==Kind.AUTO || kind==Kind.REGISTER || kind==Kind.MUTABLE;
    }

    private static long count(final List<CppToken> sequence, final Kind kind) {
        return sequence.stream().filter(token->token.kind()==kind).count();
    }

    private static boolean sameTokens(final List<CppToken> first, final List<CppToken> second) {
        return first.stream().map(token->List.of(token.kind().name(),token.spelling())).toList()
            .equals(second.stream().map(token->List.of(token.kind().name(),token.spelling())).toList());
    }

    private static boolean actualShape(final Graph graph, final Declarator decl, final Fragment range,
                                       final int ordinal, final int boundary, final int nameEnd) {
        int groups=0;
        Node parent=decl;
        Fragment enclosing=range;
        final int nameStartLimit=nameEnd-decl.name().length();
        if (nameStartLimit<range.begin().offset()) return false;
        final Set<Node> levels=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        levels.add(decl);
        for (ParenthesizedDeclarator group=decl.group().orElse(null);group!=null;group=group.group().orElse(null)) {
            final Fragment fragment=group.fragment().orElse(null);
            if (graph.parent(group).orElse(null)!=parent || !inside(fragment,enclosing)
                || macro(graph,group) || fragment.begin().offset()>=nameStartLimit || fragment.end().offset()<=nameEnd) return false;
            if (parent!=decl && (fragment.begin().offset()<=enclosing.begin().offset()
                || fragment.end().offset()>=enclosing.end().offset())) return false;
            if (!(range.source() instanceof MetadataSource)) {
                final var written=tokens(range.source().text(fragment));
                if (written.size()<3 || written.getFirst().kind()!=Kind.LEFT_PAREN
                    || written.getLast().kind()!=Kind.RIGHT_PAREN) return false;
            }
            groups++;parent=group;enclosing=fragment;levels.add(group);
        }
        for (final var modifier:decl.modifiers()) {
            final Fragment fragment=modifier.fragment().orElse(null);
            final Node actualParent=graph.parent(modifier).orElse(null);
            if (!inside(fragment,range) || !levels.contains(actualParent) || !inside(fragment,actualParent.fragment().orElse(null))
                || macro(graph,modifier)
                || !(modifier instanceof PointerSpecifier || modifier instanceof ReferenceSpecifier || modifier instanceof ArraySpecifier)) return false;
            if (modifier instanceof ArraySpecifier ? fragment.begin().offset()<nameEnd
                : fragment.end().offset()>nameStartLimit) return false;
            if (!(range.source() instanceof MetadataSource)) {
                final var written=tokens(range.source().text(fragment));
                if (written.isEmpty() || written.getFirst().kind()!=(modifier instanceof PointerSpecifier?Kind.STAR
                    : modifier instanceof ReferenceSpecifier?Kind.AMPERSAND:Kind.LEFT_BRACKET)) return false;
            }
        }
        // The parser retains the name boundary for grouping without a suffix.
        final boolean suffix=decl.modifiers().stream().anyMatch(ArraySpecifier.class::isInstance);
        if (suffix ? boundary<=ordinal+1 : boundary!=ordinal+1) return false;
        if (decl.initializer().isPresent()) {
            final Fragment initializer=decl.initializer().orElseThrow().fragment().orElse(null);
            if (!inside(initializer,range) || initializer.begin().offset()<=nameEnd
                || initializer.begin().offset()<=enclosing.end().offset() && groups>0
                || decl.modifiers().stream().anyMatch(modifier->modifier.fragment().orElseThrow().end().offset()>=initializer.begin().offset())) return false;
        } else if (!suffix && groups==0 && nameEnd!=range.end().offset()) {
            // A direct name without a suffix/initializer ends the entire
            // declarator, including a possible written pointer prefix.
            return false;
        }
        // Readback preserves all structural fragments/order, not original source bytes.
        if (range.source() instanceof MetadataSource) return true;
        final List<CppToken> written;
        try { written=tokens(range.source().text(range)); }
        catch (final IndexOutOfBoundsException invalid) { return false; }
        int name=0;
        for (;name<written.size() && written.get(name).kind()!=Kind.IDENTIFIER;name++) {
            final Kind kind=written.get(name).kind();
            if (kind!=Kind.STAR && kind!=Kind.AMPERSAND && kind!=Kind.CONST
                && kind!=Kind.VOLATILE && kind!=Kind.LEFT_PAREN) return false;
        }
        if (name==written.size() || !written.get(name).nameSpelling().equals(decl.name())
            || range.begin().offset()+written.get(name).fragment().end().offset()!=nameEnd) return false;
        if (suffix) {
            int end=written.size();
            if (decl.initializer().isPresent()) {
                final Fragment initializer=decl.initializer().orElseThrow().fragment().orElse(null);
                if (!inside(initializer,range)) return false;
                while (end>name && range.begin().offset()+written.get(end-1).fragment().begin().offset()>=initializer.begin().offset()) end--;
                if (end<=name || written.get(end-1).kind()!=Kind.ASSIGN) return false;
                end--;
            }
            // Suffixes use the actual point after the complete direct declarator.
            if (boundary!=ordinal+end-name) return false;
        }
        final var prefix=written.subList(0,name);
        return count(prefix,Kind.LEFT_PAREN)==groups && count(prefix,Kind.STAR)==decl.pointers().size()
            && count(prefix,Kind.AMPERSAND)==decl.operators().stream().filter(ReferenceSpecifier.class::isInstance).count();
    }

    private static boolean inside(final Fragment piece, final Fragment outer) {
        return piece!=null && outer!=null && piece.source()==outer.source()
            && piece.begin().offset()>=outer.begin().offset() && piece.end().offset()<=outer.end().offset()
            && piece.begin().offset()<piece.end().offset();
    }

    private static boolean macro(final Graph graph, final Node node) {
        return graph.edges(node).stream().anyMatch(edge->edge.relation()==Relation.HAS_MACRO_EXPANSION);
    }

    private static List<CppToken> tokens(final String text) {
        return CppLexer.lex(new StringSource(text)).tokens().stream().filter(token->token.kind()!=Kind.EOF).toList();
    }

    static Declarator linkageCandidate(final Graph graph, final Declaration group) {
        if (group==null || !group.isTypedef() || group.isConst() || group.isVolatile()) return null;
        for (final Declarator decl:group.declarators()) {
            if (!decl.modifiers().isEmpty()) continue;
            // Direct aliases of the unqualified class are eligible, not
            // aliases of pointers, arrays, references or cv variants.
            final Scope scope=graph.scope(decl).orElseThrow();
            if (graph.edges(scope).stream().anyMatch(edge->edge.relation()==Relation.DECLARES
                && edge.node()!=decl && edge.node().property(Properties.NAME).filter(decl.name()::equals).isPresent())) return null;
            return decl;
        }
        return null;
    }

    /** A persisted type edge alone is not authority: independently verify the canonical identity. */
    public static Optional<ComputedType> verifiedType(final Graph graph, final CppAnonymousClassSpecifier specifier) {
        return verifiedType(graph,specifier,owner(graph,specifier));
    }

    private static Optional<ComputedType> verifiedType(final Graph graph, final CppAnonymousClassSpecifier specifier,
                                                       final Declaration group) {
        if (group==null || !(ClassNameIndex.single(graph,specifier,Relation.HAS_TYPE) instanceof ComputedType type)
            || type.kind()!=ComputedType.Kind.CLASS || type.qualifiers()!=CvQualifiers.NONE
            || ClassNameIndex.single(graph,type,Relation.TYPE_DECLARATION)!=specifier) return Optional.empty();
        if (graph.incoming(specifier,Relation.TYPE_DECLARATION).stream().anyMatch(node->
            !(node instanceof ComputedType actual) || actual.kind()!=ComputedType.Kind.CLASS
                || ClassNameIndex.single(graph,actual,Relation.TYPE_DECLARATION)!=specifier
                || actual!=type && (actual.qualifiers()==CvQualifiers.NONE
                    || ClassNameIndex.single(graph,actual,Relation.TYPE_UNQUALIFIED)!=type))) return Optional.empty();
        return Optional.of(type);
    }

    /** The linkage-only claim additionally needs the first eligible actual written typedef. */
    public static Optional<Declarator> linkageTypedef(final Graph graph, final CppAnonymousClassSpecifier specifier) {
        final Declaration group=owner(graph,specifier);
        final Declarator candidate=linkageCandidate(graph,group);
        final ComputedType type=verifiedType(graph,specifier,group).orElse(null);
        if (candidate==null || type==null || ClassNameIndex.single(graph,specifier,Relation.LINKAGE_TYPEDEF)!=candidate
            || ClassNameIndex.single(graph,candidate,Relation.HAS_TYPE)!=type) return Optional.empty();
        return Optional.of(candidate);
    }
}
