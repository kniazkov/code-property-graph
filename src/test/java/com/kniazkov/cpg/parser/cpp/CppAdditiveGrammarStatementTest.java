/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.kniazkov.cpg.tree.Addition;
import com.kniazkov.cpg.tree.Block;
import com.kniazkov.cpg.tree.Conditional;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Dereference;
import com.kniazkov.cpg.tree.Function;
import com.kniazkov.cpg.tree.Identifiers;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Multiplication;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.Subtraction;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

@com.kniazkov.cpg.coverage.Statement(corpus = "cpp/03", id = "5.7/1", title = "Additive Expression Grammar",
    missing = {"Check the computed value in the control program and semantic rejection of integer dereference."})
class CppAdditiveGrammarStatementTest {

    @Test
    void controlProgramKeepsDeclarationAndReturnInSeparateNodes() throws Exception {
        final var source = fixture("t_5_7_1_001.cpp");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var unit = assertInstanceOf(TranslationUnit.class, graph.root());
                final var function = assertInstanceOf(Function.class, unit.children(Identifiers.FUNCTION).getFirst());
                final var block = assertInstanceOf(Block.class, function.children(Identifiers.BODY).getFirst());
                assertEquals("main", function.name());
                assertEquals(2, block.statements().size());
                final var declaration = assertInstanceOf(Declaration.class, block.statements().getFirst());
                final var returning = assertInstanceOf(Return.class, block.statements().getLast());
                assertEquals(List.of(declaration, returning), block.children(Identifiers.STATEMENT));
                assertSame(block, graph.parent(declaration).orElseThrow());
                assertSame(block, graph.parent(returning).orElseThrow());
                final var value = declaration.declarators().getFirst();
                assertEquals("value", value.name());
                final var subtract = assertInstanceOf(Subtraction.class, value.initializer().orElseThrow());
                final var add = assertInstanceOf(Addition.class, subtract.left());
                final var multiply = assertInstanceOf(Multiplication.class, add.right());
                assertEquals(1, assertInstanceOf(IntegerLiteral.class, add.left()).value());
                assertEquals(2, assertInstanceOf(IntegerLiteral.class, multiply.left()).value());
                assertEquals(3, assertInstanceOf(IntegerLiteral.class, multiply.right()).value());
                assertEquals(4, assertInstanceOf(IntegerLiteral.class, subtract.right()).value());
                assertInstanceOf(Conditional.class, returning.expression().orElseThrow());
            }
        }
    }

    @Test
    void missingOperandAndSemanticallyInvalidOperandRemainDistinct() throws Exception {
        final var missing = fixture("t_5_7_1_002.fail.cpp");
        final var wrongType = fixture("t_5_7_1_003.fail.cpp");
        try (var parser = CppDeclarationTest.syntaxParser()) {
            final var error = assertThrows(CppParser.SyntaxException.class, () -> parser.parse(missing));
            final int position = missing.text().indexOf(';');
            assertEquals(missing.fragment(position, position + 1), error.fragment());

            // Dereference of an integer has legal syntax. A later pass will reject its type.
            final var node = CppDeclarationTest.statements(parser.parse(wrongType)).getFirst();
            final var declarator = assertInstanceOf(Declaration.class, node).declarators().getFirst();
            final var addition = assertInstanceOf(Addition.class, declarator.initializer().orElseThrow());
            final var dereference = assertInstanceOf(Dereference.class, addition.right());
            assertEquals(2, assertInstanceOf(IntegerLiteral.class, dereference.operand()).value());
        }
    }

    private static StringSource fixture(final String file) throws Exception {
        final var path = Path.of("specifications", "cpp", "03", "tests", "5.7-1", file);
        return new StringSource(file, Files.readString(path));
    }
}
