/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.parser.PrecedenceParser;
import com.kniazkov.cpg.parser.TokenCursor;
import com.kniazkov.cpg.parser.cpp.CppToken.Kind;
import com.kniazkov.cpg.tree.ArraySpecifier;
import com.kniazkov.cpg.tree.AmbiguousCondition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.CharacterLiteral;
import com.kniazkov.cpg.tree.BooleanLiteral;
import com.kniazkov.cpg.tree.Constructor;
import com.kniazkov.cpg.tree.Continue;
import com.kniazkov.cpg.tree.CvQualifiers;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Declarator;
import com.kniazkov.cpg.tree.DeclaratorOperator;
import com.kniazkov.cpg.tree.DeclaratorSuffix;
import com.kniazkov.cpg.tree.ErrorExpression;
import com.kniazkov.cpg.tree.ElaboratedHeader;
import com.kniazkov.cpg.tree.SyntaxError;
import com.kniazkov.cpg.tree.ErrorDeclaration;
import com.kniazkov.cpg.tree.RejectedAliasHeader;
import com.kniazkov.cpg.tree.ErrorDeclarator;
import com.kniazkov.cpg.tree.ErrorLocation;
import com.kniazkov.cpg.tree.ErrorStatement;
import com.kniazkov.cpg.tree.Expression;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.ExpressionStatement;
import com.kniazkov.cpg.tree.For;
import com.kniazkov.cpg.tree.While;
import com.kniazkov.cpg.tree.Switch;
import com.kniazkov.cpg.tree.CaseLabel;
import com.kniazkov.cpg.tree.DefaultLabel;
import com.kniazkov.cpg.tree.FloatingLiteral;
import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.FunctionSuffix;
import com.kniazkov.cpg.tree.VoidParameterClause;
import com.kniazkov.cpg.tree.Ellipsis;
import com.kniazkov.cpg.tree.Grouping;
import com.kniazkov.cpg.tree.Identifier;
import com.kniazkov.cpg.tree.If;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.StringLiteral;
import com.kniazkov.cpg.tree.StringLiteralPart;
import com.kniazkov.cpg.tree.StringPartCodes;
import com.kniazkov.cpg.tree.MemberAccess;
import com.kniazkov.cpg.tree.MemberAccessKind;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.MemberInitializer;
import com.kniazkov.cpg.tree.NamedCall;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.NameOrder;
import com.kniazkov.cpg.tree.Parameter;
import com.kniazkov.cpg.tree.AmbiguousParameter;
import com.kniazkov.cpg.tree.ParameterDeclarator;
import com.kniazkov.cpg.tree.PointerSpecifier;
import com.kniazkov.cpg.tree.Position;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.ReferenceSpecifier;
import com.kniazkov.cpg.tree.Statement;
import com.kniazkov.cpg.tree.StorageClass;
import com.kniazkov.cpg.tree.Subscript;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.Variable;
import com.kniazkov.cpg.tree.cpp.ParenthesizedDeclarator;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.AmbiguousStatement;
import com.kniazkov.cpg.tree.cpp.AsmDeclaration;
import com.kniazkov.cpg.tree.cpp.CppClass;
import com.kniazkov.cpg.tree.cpp.CppAnonymousUnion;
import com.kniazkov.cpg.tree.cpp.CppAnonymousClassSpecifier;
import com.kniazkov.cpg.tree.cpp.CppTypeId;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import com.kniazkov.cpg.tree.cpp.AmbiguousSizeof;
import com.kniazkov.cpg.tree.cpp.Typeid;
import com.kniazkov.cpg.tree.cpp.AmbiguousTypeid;
import com.kniazkov.cpg.tree.cpp.DivergentSizeof;
import com.kniazkov.cpg.tree.cpp.StaticCast;
import com.kniazkov.cpg.tree.cpp.NewExpression;
import com.kniazkov.cpg.tree.cpp.NewInitializer;
import com.kniazkov.cpg.tree.cpp.AmbiguousNew;
import com.kniazkov.cpg.tree.cpp.PlacementNewCandidate;
import com.kniazkov.cpg.tree.cpp.OpaquePlacementNew;
import com.kniazkov.cpg.tree.cpp.PlacementGroup;
import java.util.ArrayList;
import java.util.IdentityHashMap;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The initial C++03 syntax parser for function declarations and definitions,
 * simple classes and declarations, expressions and control statements. It builds the shared tree directly.
 */
public final class CppParser {

    private static final String EXPECTED_TOKEN = "expectedToken";
    private static final String MISSING_EXPRESSION = "missingExpression";
    private static final String INVALID_INTEGER = "invalidInteger";
    private static final String LEXICAL_ERROR = "lexicalError";
    private static final String TYPE_DEFINITION_IN_HEADER = "syntax.typeDefinitionInFunctionHeader";

    private final Coordinates coordinates = new Coordinates();
    private final boolean recovering;
    private final CppSyntaxInput syntaxInput;
    private final TokenCursor<CppToken> tokens;
    private final PrecedenceParser<CppToken, Kind, Expression> expressions;

    private final boolean recoveringArgument;
    private final boolean physicalCommentReports;
    private final CppTargetDataModel dataModel;
    // A strict fork may interpret exactly one written opening as the
    // alternative function clause; the normal cursor is never rewound.
    private int abstractParameterOpening = -1;
    private final List<DefaultTokens> defaultTokens = new ArrayList<>();
    private boolean reportedEndOfInput;
    private int switchDepth;
    // Non-null only while the strict direct-TU header candidate is being read.
    private Map<Parameter, String> writtenHeaderKeys;

    CppParser(final TokenCursor<CppToken> tokens) {
        this(tokens, false);
    }

    private CppParser(final TokenCursor<CppToken> tokens, final boolean recovering) {
        this(tokens, recovering, null);
    }

    private CppParser(final TokenCursor<CppToken> tokens, final boolean recovering,
                      final CppSyntaxInput syntaxInput) {
        this(tokens, recovering, syntaxInput, false);
    }

    private CppParser(final TokenCursor<CppToken> tokens, final boolean recovering,
                      final CppSyntaxInput syntaxInput, final boolean recoveringArgument) {
        this(tokens, recovering, syntaxInput, recoveringArgument, false, CppTargetDataModel.DEFAULT);
    }

    private CppParser(final TokenCursor<CppToken> tokens, final boolean recovering,
                      final CppSyntaxInput syntaxInput, final boolean recoveringArgument,
                      final boolean physicalCommentReports, final CppTargetDataModel dataModel) {
        this.dataModel = dataModel;
        this.physicalCommentReports = physicalCommentReports;
        this.recoveringArgument = recoveringArgument;
        this.syntaxInput = syntaxInput;
        this.tokens = tokens;
        this.recovering = recovering;
        final var operators = new CppOperators(coordinates);
        this.expressions = new PrecedenceParser<>(this.tokens, CppToken::kind, this::postfix,
            operators.prefixes, operators.trailing(() -> require(Kind.COLON)));
    }

    /**
     * Parses a fresh cursor over a lexer snapshot, which may be shared or cached.
     *
     * @param input the complete result from {@link CppLexer}
     * @return the complete translation unit
     * @throws SyntaxException if lexing or parsing fails; no partial unit is returned
     */
    public static TranslationUnit parse(final CppLexer.Result input) {
        final List<CppToken> sequence = validatedTokens(input);
        rejectLexicalErrors(input);
        return new CppParser(new TokenCursor<>(sequence)).translationUnit();
    }

    /**
     * Parses a complete function or method header without a semicolon or body.
     * A trailing const is allowed here because the caller may be parsing a member declaration.
     */
    public static FunctionHeader parseFunctionHeader(final CppLexer.Result input) {
        final List<CppToken> sequence = validatedTokens(input);
        rejectLexicalErrors(input);
        final var parser = new CppParser(new TokenCursor<>(sequence));
        final FunctionHeader header = parser.functionHeader(true);
        parser.require(Kind.EOF);
        return header;
    }

    private static void rejectLexicalErrors(final CppLexer.Result input) {
        if (!input.diagnostics().isEmpty()) {
            final CppLexer.Diagnostic diagnostic = input.diagnostics().getFirst();
            throw new SyntaxException("Lexical error: " + diagnostic.kind(), diagnostic.fragment(),
                diagnostic.kind() == CppLexer.ErrorKind.INVALID_IDENTIFIER ? "lexical.invalidIdentifier" : LEXICAL_ERROR,
                diagnostic.parameters());
        }
    }

    /**
     * Preserves declaration, statement and expression errors in a partial translation unit.
     */
    public static TranslationUnit parseRecovering(final CppLexer.Result input) {
        return parseRecovering(input, Map.of());
    }

    /** Recovers argument syntax identified by preprocessing, without widening the ordinary token contract. */
    public static TranslationUnit parseRecovering(final CppLexer.Result input,
                                                  final Map<Fragment, List<Fragment>> recoveredArguments) {
        return parseSyntaxInput(CppSyntaxInput.fromLexer(input, recoveredArguments));
    }

    static TranslationUnit parseSyntaxInput(final CppSyntaxInput input) {
        return parseSyntaxInput(input, false);
    }

    static TranslationUnit parseSyntaxInput(final CppSyntaxInput input, final boolean physicalCommentReports) {
        return parseSyntaxInput(input, physicalCommentReports, CppTargetDataModel.DEFAULT);
    }

    static TranslationUnit parseSyntaxInput(final CppSyntaxInput input, final boolean physicalCommentReports,
                                            final CppTargetDataModel dataModel) {
        return new CppParser(new TokenCursor<>(input.tokens()), true, input, false, physicalCommentReports,
            dataModel).translationUnit();
    }

    private static List<CppToken> validatedTokens(final CppLexer.Result input) {
        final List<CppToken> sequence = Objects.requireNonNull(input, "input").tokens();
        if (sequence.isEmpty() || sequence.getLast().kind() != Kind.EOF) {
            throw new IllegalArgumentException("C++ token sequence must end in EOF");
        }
        return sequence;
    }

    private TranslationUnit translationUnit() {
        final var declarations = new ArrayList<Node>();
        boolean exactUnitPrefix = true;
        while (tokens.peek().kind() != Kind.EOF) {
            final int start = tokens.position();
            final Candidate<Function> header;
            Node anonymous;
            try {
                rejectReturnDefinition(false);
                if (physicalCommentReports && commentMarker(tokens.peek())) {
                    // A source-ending block comment is reported by the physical scan.
                    tokens.advance();
                } else if (tokens.peek().kind() == Kind.ASM) {
                    declarations.add(asmDeclaration());
                } else if (anonymousUnionWithoutDeclarator() != null) {
                    declarations.add(anonymousUnionDeclaration());
                } else if ((anonymous=inlineClassDeclaration(false))!=null) {
                    declarations.add(anonymous);
                } else if (elaboratedObjectStart()) {
                    declarations.add(topLevelDeclaration(true));
                } else if (exactUnitPrefix && potentialElaboratedHeader()
                    && (header = probe(CppParser::directElaboratedFunction)) != null) {
                    // Publish the strict candidate itself; neither an alternative
                    // nor a re-parsed synthetic header can supply a written token.
                    declarations.add(header.node());
                    tokens.restore(header.end());
                } else if (namedClassOccurrence()) {
                    declarations.add(classDeclaration());
                } else if (functionStart(false)) {
                    declarations.add(function(false));
                } else {
                    final var rejected = rejectedAliasHeader();
                    declarations.add(rejected == null ? topLevelDeclaration() : rejectedDeclaration(rejected, true));
                    if (rejected != null) exactUnitPrefix = false;
                }
                if (!declarations.isEmpty() && declarations.getLast() instanceof SyntaxError) exactUnitPrefix = false;
            } catch (final SyntaxException failure) {
                exactUnitPrefix = false;
                if (!recovering || commentFailure(failure) && !physicalCommentReports) {
                    throw failure;
                }
                if (physicalCommentReports && commentMarker(tokens.peek()) && commentFailure(failure)) {
                    // The marker has its own mandatory physical report. Preserve the old
                    // phase-three recovery contract without manufacturing a second one.
                    tokens.advance();
                } else {
                    declarations.add(recoverDeclaration(start, failure));
                }
            }
        }
        // The unit covers all physical input, including leading and trailing trivia.
        final Fragment eof = tokens.peek().fragment();
        return new TranslationUnit(new Fragment(eof.source(), new Position(1, 1, 0), eof.end()), declarations);
    }

    /** Discard one damaged declaration without treating its class/body members as unit declarations. */
    private ErrorDeclaration recoverDeclaration(final int start, final SyntaxException failure) {
        final CppToken first = tokens.tokenAt(start);
        if (first.kind() == Kind.ASM) {
            return new ErrorDeclaration(recoverAsm(start), failure.code, failure.parameters, new ErrorLocation(failure.fragment));
        }
        if (failure.code.equals(TYPE_DEFINITION_IN_HEADER)) {
            return new ErrorDeclaration(recoverForbiddenHeader(start), failure.code, failure.parameters, new ErrorLocation(failure.fragment));
        }
        int braces = 0;
        boolean bodyClosed = false;
        for (int cursor = start; cursor < tokens.position(); cursor++) {
            final Kind kind = tokens.tokenAt(cursor).kind();
            if (kind == Kind.LEFT_BRACE) {
                braces++;
            } else if (kind == Kind.RIGHT_BRACE && braces > 0 && --braces == 0) {
                bodyClosed = true;
            }
        }

        while (tokens.peek().kind() != Kind.EOF) {
            final CppToken token = tokens.peek();
            final Kind kind = token.kind();
            if (tokens.position() > start && (token.fragment().source() != first.fragment().source()
                || physicalCommentReports && commentMarker(token))) {
                // Recovery must not consume unrelated input in the next physical occurrence.
                break;
            }
            if (braces == 0 && tokens.position() > start && (bodyClosed || restartsDeclaration()
                || failure.grouping && startsNextGroupedDeclaration())) {
                // A completed class body may still own its semicolon, but not the next header.
                if (kind == Kind.SEMICOLON) {
                    tokens.advance();
                }
                break;
            }
            tokens.advance();
            if (kind == Kind.LEFT_BRACE) {
                braces++;
            } else if (kind == Kind.RIGHT_BRACE) {
                if (braces == 0 || --braces == 0) {
                    // Include a class terminator, if present, without reading its successor.
                    if (tokens.peek().kind() == Kind.SEMICOLON
                        && tokens.peek().fragment().source() == first.fragment().source()) {
                        tokens.advance();
                    }
                    break;
                }
            } else if (kind == Kind.SEMICOLON && braces == 0) {
                // Unlike a valid header, a malformed parenthesized prefix may not
                // possess its closing delimiter. A unit-level semicolon still bounds it.
                break;
            }
        }
        if (tokens.position() == start && tokens.peek().kind() != Kind.EOF) {
            // A stray token (including a stray closing brace) is owned by this recovery.
            tokens.advance();
        }
        final Fragment range = tokens.position() == start ? insertion(first)
            : span(first.fragment(), tokens.tokenAt(tokens.position() - 1).fragment());
        return new ErrorDeclaration(range, failure.code, failure.parameters,
            new ErrorLocation(failure.fragment));
    }

    /** Recognize a possible new supported header without changing the actual cursor. */
    private boolean restartsDeclaration() {
        if (elaboratedObjectStart()) return true;
        if (namedClassOccurrence()) {
            // A class keyword used as a broken function name (int class();) is
            // not an independent new header without a following class name.
            return tokens.peek(1).kind() == Kind.IDENTIFIER;
        }
        final var look = tokens.fork();
        boolean base = false;
        while (isQualifier(look.peek().kind()) || isBuiltinType(look.peek().kind()) || isDeclarationSpecifier(look.peek().kind())
            || !base && look.peek().kind() == Kind.IDENTIFIER) {
            if (!isQualifier(look.peek().kind()) && !isDeclarationSpecifier(look.peek().kind())) {
                base = true;
            }
            look.advance();
        }
        if (!base) {
            return false;
        }
        while (look.peek().kind() == Kind.STAR) {
            look.advance();
            while (isQualifier(look.peek().kind())) {
                look.advance();
            }
        }
        return look.peek().kind() == Kind.IDENTIFIER && look.peek(1).kind() == Kind.LEFT_PAREN;
    }

    /**
     * Retain simple-header error recovery, not a separate syntax production.
     * Complete recursive headers are recognized by their name-adjacent modifier.
     * A mixed init-declarator list remains in the declaration grammar (#551).
     */
    private boolean legacyFunctionStart() {
        if (!restartsDeclaration()) return false;
        final var look = tokens.fork();
        boolean typedef = false;
        while (look.peek().kind() != Kind.LEFT_PAREN && look.peek().kind() != Kind.EOF) {
            typedef |= look.peek().kind() == Kind.TYPEDEF;
            look.advance();
        }
        if (look.peek().kind() != Kind.LEFT_PAREN) return true;
        int depth = 0;
        do {
            final Kind kind = look.advance().kind();
            if (kind == Kind.LEFT_PAREN) depth++;
            else if (kind == Kind.RIGHT_PAREN) depth--;
            else if (kind == Kind.EOF || kind == Kind.SEMICOLON || kind == Kind.LEFT_BRACE
                || kind == Kind.RIGHT_BRACE) return !typedef; // retain legacy recovery for ordinary functions
        } while (depth > 0);
        // The old invalid typedef-definition diagnostic still belongs to
        // the simple function production; ordinary typedef clauses now parse.
        return switch (look.peek().kind()) {
            case LEFT_BRACKET, LEFT_PAREN, COMMA -> false;
            case LEFT_BRACE -> true;
            default -> !typedef;
        };
    }

    /** Cheap header-only gate: no search through a function body or beyond its terminator. */
    private boolean potentialElaboratedHeader() {
        final var look = tokens.fork();
        int parentheses = 0;
        while (look.peek().kind() != Kind.EOF) {
            final Kind kind = look.advance().kind();
            if (isClassKey(kind)) return true;
            if (parentheses == 0 && (kind == Kind.SEMICOLON || kind == Kind.LEFT_BRACE || kind == Kind.RIGHT_BRACE)) return false;
            if (kind == Kind.LEFT_PAREN) parentheses++;
            else if (kind == Kind.RIGHT_PAREN && --parentheses < 0) return false;
        }
        return false;
    }

