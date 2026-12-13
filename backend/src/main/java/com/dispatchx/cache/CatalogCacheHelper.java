package com.dispatchx.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

@Component
public class CatalogCacheHelper {

    public static final String STORES_PREFIX = "dispatchx:stores:";
    public static final String PRODUCTS_PREFIX = "dispatchx:products:";

    private final CatalogCacheService cacheService;
    private final ObjectMapper objectMapper;

    public CatalogCacheHelper(CatalogCacheService cacheService, ObjectMapper objectMapper) {
        this.cacheService = cacheService;
        this.objectMapper = objectMapper;
    }

    public <T> T getOrLoad(String key, long ttlSeconds, TypeReference<T> typeRef, Supplier<T> loader) {
        var cached = cacheService.get(key);
        if (cached.isPresent()) {
            try {
                return objectMapper.readValue(cached.get(), typeRef);
            } catch (Exception ignored) {
                // Fall through to DB loader on deserialization mismatch
            }
        }
        T fresh = loader.get();
        try {
            cacheService.put(key, objectMapper.writeValueAsString(fresh), ttlSeconds);
        } catch (Exception ignored) {
            // Do not fail request if cache write fails
        }
        return fresh;
    }

    public void evictStores() {
        cacheService.evictByPrefix(STORES_PREFIX);
    }

    public void evictProducts() {
        cacheService.evictByPrefix(PRODUCTS_PREFIX);
    }
}
