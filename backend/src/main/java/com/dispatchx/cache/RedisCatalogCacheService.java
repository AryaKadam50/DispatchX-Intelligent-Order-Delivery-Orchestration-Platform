package com.dispatchx.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;

@Service
@ConditionalOnProperty(name = "dispatchx.redis.enabled", havingValue = "true")
public class RedisCatalogCacheService implements CatalogCacheService {

    private static final Logger log = LoggerFactory.getLogger(RedisCatalogCacheService.class);

    private final StringRedisTemplate redisTemplate;

    public RedisCatalogCacheService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public Optional<String> get(String key) {
        try {
            return Optional.ofNullable(redisTemplate.opsForValue().get(key));
        } catch (Exception ex) {
            log.warn("Redis read failed for key={}: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void put(String key, String value, long ttlSeconds) {
        try {
            redisTemplate.opsForValue().set(key, value, Duration.ofSeconds(ttlSeconds));
        } catch (Exception ex) {
            log.warn("Redis write failed for key={}: {}", key, ex.getMessage());
        }
    }

    @Override
    public void evictByPrefix(String prefix) {
        try {
            Set<String> keys = redisTemplate.keys(prefix + "*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (Exception ex) {
            log.warn("Redis eviction failed for prefix={}: {}", prefix, ex.getMessage());
        }
    }

    @Override
    public boolean isRedisBacked() {
        return true;
    }
}