    private boolean functionStart(final boolean member) {
        if (legacyFunctionStart()) return true;
        final var trial = new CppParser(tokens.fork(), false, syntaxInput, false, physicalCommentReports, dataModel);
        try {
            trial.parsedHeader(member);
            return trial.tokens.peek().kind() == Kind.SEMICOLON || trial.tokens.peek().kind() == Kind.LEFT_BRACE;
        } catch (final SyntaxException rejected) {
            // A proved type-definition violation belongs to a function clause,
            // even if its recursive declarator cannot finish a strict probe.
            return rejected.code.equals(TYPE_DEFINITION_IN_HEADER);
        }
    }

    /** Recognizes only an ordinary object declarator after a named elaborated base. */
    private boolean elaboratedObjectStart() {
        return elaboratedObjectStart(null);
    }

    /** Direct class members are limited to the written containing class name. */
    private boolean elaboratedObjectStart(final String ownClass) {
        final var look = tokens.fork();
        while (isQualifier(look.peek().kind()) || isDeclarationSpecifier(look.peek().kind())) {
            if (look.advance().kind() == Kind.TYPEDEF) return false;
        }
        if (!isClassKey(look.peek().kind()) && (ownClass != null || look.peek().kind() != Kind.ENUM)) return false;
        look.advance();
        if (look.peek().kind() != Kind.IDENTIFIER
            || ownClass != null && !ownClass.equals(look.peek().nameSpelling())) return false;
        look.advance();
        while (isQualifier(look.peek().kind())) look.advance();
        while (look.peek().kind() == Kind.STAR) {
            look.advance();
            while (isQualifier(look.peek().kind())) look.advance();
        }
        if (look.peek().kind() != Kind.IDENTIFIER) return false;
        look.advance();
        // No function/array/reference/grouped declarator or new type definition is
        // inferred by this gate. Those forms retain their previous recovery.
        return switch (look.peek().kind()) {
            case SEMICOLON, COMMA, ASSIGN -> true;
            default -> false;
        };
    }

    private static boolean isClassKey(final Kind kind) {
        return kind == Kind.CLASS || kind == Kind.STRUCT || kind == Kind.UNION;
    }

    private boolean namedClassOccurrence() {
        final Kind key = tokens.peek().kind();
        if (key == Kind.CLASS) return true; // preserve the original damaged class recovery
        // An elaborated type or anonymous definition is not this standalone form.
        return (key == Kind.STRUCT || key == Kind.UNION) && tokens.peek(1).kind() == Kind.IDENTIFIER
            && switch (tokens.peek(2).kind()) {
                case SEMICOLON, LEFT_BRACE, COLON -> true;
                default -> false;
            };
    }

    /** Identify only a complete standalone anonymous union, not a named object or header. */
    private ClassDefinition anonymousUnionWithoutDeclarator() {
        final var look = tokens.fork();
        if (isDeclarationSpecifier(look.peek().kind())) look.advance();
        if (look.peek().kind() != Kind.UNION || look.peek(1).kind() != Kind.LEFT_BRACE) return null;
        final var definition = classDefinitionAt(tokens);
        if (definition == null || tokens.tokenAt(definition.end()).kind() != Kind.SEMICOLON) return null;
        return definition;
    }

    private CppAnonymousUnion anonymousUnionDeclaration() {
        final CppToken first = tokens.peek();
        final ClassDefinition definition = anonymousUnionWithoutDeclarator();
        if (first.kind() != Kind.STATIC) {
            // This gate establishes a TU-level empty init-declarator-list. A
            // block-level bare anonymous union is legal and remains deferred.
            tokens.restore(definition.end());
            throw invalidDeclarationSpecifiers(first.fragment(), first.nameSpelling(),
                "anonymousUnionRequiresStatic").withPreciseLocation();
        }
        tokens.advance();
        require(Kind.UNION);
        require(Kind.LEFT_BRACE);
        final var members = new ArrayList<Node>();
        while (tokens.peek().kind() != Kind.RIGHT_BRACE) {
            final CppToken member = tokens.peek();
            final Node item;
            if (member.kind() == Kind.PUBLIC) {
                tokens.advance();
                final CppToken colon = require(Kind.COLON);
                item = new AccessLabel(span(member.fragment(), colon.fragment()), AccessLabel.Visibility.PUBLIC);
            } else {
                item = declaration();
            }
            if (!CppAnonymousUnion.supportedMember(item)) {
                throw new SyntaxException("Unsupported anonymous union member", member.fragment(),
                    EXPECTED_TOKEN, List.of("public data member", member.kind().name())).withPreciseLocation();
            }
            members.add(item);
        }
        require(Kind.RIGHT_BRACE);
        final CppToken end = require(Kind.SEMICOLON);
        return new CppAnonymousUnion(span(first.fragment(), end.fragment()), members);
    }

    /** An exclusive inline base starts with the actual written key, optional name and opening brace. */
    private boolean potentialInlineClassSpecifier() {
        final var look=tokens.fork();
        while(isQualifier(look.peek().kind()) || isDeclarationSpecifier(look.peek().kind()) || isBuiltinType(look.peek().kind())) {
            look.advance();
        }
        return isClassKey(look.peek().kind()) && (look.peek(1).kind()==Kind.LEFT_BRACE
            || look.peek(1).kind()==Kind.IDENTIFIER && look.peek(2).kind()==Kind.LEFT_BRACE);
    }

    private record InlineDeclaration(Declaration declaration, Fragment extent, SyntaxException error) { }

    /**
     * Only a complete direct declaration can commit this new grammar. The
     * separate old bare-union and forbidden-header gates still own their forms.
     */
    private Node inlineClassDeclaration(final boolean block) {
        if(!potentialInlineClassSpecifier()) return null;
        final var trial=new CppParser(tokens.fork(),false,syntaxInput,false,physicalCommentReports,dataModel);
        final InlineDeclaration parsed;
        try {
            parsed=trial.parsedInlineClassDeclaration();
        } catch(final SyntaxException rejected) {
            return null;
        }
        if(parsed.error()!=null && !recovering) throw parsed.error();
        tokens.restore(trial.tokens.position());
        if(parsed.error()==null) return parsed.declaration();
        // The exclusive invalid base has been parsed to its own semicolon.
        // Publish only the precise error, never the discarded class or names.
        final SyntaxException error=parsed.error();
        return block ? new ErrorStatement(parsed.extent(),error.code,error.parameters,new ErrorLocation(error.fragment))
            : new ErrorDeclaration(parsed.extent(),error.code,error.parameters,new ErrorLocation(error.fragment));
    }

    /** Accumulate the same written qualifier and declaration specifiers as the ordinary base path. */
    private static final class InlineSpecifiers {
        private final List<CppToken> base=new ArrayList<>();
        private final List<CppToken> excluded=new ArrayList<>();
        private boolean constQualified,volatileQualified,typedef,repeatedQualifier;
        private StorageClass storage;
        private CppToken foreignBase;
        private String invalidDeclaration;

        void add(final CppToken token) {
            if(isDeclarationSpecifier(token.kind())) {
                excluded.add(token);
                if(token.kind()==Kind.TYPEDEF) {
                    if(typedef) invalidDeclaration="duplicateTypedef";
                    typedef=true;
                } else {
                    if(storage!=null) invalidDeclaration="multipleStorageClasses";
                    storage=StorageClass.valueOf(token.kind().name());
                }
                if(typedef && storage!=null) invalidDeclaration="storageWithTypedef";
            } else {
                base.add(token);
                switch(token.kind()) {
                    case CONST -> {repeatedQualifier|=constQualified;constQualified=true;}
                    case VOLATILE -> {repeatedQualifier|=volatileQualified;volatileQualified=true;}
                    default -> {if(foreignBase==null) foreignBase=token;}
                }
            }
        }
    }

    private InlineDeclaration parsedInlineClassDeclaration() {
        final int firstIndex=tokens.position();
        final CppToken first=tokens.peek();
        final var specifiers=new InlineSpecifiers();
        while(isQualifier(tokens.peek().kind()) || isDeclarationSpecifier(tokens.peek().kind()) || isBuiltinType(tokens.peek().kind())) {
            specifiers.add(tokens.advance());
        }
        final boolean foreignBefore=specifiers.foreignBase!=null;
        final int keyIndex=tokens.position();
        final CppToken keyToken=tokens.advance();
        final CppClass.Key key=switch(keyToken.kind()) {
            case CLASS -> CppClass.Key.CLASS;
            case STRUCT -> CppClass.Key.STRUCT;
            case UNION -> CppClass.Key.UNION;
            default -> throw unexpected("class-key");
        };
        final int nameOrdinal=tokens.position();
        final CppToken name=tokens.peek().kind()==Kind.IDENTIFIER?tokens.advance():null;
        final int nameBoundary=tokens.position();
        require(Kind.LEFT_BRACE);
        final var members=new ArrayList<Node>();
        while(tokens.peek().kind()!=Kind.RIGHT_BRACE) {
            final CppToken start=tokens.peek();
            final AccessLabel.Visibility visibility=switch(start.kind()) {
                case PRIVATE -> AccessLabel.Visibility.PRIVATE;
                case PROTECTED -> AccessLabel.Visibility.PROTECTED;
                case PUBLIC -> AccessLabel.Visibility.PUBLIC;
                default -> null;
            };
            if(visibility!=null) {
                tokens.advance();
                final CppToken colon=require(Kind.COLON);
                members.add(new AccessLabel(span(start.fragment(),colon.fragment()),visibility));
            } else {
                final Declaration item=declaration();
                if(!CppAnonymousClassSpecifier.supportedMember(item)) throw unexpected(name==null?"unnamed class data member":"named inline class data member").withPreciseLocation();
                members.add(item);
            }
        }
        final CppToken close=require(Kind.RIGHT_BRACE);
        final Fragment body=span(keyToken.fragment(),close.fragment());
        if(body==null)throw unexpected("complete written class body");
        for(int index=keyIndex;index<tokens.position();index++) specifiers.base.add(tokens.tokenAt(index));
        while(isQualifier(tokens.peek().kind()) || isDeclarationSpecifier(tokens.peek().kind()) || isBuiltinType(tokens.peek().kind())) {
            specifiers.add(tokens.advance());
        }
        final Fragment baseRange=span(first.fragment(),lastTokenFragment());
        final String raw=spell(baseRange,firstIndex);
        final String spelling=specifiers.excluded.isEmpty()?raw:typeOnlySpelling(specifiers.base,specifiers.excluded);
        final var declarators=new ArrayList<Node>();
        do {
            final Declarator item=declarator();
            if(item.modifiers().stream().anyMatch(FunctionSuffix.class::isInstance)
                || specifiers.typedef && item.initializer().isPresent()) throw unexpected("ordinary class-specifier declarator");
            declarators.add(item);
            if(tokens.peek().kind()!=Kind.COMMA)break;
            tokens.advance();
        } while(true);
        final CppToken end=require(Kind.SEMICOLON);
        final Fragment extent=span(first.fragment(),end.fragment());
        if(extent==null)throw unexpected("complete written class declaration");
        if(specifiers.foreignBase!=null) {
            final Fragment location=foreignBefore?keyToken.fragment():specifiers.foreignBase.fragment();
            return new InlineDeclaration(null,extent,new SyntaxException("Invalid C++03 base type specifiers",location,
                com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_TYPE_SPECIFIERS,
                List.of(spelling,"incompatibleTypeSpecifiers")).withPreciseLocation());
        }
        if(specifiers.invalidDeclaration!=null) {
            return new InlineDeclaration(null,extent,invalidDeclarationSpecifiers(baseRange,raw,specifiers.invalidDeclaration));
        }
        if(specifiers.repeatedQualifier) {
            return new InlineDeclaration(null,extent,new SyntaxException("Invalid C++03 base type specifiers",baseRange,
                com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_TYPE_SPECIFIERS,List.of(spelling,"duplicateQualifier")).withPreciseLocation());
        }
        final String metadata=specifiers.typedef || specifiers.storage!=null ? raw : null;
        final Declaration declaration;
        if(name==null) {
            declaration=Declaration.withClassSpecifier(extent,new CppAnonymousClassSpecifier(body,key,members),spelling,
                specifiers.constQualified,specifiers.volatileQualified,specifiers.typedef,declarators,specifiers.storage,metadata);
        } else {
            // This child stops at the actual closing brace. The enclosing
            // declaration owns the declarator sequence and its semicolon.
            final var specifier=new CppClass(body,name.nameSpelling(),members,new NameOrder(nameOrdinal,nameBoundary),key,true);
            declaration=Declaration.withNamedClassSpecifier(extent,specifier,spelling,
                specifiers.constQualified,specifiers.volatileQualified,specifiers.typedef,declarators,specifiers.storage,metadata);
        }
        return new InlineDeclaration(declaration,extent,null);
    }

    private CppClass classDeclaration() {
        return classDeclaration(false);
    }

    private CppClass classDeclaration(final boolean local) {
        final CppToken start = tokens.advance();
        final CppClass.Key key = switch (start.kind()) {
            case CLASS -> CppClass.Key.CLASS;
            case STRUCT -> CppClass.Key.STRUCT;
            case UNION -> CppClass.Key.UNION;
            default -> throw new IllegalStateException("Expected a class key");
        };
        final int ordinal = tokens.position();
        final CppToken name = require(Kind.IDENTIFIER);
        final int boundary = tokens.position();
        if (tokens.peek().kind() == Kind.SEMICOLON) {
            final CppToken end = tokens.advance();
            return new CppClass(span(start.fragment(), end.fragment()), name.nameSpelling(), List.of(),
                new NameOrder(ordinal, boundary), key, false);
        }
        require(Kind.LEFT_BRACE);
        final var members = new ArrayList<Node>();
        while (tokens.peek().kind() != Kind.RIGHT_BRACE && tokens.peek().kind() != Kind.EOF) {
            final AccessLabel.Visibility visibility = switch (tokens.peek().kind()) {
                case PRIVATE -> AccessLabel.Visibility.PRIVATE;
                case PROTECTED -> AccessLabel.Visibility.PROTECTED;
                case PUBLIC -> AccessLabel.Visibility.PUBLIC;
                default -> null;
            };
            if (visibility != null) {
                final CppToken keyword = tokens.advance();
                final CppToken colon = require(Kind.COLON);
                members.add(new AccessLabel(span(keyword.fragment(), colon.fragment()), visibility));
            } else {
                final int memberStart = tokens.position();
                try {
                    members.add(local ? localClassMember(name.nameSpelling()) : classMember(name.nameSpelling()));
                } catch (final SyntaxException failure) {
                    if (!recovering || !failure.code.equals(TYPE_DEFINITION_IN_HEADER)) throw failure;
                    members.add(new ErrorDeclaration(recoverForbiddenHeader(memberStart), failure.code, failure.parameters,
                        new ErrorLocation(failure.fragment)));
                }
            }
        }
        require(Kind.RIGHT_BRACE);
        final CppToken end = require(Kind.SEMICOLON);
        return new CppClass(span(start.fragment(), end.fragment()), name.nameSpelling(), members,
            new NameOrder(ordinal, boundary), key, true);
    }

    /** Strictly recognize a single written elaborated member typedef, not an ordinary object/header. */
    private Declaration memberElaboratedTypedef() {
        final var look=tokens.fork();
        boolean typedef=false;
        while(isQualifier(look.peek().kind()) || isDeclarationSpecifier(look.peek().kind())) {
            typedef |= look.advance().kind()==Kind.TYPEDEF;
        }
        if (!typedef || !isClassKey(look.peek().kind()) || look.peek(1).kind()!=Kind.IDENTIFIER) return null;
        final var trial=new CppParser(tokens.fork(),false,syntaxInput,false,physicalCommentReports,dataModel);
        try {
            final CppToken first=trial.tokens.peek();
            final BaseType base=trial.baseType(true);
            if (!base.typedef() || base.elaboratedKey()==null || "enum".equals(base.elaboratedKey())
                || base.typeIdentifier()==null || base.storage()!=null) return null;
            final Declarator alias=trial.declarator();
            if (alias.group().isPresent() || !alias.modifiers().isEmpty() || !alias.suffixes().isEmpty()
                || alias.initializer().isPresent()) return null;
            final CppToken end=trial.require(Kind.SEMICOLON);
            final Declaration result=Declaration.withMemberElaboratedTypedef(span(first.fragment(),end.fragment()),
                base.name(),base.spelling(),base.constQualified(),base.volatileQualified(),alias,
                base.metadataSpelling(),base.typeIdentifier(),base.elaboratedKey());
            tokens.restore(trial.tokens.position());
            return result;
        } catch (final SyntaxException rejected) {
            return null;
        }
    }

    /** The direct local class body intentionally supports actual data members only. */
    private Node localClassMember(final String className) {
        rejectReturnDefinition(true);
        final Node anonymous=inlineClassDeclaration(false);
        if (anonymous!=null) return anonymous;
        final Declaration memberAlias=memberElaboratedTypedef();
        if (memberAlias!=null) return memberAlias;
        if (elaboratedObjectStart(className)) return declaration(false, true);
        final CppToken first = tokens.peek();
        if (first.kind() == Kind.IDENTIFIER && className.equals(first.nameSpelling())
            && tokens.peek(1).kind() == Kind.LEFT_PAREN || functionStart(true)) {
            throw unexpected("local class data member").withPreciseLocation();
        }
        return declaration();
    }

    /** Unlike top-level recovery, only the standalone direct block grammar is admitted. */
    private boolean localNamedClassStart() {
        if (!isClassKey(tokens.peek().kind()) || tokens.peek(1).kind() != Kind.IDENTIFIER) return false;
        if (tokens.peek(2).kind() == Kind.SEMICOLON) return true;
        if (tokens.peek(2).kind() != Kind.LEFT_BRACE) return false;
        final var definition = classDefinitionAt(tokens);
        // A class-specifier followed by an object or callable declarator
        // is not this standalone statement. Leave its existing path intact.
        return definition != null && tokens.tokenAt(definition.end()).kind() == Kind.SEMICOLON;
    }

    private Node classMember(final String className) {
        rejectReturnDefinition(true);
        final Node anonymous=inlineClassDeclaration(false);
        if (anonymous!=null) return anonymous;
        final Declaration memberAlias=memberElaboratedTypedef();
        if (memberAlias!=null) return memberAlias;
        if (elaboratedObjectStart(className)) return declaration(false, true);
        final CppToken first = tokens.peek();
        // Only a return-type-less name matching the current class starts this constructor form.
        if (first.kind() == Kind.IDENTIFIER && className.equals(first.nameSpelling())
            && tokens.peek(1).kind() == Kind.LEFT_PAREN) {
            return constructor();
        }
        // A name-adjacent function suffix denotes a method; an outer pointer
        // denotes a field. Both use the same recursive direct-declarator parser.
        final var rejected = rejectedAliasHeader();
        return rejected != null ? rejectedDeclaration(rejected, false) : functionStart(true) ? function(true) : declaration();
    }

