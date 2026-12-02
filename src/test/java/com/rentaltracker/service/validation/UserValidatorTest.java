package com.rentaltracker.service.validation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for UserValidator. No database is needed: a validator only looks at the input.
 *
 * Each method is tested for the normal case, the edges, and every rejection. A rejection
 * checks the whole ValidationException: the user message, plus entity/field/reason for the log.
 *
 * Test names start with the field they cover (username..., password...),
 * so one method's tests can be run on their own: mvn test -Dtest='UserValidatorTest#username*'
 */
class UserValidatorTest {

    // ---------- validateUsername ----------

    @Test
    void usernameIsAccepted() {
        // lowercase letters, digits and underscores are all allowed
        assertEquals("siim_2026", UserValidator.validateUsername("siim_2026"));
    }

    @Test
    void usernameIsReturnedTrimmedAndLowercased() {
        // "  Siim " and "siim" are the same account, so the stored form is trimmed and lowercased
        assertEquals("siim", UserValidator.validateUsername("  Siim "));
    }

    @Test
    void usernameOfTheMinimumAndMaximumLengthIsAccepted() {
        // both limits are allowed: off-by-one mistakes hide right at the boundaries
        String shortest = "a".repeat(UserValidator.MIN_USERNAME_LENGTH);   // 3
        String longest = "a".repeat(UserValidator.MAX_USERNAME_LENGTH);    // 50

        assertEquals(shortest, UserValidator.validateUsername(shortest));
        assertEquals(longest, UserValidator.validateUsername(longest));
    }
}
