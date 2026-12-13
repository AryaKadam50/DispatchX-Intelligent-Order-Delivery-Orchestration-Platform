package com.dispatchx.store.service;

import com.dispatchx.cache.CatalogCacheHelper;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.store.dto.StoreRequest;
import com.dispatchx.store.dto.StoreSummaryResponse;
import com.dispatchx.store.entity.Store;
import com.dispatchx.store.repository.StoreRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StoreService {

    private final StoreRepository storeRepository;
    private final CatalogCacheHelper cacheHelper;
    private final long storesTtlSeconds;

    public StoreService(
            StoreRepository storeRepository,
            CatalogCacheHelper cacheHelper,
            @Value("${dispatchx.redis.stores-ttl-seconds:60}") long storesTtlSeconds
    ) {
        this.storeRepository = storeRepository;
        this.cacheHelper = cacheHelper;
        this.storesTtlSeconds = storesTtlSeconds;
    }

    @Transactional(readOnly = true)
    public PagedResponse<StoreSummaryResponse> getActiveStores(String zone, int page, int size) {
        int safeSize = Math.min(size, 50);
        String normalizedZone = zone == null ? "" : zone.trim().toLowerCase();
        String cacheKey = CatalogCacheHelper.STORES_PREFIX + normalizedZone + ":" + page + ":" + safeSize;

        return cacheHelper.getOrLoad(
                cacheKey,
                storesTtlSeconds,
                new TypeReference<>() {
                },
                () -> {
                    Pageable pageable = PageRequest.of(page, safeSize, Sort.by("id").ascending());
                    Page<Store> stores = normalizedZone.isBlank()
                            ? storeRepository.findByActiveTrue(pageable)
                            : storeRepository.findByZoneIgnoreCaseAndActiveTrue(normalizedZone, pageable);
                    return PagedResponse.from(stores.map(StoreSummaryResponse::from));
                }
        );
    }

    @Transactional(readOnly = true)
    public StoreSummaryResponse getActiveStore(Long storeId) {
        Store store = findStoreEntity(storeId);
        if (!store.isActive()) {
            throw new ResourceNotFoundException("Active store not found with id: " + storeId);
        }
        return StoreSummaryResponse.from(store);
    }

    @Transactional(readOnly = true)
    public PagedResponse<StoreSummaryResponse> getAllStoresForAdmin(int page, int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 50), Sort.by("id").ascending());
        return PagedResponse.from(storeRepository.findAll(pageable).map(StoreSummaryResponse::from));
    }

    @Transactional
    public StoreSummaryResponse createStore(StoreRequest request) {
        Store store = new Store(
                request.name().trim(),
                request.zone().trim(),
                request.address().trim(),
                request.latitude(),
                request.longitude(),
                request.avgPrepTimeMinutes()
        );
        Store saved = storeRepository.save(store);
        cacheHelper.evictStores();
        return StoreSummaryResponse.from(saved);
    }

    @Transactional
    public StoreSummaryResponse updateStore(Long storeId, StoreRequest request) {
        Store store = findStoreEntity(storeId);
        store.setName(request.name().trim());
        store.setZone(request.zone().trim());
        store.setAddress(request.address().trim());
        store.setLatitude(request.latitude());
        store.setLongitude(request.longitude());
        store.setAvgPrepTimeMinutes(request.avgPrepTimeMinutes());
        Store saved = storeRepository.save(store);
        cacheHelper.evictStores();
        cacheHelper.evictProducts();
        return StoreSummaryResponse.from(saved);
    }

    @Transactional
    public StoreSummaryResponse setStoreActiveStatus(Long storeId, boolean active) {
        Store store = findStoreEntity(storeId);
        store.setActive(active);
        Store saved = storeRepository.save(store);
        cacheHelper.evictStores();
        cacheHelper.evictProducts();
        return StoreSummaryResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Store findStoreEntity(Long storeId) {
        return storeRepository.findById(storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Store not found with id: " + storeId));
    }
}
