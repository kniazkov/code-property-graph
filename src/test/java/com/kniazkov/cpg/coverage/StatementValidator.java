/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Validates discovered statement groups before their scenarios can run.
 */
final class StatementValidator {

    private StatementValidator() {
    }

    static List<Group> validate(
        final Collection<Class<?>> classes, final Map<String, Map<String, String>> catalogs
    ) {
        final Map<Key, Group> groups = new HashMap<>();
        for (final Class<?> type : classes) {
            final Statement annotation = type.getDeclaredAnnotation(Statement.class);
            if (annotation == null) {
                continue;
            }
            final String corpus = annotation.corpus();
            final String id = annotation.id();
            final Map<String, String> titles = catalogs.get(corpus);
            if (titles == null) {
                throw new IllegalArgumentException("Unknown statement corpus " + corpus + ": " + type.getName());
            }
            final String label = corpus + ":" + id;
            final String title = titles.get(id);
            if (title == null) {
                throw new IllegalArgumentException("Unknown published statement " + label + ": " + type.getName());
            }
            if (!title.equals(annotation.title())) {
                throw new IllegalArgumentException("Title mismatch for " + label + ": expected '" + title
                    + "', found '" + annotation.title() + "'");
            }
            final List<String> missing = List.of(annotation.missing());
            if (missing.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("Blank missing requirement for " + label);
            }
            final Group group = new Group(type, corpus, id, title, missing);
            final Group previous = groups.putIfAbsent(new Key(corpus, id), group);
            if (previous != null && previous.type() != type) {
                throw new IllegalArgumentException("Duplicate statement group for " + label + ": "
                    + previous.type().getName() + " and " + type.getName());
            }
        }
        return groups.values().stream()
            .sorted(Comparator.comparing(Group::corpus).thenComparing(Group::id))
            .toList();
    }

    private record Key(String corpus, String id) {
    }

    record Group(Class<?> type, String corpus, String id, String title, List<String> missing) {

        String label() {
            return corpus + ":" + id + " " + title;
        }
    }
}
