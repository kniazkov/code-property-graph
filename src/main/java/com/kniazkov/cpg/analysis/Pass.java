/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.graph.Graph;

/**
 * An independent pass with read access to the input and write access to shared results.
 */
@FunctionalInterface
public interface Pass {

    /**
     * Runs this pass. Use the writer on this thread and only during this call.
     *
     * @param input the unchanged input graph
     * @param writer the write-only destination for pass results
     * @throws Exception if the pass cannot finish
     */
    void run(Graph input, Writer writer) throws Exception;
}
