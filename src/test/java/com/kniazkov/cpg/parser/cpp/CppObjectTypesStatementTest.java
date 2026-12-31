/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppFunctionPointerObjectTest.object;
import static com.kniazkov.cpg.parser.cpp.CppIncompleteObjectTypeStatementTest.*;

import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.DeclarationKind;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9/9", title = "Object Types", missing = {
    "The exact cassert source uses a declaration-only stub for analyzer input; the real standard header, assertion macro and runtime assertion evaluation are not proved.",
    "Object category is derived for modeled kinds only; full enumeration and pointer-to-member types and unproved qualified class forms remain deferred (tasks #412, #424, #409).",
    "Reference binding and general object layout or storage are not inferred by this category (tasks #448, #454; target representation task #514)."
})
class CppObjectTypesStatementTest {
    @Test
    void exactOriginalWithExplicitDeclarationOnlyCassertBoundary() throws Exception {
        final Path file = CORPUS.resolve("3.9-9/t_3_9_9_001.cpp");
        final String source = Files.readString(file);
        assertTrue(source.startsWith("#include <cassert>\n"));
        // Native validation uses the unmodified original and the real standard
        // header. The analyzer deliberately sees a declaration-only stub.
        final var config = ParserConfiguration.builder(Language.CPP03)
            .sourceProvider(SourceProvider.inMemory(Map.of("headers/cassert", "void assert(bool);\n")))
            .translationUnit(new TranslationUnitOptions(Path.of(""), List.of(Path.of("headers")), List.of())).build();
        try (var parser = new Parser(config)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var value = object(graph, "value");
                final var p = object(graph, "p");
                final var integer = type(graph, value);
                final var pointer = type(graph, p);
                assertEquals(ComputedType.Kind.INT, integer.kind());
                assertTrue(integer.isObjectType());
                assertEquals(ComputedType.Kind.POINTER, pointer.kind());
                assertTrue(pointer.isObjectType());
                final var qualified = element(graph, pointer);
                assertEquals(CvQualifiers.CONST, qualified.qualifiers());
                assertTrue(qualified.isObjectType());
                assertSame(integer, target(graph, qualified, Relation.TYPE_UNQUALIFIED));
                final var address = assertInstanceOf(AddressOf.class, p.initializer().orElseThrow());
                assertEquals("&value", text(source, address));
                assertEquals(List.of(value), targets(graph, address.operand(), Relation.REFERS_TO));
                assertSame(integer, element(graph, type(graph, address)));
                final var conversion = assertInstanceOf(ImplicitConversion.class, target(graph, p, Relation.HAS_CONVERSION));
                assertSame(address, target(graph, conversion, Relation.CONVERSION_SOURCE));
                assertSame(pointer, type(graph, conversion));
                final var call = graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
                    .filter(n -> n.name().equals("assert")).findFirst().orElseThrow();
                final var stub = function(graph, "assert");
                assertEquals(DeclarationKind.DECLARATION_ONLY, graph.declarationKind(stub).orElseThrow());
                assertTrue(stub.bodyOptional().isEmpty());
                assertEquals(List.of(stub), targets(graph, call, Relation.CALLS));
                assertEquals("assert(*p == 1)", text(source, call));
                assertEquals(ComputedType.Kind.VOID, type(graph, call).kind());
                assertFalse(type(graph, stub).isObjectType());
                assertFalse(graph.functionType(stub).orElseThrow().isObjectType());
                final var condition = call.arguments().getFirst();
                assertEquals(ComputedType.Kind.BOOL, type(graph, condition).kind());
                final var dereference = graph.treeNodes().stream().filter(Dereference.class::isInstance).map(Dereference.class::cast)
                    .findFirst().orElseThrow();
                assertEquals("*p", text(source, dereference));
                assertSame(qualified, type(graph, dereference));
                assertTrue(graph.property(condition, Properties.BOOLEAN_CONSTANT_VALUE).isEmpty());
                assertTrue(graph.incoming(call, Relation.DFG_RETURN).isEmpty()); // no body or macro semantics
            }
        }
    }

    @Test
    void exactMarkdownTypeFragmentsInSeparateAliasWitness() throws Exception {
        final String markdown = Files.readString(Path.of("specifications/cpp/03/statements/3.9-9.md"));
        final Path file = FIXTURES.resolve("object-category-type-vectors.cpp");
        final String source = Files.readString(file);
        assertEquals("typedef int I; typedef int& R; typedef void V;\n", source);
        for (final String spelling : List.of("int", "int&", "void")) assertTrue(markdown.contains("`" + spelling + "`"));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource(file.toString(), source)))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var i = type(graph, object(graph, "I"));
                final var r = type(graph, object(graph, "R"));
                final var v = type(graph, object(graph, "V"));
                assertEquals(ComputedType.Kind.INT, i.kind());
                assertTrue(i.isObjectType());
                assertEquals(ComputedType.Kind.REFERENCE, r.kind());
                assertSame(i, element(graph, r));
                assertFalse(r.isObjectType());
                assertEquals(ComputedType.Kind.VOID, v.kind());
                assertFalse(v.isObjectType());
            }
        }
    }

    @Test
    void distinctActualFunctionCvArrayAndIncompleteClassCategories() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("object-category-modeled-witness.cpp"));
        assertEquals("typedef int F(int); const int cv=1; int a[2]; struct S; extern S s;\n", source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
                final var signature = type(graph, object(graph, "F"));
                assertEquals(ComputedType.Kind.FUNCTION, signature.kind());
                assertFalse(signature.isObjectType());
                final var cv = type(graph, object(graph, "cv"));
                assertEquals(CvQualifiers.CONST, cv.qualifiers());
                assertTrue(cv.isObjectType());
                final var a = type(graph, object(graph, "a"));
                assertEquals(ComputedType.Kind.ARRAY, a.kind());
                assertTrue(a.isObjectType());
                final var forward = ((TranslationUnit) graph.root()).classes().getFirst();
                assertFalse(forward.isDefinition());
                final var s = type(graph, object(graph, "s"));
                assertSame(s, type(graph, forward));
                assertTrue(s.isObjectType()); // incomplete does not mean non-object
                assertSame(forward, target(graph, s, Relation.TYPE_DECLARATION));
            }
        }
        new CppIncompleteClassArrayTest().derivedObjectCategoryCoversAllModeledKindsWithoutWireMetadata();
    }

    @Test
    void actualVoidObjectDiagnosticsNotConfusedWithValidNonObjectTypeUses() throws Exception {
        final var evidence = new CppIncompleteClassArrayTest();
        evidence.actualVoidObjectsAreNotTypedefsFunctionsOrPointers();
        evidence.selectedProductsAndOffKeepSameTypesAndIndependentProducts();
    }
}
