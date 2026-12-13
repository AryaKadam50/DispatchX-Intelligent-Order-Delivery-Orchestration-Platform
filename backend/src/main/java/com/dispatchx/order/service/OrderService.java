package com.dispatchx.order.service;

import com.dispatchx.common.dto.PagedResponse;
import com.dispatchx.common.exception.ResourceNotFoundException;
import com.dispatchx.common.exception.UnauthorizedAccessException;
import com.dispatchx.customer.entity.Customer;
import com.dispatchx.customer.repository.CustomerRepository;
import com.dispatchx.idempotency.service.IdempotencyService;
import com.dispatchx.idempotency.service.IdempotencyService.IdempotentExecutionResult;
import com.dispatchx.inventory.service.InventoryService;
import com.dispatchx.inventory.service.InventoryService.StockItem;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.dto.OrderStatusResponse;
import com.dispatchx.order.dto.UpdateOrderStatusRequest;
import com.dispatchx.order.entity.Order;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.order.service.OrderPersistenceService.ReservedOrderContext;
import com.dispatchx.outbox.service.OutboxService;
import com.dispatchx.payment.entity.Payment;
import com.dispatchx.payment.entity.PaymentStatus;
import com.dispatchx.payment.repository.PaymentRepository;
import com.dispatchx.payment.service.SimulatedPaymentGateway;
import com.dispatchx.payment.service.SimulatedPaymentGateway.GatewayResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class OrderService {

    private static final String CHECKOUT_ENDPOINT = "/api/v1/orders/checkout";

    private final OrderPersistenceService persistenceService;
    private final SimulatedPaymentGateway paymentGateway;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final CustomerRepository customerRepository;
    private final InventoryService inventoryService;
    private final IdempotencyService idempotencyService;
    private final OutboxService outboxService;
    private final ConcurrentHashMap<Long, ReentrantLock> customerCheckoutLocks = new ConcurrentHashMap<>();

    public OrderService(
            OrderPersistenceService persistenceService,
            SimulatedPaymentGateway paymentGateway,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            CustomerRepository customerRepository,
            InventoryService inventoryService,
            IdempotencyService idempotencyService,
            OutboxService outboxService
    ) {
        this.persistenceService = persistenceService;
        this.paymentGateway = paymentGateway;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.customerRepository = customerRepository;
        this.inventoryService = inventoryService;
        this.idempotencyService = idempotencyService;
        this.outboxService = outboxService;
    }

    public OrderResponse checkout(Long userId, CheckoutRequest request) {
        return checkout(userId, request, null).result();
    }

    public IdempotentExecutionResult<OrderResponse> checkout(
            Long userId,
            CheckoutRequest request,
            String idempotencyKey
    ) {
        Customer customer = customerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer profile not found"));

        return idempotencyService.execute(
                customer.getId(),
                CHECKOUT_ENDPOINT,
                idempotencyKey,
                request,
                OrderResponse.class,
                OrderResponse::id,
                () -> executeSerializedCustomerCheckout(userId, request)
        );
    }

    private OrderResponse executeSerializedCustomerCheckout(Long userId, CheckoutRequest request) {
        ReentrantLock lock = customerCheckoutLocks.computeIfAbsent(userId, k -> new ReentrantLock());
        lock.lock();
        try {
            ReservedOrderContext ctx = persistenceService.createOrderAndReserveInventory(userId, request);

            GatewayResult gatewayResult = paymentGateway.process(
                    ctx.paymentReference(),
                    ctx.totalAmount(),
                    ctx.paymentMethod(),
                    request.simulatePaymentOutcome(),
                    request.paymentToken()
            );

            if (gatewayResult.succeeded()) {
                return persistenceService.confirmPaymentAndClearCart(ctx.orderId(), ctx.paymentId());
            }
            return persistenceService.failPaymentAndRestoreInventory(
                    ctx.orderId(), ctx.paymentId(), gatewayResult.failureReason());
        } finally {
            lock.unlock();
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<OrderResponse> getCustomerOrders(Long userId, int page, int size) {
        Customer customer = customerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer profile not found"));
        Pageable pageable = PageRequest.of(page, Math.min(size, 50));
        Page<Order> orders = orderRepository.findByCustomerIdOrderByCreatedAtDesc(customer.getId(), pageable);
        return PagedResponse.from(orders.map(order -> OrderResponse.from(
                order, paymentRepository.findByOrderId(order.getId()).orElse(null), false)));
    }

    @Transactional(readOnly = true)
    public OrderResponse getCustomerOrder(Long userId, Long orderId) {
        Order order = loadAuthorizedCustomerOrder(userId, orderId);
        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);
        return OrderResponse.from(order, payment, true);
    }

    @Transactional(readOnly = true)
    public OrderStatusResponse getCustomerOrderStatus(Long userId, Long orderId) {
        Order order = loadAuthorizedCustomerOrder(userId, orderId);
        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);
        return OrderStatusResponse.from(order, payment);
    }

    @Transactional
    public OrderResponse cancelCustomerOrder(Long userId, Long orderId, String reason) {
        Order order = loadAuthorizedCustomerOrder(userId, orderId);
        return cancelOrderInternal(order, reason != null && !reason.isBlank() ? reason.trim() : "Cancelled by customer");
    }

    @Transactional(readOnly = true)
    public PagedResponse<OrderResponse> getAllOrdersForAdmin(OrderStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 50));
        Page<Order> orders = status == null
                ? orderRepository.findAllByOrderByCreatedAtDesc(pageable)
                : orderRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
        return PagedResponse.from(orders.map(order -> OrderResponse.from(
                order, paymentRepository.findByOrderId(order.getId()).orElse(null), false)));
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderForAdmin(Long orderId) {
        Order order = orderRepository.findDetailedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);
        return OrderResponse.from(order, payment, true);
    }

    @Transactional
    public OrderResponse updateOrderStatusAsAdmin(Long orderId, UpdateOrderStatusRequest request) {
        Order order = orderRepository.findDetailedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        if (request.targetStatus() == OrderStatus.CANCELLED) {
            return cancelOrderInternal(order,
                    request.reason() != null && !request.reason().isBlank()
                            ? request.reason().trim()
                            : "Cancelled by operations admin");
        }

        order.transitionTo(request.targetStatus());
        if (request.reason() != null && !request.reason().isBlank()) {
            order.setFailureReason(request.reason().trim());
        }
        order = orderRepository.save(order);
        recordLifecycleOutboxEvent(order);

        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);
        return OrderResponse.from(order, payment, true);
    }

    private OrderResponse cancelOrderInternal(Order order, String reason) {
        OrderStatus previousStatus = order.getStatus();
        order.transitionTo(OrderStatus.CANCELLED);
        order.setFailureReason(reason);
        order = orderRepository.save(order);

        List<StockItem> stockItems = order.getItems().stream()
                .map(oi -> new StockItem(oi.getProduct().getId(), oi.getQuantity()))
                .toList();

        if (previousStatus == OrderStatus.INVENTORY_RESERVED) {
            inventoryService.releaseReservedStock(stockItems);
        } else if (previousStatus == OrderStatus.PAYMENT_CONFIRMED
                || previousStatus == OrderStatus.PREPARING
                || previousStatus == OrderStatus.READY_FOR_PICKUP) {
            inventoryService.restoreConfirmedStock(stockItems);
        }

        Payment payment = paymentRepository.findByOrderId(order.getId()).orElse(null);
        if (payment != null && payment.getStatus() == PaymentStatus.SUCCEEDED) {
            payment.setStatus(PaymentStatus.REFUNDED);
            paymentRepository.save(payment);
        }

        outboxService.recordEvent("Order", String.valueOf(order.getId()), "OrderCancelled", Map.of(
                "orderId", order.getId(),
                "orderNumber", order.getOrderNumber(),
                "reason", reason
        ));

        return OrderResponse.from(order, payment, true);
    }

    private void recordLifecycleOutboxEvent(Order order) {
        String eventType = switch (order.getStatus()) {
            case PREPARING -> "OrderPreparing";
            case READY_FOR_PICKUP -> "OrderReady";
            case OUT_FOR_DELIVERY -> "DeliveryStarted";
            case DELIVERED -> "OrderDelivered";
            default -> null;
        };
        if (eventType != null) {
            outboxService.recordEvent("Order", String.valueOf(order.getId()), eventType, Map.of(
                    "orderId", order.getId(),
                    "orderNumber", order.getOrderNumber(),
                    "status", order.getStatus().name()
            ));
        }
    }

    private Order loadAuthorizedCustomerOrder(Long userId, Long orderId) {
        Order order = orderRepository.findDetailedById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        if (!order.getCustomer().getUser().getId().equals(userId)) {
            throw new UnauthorizedAccessException("You do not have permission to access this order");
        }
        return order;
    }
}
