/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.ExpressionCall;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.MemberCall;
import com.kniazkov.cpg.tree.NamedCall;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "5.2.2/1", title = "Function Call Expressions", missing = {
    "Full pointer-to-function operand validity, indirect target resolution and language linkage (task #381).",
    "Implicit and pointer-to-member calls, overload resolution and virtual dispatch (tasks #379, #380, #381)."
})
class CppCallGrammarStatementTest {

    @Test
    void postfixCallSyntaxAcceptsNamedMemberAndExpressionForms() {
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var named = assertInstanceOf(NamedCall.class,
                CppCallTest.expression(parser.parse(CppCallTest.source("add(2, 3)"))));
            assertEquals("add", named.name());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, named.arguments().getFirst()).value());
            assertEquals(3, assertInstanceOf(IntegerLiteral.class, named.arguments().getLast()).value());
            final var member = assertInstanceOf(MemberCall.class,
                CppCallTest.expression(parser.parse(CppCallTest.source("obj.get()"))));
            assertEquals(0, member.arguments().size());
            assertInstanceOf(ExpressionCall.class,
                CppCallTest.expression(parser.parse(CppCallTest.source("(*fp)(x)"))));
        }
    }

    @Test
    void explicitFunctionAddressAndIndirectCallBoundary() throws Exception {
        new CppFunctionAddressTest().groupedAddressOtherPointersAndDirectCallRemainDistinctFromIndirectSyntax();
    }
}
