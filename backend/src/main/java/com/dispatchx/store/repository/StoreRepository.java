package com.dispatchx.store.repository;

import com.dispatchx.store.entity.Store;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StoreRepository extends JpaRepository<Store, Long> {
    List<Store> findByActiveTrue();
    List<Store> findByZoneIgnoreCaseAndActiveTrue(String zone);
}
