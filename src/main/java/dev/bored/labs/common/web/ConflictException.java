package dev.bored.labs.common.web;

import dev.bored.common.exception.GenericException;
import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * The request conflicts with the current state: a stale version, a delete blocked by existing data, or an account at a
 * count limit (answers 409). common-lib has no such exception; its handler answers this one like any other
 * {@link GenericException}.
 */
public class ConflictException extends GenericException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message a fixed sentence a person can act on (shown to the user as is); it never echoes input
     */
    public ConflictException(String message) {
        super(message, HttpStatus.CONFLICT);
    }
}
