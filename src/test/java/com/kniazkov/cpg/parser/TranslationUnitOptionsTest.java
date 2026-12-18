/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.kniazkov.cpg.graph.Graph;
import com.kniazkov.cpg.parser.TranslationUnitOptions.MacroOperation;
import com.kniazkov.cpg.tree.IntegerLiteral;
import com.kniazkov.cpg.tree.Return;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.TranslationUnit;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class TranslationUnitOptionsTest {
    private static final String TEXT = "#ifdef DEBUG\nint mode() { return TILE; }\n#else\n"
        + "int mode() { return 0; }\n#endif\n";

    @Test
    void snapshotsBuilderInputsAndResolvesAFileRelativeToWorkingDirectory() throws IOException {
        final var cwd = Path.of("work");
        final var paths = new ArrayList<>(List.of(Path.of("first"), Path.of("second")));
        final var operations = new ArrayList<>(List.of(MacroOperation.define("TILE=16"),
            MacroOperation.undefine("DEBUG"), MacroOperation.define("DEBUG=1")));
        final var options = new TranslationUnitOptions(cwd, paths, operations);
        final String file = cwd.resolve("mode.cpp").toString();
        final var configuration = ParserConfiguration.builder(Language.CPP03).translationUnit(options)
            .sourceProvider(SourceProvider.inMemory(Map.of(file, TEXT))).build();
        operations.clear();
        paths.clear();
        assertEquals(List.of(cwd.resolve("first"), cwd.resolve("second")),
            configuration.translationUnit().resolvedIncludeDirectories());
        try (var parser = new Parser(configuration)) {
            assertEquals(16, result(parser.parse(TEXT)));
            assertEquals(16, result(parser.parsePath("mode.cpp")));
        }
    }

    @Test
    void keepsConcurrentOverridesOnOneParserSeparate() throws Exception {
        final var on = new TranslationUnitOptions(Path.of(""), List.of(), List.of(
            MacroOperation.define("TILE=16"), MacroOperation.undefine("DEBUG"), MacroOperation.define("DEBUG")));
        final var off = new TranslationUnitOptions(Path.of(""), List.of(), List.of(
            MacroOperation.define("TILE=8"), MacroOperation.define("DEBUG=1"), MacroOperation.undefine("DEBUG")));
        final var source = new StringSource(TEXT);
        final var gate = new CyclicBarrier(2);
        try (var parser = new Parser(Language.CPP03); var callers = Executors.newFixedThreadPool(2)) {
            final var first = callers.submit(() -> {
                gate.await(5, TimeUnit.SECONDS);
                return result(parser.parse(source, on));
            });
            final var second = callers.submit(() -> {
                gate.await(5, TimeUnit.SECONDS);
                return result(parser.parse(source, off));
            });
            assertEquals(16, first.get(10, TimeUnit.SECONDS));
            assertEquals(0, second.get(10, TimeUnit.SECONDS));
            assertEquals(0, result(parser.parse(source)));
        }
    }

    private static int result(final Graph graph) {
        final var unit = (TranslationUnit) graph.root();
        final var statement = (Return) unit.functions().getFirst().body().statements().getFirst();
        return ((IntegerLiteral) statement.expression().orElseThrow()).value();
    }
}