    private Constructor constructor() {
        final int ordinal = tokens.position();
        final Identifier name = identifier();
        final FunctionSuffix suffix = functionSuffix();
        final int boundary = tokens.position();
        final var initializers = new ArrayList<MemberInitializer>();
        if (tokens.peek().kind() == Kind.COLON) {
            do {
                tokens.advance();
                final Identifier target = identifier();
                require(Kind.LEFT_PAREN);
                final List<Expression> arguments = arguments();
                final CppToken close = require(Kind.RIGHT_PAREN);
                initializers.add(new MemberInitializer(span(target.fragment().orElseThrow(), close.fragment()),
                    target, arguments));
                // At this boundary, a comma separates initializers, not expression arguments.
            } while (tokens.peek().kind() == Kind.COMMA);
        }
        final Block body = block();
        return new Constructor(span(name.fragment().orElseThrow(), lastTokenFragment()),
            name, suffix, initializers, body, new NameOrder(ordinal, boundary));
    }

    private Identifier identifier() {
        final int ordinal = tokens.position();
        final CppToken token = require(Kind.IDENTIFIER);
        return new Identifier(token.fragment(), token.nameSpelling(), new NameOrder(ordinal, null));
    }

    private Function function(final boolean member) {
        final Fragment start = tokens.peek().fragment();
        final ParsedHeader parsed = parsedHeader(member);
        final FunctionHeader header = parsed.header();
        final int boundary = tokens.position();
        final Block body;
        final Fragment end;
        if (tokens.peek().kind() == Kind.SEMICOLON) {
            body = null;
            end = tokens.advance().fragment();
        } else {
            body = block();
            end = lastTokenFragment();
        }
        return new Function(span(start, end), header.name(), header.returnType(),
            parsed.shape(), parsed.baseName(), parsed.baseSpelling(), header.methodConst(), body, new NameOrder(parsed.ordinal(), boundary),
            header.normalizedReturnType(), header.storage(), header.declSpecifierSpelling(), parsed.typeIdentifier(),
            header.returnType() == null ? parsed.baseQualifiers() : null);
    }

    /** Called only on a strict independent TU candidate, never in ordinary header parsing. */
    private Function directElaboratedFunction() {
        final Fragment start = tokens.peek().fragment();
        final Map<Parameter, String> captured = new IdentityHashMap<>();
        final ParsedHeader parsed;
        writtenHeaderKeys = captured;
        try {
            parsed = parsedHeader(false);
        } finally {
            writtenHeaderKeys = null;
        }
        final var header = parsed.header();
        final var shape = parsed.shape();
        final String key = parsed.elaboratedKey();
        if (!ElaboratedHeader.directFunction(shape, header.methodConst())
            || key != null && !ElaboratedHeader.validKey(key)
            || key == null && captured.isEmpty()
            || containsHeaderDamage(shape)) throw unexpected("supported direct elaborated function header");
        final FunctionSuffix suffix = (FunctionSuffix) shape.suffixes().getFirst();
        // Every encountered elaborated parameter must belong to this exact
        // name-adjacent suffix. A nested, ambiguous or otherwise unsupported
        // token invalidates the whole candidate, rather than silently losing it.
        for (final var entry : captured.entrySet()) {
            final var parameter = entry.getKey();
            if (!ElaboratedHeader.validKey(entry.getValue())
                || suffix.parameters().stream().noneMatch(slot -> slot == parameter)
                || !ElaboratedHeader.directParameter(parameter.declarator().orElse(null))) {
                throw unexpected("supported direct elaborated parameter slot");
            }
        }
        final int boundary = tokens.position();
        final Block body;
        final Fragment end;
        if (tokens.peek().kind() == Kind.SEMICOLON) {
            body = null;
            end = tokens.advance().fragment();
        } else {
            body = block();
            end = lastTokenFragment();
            if (containsRecovery(body)) throw unexpected("unrecovered direct elaborated function body");
        }
        final ParameterDeclarator actual;
        if (captured.isEmpty()) actual = shape;
        else {
            final var parameters = suffix.parameters().stream().map(parameter -> captured.containsKey(parameter)
                ? parameter.withElaboratedClassKey(captured.get(parameter)) : parameter).toList();
            final var written = new FunctionSuffix(suffix.fragment().orElse(null), parameters,
                suffix.writtenVoid().orElse(null), suffix.ellipsis().orElse(null));
            actual = new ParameterDeclarator(shape.fragment().orElse(null), shape.operators(), null, List.of(written));
        }
        return new Function(span(start, end), header.name(), header.returnType(), actual,
            parsed.baseName(), parsed.baseSpelling(), header.methodConst(), body, new NameOrder(parsed.ordinal(), boundary),
            header.normalizedReturnType(), header.storage(), header.declSpecifierSpelling(), parsed.typeIdentifier(),
            header.returnType() == null ? parsed.baseQualifiers() : null, key);
    }

    private static boolean containsHeaderDamage(final Node root) {
        return contains(root, node -> node instanceof SyntaxError || node instanceof AmbiguousParameter);
    }

    private static boolean containsRecovery(final Node root) {
        return contains(root, SyntaxError.class::isInstance);
    }

    private static boolean contains(final Node root, final java.util.function.Predicate<Node> predicate) {
        final var pending = new java.util.ArrayDeque<Node>();
        pending.push(root);
        while (!pending.isEmpty()) {
            final Node node = pending.pop();
            if (predicate.test(node)) return true;
            for (final var role : node.type().children()) pending.addAll(node.children(role.tag()));
        }
        return false;
    }

    private Parameter captureHeaderKey(final Parameter parameter, final WrittenType type) {
        if (writtenHeaderKeys != null && type.base().elaboratedKey() != null) {
            writtenHeaderKeys.put(parameter, type.base().elaboratedKey());
        }
        return parameter;
    }

    /** Shared by top-level functions and member declarations. Does not consume the body or semicolon. */
    FunctionHeader functionHeader(final boolean member) {
        return parsedHeader(member).header();
    }

    private record ParsedHeader(FunctionHeader header, int ordinal, ParameterDeclarator shape, String baseName, String baseSpelling, Identifier typeIdentifier, CvQualifiers baseQualifiers, String elaboratedKey) {
    }

    private ParsedHeader parsedHeader(final boolean member) {
        rejectReturnDefinition(member);
        final Fragment start = tokens.peek().fragment();
        final WrittenType result = writtenType(writtenHeaderKeys != null);
        if (result.base().typedef()) {
            throw unexpected("supported typedef declarator");
        }
        final var outer = new ArrayList<DeclaratorOperator>(result.pointers());
        outer.addAll(declaratorOperators(false));
        final DirectDeclarator direct = directDeclarator(false, true, member, true);
        if (outer.isEmpty() && direct.group() == null && direct.suffixes().isEmpty()) {
            throw unexpected(Kind.LEFT_PAREN.name());
        }
        final Fragment end = lastTokenFragment();
        final var shape = new ParameterDeclarator(physicalGroupSpan(result.afterBase(), tokens.position()),
            outer, direct.group(), direct.suffixes());
        if (shape.modifiers().isEmpty() || !(shape.modifiers().getLast() instanceof FunctionSuffix suffix)) {
            throw unexpected("function declarator");
        }
        if (direct.qualifiedClause() != null && direct.qualifiedClause() != suffix) {
            // A qualifier on a returned function type is not a qualifier of
            // the named method; its interpretation is reserved for #375.
            throw unexpected("qualifier on the named method");
        }
        final boolean methodConst = direct.qualifiedClause() == suffix;
        // A legacy result spelling describes only a consumed base and its
        // prefix stars. Recursive results retain their actual modifiers, and
        // the analysis derives their type without substituting a fake spelling.
        final boolean simple = shape.modifiers().size() == result.pointers().size() + 1
            && shape.modifiers().subList(0, shape.modifiers().size() - 1).equals(result.pointers());
        return new ParsedHeader(new FunctionHeader(span(start, end), direct.name().nameSpelling(),
            simple ? result.spelling() : null, suffix.parameters(), methodConst,
            simple ? result.normalized() : null, result.base().storage(), result.base().metadataSpelling(), suffix),
            direct.ordinal(), shape, result.base().name(), result.base().spelling(), result.base().typeIdentifier(),
            CvQualifiers.of(result.base().constQualified(), result.base().volatileQualified()), result.base().elaboratedKey());
    }

    /** C++03 permits an ellipsis with a comma, without a comma, or alone. */
    private FunctionSuffix functionSuffix() {
        final int start = tokens.position();
        final CppToken opening = require(Kind.LEFT_PAREN);
        final var parameters = new ArrayList<Parameter>();
        VoidParameterClause writtenVoid = null;
        Ellipsis ellipsis = null;
        if (tokens.peek().kind() == Kind.VOID && tokens.peek(1).kind() == Kind.RIGHT_PAREN) {
            writtenVoid = new VoidParameterClause(tokens.advance().fragment());
        } else if (tokens.peek().kind() == Kind.ELLIPSIS) {
            ellipsis = new Ellipsis(tokens.advance().fragment(), false);
        } else if (tokens.peek().kind() != Kind.RIGHT_PAREN) {
            parameters.add(parameterInHeader(opening));
            while (tokens.peek().kind() == Kind.COMMA) {
                tokens.advance();
                if (tokens.peek().kind() == Kind.ELLIPSIS) {
                    ellipsis = new Ellipsis(tokens.advance().fragment(), true);
                    break;
                }
                parameters.add(parameterInHeader(opening));
            }
            if (ellipsis == null && tokens.peek().kind() == Kind.ELLIPSIS) {
                ellipsis = new Ellipsis(tokens.advance().fragment(), false);
            }
        }
        if (ellipsis != null && tokens.peek().kind() != Kind.RIGHT_PAREN) {
            throw new SyntaxException("Unexpected token following ellipsis", tokens.peek().fragment(),
                "syntax.invalidParameterEllipsis", List.of(tokens.peek().kind().name())).withPreciseLocation();
        }
        require(Kind.RIGHT_PAREN);
        return new FunctionSuffix(physicalGroupSpan(start, tokens.position()), parameters, writtenVoid, ellipsis);
    }

    private Parameter parameterInHeader(final CppToken opening) {
        // A cross-source header might be an independent subsequent
        // declaration, but #606 also permits a genuine function-shaped
        // parameter from an include. Require proof of a parameter endpoint.
        if (recovering && tokens.peek().fragment().source() != opening.fragment().source()
            && restartsDeclaration()) {
            final Candidate<Parameter> candidate = probe(CppParser::parameter);
            if (candidate == null || switch (tokens.tokenAt(candidate.end()).kind()) {
                case RIGHT_PAREN, COMMA, ELLIPSIS -> false;
                default -> true;
            }) {
                throw unexpected(Kind.RIGHT_PAREN.name());
            }
        }
        final int start = tokens.position();
        try {
            return parameter();
        } catch (final SyntaxException failure) {
            if (recovering && failure.code.equals(com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_TYPE_SPECIFIERS)) {
                // A missing closing parenthesis may make the base scanner
                // consume the first type token of a subsequent declaration.
                // Recover only at a new physical line with an independently
                // proved declaration/header, never at a valid multiline type.
                for (int index = start + 1; index < tokens.position(); index++) {
                    final Fragment previous = tokens.tokenAt(index - 1).fragment();
                    final Fragment current = tokens.tokenAt(index).fragment();
                    if (previous.source() == current.source() && previous.end().line() >= current.begin().line()) continue;
                    final var cursor = tokens.fork();
                    cursor.restore(index);
                    final var trial = new CppParser(cursor, false, syntaxInput, recoveringArgument, physicalCommentReports, dataModel);
                    if (trial.restartsDeclaration() || trial.probe(CppParser::declaration) != null) {
                        tokens.restore(index);
                        throw unexpected(Kind.RIGHT_PAREN.name()).inGrouping().withPreciseLocation();
                    }
                }
            }
            throw failure;
        }
    }

    private Parameter parameter() {
        final int start = tokens.position();
        final int nestedDefaults = defaultTokens.size();
        final var definition = classDefinitionAt(tokens);
        if (definition != null) {
            tokens.restore(definition.end());
            throw forbiddenTypeDefinition(definition, "PARAMETER");
        }
        final WrittenType type = writtenType(writtenHeaderKeys != null);
        if (type.base().typedef()) {
            throw invalidDeclarationSpecifiers(type.base().fragment(), type.base().declSpecifierSpelling(), "typedefParameter");
        }
        // The ordinary writtenType path already consumed legacy stars.
        // The grouped direct part is parsed by the same grammar as object declarators.
        final var outer = new ArrayList<DeclaratorOperator>(type.pointers());
        outer.addAll(declaratorOperators(false));
        final DirectDeclarator direct = directDeclarator(true, true);
        final CppToken name = direct.name();
        final boolean structural = direct.group() != null || !direct.suffixes().isEmpty()
            || outer.stream().anyMatch(ReferenceSpecifier.class::isInstance);
        if (!structural) {
            if (type.base().name().equals("void") && outer.isEmpty()) {
                // A sole plain void is consumed by the clause parser. A named or
                // qualified direct void parameter, or void in a list, is invalid.
                throw new SyntaxException("Invalid direct void parameter",
                    type.fragment() == null ? tokens.tokenAt(type.firstIndex()).fragment() : type.fragment(),
                    "syntax.invalidVoidParameter", List.of(name != null ? "named" :
                        type.base().constQualified() || type.base().volatileQualified() ? "qualified" : "notSole"))
                    .withPreciseLocation();
            }
            final Fragment declared = name == null ? type.fragment() : span(type.fragment(), name.fragment());
            final int declarationBoundary = tokens.position();
            final Expression argument = defaultArgument();
            final Fragment range = argument == null ? declared : span(type.fragment(), coordinates.last(argument));
            // The point of declaration is before the initializer, while the
            // whole source occurrence includes its written expression.
            return captureHeaderKey(new Parameter(range, type.name(), type.spelling(), name == null ? null : name.nameSpelling(),
                name == null ? NameOrder.ABSENT : new NameOrder(direct.ordinal(), declarationBoundary), type.normalized(),
                type.base().storage(), type.base().metadataSpelling(), null, CvQualifiers.NONE, type.base().typeIdentifier(), argument), type);
        }
        final Fragment end = lastTokenFragment();
        final Fragment declared = span(type.fragment(), end);
        final Fragment shapeRange = span(tokens.tokenAt(type.afterBase()).fragment(), end);
        final var shape = new ParameterDeclarator(shapeRange, outer, direct.group(), direct.suffixes());
        // With an embedded name there is no contiguous type-only source slice.
        // Preserve the ordered preprocessed tokens excluding exactly that token;
        // the Parameter and its children retain the physical source coordinates.
        final var written = new java.util.StringJoiner(" ");
        final var normalized = new java.util.StringJoiner(" ");
        normalized.add(type.base().name());
        if (type.base().constQualified()) {
            normalized.add("const");
        }
        if (type.base().volatileQualified()) {
            normalized.add("volatile");
        }
        final int declarationBoundary = tokens.position();
        for (int index = type.firstIndex(); index < declarationBoundary; index++) {
            if (name != null && index == direct.ordinal() || defaultToken(index, nestedDefaults)) {
                continue;
            }
            final CppToken token = tokens.tokenAt(index);
            if (index < type.afterBase() && isDeclarationSpecifier(token.kind())) {
                continue;
            }
            written.add(token.spelling());
            if (index >= type.afterBase()) {
                normalized.add(token.nameSpelling());
            }
        }
        final Expression argument = defaultArgument();
        final Fragment range = argument == null ? declared : span(type.fragment(), coordinates.last(argument));
        final var parsed = new Parameter(range, type.name(), written.toString(), name == null ? null : name.nameSpelling(),
            name == null ? NameOrder.ABSENT : new NameOrder(direct.ordinal(), declarationBoundary), normalized.toString(),
            type.base().storage(), type.base().metadataSpelling(), shape,
            CvQualifiers.of(type.base().constQualified(), type.base().volatileQualified()), type.base().typeIdentifier(), argument);
        return captureHeaderKey(parameterAlternative(start, direct, parsed), type);
    }

    private record DefaultTokens(int begin, int end) { }

    private Expression defaultArgument() {
        if (tokens.peek().kind() != Kind.ASSIGN) return null;
        final int start = tokens.position();
        tokens.advance();
        final Expression argument = expression();
        // The enclosing declarator may include a nested function suffix.
        // Its actual child stays in the syntax, but not in type spelling.
        defaultTokens.add(new DefaultTokens(start, tokens.position()));
        return argument;
    }

    private boolean defaultToken(final int ordinal, final int first) {
        for (int index = first; index < defaultTokens.size(); index++) {
            final var excluded = defaultTokens.get(index);
            if (excluded.begin() <= ordinal && ordinal < excluded.end()) return true;
        }
        return false;
    }

    /**
     * Only a bare parenthesized name (possibly with more redundant
     * grouping) is selected by the lexical type-name rule. Asterisk and
     * suffix operators within the group are not reinterpreted here.
     */
    private Parameter parameterAlternative(final int start, final DirectDeclarator direct, final Parameter named) {
        if (recoveringArgument || direct.name() == null || direct.group() == null || !direct.suffixes().isEmpty()) return named;
        for (var group = direct.group(); group != null; group = group.group().orElse(null)) {
            if (!group.operators().isEmpty() || !group.suffixes().isEmpty()) return named;
        }
        final int opening = direct.ordinal() - 1;
        if (tokens.tokenAt(opening).kind() != Kind.LEFT_PAREN
            || tokens.tokenAt(direct.ordinal() + 1).kind() != Kind.RIGHT_PAREN) return named;
        final var cursor = tokens.fork();
        cursor.restore(start);
        final var trial = new CppParser(cursor, false, syntaxInput, false, physicalCommentReports, dataModel);
        trial.abstractParameterOpening = opening;
        try {
            final Parameter typed = trial.parameter();
            if (cursor.position() == tokens.position() && typed.name().isEmpty()
                && !(typed instanceof AmbiguousParameter)
                && java.util.Objects.equals(named.fragment(), typed.fragment())) {
                return new AmbiguousParameter(named.fragment().orElse(null), typed, named);
            }
        } catch (final SyntaxException rejected) {
            // A full alternative must reach the same endpoint without
            // recovery; the original grouped declaration is left intact.
        }
        return named;
    }

