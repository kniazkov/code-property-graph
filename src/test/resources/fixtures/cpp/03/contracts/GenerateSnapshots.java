/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

import com.kniazkov.cpg.algorithms.GraphSerializer;
import com.kniazkov.cpg.analysis.AnalysisResult;
import com.kniazkov.cpg.parser.Language;
import com.kniazkov.cpg.parser.Parser;
import com.kniazkov.cpg.parser.ParserConfiguration;
import com.kniazkov.cpg.tree.StringSource;
import java.nio.file.Files;
import java.nio.file.Path;

class GenerateSnapshots {
    public static void main(String[] args) throws Exception {
        for (var name : new String[] {"Counter", "Twice", "Macro", "Recovery"}) {
            var source = new StringSource(name + ".cpp", Files.readString(Path.of(name + ".cpp")));
            for (var mode : new String[] {"selected", "syntax"}) {
                var builder = ParserConfiguration.builder(Language.CPP03).maxWorkers(1);
                if (mode.equals("selected")) {
                    builder.analysis(AnalysisResult.CALLS, AnalysisResult.HAS_TYPE);
                } else {
                    builder.syntaxOnly();
                }
                try (var parser = new Parser(builder.build())) {
                    Files.writeString(Path.of(name + "." + mode + ".json"),
                        GraphSerializer.serialize(parser.parse(source)));
                }
            }
        }
    }
}
