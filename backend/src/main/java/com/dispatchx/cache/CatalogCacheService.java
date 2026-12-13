package com.dispatchx.cache;

import java.util.Optional;

public interface CatalogCacheService {
    Optional<String> get(String key);
    void put(String key, String value, long ttlSeconds);
    void evictByPrefix(String prefix);
    boolean isRedisBacked();
}
