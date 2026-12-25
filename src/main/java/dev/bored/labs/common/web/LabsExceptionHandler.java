package dev.bored.labs.common.web;

import dev.bored.common.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Answers the failures common-lib's handler would turn into a 500 with a stack trace: a bad path variable or
 * parameter, a lost optimistic or pessimistic lock. It has to come first: common-lib's catch-all handles every
 * {@code RuntimeException}. Messages are fixed text and the logs say nothing about the request, because a message from
 * the framework can quote the value that was sent.
 */
@Slf4j
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LabsExceptionHandler {

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> invalidParameter(MethodArgumentTypeMismatchException ex,
                                                                HttpServletRequest request) {
        log.warn("Invalid request parameter");
        String message = ex.getParameter().hasParameterAnnotation(PathVariable.class)
                ? "That id isn't valid."
                : "That value isn't valid.";
        return answer(HttpStatus.BAD_REQUEST, message, request);
    }

    /** common-lib answers the same 400 but logs the framework's message, which can quote the body. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadableBody(HttpServletRequest request) {
        log.warn("Unreadable request body");
        return answer(HttpStatus.BAD_REQUEST, "The request couldn't be read. Check the values and try again.", request);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> staleVersion(HttpServletRequest request) {
        log.warn("Optimistic lock failure");
        return answer(HttpStatus.CONFLICT, "This was changed after you read it. Reload and try again.", request);
    }

    /** The ledger lock was not free within the database's lock timeout. */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> lockNotAvailable(HttpServletRequest request) {
        log.warn("Lock not available");
        return answer(HttpStatus.CONFLICT, "Another change is in progress. Try again.", request);
    }

    private static ResponseEntity<Map<String, Object>> answer(HttpStatus status, String message,
                                                              HttpServletRequest request) {
        return ResponseEntity.status(status)
                .body(ErrorResponse.of(status.value(), status.getReasonPhrase(), message, request.getRequestURI()));
    }
}
