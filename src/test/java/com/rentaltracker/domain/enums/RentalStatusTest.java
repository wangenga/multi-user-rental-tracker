package com.rentaltracker.domain.enums;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RentalStatusTest {

    @Test
    void toDbWritesTheLowercaseValuesTheSchemaAllows() {
        // schema: CHECK(status IN('active', 'closed'))
        assertEquals("active", RentalStatus.ACTIVE.toDb());
        assertEquals("closed", RentalStatus.CLOSED.toDb());
    }

    @Test
    void everyStatusSurvivesARoundTripThroughTheDatabaseForm() {
        for (RentalStatus status : RentalStatus.values()) {
            assertEquals(status, RentalStatus.fromDb(status.toDb()));
        }
    }

    @Test
    void fromDbRejectsAnUnknownValue() {
        assertThrows(IllegalArgumentException.class, () -> RentalStatus.fromDb("returned"));
    }
}
