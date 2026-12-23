package com.yahyaelomari.healthpack.common.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.boot.data.autoconfigure.web.DataWebAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.data.web.config.SpringDataWebSettings;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** The paging rules of every servlet service that uses Spring Data: what may be asked, and what a page looks like. */
@AutoConfiguration(before = DataWebAutoConfiguration.class)
@ConditionalOnClass({Pageable.class, WebMvcConfigurer.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class StrictPagingAutoConfiguration implements WebMvcConfigurer {

    private final int maxSize;

    public StrictPagingAutoConfiguration(@Value("${healthpack.paging.max-size:100}") int maxSize) {
        this.maxSize = maxSize;
    }

    /** A page is {@code {content, page: {size, number, totalElements, totalPages}}}, which Spring promises to keep. */
    @Bean
    static SpringDataWebSettings stablePageFormat() {
        return new SpringDataWebSettings(EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO);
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
