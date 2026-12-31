/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;
import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.DeclarationTypePass;
import com.kniazkov.cpg.analysis.DiagnosticCodes;
import com.kniazkov.cpg.analysis.DiagnosticCollector;
import com.kniazkov.cpg.analysis.GraphPassGroup;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.parser.cpp.CppTargetDataModel;
import com.kniazkov.cpg.tree.*;
import com.kniazkov.cpg.tree.cpp.Sizeof;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9/7", title = "Completion of Types", missing = {
    "The original positive example proves the class and array declaration identities but repeated ordinary-object use lookup, assignment and the returned conditional value are not inferred; native execution is not CPG execution.",
    "General initializer-derived array bounds, omitted-bound definitions using an earlier declaration, unsupported storage/linkage and cross-translation-unit reconciliation remain deferred (tasks #455, #456, #461, #486, #492).",
    "Numeric class layout and alignment, and unsupported nested or qualified class contexts remain unproved (tasks #393, #409, #514)."
})
class CppCompletionOfTypesTest {
    private static final Path CORPUS = Path.of("specifications/cpp/03/tests/3.9-7");
    private static final Path FIXTURES = Path.of("src/test/resources/fixtures/cpp/03/declarations");

    @Test
    void exactGoatSeparatesClassIdentityAndArrayEntityRefinement() throws Exception {
        new CppArrayCompletionTest().exactGoatRetainsWrittenBoundsAndCanonicalClassAcrossCompletion();
        new CppIncompleteClassSizeofTest().groupedVariablesAliasesCvAndKnownBoundArraysHaveOnlySizeTypeAfterCompletion();
    }

