package com.dispatchx.cache;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@ConditionalOnProperty(name = "dispatchx.redis.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpCatalogCacheService implements CatalogCacheService {

    @Override
    public Optional<String> get(String key) {
        return Optional.empty();
    }

    @Override
    public void put(String key, String value, long ttlSeconds) {
        // No-op when Redis is disabled
    }

    @Override
    public void evictByPrefix(String prefix) {
        // No-op when Redis is disabled
    }

    @Override
    public boolean isRedisBacked() {
        return false;
    }
}
