package com.dispatchx.order.service;

import com.dispatchx.cart.entity.Cart;
import com.dispatchx.cart.entity.CartItem;
import com.dispatchx.cart.repository.CartRepository;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.common.exception.BusinessRuleException;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.observability.DispatchXMetrics;
import com.dispatchx.customer.entity.Customer;
import com.dispatchx.customer.repository.CustomerRepository;
import com.dispatchx.inventory.service.InventoryService;
import com.dispatchx.inventory.service.InventoryService.StockItem;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.entity.Order;
import com.dispatchx.order.entity.OrderItem;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.outbox.service.OutboxService;
import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.entity.PaymentStatus;
import com.dispatchx.payment.repository.PaymentRepository;
import com.dispatchx.store.entity.Store;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(OrderPersistenceService.class);

    public record ReservedOrderContext(
            Long orderId,
            Long paymentId,
            String paymentReference,
            BigDecimal totalAmount,
            PaymentMethod paymentMethod
    ) {
    }

    private final CustomerRepository customerRepository;
    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final InventoryService inventoryService;
    private final CartService cartService;
    private final OutboxService outboxService;
    private final DispatchXMetrics metrics;

    public OrderPersistenceService(
            CustomerRepository customerRepository,
            CartRepository cartRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            InventoryService inventoryService,
            CartService cartService,
            OutboxService outboxService
    ) {
        this(customerRepository, cartRepository, orderRepository, paymentRepository,
                inventoryService, cartService, outboxService, DispatchXMetrics.noop());
    }

    @Autowired
    public OrderPersistenceService(
            CustomerRepository customerRepository,
            CartRepository cartRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            InventoryService inventoryService,
            CartService cartService,
            OutboxService outboxService,
            DispatchXMetrics metrics
    ) {
        this.customerRepository = customerRepository;
        this.cartRepository = cartRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.inventoryService = inventoryService;
        this.cartService = cartService;
        this.outboxService = outboxService;
        this.metrics = metrics;
    }

    @Transactional
    public ReservedOrderContext createOrderAndReserveInventory(Long userId, CheckoutRequest request) {
        Customer customer = customerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer profile not found"));

        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new BusinessRuleException("Cannot checkout with an empty cart"));

        if (cart.getItems().isEmpty() || cart.getStore() == null) {
            throw new BusinessRuleException("Cannot checkout with an empty cart");
        }

        Store store = cart.getStore();
        if (!store.isActive()) {
            throw new BusinessRuleException("Store '" + store.getName() + "' is currently inactive");
        }

        String address = request.deliveryAddress() != null && !request.deliveryAddress().isBlank()
                ? request.deliveryAddress().trim()
                : customer.getDefaultAddress();
        if (address == null || address.isBlank()) {
            throw new BusinessRuleException("Delivery address is required");
        }

        String zone = request.deliveryZone() != null && !request.deliveryZone().isBlank()
                ? request.deliveryZone().trim()
                : (customer.getZone() != null ? customer.getZone() : store.getZone());

        Double lat = request.deliveryLatitude() != null ? request.deliveryLatitude() : customer.getLatitude();
        Double lon = request.deliveryLongitude() != null ? request.deliveryLongitude() : customer.getLongitude();

        List<StockItem> stockItems = cart.getItems().stream()
                .map(ci -> new StockItem(ci.getProduct().getId(), ci.getQuantity()))
                .toList();
        inventoryService.reserveStock(stockItems);

        BigDecimal subtotal = BigDecimal.ZERO;
        for (CartItem ci : cart.getItems()) {
            subtotal = subtotal.add(ci.getProduct().getPrice().multiply(BigDecimal.valueOf(ci.getQuantity())));
        }
        BigDecimal deliveryFee = CartService.calculateDeliveryFee(subtotal);
        BigDecimal total = subtotal.add(deliveryFee);

        String orderNumber = "DX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Order order = new Order(orderNumber, customer, store, subtotal, deliveryFee, total, address, zone, lat, lon);
        for (CartItem ci : cart.getItems()) {
            order.getItems().add(new OrderItem(order, ci.getProduct(), ci.getQuantity()));
        }
        order.transitionTo(OrderStatus.INVENTORY_RESERVED);
        order = orderRepository.save(order);

        String paymentRef = "PAY-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();
        Payment payment = new Payment(order, paymentRef, total, request.paymentMethod());
        payment = paymentRepository.save(payment);

        outboxService.recordEvent("Order", String.valueOf(order.getId()), "OrderCreated", Map.of(
                "orderId", order.getId(),
                "orderNumber", order.getOrderNumber(),
                "customerId", customer.getId(),
                "storeId", store.getId(),
                "totalAmount", total
        ));
        outboxService.recordEvent("Order", String.valueOf(order.getId()), "InventoryReserved", Map.of(
                "orderId", order.getId(),
                "orderNumber", order.getOrderNumber(),
                "itemCount", stockItems.size()
        ));

        metrics.recordOrderCreated(zone);
        log.info("Order {} created with inventory reserved (total={})", order.getOrderNumber(), total);
        return new ReservedOrderContext(order.getId(), payment.getId(), paymentRef, total, request.paymentMethod());
    }

    @Transactional
    public OrderResponse confirmPaymentAndClearCart(Long orderId, Long paymentId) {
        Order order = orderRepository.findDetailedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        payment.setStatus(PaymentStatus.SUCCEEDED);
        paymentRepository.save(payment);

        order.transitionTo(OrderStatus.PAYMENT_CONFIRMED);
        order = orderRepository.save(order);

        List<StockItem> stockItems = order.getItems().stream()
                .map(oi -> new StockItem(oi.getProduct().getId(), oi.getQuantity()))
                .toList();
        inventoryService.confirmReservedStock(stockItems);
        cartService.clearCartByCustomerId(order.getCustomer().getId());

        outboxService.recordEvent("Order", String.valueOf(order.getId()), "PaymentCompleted", Map.of(
                "orderId", order.getId(),
                "orderNumber", order.getOrderNumber(),
                "paymentReference", payment.getPaymentReference(),
                "amount", payment.getAmount()
        ));

        metrics.recordPaymentOutcome(payment.getMethod(), true);
        log.info("Order {} payment succeeded (ref={})", order.getOrderNumber(), payment.getPaymentReference());
        return OrderResponse.from(order, payment, true);
    }

    @Transactional
    public OrderResponse failPaymentAndRestoreInventory(Long orderId, Long paymentId, String failureReason) {
        Order order = orderRepository.findDetailedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));

        payment.setStatus(PaymentStatus.FAILED);
        payment.setFailureReason(failureReason);
        paymentRepository.save(payment);

        order.transitionTo(OrderStatus.PAYMENT_FAILED);
        order.setFailureReason(failureReason);
        order = orderRepository.save(order);

        List<StockItem> stockItems = order.getItems().stream()
                .map(oi -> new StockItem(oi.getProduct().getId(), oi.getQuantity()))
                .toList();
        inventoryService.releaseReservedStock(stockItems);

        outboxService.recordEvent("Order", String.valueOf(order.getId()), "PaymentFailed", Map.of(
                "orderId", order.getId(),
                "orderNumber", order.getOrderNumber(),
                "paymentReference", payment.getPaymentReference(),
                "reason", failureReason
        ));

        metrics.recordPaymentOutcome(payment.getMethod(), false);
        log.warn("Order {} payment failed (reason={}); reserved inventory restored",
                order.getOrderNumber(), failureReason);
        return OrderResponse.from(order, payment, true);
    }
}
