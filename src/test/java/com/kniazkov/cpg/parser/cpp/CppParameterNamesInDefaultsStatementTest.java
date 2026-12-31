/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static com.kniazkov.cpg.parser.cpp.CppDefaultBindingCorpus.*;

import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.4.1/11", title = "Parameter Names in Default Arguments and Initializers", missing = {
    "The exact T1 corpus now has the written struct Widget and proven mem-initializer field/parameter references; direct object-initialization still recovers (#386).",
    "T2 proves parameter shadowing in ordinary default expressions, but general class/member and qualified constructor (#415), namespace/qualified lookup (#395), template contexts (#550) and unsupported or unresolved scopes are not generalized.",
    "Complete initialization constraints and effective evaluation of omitted arguments remain unproved (#384)."
})
class CppParameterNamesInDefaultsStatementTest {
    @Test
    void t1ExactStructCorpusBindsInitializerAndRetainsObjectRecovery() throws Exception {
        final var original = original("3.4.1/11");
        for (final var graph : original.graphs()) {
            final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
            final var widget = unit.classes().getFirst();
            assertEquals(com.kniazkov.cpg.tree.cpp.CppClass.Key.STRUCT, widget.key());
            final var field = object(graph,"stored");
            final var ctor = assertInstanceOf(Constructor.class,widget.members().getLast());
            final var parameter = ctor.parameters().getFirst();
            final var initializer = ctor.initializers().getFirst();
            final var argument = assertInstanceOf(Variable.class,initializer.arguments().getFirst());
            assertEquals("stored(stored)",text(original.source(),initializer));
            assertEquals(List.of(field),targets(graph,initializer.identifier(),Relation.REFERS_TO));
            assertEquals(List.of(parameter),targets(graph,argument,Relation.REFERS_TO));
            assertNotSame(field,parameter);
            assertSame(type(graph,parameter),type(graph,argument));
            assertEquals(ComputedType.Kind.INT,type(graph,argument).kind());
            assertSame(ctor,graph.parent(initializer).orElseThrow());
            final var errors = DiagnosticCollector.collect(graph);
            assertEquals(List.of("expectedToken"),errors.stream().map(Diagnostic::code).toList());
            assertEquals(List.of("SEMICOLON","LEFT_PAREN"),errors.getFirst().parameters());
            assertEquals("Widget w(5);",text(original.source(),errors.getFirst()));
            final var error = errors.getFirst();
            assertEquals(Diagnostic.Phase.SYNTAX,error.phase());
            assertEquals(original.path().toString(),error.fragment().orElseThrow().source().name());
            assertEquals(original.source().indexOf("Widget w"),error.fragment().orElseThrow().begin().offset());
            final var main = onlyFunction(graph,"main");
            assertTrue(main.body().statements().getFirst() instanceof SyntaxError);
            final var returned = assertInstanceOf(IntegerLiteral.class,CppFunctionTypeTest.returned(main));
            assertEquals(0,returned.value());
            final var missing = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(v -> v.name().equals("w")).findFirst().orElseThrow();
            assertTrue(targets(graph,missing,Relation.REFERS_TO).isEmpty());
            assertTrue(targets(graph,missing,Relation.HAS_TYPE).isEmpty());
            final var probe = call(graph,"assert");
            assertTrue(targets(graph,probe,Relation.CALLS).isEmpty());
        }
    }

    @Test
    void independentClassWitnessDistinguishesMemInitializerFieldFromParameterExpression() throws Exception {
        // This is a supported independent class declaration, not a modified corpus T1.
        final String source = "class Widget { public: int stored; Widget(int stored) : stored(stored) {} };\nint tail(){return 1;}\n";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource("class-widget.cpp",source)))) {
                final var unit = assertInstanceOf(TranslationUnit.class,graph.root());
                final var clazz = unit.classes().getFirst();
                assertEquals("Widget",clazz.name());
                final var field = object(graph,"stored");
                final var ctor = clazz.members().stream().filter(Constructor.class::isInstance)
                    .map(Constructor.class::cast).findFirst().orElseThrow();
                final var parameter = ctor.parameters().getFirst();
                final var init = ctor.initializers().getFirst();
                final var id = init.identifier();
                final var argument = assertInstanceOf(Variable.class,init.arguments().getFirst());
                assertNotSame(field,parameter);
                assertEquals("stored(stored)",text(source,init));
                assertEquals("stored",text(source,id));
                assertEquals("stored",text(source,argument));
                assertNotEquals(id.fragment().orElseThrow().begin(),argument.fragment().orElseThrow().begin());
                assertSame(ctor,graph.parent(init).orElseThrow());
                assertSame(init,graph.parent(id).orElseThrow());
                assertSame(init,graph.parent(argument).orElseThrow());
                assertEquals(List.of(field),targets(graph,id,Relation.REFERS_TO));
                assertEquals(List.of(parameter),targets(graph,argument,Relation.REFERS_TO));
                assertSame(type(graph,parameter),type(graph,argument));
                assertEquals(ComputedType.Kind.INT,type(graph,argument).kind());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void t2TextualDefaultWitnessParameterHidesEnclosingNameEvenWhenItsUseIsInvalid() throws Exception {
        final String source = "int stored; int f(int stored,int x=stored); int self(int stored=stored); int tail(){return stored;}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(new StringSource("param-shadow-default.cpp",source)))) {
                final var global = object(graph,"stored");
                final var f = onlyFunction(graph,"f");
                final var self = onlyFunction(graph,"self");
                final var outer = f.parameters().getFirst();
                final var second = f.parameters().getLast();
                final var own = self.parameters().getFirst();
                final var a = second.defaultArgument().orElseThrow();
                final var b = own.defaultArgument().orElseThrow();
                assertEquals(List.of(outer),targets(graph,a,Relation.REFERS_TO));
                assertEquals(List.of(own),targets(graph,b,Relation.REFERS_TO));
                assertEquals(List.of(global),targets(graph,CppFunctionTypeTest.returned(onlyFunction(graph,"tail")),Relation.REFERS_TO));
                for (final var value : List.of(a,b)) {
                    assertTrue(graph.property(value,Properties.INVALID_DEFAULT_NAME).orElse(false));
                    assertTrue(targets(graph,value,Relation.HAS_TYPE).isEmpty());
                    noStoredExecution(graph,value);
                }
                final var findings = DiagnosticCollector.findings(graph);
                assertEquals(2,findings.size());
                exactFinding(source,findings.getFirst(),a,DiagnosticCodes.INVALID_DEFAULT_NAME,List.of("stored"));
                exactFinding(source,findings.getLast(),b,DiagnosticCodes.INVALID_DEFAULT_NAME,List.of("stored"));
            }
        }
    }
}
