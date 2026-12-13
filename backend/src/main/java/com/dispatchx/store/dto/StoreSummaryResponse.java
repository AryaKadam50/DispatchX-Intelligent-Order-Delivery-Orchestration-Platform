package com.dispatchx.store.dto;

import com.dispatchx.store.entity.Store;

public record StoreSummaryResponse(
        Long id,
        String name,
        String zone,
        String address,
        Double latitude,
        Double longitude,
        Integer avgPrepTimeMinutes,
        boolean active
) {
    public static StoreSummaryResponse from(Store store) {
        return new StoreSummaryResponse(
                store.getId(),
                store.getName(),
                store.getZone(),
                store.getAddress(),
                store.getLatitude(),
                store.getLongitude(),
                store.getAvgPrepTimeMinutes(),
                store.isActive()
        );
    }
}
