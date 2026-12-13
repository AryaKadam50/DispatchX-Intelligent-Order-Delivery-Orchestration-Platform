package com.dispatchx.cart.service;

import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.dto.CartItemResponse;
import com.dispatchx.cart.dto.CartResponse;
import com.dispatchx.cart.dto.UpdateCartItemRequest;
import com.dispatchx.cart.entity.Cart;
import com.dispatchx.cart.entity.CartItem;
import com.dispatchx.cart.repository.CartRepository;
import com.dispatchx.common.exception.BusinessRuleException;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.customer.entity.Customer;
import com.dispatchx.customer.repository.CustomerRepository;
import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.inventory.repository.InventoryRepository;
import com.dispatchx.product.entity.Product;
import com.dispatchx.product.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class CartService {

    public static final BigDecimal FREE_DELIVERY_THRESHOLD = new BigDecimal("499.00");
    public static final BigDecimal STANDARD_DELIVERY_FEE = new BigDecimal("25.00");

    private final CartRepository cartRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;

    public CartService(
            CartRepository cartRepository,
            CustomerRepository customerRepository,
            ProductRepository productRepository,
            InventoryRepository inventoryRepository
    ) {
        this.cartRepository = cartRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional(readOnly = true)
    public CartResponse getCart(Long userId) {
        Customer customer = findCustomerByUserId(userId);
        Optional<Cart> existing = cartRepository.findByCustomerId(customer.getId());
        if (existing.isEmpty()) {
            return emptyCartResponse();
        }
        return toCartResponse(existing.get());
    }

    @Transactional
    public CartResponse addItem(Long userId, AddToCartRequest request) {
        Customer customer = findCustomerByUserId(userId);
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + request.productId()));

        if (!product.isActive() || !product.getStore().isActive()) {
            throw new BusinessRuleException("This product or store is currently unavailable");
        }

        Inventory inventory = inventoryRepository.findByProductId(product.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Inventory missing for product: " + product.getId()));

        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseGet(() -> cartRepository.save(new Cart(customer)));

        if (cart.getStore() != null && !cart.getItems().isEmpty()
                && !cart.getStore().getId().equals(product.getStore().getId())) {
            throw new BusinessRuleException(
                    "Cart contains items from '" + cart.getStore().getName()
                            + "'. Clear your cart before adding items from another store.");
        }

        cart.setStore(product.getStore());

        CartItem existingItem = cart.getItems().stream()
                .filter(item -> item.getProduct().getId().equals(product.getId()))
                .findFirst()
                .orElse(null);

        int newQty = (existingItem != null ? existingItem.getQuantity() : 0) + request.quantity();
        if (newQty > inventory.getAvailableQuantity()) {
            throw new BusinessRuleException(
                    "Insufficient stock for '" + product.getName() + "': requested "
                            + newQty + ", available " + inventory.getAvailableQuantity());
        }

        if (existingItem != null) {
            existingItem.setQuantity(newQty);
        } else {
            cart.getItems().add(new CartItem(cart, product, newQty));
        }

        cart = cartRepository.save(cart);
        return toCartResponse(cart);
    }

    @Transactional
    public CartResponse updateItemQuantity(Long userId, Long productId, UpdateCartItemRequest request) {
        Customer customer = findCustomerByUserId(userId);
        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Cart is empty"));

        CartItem item = cart.getItems().stream()
                .filter(ci -> ci.getProduct().getId().equals(productId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Product not found in cart: " + productId));

        if (request.quantity() == 0) {
            cart.getItems().remove(item);
            if (cart.getItems().isEmpty()) {
                cart.setStore(null);
            }
            cart = cartRepository.save(cart);
            return toCartResponse(cart);
        }

        Product product = item.getProduct();
        if (!product.isActive() || !product.getStore().isActive()) {
            throw new BusinessRuleException("Product '" + product.getName() + "' is no longer active");
        }

        Inventory inventory = inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory missing for product: " + productId));

        if (request.quantity() > inventory.getAvailableQuantity()) {
            throw new BusinessRuleException(
                    "Insufficient stock for '" + product.getName() + "': requested "
                            + request.quantity() + ", available " + inventory.getAvailableQuantity());
        }

        item.setQuantity(request.quantity());
        cart = cartRepository.save(cart);
        return toCartResponse(cart);
    }

    @Transactional
    public CartResponse removeItem(Long userId, Long productId) {
        Customer customer = findCustomerByUserId(userId);
        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Cart is empty"));

        boolean removed = cart.getItems().removeIf(ci -> ci.getProduct().getId().equals(productId));
        if (!removed) {
            throw new ResourceNotFoundException("Product not found in cart: " + productId);
        }
        if (cart.getItems().isEmpty()) {
            cart.setStore(null);
        }
        cart = cartRepository.save(cart);
        return toCartResponse(cart);
    }

    @Transactional
    public void clearCartByCustomerId(Long customerId) {
        cartRepository.findByCustomerId(customerId).ifPresent(cart -> {
            cart.getItems().clear();
            cart.setStore(null);
            cartRepository.save(cart);
        });
    }

    @Transactional
    public void clearCartForUser(Long userId) {
        Customer customer = findCustomerByUserId(userId);
        clearCartByCustomerId(customer.getId());
    }

    public static BigDecimal calculateDeliveryFee(BigDecimal subtotal) {
        if (subtotal == null || subtotal.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        return subtotal.compareTo(FREE_DELIVERY_THRESHOLD) >= 0
                ? BigDecimal.ZERO
                : STANDARD_DELIVERY_FEE;
    }

    private Customer findCustomerByUserId(Long userId) {
        return customerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer profile not found"));
    }

    private CartResponse emptyCartResponse() {
        return new CartResponse(
                null, null, null, null,
                List.of(), 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                false, List.of("Cart is empty")
        );
    }

    private CartResponse toCartResponse(Cart cart) {
        List<CartItemResponse> itemResponses = new ArrayList<>();
        List<String> issues = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int totalItems = 0;

        if (cart.getStore() != null && !cart.getStore().isActive()) {
            issues.add("Store '" + cart.getStore().getName() + "' is currently inactive");
        }

        for (CartItem item : cart.getItems()) {
            Product product = item.getProduct();
            int availableQty = inventoryRepository.findByProductId(product.getId())
                    .map(Inventory::getAvailableQuantity)
                    .orElse(0);
            boolean active = product.isActive() && product.getStore().isActive();
            boolean stockSufficient = active && availableQty >= item.getQuantity();

            if (!product.isActive()) {
                issues.add("'" + product.getName() + "' is no longer available");
            } else if (availableQty < item.getQuantity()) {
                issues.add("'" + product.getName() + "' only has " + availableQty + " units available");
            }

            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
            subtotal = subtotal.add(lineTotal);
            totalItems += item.getQuantity();

            itemResponses.add(new CartItemResponse(
                    item.getId(),
                    product.getId(),
                    product.getSku(),
                    product.getName(),
                    product.getCategory(),
                    product.getPrice(),
                    item.getQuantity(),
                    lineTotal,
                    availableQty,
                    active,
                    stockSufficient
            ));
        }

        if (itemResponses.isEmpty()) {
            issues.add("Cart is empty");
        }

        BigDecimal deliveryFee = calculateDeliveryFee(subtotal);
        BigDecimal total = subtotal.add(deliveryFee);

        return new CartResponse(
                cart.getId(),
                cart.getStore() != null ? cart.getStore().getId() : null,
                cart.getStore() != null ? cart.getStore().getName() : null,
                cart.getStore() != null ? cart.getStore().getZone() : null,
                itemResponses,
                totalItems,
                subtotal,
                deliveryFee,
                total,
                issues.isEmpty(),
                issues
        );
    }
}
