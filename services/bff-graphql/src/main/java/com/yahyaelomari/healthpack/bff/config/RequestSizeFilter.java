package com.yahyaelomari.healthpack.bff.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.ContentCachingRequestWrapper;

/**
 * Refuses a request that is too long, before all of it is read and understood. It counts what really arrives, because a
 * request doesn't have to say how long it is.
 */
@Component
class RequestSizeFilter extends OncePerRequestFilter {

    private final int most;

    RequestSizeFilter(QueryLimitProperties limits) {
        this.most = Math.toIntExact(limits.maxRequestSize().toBytes());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > most) {
            response.sendError(HttpStatus.CONTENT_TOO_LARGE.value());
            return;
        }
        chain.doFilter(new CountedRequest(request, most), response);
    }

    private static final class CountedRequest extends ContentCachingRequestWrapper {

        private CountedRequest(HttpServletRequest request, int most) {
            super(request, most);
        }

        @Override
        protected void handleContentOverflow(int most) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
        }
    }
}