    private record ClassDefinition(Kind key, Fragment fragment, int end) { }

    /** Recognize a written class-specifier without publishing a class or parsing its members. */
    private static ClassDefinition classDefinitionAt(final TokenCursor<CppToken> cursor) {
        final var look = cursor.fork();
        while (isQualifier(look.peek().kind()) || isDeclarationSpecifier(look.peek().kind())) look.advance();
        final CppToken first = look.peek();
        if (first.kind() != Kind.CLASS && first.kind() != Kind.STRUCT && first.kind() != Kind.UNION) return null;
        look.advance();
        if (look.peek().kind() == Kind.IDENTIFIER) look.advance();
        if (look.peek().kind() == Kind.COLON) {
            // The base clause is not interpreted. Accept only the recognizable
            // simple base-list tokens before a body, never an arbitrary search
            // for the next brace across declaration boundaries.
            look.advance();
            while (switch (look.peek().kind()) {
                case IDENTIFIER, SCOPE, COMMA, PUBLIC, PROTECTED, PRIVATE, VIRTUAL -> true;
                default -> false;
            }) look.advance();
        }
        if (look.peek().kind() != Kind.LEFT_BRACE) return null; // elaborated type, not a definition
        int depth = 0;
        CppToken last;
        do {
            last = look.peek();
            if (last.kind() == Kind.EOF || last.kind() == Kind.INVALID
                || last.fragment().source() != first.fragment().source()) return null;
            look.advance();
            if (last.kind() == Kind.LEFT_BRACE) depth++;
            else if (last.kind() == Kind.RIGHT_BRACE) depth--;
        } while (depth > 0);
        final Fragment extent = span(first.fragment(), last.fragment());
        // Expanded tokens can have overlapping or non-monotonic physical
        // origins. Keep a real class-key site rather than fabricate a range.
        return new ClassDefinition(first.kind(), extent == null ? first.fragment() : extent, look.position());
    }

    private static SyntaxException forbiddenTypeDefinition(final ClassDefinition definition, final String context) {
        return new SyntaxException("Type definition in a function header", definition.fragment(),
            TYPE_DEFINITION_IN_HEADER, List.of(context, definition.key().name())).withPreciseLocation();
    }

    /** A standalone class or an object declarator is not a forbidden function result. */
    private void rejectReturnDefinition(final boolean member) {
        final var definition = classDefinitionAt(tokens);
        if (definition == null) return;
        final var look = tokens.fork();
        look.restore(definition.end());
        while (isQualifier(look.peek().kind())) look.advance();
        final var trial = new CppParser(look, false, syntaxInput, false, physicalCommentReports, dataModel);
        try {
            final var operators = trial.declaratorOperators(false);
            final var direct = trial.directDeclarator(false, true, member, true);
            if (operators.isEmpty() && direct.group() == null && direct.suffixes().isEmpty()) return;
            final var shape = new ParameterDeclarator(null, operators, direct.group(), direct.suffixes());
            // The actual name-adjacent modifier must be a function suffix.
            // A pointer-to-function object is not a function return declaration.
            if (shape.modifiers().isEmpty() || !(shape.modifiers().getLast() instanceof FunctionSuffix)) return;
            if (switch (look.peek().kind()) {
                case SEMICOLON, LEFT_BRACE, EOF -> false;
                default -> true;
            }) return;
        } catch (final SyntaxException rejected) {
            return; // an unproved return header remains in the existing recovery path
        }
        tokens.restore(look.position());
        throw forbiddenTypeDefinition(definition, "RETURN");
    }

    /**
     * The illegal class body has already been consumed. Finish just its owning
     * declaration, not the next one; braces inside prototype parentheses are
     * not function bodies. No partial callable or class is materialized.
     */
    private Fragment recoverForbiddenHeader(final int start) {
        final CppToken first = tokens.tokenAt(start);
        int nesting = 0;
        int braces = 0;
        for (int i = start; i < tokens.position(); i++) {
            final Kind kind = tokens.tokenAt(i).kind();
            if (kind == Kind.LEFT_BRACE) braces++;
            else if (kind == Kind.RIGHT_BRACE && braces > 0) braces--;
            else if (braces == 0) nesting = updateNesting(nesting, kind);
        }
        boolean body = false;
        while (tokens.peek().kind() != Kind.EOF) {
            final CppToken token = tokens.peek();
            final Kind kind = token.kind();
            if (token.fragment().source() != first.fragment().source()
                || physicalCommentReports && commentMarker(token)) break;
            if (braces == 0) {
                if (kind == Kind.RIGHT_BRACE) break;
                if (kind == Kind.SEMICOLON) {
                    tokens.advance();
                    break;
                }
                if (nesting == 0 && restartsDeclaration()) break;
            }
            tokens.advance();
            if (kind == Kind.LEFT_BRACE) {
                if (braces == 0 && nesting == 0) body = true;
                braces++;
            } else if (kind == Kind.RIGHT_BRACE && braces > 0) {
                if (--braces == 0 && body) break;
            } else if (braces == 0) {
                nesting = updateNesting(nesting, kind);
            }
        }
        return span(first.fragment(), lastTokenFragment());
    }

    /** Parses one shared base sequence in local declarations, function results and parameters. */
    private BaseType baseType() {
        return baseType(false);
    }

    private BaseType baseType(final boolean elaborated) {
        final int start = tokens.position();
        final CppToken first = tokens.peek();
        final var words = new ArrayList<Kind>();
        String named = null;
        boolean constQualified = false;
        boolean volatileQualified = false;
        boolean repeatedQualifier = false;
        StorageClass storage = null;
        boolean typedef = false;
        String invalidDeclaration = null;
        final var baseTokens = new ArrayList<CppToken>();
        final var nonTypeTokens = new ArrayList<CppToken>();
        Identifier typeIdentifier = null;
        String elaboratedKey = null;
        while (isQualifier(tokens.peek().kind()) || isBuiltinType(tokens.peek().kind()) || isDeclarationSpecifier(tokens.peek().kind())
            || named == null && words.isEmpty() && (tokens.peek().kind() == Kind.IDENTIFIER
                || elaborated && (isClassKey(tokens.peek().kind()) || tokens.peek().kind() == Kind.ENUM))) {
            final CppToken token = tokens.advance();
            if (isDeclarationSpecifier(token.kind())) {
                nonTypeTokens.add(token);
                if (token.kind() == Kind.TYPEDEF) {
                    if (typedef) {
                        invalidDeclaration = "duplicateTypedef";
                    }
                    typedef = true;
                } else {
                    if (storage != null) {
                        invalidDeclaration = "multipleStorageClasses";
                    }
                    storage = StorageClass.valueOf(token.kind().name());
                }
                if (typedef && storage != null) {
                    invalidDeclaration = "storageWithTypedef";
                }
                continue;
            }
            baseTokens.add(token);
            switch (token.kind()) {
                case CONST -> {
                    repeatedQualifier |= constQualified;
                    constQualified = true;
                }
                case VOLATILE -> {
                    repeatedQualifier |= volatileQualified;
                    volatileQualified = true;
                }
                case CLASS, STRUCT, UNION, ENUM -> {
                    final CppToken name = require(Kind.IDENTIFIER);
                    baseTokens.add(name);
                    named = name.nameSpelling();
                    elaboratedKey = token.kind().name().toLowerCase(java.util.Locale.ROOT);
                    typeIdentifier = new Identifier(name.fragment(), named,
                        recoveringArgument ? NameOrder.ABSENT : new NameOrder(tokens.position() - 1, null));
                }
                case IDENTIFIER -> {
                    named = token.nameSpelling();
                    typeIdentifier = new Identifier(token.fragment(), named,
                        recoveringArgument ? NameOrder.ABSENT : new NameOrder(tokens.position() - 1, null));
                }
                default -> words.add(token.kind());
            }
        }
        if (tokens.position() == start) {
            throw unexpected("type name");
        }
        final Fragment range = span(first.fragment(), lastTokenFragment());
        final String raw = spell(range, start);
        if (invalidDeclaration != null) {
            throw invalidDeclarationSpecifiers(range, raw, invalidDeclaration);
        }
        if (named == null && words.isEmpty()) {
            throw unexpected("type name");
        }
        final String spelling = nonTypeTokens.isEmpty() ? raw : typeOnlySpelling(baseTokens, nonTypeTokens);
        final String normalized = named != null
            ? words.isEmpty() ? named : null
            : CppBaseTypeSpecifiers.fundamentalName(words).orElse(null);
        if (normalized == null || repeatedQualifier) {
            throw new SyntaxException("Invalid C++03 base type specifiers", range == null ? lastTokenFragment() : range,
                com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_TYPE_SPECIFIERS,
                List.of(spelling, repeatedQualifier ? "duplicateQualifier" : "incompatibleTypeSpecifiers"));
        }
        return new BaseType(normalized, spelling, constQualified, volatileQualified, range, storage, typedef, raw,
            typeIdentifier, elaboratedKey);
    }

    private SyntaxException invalidDeclarationSpecifiers(final Fragment range, final String spelling, final String reason) {
        return new SyntaxException("Invalid C++03 declaration specifiers", range == null ? lastTokenFragment() : range,
            com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_DECLARATION_SPECIFIERS, List.of(spelling, reason));
    }

    private static String typeOnlySpelling(final List<CppToken> typeTokens, final List<CppToken> excluded) {
        final Fragment range = span(typeTokens.getFirst().fragment(), typeTokens.getLast().fragment());
        // A physically interleaved storage token (or a shared macro invocation)
        // prevents one honest base-only source slice. Preserve ordered type tokens
        // instead; the independent full declaration spelling retains the source.
        if (range != null && excluded.stream().noneMatch(token -> {
            final Fragment piece = token.fragment();
            return piece.source() == range.source() && piece.begin().offset() < range.end().offset()
                && range.begin().offset() < piece.end().offset();
        })) {
            return range.source().text(range);
        }
        return String.join(" ", typeTokens.stream().map(CppToken::spelling).toList());
    }

    private WrittenType writtenType() {
        return writtenType(false);
    }

    private WrittenType writtenType(final boolean elaboratedHeader) {
        final int firstIndex = tokens.position();
        final CppToken first = tokens.peek();
        final BaseType base = baseType(elaboratedHeader);
        final int afterBase = tokens.position();
        final var normalized = new StringBuilder(base.name());
        if (base.constQualified()) {
            normalized.append(" const");
        }
        if (base.volatileQualified()) {
            normalized.append(" volatile");
        }
        final var pointers = new ArrayList<PointerSpecifier>();
        while (tokens.peek().kind() == Kind.STAR) {
            final WrittenPointer pointer = writtenPointer();
            pointers.add(new PointerSpecifier(pointer.fragment(), pointer.qualifiers()));
            normalized.append(" *");
            if (pointer.qualifiers().isConst()) {
                normalized.append(" const");
            }
            if (pointer.qualifiers().isVolatile()) {
                normalized.append(" volatile");
            }
        }
        final Fragment range = span(first.fragment(), lastTokenFragment());
        // Keep physical spelling separate from the actual expanded token sequence.
        final String written;
        if (base.metadataSpelling() == null) {
            written = spell(range, firstIndex);
        } else if (afterBase == tokens.position()) {
            written = base.spelling();
        } else {
            final Fragment pointerRange = span(tokens.tokenAt(afterBase).fragment(), lastTokenFragment());
            // A single macro can supply both storage and a pointer operator.
            // In that case the raw invocation cannot truthfully spell only the pointer.
            final Fragment shared = base.fragment();
            final boolean overlap = pointerRange != null && shared != null && pointerRange.source() == shared.source()
                && pointerRange.begin().offset() < shared.end().offset() && shared.begin().offset() < pointerRange.end().offset();
            written = base.spelling() + " " + spell(overlap ? null : pointerRange, afterBase);
        }
        return new WrittenType(base.name(), written, normalized.toString(), range, base, firstIndex, afterBase, List.copyOf(pointers));
    }

    private record WrittenPointer(Fragment fragment, CvQualifiers qualifiers) {
    }

    /** Consumes the cv-qualifier sequence belonging to one star, in written order. */
    private WrittenPointer writtenPointer() {
        final int start = tokens.position();
        final CppToken star = require(Kind.STAR);
        CvQualifiers qualifiers = CvQualifiers.NONE;
        boolean repeated = false;
        while (isQualifier(tokens.peek().kind())) {
            final Kind token = tokens.advance().kind();
            final CvQualifiers item = token == Kind.CONST ? CvQualifiers.CONST : CvQualifiers.VOLATILE;
            repeated |= qualifiers.includes(item);
            qualifiers = qualifiers.union(item);
        }
        final Fragment range = span(star.fragment(), lastTokenFragment());
        if (repeated) {
            throw new SyntaxException("Invalid C++03 pointer qualifiers", range == null ? lastTokenFragment() : range,
                com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_TYPE_SPECIFIERS,
                List.of(spell(range, start), "duplicateQualifier"));
        }
        return new WrittenPointer(range, qualifiers);
    }

    private static boolean isQualifier(final Kind kind) {
        return kind == Kind.CONST || kind == Kind.VOLATILE;
    }

    private static boolean isDeclarationSpecifier(final Kind kind) {
        return switch (kind) {
            case AUTO, REGISTER, STATIC, EXTERN, MUTABLE, TYPEDEF -> true;
            default -> false;
        };
    }

    private record BaseType(String name, String spelling, boolean constQualified, boolean volatileQualified,
                            Fragment fragment, StorageClass storage, boolean typedef, String declSpecifierSpelling,
                            Identifier typeIdentifier, String elaboratedKey) {
        String metadataSpelling() {
            return storage != null || typedef ? declSpecifierSpelling : null;
        }
    }

    /** The immutable written header, before binding names or interpreting types. */
    public record FunctionHeader(Fragment fragment, String name, String returnType, List<Parameter> parameters,
                                 boolean methodConst, String normalizedReturnType, StorageClass storage, String declSpecifierSpelling, FunctionSuffix suffix) {

        public FunctionHeader(final Fragment fragment, final String name, final String returnType,
                              final List<Parameter> parameters, final boolean methodConst) {
            this(fragment, name, returnType, parameters, methodConst, returnType, null, null);
        }

        public FunctionHeader(final Fragment fragment, final String name, final String returnType,
                              final List<Parameter> parameters, final boolean methodConst, final String normalizedReturnType) {
            this(fragment, name, returnType, parameters, methodConst, normalizedReturnType, null, null);
        }

        public FunctionHeader(final Fragment fragment, final String name, final String returnType,
                              final List<Parameter> parameters, final boolean methodConst, final String normalizedReturnType,
                              final StorageClass storage, final String declSpecifierSpelling) {
            this(fragment, name, returnType, parameters, methodConst, normalizedReturnType, storage, declSpecifierSpelling, null);
        }

        public FunctionHeader {
            Objects.requireNonNull(name, "name");
            if ((returnType == null) != (normalizedReturnType == null)) {
                throw new IllegalArgumentException("Inconsistent simple result spelling");
            }
            parameters = List.copyOf(parameters);
            if (suffix != null && !parameters.equals(suffix.parameters())) {
                throw new IllegalArgumentException("Inconsistent parameter projection");
            }
        }
    }

    private record WrittenType(String name, String spelling, String normalized, Fragment fragment, BaseType base,
                               int firstIndex, int afterBase, List<PointerSpecifier> pointers) {
    }

    private Block block() {
        final CppToken start = require(Kind.LEFT_BRACE);
        final var statements = new ArrayList<Statement>();
        while (tokens.peek().kind() != Kind.RIGHT_BRACE && tokens.peek().kind() != Kind.EOF) {
            statements.add(statement(false, true));
        }
        final CppToken end;
        if (recovering && tokens.peek().kind() == Kind.EOF) {
            end = tokens.peek();
            // Several unclosed blocks can reach the same EOF. Report the first cause only.
            if (!reportedEndOfInput) {
                statements.add(new ErrorStatement(insertion(end), EXPECTED_TOKEN,
                    List.of(Kind.RIGHT_BRACE.name(), Kind.EOF.name())));
                reportedEndOfInput = true;
            }
        } else {
            end = require(Kind.RIGHT_BRACE);
        }
        return new Block(span(start.fragment(), end.fragment()), statements);
    }

    private Statement statement(final boolean preserveElse) {
        return statement(preserveElse, false);
    }

    private Statement statement(final boolean preserveElse, final boolean elaborated) {
        final int start = tokens.position();
        try {
            return switch (tokens.peek().kind()) {
                case ASM -> asmDeclaration();
                case LEFT_BRACE -> block();
                case RETURN -> returnStatement();
                case IF -> ifStatement(preserveElse);
                case FOR -> forStatement(preserveElse);
                case WHILE -> whileStatement(preserveElse);
                case SWITCH -> switchStatement(preserveElse);
                case CASE, DEFAULT -> switchLabel(preserveElse);
                case CONTINUE -> continueStatement();
                default -> declarationOrExpression(elaborated);
            };
        } catch (final SyntaxException failure) {
            if (!recovering) {
                throw failure;
            }
            if (tokens.tokenAt(start).kind() == Kind.ASM) {
                return new ErrorStatement(recoverAsm(start), failure.code, failure.parameters, new ErrorLocation(failure.fragment));
            }
            if (failure.code.equals(TYPE_DEFINITION_IN_HEADER)) {
                return new ErrorStatement(recoverForbiddenHeader(start), failure.code, failure.parameters, new ErrorLocation(failure.fragment));
            }
            return recoverStatement(start, preserveElse, failure);
        }
    }

    private AsmDeclaration asmDeclaration() {
        final CppToken first = require(Kind.ASM);
        require(Kind.LEFT_PAREN);
        if (tokens.peek().kind() == Kind.WIDE_STRING_LITERAL) {
            throw new SyntaxException("The asm profile requires a narrow string", tokens.peek().fragment(),
                "syntax.unsupportedAsmOperand", List.of("wideString"));
        }
        if (tokens.peek().kind() != Kind.STRING_LITERAL) {
            throw unexpected(Kind.STRING_LITERAL.name());
        }
        final Expression expression = stringLiteral(false);
        if (expression instanceof ErrorExpression error) {
            throw new SyntaxException("Invalid asm string", error.fragment().orElse(first.fragment()),
                error.code(), error.parameters());
        }
        require(Kind.RIGHT_PAREN);
        final CppToken end = require(Kind.SEMICOLON);
        return new AsmDeclaration(span(first.fragment(), end.fragment()), (StringLiteral) expression);
    }

