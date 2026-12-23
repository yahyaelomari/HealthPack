package com.yahyaelomari.healthpack.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.springframework.data.domain.Pageable;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Rejects bad paging input with 400 before the controller runs, on every endpoint that takes a {@link Pageable}.
 *
 * <p>Spring's own resolver silently replaces a page or size it can't parse with the default, and passes
 * any sort text on to Spring Data, which refuses it with a 500. Here {@code page} and {@code size} must be
 * whole numbers, {@code size} is capped, and each {@code sort} must look like {@code field} or
 * {@code field,asc|desc}. A well-formed but unknown field still reaches Spring Data, whose
 * PropertyReferenceException each service's exception handler turns into 400.
 */
public class StrictPaging implements HandlerInterceptor {

    private static final Pattern NUMBER = Pattern.compile("\\d{1,9}");
    private static final Pattern FIELD =
            Pattern.compile("[A-Za-z][A-Za-z0-9]{0,63}(\\.[A-Za-z][A-Za-z0-9]{0,63}){0,3}");
    private static final Pattern DIRECTION = Pattern.compile("(?i)asc|desc");

    private final int maxSize;
    private final int lastPage;

    public StrictPaging(int maxSize) {
        this.maxSize = maxSize;
        // Spring Data counts the rows to skip in an int, and answers with a 500 when they don't fit
        this.lastPage = Integer.MAX_VALUE / maxSize - 1;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method && takesPageable(method)) {
            check(request);
        }
        return true;
    }

    private static boolean takesPageable(HandlerMethod method) {
        return Arrays.stream(method.getMethodParameters())
                .anyMatch(p -> Pageable.class.isAssignableFrom(p.getParameterType()));
    }

    private void check(HttpServletRequest request) {
        String page = request.getParameter("page");
        if (page != null && (!NUMBER.matcher(page).matches() || Integer.parseInt(page) > lastPage)) {
            throw invalid("page must be a whole number from 0 to " + lastPage);
        }
        String size = request.getParameter("size");
        if (size != null
                && (!NUMBER.matcher(size).matches()
                        || Integer.parseInt(size) < 1
                        || Integer.parseInt(size) > maxSize)) {
            throw invalid("size must be a whole number from 1 to " + maxSize);
        }
        String[] sorts = request.getParameterValues("sort");
        if (sorts != null) {
            for (String sort : sorts) {
                if (!validSort(sort)) {
                    throw invalid("sort must be field or field,asc or field,desc");
                }
            }
        }
    }

    private static boolean validSort(String sort) {
        String[] parts = sort.split(",", -1);
        if (parts.length > 2 || !FIELD.matcher(parts[0]).matches()) {
            return false;
        }
        return parts.length == 1 || DIRECTION.matcher(parts[1]).matches();
    }

    private static InvalidPagingException invalid(String detail) {
        return new InvalidPagingException(detail);
    }
}
