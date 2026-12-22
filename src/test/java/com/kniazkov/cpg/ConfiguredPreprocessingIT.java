/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import com.kniazkov.cpg.algorithms.GraphDeserializer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfiguredPreprocessingIT extends CliTestSupport {
    @Test
    void packagedCliReplaysConfiguredAndMissingHeaderWithJsonProvenance() throws Exception {
        Files.createDirectories(temp.resolve("src"));
        Files.createDirectories(temp.resolve("sdk/include"));
        Files.createDirectories(temp.resolve("alternate/include"));
        Files.writeString(temp.resolve("src/kernel.cpp"), ConfiguredPreprocessingFixture.MAIN);
        Files.writeString(temp.resolve(ConfiguredPreprocessingFixture.PATH), ConfiguredPreprocessingFixture.HEADER);
        Files.writeString(temp.resolve("alternate/include/tile.h"),
            ConfiguredPreprocessingFixture.HEADER.replace("TILE_SIZE 16", "TILE_SIZE 8"));
        check(0, "fast", ConfiguredPreprocessingFixture.PATH, "16", "-Isdk/include", "-Ialternate/include");
        check(0, "slow", "alternate/include/tile.h", "8", "-Ialternate/include", "-Isdk/include");
        check(0, "fast", "<initial-macro:1>", "16", "-Isdk/include", "-DTILE_SIZE=16");
        check(0, "slow", "<initial-macro:1>", "8", "-Isdk/include", "-DTILE_SIZE=8");
        Files.delete(temp.resolve(ConfiguredPreprocessingFixture.PATH));
        check(1, "slow", null, null, "-Isdk/include");
    }

    @Test
    void packagedCliPreservesOptionOrderAndDefinedZero() throws Exception {
        Files.writeString(temp.resolve("debug.cpp"), ConfiguredPreprocessingFixture.DEBUG);
        debug("disabled", "-DDEBUG=1", "-UDEBUG");
        debug("enabled", "-UDEBUG", "-DDEBUG=1");
        debug("enabled", "-DDEBUG=0");
    }

    private void check(final int status, final String call, final String origin, final String value, final String... flags)
        throws Exception {
        final var args = new ArrayList<>(List.of("--language", "cpp03", "src/kernel.cpp", "--json", "kernel.json"));
        args.addAll(List.of(flags));
        final var result = run(args.toArray(String[]::new));
        assertEquals(status, result.status(), result.error());
        ConfiguredPreprocessingFixture.check(
            GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("kernel.json"))), call, origin, value);
    }

    private void debug(final String name, final String... flags) throws Exception {
        final var args = new ArrayList<>(List.of("--language", "cpp03", "debug.cpp", "--json", "debug.json"));
        args.addAll(List.of(flags));
        final var result = run(args.toArray(String[]::new));
        assertEquals(0, result.status(), result.error());
        assertEquals(List.of(name), ConfiguredPreprocessingFixture.functionNames(
            GraphDeserializer.deserializeOrThrow(Files.readString(temp.resolve("debug.json")))));
    }
}
