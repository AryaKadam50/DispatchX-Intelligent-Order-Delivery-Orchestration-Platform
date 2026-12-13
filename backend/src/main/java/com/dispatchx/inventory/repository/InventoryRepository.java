package com.dispatchx.inventory.repository;

import com.dispatchx.inventory.dto.InventoryResponse;
import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.product.dto.ProductResponse;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductId(Long productId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Inventory i JOIN FETCH i.product p JOIN FETCH p.store s WHERE p.id = :productId")
    Optional<Inventory> findByProductIdForUpdate(@Param("productId") Long productId);

    @Query("""
            SELECT new com.dispatchx.product.dto.ProductResponse(
                p.id, s.id, s.name, s.zone, p.sku, p.name, p.description,
                p.category, p.price, p.active, i.availableQuantity, i.reservedQuantity, i.lowStockThreshold
            )
            FROM Inventory i
            JOIN i.product p
            JOIN p.store s
            WHERE s.active = true
              AND p.active = true
              AND (:storeId = 0L OR s.id = :storeId)
              AND (:category = '' OR LOWER(p.category) = LOWER(:category))
              AND (:query = '' OR LOWER(p.name) LIKE LOWER(CONCAT('%', :query, '%'))
                   OR LOWER(COALESCE(p.description, '')) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    Page<ProductResponse> searchActiveProducts(
            @Param("storeId") long storeId,
            @Param("category") String category,
            @Param("query") String query,
            Pageable pageable
    );

    @Query("""
            SELECT new com.dispatchx.product.dto.ProductResponse(
                p.id, s.id, s.name, s.zone, p.sku, p.name, p.description,
                p.category, p.price, p.active, i.availableQuantity, i.reservedQuantity, i.lowStockThreshold
            )
            FROM Inventory i
            JOIN i.product p
            JOIN p.store s
            WHERE (:storeId = 0L OR s.id = :storeId)
            """)
    Page<ProductResponse> findAllProductsForAdmin(@Param("storeId") long storeId, Pageable pageable);

    @Query("""
            SELECT new com.dispatchx.inventory.dto.InventoryResponse(
                i.id, p.id, p.sku, p.name, s.id, s.name,
                i.availableQuantity, i.reservedQuantity, i.lowStockThreshold,
                i.version, i.updatedAt
            )
            FROM Inventory i
            JOIN i.product p
            JOIN p.store s
            WHERE (:storeId = 0L OR s.id = :storeId)
              AND (:lowStockOnly = false OR i.availableQuantity <= i.lowStockThreshold)
            """)
    Page<InventoryResponse> findInventoryForAdmin(
            @Param("storeId") long storeId,
            @Param("lowStockOnly") boolean lowStockOnly,
            Pageable pageable
    );
}
