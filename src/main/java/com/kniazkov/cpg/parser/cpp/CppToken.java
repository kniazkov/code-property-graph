/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.StringSource;

/** A token's logical spelling and its half-open range in the original source. */
public record CppToken(Kind kind, String spelling, Fragment fragment) {

    /** Returns the semantic name for an identifier, retaining ordinary keywords unchanged. */
    public String nameSpelling() {
        return kind == Kind.IDENTIFIER ? CppIdentifier.canonical(spelling) : spelling;
    }

    /** Map logical token units to the written range; a generated token retains the invocation. */
    Fragment physicalSubrange(final int first, final int last) {
        final Fragment range = fragment;
        if (!(range.source() instanceof StringSource) && !(range.source() instanceof CppSyntaxInput.Occurrence)) {
            return range;
        }
        final var input = new SplicedSource(new StringSource(range.source().text(range)));
        int start = 0;
        int end = 0;
        for (int index = 0; index < spelling.length(); index++) {
            final var mark = input.mark();
            if (index == first) {
                start = input.physicalOffset();
            }
            if (input.advance() != spelling.charAt(index)) {
                return range;
            }
            if (index + 1 == last) {
                end = input.fragmentFrom(mark).end().offset();
            }
        }
        if (input.peek(0) != -1) {
            return range;
        }
        final StringSource physical = range.source() instanceof StringSource original ? original
            : ((CppSyntaxInput.Occurrence) range.source()).physical();
        final int offset = range.begin().offset();
        final Fragment mapped = physical.fragment(offset + start, offset + end);
        return range.source() instanceof CppSyntaxInput.Occurrence occurrence ? occurrence.locate(mapped) : mapped;
    }

    /** The token kinds recognized by the initial C++03 lexer. */
    public enum Kind {
        IDENTIFIER, INVALID_IDENTIFIER, DECIMAL_INTEGER, STRING_LITERAL, WIDE_STRING_LITERAL, INVALID, MACRO_ERROR, MACRO_PENDING, EOF,
        ASM("asm"), AUTO("auto"), BOOL("bool"), BREAK("break"), CASE("case"),
        CATCH("catch"), CHAR("char"), CLASS("class"), CONST("const"), CONST_CAST("const_cast"),
        CONTINUE("continue"), DEFAULT("default"), DELETE("delete"), DO("do"), DOUBLE("double"),
        DYNAMIC_CAST("dynamic_cast"), ELSE("else"), ENUM("enum"), EXPLICIT("explicit"), EXPORT("export"),
        EXTERN("extern"), FALSE("false"), FLOAT("float"), FOR("for"), FRIEND("friend"),
        GOTO("goto"), IF("if"), INLINE("inline"), INT("int"), LONG("long"),
        MUTABLE("mutable"), NAMESPACE("namespace"), NEW("new"), OPERATOR("operator"), PRIVATE("private"),
        PROTECTED("protected"), PUBLIC("public"), REGISTER("register"), REINTERPRET_CAST("reinterpret_cast"), RETURN("return"),
        SHORT("short"), SIGNED("signed"), SIZEOF("sizeof"), STATIC("static"), STATIC_CAST("static_cast"),
        STRUCT("struct"), SWITCH("switch"), TEMPLATE("template"), THIS("this"), THROW("throw"),
        TRUE("true"), TRY("try"), TYPEDEF("typedef"), TYPEID("typeid"), TYPENAME("typename"),
        UNION("union"), UNSIGNED("unsigned"), USING("using"), VIRTUAL("virtual"), VOID("void"),
        VOLATILE("volatile"), WCHAR_T("wchar_t"), WHILE("while"),
        // Distinct word representations; primary operator normalization is a later parser boundary.
        ALT_AND("and"), ALT_AND_EQ("and_eq"), ALT_BITAND("bitand"), ALT_BITOR("bitor"), ALT_COMPL("compl"),
        ALT_NOT("not"), ALT_NOT_EQ("not_eq"), ALT_OR("or"), ALT_OR_EQ("or_eq"), ALT_XOR("xor"),
        ALT_XOR_EQ("xor_eq"),
        LEFT_PAREN("("), RIGHT_PAREN(")"), LEFT_BRACE("{"), RIGHT_BRACE("}"),
        LEFT_BRACKET("["), RIGHT_BRACKET("]"), SEMICOLON(";"), COLON(":"),
        SCOPE("::"), COMMA(","), DOT("."), ELLIPSIS("..."), QUESTION("?"),
        HASH("#"), HASH_HASH("##"),
        PLUS("+"), MINUS("-"), STAR("*"), SLASH("/"), PERCENT("%"),
        INCREMENT("++"), DECREMENT("--"), ARROW("->"), ARROW_STAR("->*"), DOT_STAR(".*"),
        ASSIGN("="), PLUS_ASSIGN("+="), MINUS_ASSIGN("-="), STAR_ASSIGN("*="),
        SLASH_ASSIGN("/="), PERCENT_ASSIGN("%="),
        LESS("<"), GREATER(">"), LESS_EQUAL("<="), GREATER_EQUAL(">="), EQUAL("=="), NOT_EQUAL("!="),
        NOT("!"), AND_AND("&&"), OR_OR("||"), AMPERSAND("&"), PIPE("|"), CARET("^"), TILDE("~"),
        AMPERSAND_ASSIGN("&="), PIPE_ASSIGN("|="), CARET_ASSIGN("^="),
        LEFT_SHIFT("<<"), RIGHT_SHIFT(">>"), LEFT_SHIFT_ASSIGN("<<="), RIGHT_SHIFT_ASSIGN(">>=");

        private final String fixedSpelling;

        Kind() {
            this("");
        }

        Kind(final String fixedSpelling) {
            this.fixedSpelling = fixedSpelling;
        }

        String fixedSpelling() {
            return fixedSpelling;
        }
    }
}