    /** A standard asm has no nested statement; its semicolon bounds even a missing parenthesis. */
    private Fragment recoverAsm(final int start) {
        final CppToken first = tokens.tokenAt(start);
        int nesting = 0;
        for (int index = start; index < tokens.position(); index++) {
            nesting = updateNesting(nesting, tokens.tokenAt(index).kind());
        }
        while (true) {
            final CppToken token = tokens.peek();
            final Kind kind = token.kind();
            if (kind == Kind.EOF || kind == Kind.RIGHT_BRACE || kind == Kind.ELSE
                || token.fragment().source() != first.fragment().source()
                || physicalCommentReports && commentMarker(token)) {
                break;
            }
            if (kind == Kind.SEMICOLON) {
                tokens.advance();
                break;
            }
            // A new well-formed declaration/statement must not be consumed by a missing terminator.
            if (nesting == 0 && (kind == Kind.ASM || kind == Kind.CLASS || kind == Kind.RETURN || kind == Kind.IF
                || kind == Kind.FOR || kind == Kind.WHILE || kind == Kind.SWITCH || kind == Kind.CASE || kind == Kind.DEFAULT
                || kind == Kind.CONTINUE || kind == Kind.LEFT_BRACE
                || isBuiltinType(kind) || restartsDeclaration())) {
                break;
            }
            nesting = updateNesting(nesting, tokens.advance().kind());
        }
        if (tokens.peek().kind() == Kind.EOF) {
            reportedEndOfInput = true;
        }
        return span(first.fragment(), tokens.tokenAt(tokens.position() - 1).fragment());
    }

    private ErrorStatement recoverStatement(final int start, final boolean preserveElse,
                                            final SyntaxException failure) {
        int nesting = 0;
        for (int cursor = start; cursor < tokens.position(); cursor++) {
            nesting = updateNesting(nesting, tokens.tokenAt(cursor).kind());
        }

        final Kind initial = tokens.tokenAt(start).kind();
        final boolean groupedDeclaration = failure.grouping && initial != Kind.FOR && initial != Kind.IF && initial != Kind.WHILE && initial != Kind.SWITCH;
        if (groupedDeclaration) {
            // These unmatched parentheses belong to the direct declarator, not an
            // enclosing expression or control header. Its semicolon is a safe boundary.
            nesting = 0;
        }
        final boolean reserved = failure.code.equals("syntax.reservedIdentifier");
        // A reserved word used as a declarator followed by its own punctuation is not
        // the beginning of a new control statement (e.g. "int if;").
        if (reserved && tokens.peek().fragment().equals(failure.fragment)
            && !(preserveElse && tokens.peek().kind() == Kind.ELSE)
            && (tokens.peek(1).kind() == Kind.SEMICOLON || tokens.peek(1).kind() == Kind.ASSIGN
                || tokens.peek(1).kind() == Kind.COMMA)) {
            tokens.advance();
        }
        boolean terminated = false;
        // A closing brace or owned else is never recovery text. Semicolons in
        // a broken header are not statement boundaries while delimiters are open.
        while (true) {
            final Kind kind = tokens.peek().kind();
            if (kind == Kind.EOF || kind == Kind.RIGHT_BRACE || preserveElse && kind == Kind.ELSE) {
                break;
            }
            if (tokens.position() > start && (restartsStatement(kind, nesting)
                || groupedDeclaration && startsNextGroupedDeclaration())) {
                break;
            }
            if (kind == Kind.SEMICOLON && nesting == 0) {
                tokens.advance();
                terminated = true;
                break;
            }
            nesting = updateNesting(nesting, tokens.advance().kind());
        }

        if (initial == Kind.SWITCH && tokens.peek().kind() == Kind.LEFT_BRACE) {
            // A damaged switch header cannot own a recovered Switch node.
            // Consume only its adjacent balanced braced body, otherwise its
            // written labels would be incorrectly diagnosed as outside a switch.
            int braces = 0;
            do {
                final Kind kind = tokens.advance().kind();
                if (kind == Kind.LEFT_BRACE) braces++;
                else if (kind == Kind.RIGHT_BRACE) braces--;
            } while (braces > 0 && tokens.peek().kind() != Kind.EOF);
            terminated = braces == 0;
        }
        if (!terminated && tokens.peek().kind() == Kind.EOF) {
            reportedEndOfInput = true;
        }
        final CppToken first = tokens.tokenAt(start);
        // Only boundaries can make this range empty, and their caller owns the next action.
        final Fragment range = tokens.position() == start ? insertion(first)
            : span(first.fragment(), tokens.tokenAt(tokens.position() - 1).fragment());
        // Keep a comment's primary range exact, even if recovery discarded a prefix
        // (for instance, a partial return expression before the comment).
        if (failure.code.equals(com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_TYPE_SPECIFIERS)
            || failure.code.equals(com.kniazkov.cpg.analysis.DiagnosticCodes.INVALID_DECLARATION_SPECIFIERS)
            || failure.code.equals(com.kniazkov.cpg.analysis.DiagnosticCodes.QUALIFIED_REFERENCE)
            || groupedDeclaration || failure.preciseLocation) {
            // As with recovered unit declarations, keep both the whole discarded
            // statement and the exact offending base-specifier sequence.
            return new ErrorStatement(range, failure.code, failure.parameters, new ErrorLocation(failure.fragment));
        }
        return new ErrorStatement(failure.code.equals(LEXICAL_ERROR) || reserved || failure.code.equals("lexical.invalidIdentifier") ? failure.fragment : range, failure.code, failure.parameters);
    }

    private static boolean commentMarker(final CppToken token) {
        return token.kind() == Kind.INVALID && token.spelling().isEmpty();
    }

    private static boolean commentFailure(final SyntaxException failure) {
        return failure.code.equals(LEXICAL_ERROR)
            && failure.parameters.equals(List.of(CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT.name()));
    }

    private static int updateNesting(final int nesting, final Kind kind) {
        return switch (kind) {
            case LEFT_PAREN, LEFT_BRACKET -> nesting + 1;
            case RIGHT_PAREN, RIGHT_BRACKET -> Math.max(0, nesting - 1);
            default -> nesting;
        };
    }

    private static boolean restartsStatement(final Kind kind, final int nesting) {
        return switch (kind) {
            case LEFT_BRACE, RETURN, IF, FOR, WHILE, SWITCH, CASE, DEFAULT, CONTINUE -> true;
            default -> nesting == 0 && (isBuiltinType(kind) || isQualifier(kind) || isDeclarationSpecifier(kind));
        };
    }

    private ExpressionStatement expressionStatement() {
        final CppToken start = tokens.peek();
        final Expression value = start.kind() == Kind.SEMICOLON ? null : expression();
        final CppToken end = require(Kind.SEMICOLON);
        return new ExpressionStatement(span(start.fragment(), end.fragment()), value);
    }

    private If ifStatement(final boolean preserveElse) {
        final CppToken start = require(Kind.IF);
        require(Kind.LEFT_PAREN);
        final Node condition = controlCondition(Kind.RIGHT_PAREN);
        require(Kind.RIGHT_PAREN);
        // A nested if parses its own else before returning as this branch.
        // This attaches an else to the nearest unmatched if without moving tokens back.
        final Statement thenBranch = statement(true);
        final Statement elseBranch;
        if (tokens.peek().kind() == Kind.ELSE) {
            tokens.advance();
            elseBranch = statement(preserveElse);
        } else {
            elseBranch = null;
        }
        final Fragment range = span(start.fragment(), lastTokenFragment());
        if (condition instanceof AmbiguousCondition ambiguity) {
            return If.withAmbiguity(range, ambiguity, thenBranch, elseBranch);
        }
        return condition instanceof Declaration declaration
            ? If.withDeclaration(range, declaration, thenBranch, elseBranch)
            : new If(range, (Expression) condition, thenBranch, elseBranch);
    }

    private For forStatement(final boolean preserveElse) {
        final CppToken start = require(Kind.FOR);
        require(Kind.LEFT_PAREN);
        final Statement initializer;
        if (tokens.peek().kind() == Kind.SEMICOLON) {
            tokens.advance();
            initializer = null;
        } else {
            // The initializer owns the first semicolon, unlike the condition or step.
            initializer = declarationOrExpression(false);
        }
        final Node condition = tokens.peek().kind() == Kind.SEMICOLON ? null : controlCondition(Kind.SEMICOLON);
        require(Kind.SEMICOLON);
        final Expression step = tokens.peek().kind() == Kind.RIGHT_PAREN ? null : expression();
        require(Kind.RIGHT_PAREN);
        final Statement body = statement(preserveElse);
        final Fragment range = span(start.fragment(), lastTokenFragment());
        if (condition instanceof AmbiguousCondition ambiguity) {
            return For.withAmbiguity(range, initializer, ambiguity, step, body);
        }
        return condition instanceof Declaration declaration
            ? For.withDeclaration(range, initializer, declaration, step, body)
            : new For(range, initializer, (Expression) condition, step, body);
    }

    private While whileStatement(final boolean preserveElse) {
        final CppToken start = require(Kind.WHILE);
        require(Kind.LEFT_PAREN);
        final Node condition = controlCondition(Kind.RIGHT_PAREN);
        require(Kind.RIGHT_PAREN);
        final Statement body = statement(preserveElse);
        final Fragment range = span(start.fragment(), lastTokenFragment());
        if (condition instanceof AmbiguousCondition ambiguity) {
            return While.withAmbiguity(range, ambiguity, body);
        }
        return condition instanceof Declaration declaration
            ? While.withDeclaration(range, declaration, body)
            : new While(range, (Expression) condition, body);
    }

    private Switch switchStatement(final boolean preserveElse) {
        final CppToken start = require(Kind.SWITCH);
        require(Kind.LEFT_PAREN);
        final Node condition = controlCondition(Kind.RIGHT_PAREN);
        require(Kind.RIGHT_PAREN);
        final Statement body;
        switchDepth++;
        try {
            body = statement(preserveElse);
        } finally {
            switchDepth--;
        }
        final Fragment range = span(start.fragment(), lastTokenFragment());
        if (condition instanceof AmbiguousCondition ambiguity) {
            return Switch.withAmbiguity(range, ambiguity, body);
        }
        return condition instanceof Declaration declaration
            ? Switch.withDeclaration(range, declaration, body)
            : new Switch(range, (Expression) condition, body);
    }

    private Statement switchLabel(final boolean preserveElse) {
        final var starts = new ArrayList<CppToken>();
        final var values = new ArrayList<Expression>();
        // A chain of written labels is represented without recursive parser calls.
        while (tokens.peek().kind() == Kind.CASE || tokens.peek().kind() == Kind.DEFAULT) {
            final CppToken start = tokens.advance();
            if (switchDepth == 0) {
                throw new SyntaxException("Switch label outside switch", start.fragment(),
                    com.kniazkov.cpg.analysis.DiagnosticCodes.LABEL_OUTSIDE_SWITCH, List.of(start.kind().name())).withPreciseLocation();
            }
            starts.add(start);
            values.add(start.kind() == Kind.CASE ? expression() : null);
            if (tokens.peek().kind() != Kind.COLON) {
                throw unexpected(Kind.COLON.name()).withPreciseLocation();
            }
            require(Kind.COLON);
        }
        Statement body = statement(preserveElse);
        final Fragment end = lastTokenFragment();
        for (int index = starts.size() - 1; index >= 0; index--) {
            final CppToken start = starts.get(index);
            final Fragment range = span(start.fragment(), end);
            body = start.kind() == Kind.CASE ? new CaseLabel(range, values.get(index), body)
                : new DefaultLabel(range, body);
        }
        return body;
    }

    /** A declaration-condition has one initialized declarator and no statement semicolon. */
    private Node controlCondition(final Kind delimiter) {
        final Kind first = tokens.peek().kind();
        final Kind next = tokens.peek(1).kind();
        if (first == Kind.IDENTIFIER && next == Kind.STAR) {
            final Candidate<Declaration> declared = probe(parser -> parser.declarationCondition(delimiter));
            final Candidate<Expression> evaluated = probe(parser -> parser.expressionCondition(delimiter));
            if (declared != null && evaluated != null) {
                if (declared.end() != evaluated.end()) {
                    throw new IllegalStateException("Tentative conditions cover different token ranges");
                }
                tokens.restore(declared.end());
                return new AmbiguousCondition(declared.node().fragment().orElse(null), declared.node(), evaluated.node());
            }
            if (declared != null) {
                tokens.restore(declared.end());
                return declared.node();
            }
            if (evaluated != null) {
                tokens.restore(evaluated.end());
                return evaluated.node();
            }
            // Only the committed parse may recover. No missing initializer is invented.
            return expression();
        }
        if (!isBuiltinType(first) && !isQualifier(first) && !isDeclarationSpecifier(first)
            && !(first == Kind.IDENTIFIER && (next == Kind.IDENTIFIER || isQualifier(next)))) {
            return expression();
        }
        return declarationCondition(delimiter);
    }

    private Expression expressionCondition(final Kind delimiter) {
        final Expression value = expression();
        if (tokens.peek().kind() != delimiter) {
            throw unexpected(delimiter.name()).withPreciseLocation();
        }
        return value;
    }

    private Declaration declarationCondition(final Kind delimiter) {
        final CppToken start = tokens.peek();
        final BaseType base = baseType();
        if (base.typedef() || base.storage() != null) {
            throw invalidDeclarationSpecifiers(base.fragment(), base.declSpecifierSpelling(), "conditionSpecifier");
        }
        final Declarator item = declarator();
        if (item.initializer().isEmpty()) {
            throw unexpected(Kind.ASSIGN.name()).withPreciseLocation();
        }
        if (tokens.peek().kind() != delimiter) {
            throw unexpected(delimiter.name()).withPreciseLocation();
        }
        if (item.modifiers().stream().anyMatch(ArraySpecifier.class::isInstance)) {
            throw new SyntaxException("Array declarator is not a condition", item.fragment().orElse(start.fragment()),
                "syntax.invalidConditionDeclaration", List.of("array")).withPreciseLocation();
        }
        return new Declaration(span(start.fragment(), lastTokenFragment()), base.name(), base.spelling(),
            base.constQualified(), base.volatileQualified(), false, List.of(item), null, null, base.typeIdentifier());
    }

    private Continue continueStatement() {
        final CppToken start = require(Kind.CONTINUE);
        final CppToken end = require(Kind.SEMICOLON);
        return new Continue(span(start.fragment(), end.fragment()));
    }

    private Statement declarationOrExpression(final boolean elaborated) {
        rejectReturnDefinition(false);
        if (elaborated) {
            final Node anonymous=inlineClassDeclaration(true);
            if (anonymous!=null) return (Statement)anonymous;
        }
        if (elaborated && localNamedClassStart()) return classDeclaration(true);
        if (elaborated && elaboratedObjectStart()) return declaration(false, true);
        final var rejected = rejectedAliasHeader();
        if (rejected != null) {
            return new ErrorStatement(rejected.extent(), EXPECTED_TOKEN, List.of(Kind.SEMICOLON.name(), Kind.LEFT_BRACE.name()),
                new ErrorLocation(rejected.open()), rejected.header());
        }
        // A complete recursive function header followed by a braced definition is
        // forbidden in a block. Probe strictly, never consume a following sibling.
        // If the same tokens also form an expression statement, retain the old
        // name-dependent ambiguity instead of guessing a declaration.
        if (restartsDeclaration() || functionStart(false)) {
            final var tentative = new CppParser(tokens.fork(), false, syntaxInput, false, physicalCommentReports, dataModel);
            try {
                tentative.parsedHeader(false);
                if (tentative.tokens.peek().kind() == Kind.SEMICOLON) {
                    final Candidate<ExpressionStatement> evaluated = probe(CppParser::expressionStatement);
                    final Function declared = function(false);
                    if (evaluated == null) return declared;
                    if (tokens.position() != evaluated.end()) {
                        throw new IllegalStateException("Tentative function and expression cover different ranges");
                    }
                    return new AmbiguousStatement(declared.fragment().orElse(null), declared, evaluated.node());
                }
                if (tentative.tokens.peek().kind() == Kind.LEFT_BRACE) {
                    final Fragment spot = tentative.tokens.peek().fragment();
                    final var failure = new SyntaxException("Function definition inside a block", spot,
                        "syntax.blockFunctionDefinition", List.of()).withPreciseLocation();
                    if (!recovering) throw failure;
                    int braces = 0;
                    do {
                        final CppToken token = tentative.tokens.peek();
                        if (token.kind() == Kind.EOF || token.fragment().source() != spot.source()) break;
                        final Kind kind = tentative.tokens.advance().kind();
                        if (kind == Kind.LEFT_BRACE) braces++;
                        else if (kind == Kind.RIGHT_BRACE) braces--;
                    } while (braces > 0);
                    if (braces == 0) {
                        final Fragment begin = tokens.peek().fragment();
                        tokens.restore(tentative.tokens.position());
                        return new ErrorStatement(span(begin, lastTokenFragment()), failure.code,
                            failure.parameters, new ErrorLocation(spot));
                    }
                }
            } catch (final SyntaxException failure) {
                if (failure.code.equals("syntax.blockFunctionDefinition")) throw failure;
                if (failure.code.equals(TYPE_DEFINITION_IN_HEADER)) {
                    tokens.restore(tentative.tokens.position());
                    throw failure;
                }
                // Not a complete function header; keep existing statement grammar.
            }
        }
        final Kind first = tokens.peek().kind();
        final Kind next = tokens.peek(1).kind();
        if (first == Kind.IDENTIFIER && next == Kind.STAR) {
            final Candidate<Declaration> declared = probe(CppParser::declaration);
            final Candidate<ExpressionStatement> evaluated = probe(CppParser::expressionStatement);
            if (declared != null && evaluated != null) {
                // Both candidates begin at the original cursor and must end after
                // the same semicolon. Only the committed cursor moves.
                if (declared.end() != evaluated.end()) {
                    throw new IllegalStateException("Tentative statements cover different token ranges");
                }
                tokens.restore(declared.end());
                return new AmbiguousStatement(declared.node().fragment().orElse(null),
                    declared.node(), evaluated.node());
            }
            if (declared != null) {
                tokens.restore(declared.end());
                return declared.node();
            }
            if (evaluated != null) {
                tokens.restore(evaluated.end());
                return evaluated.node();
            }
            // If neither strict probe succeeds, only this committed parse may recover.
            return expressionStatement();
        }
        if (isBuiltinType(first) || isQualifier(first) || isDeclarationSpecifier(first)
            || first == Kind.IDENTIFIER && (next == Kind.IDENTIFIER || isQualifier(next) || isDeclarationSpecifier(next))) {
            return declaration();
        }
        return expressionStatement();
    }

