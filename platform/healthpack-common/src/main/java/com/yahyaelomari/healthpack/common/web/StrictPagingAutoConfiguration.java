package com.yahyaelomari.healthpack.common.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Adds {@link StrictPaging} to every servlet service that uses Spring Data paging. */
@AutoConfiguration
@ConditionalOnClass({Pageable.class, WebMvcConfigurer.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class StrictPagingAutoConfiguration implements WebMvcConfigurer {

    private final int maxSize;

    public StrictPagingAutoConfiguration(@Value("${healthpack.paging.max-size:100}") int maxSize) {
        this.maxSize = maxSize;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new StrictPaging(maxSize));
    }

    /** Sends StrictPaging's 400 as an RFC 9457 problem detail. */
    @RestControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    static class StrictPagingErrors {

        @ExceptionHandler(InvalidPagingException.class)
        ProblemDetail handle(InvalidPagingException ex) {
            return ex.getBody();
        }
    }
}
