/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;

/** A token's logical spelling and its half-open range in the original source. */
public record CppToken(Kind kind, String spelling, Fragment fragment) {

    /** The token kinds recognized by the initial C++03 lexer. */
    public enum Kind {
        IDENTIFIER, DECIMAL_INTEGER, STRING_LITERAL, WIDE_STRING_LITERAL, INVALID, MACRO_ERROR, MACRO_PENDING, EOF,
        BOOL("bool"), BREAK("break"), CHAR("char"), CLASS("class"), CONST("const"),
        CONTINUE("continue"), DOUBLE("double"), ELSE("else"), FALSE("false"), FOR("for"), IF("if"),
        INT("int"), PRIVATE("private"), PROTECTED("protected"), PUBLIC("public"),
        RETURN("return"), STRUCT("struct"), THIS("this"), TRUE("true"), TYPEDEF("typedef"),
        VOID("void"), WHILE("while"),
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