    private <T extends Node> Candidate<T> probe(final Trial<T> trial) {
        // Forking shares immutable tokens, not cursor position or parser state.
        // A strict probe cannot turn an invalid parse into a competing recovery node.
        final var tentative = new CppParser(tokens.fork(), false, syntaxInput, false, physicalCommentReports, dataModel);
        try {
            final T node = trial.parse(tentative);
            return new Candidate<>(node, tentative.tokens.position());
        } catch (final SyntaxException rejected) {
            return null;
        }
    }

    @FunctionalInterface
    private interface Trial<T extends Node> {

        T parse(CppParser parser);
    }

    private record Candidate<T extends Node>(T node, int end) {
    }

    private record RejectedHeader(RejectedAliasHeader header, Fragment extent, Fragment open) { }

    /**
     * Only the unambiguous two-name, balanced-brace shape is retained here.
     * The parser has no type environment: the same generic error is emitted
     * for unknown or object names, and no function body is constructed.
     */
    private RejectedHeader rejectedAliasHeader() {
        if (!recovering || tokens.peek().kind() != Kind.IDENTIFIER || tokens.peek(1).kind() != Kind.IDENTIFIER
            || tokens.peek(2).kind() != Kind.LEFT_BRACE) return null;
        final var look = tokens.fork();
        final int ordinal = look.position();
        final var type = look.advance();
        final var name = look.advance();
        final var open = look.peek();
        int depth = 0;
        CppToken close;
        do {
            close = look.peek();
            if (close.kind() == Kind.EOF || close.fragment().source() != open.fragment().source()
                || physicalCommentReports && commentMarker(close)) return null;
            look.advance();
            if (close.kind() == Kind.LEFT_BRACE) depth++;
            else if (close.kind() == Kind.RIGHT_BRACE) depth--;
        } while (depth > 0);
        final Fragment body = span(open.fragment(), close.fragment());
        // A following terminator can belong to the malformed declaration,
        // but never absorb the next independent declaration or statement.
        final Fragment end = look.peek().kind() == Kind.SEMICOLON
            && look.peek().fragment().source() == open.fragment().source() ? look.advance().fragment() : close.fragment();
        final Fragment extent = span(type.fragment(), end);
        if (body == null || extent == null) return null;
        tokens.restore(look.position());
        return new RejectedHeader(new RejectedAliasHeader(body,
            new Identifier(type.fragment(), type.nameSpelling(), new NameOrder(ordinal, null)),
            new Identifier(name.fragment(), name.nameSpelling(), new NameOrder(ordinal + 1, null))), extent, open.fragment());
    }

    private static ErrorDeclaration rejectedDeclaration(final RejectedHeader rejected, final boolean unit) {
        return new ErrorDeclaration(rejected.extent(), EXPECTED_TOKEN,
            List.of(unit ? "COMMA or SEMICOLON" : Kind.SEMICOLON.name(), Kind.LEFT_BRACE.name()),
            new ErrorLocation(rejected.open()), rejected.header());
    }

    private Declaration declaration() {
        return declaration(false);
    }

    /** The new unit-scope path keeps damaged init-declarator slots alongside its valid siblings. */
    private Node topLevelDeclaration() {
        return topLevelDeclaration(false);
    }

    private Node topLevelDeclaration(final boolean elaborated) {
        final Declaration declaration = declaration(recovering, elaborated);
        if (declaration.initDeclarators().size() == 1 && declaration.initDeclarators().getFirst() instanceof ErrorDeclarator error) {
            // With no valid sibling the entire declaration is damaged, as in the
            // previous unit-recovery contract (e.g. "const x;").
            return new ErrorDeclaration(declaration.fragment().orElse(null), error.code(), error.parameters(),
                error.diagnosticFragment().map(ErrorLocation::new).orElse(null));
        }
        return declaration;
    }

    private Declaration declaration(final boolean recoverElements) {
        return declaration(recoverElements, false);
    }

    private Declaration declaration(final boolean recoverElements, final boolean elaborated) {
        final CppToken first = tokens.peek();
        final BaseType base = baseType(elaborated);

        final var declarators = new ArrayList<Node>();
        declarators.add(recoverElements ? recoverableDeclarator() : declarator());
        while (tokens.peek().kind() == Kind.COMMA) {
            tokens.advance();
            declarators.add(recoverElements ? recoverableDeclarator() : declarator());
        }
        if (base.elaboratedKey() != null) {
            // A mixed list cannot silently turn an unsupported function or grouped
            // declarator into an object after recognizing its first direct name.
            for (final Node item : declarators) {
                if (item instanceof Declarator actual && (actual.group().isPresent()
                    || actual.modifiers().stream().anyMatch(modifier -> !(modifier instanceof PointerSpecifier)))) {
                    throw unexpected("ordinary object declarator").withPreciseLocation();
                }
            }
        }
        final CppToken end = require(Kind.SEMICOLON);
        return new Declaration(span(first.fragment(), end.fragment()), base.name(), base.spelling(),
            base.constQualified(), base.volatileQualified(), base.typedef(), declarators, base.storage(),
            base.metadataSpelling(), base.typeIdentifier(), base.elaboratedKey());
    }

    /** A delimiter belongs to the list, never to its failed element. */
    private Node recoverableDeclarator() {
        final int start = tokens.position();
        try {
            final Declarator item = declarator();
            if (tokens.peek().kind() != Kind.COMMA && tokens.peek().kind() != Kind.SEMICOLON) {
                throw unexpected("COMMA or SEMICOLON");
            }
            return item;
        } catch (final SyntaxException failure) {
            if (commentFailure(failure)) {
                // The unit owns the physical comment marker/report, not this slot.
                throw failure;
            }
            if (failure.grouping && startsNextGroupedDeclaration()) {
                // No terminator was written: preserve the original missing ')' report,
                // allowing unit recovery to stop before the next complete declaration.
                throw failure;
            }
            return recoverInitDeclarator(start, failure);
        }
    }

    private ErrorDeclarator recoverInitDeclarator(final int start, final SyntaxException failure) {
        final CppToken first = tokens.tokenAt(start);
        int nesting = 0;
        int braces = 0;
        for (int index = start; index < tokens.position(); index++) {
            final Kind kind = tokens.tokenAt(index).kind();
            nesting = updateNesting(nesting, kind);
            if (kind == Kind.LEFT_BRACE) {
                braces++;
            } else if (kind == Kind.RIGHT_BRACE && braces > 0) {
                braces--;
            }
        }
        while (true) {
            final CppToken token = tokens.peek();
            final Kind kind = token.kind();
            if (kind == Kind.EOF || braces == 0 && (kind == Kind.RIGHT_BRACE || kind == Kind.SEMICOLON
                || nesting == 0 && kind == Kind.COMMA)
                || braces == 0 && nesting == 0 && restartsDeclaration()
                || tokens.position() > start && (token.fragment().source() != first.fragment().source()
                    || physicalCommentReports && commentMarker(token))) {
                break;
            }
            tokens.advance();
            nesting = updateNesting(nesting, kind);
            if (kind == Kind.LEFT_BRACE) {
                braces++;
            } else if (kind == Kind.RIGHT_BRACE && braces > 0) {
                braces--;
            }
        }
        // A missing slot has no written tokens: the following comma/semicolon is
        // a precise failure site and will be consumed by the enclosing list.
        final Fragment range = tokens.position() == start ? insertion(first)
            : span(first.fragment(), tokens.tokenAt(tokens.position() - 1).fragment());
        return new ErrorDeclarator(range, failure.code, failure.parameters,
            failure.fragment == null ? null : new ErrorLocation(failure.fragment));
    }

    private Declarator declarator() {
        final CppToken start = tokens.peek();
        final List<DeclaratorOperator> outer = declaratorOperators(false);
        final DirectDeclarator direct = directDeclarator(false, true);
        final Fragment directEnd = lastTokenFragment();
        final Expression initializer;
        if (tokens.peek().kind() == Kind.ASSIGN) {
            // This '=' introduces a child, not an assignment expression targeting the declarator.
            tokens.advance();
            initializer = expression();
        } else {
            initializer = null;
        }
        final Fragment end = initializer == null ? directEnd : coordinates.last(initializer);
        return new Declarator(span(start.fragment(), end), direct.name().nameSpelling(), outer, direct.group(), direct.suffixes(),
            initializer, new NameOrder(direct.ordinal(), direct.boundary()));
    }

    private DirectDeclarator directDeclarator(final boolean optionalName, final boolean allowName) {
        return directDeclarator(optionalName, allowName, false, false);
    }

    private DirectDeclarator directDeclarator(final boolean optionalName, final boolean allowName,
                                             final boolean member, final boolean requiredClause) {
        final var levels = new ArrayList<DeclaratorLevel>();
        // Read the recursive direct-declarator chain iteratively, so deeply nested
        // source does not consume one Java stack frame per parenthesis.
        while (tokens.peek().kind() == Kind.LEFT_PAREN && !startsAbstractFunctionSuffix(optionalName, allowName)) {
            final CppToken open = tokens.advance();
            levels.add(new DeclaratorLevel(open, declaratorOperators(true)));
        }
        final int ordinal = tokens.position();
        final CppToken name;
        try {
            name = optionalName && tokens.peek().kind() != Kind.IDENTIFIER ? null : require(Kind.IDENTIFIER);
        } catch (final SyntaxException failure) {
            if (!levels.isEmpty() && failure.code.equals("expectedToken")) {
                // An incomplete group may lack the declarator-id as well as ')'.
                throw failure.inGrouping();
            }
            throw failure;
        }
        final int nameBoundary = tokens.position();
        ParenthesizedDeclarator group = null;
        WrittenSuffixes written = declaratorSuffixes(member, requiredClause);
        List<DeclaratorSuffix> suffixes = written.suffixes();
        FunctionSuffix qualified = written.qualifiedClause();
        boolean hasSuffix = !suffixes.isEmpty();
        if (optionalName && name == null && !levels.isEmpty() && suffixes.isEmpty()
            && levels.getLast().operators().isEmpty()) {
            // A group must enclose a declarator. An empty pair has already
            // been recognized as a function suffix, not as a group.
            throw unexpected("abstract declarator").inGrouping();
        }
        for (int index = levels.size() - 1; index >= 0; index--) {
            final DeclaratorLevel level = levels.get(index);
            final CppToken close;
            try {
                close = require(Kind.RIGHT_PAREN);
            } catch (final SyntaxException failure) {
                // Only a missing direct-declarator closing delimiter changes recovery.
                // Physical lexical diagnostics retain their existing contracts.
                if (failure.code.equals("expectedToken")) {
                    throw failure.inGrouping();
                }
                throw failure;
            }
            group = new ParenthesizedDeclarator(span(level.open().fragment(), close.fragment()), level.operators(), group, suffixes);
            written = declaratorSuffixes(member, requiredClause);
            suffixes = written.suffixes();
            if (written.qualifiedClause() != null) {
                if (qualified != null) throw unexpected("single method const qualifier");
                qualified = written.qualifiedClause();
            }
            hasSuffix |= !suffixes.isEmpty();
        }
        // Suffixes belong to the complete declarator and precede its point of
        // declaration. Preserve the historical boundary for levels without suffixes.
        final int boundary = hasSuffix ? tokens.position() : nameBoundary;
        return new DirectDeclarator(name, ordinal, boundary, group, suffixes, qualified);
    }

    private record DirectDeclarator(CppToken name, int ordinal, int boundary, ParenthesizedDeclarator group,
                                    List<DeclaratorSuffix> suffixes, FunctionSuffix qualifiedClause) { }

    /**
     * Optional direct-declarators distinguish an abstract parameter clause
     * from a grouping before consuming its opening parenthesis. A lone named
     * token in an ordinary parameter remains the historical grouped name;
     * an abstract type-id cannot declare that name.
     */
    private boolean startsAbstractFunctionSuffix(final boolean optionalName, final boolean allowName) {
        if (!optionalName) return false;
        final Kind next = tokens.peek(1).kind();
        if (tokens.position() == abstractParameterOpening && next == Kind.IDENTIFIER
            && tokens.peek(2).kind() == Kind.RIGHT_PAREN) return true;
        return next == Kind.RIGHT_PAREN || next == Kind.ELLIPSIS || isBuiltinType(next)
            || classDefinitionAfterOpening()
            || isQualifier(next) || isDeclarationSpecifier(next)
            || next == Kind.IDENTIFIER && (!allowName || tokens.peek(2).kind() == Kind.IDENTIFIER
                || tokens.peek(2).kind() == Kind.COMMA || tokens.peek(2).kind() == Kind.STAR
                || tokens.peek(2).kind() == Kind.AMPERSAND || tokens.peek(2).kind() == Kind.ELLIPSIS
                || isQualifier(tokens.peek(2).kind()));
    }

    private boolean classDefinitionAfterOpening() {
        final var look = tokens.fork();
        look.advance();
        return classDefinitionAt(look) != null;
    }

    private record WrittenSuffixes(List<DeclaratorSuffix> suffixes, FunctionSuffix qualifiedClause) { }

    private WrittenSuffixes declaratorSuffixes(final boolean member, final boolean requiredClause) {
        final var suffixes = new ArrayList<DeclaratorSuffix>();
        FunctionSuffix qualified = null;
        while (tokens.peek().kind() == Kind.LEFT_BRACKET || tokens.peek().kind() == Kind.LEFT_PAREN) {
            if (tokens.peek().kind() == Kind.LEFT_PAREN) {
                final Kind first = tokens.peek(1).kind();
                if (!requiredClause && !(first == Kind.RIGHT_PAREN || first == Kind.ELLIPSIS || first == Kind.IDENTIFIER
                    || isBuiltinType(first) || isQualifier(first) || isDeclarationSpecifier(first)
                    || classDefinitionAfterOpening())) {
                    // In an object declaration an expression-only opening can
                    // mean direct initialization. A recognized callable header,
                    // however, owns the opening even if its clause is damaged:
                    // parse the clause so the original precise diagnostic survives.
                    break;
                }
                try {
                    final FunctionSuffix function = functionSuffix();
                    suffixes.add(function);
                    if (member && tokens.peek().kind() == Kind.CONST) {
                        if (qualified != null) throw unexpected("single method const qualifier");
                        tokens.advance();
                        qualified = function;
                    }
                } catch (final SyntaxException failure) {
                    if (failure.code.equals("expectedToken")) throw failure.inGrouping();
                    throw failure;
                }
                continue;
            }
            final CppToken open = tokens.advance();
            final Expression bound;
            final CppToken close;
            try {
                // Only an immediate closing bracket denotes a genuinely omitted bound.
                // A failed expression is retained as syntax or a recovery error, never as omission.
                bound = tokens.peek().kind() == Kind.RIGHT_BRACKET ? null : expression();
                close = require(Kind.RIGHT_BRACKET);
            } catch (final SyntaxException failure) {
                if (failure.code.equals("expectedToken")) {
                    throw failure.inGrouping();
                }
                throw failure;
            }
            suffixes.add(new ArraySpecifier(span(open.fragment(), close.fragment()), bound));
        }
        return new WrittenSuffixes(List.copyOf(suffixes), qualified);
    }

    private List<DeclaratorOperator> declaratorOperators(final boolean grouped) {
        final var operators = new ArrayList<DeclaratorOperator>();
        while (tokens.peek().kind() == Kind.STAR || tokens.peek().kind() == Kind.AMPERSAND) {
            if (tokens.peek().kind() == Kind.STAR) {
                // Each star and its possibly empty qualifier set is one independent occurrence.
                final WrittenPointer pointer = writtenPointer();
                operators.add(new PointerSpecifier(pointer.fragment(), pointer.qualifiers()));
            } else {
                final CppToken ampersand = tokens.advance();
                operators.add(new ReferenceSpecifier(ampersand.fragment()));
                if (isQualifier(tokens.peek().kind())) {
                    final int start = tokens.position();
                    final CppToken first = tokens.advance();
                    while (isQualifier(tokens.peek().kind())) {
                        tokens.advance();
                    }
                    final Fragment range = span(first.fragment(), lastTokenFragment());
                    // Qualifiers of the referred-to type belong before the ampersand.
                    // Consume only the written illegal qualifiers to avoid inventing another declaration.
                    final var failure = new SyntaxException("Direct cv qualification of a reference", range == null ? first.fragment() : range,
                        com.kniazkov.cpg.analysis.DiagnosticCodes.QUALIFIED_REFERENCE, List.of(spell(range, start)));
                    throw grouped ? failure.inGrouping() : failure;
                }
            }
        }
        return List.copyOf(operators);
    }

    private record DeclaratorLevel(CppToken open, List<DeclaratorOperator> operators) { }

    /** A strict trial neither consumes input nor produces competing diagnostics. */
    private boolean startsNextGroupedDeclaration() {
        final Kind kind = tokens.peek().kind();
        return restartsDeclaration() || kind == Kind.ASM || (isBuiltinType(kind) || isQualifier(kind)
            || isDeclarationSpecifier(kind) || kind == Kind.IDENTIFIER) && probe(CppParser::declaration) != null;
    }

    private static boolean isBuiltinType(final Kind kind) {
        return CppBaseTypeSpecifiers.fundamental(kind);
    }

    private Return returnStatement() {
        final CppToken start = require(Kind.RETURN);
        final Expression expression = tokens.peek().kind() == Kind.SEMICOLON ? null : expression();
        final CppToken end = require(Kind.SEMICOLON);
        return new Return(span(start.fragment(), end.fragment()), expression);
    }

    /** Parses a supported expression, leaving its enclosing delimiter for the caller. */
    Expression expression() {
        return expressions.parse();
    }

