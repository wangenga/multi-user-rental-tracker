package com.rentaltracker.service;

import com.rentaltracker.logging.AppLogger;
import com.rentaltracker.logging.LogEvents;
import com.rentaltracker.repository.exception.NotFoundException;
import com.rentaltracker.service.exception.BusinessRuleException;
import com.rentaltracker.service.exception.ValidationException;

/**
 * Logs a refused request where it is detected, just before it is thrown, the same way
 * {@link Ownership} does. Every refusal then leaves exactly one log entry, whichever screen
 * catches it. The exception's message is what the user sees; the log gets the structured detail.
 */
final class Refusals {

    private Refusals() {}

    /** validation.failed entity=Item field=cost reason=negative */
    static ValidationException invalid(ValidationException e, AppLogger logger) {
        logger.warn(LogEvents.VALIDATION_FAILED,
                "entity", e.getEntity(), "field", e.getField(), "reason", e.getReason());
        return e;
    }

    /** rule.violated action=rent reason=already_rented actor_id=2 item_id=7 */
    static BusinessRuleException broken(AppLogger logger, String userMessage,
                                        String action, String reason, Object... ids) {
        logger.warn(LogEvents.RULE_VIOLATION, fields(action, reason, ids));
        return new BusinessRuleException(userMessage);
    }

    /** record.missing action=rent reason=not_found actor_id=2 item_id=99 */
    static NotFoundException missing(AppLogger logger, String message, String action, Object... ids) {
        logger.warn(LogEvents.RECORD_MISSING, fields(action, "not_found", ids));
        return new NotFoundException(message);
    }

    private static Object[] fields(String action, String reason, Object... ids) {
        Object[] fields = new Object[4 + ids.length];
        fields[0] = "action";
        fields[1] = action;
        fields[2] = "reason";
        fields[3] = reason;
        System.arraycopy(ids, 0, fields, 4, ids.length);
        return fields;
    }
}
