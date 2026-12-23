/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.*;

import com.kniazkov.cpg.analysis.CppIntegralType;
import com.kniazkov.cpg.analysis.CppIntegralType.Signedness;
import com.kniazkov.cpg.coverage.Statement;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "3.9.1/5", title = "The wchar_t Type", missing = {
    "Parse wide character literals and wchar_t declarations and verify storage of the corpus literal.",
    "Check underlying type alignment and sizeof through ordinary-language semantics.",
    "Verify locale-specific extended character sets beyond the selected BMP and Unicode scalar mappings."
})
class CppWideCharacterTypeStatementTest {

    @Test
    void t1WideCodeMappingsAreExplicitAndCapacityIsChecked() {
        final var narrow = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16);
        final var wide = CppTargetDataModel.DEFAULT.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR32);
        assertEquals(List.of(65), narrow.characterProfile().codes("A", true));
        assertEquals(List.of(65), wide.characterProfile().codes("A", true));
        assertEquals(List.of(0x1f600), wide.characterProfile().codes("\ud83d\ude00", true));
        assertThrows(IllegalArgumentException.class, () -> narrow.characterProfile().codes("\ud83d\ude00", true));
        assertThrows(IllegalArgumentException.class, () -> wide.characterProfile().codes("\ud800", true));
        final var invalid = new CppCharacterProfile(CppExecutionEncoding.LATIN1,
            CppExecutionEncoding.UNICODE_SCALAR, CppIntegralType.UNSIGNED_SHORT);
        assertThrows(IllegalArgumentException.class, () -> CppTargetDataModel.DEFAULT.withCharacterProfile(invalid));
        final var invalidSigned = new CppCharacterProfile(CppExecutionEncoding.LATIN1,
            CppExecutionEncoding.UNICODE_BMP, CppIntegralType.SHORT);
        assertThrows(IllegalArgumentException.class, () -> CppTargetDataModel.DEFAULT.withCharacterProfile(invalidSigned));
    }

    @Test
    void t2WcharIsDistinctButSharesUnderlyingSizeAndSignedness() {
        for (final var model : List.of(
            CppTargetDataModel.ILP32.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR16),
            CppTargetDataModel.LP64.withCharacterProfile(CppCharacterProfile.LATIN1_WCHAR32))) {
            final var profile = model.characterProfile();
            final var layout = CppIntegralType.WCHAR_T.layout(model).orElseThrow();
            final var underlying = profile.wideUnderlying().layout(model).orElseThrow();
            assertSame(CppIntegralType.WCHAR_T, layout.type());
            assertNotEquals(underlying.type(), layout.type());
            assertEquals(underlying.bits(), layout.bits());
            assertEquals(underlying.signedness(), layout.signedness());
            assertEquals(underlying.minimum(), layout.minimum());
            assertEquals(underlying.maximum(), layout.maximum());
            assertEquals(profile == CppCharacterProfile.LATIN1_WCHAR16 ? 16 : 32, layout.bits());
            assertEquals(profile == CppCharacterProfile.LATIN1_WCHAR16 ? Signedness.UNSIGNED : Signedness.SIGNED,
                layout.signedness());
            assertTrue(layout.contains(BigInteger.valueOf(profile.wide().maximumCode())));
        }
        // Historical clients can choose a 16-bit int. The default wide mapping uses
        // their signed long instead, rather than silently narrowing Unicode coverage.
        final var legacy = new CppTargetDataModel(8, 16, 16, 32, 32, false);
        assertSame(CppIntegralType.LONG, legacy.characterProfile().wideUnderlying());
        assertEquals(32, CppIntegralType.WCHAR_T.layout(legacy).orElseThrow().bits());
    }
}
