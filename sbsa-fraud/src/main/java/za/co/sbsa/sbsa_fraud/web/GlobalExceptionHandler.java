package za.co.sbsa.sbsa_fraud.web;

import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import za.co.sbsa.sbsa_fraud.service.exception.DuplicateTransactionException;
import za.co.sbsa.sbsa_fraud.service.exception.InvalidTransactionException;
import za.co.sbsa.sbsa_fraud.service.exception.TransactionNotFoundException;
import za.co.sbsa.sbsa_fraud.web.dto.ErrorResponse;

/**
 * Turns exceptions into {@link ErrorResponse} JSON with the right HTTP status (NFR-05).
 * Controllers and services just throw; this class decides what the caller sees.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * One or more fields failed their annotation checks on {@code TransactionRequest}: 400.
     * <p>
     * Fix for defect D-07: every invalid field is reported, sorted by field name and
     * separated by "; ", so the caller can fix them all in one go.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField)
                        .thenComparing(FieldError::getDefaultMessage,
                                Comparator.nullsFirst(Comparator.<String>naturalOrder())))
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                message.isEmpty() ? "Request is invalid" : message);
    }

    /** The body was not valid JSON, or a value had the wrong type: 400. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return error(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
                "Request body is not valid JSON or has a value of the wrong type");
    }

    /** Unknown account, channel, type or city, or a future timestamp: 400. */
    @ExceptionHandler(InvalidTransactionException.class)
    public ResponseEntity<ErrorResponse> handleInvalid(InvalidTransactionException ex) {
        return error(HttpStatus.BAD_REQUEST, ex.getCode(), ex.getMessage());
    }

    /** Reference already processed: 409. */
    @ExceptionHandler(DuplicateTransactionException.class)
    public ResponseEntity<ErrorResponse> handleDuplicate(DuplicateTransactionException ex) {
        return error(HttpStatus.CONFLICT, "DUPLICATE_TRANSACTION", ex.getMessage());
    }

    /** No transaction with that reference: 404 (FR-11). */
    @ExceptionHandler(TransactionNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(TransactionNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", ex.getMessage());
    }

    /**
     * The database rejected a write, e.g. two identical references arriving at the same
     * moment both passed the duplicate check. The UNIQUE constraint is the final guard: 409.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return error(HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with existing data");
    }

    // ---- Fix for defect D-06 ---------------------------------------------------------
    // Spring signals these client mistakes with exceptions. Before release 1.2.0 they fell
    // through to handleUnexpected below and came back as 500 INTERNAL_ERROR, which told the
    // caller the server was broken when the request was wrong, and filled the log with
    // stack traces. Each now gets its proper status.

    /** Wrong HTTP method, e.g. PUT or DELETE on a transaction: 405, with an Allow header. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        Set<HttpMethod> allowed = ex.getSupportedHttpMethods();
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED);
        if (allowed != null && !allowed.isEmpty()) {
            builder.allow(allowed.toArray(HttpMethod[]::new));
        }
        return builder.body(new ErrorResponse("METHOD_NOT_ALLOWED",
                "HTTP method " + ex.getMethod() + " is not supported at this address"));
    }

    /** Body sent with a content type other than JSON: 415. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        String sent = ex.getContentType() == null ? "none" : ex.getContentType().toString();
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "Content type '" + sent + "' is not supported; send application/json");
    }

    /** No endpoint at this address: 404. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoEndpoint(NoResourceFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no endpoint at this address");
    }

    /** Anything unexpected: logged in full here, but the caller sees no internals: 500. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unexpected error", ex);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred");
    }

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorResponse(code, message));
    }
}
