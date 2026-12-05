package com.rentaltracker.service.validation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.rentaltracker.service.exception.ValidationException;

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

    // Runs once per input: null, "", spaces, a tab and a newline
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t", "\n"})
    void usernameThatIsMissingOrBlankIsRejected(String username) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validateUsername(username));

        // The message is what the user sees, the other three fields go to the log
        assertEquals("Username cannot be empty", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("username", e.getField());
        assertEquals("empty", e.getReason());
    }

    // "ab" is one under the limit; "  ab  " proves spaces do not count towards the length
    @ParameterizedTest
    @ValueSource(strings = {"ab", "  ab  "})
    void usernameShorterThanTheMinimumIsRejected(String username) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validateUsername(username));

        assertEquals("Username must be at least 3 characters", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("username", e.getField());
        assertEquals("too_short", e.getReason());
    }

    @Test
    void usernameLongerThanTheMaximumIsRejected() {
        // 51 characters: the first length that must fail
        String tooLong = "a".repeat(UserValidator.MAX_USERNAME_LENGTH + 1);

        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validateUsername(tooLong));

        assertEquals("Username must not exceed 50 characters", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("username", e.getField());
        assertEquals("too_long", e.getReason());
    }

    // Only a-z, 0-9 and _ are allowed: a space inside, punctuation, and letters outside a-z all fail
    @ParameterizedTest
    @ValueSource(strings = {"bad name", "siim!", "siim-k", "siim.k", "o'neil", "mäe"})
    void usernameWithCharactersOutsideTheAllowedSetIsRejected(String username) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validateUsername(username));

        assertEquals("Username may only contain lowercase letters, numbers, and underscores", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("username", e.getField());
        assertEquals("bad_characters", e.getReason());
    }

    // ---------- validatePassword ----------

    @Test
    void passwordIsAccepted() {
        // any characters are allowed in a password, including spaces and symbols
        assertDoesNotThrow(() -> UserValidator.validatePassword("correct horse!42"));
    }

    @Test
    void passwordOfExactlyTheMinimumLengthIsAccepted() {
        // 8 characters is the limit itself, so it must pass
        String shortest = "p".repeat(UserValidator.MIN_PASSWORD_LENGTH);

        assertDoesNotThrow(() -> UserValidator.validatePassword(shortest));
    }

    // 8 spaces is long enough, but still blank: the blank check must win over the length check
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"        ", "\t"})
    void passwordThatIsMissingOrBlankIsRejected(String password) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validatePassword(password));

        assertEquals("Password cannot be empty", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("password", e.getField());
        assertEquals("empty", e.getReason());
    }

    @Test
    void passwordShorterThanTheMinimumIsRejected() {
        // 7 characters: one under the limit, the first length that must fail
        String tooShort = "p".repeat(UserValidator.MIN_PASSWORD_LENGTH - 1);

        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validatePassword(tooShort));

        assertEquals("Password must be at least 8 characters", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("password", e.getField());
        assertEquals("too_short", e.getReason());
    }

    // bcrypt only reads the first 72 bytes, so the limit is counted in UTF-8 bytes, not characters
    @Test
    void passwordOfExactly72BytesIsAccepted() {
        String plain = "p".repeat(UserValidator.MAX_PASSWORD_BYTES);   // 72 characters, 1 byte each
        String accented = "é".repeat(UserValidator.MAX_PASSWORD_BYTES / 2);   // 36 characters, 2 bytes each

        assertDoesNotThrow(() -> UserValidator.validatePassword(plain));
        assertDoesNotThrow(() -> UserValidator.validatePassword(accented));
    }

    @Test
    void passwordOver72BytesIsRejected() {
        String plain = "p".repeat(UserValidator.MAX_PASSWORD_BYTES + 1);   // 73 characters, 73 bytes
        // only 37 characters but 74 bytes: a character count would wrongly let it through
        String accented = "é".repeat(UserValidator.MAX_PASSWORD_BYTES / 2 + 1);

        for (String password : new String[] {plain, accented}) {
            ValidationException e = assertThrows(ValidationException.class,
                    () -> UserValidator.validatePassword(password));

            assertEquals("Password is too long (maximum 72 bytes)", e.getMessage());
            assertEquals("User", e.getEntity());
            assertEquals("password", e.getField());
            assertEquals("too_long", e.getReason());
        }
    }

    // ---------- validateId ----------

    // 1 is the first id the database hands out, so it is the boundary that must pass
    @ParameterizedTest
    @ValueSource(longs = {1, 42, Long.MAX_VALUE})
    void idThatIsPositiveIsAccepted(long id) {
        assertDoesNotThrow(() -> UserValidator.validateId(id));
    }

    // 0 is the boundary, negatives can never be a real id either
    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void idOfZeroOrLessIsRejected(long id) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> UserValidator.validateId(id));

        assertEquals("User ID must be greater than zero", e.getMessage());
        assertEquals("User", e.getEntity());
        assertEquals("id", e.getField());
        assertEquals("not_positive", e.getReason());
    }
}
