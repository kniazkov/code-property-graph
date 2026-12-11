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
 * Groups the JUnit scenarios for one published C++03 corpus statement.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@Tag("cpp03-statement")
public @interface Statement {

    /** The published paragraph locator. */
    String id();

    /** The exact English title from the corpus Markdown heading. */
    String title();

    /** English descriptions of requirements not yet checked by this group. */
    String[] missing() default {};
}
