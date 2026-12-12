/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.Declaration;
import com.kniazkov.cpg.tree.Node;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import com.kniazkov.cpg.tree.cpp.AccessLabel;
import com.kniazkov.cpg.tree.cpp.AccessLabel.Visibility;
import com.kniazkov.cpg.tree.cpp.CppClass;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
@Statement(corpus = "cpp/03", id = "11.1/1", title = "Access Specifiers")
class CppAccessSpecifierStatementTest {

    @Test
    void consecutiveAndRepeatedLabelsSetVisibilityUntilTheNextLabelOrClassEnd() throws Exception {
        final var source = new StringSource("""
            class X { int a; public: int b; protected: int c; public: private: int d; public: int e; };
            class Y { int f; };
            """);
        try (var parser = CppDeclarationTest.syntaxParser()) {
            for (final var graph : CppDeclarationTest.roundTrip(parser.parse(source))) {
                final var classes = ((TranslationUnit) graph.root()).classes();
                final var names = new ArrayList<String>();
                final var access = new ArrayList<Visibility>();
                for (final CppClass type : classes) {
                    Visibility current = type.defaultVisibility();
                    for (final Node member : type.members()) {
                        if (member instanceof AccessLabel label) {
                            current = label.visibility();
                        } else {
                            final var field = assertInstanceOf(Declaration.class, member);
                            names.add(field.declarators().getFirst().name());
                            access.add(current);
                        }
                    }
                }
                assertEquals(List.of("a", "b", "c", "d", "e", "f"), names);
                assertEquals(List.of(Visibility.PRIVATE, Visibility.PUBLIC, Visibility.PROTECTED,
                    Visibility.PRIVATE, Visibility.PUBLIC, Visibility.PRIVATE), access);
                final var labels = classes.getFirst().members().stream().filter(AccessLabel.class::isInstance)
                    .map(AccessLabel.class::cast).map(AccessLabel::visibility).toList();
                assertEquals(List.of(Visibility.PUBLIC, Visibility.PROTECTED, Visibility.PUBLIC,
                    Visibility.PRIVATE, Visibility.PUBLIC), labels);
            }
        }
    }
}
