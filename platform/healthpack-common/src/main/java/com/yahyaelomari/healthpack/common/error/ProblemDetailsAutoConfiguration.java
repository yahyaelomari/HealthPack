package com.yahyaelomari.healthpack.common.error;

import java.sql.SQLException;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Error answers every REST service gives the same way: a {@link ProblemException}, a request that
 * fails validation, an unknown sort field, a broken query string, two changes at the same moment, and Spring's own
 * errors (wrong method, unreadable JSON).
 * It comes last, so a handler in the service itself wins.
 */
@AutoConfiguration
@ConditionalOnClass({ResponseEntityExceptionHandler.class, PropertyReferenceException.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import(ProblemDetailsAutoConfiguration.ProblemDetailsHandler.class)
public class ProblemDetailsAutoConfiguration {

    @Slf4j
    @RestControllerAdvice
    @Order(Ordered.LOWEST_PRECEDENCE)
    static class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

        /** PostgreSQL's code for a character that no text of it can hold. That is only the null character, U+0000. */
        private static final String UNSTORABLE_CHARACTER = "22021";

        @Override
        protected ResponseEntity<Object> handleMethodArgumentNotValid(
                MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
            String detail = ex.getBindingResult().getFieldErrors().stream()
                    .map(error -> error.getField() + ": " + error.getDefaultMessage())
                    .sorted()
                    .collect(Collectors.joining(", "));
            return handleExceptionInternal(
                    ex, ProblemDetail.forStatusAndDetail(status, detail), headers, status, request);
        }

        // Spring Data finds out about an unknown ?sort= field only when it builds the query.
        @ExceptionHandler(PropertyReferenceException.class)
        ProblemDetail handleUnknownSortField(PropertyReferenceException ex) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Unknown sort field");
        }

        // Tomcat reads the query string only when the first parameter is asked for, such as "?page=0&=".
        @ExceptionHandler(InvalidParameterException.class)
        ProblemDetail handleUnreadableParameters(InvalidParameterException ex) {
            return ProblemDetail.forStatusAndDetail(
                    HttpStatusCode.valueOf(ex.getErrorCode()), "The request parameters can't be read");
        }

        /** Nobody did anything wrong: two requests changed the same thing, and the second one works after a look at it. */
        @ExceptionHandler(OptimisticLockingFailureException.class)
        ProblemDetail handleTwoAtOnce(OptimisticLockingFailureException ex) {
            return ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "This was changed by someone else in the meantime. Please look at it again");
        }

        /** A bug, or something that broke. The caller learns only that; the log line has the correlation ID. */
        @ExceptionHandler(Exception.class)
        ProblemDetail handleUnexpected(Exception ex) throws Exception {
            if (ex instanceof AccessDeniedException || ex instanceof AuthenticationException) {
                throw ex; // Spring Security turns these into its 403 and 401
            }
            if (NestedExceptionUtils.getMostSpecificCause(ex) instanceof SQLException refused
                    && UNSTORABLE_CHARACTER.equals(refused.getSQLState())) {
                return ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, "The text contains a character that can't be saved");
            }
            log.error("Request failed unexpectedly", ex);
            return ProblemDetail.forStatusAndDetail(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side");
        }
    }
}
