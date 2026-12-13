package com.dispatchx.common.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;

/**
 * Generates or validates X-Correlation-ID, populates safe SLF4J MDC fields for structured JSON logging,
 * and logs completed HTTP requests using matched route templates without sensitive payloads or credentials.
 */
@Component
public class RequestCorrelationFilter extends OncePerRequestFilter implements Ordered {

    public static final String CORRELATION_HEADER = "X-Correlation-ID";
    public static final String MDC_CORRELATION_ID = "correlationId";
    private static final Logger log = LoggerFactory.getLogger(RequestCorrelationFilter.class);

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        long startNanos = System.nanoTime();
        String correlationId = resolveCorrelationId(request.getHeader(CORRELATION_HEADER));

        MDC.put(MDC_CORRELATION_ID, correlationId);
        MDC.put("httpMethod", request.getMethod());
        response.setHeader(CORRELATION_HEADER, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            long durationMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
            String routeTemplate = resolveRouteTemplate(request);
            int status = response.getStatus();

            MDC.put("routeTemplate", routeTemplate);
            MDC.put("httpStatus", String.valueOf(status));
            MDC.put("durationMs", String.valueOf(durationMs));

            if (routeTemplate.startsWith("/actuator")) {
                log.debug("http_request_completed method={} route={} status={} durationMs={}",
                        request.getMethod(), routeTemplate, status, durationMs);
            } else if (status >= 500) {
                log.error("http_request_completed method={} route={} status={} durationMs={}",
                        request.getMethod(), routeTemplate, status, durationMs);
            } else {
                log.info("http_request_completed method={} route={} status={} durationMs={}",
                        request.getMethod(), routeTemplate, status, durationMs);
            }

            MDC.clear();
        }
    }

    private String resolveCorrelationId(String incoming) {
        if (incoming != null) {
            String trimmed = incoming.trim();
            if (!trimmed.isEmpty() && trimmed.length() <= 64 && trimmed.matches("^[A-Za-z0-9._-]+$")) {
                return trimmed;
            }
        }
        return UUID.randomUUID().toString();
    }

    private String resolveRouteTemplate(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (pattern != null) {
            String p = pattern.toString();
            if (!p.isBlank()) {
                return p;
            }
        }
        String uri = request.getRequestURI();
        if (uri == null || uri.isBlank()) {
            return "unknown";
        }
        // Redact numeric path segments when no Spring MVC pattern was matched (e.g. early security rejection)
        return uri.replaceAll("/[0-9]+", "/{id}");
    }
}
