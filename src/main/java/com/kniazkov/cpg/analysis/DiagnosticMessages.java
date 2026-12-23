/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.tree.Diagnostic;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Formats already-collected diagnostic data using one locale's message templates. */
public final class DiagnosticMessages {

    private final Locale locale;
    private final Map<String, String> templates;

    /** Copies the caller's map of diagnostic code to MessageFormat pattern. */
    public DiagnosticMessages(final Locale locale, final Map<String, String> templates) {
        this.locale = Objects.requireNonNull(locale, "locale");
        this.templates = Map.copyOf(templates);
    }

    /**
     * Creates a built-in English or Russian presentation. Other locales use English;
     * a code without a built-in template keeps the existing stable-code fallback.
     */
    public static DiagnosticMessages forLocale(final Locale locale) {
        Objects.requireNonNull(locale, "locale");
        final String pattern = locale.getLanguage().equals("ru")
            ? "Нельзя разыменовать операнд типа {0}"
            : "Cannot dereference an operand of type {0}";
        return new DiagnosticMessages(locale, Map.of(DiagnosticCodes.INVALID_DEREFERENCE, pattern));
    }

    /** Returns the localized message, or the stable code when no template is supplied. */
    public String format(final Diagnostic diagnostic) {
        final String template = templates.get(diagnostic.code());
        if (template == null) {
            return diagnostic.code();
        }
        // MessageFormat is mutable, so concurrent callers do not share an instance.
        return new MessageFormat(template, locale).format(diagnostic.parameters().toArray());
    }
}
