/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.visualization;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

/** Runs the system Graphviz executable and publishes its output only after success. */
public final class Graphviz {
    private Graphviz() { }

    public static void writeSvg(String dot, Path destination) throws IOException {
        final Process process;
        try {
            process = new ProcessBuilder("dot", "-Tsvg").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        } catch (IOException failure) {
            throw new IOException("Cannot start Graphviz dot. Install Graphviz and add dot to PATH.", failure);
        }
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                var input = workers.submit(() -> {
                    try (var stream = process.getOutputStream()) {
                        stream.write(dot.getBytes(StandardCharsets.UTF_8));
                    }
                    return null;
                });
                final byte[] svg;
                try (var output = process.getInputStream()) {
                    svg = output.readAllBytes();
                }
                int status = process.waitFor();
                if (status != 0) {
                    throw new IOException("Graphviz dot exited with status " + status);
                }
                input.get();
                Files.write(destination, SvgLabels.center(svg));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while running Graphviz dot", interrupted);
            } catch (ExecutionException failed) {
                throw new IOException("Cannot write DOT to Graphviz", failed.getCause());
            } finally {
                process.destroyForcibly();
            }
        }
    }
}
