package com.dispatchx.inventory.service;

import com.dispatchx.cache.CatalogCacheHelper;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.BusinessRuleException;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.observability.DispatchXMetrics;
import com.dispatchx.inventory.dto.InventoryResponse;
import com.dispatchx.inventory.dto.InventoryUpdateRequest;
import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.inventory.repository.InventoryRepository;
import com.dispatchx.product.entity.Product;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    public record StockItem(Long productId, int quantity) {
    }

    private final InventoryRepository inventoryRepository;
    private final CatalogCacheHelper cacheHelper;
    private final DispatchXMetrics metrics;

    public InventoryService(InventoryRepository inventoryRepository, CatalogCacheHelper cacheHelper) {
        this(inventoryRepository, cacheHelper, DispatchXMetrics.noop());
    }

    @Autowired
    public InventoryService(
            InventoryRepository inventoryRepository,
            CatalogCacheHelper cacheHelper,
            DispatchXMetrics metrics
    ) {
        this.inventoryRepository = inventoryRepository;
        this.cacheHelper = cacheHelper;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public PagedResponse<InventoryResponse> getInventoryForAdmin(Long storeId, boolean lowStockOnly, int page, int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 50), Sort.by("id").ascending());
        long storeFilter = storeId == null ? 0L : storeId;
        return PagedResponse.from(inventoryRepository.findInventoryForAdmin(storeFilter, lowStockOnly, pageable));
    }

    @Transactional
    public InventoryResponse updateInventory(Long productId, InventoryUpdateRequest request) {
        Inventory inventory = inventoryRepository.findByProductIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory not found for product id: " + productId));
        inventory.setAvailableQuantity(request.availableQuantity());
        if (request.lowStockThreshold() != null) {
            inventory.setLowStockThreshold(request.lowStockThreshold());
        }
        inventory = inventoryRepository.save(inventory);
        cacheHelper.evictProducts();
        Product product = inventory.getProduct();
        return new InventoryResponse(
                inventory.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getStore().getId(),
                product.getStore().getName(),
                inventory.getAvailableQuantity(),
                inventory.getReservedQuantity(),
                inventory.getLowStockThreshold(),
                inventory.getVersion(),
                inventory.getUpdatedAt()
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reserveStock(List<StockItem> items) {
        for (StockItem item : sortByProductId(items)) {
            Inventory inventory = lockInventory(item.productId());
            Product product = inventory.getProduct();
            if (!product.isActive() || !product.getStore().isActive()) {
                metrics.recordInventoryReservationFailure("inactive_product");
                throw new BusinessRuleException("Product '" + product.getName() + "' is no longer active");
            }
            if (inventory.getAvailableQuantity() < item.quantity()) {
                metrics.recordInventoryReservationFailure("insufficient_stock");
                throw new BusinessRuleException(
                        "Insufficient stock for '" + product.getName() + "': requested "
                                + item.quantity() + ", available " + inventory.getAvailableQuantity());
            }
            inventory.setAvailableQuantity(inventory.getAvailableQuantity() - item.quantity());
            inventory.setReservedQuantity(inventory.getReservedQuantity() + item.quantity());
            inventoryRepository.save(inventory);
            log.debug("Reserved {} units of productId={} (remaining available={})",
                    item.quantity(), item.productId(), inventory.getAvailableQuantity());
        }
        cacheHelper.evictProducts();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmReservedStock(List<StockItem> items) {
        for (StockItem item : sortByProductId(items)) {
            Inventory inventory = lockInventory(item.productId());
            int newReserved = Math.max(0, inventory.getReservedQuantity() - item.quantity());
            inventory.setReservedQuantity(newReserved);
            inventoryRepository.save(inventory);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseReservedStock(List<StockItem> items) {
        for (StockItem item : sortByProductId(items)) {
            Inventory inventory = lockInventory(item.productId());
            inventory.setAvailableQuantity(inventory.getAvailableQuantity() + item.quantity());
            int newReserved = Math.max(0, inventory.getReservedQuantity() - item.quantity());
            inventory.setReservedQuantity(newReserved);
            inventoryRepository.save(inventory);
            log.debug("Released {} reserved units back to available for productId={}", item.quantity(), item.productId());
        }
        cacheHelper.evictProducts();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restoreConfirmedStock(List<StockItem> items) {
        for (StockItem item : sortByProductId(items)) {
            Inventory inventory = lockInventory(item.productId());
            inventory.setAvailableQuantity(inventory.getAvailableQuantity() + item.quantity());
            inventoryRepository.save(inventory);
            log.debug("Restored {} confirmed units back to available for productId={}", item.quantity(), item.productId());
        }
        cacheHelper.evictProducts();
    }

    private Inventory lockInventory(Long productId) {
        return inventoryRepository.findByProductIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory not found for product id: " + productId));
    }

    // Consistent ascending lock order prevents deadlocks across concurrent multi-item checkouts.
    private List<StockItem> sortByProductId(List<StockItem> items) {
        return items.stream()
                .sorted(Comparator.comparing(StockItem::productId))
                .toList();
    }
}
