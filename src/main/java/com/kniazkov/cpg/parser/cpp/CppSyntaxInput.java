/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import com.kniazkov.cpg.tree.Fragment;
import com.kniazkov.cpg.tree.Source;
import com.kniazkov.cpg.tree.StringSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Immutable, ordered syntax input. Token identity, not physical range, keys recovery data. */
final class CppSyntaxInput {
    private final List<CppToken> tokens;
    private final Map<CppToken, List<Fragment>> recovered;

    private CppSyntaxInput(final List<CppToken> tokens, final Map<CppToken, List<Fragment>> recovered) {
        this.tokens = List.copyOf(tokens);
        this.recovered = Collections.unmodifiableMap(new IdentityHashMap<>(recovered));
        if (this.tokens.isEmpty() || this.tokens.getLast().kind() != CppToken.Kind.EOF
            || this.tokens.subList(0, this.tokens.size() - 1).stream().anyMatch(token -> token.kind() == CppToken.Kind.EOF)) {
            throw new IllegalArgumentException("C++ token sequence must end in exactly one EOF");
        }
    }

    static CppSyntaxInput fromLexer(final CppLexer.Result input, final Map<Fragment, List<Fragment>> arguments) {
        final var tokens = input.tokens();
        // The ordinary lexer emits no token for an unterminated comment. Keep legacy
        // recovery going with a synthetic invalid token before its existing EOF.
        final var brokenComment = input.diagnostics().stream()
            .filter(diagnostic -> diagnostic.kind() == CppLexer.ErrorKind.UNTERMINATED_BLOCK_COMMENT).findFirst();
        if (brokenComment.isEmpty() && arguments.isEmpty()) {
            return new CppSyntaxInput(tokens, Map.of());
        }
        final var builder = new Builder();
        for (final var token : tokens) {
            if (token.kind() == CppToken.Kind.EOF) {
                brokenComment.ifPresent(diagnostic ->
                    builder.append(new CppToken(CppToken.Kind.INVALID, "", diagnostic.fragment()), List.of()));
            }
            builder.append(token, token.kind() == CppToken.Kind.MACRO_ERROR
                ? arguments.getOrDefault(token.fragment(), List.of()) : List.of());
        }
        return builder.build();
    }

    List<CppToken> tokens() {
        return tokens;
    }

    List<Fragment> recoveredFor(final CppToken token) {
        return recovered.getOrDefault(token, List.of());
    }

    /** Separates repeated occurrences without changing their physical name, content or offsets. */
    static final class Occurrence implements Source {
        private final StringSource physical;

        Occurrence(final StringSource physical) {
            this.physical = Objects.requireNonNull(physical, "physical");
        }

        Fragment locate(final Fragment range) {
            if (range.source() != physical) {
                throw new IllegalArgumentException("Fragment belongs to a different physical snapshot");
            }
            return new Fragment(this, range.begin(), range.end());
        }

        StringSource physical() {
            return physical;
        }

        @Override
        public String name() {
            return physical.name();
        }

        @Override
        public String text(final Fragment range) {
            if (range.source() != this) {
                throw new IllegalArgumentException("Fragment belongs to a different occurrence");
            }
            return physical.text(new Fragment(physical, range.begin(), range.end()));
        }
    }

    static final class Builder {
        private final List<CppToken> tokens = new ArrayList<>();
        private final Map<CppToken, List<Fragment>> recovered = new IdentityHashMap<>();

        void append(final CppToken token, final List<Fragment> arguments) {
            tokens.add(token);
            if (!arguments.isEmpty()) {
                recovered.put(token, List.copyOf(arguments));
            }
        }

        void append(final Occurrence occurrence, final CppToken token, final List<Fragment> arguments) {
            // Copy the token so each occurrence owns its position in this ordered stream.
            append(new CppToken(token.kind(), token.spelling(), occurrence.locate(token.fragment())),
                arguments.stream().map(occurrence::locate).toList());
        }

        CppSyntaxInput build() {
            return new CppSyntaxInput(tokens, recovered);
        }
    }
}
