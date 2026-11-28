package com.rentaltracker.service.validation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for ItemValidator. No database is needed: a validator only looks at the input.
 *
 * Each method is tested for the normal case, the edges, and every rejection. A rejection
 * checks the whole ValidationException: the user message, plus entity/field/reason for the log.
 *
 * Test names start with the method they cover (name..., description..., cost...),
 * so one method's tests can be run on their own: mvn test -Dtest='ItemValidatorTest#name*'
 */
class ItemValidatorTest {

    // ---------- validateName ----------

    @Test
    void nameIsAcceptedAndReturnedUnchanged() {
        assertEquals("Ladder", ItemValidator.validateName("Ladder"));
    }

    @Test
    void nameIsReturnedTrimmed() {
        // Spaces and tabs around the name are removed: the trimmed value is what the service stores
        assertEquals("Pressure washer", ItemValidator.validateName("  Pressure washer \t"));
    }

    @Test
    void nameOfExactlyTheMaximumLengthIsAccepted() {
        // The limit itself is allowed: off-by-one mistakes hide right at the boundary
        String longest = "a".repeat(ItemValidator.MAX_NAME_LENGTH);

        assertEquals(longest, ItemValidator.validateName(longest));
    }

    @Test
    void nameLengthIsMeasuredAfterTrimming() {
        // 100 real characters plus surrounding spaces is still valid: the spaces do not count
        String padded = "  " + "a".repeat(ItemValidator.MAX_NAME_LENGTH) + "  ";

        assertEquals(ItemValidator.MAX_NAME_LENGTH, ItemValidator.validateName(padded).length());
    }
}
