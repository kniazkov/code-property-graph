/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Validates discovered statement groups before their scenarios can run.
 */
final class StatementValidator {

    private StatementValidator() {
    }

    static List<Group> validate(final Collection<Class<?>> classes, final Map<String, String> titles) {
        final Map<String, Group> groups = new TreeMap<>();
        for (final Class<?> type : classes) {
            final Statement annotation = type.getDeclaredAnnotation(Statement.class);
            if (annotation == null) {
                continue;
            }
            final String id = annotation.id();
            final String title = titles.get(id);
            if (title == null) {
                throw new IllegalArgumentException("Unknown published statement " + id + ": " + type.getName());
            }
            if (!title.equals(annotation.title())) {
                throw new IllegalArgumentException("Title mismatch for " + id + ": expected '" + title
                    + "', found '" + annotation.title() + "'");
            }
            final List<String> missing = List.of(annotation.missing());
            if (missing.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("Blank missing requirement for " + id);
            }
            final Group group = new Group(type, id, title, missing);
            final Group previous = groups.putIfAbsent(id, group);
            if (previous != null && previous.type() != type) {
                throw new IllegalArgumentException("Duplicate statement group for " + id + ": "
                    + previous.type().getName() + " and " + type.getName());
            }
        }
        return List.copyOf(groups.values());
    }

    record Group(Class<?> type, String id, String title, List<String> missing) {
    }
}