    @Test
    void actualOriginalT1KeepsPriorUnprovedObjectUseAndKnownClassIdentity() throws Exception {
        final String source = Files.readString(CORPUS.resolve("t_3_9_7_001.cpp"));
        assertEquals("class X;\n\nextern X* xp;\nX* xp;\nextern int arr[];\n\nstruct X { int i; };\nint arr[10];\n\n"
            + "int main() {\n    X x;\n    xp = &x;\n    return xp == &x ? 0 : 1;\n}\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var unit = (TranslationUnit)graph.root();
                final var anchor = unit.classes().getFirst();
                final var clazz = type(graph,anchor);
                assertTrue(unit.classes().getLast().isDefinition());
                assertSame(clazz,type(graph,unit.classes().getLast()));
                assertEquals(List.of(anchor),targets(graph,clazz,Relation.TYPE_DECLARATION));
                final var xp = objects(graph,"xp");
                assertEquals(2,xp.size());
                final var pointer = type(graph,xp.getFirst());
                assertSame(pointer,type(graph,xp.getLast()));
                assertSame(clazz,element(graph,pointer));
                assertTrue(xp.stream().allMatch(d -> graph.declarationEntity(d).isEmpty()));
                assertEntity(graph,objects(graph,"arr"),10);
                final var x = object(graph,"x");
                assertSame(clazz,type(graph,x));
                final var vars = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast).toList();
                assertEquals(2,vars.stream().filter(v -> v.name().equals("xp")).count());
                for (final var v : vars) {
                    if (v.name().equals("xp")) {
                        assertTrue(targets(graph,v,Relation.REFERS_TO).isEmpty());
                        assertTrue(targets(graph,v,Relation.HAS_TYPE).isEmpty());
                        assertTrue(graph.incoming(v,Relation.DFG_READ).isEmpty());
                    } else {
                        assertEquals("x",v.name());
                        assertEquals(List.of(x),targets(graph,v,Relation.REFERS_TO));
                        assertSame(clazz,type(graph,v));
                    }
                }
                final var assignment = graph.treeNodes().stream().filter(Assignment.class::isInstance).map(Assignment.class::cast)
                    .findFirst().orElseThrow();
                assertEquals("xp = &x",text(source,assignment));
                assertEquals(Set.of(assignment.right()),graph.incoming(assignment,Relation.DFG_WRITE));
                assertTrue(targets(graph,assignment,Relation.HAS_TYPE).isEmpty());
                final var conditional = CppFunctionTypeTest.returned(function(graph,"main"));
                assertEquals("xp == &x ? 0 : 1",text(source,conditional));
                assertTrue(targets(graph,conditional,Relation.HAS_TYPE).isEmpty());
                assertTrue(graph.property(conditional,Properties.CONSTANT_VALUE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
        }
    }

    @Test
    void actualOriginalT2AndExactGoatReportOnlyWrittenAliasObjectName() throws Exception {
        for (final var file : List.of(CORPUS.resolve("t_3_9_7_002.fail.cpp"),FIXTURES.resolve("incomplete-array-alias.cpp"))) {
            final String source = Files.readString(file);
            final boolean original = file.startsWith(CORPUS);
            assertEquals(original ? "typedef int UNKA[];\n\nUNKA arr;\n" : "typedef int UNKA[]; UNKA arr;\n",source);
            for (final var level : List.of(DiagnosticLevel.INFO,DiagnosticLevel.OFF)) {
                try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).diagnosticLevel(level).build())) {
                    for (final var graph : variants(parser.parse(new StringSource(file.toString(),source)))) {
                        final var alias = object(graph,"UNKA");
                        final var arr = object(graph,"arr");
                        assertSame(type(graph,alias),type(graph,arr));
                        assertTrue(type(graph,arr).arrayBound().isEmpty());
                        assertEquals(ComputedType.Kind.INT,element(graph,type(graph,arr)).kind());
                        assertEquals(List.of(alias),targets(graph,base(graph,arr),Relation.REFERS_TO));
                        assertTrue(graph.declarationEntity(arr).isEmpty());
                        final var errors = DiagnosticCollector.collect(graph,level);
                        if (level == DiagnosticLevel.OFF) assertTrue(errors.isEmpty());
                        else {
                            assertEquals(1,errors.size());
                            assertDiagnostic(graph,source,arr,errors.getFirst());
                            final var span = errors.getFirst().fragment().orElseThrow();
                            assertEquals(original ? 26 : 25,span.begin().offset());
                            assertEquals(original ? 29 : 28,span.end().offset());
                            assertEquals(file.toString(),span.source().name());
                        }
                    }
                }
            }
        }
    }

    @Test
    void capturesAndAliasChainsRemainUnknownDespiteOtherKnownBoundObjects() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("array-alias-capture.cpp"));
        assertEquals("typedef int A[]; A* p; extern A arr; int arr[3]; A* q;\n",source);
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var alias = type(graph,object(graph,"A"));
                final var p = type(graph,object(graph,"p"));
                assertSame(p,type(graph,object(graph,"q")));
                assertSame(alias,element(graph,p));
                assertTrue(alias.arrayBound().isEmpty());
                assertEntity(graph,objects(graph,"arr"),3);
                assertSame(alias,type(graph,objects(graph,"arr").getFirst()));
                assertTrue(DiagnosticCollector.collect(graph).isEmpty());
            }
            final String chains = "typedef int A[]; typedef A B; B bad; const B cv; volatile B v; const volatile B both; "
                + "extern B ext; B *p; void f(){typedef B Local; Local block; Local* okay;} B initialized={1,2}; "
                + "typedef char C[]; C text=\"x\"; extern int inherited[2]; int inherited[]; int tail;";
            for (final var graph : variants(parser.parse(chains))) {
                final var errors = DiagnosticCollector.collect(graph).stream()
                    .filter(d -> d.code().equals(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION)).toList();
                assertEquals(List.of("bad","cv","v","both","block"),errors.stream().map(d -> d.parameters().getFirst()).toList());
                for (final var error : errors) assertDiagnostic(graph,chains,object(graph,error.parameters().getFirst()),error);
                assertSame(type(graph,object(graph,"A")),type(graph,object(graph,"B")));
                assertSame(type(graph,object(graph,"A")),type(graph,object(graph,"bad")));
                assertSame(type(graph,object(graph,"A")),element(graph,type(graph,object(graph,"p"))));
                // General brace-list initialization is still recovered syntax.
                assertTrue(objects(graph,"initialized").isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).stream().anyMatch(d -> d.phase()==Diagnostic.Phase.SYNTAX
                    && d.fragment().orElseThrow().begin().offset() >= chains.indexOf("initialized")
                    && d.fragment().orElseThrow().begin().offset() < chains.indexOf("typedef char")));
                final var text = object(graph,"text");
                assertTrue(text.initializer().isPresent());
                assertSame(type(graph,object(graph,"C")),type(graph,text));
                assertTrue(type(graph,text).arrayBound().isEmpty());
                assertTrue(targets(graph,text,Relation.HAS_DIAGNOSTIC).isEmpty());
                assertTrue(type(graph,objects(graph,"inherited").getLast()).arrayBound().isEmpty());
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
            }
        }
    }

    @Test
    void everyCvVariantRetainsClassAndArrayIdentityAtActualCompletenessPoints() throws Exception {
        final String source = Files.readString(FIXTURES.resolve("class-array-cv-completion.cpp"));
        for (final var model : List.of(CppTargetDataModel.ILP32,CppTargetDataModel.LP64)) {
            try (var parser = new Parser(Language.CPP03)) {
                for (final var graph : variants(parser.parse(new StringSource("cv.cpp",source),
                    TranslationUnitOptions.DEFAULT.withCppDataModel(model)))) {
                    final var unit = (TranslationUnit)graph.root();
                    final var anchor = unit.classes().getFirst();
                    final var canonical = type(graph,anchor);
                    assertSame(canonical,type(graph,unit.classes().getLast()));
                    final var ks = type(graph,object(graph,"K"));
                    final var us = type(graph,object(graph,"U"));
                    final List<String> suffixes = List.of("0","c","v","cv");
                    for (int i = 0; i < suffixes.size(); i++) {
                        final String suffix = suffixes.get(i);
                        final CvQualifiers cv = CvQualifiers.values()[i];
                        final var clazz = type(graph,object(graph,"s"+suffix));
                        assertSame(clazz,type(graph,object(graph,"t"+suffix)));
                        assertEquals(cv,clazz.qualifiers());
                        assertEquals(List.of(anchor),targets(graph,clazz,Relation.TYPE_DECLARATION));
                        assertQualification(graph,clazz,canonical,cv);
                        final var known = type(graph,object(graph,"k"+suffix));
                        final var unknown = type(graph,object(graph,"u"+suffix));
                        assertSame(known,type(graph,object(graph,"l"+suffix)));
                        assertSame(unknown,type(graph,object(graph,"w"+suffix)));
                        assertNotSame(known,unknown);
                        assertEquals(BigInteger.TWO,known.arrayBound().orElseThrow());
                        assertTrue(unknown.arrayBound().isEmpty());
                        for (final var array : List.of(known,unknown)) {
                            assertEquals(CvQualifiers.NONE,array.qualifiers());
                            assertEquals(cv,graph.effectiveCvQualifiers(array).orElseThrow());
                            assertSame(clazz,element(graph,array));
                        }
                        assertQualification(graph,known,ks,cv);
                        assertQualification(graph,unknown,us,cv);
                        final var pointer = type(graph,object(graph,"p"+suffix));
                        assertSame(pointer,type(graph,object(graph,"q"+suffix)));
                        assertSame(unknown,element(graph,pointer));
                    }
                    final var sizes = graph.treeNodes().stream().filter(Sizeof.class::isInstance).map(Sizeof.class::cast)
                        .sorted(Comparator.comparingInt(n -> n.fragment().orElseThrow().begin().offset())).toList();
                    assertEquals(24,sizes.size());
                    final var errors = DiagnosticCollector.collect(graph);
                    assertEquals(16,errors.size());
                    for (int i=0; i<sizes.size(); i++) {
                        final var size = sizes.get(i);
                        final String name = List.of("s0","sc","sv","scv","k0","kc","kv","kcv","u0","uc","uv","ucv").get(i%12);
                        assertEquals("sizeof("+name+")",text(source,size));
                        final var operand = graph.treeNodes().stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                            .filter(v -> v.name().equals(name) && within(graph,v,size)).findFirst().orElseThrow();
                        assertEquals(List.of(object(graph,name)),targets(graph,operand,Relation.REFERS_TO));
                        if (i>=12 && i<20) {
                            assertEquals(model.equals(CppTargetDataModel.LP64)?ComputedType.Kind.UNSIGNED_LONG:ComputedType.Kind.UNSIGNED_INT,
                                type(graph,size).kind());
                            assertTrue(targets(graph,size,Relation.HAS_DIAGNOSTIC).isEmpty());
                        } else {
                            assertTrue(targets(graph,size,Relation.HAS_TYPE).isEmpty());
                            final var d = assertInstanceOf(Diagnostic.class,targets(graph,size,Relation.HAS_DIAGNOSTIC).getFirst());
                            assertEquals(DiagnosticCodes.INVALID_SIZEOF,d.code());
                            assertEquals(List.of(i<8?"INCOMPLETE_CLASS":"INCOMPLETE_ARRAY"),d.parameters());
                        }
                        assertTrue(graph.property(size,Properties.CONSTANT_VALUE).isEmpty());
                        assertTrue(graph.property(size,Properties.UNSIGNED_CONSTANT_VALUE).isEmpty());
                        assertUnevaluated(graph,size);
                    }
                }
                final var project = parser.parseProject(List.of(new StringSource("a.cpp","struct S; extern S data[2]; struct S {int x;};"),
                    new StringSource("b.cpp","struct S; extern S data[2]; struct S {int y;};")));
                for (final var graph : variants(project)) {
                    final var units = ((Project)graph.root()).translationUnits();
                    final var left = type(graph,units.getFirst().classes().getFirst());
                    final var right = type(graph,units.getLast().classes().getFirst());
                    assertNotSame(left,right);
                    for (final var unit : units) {
                        final var key = type(graph,unit.classes().getFirst());
                        assertSame(key,type(graph,unit.classes().getLast()));
                        assertEquals(List.of(unit.classes().getFirst()),targets(graph,key,Relation.TYPE_DECLARATION));
                        final var data = unit.declarations().stream().filter(Declaration.class::isInstance)
                            .map(Declaration.class::cast).flatMap(group -> group.declarators().stream())
                            .filter(d -> d.name().equals("data")).findFirst().orElseThrow();
                        assertSame(key,element(graph,type(graph,data)));
                        assertEquals(BigInteger.TWO,type(graph,data).arrayBound().orElseThrow());
                        assertTrue(graph.declarationEntity(data).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void unknownAndForeignAliasEvidenceDoNotCreateNewDiagnostics() throws Exception {
        final String source = "typedef int A[]; typedef double A; A ambiguous; Missing unknown; int tail;";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                assertTrue(targets(graph,object(graph,"ambiguous"),Relation.HAS_TYPE).isEmpty());
                assertTrue(targets(graph,object(graph,"unknown"),Relation.HAS_TYPE).isEmpty());
                assertTrue(DiagnosticCollector.collect(graph).stream().noneMatch(d -> d.code().equals(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION)));
                assertEquals(ComputedType.Kind.INT,type(graph,object(graph,"tail")).kind());
            }
        }
        for (final var mode : List.of(AnalysisResult.REFERS_TO,AnalysisResult.HAS_TYPE,AnalysisResult.DECLARATION_ENTITIES,
            AnalysisResult.CFG,AnalysisResult.DFG,AnalysisResult.DIAGNOSTICS)) {
            try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(mode).build())) {
                final var graph = parser.parse("typedef int A[]; A bad;");
                final var errors = DiagnosticCollector.collect(graph);
                final boolean typed = mode == AnalysisResult.HAS_TYPE || mode == AnalysisResult.DECLARATION_ENTITIES || mode == AnalysisResult.DFG;
                assertEquals(typed ? 1 : 0,errors.size(),mode.name());
                if (typed) assertEquals(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION,errors.getFirst().code());
            }
        }
        try (var parser = new Parser(ParserConfiguration.builder(Language.CPP03).analysis(AnalysisResult.DECLARATIONS).build());
             var workers = Executors.newFixedThreadPool(1)) {
            final var graph = parser.parseProject(List.of(new StringSource("a.cpp","typedef int A[];"),
                new StringSource("b.cpp","A bad;")));
            final var units = ((Project)graph.root()).translationUnits();
            final var alias = object(graph,"A");
            final var foreign = graph.edit().addEdge(graph.scope(units.getLast()).orElseThrow(),alias,Relation.DECLARES).create();
            final var bad = object(graph,"bad");
            assertSame(units.getLast(),graph.parent(graph.parent(bad).orElseThrow()).orElseThrow());
            final var checked = GraphPassGroup.run(foreign,List.of(new DeclarationTypePass()),workers);
            assertTrue(DiagnosticCollector.collect(checked).stream().noneMatch(d -> d.code().equals(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION)));
            assertTrue(targets(checked,bad,Relation.HAS_DIAGNOSTIC).isEmpty());
            final var local = parser.parse("typedef int A[]; void f(){A bad;}");
            final var localAlias = object(local,"A");
            final var localBad = object(local,"bad");
            final var extra = local.scope(localBad).orElseThrow();
            final var duplicate = local.edit().addEdge(extra,localAlias,Relation.DECLARES).create();
            assertEquals(2,duplicate.incoming(localAlias,Relation.DECLARES).size());
            final var localChecked = GraphPassGroup.run(duplicate,List.of(new DeclarationTypePass()),workers);
            assertTrue(targets(localChecked,localBad,Relation.HAS_DIAGNOSTIC).isEmpty());
            // Canonical equality of two aliases is not enough if the second
            // declaration has been attached to a contradictory lexical owner.
            final var repeated = parser.parse("typedef int A[]; typedef int A[]; A bad; void f(){int z;}");
            final var repeatedBad = object(repeated,"bad");
            final var repeatedAliases = objects(repeated,"A");
            assertEquals(2,repeatedAliases.size());
            final var extraOwner = repeated.scope(object(repeated,"z")).orElseThrow();
            final var malformed = repeated.edit().addEdge(extraOwner,repeatedAliases.getLast(),Relation.DECLARES).create();
            assertEquals(2,malformed.incoming(repeatedAliases.getLast(),Relation.DECLARES).size());
            final var repeatedChecked = GraphPassGroup.run(malformed,List.of(new DeclarationTypePass()),workers);
            assertTrue(type(repeatedChecked,repeatedBad).arrayBound().isEmpty()); // Retain existing type recovery.
            assertTrue(targets(repeatedChecked,repeatedBad,Relation.HAS_DIAGNOSTIC).isEmpty());

        }
    }

    private static void assertQualification(final Graph graph, final ComputedType variant, final ComputedType base, final CvQualifiers cv) {
        if (cv==CvQualifiers.NONE) {
            assertSame(base,variant);
            assertTrue(targets(graph,variant,Relation.TYPE_UNQUALIFIED).isEmpty());
        } else {
            assertNotSame(base,variant);
            assertEquals(List.of(base),targets(graph,variant,Relation.TYPE_UNQUALIFIED));
        }
    }

    private static boolean within(final Graph graph, final Node node, final Node owner) {
        for (Node current=node;current!=null;current=graph.parent(current).orElse(null)) {
            if (current==owner) return true;
        }
        return false;
    }

    private static void assertUnevaluated(final Graph graph, final Sizeof size) {
        for (final Node node : graph.treeNodes()) {
            for (Node parent=graph.parent(node).orElse(null);parent!=null;parent=graph.parent(parent).orElse(null)) {
                if (parent!=size) continue;
                for (final var rel : Relation.values()) {
                    if (rel.name().startsWith("CFG_")||rel.name().startsWith("DFG_")||rel==Relation.CALLS) {
                        assertTrue(graph.incoming(node,rel).isEmpty());
                        assertTrue(targets(graph,node,rel).isEmpty());
                    }
                }
                break;
            }
        }
    }

    private static void assertDiagnostic(final Graph graph, final String source, final Declarator object, final Diagnostic d) {
        assertEquals(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION,d.code());
        assertEquals(List.of(object.name()),d.parameters());
        assertEquals(Diagnostic.Phase.SEMANTIC,d.phase());
        assertEquals(Diagnostic.Severity.ERROR,d.severity());
        assertEquals(object.name(),text(source,d));
        assertEquals(object.fragment().orElseThrow().begin(),d.fragment().orElseThrow().begin());
        assertEquals(object.fragment().orElseThrow().end(),d.fragment().orElseThrow().end());
        assertEquals(List.of(d),targets(graph,object,Relation.HAS_DIAGNOSTIC));
    }

    private static void assertEntity(final Graph graph, final List<Declarator> occurrences, final long bound) {
        assertEquals(2,occurrences.size());
        final var first=type(graph,occurrences.getFirst());
        final var last=type(graph,occurrences.getLast());
        assertNotSame(first,last);
        assertTrue(first.arrayBound().isEmpty());
        assertEquals(BigInteger.valueOf(bound),last.arrayBound().orElseThrow());
        assertSame(element(graph,first),element(graph,last));
        final var entity=graph.declarationEntity(occurrences.getFirst()).orElseThrow();
        assertEquals(occurrences,graph.entityOccurrences(entity));
        assertSame(last,graph.entityType(entity).orElseThrow());
        assertSame(occurrences.getLast(),graph.entityDefinition(entity).orElseThrow());
    }

    private static Identifier base(final Graph graph, final Declarator object) {
        return ((Declaration)graph.parent(object).orElseThrow()).typeIdentifier().orElseThrow();
    }

    private static List<Declarator> objects(final Graph graph, final String name) {
        return graph.treeNodes().stream().filter(Declarator.class::isInstance).map(Declarator.class::cast)
            .filter(d -> d.name().equals(name)).sorted(Comparator.comparingInt(d -> d.fragment().orElseThrow().begin().offset())).toList();
    }

    private static Declarator object(final Graph graph, final String name) {
        final var found=objects(graph,name);
        assertEquals(1,found.size(),name);
        return found.getFirst();
    }

    private static List<Graph> variants(final Graph graph) throws Exception {
        return List.of(graph,CppFunctionTypeTest.roundTrip(graph));
    }
}
