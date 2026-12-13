package com.dispatchx.product.service;

import com.dispatchx.cache.CatalogCacheHelper;
import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.DuplicateResourceException;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.inventory.repository.InventoryRepository;
import com.dispatchx.product.dto.ProductRequest;
import com.dispatchx.product.dto.ProductResponse;
import com.dispatchx.product.entity.Product;
import com.dispatchx.product.repository.ProductRepository;
import com.dispatchx.store.entity.Store;
import com.dispatchx.store.service.StoreService;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final StoreService storeService;
    private final CatalogCacheHelper cacheHelper;
    private final long productsTtlSeconds;

    public ProductService(
            ProductRepository productRepository,
            InventoryRepository inventoryRepository,
            StoreService storeService,
            CatalogCacheHelper cacheHelper,
            @Value("${dispatchx.redis.products-ttl-seconds:30}") long productsTtlSeconds
    ) {
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
        this.storeService = storeService;
        this.cacheHelper = cacheHelper;
        this.productsTtlSeconds = productsTtlSeconds;
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> searchActiveProducts(
            Long storeId,
            String category,
            String query,
            int page,
            int size
    ) {
        int safeSize = Math.min(size, 50);
        long storeFilter = storeId == null ? 0L : storeId;
        String categoryFilter = category == null ? "" : category.trim();
        String queryFilter = query == null ? "" : query.trim();

        String cacheKey = CatalogCacheHelper.PRODUCTS_PREFIX
                + storeFilter + ":" + categoryFilter.toLowerCase() + ":"
                + queryFilter.toLowerCase() + ":" + page + ":" + safeSize;

        return cacheHelper.getOrLoad(
                cacheKey,
                productsTtlSeconds,
                new TypeReference<>() {
                },
                () -> {
                    Pageable pageable = PageRequest.of(page, safeSize, Sort.by("id").ascending());
                    return PagedResponse.from(
                            inventoryRepository.searchActiveProducts(storeFilter, categoryFilter, queryFilter, pageable));
                }
        );
    }

    @Transactional(readOnly = true)
    public ProductResponse getActiveProduct(Long productId) {
        Product product = findProductEntity(productId);
        if (!product.isActive() || !product.getStore().isActive()) {
            throw new ResourceNotFoundException("Active product not found with id: " + productId);
        }
        Inventory inventory = inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory not found for product id: " + productId));
        return ProductResponse.from(product, inventory);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProductResponse> getAllProductsForAdmin(Long storeId, int page, int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 50), Sort.by("id").ascending());
        long storeFilter = storeId == null ? 0L : storeId;
        return PagedResponse.from(inventoryRepository.findAllProductsForAdmin(storeFilter, pageable));
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        Store store = storeService.findStoreEntity(request.storeId());
        String sku = request.sku().trim().toUpperCase();
        if (productRepository.existsByStoreIdAndSkuIgnoreCase(store.getId(), sku)) {
            throw new DuplicateResourceException(
                    "Product with SKU '" + sku + "' already exists in store " + store.getId());
        }

        Product product = new Product(
                store,
                sku,
                request.name().trim(),
                request.description() != null ? request.description().trim() : null,
                request.category().trim(),
                request.price()
        );
        product = productRepository.save(product);

        int initialStock = request.initialStock() != null ? request.initialStock() : 0;
        int lowStockThreshold = request.lowStockThreshold() != null ? request.lowStockThreshold() : 5;
        Inventory inventory = inventoryRepository.save(new Inventory(product, initialStock, lowStockThreshold));

        cacheHelper.evictProducts();
        return ProductResponse.from(product, inventory);
    }

    @Transactional
    public ProductResponse updateProduct(Long productId, ProductRequest request) {
        Product product = findProductEntity(productId);
        product.setName(request.name().trim());
        product.setDescription(request.description() != null ? request.description().trim() : null);
        product.setCategory(request.category().trim());
        product.setPrice(request.price());
        product = productRepository.save(product);

        Inventory inventory = inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory not found for product id: " + productId));
        cacheHelper.evictProducts();
        return ProductResponse.from(product, inventory);
    }

    @Transactional
    public ProductResponse setProductActiveStatus(Long productId, boolean active) {
        Product product = findProductEntity(productId);
        product.setActive(active);
        product = productRepository.save(product);

        Inventory inventory = inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory not found for product id: " + productId));
        cacheHelper.evictProducts();
        return ProductResponse.from(product, inventory);
    }

    @Transactional(readOnly = true)
    public Product findProductEntity(Long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + productId));
    }
}
