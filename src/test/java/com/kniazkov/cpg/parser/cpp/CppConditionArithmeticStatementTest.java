/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.parser.cpp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.kniazkov.cpg.coverage.Statement;
import com.kniazkov.cpg.tree.StringSource;
import com.kniazkov.cpg.tree.cpp.ConditionOperand;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@Statement(corpus = "cpp/03", id = "16.1/4", title = "Evaluating the Controlling Expression", missing = {
    "Connect checked evaluation to the default directive reader, diagnostics and branch selection."
})
class CppConditionArithmeticStatementTest {
    @Test
    void evaluatesNormalized64BitOperandsWithSignedAndUnsignedConversions() {
        assertValue("true + true == 2", "1", false);
        assertValue("0x100000000 != 0", "1", false);
        assertValue("-1 < 1U", "0", false);
        assertValue("0xffffffffffffffffUL + 1", "0", true);
        assertValue("(3U << 62) >> 62", "3", true);
        assertValue("-8 >> 2", "-2", false);
        assertValue("((7 & 3) ^ 1) | 8", "10", false);
        assertValue("~0U", "18446744073709551615", true);
        assertValue("1 + 2 * 3", "7", false);
        assertValue("UNKNOWN + 2", "2", false);
    }

    @Test
    void skipsUnneededValuesButInfersTheConditionalCommonType() {
        assertValue("0 && (1 / 0)", "0", false);
        assertValue("1 || (1 / 0)", "1", false);
        assertValue("1 ? -2 : (1U / 0)", "18446744073709551614", true);
        assertValue("0 ? 1 / 0 : 2", "2", false);
        for (final var text : List.of("1 && (1 / 0)", "0 || (1 / 0)", "0 ? 2 : (1 / 0)", "3 % 0")) {
            assertEquals("divisionByZero", assertThrows(ConditionArithmetic.Fault.class, () -> evaluate(text)).getMessage());
        }
        assertEquals("invalidShiftCount", assertThrows(ConditionArithmetic.Fault.class,
            () -> evaluate("1 << 64")).getMessage());
        assertEquals("signedOverflow", assertThrows(ConditionArithmetic.Fault.class,
            () -> evaluate("9223372036854775807 + 1")).getMessage());
    }

    @Test
    void handlesLongLeftAssociativeChainsAndDoesNotEnableDefaultBranchEvaluation() {
        assertValue("1" + " + 1".repeat(1500), "1501", false);
        final var scan = CppPreprocessor.scan(new StringSource("#if 2 + 1\n#endif\n"));
        assertTrue(scan.reports().stream().anyMatch(report -> report.diagnostic().code().equals("preprocessing.unsupportedCondition")));
    }

    private static void assertValue(final String expression, final String number, final boolean unsigned) {
        final var value = evaluate(expression);
        assertEquals(number, value.number().toString());
        assertEquals(unsigned, value.unsigned());
    }

    private static ConditionArithmetic.Value evaluate(final String expression) {
        final List<ConditionArithmetic.Value> values = new ArrayList<>();
        CppPreprocessor.scan(new StringSource("#if " + expression + "\n#endif\n"), new CppPreprocessor.ConditionEvaluator() {
            @Override public Optional<Boolean> evaluate(final List<String> tokens) {
                throw new AssertionError("Expected checked operands");
            }

            @Override public Optional<Boolean> evaluateOperands(final ConditionSyntax.Expression expression,
                                                                final List<String> tokens,
                                                                final List<ConditionOperand> operands) {
                final var result = ConditionArithmetic.evaluate(expression, tokens, operands);
                values.add(result);
                return Optional.of(result.nonzero());
            }
        });
        return values.getFirst();
    }
}
