package com.yahyaelomari.healthpack.common.error;

import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Error answers every REST service gives the same way: a {@link ProblemException}, a request that
 * fails validation, an unknown sort field, and Spring's own errors (wrong method, unreadable JSON).
 * It comes last, so a handler in the service itself wins.
 */
@AutoConfiguration
@ConditionalOnClass({ResponseEntityExceptionHandler.class, PropertyReferenceException.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import(ProblemDetailsAutoConfiguration.ProblemDetailsHandler.class)
public class ProblemDetailsAutoConfiguration {

    @RestControllerAdvice
    @Order(Ordered.LOWEST_PRECEDENCE)
    static class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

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
    }
}
