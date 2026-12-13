package com.dispatchx.common.config;

import com.dispatchx.common.dto.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final class WindowCounter {
        volatile long windowEpochMinute;
        final AtomicInteger count = new AtomicInteger(0);

        WindowCounter(long windowEpochMinute) {
            this.windowEpochMinute = windowEpochMinute;
        }
    }

    private final boolean enabled;
    private final boolean redisEnabled;
    private final int requestsPerMinute;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, WindowCounter> localCounters = new ConcurrentHashMap<>();

    public RateLimitFilter(
            @Value("${dispatchx.rate-limit.enabled:true}") boolean enabled,
            @Value("${dispatchx.redis.enabled:false}") boolean redisEnabled,
            @Value("${dispatchx.rate-limit.requests-per-minute:120}") int requestsPerMinute,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider,
            ObjectMapper objectMapper
    ) {
        this.enabled = enabled;
        this.redisEnabled = redisEnabled;
        this.requestsPerMinute = requestsPerMinute;
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !enabled || !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String clientIp = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
        long currentMinute = Instant.now().getEpochSecond() / 60;
        String bucketKey = "dispatchx:ratelimit:" + clientIp + ":" + currentMinute;

        int currentCount = incrementCounter(bucketKey, currentMinute);
        response.setHeader("X-RateLimit-Limit", String.valueOf(requestsPerMinute));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(Math.max(0, requestsPerMinute - currentCount)));

        if (currentCount > requestsPerMinute) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(
                    response.getOutputStream(),
                    ApiResponse.error("Rate limit exceeded. Please retry in a minute."));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private int incrementCounter(String bucketKey, long currentMinute) {
        if (redisEnabled && redisTemplate != null) {
            try {
                Long val = redisTemplate.opsForValue().increment(bucketKey);
                if (val != null && val == 1L) {
                    redisTemplate.expire(bucketKey, Duration.ofSeconds(65));
                }
                if (val != null) {
                    return val.intValue();
                }
            } catch (Exception ignored) {
                // Fall back to in-memory counter if Redis is unreachable
            }
        }
        WindowCounter counter = localCounters.compute(bucketKey, (k, existing) -> {
            if (existing == null || existing.windowEpochMinute != currentMinute) {
                return new WindowCounter(currentMinute);
            }
            return existing;
        });
        if (localCounters.size() > 5000) {
            localCounters.entrySet().removeIf(e -> e.getValue().windowEpochMinute < currentMinute);
        }
        return counter.count.incrementAndGet();
    }
}
