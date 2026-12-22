/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.io.TempDir;

abstract class CliTestSupport {
    private static final Path JAR = Path.of("target/cpg-0.0.1.jar").toAbsolutePath();
    static final Path COUNTER = Path.of("src/test/resources/fixtures/cpp/03/Counter.cpp").toAbsolutePath();
    static final Path CORPUS = Path.of("specifications/cpp/03/tests/5.7-1").toAbsolutePath();
    @TempDir Path temp;

    record Result(int status, String error) { }

    Result run(String... args) throws Exception {
        return launch(null, args);
    }

    Result launch(String path, String... args) throws Exception {
        return launchJvm(path, List.of(), args);
    }

    Result launchJvm(String path, List<String> jvmOptions, String... args) throws Exception {
        var cmd = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        cmd.addAll(jvmOptions);
        cmd.addAll(List.of("-jar", JAR.toString()));
        cmd.addAll(List.of(args));
        var builder = new ProcessBuilder(cmd).directory(temp.toFile());
        if (path != null) {
            builder.environment().put("PATH", path);
        }
        var process = builder.start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS));
            assertEquals("", new String(process.getInputStream().readAllBytes()));
            return new Result(process.exitValue(), new String(process.getErrorStream().readAllBytes()));
        } finally {
            process.destroyForcibly();
        }
    }

}