    private Expression postfix() {
        if (tokens.peek().kind() == Kind.SIZEOF) {
            // sizeof is unary, not a postfix primary to which an ungrouped
            // selection/call may be attached.
            return sizeof();
        }
        if (tokens.peek().kind() == Kind.NEW) {
            // new is a unary expression, not an ungrouped postfix callee.
            return newExpression();
        }
        final Fragment start = tokens.peek().fragment();
        Expression operand = primary();
        while (true) {
            // Finish the entire postfix chain before applying a prefix or infix operator.
            final Kind kind = tokens.peek().kind();
            switch (kind) {
                case LEFT_PAREN -> operand = call(operand);
                case LEFT_BRACKET -> operand = subscript(operand);
                case DOT, ARROW -> {
                    tokens.advance();
                    final int ordinal = tokens.position();
                    final CppToken member = require(Kind.IDENTIFIER);
                    final var access = kind == Kind.DOT ? MemberAccessKind.DOT : MemberAccessKind.ARROW;
                    final var receiver = operand;
                    operand = coordinates.finish(start, member.fragment(),
                        fragment -> new MemberAccess(fragment, receiver, member.nameSpelling(), access, recoveringArgument ? NameOrder.ABSENT : new NameOrder(ordinal, null)));
                }
                case INCREMENT -> {
                    if (!recoveringArgument) {
                        return operand;
                    }
                    final var operator = tokens.advance();
                    // This branch is only for discarded macro operands; ordinary syntax stays unchanged.
                    final var written = operand;
                    operand = coordinates.finish(start, operator.fragment(),
                        fragment -> new com.kniazkov.cpg.tree.RecoveredPostIncrement(fragment, written));
                }
                default -> {
                    return operand;
                }
            }
        }
    }

    private Expression subscript(final Expression base) {
        require(Kind.LEFT_BRACKET);
        final Expression index = expression();
        final CppToken close;
        try {
            close = require(Kind.RIGHT_BRACKET);
        } catch (final SyntaxException failure) {
            // A missing postfix bracket must not swallow the next independent statement.
            throw failure.code.equals(EXPECTED_TOKEN) ? failure.inGrouping().withPreciseLocation() : failure;
        }
        return coordinates.finish(coordinates.first(base), close.fragment(), fragment -> new Subscript(fragment, base, index));
    }

