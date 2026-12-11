/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.coverage;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;

/**
 * Groups the JUnit scenarios for one published specification statement.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Tag("spec-statement")
public @interface Statement {

    /** The corpus directory name relative to specifications, for example {@code cpp/03}. */
    String corpus();

    /** The published paragraph locator within the corpus. */
    String id();

    /** The exact English title from the corpus Markdown heading. */
    String title();

    /** English descriptions of requirements not yet checked by this group. */
    String[] missing() default {};
}
