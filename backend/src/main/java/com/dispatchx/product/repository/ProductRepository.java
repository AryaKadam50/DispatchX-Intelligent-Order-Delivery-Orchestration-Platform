package com.dispatchx.product.repository;

import com.dispatchx.product.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {
    List<Product> findByStoreIdAndActiveTrue(Long storeId);
    List<Product> findByStoreIdAndCategoryIgnoreCaseAndActiveTrue(Long storeId, String category);
    boolean existsByStoreIdAndSkuIgnoreCase(Long storeId, String sku);
}