    private Expression sizeof() {
        try {
            final CppToken operator = require(Kind.SIZEOF);
            if (tokens.peek().kind() == Kind.LEFT_PAREN) {
                final Kind first = tokens.peek(1).kind();
                if (isBuiltinType(first) || isQualifier(first)) {
                    return sizeofType(operator);
                }
                if (first == Kind.IDENTIFIER && !recoveringArgument) {
                    final Candidate<Sizeof> typed = probe(parser -> parser.sizeofType(operator));
                    final Candidate<Sizeof> evaluated = probe(parser -> parser.sizeofExpression(operator));
                    if (typed != null && evaluated != null && typed.end() == evaluated.end()) {
                        tokens.restore(typed.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), fragment ->
                            new AmbiguousSizeof(fragment, typed.node(), evaluated.node()));
                    }
                    // The type-id cannot absorb the remaining postfix operators.
                    // Keep every consumed token, but commit its syntax error only
                    // if the surrounding scope proves that the name is a type.
                    if (typed != null && evaluated != null && typed.end() < evaluated.end()) {
                        final CppToken firstSuffix = tokens.tokenAt(typed.end());
                        final var suffix = new ArrayList<String>();
                        final Fragment firstRange = firstSuffix.fragment();
                        final Fragment lastRange = tokens.tokenAt(evaluated.end() - 1).fragment();
                        boolean onePhysicalOccurrence = true;
                        for (int index = typed.end(); index < evaluated.end(); index++) {
                            final var token = tokens.tokenAt(index);
                            suffix.add(token.spelling());
                            final Fragment physical = token.fragment();
                            onePhysicalOccurrence &= physical.source() == firstRange.source()
                                && physical.begin().offset() >= firstRange.begin().offset()
                                && physical.end().offset() <= lastRange.end().offset();
                        }
                        // Checking every token is necessary when a suffix starts
                        // and ends in the same source but includes another file,
                        // or macro expansion reorders distinct physical ranges.
                        final Fragment suffixRange = onePhysicalOccurrence ? span(firstRange, lastRange) : null;
                        tokens.restore(evaluated.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), fragment -> {
                            final var rejected = new ErrorExpression(fragment,
                                DivergentSizeof.POSTFIX_ERROR_CODE,
                                suffix, List.of(typed.node()), new ErrorLocation(firstSuffix.fragment()), null,
                                suffixRange == null ? null : new ErrorLocation(suffixRange));
                            return new DivergentSizeof(fragment, rejected, evaluated.node());
                        });
                    }
                    if (evaluated != null) {
                        tokens.restore(evaluated.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), fragment -> evaluated.node());
                    }
                    if (typed != null) {
                        tokens.restore(typed.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), fragment -> typed.node());
                    }
                }
            }
            return sizeofExpression(operator);
        } catch (final SyntaxException failure) {
            // Keep the operand's exact failure token even if statement recovery
            // discards the surrounding sizeof expression as one syntax error.
            throw failure.withPreciseLocation();
        }
    }

    private Expression typeid() {
        try {
            final int start = tokens.position();
            final CppToken operator = require(Kind.TYPEID);
            if (tokens.peek().kind() == Kind.LEFT_PAREN) {
                final Kind first = tokens.peek(1).kind();
                if (isBuiltinType(first) || isQualifier(first)) return typeidType(operator, start);
                if (first == Kind.IDENTIFIER) {
                    final Candidate<Typeid> typed = probe(parser -> parser.typeidType(operator, start));
                    final Candidate<Typeid> evaluated = probe(parser -> parser.typeidExpression(operator, start));
                    if (recoveringArgument) {
                        // Trial nodes carry translation ordinals that do not
                        // belong to discarded macro arguments. Parse only the
                        // chosen written form in the original raw cursor.
                        return typed != null && evaluated == null ? typeidType(operator, start) : typeidExpression(operator, start);
                    }
                    if (typed != null && evaluated != null) {
                        // Unlike sizeof, both operands end at their own
                        // closing parenthesis; the outer postfix is separate.
                        if (typed.end() != evaluated.end()) throw unexpected("matching typeid operand");
                        tokens.restore(typed.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), envelope ->
                            new AmbiguousTypeid(physicalGroupSpan(start, tokens.position()), typed.node(), evaluated.node()));
                    }
                    if (typed != null) {
                        tokens.restore(typed.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), envelope -> typed.node());
                    }
                    if (evaluated != null) {
                        tokens.restore(evaluated.end());
                        return coordinates.finish(operator.fragment(), lastTokenFragment(), envelope -> evaluated.node());
                    }
                }
            }
            return typeidExpression(operator, start);
        } catch (final SyntaxException failure) {
            throw failure.withPreciseLocation();
        }
    }

    private Typeid typeidType(final CppToken operator, final int start) {
        final CppTypeId target = parenthesizedTypeId();
        return (Typeid) coordinates.finish(operator.fragment(), lastTokenFragment(), envelope ->
            new Typeid(physicalGroupSpan(start, tokens.position()), null, target));
    }

    private Typeid typeidExpression(final CppToken operator, final int start) {
        require(Kind.LEFT_PAREN);
        final Expression operand = expression();
        final CppToken close = require(Kind.RIGHT_PAREN);
        return (Typeid) coordinates.finish(operator.fragment(), close.fragment(), envelope ->
            new Typeid(physicalGroupSpan(start, tokens.position()), operand, null));
    }

    private Expression newExpression() {
        try {
            final int start = tokens.position();
            final CppToken operator = require(Kind.NEW);
            if (tokens.peek().kind() != Kind.LEFT_PAREN) {
                final SyntaxException failure = unexpected(Kind.LEFT_PAREN.name());
                skipUnsupportedNewTypePrefix();
                throw failure;
            }
            final int firstGroupStart = tokens.position();
            // A group that can be an expression may be a placement operand.
            // Probe independently before committing any type-id or initializer.
            final Candidate<Expression> placement = probe(CppParser::primary);
            final CppTypeId target = parenthesizedTypeId();
            final int typeEnd = tokens.position();
            NewInitializer initializer = null;
            if (tokens.peek().kind() == Kind.LEFT_PAREN) {
                final Candidate<CppTypeId> placementType = placement != null && placement.end() == typeEnd
                    ? probe(CppParser::parenthesizedTypeId) : null;
                if (placementType != null && placement.node() instanceof Grouping group) {
                    return contextualNew(start, firstGroupStart, typeEnd, operator, target, group, placementType);
                }
                initializer = newInitializer();
            } else if (tokens.peek().kind() == Kind.IDENTIFIER || isBuiltinType(tokens.peek().kind())
                || isQualifier(tokens.peek().kind())) {
                // A following bare type belongs to the excluded placement /
                // new-type-id grammar. Do not commit a misleading prefix.
                final SyntaxException failure = unexpected("explicit parenthesized new type-id");
                skipUnsupportedNewTypePrefix();
                throw failure;
            }
            final var writtenInitializer = initializer;
            return coordinates.finish(operator.fragment(), lastTokenFragment(), fragment ->
                new NewExpression(fragment, target, writtenInitializer));
        } catch (final SyntaxException failure) {
            throw failure.withPreciseLocation();
        }
    }

    private NewInitializer newInitializer() {
        final CppToken open = require(Kind.LEFT_PAREN);
        final List<Expression> values = arguments();
        final CppToken close = require(Kind.RIGHT_PAREN);
        return new NewInitializer(span(open.fragment(), close.fragment()), values);
    }

    private record InitializerTrial(NewInitializer node, int end, SyntaxException failure) { }

    private InitializerTrial trialNewInitializer() {
        final var trial = new CppParser(tokens.fork(), false, syntaxInput, recoveringArgument, physicalCommentReports, dataModel);
        try {
            final NewInitializer initializer = trial.newInitializer();
            return new InitializerTrial(initializer, trial.tokens.position(), null);
        } catch (final SyntaxException rejected) {
            return new InitializerTrial(null, trial.tokens.position(), rejected);
        }
    }

    private Expression contextualNew(final int start, final int firstGroupStart, final int secondStart,
                                     final CppToken operator, final CppTypeId target, final Grouping placement,
                                     final Candidate<CppTypeId> placementType) {
        final int secondEnd = placementType.end();
        if (recoveringArgument) {
            // Discarded macro arguments have no true translation-token ordinals.
            // Keep their historical opaque recovery, never attach trial syntax.
            final CppToken boundary = tokens.peek();
            tokens.restore(secondEnd);
            return coordinates.finish(operator.fragment(), lastTokenFragment(), fragment ->
                new ErrorExpression(fragment, com.kniazkov.cpg.analysis.DiagnosticCodes.UNSUPPORTED_NEW_AMBIGUITY,
                    tokenSpellings(start, secondEnd), List.of(), new ErrorLocation(boundary.fragment()), null, null));
        }
        final InitializerTrial typeInitializer = trialNewInitializer();
        // Preserve the actual type endpoint even when the optional placement
        // initializer makes the other parse consume more tokens.
        final int typeEnd = typeInitializer.node() == null ? secondStart : typeInitializer.end();
        final var typePrefix = new NewExpression(physicalGroupSpan(start, typeEnd),
            target, typeInitializer.node());
        tokens.restore(secondEnd);
        NewInitializer third = null;
        SyntaxException thirdFailure = null;
        int placementEnd = secondEnd;
        if (tokens.peek().kind() == Kind.LEFT_PAREN) {
            final InitializerTrial thirdTrial = trialNewInitializer();
            if (thirdTrial.node() != null) {
                third = thirdTrial.node();
                placementEnd = thirdTrial.end();
            } else {
                final int boundedEnd = closedNewGroup(secondEnd);
                if (boundedEnd < 0) {
                    // No proven group boundary. Ordinary statement recovery
                    // owns the remaining tokens and preserves its primary site.
                    throw thirdTrial.failure();
                }
                thirdFailure = thirdTrial.failure();
                placementEnd = boundedEnd;
                final Fragment range = physicalGroupSpan(secondEnd, placementEnd);
                final var failed = new ErrorExpression(range, AmbiguousNew.INVALID_INITIALIZER_CODE,
                    tokenSpellings(secondEnd, placementEnd), List.of(), new ErrorLocation(thirdFailure.fragment), null, null);
                third = new NewInitializer(range, List.of(failed));
            }
        }
        final int end = Math.max(typeEnd, placementEnd);
        tokens.restore(end);
        final NewInitializer placementInitializer = third;
        final SyntaxException placementFailure = thirdFailure;
        final int actualPlacementEnd = placementEnd;
        return coordinates.finish(operator.fragment(), lastTokenFragment(), envelope -> {
            // Do not present a single source range for a mixed-source new form.
            final Fragment fragment = physicalGroupSpan(start, end);
            final Expression typeAlternative;
            if (typeInitializer.node() == null) {
                typeAlternative = new ErrorExpression(fragment, AmbiguousNew.INVALID_INITIALIZER_CODE,
                    tokenSpellings(secondStart, end), List.of(typePrefix),
                    new ErrorLocation(typeInitializer.failure().fragment), null, null);
            } else if (typeEnd != end) {
                final Fragment first = tokens.tokenAt(typeEnd).fragment();
                final Fragment suffix = physicalGroupSpan(typeEnd, end);
                typeAlternative = new ErrorExpression(fragment, AmbiguousNew.TYPE_POSTFIX_CODE,
                    tokenSpellings(typeEnd, end), List.of(typePrefix), new ErrorLocation(first), null,
                    suffix == null ? null : new ErrorLocation(suffix));
            } else {
                typeAlternative = typePrefix;
            }
            final var groups = new ArrayList<PlacementGroup>();
            groups.add(new PlacementGroup(physicalGroupSpan(firstGroupStart, secondStart)));
            groups.add(new PlacementGroup(physicalGroupSpan(secondStart, secondEnd)));
            if (placementInitializer != null) groups.add(new PlacementGroup(physicalGroupSpan(secondEnd, actualPlacementEnd)));
            final var opaque = new OpaquePlacementNew(fragment, groups);
            final Fragment location = placementFailure == null
                ? target.typeIdentifier().flatMap(Node::fragment).orElse(tokens.tokenAt(firstGroupStart).fragment())
                : placementFailure.fragment;
            final var error = new ErrorExpression(fragment, placementFailure == null ? PlacementNewCandidate.UNSUPPORTED_CODE
                : AmbiguousNew.INVALID_INITIALIZER_CODE, tokenSpellings(start, end), List.of(opaque),
                new ErrorLocation(location), null, null);
            final Fragment placementRange = physicalGroupSpan(start, actualPlacementEnd);
            final var candidate = new PlacementNewCandidate(placementRange, placement, placementType.node(), placementInitializer, error);
            return new AmbiguousNew(fragment, typeAlternative, candidate);
        });
    }

    /** An exact logical token sequence, even when a physical envelope cannot be represented. */
    private List<String> tokenSpellings(final int first, final int end) {
        final var spellings = new ArrayList<String>();
        for (int index = first; index < end; index++) spellings.add(tokens.tokenAt(index).spelling());
        return List.copyOf(spellings);
    }

    private Fragment physicalGroupSpan(final int first, final int end) {
        final Fragment begin = tokens.tokenAt(first).fragment();
        final Fragment last = tokens.tokenAt(end - 1).fragment();
        final Fragment range = span(begin, last);
        if (range == null) return null;
        // The physical envelope must cover every token, not just the endpoints.
        for (int index = first; index < end; index++) {
            final Fragment token = tokens.tokenAt(index).fragment();
            if (token.source() != range.source() || token.begin().offset() < range.begin().offset()
                || token.end().offset() > range.end().offset()) return null;
        }
        return range;
    }

    /** Returns an actual balanced third-group endpoint, never crossing a statement boundary. */
    private int closedNewGroup(final int start) {
        final var nesting = new ArrayList<Kind>();
        for (int index = start; ; index++) {
            final Kind kind = tokens.tokenAt(index).kind();
            switch (kind) {
                case LEFT_PAREN, LEFT_BRACKET -> nesting.add(kind);
                case RIGHT_PAREN, RIGHT_BRACKET -> {
                    final Kind expected = kind == Kind.RIGHT_PAREN ? Kind.LEFT_PAREN : Kind.LEFT_BRACKET;
                    if (nesting.isEmpty() || nesting.removeLast() != expected) return -1;
                    if (nesting.isEmpty()) return index + 1;
                }
                case EOF, SEMICOLON, LEFT_BRACE, RIGHT_BRACE, RETURN, IF, ELSE, FOR, WHILE, SWITCH, CASE, DEFAULT, CONTINUE -> {
                    return -1;
                }
                default -> { }
            }
        }
    }

    private void skipUnsupportedNewTypePrefix() {
        if (!recovering) return;
        // A proven base/pointer prefix ending at a delimiter belongs to the
        // excluded bare-new syntax. Skip it only for recovery, so its first
        // builtin keyword cannot be mistaken for a second declaration.
        final var trial = new CppParser(tokens.fork(), false, syntaxInput, recoveringArgument, physicalCommentReports, dataModel);
        try {
            trial.writtenType();
            if (switch (trial.tokens.peek().kind()) {
                case SEMICOLON, LEFT_PAREN, LEFT_BRACKET, COMMA, COLON, RIGHT_PAREN, RIGHT_BRACKET, RIGHT_BRACE, EOF -> true;
                default -> false;
            }) {
                tokens.restore(trial.tokens.position());
            }
        } catch (final SyntaxException rejected) {
            // No proved prefix: keep the ordinary statement recovery boundary.
        }
    }

    private CppTypeId parenthesizedTypeId() {
        require(Kind.LEFT_PAREN);
        final CppTypeId target = typeId();
        require(Kind.RIGHT_PAREN);
        return target;
    }

    private Sizeof sizeofType(final CppToken operator) {
        require(Kind.LEFT_PAREN);
        final CppTypeId type = typeId();
        final CppToken close = require(Kind.RIGHT_PAREN);
        return (Sizeof) coordinates.finish(operator.fragment(), close.fragment(), fragment -> new Sizeof(fragment, null, type));
    }

    private Sizeof sizeofExpression(final CppToken operator) {
        final Expression operand = expressions.parseAtLeast(CppOperators.UNARY);
        return (Sizeof) coordinates.finish(operator.fragment(), coordinates.last(operand), fragment -> new Sizeof(fragment, operand, null));
    }

    private CppTypeId typeId() {
        final WrittenType type = writtenType();
        if (type.base().storage() != null || type.base().typedef()) {
            throw invalidDeclarationSpecifiers(type.base().fragment(), type.base().declSpecifierSpelling(), "typeIdStorage");
        }
        final var outer = new ArrayList<DeclaratorOperator>(type.pointers());
        outer.addAll(declaratorOperators(false));
        final DirectDeclarator direct = directDeclarator(true, false);
        if (direct.name() != null) {
            throw new SyntaxException("A type-id cannot declare a name", direct.name().fragment(),
                EXPECTED_TOKEN, List.of("abstract declarator", Kind.IDENTIFIER.name()));
        }
        final Fragment end = lastTokenFragment();
        final Fragment range = span(type.fragment(), end);
        final ParameterDeclarator shape = outer.isEmpty() && direct.group() == null && direct.suffixes().isEmpty() ? null
            : new ParameterDeclarator(span(tokens.tokenAt(type.afterBase()).fragment(), end), outer, direct.group(), direct.suffixes());
        return new CppTypeId(range, type.name(), spell(range, type.firstIndex()),
            CvQualifiers.of(type.base().constQualified(), type.base().volatileQualified()), shape, type.base().typeIdentifier());
    }

    private Expression staticCast() {
        try {
            final CppToken start = require(Kind.STATIC_CAST);
            require(Kind.LESS);
            final CppTypeId target = typeId();
            require(Kind.GREATER);
            require(Kind.LEFT_PAREN);
            final Expression operand = expression();
            final CppToken close = require(Kind.RIGHT_PAREN);
            return coordinates.finish(start.fragment(), close.fragment(), fragment -> new StaticCast(fragment, target, operand));
        } catch (final SyntaxException failure) {
            // Keep the failing delimiter/type token, rather than reinterpreting
            // an explicitly written target as an ordinary expression.
            throw failure.withPreciseLocation();
        }
    }

    private Expression call(final Expression callee) {
        require(Kind.LEFT_PAREN);
        final List<Expression> arguments = arguments();
        final CppToken close = require(Kind.RIGHT_PAREN);
        // Preserve the written call shape even if no target can be resolved.
        // A Grouping stays a callee expression; never unwrap it into a named or member call.
        return coordinates.finish(coordinates.first(callee), close.fragment(), fragment -> switch (callee) {
            // The call replaces a selection node but retains its actual name token.
            case Variable variable -> new NamedCall(fragment, variable.name(), arguments, NameOrder.from(variable));
            case MemberAccess member -> new MemberCall(fragment, member.receiver(), member.name(),
                member.access(), arguments, NameOrder.from(member));
            default -> new ExpressionCall(fragment, callee, arguments);
        });
    }

    private List<Expression> arguments() {
        final var arguments = new ArrayList<Expression>();
        if (tokens.peek().kind() != Kind.RIGHT_PAREN) {
            do {
                arguments.add(expression());
                if (tokens.peek().kind() != Kind.COMMA) {
                    break;
                }
                tokens.advance();
            } while (true);
        }
        return arguments;
    }

    private Expression primary() {
        return switch (tokens.peek().kind()) {
            case DECIMAL_INTEGER -> integer();
            case FLOATING_LITERAL -> floatingLiteral();
            case STATIC_CAST -> staticCast();
            case TYPEID -> typeid();
            case TRUE, FALSE -> {
                final CppToken token = tokens.advance();
                yield new BooleanLiteral(token.fragment(), token.kind() == Kind.TRUE);
            }
            case PP_NUMBER -> unconvertedNumber();
            case CHARACTER_LITERAL, WIDE_CHARACTER_LITERAL -> characterLiteral();
            case STRING_LITERAL, WIDE_STRING_LITERAL -> stringLiteral();
            case MACRO_PENDING -> {
                final var token = tokens.advance();
                yield new com.kniazkov.cpg.tree.PendingMacroExpression(token.fragment(), token.spelling());
            }
            case MACRO_ERROR -> {
                final int recoveryOrdinal = tokens.position();
                final var token = tokens.advance();
                final List<Expression> recovered = new ArrayList<>();
                for (final Fragment range : syntaxInput == null ? List.<Fragment>of() : syntaxInput.recoveredFor(token)) {
                    recoverMacroArgument(range).ifPresent(recovered::add);
                }
                yield new ErrorExpression(token.fragment(), "preprocessing." + token.spelling(), List.of(), recovered,
                    recoveringArgument || syntaxInput == null ? null : recoveryOrdinal);
            }
            case IDENTIFIER -> {
                final int ordinal = tokens.position();
                final CppToken identifier = tokens.advance();
                // Recovered discarded macro arguments are not part of this token stream.
                yield new Variable(identifier.fragment(), identifier.nameSpelling(),
                    recoveringArgument ? NameOrder.ABSENT : new NameOrder(ordinal, null));
            }
            case LEFT_PAREN -> {
                final CppToken open = tokens.advance();
                // A parenthesized expression starts a fresh precedence scope.
                final Expression inner = expression();
                final CppToken close = require(Kind.RIGHT_PAREN);
                yield coordinates.finish(open.fragment(), close.fragment(), fragment -> new Grouping(fragment, inner));
            }
            default -> missingExpression();
        };
    }

    private java.util.Optional<Expression> recoverMacroArgument(final Fragment range) {
        final var occurrence = range.source() instanceof CppSyntaxInput.Occurrence item ? item : null;
        final var source = occurrence == null ? range.source() : occurrence.physical();
        if (!(source instanceof com.kniazkov.cpg.tree.StringSource original) || range.begin().equals(range.end())) {
            return java.util.Optional.empty();
        }
        final var input = CppLexer.lex(new com.kniazkov.cpg.tree.StringSource(range.source().text(range)));
        if (!input.diagnostics().isEmpty()) {
            return java.util.Optional.empty();
        }
        final int offset = range.begin().offset();
        final var mapped = input.tokens().stream().map(token -> {
            final var physical = original.fragment(offset + token.fragment().begin().offset(),
                offset + token.fragment().end().offset());
            return new CppToken(token.kind(), token.spelling(), occurrence == null ? physical : occurrence.locate(physical));
        }).toList();
        final var parser = new CppParser(new TokenCursor<>(mapped), false, null, true, false, dataModel);
        try {
            final Expression value = parser.expression();
            return parser.tokens.peek().kind() == Kind.EOF ? java.util.Optional.of(value) : java.util.Optional.empty();
        } catch (final SyntaxException ignored) {
            return java.util.Optional.empty();
        }
    }

    private Expression missingExpression() {
        final CppToken next = tokens.peek();
        if (recovering && switch (next.kind()) {
            case SEMICOLON, RIGHT_PAREN, RIGHT_BRACKET, COMMA, COLON, RIGHT_BRACE, EOF -> true;
            default -> false;
        }) {
            // The enclosing grammar consumes this delimiter. An absent operand owns no character.
            return new ErrorExpression(insertion(next), MISSING_EXPRESSION, List.of(next.kind().name()));
        }
        throw unexpected("expression");
    }

    private Expression stringLiteral() {
        return stringLiteral(!recoveringArgument);
    }

    private Expression stringLiteral(final boolean ordinaryExecution) {
        final List<Expression> recovered = new ArrayList<>();
        final List<StringLiteralPart> parts = new ArrayList<>();
        final CppToken first = tokens.peek();
        CppToken last;
        boolean invalid = false;
        Fragment precise = null;
        List<String> parameters = List.of();
        boolean mixed = false;
        boolean mapped = ordinaryExecution;
        final var units = new ArrayList<java.math.BigInteger>();
        do {
            last = tokens.advance();
            mixed |= last.kind() != first.kind();
            try {
                // Decode before joining: digits in the next token cannot extend a hexadecimal escape.
                final StringLiteral string;
                final List<java.math.BigInteger> tokenUnits;
                if (ordinaryExecution) {
                    final var token = CppStringDecoder.decodeExecutionToken(last, dataModel);
                    string = token.literal();
                    tokenUnits = token.codes();
                    if (tokenUnits == null) {
                        mapped = false;
                    } else if (mapped) {
                        units.addAll(tokenUnits);
                    }
                } else {
                    string = CppStringDecoder.decode(last, dataModel.characterProfile());
                    tokenUnits = null;
                }
                recovered.add(string);
                parts.add(new StringLiteralPart(last.fragment(), string.decodedValue().orElse(null), string.wide(), last.spelling(),
                    tokenUnits == null ? null : new StringPartCodes(tokenUnits)));
            } catch (final UniversalCharacterName.Invalid exception) {
                if (!invalid) {
                    precise = CppStringDecoder.errorFragment(last, exception);
                    parameters = List.of(exception.spelling(), exception.reason());
                }
                invalid = true;
            } catch (final CppStringDecoder.InvalidEscape exception) {
                if (!invalid) {
                    precise = last.physicalSubrange(exception.start(), exception.end());
                    parameters = List.of(exception.spelling(), exception.reason());
                }
                invalid = true;
            } catch (final IllegalArgumentException exception) {
                invalid = true;
            }
        } while (tokens.peek().kind() == Kind.STRING_LITERAL || tokens.peek().kind() == Kind.WIDE_STRING_LITERAL);
        final Fragment range = span(first.fragment(), last.fragment());
        if (invalid || mixed) {
            final String code = invalid ? "syntax.invalidStringLiteral" : "syntax.mixedStringLiteralKinds";
            final Fragment diagnostic = precise;
            final List<String> arguments = parameters;
            if (recovering) {
                // Keep recovered pieces and full consumed bounds even when an escape has a narrower error range.
                return coordinates.finish(first.fragment(), last.fragment(),
                    fragment -> new ErrorExpression(diagnostic == null ? fragment : diagnostic, code, arguments, recovered));
            }
            throw new SyntaxException("Invalid string literal sequence",
                diagnostic != null ? diagnostic : range == null ? first.fragment() : range, code, arguments);
        }
        if (mapped) {
            units.add(java.math.BigInteger.ZERO); // Phase seven: one terminator after the entire run.
        }
        if (parts.size() == 1) {
            final var literal = (StringLiteral) recovered.getFirst();
            return mapped ? literal.withExecutionCodes(units) : literal;
        }
        final boolean known = mapped;
        if (parts.stream().anyMatch(part -> part.decodedValue().isEmpty())) {
            return coordinates.finish(first.fragment(), last.fragment(), fragment ->
                StringLiteral.rawSequence(fragment, parts.getFirst().wide(), parts, known ? units : null));
        }
        final var joined = new StringBuilder();
        parts.forEach(part -> joined.append(part.decodedValue().orElseThrow()));
        return coordinates.finish(first.fragment(), last.fragment(), fragment -> {
            final var literal = new StringLiteral(fragment, joined.toString(), parts.getFirst().wide(), parts);
            return known ? literal.withExecutionCodes(units) : literal;
        });
    }

    private Expression characterLiteral() {
        final CppToken literal = tokens.advance();
        final boolean wide = literal.kind() == Kind.WIDE_CHARACTER_LITERAL;
        final String code = "syntax.invalidCharacterLiteral";
        try {
            final var decoded = CppStringDecoder.decodeExecutionCharacter(literal, dataModel);
            final var value = CppCharacterValue.decode(decoded.codes(), wide, dataModel);
            return decoded.text() == null
                ? CharacterLiteral.raw(literal.fragment(), wide, literal.spelling(), value.value(), value.codes())
                : new CharacterLiteral(literal.fragment(), decoded.text(), wide, literal.spelling(), value.value(), value.codes());
        } catch (final UniversalCharacterName.Invalid invalid) {
            return invalidCharacter(literal.physicalSubrange(invalid.start(), invalid.end()), code,
                List.of(invalid.spelling(), invalid.reason()));
        } catch (final CppStringDecoder.InvalidEscape invalid) {
            return invalidCharacter(literal.physicalSubrange(invalid.start(), invalid.end()), code,
                List.of(invalid.spelling(), invalid.reason()));
        } catch (final IllegalArgumentException invalid) {
            // The spelling may contain a valid UCN but no character in the configured execution set.
            return invalidCharacter(literal.fragment(), code, List.of(literal.spelling(), "unrepresentableCharacter"));
        }
    }

    private Expression invalidCharacter(final Fragment range, final String code, final List<String> parameters) {
        if (recovering) {
            return new ErrorExpression(range, code, parameters);
        }
        throw new SyntaxException("Invalid character literal", range, code, parameters);
    }

    private Expression floatingLiteral() {
        final CppToken literal = require(Kind.FLOATING_LITERAL);
        final var form = CppFloatingLiteralForm.parse(literal.spelling());
        return new FloatingLiteral(literal.fragment(), literal.spelling(), form.mantissa(), form.exponent(), form.precision());
    }

    private Expression unconvertedNumber() {
        final CppToken literal = require(Kind.PP_NUMBER);
        if (CppFloatingLiteralForm.attemptsFloating(literal.spelling())) {
            try {
                CppFloatingLiteralForm.parse(literal.spelling());
                throw new IllegalStateException("A valid floating literal must have a converted token kind");
            } catch (final CppFloatingLiteralForm.Invalid invalid) {
                final String code = "syntax.invalidFloatingLiteral";
                final List<String> parameters = List.of(literal.spelling(), invalid.constraint());
                if (recovering) {
                    return new ErrorExpression(literal.fragment(), code, parameters);
                }
                throw new SyntaxException("Invalid floating literal", literal.fragment(), code, parameters);
            }
        }
        final String code = "syntax.unconvertedNumber";
        // The boundary is known, but no supported literal grammar matches this candidate.
        // Do not invent a floating/integer value or consume the following token during recovery.
        if (recovering) {
            return new ErrorExpression(literal.fragment(), code, List.of(literal.spelling()));
        }
        throw new SyntaxException("Preprocessing number cannot be converted by the current literal parser",
            literal.fragment(), code, List.of(literal.spelling()));
    }

    private Expression integer() {
        final CppToken literal = require(Kind.DECIMAL_INTEGER);
        final String spelling = literal.spelling();
        try {
            final var form = CppIntegerLiteralForm.parse(spelling);
            // Canonical small decimals keep the historical compact encoding; every different
            // spelling survives JSON through the existing optional spelling property.
            final String written = form.magnitude().bitLength() <= 31 && spelling.equals(form.magnitude().toString())
                ? null : spelling;
            return new IntegerLiteral(literal.fragment(), form.magnitude(), written);
        } catch (final CppIntegerLiteralForm.Invalid invalid) {
            return invalidInteger(literal, invalid.constraint(), invalid.getMessage());
        }
    }

    private Expression invalidInteger(final CppToken literal, final String constraint, final String message) {
        if (recovering) {
            return new ErrorExpression(literal.fragment(), INVALID_INTEGER, List.of(constraint));
        }
        throw new SyntaxException(message, literal.fragment(), INVALID_INTEGER, List.of(constraint));
    }

    private CppToken require(final Kind kind) {
        if (tokens.peek().kind() != kind) {
            throw unexpected(kind.name());
        }
        return tokens.advance();
    }

    private SyntaxException unexpected(final String expected) {
        final CppToken next = tokens.peek();
        if (expected.equals(Kind.IDENTIFIER.name()) && Cpp03Words.reserved(next)) {
            return new SyntaxException("Reserved word cannot be an identifier", next.fragment(),
                "syntax.reservedIdentifier", List.of(next.spelling()));
        }
        if (next.kind() == Kind.INVALID_IDENTIFIER) {
            try {
                CppIdentifier.canonical(next.spelling());
            } catch (final UniversalCharacterName.Invalid error) {
                return new SyntaxException("Invalid universal name in identifier",
                    next.physicalSubrange(error.start(), error.end()), "lexical.invalidIdentifier",
                    List.of(error.spelling(), error.reason()));
            }
        }
        if (next.kind() == Kind.INVALID) {
            final String kind = CppLexer.invalidKind(next.spelling()).name();
            return new SyntaxException("Lexical error: " + kind, next.fragment(), LEXICAL_ERROR, List.of(kind));
        }
        return new SyntaxException("Expected " + expected + ", found " + next.kind(), next.fragment(),
            EXPECTED_TOKEN, List.of(expected, next.kind().name()));
    }

    private static Fragment insertion(final CppToken token) {
        final Fragment fragment = token.fragment();
        return new Fragment(fragment.source(), fragment.begin(), fragment.begin());
    }

    static Fragment span(final Fragment begin, final Fragment end) {
        return begin == null || end == null || begin.source() != end.source()
            || begin.begin().offset() > end.end().offset()
            ? null : new Fragment(begin.source(), begin.begin(), end.end());
    }

    private String spell(final Fragment physical, final int firstIndex) {
        if (physical != null) {
            return physical.source().text(physical);
        }
        // A written type can cross a file boundary too. Reconstruct from ordered token spelling.
        final var text = new java.util.StringJoiner(" ");
        for (int index = firstIndex; index < tokens.position(); index++) {
            text.add(tokens.tokenAt(index).spelling());
        }
        return text.toString();
    }

    private Fragment lastTokenFragment() {
        return tokens.tokenAt(tokens.position() - 1).fragment();
    }

    /** Retain real endpoints internally when an expression cannot expose one physical span. */
    static final class Coordinates {
        private record Bounds(Fragment first, Fragment last) {
        }

        private final Map<Expression, Bounds> crossing = new IdentityHashMap<>();

        Fragment first(final Expression expression) {
            final var bounds = crossing.get(expression);
            return bounds == null ? expression.fragment().orElse(null) : bounds.first();
        }

        Fragment last(final Expression expression) {
            final var bounds = crossing.get(expression);
            return bounds == null ? expression.fragment().orElse(null) : bounds.last();
        }

        Expression finish(final Fragment first, final Fragment last,
                          final java.util.function.Function<Fragment, Expression> factory) {
            final var fragment = span(first, last);
            final var result = factory.apply(fragment);
            if (fragment == null || !fragment.equals(result.fragment().orElse(null))) {
                crossing.put(result, new Bounds(first, last));
            }
            return result;
        }
    }

    /** The first error, with its range in the original physical input. */
    public static final class SyntaxException extends IllegalArgumentException {

        private final Fragment fragment;
        private final String code;
        private final List<String> parameters;
        private final boolean grouping;
        private final boolean preciseLocation;

        private SyntaxException(final String message, final Fragment fragment, final String code,
                                final List<String> parameters) {
            this(message, fragment, code, parameters, false, false);
        }

        private SyntaxException(final String message, final Fragment fragment, final String code,
                                final List<String> parameters, final boolean grouping, final boolean preciseLocation) {
            super(message);
            this.fragment = fragment;
            this.code = code;
            this.parameters = parameters;
            this.grouping = grouping;
            this.preciseLocation = preciseLocation;
        }

        private SyntaxException inGrouping() {
            return new SyntaxException(getMessage(), fragment, code, parameters, true, preciseLocation);
        }

        private SyntaxException withPreciseLocation() {
            return new SyntaxException(getMessage(), fragment, code, parameters, grouping, true);
        }

        /** Returns the offending token or an empty range at unexpected EOF. */
        public Fragment fragment() {
            return fragment;
        }
    }
}
