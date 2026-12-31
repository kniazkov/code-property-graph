/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */
package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;
import static com.kniazkov.cpg.parser.cpp.CppParameterAdjustmentTest.*;

import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.analysis.dataflow.DirectCallFlow;
import com.kniazkov.cpg.graph.EffectiveArguments;
import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.graph.Relation;
import com.kniazkov.cpg.parser.*;
import com.kniazkov.cpg.tree.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CppEffectiveDefaultApplicationTest {
    @Test
    void exactGoatSelectedProductsRetainWrittenSyntaxAndProveOnlyIdentityApplication() throws Exception {
        final var path = Path.of("src/test/resources/fixtures/cpp/03/functions/effective-default-arguments.cpp");
        final var source = Files.readString(path);
        assertEquals("int next(); int f(int x = next()); int g() { return f() + f(2); }\n",source);
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CALLS),
            List.of(AnalysisResult.DFG),List.of(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.HAS_TYPE),List.of(AnalysisResult.CALL_LOOKUP),List.of(AnalysisResult.DEFAULT_ARGUMENTS),
            List.of(AnalysisResult.REFERS_TO),List.of(AnalysisResult.CFG),List.of(AnalysisResult.DIAGNOSTICS))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            final boolean executed = selected.isEmpty() || selected.contains(AnalysisResult.CALLS)
                || selected.contains(AnalysisResult.DFG);
            try (var parser = new Parser(config.build())) {
                for (final var graph : variants(parser.parse(new StringSource(path.toString(),source)))) {
                    final var f = function(graph,"f");
                    final var p = f.parameters().getFirst();
                    final var stored = assertInstanceOf(NamedCall.class,p.defaultArgument().orElseThrow());
                    final var calls = calls(graph,"f");
                    assertEquals(List.of(0,1),calls.stream().map(c -> c.arguments().size()).toList());
                    assertEquals("f()",text(source,calls.getFirst()));
                    assertEquals("f(2)",text(source,calls.getLast()));
                    assertSame(p,graph.parent(stored).orElseThrow());
                    noStoredExecution(graph,stored);
                    if (executed) {
                        final var defaulted = complete(graph,calls.getFirst(),f);
                        final var explicit = complete(graph,calls.getLast(),f);
                        assertEquals(List.of(function(graph,"next")),targets(graph,stored,Relation.DEFAULT_CALL_TARGET));
                        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,defaulted.slots().getFirst());
                        assertApplication(graph,calls.getFirst(),slot,p);
                        assertEquals(path.toString(),slot.application().fragment().orElseThrow().source().name());
                        assertSame(calls.getLast().arguments().getFirst(),assertInstanceOf(EffectiveArguments.Written.class,explicit.slots().getFirst()).source());
                        assertEquals(1,graph.nodes().stream().filter(DefaultApplication.class::isInstance).count());
                        assertSame(type(graph,f),type(graph,CppFunctionTypeTest.returned(function(graph,"g"))));
                    } else {
                        for (final var call : calls) {
                            assertFalse(graph.hasEffectiveArgumentFacts(call));
                            assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                            assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                        }
                        assertTrue(graph.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
                    }
                    assertTrue(targets(graph,p,Relation.HAS_CONVERSION).isEmpty());
                    assertTrue(graph.incoming(calls.getFirst(),Relation.DFG_RETURN).isEmpty());
                    if (!selected.isEmpty() && !selected.contains(AnalysisResult.DEFAULT_ARGUMENTS))
                        assertFalse(graph.hasDefaultArgumentFacts(f));
                }
            }
        }
    }

    @Test
    void contextualEvaluationsBelongToTheirActualSlotsWithoutOrderingIndependentArguments() throws Exception {
        final String source = "int next(); int f(int a,int b=next(),int c=2); "
            + "int run(){return f(1)+f(1)+f(4,5,6);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var uses = calls(graph,"f");
                final var seen = new HashSet<Node>();
                for (final var use : uses) {
                    final var plan = graph.effectiveArguments(use).orElseThrow();
                    final var evaluations = graph.incoming(use,Relation.CFG_DEFAULT_CALL);
                    assertEquals(3-use.arguments().size(),evaluations.size());
                    for (final var slot : plan.slots()) if (slot instanceof EffectiveArguments.Defaulted value) {
                        final Node occurrence = graph.incoming(value.application(),Relation.CFG_DEFAULT_APPLICATION)
                            .stream().findFirst().orElseThrow();
                        assertInstanceOf(DefaultEvaluation.class,occurrence);
                        assertTrue(seen.add(occurrence));
                        assertTrue(evaluations.contains(occurrence));
                        assertEquals(List.of(value.source()),targets(graph,occurrence,Relation.CFG_DEFAULT_ORIGIN));
                        final var originalRange = value.source().fragment().orElseThrow();
                        final var actualRange = occurrence.fragment().orElseThrow();
                        assertEquals(originalRange.source().name(),actualRange.source().name());
                        assertEquals(originalRange.begin(),actualRange.begin());
                        assertEquals(originalRange.end(),actualRange.end());
                        assertEquals(value.source() instanceof NamedCall ? List.of(function(graph,"next")) : List.of(),
                            targets(graph,occurrence,Relation.CFG_DEFAULT_CALL_TARGET));
                        assertTrue(targets(graph,occurrence,Relation.CFG_NEXT).isEmpty());
                        assertTrue(targets(graph,occurrence,Relation.CALLS).isEmpty());
                        assertTrue(graph.parent(occurrence).isEmpty());
                        noStoredExecution(graph,value.source());
                        final Node group = graph.incoming(occurrence,Relation.CFG_EVALUATES).stream().findFirst().orElseThrow();
                        assertInstanceOf(UnorderedEvaluation.class,group);
                        assertEquals(List.of(use),targets(graph,group,Relation.CFG_NEXT));
                        assertEquals(3,targets(graph,group,Relation.CFG_EVALUATES).size());
                    }
                }
                assertEquals(4,seen.size());
            }
        }
    }

    @Test
    void selectedContextPreservesSuppressionAndRequiresTheExistingConversionProduct() throws Exception {
        final String source = "int next(); double f(double=next()); int i(int=next()); "
            + "int run(){if(i())return sizeof(i());return i(); i();} double converted(){return f();}";
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CFG),
            List.of(AnalysisResult.CFG,AnalysisResult.HAS_TYPE),List.of(AnalysisResult.CALLS),
            List.of(AnalysisResult.DFG),List.of(AnalysisResult.CFG,AnalysisResult.CALLS),
            List.of(AnalysisResult.CFG,AnalysisResult.CALLS,AnalysisResult.HAS_TYPE))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            final boolean enabled = selected.isEmpty() || selected.contains(AnalysisResult.DFG)
                || selected.contains(AnalysisResult.CFG) && selected.contains(AnalysisResult.CALLS);
            try (var parser = new Parser(config.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var i = calls(graph,"i");
                    assertEquals(4,i.size());
                    assertEquals(enabled ? 1 : 0,graph.incoming(i.getFirst(),Relation.CFG_DEFAULT_CALL).size());
                    assertTrue(graph.incoming(i.get(1),Relation.CFG_DEFAULT_CALL).isEmpty()); // sizeof
                    assertEquals(enabled ? 1 : 0,graph.incoming(i.get(2),Relation.CFG_DEFAULT_CALL).size());
                    assertTrue(graph.incoming(i.getLast(),Relation.CFG_DEFAULT_CALL).isEmpty()); // unreachable
                    final var occurrence = graph.incoming(calls(graph,"f").getFirst(),Relation.CFG_DEFAULT_CALL);
                    assertEquals(enabled && (selected.isEmpty() || selected.contains(AnalysisResult.HAS_TYPE)) ? 1 : 0,
                        occurrence.size());
                    if (enabled) {
                        final Node point = graph.incoming(i.getFirst(),Relation.CFG_DEFAULT_CALL).iterator().next();
                        assertEquals(List.of(i.getFirst()),targets(graph,point,Relation.CFG_NEXT));
                        assertFalse(graph.incoming(point,Relation.CFG_NEXT).isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void opaqueDefaultNeverAddsStaleDefinitionsForGuaranteedWrittenOperands() throws Exception {
        final String source = "int f(int a,int b=1); int inner(int z=2); "
            + "int simple(){int x=0; f(++x); return x;} "
            + "int nested(){int x=0; f(f(++x)); return x;} "
            + "int conditional(int c){int x=0; f(c ? ++x : ++x); return x;} "
            + "int innerOnly(){return f(inner());}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                for (final String name : List.of("simple","nested","conditional")) {
                    final var run = function(graph,name);
                    final var returned = CppFunctionTypeTest.returned(run);
                    final var definitions = graph.incoming(returned,Relation.DFG_READ);
                    assertEquals(name.equals("conditional") ? 2 : 1,definitions.size(),name);
                    assertTrue(definitions.stream().allMatch(PreIncrement.class::isInstance),name);
                }
                final var subcall = calls(graph,"inner").getFirst();
                final Node occurrence = graph.incoming(subcall,Relation.CFG_DEFAULT_CALL).iterator().next();
                assertFalse(graph.incoming(occurrence,Relation.CFG_EVALUATES).isEmpty());
                assertEquals(List.of(subcall),targets(graph,occurrence,Relation.CFG_NEXT));
            }
        }
    }

    @Test
    void repeatedCallsOwnDistinctApplicationsForEachTrailingPosition() throws Exception {
        final String source = "int next(); int f(int a,int b=next(),int c=2); "
            + "int run(){return f(1)+f(1)+f(4,5,6);}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var f = function(graph,"f");
                final var calls = calls(graph,"f");
                final var applications = new HashSet<DefaultApplication>();
                for (final var call : calls) {
                    final var plan = complete(graph,call,f);
                    assertEquals(List.of(0,1,2),plan.slots().stream().map(EffectiveArguments.Slot::position).toList());
                    for (final var slot : plan.slots()) {
                        if (slot.position() < call.arguments().size()) {
                            assertSame(call.arguments().get(slot.position()),assertInstanceOf(EffectiveArguments.Written.class,slot).source());
                        } else {
                            final var value = assertInstanceOf(EffectiveArguments.Defaulted.class,slot);
                            assertApplication(graph,call,value,f.parameters().get(slot.position()));
                            assertTrue(applications.add(value.application()));
                        }
                    }
                }
                assertEquals(4,applications.size());
                assertEquals(List.of(1,1,3),calls.stream().map(c -> c.arguments().size()).toList());
                assertSame(type(graph,f),type(graph,CppFunctionTypeTest.returned(function(graph,"run"))));
                for (final var parameter : f.parameters().subList(1,3)) noStoredExecution(graph,parameter.defaultArgument().orElseThrow());
                assertEquals(4,graph.nodes().stream().filter(DefaultApplication.class::isInstance).count());
            }
        }
    }

    @Test
    void actualVisiblePrefixAndLocalPrototypeNeverBorrowLaterOrOuterBody() throws Exception {
        final String source = "int f(int); int f(int=3); int before(){return f();} "
            + "int f(int x){return x;} int after(){return f();} int given(){return f(2);} "
            + "int local(){int f(int=9);return f();} "
            + "int late(int); int early(){return late();} int late(int=1);";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var fs = functions(graph,"f");
                final var calls = calls(graph,"f");
                assertEquals(4,fs.size());
                assertEquals(List.of(0,0,1,0),calls.stream().map(c -> c.arguments().size()).toList());
                final var first = assertInstanceOf(EffectiveArguments.Defaulted.class,complete(graph,calls.getFirst(),fs.getFirst()).slots().getFirst());
                final var second = assertInstanceOf(EffectiveArguments.Defaulted.class,complete(graph,calls.get(1),fs.get(2)).slots().getFirst());
                assertApplication(graph,calls.getFirst(),first,fs.get(1).parameters().getFirst());
                assertApplication(graph,calls.get(1),second,fs.get(1).parameters().getFirst());
                assertNotSame(first.application(),second.application());
                assertSame(first.source(),second.source());
                assertInstanceOf(EffectiveArguments.Written.class,complete(graph,calls.get(2),fs.get(2)).slots().getFirst());
                assertFalse(graph.incoming(calls.get(2),Relation.DFG_RETURN).isEmpty()); // old explicit definition path
                final var local = assertInstanceOf(EffectiveArguments.Defaulted.class,complete(graph,calls.getLast(),fs.getLast()).slots().getFirst());
                assertApplication(graph,calls.getLast(),local,fs.getLast().parameters().getFirst());
                for (final var call : List.of(calls.getFirst(),calls.getLast()))
                    assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                CppEffectiveDefaultDataFlowTest.assertOpaqueFlow(graph,calls.get(1),second,fs.get(2),true);
                final var late = calls(graph,"late").getFirst();
                assertFalse(graph.hasEffectiveArgumentFacts(late));
                assertTrue(targets(graph,late,Relation.CALLS).isEmpty());
            }
        }
    }

    @Test
    void existingDownstreamOrdinaryRulesConsumeOnlyOpaqueCallTypeAndNotDefaultExecution() throws Exception {
        final String source = "int f(int x=1){return x;} int outer(int a){return a;} "
            + "double run(){double value=f(); return outer(f());}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                final var f = function(graph,"f");
                final var outer = function(graph,"outer");
                final var run = function(graph,"run");
                final var calls = calls(graph,"f");
                for (final var call : calls) {
                    final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,complete(graph,call,f).slots().getFirst());
                    assertApplication(graph,call,slot,f.parameters().getFirst());
                    final var boundary = DirectCallFlow.forCall(graph,run,call).orElseThrow();
                    assertEquals(List.of(Set.of(slot.application())),boundary.arguments());
                    assertEquals(Set.of(slot.application()),boundary.resultSources());
                    CppEffectiveDefaultDataFlowTest.assertOpaqueFlow(graph,call,slot,f,true);
                }
                final var value = graph.treeNodes().stream().filter(Declarator.class::isInstance)
                    .map(Declarator.class::cast).filter(d -> d.name().equals("value")).findFirst().orElseThrow();
                final var conversion = assertInstanceOf(ImplicitConversion.class,target(graph,value,Relation.HAS_CONVERSION));
                assertSame(calls.getFirst(),target(graph,conversion,Relation.CONVERSION_SOURCE));
                assertEquals(ComputedType.Kind.DOUBLE,type(graph,conversion).kind());
                final var outerCall = calls(graph,"outer").getFirst();
                assertSame(calls.getLast(),outerCall.arguments().getFirst());
                assertEquals(List.of(outer),targets(graph,outerCall,Relation.CALLS));
                assertSame(type(graph,outer),type(graph,outerCall));
                assertFalse(graph.hasEffectiveArgumentFacts(outerCall));
                final var boundary = DirectCallFlow.forCall(graph,run,outerCall).orElseThrow();
                final var inner = assertInstanceOf(EffectiveArguments.Defaulted.class,
                    graph.effectiveArguments(calls.getLast()).orElseThrow().slots().getFirst()).application();
                assertEquals(List.of(Set.of(inner)),boundary.arguments());
                assertEquals(Set.of(inner),boundary.resultSources());
                final var formal = target(graph,calls.getLast(),Relation.DFG_ARGUMENT);
                assertEquals(List.of(outerCall),targets(graph,formal,Relation.FLOW_CALL));
                assertEquals(List.of(outer.parameters().getFirst()),targets(graph,formal,Relation.FLOW_ORIGIN));
                assertFalse(graph.incoming(outerCall,Relation.DFG_RETURN).isEmpty());
                noStoredExecution(graph,f.parameters().getFirst().defaultArgument().orElseThrow());
            }
        }
    }

    @Test
    void onlyPotentiallyCompetingVisibleDefaultOverloadsBlockLegacyExactSelection() throws Exception {
        record Case(String source,boolean risk,boolean affected) { }
        final var cases = List.of(
            new Case("int f(int); int f(int,int=1); int run(){return f(1);}",true,true),
            new Case("int f(int); int f(int,int); int run(){return f(1);}",false,false),
            new Case("int f(int); int f(int,int=1); int f(int,int); int run(){return f(1);}",true,true),
            new Case("int f(int); int f(int,int); int run(){return f(1);} int f(int,int=1);",false,false),
            new Case("int f(int); int f(int,int,int=1); int run(){return f(1);}",false,true),
            new Case("int f(int); int f(double,int=1); int run(){return f(1);}",true,true),
            new Case("int f(int); int f(int,int=1); int f(int,int=2); int run(){return f(1);}",true,true),
            new Case("int f(int); int f(int,int=1); int run(){int f(int);return f(1);}",false,false));
        try (var parser = new Parser(Language.CPP03)) {
            for (final var value : cases) for (final var graph : variants(parser.parse(value.source()))) {
                final var call = calls(graph,"f").getFirst();
                assertEquals(1,call.arguments().size());
                final var selected = graph.callLookup(call).orElseThrow().candidates().stream()
                    .filter(f -> f.parameters().size()==1).findFirst().orElseThrow();
                assertEquals(value.risk()?List.of():List.of(selected),targets(graph,call,Relation.CALLS),value.source());
                if (value.affected()) unproven(graph,call);
                else assertFalse(graph.hasEffectiveArgumentFacts(call));
                assertTrue(graph.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
            }
        }
    }

    @Test
    void knownConversionAndUnknownOrUnsupportedDefaultContextsStayConservative() throws Exception {
        final String source = "int next(); double conv(double x=next()); double a(){return conv();} "
            + "double b(){return conv(2.0);} int f(int x,int y=1); int bad(){return f(1.5);} "
            + "int unknown(){return f(missing);} int inner(int=1); int outer(int n=inner()); int o(){return outer();} "
            + "int regular(int=1); int (*p)(int)=&regular; int indirect(){return p();} "
            + "int suppressed(){return sizeof(regular());} int explicitSize(){return sizeof(regular(2));} "
            + "void rtti(){typeid(regular()); typeid(regular(2));} void allocation(){new (int)(regular());} "
            + "class C { public: int member(int=1); int body(){return member();} }; "
            + "int memberUse(){C c; return c.member();} int tail(){return 1;}";
        for (final var selection : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CALLS),List.of(AnalysisResult.DFG))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selection.isEmpty()) config.analysis(selection.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(config.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var conv = calls(graph,"conv");
                    if (selection.isEmpty()) {
                        final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,
                            complete(graph,conv.getFirst(),function(graph,"conv")).slots().getFirst());
                        assertConvertedApplication(graph,conv.getFirst(),slot,function(graph,"conv").parameters().getFirst());
                    } else {
                        unproven(graph,conv.getFirst());
                        assertTrue(targets(graph,conv.getFirst(),Relation.CALLS).isEmpty());
                    }
                    assertInstanceOf(EffectiveArguments.Written.class,complete(graph,conv.getLast(),function(graph,"conv")).slots().getFirst());
                    final var parameter = function(graph,"conv").parameters().getFirst();
                    assertEquals(selection.isEmpty()?1:0,targets(graph,parameter,Relation.HAS_CONVERSION).size());
                    for (final var name : List.of("f","outer")) for (final var call : calls(graph,name)) {
                        unproven(graph,call);
                        assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                    }
                    assertEquals(5,calls(graph,"regular").size());
                    for (final var name : List.of("inner","p","regular","member")) for (final var call : calls(graph,name)) {
                        assertFalse(graph.hasEffectiveArgumentFacts(call),name);
                        assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),name);
                    }
                    final var memberCall = graph.treeNodes().stream().filter(MemberCall.class::isInstance).findFirst().orElseThrow();
                    assertFalse(graph.hasEffectiveArgumentFacts((MemberCall)memberCall));
                    assertTrue(targets(graph,memberCall,Relation.CALLS).isEmpty());
                    assertEquals(selection.isEmpty()?1:0,graph.nodes().stream().filter(DefaultApplication.class::isInstance).count());
                }
            }
        }
    }

    @Test
    void pointerIdentityAndProvedQualificationUseTheActualAddress() throws Exception {
        final String source = "int global; void same(int *p=&global); void qualify(const int *p=&global); "
            + "void run(){same();qualify();}";
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CALLS),List.of(AnalysisResult.DFG))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            try (var parser = new Parser(config.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var same = function(graph,"same");
                    final var call = calls(graph,"same").getFirst();
                    final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,complete(graph,call,same).slots().getFirst());
                    assertEquals(ComputedType.Kind.POINTER,slot.type().kind());
                    assertApplication(graph,call,slot,same.parameters().getFirst());
                    assertInstanceOf(AddressOf.class,slot.source());
                    final var qualify = calls(graph,"qualify").getFirst();
                    if (selected.isEmpty()) {
                        final var converted = assertInstanceOf(EffectiveArguments.Defaulted.class,
                            complete(graph,qualify,function(graph,"qualify")).slots().getFirst());
                        assertConvertedApplication(graph,qualify,converted,function(graph,"qualify").parameters().getFirst());
                    } else {
                        unproven(graph,qualify);
                        assertTrue(targets(graph,qualify,Relation.CALLS).isEmpty());
                    }
                    assertEquals(selected.isEmpty()?1:0,targets(graph,
                        function(graph,"qualify").parameters().getFirst(),Relation.HAS_CONVERSION).size());
                    assertEquals(selected.isEmpty()?2:1,graph.nodes().stream().filter(DefaultApplication.class::isInstance).count());
                }
            }
        }
    }

    @Test
    void mixedRepeatedOmissionsReuseTheProvedConvertersButNeverShareApplications() throws Exception {
        final String source = "int global; const int cg=0; int next(); double mix(int a,double b=next(),int c=2,const int *d=&global); "
            + "double outer(double a); double run(){return outer(mix(1))+mix(2)+mix(3,4.0,5,&cg);}";
        for (final var selected : List.of(List.<AnalysisResult>of(),List.of(AnalysisResult.CALLS,AnalysisResult.HAS_TYPE),
            List.of(AnalysisResult.CALLS),List.of(AnalysisResult.DFG),List.of(AnalysisResult.HAS_TYPE))) {
            final var config = ParserConfiguration.builder(Language.CPP03);
            if (!selected.isEmpty()) config.analysis(selected.toArray(AnalysisResult[]::new));
            final boolean applies = selected.isEmpty() || selected.contains(AnalysisResult.CALLS)
                && selected.contains(AnalysisResult.HAS_TYPE);
            try (var parser = new Parser(config.build())) {
                for (final var graph : variants(parser.parse(source))) {
                    final var mix = function(graph,"mix");
                    final var calls = calls(graph,"mix");
                    assertEquals(List.of(1,1,4),calls.stream().map(c -> c.arguments().size()).toList());
                    if (!applies) {
                        for (final var call : calls.subList(0,2)) {
                            if (selected.contains(AnalysisResult.HAS_TYPE)) assertFalse(graph.hasEffectiveArgumentFacts(call));
                            else unproven(graph,call);
                            assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                        }
                        continue;
                    }
                    final var applications = new HashSet<DefaultApplication>();
                    for (final var call : calls.subList(0,2)) {
                        final var plan = complete(graph,call,mix);
                        assertSame(call.arguments().getFirst(),assertInstanceOf(EffectiveArguments.Written.class,plan.slots().getFirst()).source());
                        for (int position=1;position<4;position++) {
                            final var slot = assertInstanceOf(EffectiveArguments.Defaulted.class,plan.slots().get(position));
                            assertEquals(position,slot.position());
                            final var p = mix.parameters().get(position);
                            if (position==2) assertApplication(graph,call,slot,p);
                            else assertConvertedApplication(graph,call,slot,p);
                            assertTrue(applications.add(slot.application()));
                        }
                        assertTrue(graph.incoming(call,Relation.DFG_RETURN).isEmpty());
                    }
                    assertEquals(6,applications.size());
                    final var explicit = complete(graph,calls.getLast(),mix);
                    for (final var slot : explicit.slots()) {
                        assertSame(calls.getLast().arguments().get(slot.position()),
                            assertInstanceOf(EffectiveArguments.Written.class,slot).source());
                    }
                    final var outer = calls(graph,"outer").getFirst();
                    assertEquals(List.of(function(graph,"outer")),targets(graph,outer,Relation.CALLS));
                    assertSame(type(graph,mix),type(graph,outer));
                    // No omitted argument becomes an AST child or creates an invocation boundary.
                    assertEquals(1,calls.getFirst().arguments().size());
                    assertEquals(1,calls.get(1).arguments().size());
                    assertEquals(6,graph.nodes().stream().filter(DefaultApplication.class::isInstance).count());
                }
            }
        }
    }

    @Test
    void unsupportedConversionsDoNotAcquireAnEffectiveSlot() throws Exception {
        final String source = "int i; double d; const int ci=0; "
            + "double unsignedValue(double x=2u); double unknown(double x=missing); "
            + "void wrong(int *p=&d); void removed(int *p=&ci); void broad(void *p=&i); "
            + "void top(const int *const p=&i); "
            + "void run(){unsignedValue();unknown();wrong();removed();broad();top();}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                for (final var name : List.of("unsignedValue","unknown","wrong","removed","broad","top")) {
                    final var call = calls(graph,name).getFirst();
                    unproven(graph,call);
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty(),name);
                }
                assertTrue(graph.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
            }
        }
    }

    @Test
    void classValueResultsAndUnprovedLocalRedeclarationsDoNotAcquireOmittedCalls() throws Exception {
        final String source = "class Widget {}; Widget create(int=1); int run(){create();return 0;} "
            + "int local(){int f(int); int f(int=4); return f();}";
        try (var parser = new Parser(Language.CPP03)) {
            for (final var graph : variants(parser.parse(source))) {
                for (final var name : List.of("create","f")) {
                    final var call = calls(graph,name).getFirst();
                    unproven(graph,call);
                    assertTrue(targets(graph,call,Relation.CALLS).isEmpty());
                    assertTrue(targets(graph,call,Relation.HAS_TYPE).isEmpty());
                }
                assertTrue(graph.nodes().stream().noneMatch(DefaultApplication.class::isInstance));
            }
        }
    }

    private static List<Graph> variants(final Graph raw) throws Exception {
        return List.of(raw,CppFunctionTypeTest.roundTrip(raw));
    }

    private static List<Function> functions(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(Function.class::isInstance).map(Function.class::cast)
            .filter(f -> f.name().equals(name)).sorted(Comparator.comparingInt(f -> f.fragment().orElseThrow().begin().offset())).toList();
    }

    private static List<NamedCall> calls(final Graph graph,final String name) {
        return graph.treeNodes().stream().filter(NamedCall.class::isInstance).map(NamedCall.class::cast)
            .filter(c -> c.name().equals(name)).sorted(Comparator.comparingInt(c -> c.fragment().orElseThrow().begin().offset())).toList();
    }

    private static EffectiveArguments complete(final Graph graph,final NamedCall call,final Function target) {
        final var plan = graph.effectiveArguments(call).orElseThrow();
        assertEquals(EffectiveArguments.Status.COMPLETE,plan.status());
        assertSame(target,plan.target().orElseThrow());
        assertEquals(List.of(target),targets(graph,call,Relation.CALLS));
        assertSame(type(graph,target),type(graph,call));
        return plan;
    }

    private static void assertApplication(final Graph graph,final NamedCall call,final EffectiveArguments.Defaulted slot,
                                          final Parameter parameter) {
        assertApplicationOrigin(graph,call,slot,parameter);
        assertSame(type(graph,slot.source()),slot.type());
        assertTrue(slot.conversion().isEmpty());
        assertTrue(targets(graph,slot.application(),Relation.APPLICATION_CONVERSION).isEmpty());
    }

    private static void assertConvertedApplication(final Graph graph,final NamedCall call,
            final EffectiveArguments.Defaulted slot,final Parameter parameter) {
        assertApplicationOrigin(graph,call,slot,parameter);
        final var conversion = assertInstanceOf(ImplicitConversion.class,target(graph,parameter,Relation.HAS_CONVERSION));
        assertSame(conversion,slot.conversion().orElseThrow());
        assertEquals(List.of(conversion),targets(graph,slot.application(),Relation.APPLICATION_CONVERSION));
        assertSame(slot.source(),target(graph,conversion,Relation.CONVERSION_SOURCE));
        assertEquals(Set.of(parameter),graph.incoming(conversion,Relation.HAS_CONVERSION));
        assertTrue(graph.parent(conversion).isEmpty());
        assertSame(type(graph,parameter),slot.type());
        assertSame(type(graph,conversion),slot.type());
        assertNotSame(type(graph,slot.source()),slot.type());
        noStoredExecution(graph,slot.source());
    }

    private static void assertApplicationOrigin(final Graph graph,final NamedCall call,
            final EffectiveArguments.Defaulted slot,final Parameter parameter) {
        assertSame(parameter,slot.parameter());
        assertSame(parameter.defaultArgument().orElseThrow(),slot.source());
        assertSame(parameter,graph.parent(slot.source()).orElseThrow());
        assertTrue(graph.parent(slot.application()).isEmpty());
        assertFalse(graph.treeNodes().contains(slot.application()));
        assertEquals(Set.of(call),graph.incoming(slot.application(),Relation.HAS_DEFAULT_APPLICATION));
        assertSame(slot.type(),type(graph,slot.application()));
        final var range = slot.source().fragment().orElseThrow();
        final var copied = slot.application().fragment().orElseThrow();
        assertEquals(range.source().name(),copied.source().name());
        assertEquals(range.begin(),copied.begin());
        assertEquals(range.end(),copied.end());
        assertTrue(graph.edges(slot.application()).stream().noneMatch(e ->
            e.relation().isDataFlow() && e.relation()!=Relation.DFG_ARGUMENT && e.relation()!=Relation.DFG_RETURN
            || e.relation()==Relation.CALLS || e.relation()==Relation.CFG_NEXT || e.relation()==Relation.CFG_EVALUATES));
        final var actual = graph.effectiveArguments(call).orElseThrow().target().orElseThrow();
        final var formals = targets(graph,slot.application(),Relation.DFG_ARGUMENT);
        assertTrue(formals.size()<=1);
        if (actual.bodyOptional().isEmpty()) {
            assertTrue(formals.isEmpty());
            assertTrue(targets(graph,slot.application(),Relation.DFG_RETURN).isEmpty());
        }
        for (final Node formal : formals) {
            assertInstanceOf(DataFlowOccurrence.class,formal);
            assertEquals(List.of(call),targets(graph,formal,Relation.FLOW_CALL));
            assertEquals(List.of(actual.parameters().get(slot.position())),targets(graph,formal,Relation.FLOW_ORIGIN));
        }
        for (final Node result : targets(graph,slot.application(),Relation.DFG_RETURN)) {
            assertInstanceOf(DataFlowOccurrence.class,result);
            assertInstanceOf(Return.class,target(graph,result,Relation.FLOW_ORIGIN));
            assertInstanceOf(NamedCall.class,target(graph,result,Relation.FLOW_CALL));
        }
        assertTrue(graph.nodes().stream().flatMap(n -> graph.edges(n).stream())
            .noneMatch(e -> e.node()==slot.application() && (e.relation().isDataFlow() || e.relation()==Relation.CFG_EVALUATES)));
    }

    private static void unproven(final Graph graph,final NamedCall call) {
        final var result = graph.effectiveArguments(call).orElseThrow();
        assertEquals(EffectiveArguments.Status.UNPROVEN,result.status());
        assertTrue(result.target().isEmpty());
        assertTrue(result.slots().isEmpty());
        assertTrue(targets(graph,call,Relation.HAS_DEFAULT_APPLICATION).isEmpty());
    }

    private static void noStoredExecution(final Graph graph,final Node source) {
        assertTrue(targets(graph,source,Relation.CALLS).isEmpty());
        assertTrue(graph.incoming(source,Relation.CFG_EVALUATES).isEmpty());
        assertTrue(graph.incoming(source,Relation.DFG_RETURN).isEmpty());
        assertTrue(graph.edges(source).stream().noneMatch(e -> e.relation().isDataFlow()));
    }
}
