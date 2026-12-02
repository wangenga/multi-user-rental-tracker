package com.rentaltracker.service.validation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.rentaltracker.service.exception.ValidationException;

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

    // Runs once per input: null, "", spaces, a tab and a newline
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t", "\n"})
    void nameThatIsMissingOrBlankIsRejected(String name) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateName(name));

        // The message is what the user sees, the other three fields go to the log
        assertEquals("Item name cannot be empty", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("name", e.getField());
        assertEquals("empty", e.getReason());
    }

    @Test
    void nameOneCharacterOverTheMaximumIsRejected() {
        // 101 characters: the first length that must fail
        String tooLong = "a".repeat(ItemValidator.MAX_NAME_LENGTH + 1);

        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateName(tooLong));

        assertEquals("Item name must not exceed 100 characters", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("name", e.getField());
        assertEquals("too_long", e.getReason());
    }

    // ---------- validateDescription ----------

    @Test
    void descriptionIsReturnedTrimmed() {
        // Same as the name: the trimmed text is what gets stored
        assertEquals("6-step ladder", ItemValidator.validateDescription("  6-step ladder  "));
    }

    // The description is optional: missing or blank is not an error, it becomes empty text
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void descriptionThatIsMissingIsStoredAsEmptyText(String description) {
        assertEquals("", ItemValidator.validateDescription(description));
    }

    @Test
    void descriptionOfExactlyTheMaximumLengthIsAccepted() {
        // 500 characters is the limit itself, so it must pass
        String longest = "a".repeat(ItemValidator.MAX_DESCRIPTION_LENGTH);

        assertEquals(longest, ItemValidator.validateDescription(longest));
    }

    @Test
    void descriptionOneCharacterOverTheMaximumIsRejected() {
        // 501 characters: the first length that must fail
        String tooLong = "a".repeat(ItemValidator.MAX_DESCRIPTION_LENGTH + 1);

        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateDescription(tooLong));

        assertEquals("Description must not exceed 500 characters", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("description", e.getField());
        assertEquals("too_long", e.getReason());
    }

    // ---------- validateCostPerDay ----------

    @Test
    void costOfOneIsAccepted() {
        // 1 per day is the lowest allowed price, so the boundary itself must pass
        assertDoesNotThrow(() -> ItemValidator.validateCostPerDay(ItemValidator.MIN_COST_PER_DAY));
    }

    // Normal prices, from the seed data up to a large value: there is no upper limit on cost
    @ParameterizedTest
    @ValueSource(ints = {2, 8, 1000, Integer.MAX_VALUE})
    void costAboveTheMinimumIsAccepted(int cost) {
        assertDoesNotThrow(() -> ItemValidator.validateCostPerDay(cost));
    }

    @Test
    void costOfZeroIsRejectedAsTooLow() {
        // Zero is not negative, but items cannot be free, so it gets its own reason
        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateCostPerDay(0));

        assertEquals("Cost per day must be at least 1", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("cost", e.getField());
        assertEquals("too_low", e.getReason());
    }

    // -1 is the boundary, the others make sure large negatives get the same reason
    @ParameterizedTest
    @ValueSource(ints = {-1, -100, Integer.MIN_VALUE})
    void costBelowZeroIsRejectedAsNegative(int cost) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateCostPerDay(cost));

        // Matches the spec's log example: entity=Item field=cost reason=negative
        assertEquals("Cost per day cannot be negative", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("cost", e.getField());
        assertEquals("negative", e.getReason());
    }

    // ---------- validateItemId ----------

    // 1 is the first id the database hands out, so it is the boundary that must pass
    @ParameterizedTest
    @ValueSource(ints = {1, 42, Integer.MAX_VALUE})
    void itemIdThatIsPositiveIsAccepted(int itemId) {
        assertDoesNotThrow(() -> ItemValidator.validateItemId(itemId));
    }

    // 0 is the boundary, negatives can never be a real id either
    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void itemIdOfZeroOrLessIsRejected(int itemId) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateItemId(itemId));

        assertEquals("Item ID must be greater than zero", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("item_id", e.getField());
        assertEquals("not_positive", e.getReason());
    }

    // ---------- validateOwnerId ----------

    // 1 is the first user id the database hands out, so it is the boundary that must pass
    @ParameterizedTest
    @ValueSource(ints = {1, 3, Integer.MAX_VALUE})
    void ownerIdThatIsPositiveIsAccepted(int ownerId) {
        assertDoesNotThrow(() -> ItemValidator.validateOwnerId(ownerId));
    }

    // 0 is the boundary, negatives can never be a real user either
    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void ownerIdOfZeroOrLessIsRejected(int ownerId) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> ItemValidator.validateOwnerId(ownerId));

        assertEquals("Owner ID must be greater than zero", e.getMessage());
        assertEquals("Item", e.getEntity());
        assertEquals("owner_id", e.getField());
        assertEquals("not_positive", e.getReason());
    }
}
