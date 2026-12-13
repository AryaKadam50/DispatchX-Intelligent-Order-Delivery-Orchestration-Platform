package com.dispatchx.concurrency;

import com.dispatchx.cart.dto.AddToCartRequest;
import com.dispatchx.cart.service.CartService;
import com.dispatchx.common.exception.BusinessRuleException;
import com.dispatchx.customer.entity.Customer;
import com.dispatchx.customer.repository.CustomerRepository;
import com.dispatchx.inventory.dto.InventoryUpdateRequest;
import com.dispatchx.inventory.entity.Inventory;
import com.dispatchx.inventory.repository.InventoryRepository;
import com.dispatchx.inventory.service.InventoryService;
import com.dispatchx.order.dto.CheckoutRequest;
import com.dispatchx.order.dto.OrderResponse;
import com.dispatchx.order.entity.OrderStatus;
import com.dispatchx.order.repository.OrderRepository;
import com.dispatchx.payment.entity.PaymentMethod;
import com.dispatchx.payment.service.SimulatedPaymentGateway.SimulatedOutcome;
import com.dispatchx.order.service.OrderService;
import com.dispatchx.user.entity.Role;
import com.dispatchx.user.entity.User;
import com.dispatchx.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class InventoryConcurrencyStressTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void fiftySimultaneousCustomersCompetingForTenUnitsNeverOversells() throws Exception {
        final int customerCount = 50;
        final int limitedStock = 10;
        final long productId = 3L; // Bandra store product

        inventoryService.updateInventory(productId, new InventoryUpdateRequest(limitedStock, 2));

        List<Long> userIds = new ArrayList<>();
        for (int i = 0; i < customerCount; i++) {
            User user = userRepository.save(new User(
                    "stress" + i + "@dispatchx.io",
                    passwordEncoder.encode("Pass@123"),
                    "Stress Buyer " + i,
                    "+919800010" + String.format("%03d", i),
                    Role.CUSTOMER
            ));
            customerRepository.save(new Customer(user, "Bandra West", "Bandra", 19.06, 72.83));
            cartService.addItem(user.getId(), new AddToCartRequest(productId, 1));
            userIds.add(user.getId());
        }

        ExecutorService pool = Executors.newFixedThreadPool(25);
        CountDownLatch ready = new CountDownLatch(customerCount);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger businessFailures = new AtomicInteger(0);
        List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

        for (Long userId : userIds) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    OrderResponse res = orderService.checkout(userId, new CheckoutRequest(
                            null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));
                    if (res.status() == OrderStatus.PAYMENT_CONFIRMED) {
                        succeeded.incrementAndGet();
                    }
                } catch (BusinessRuleException ex) {
                    businessFailures.incrementAndGet();
                } catch (Throwable t) {
                    unexpectedErrors.add(t);
                }
            });
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpectedErrors).isEmpty();
        assertThat(succeeded.get()).isEqualTo(limitedStock);
        assertThat(businessFailures.get()).isEqualTo(customerCount - limitedStock);

        Inventory finalInv = inventoryRepository.findByProductId(productId).orElseThrow();
        assertThat(finalInv.getAvailableQuantity()).isZero();
        assertThat(finalInv.getReservedQuantity()).isZero();
    }

    @Test
    void overlappingMultiProductCartsHaveZeroDeadlocksAndConserveStock() throws Exception {
        inventoryService.updateInventory(1L, new InventoryUpdateRequest(12, 2));
        inventoryService.updateInventory(2L, new InventoryUpdateRequest(12, 2));

        int totalBuyers = 20;
        List<Long> userIds = new ArrayList<>();
        for (int i = 0; i < totalBuyers; i++) {
            User user = userRepository.save(new User(
                    "overlap" + i + "@dispatchx.io",
                    passwordEncoder.encode("Pass@123"),
                    "Overlap Buyer " + i,
                    "+919800020" + String.format("%03d", i),
                    Role.CUSTOMER
            ));
            customerRepository.save(new Customer(user, "Bandra", "Bandra", 19.06, 72.83));
            // Half add (1 -> 2), half add (2 -> 1)
            if (i % 2 == 0) {
                cartService.addItem(user.getId(), new AddToCartRequest(1L, 1));
                cartService.addItem(user.getId(), new AddToCartRequest(2L, 1));
            } else {
                cartService.addItem(user.getId(), new AddToCartRequest(2L, 1));
                cartService.addItem(user.getId(), new AddToCartRequest(1L, 1));
            }
            userIds.add(user.getId());
        }

        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();

        for (Long userId : userIds) {
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    orderService.checkout(userId, new CheckoutRequest(
                            null, null, null, null, PaymentMethod.CARD, SimulatedOutcome.FORCE_SUCCESS, null));
                    succeeded.incrementAndGet();
                } catch (BusinessRuleException ignored) {
                    // Expected for buyers beyond 12 units
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            });
        }

        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        assertThat(succeeded.get()).isEqualTo(12);
        assertThat(inventoryRepository.findByProductId(1L).orElseThrow().getAvailableQuantity()).isZero();
        assertThat(inventoryRepository.findByProductId(2L).orElseThrow().getAvailableQuantity()).isZero();
    }

    @Test
    void simultaneousCheckoutFromSameCustomerProducesOnlyOneOrder() throws Exception {
        long customerUserId = 2L; // seeded customer@dispatchx.io
        cartService.addItem(customerUserId, new AddToCartRequest(4L, 2));
        int initialStock = inventoryRepository.findByProductId(4L).orElseThrow().getAvailableQuantity();
        long initialOrders = orderRepository.count();

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    orderService.checkout(customerUserId, new CheckoutRequest(
                            null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));
                    succeeded.incrementAndGet();
                } catch (BusinessRuleException ex) {
                    rejected.incrementAndGet();
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            });
        }

        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        assertThat(succeeded.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(threads - 1);
        assertThat(orderRepository.count()).isEqualTo(initialOrders + 1);
        assertThat(inventoryRepository.findByProductId(4L).orElseThrow().getAvailableQuantity())
                .isEqualTo(initialStock - 2);
    }

    @Test
    void concurrentInventoryUpdateAndReservationMaintainsNonNegativeConsistentStock() throws Exception {
        long productId = 1L;
        inventoryService.updateInventory(productId, new InventoryUpdateRequest(15, 3));

        List<Long> buyers = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            User user = userRepository.save(new User(
                    "mix" + i + "@dispatchx.io",
                    passwordEncoder.encode("Pass@123"),
                    "Mix Buyer " + i,
                    "+919800030" + String.format("%03d", i),
                    Role.CUSTOMER
            ));
            customerRepository.save(new Customer(user, "Bandra", "Bandra", 19.06, 72.83));
            cartService.addItem(user.getId(), new AddToCartRequest(productId, 1));
            buyers.add(user.getId());
        }

        ExecutorService pool = Executors.newFixedThreadPool(12);
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();

        for (Long buyerId : buyers) {
            pool.submit(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    orderService.checkout(buyerId, new CheckoutRequest(
                            null, null, null, null, PaymentMethod.UPI, SimulatedOutcome.FORCE_SUCCESS, null));
                } catch (BusinessRuleException ignored) {
                } catch (Throwable t) {
                    unexpected.add(t);
                }
            });
        }

        pool.submit(() -> {
            try {
                start.await(5, TimeUnit.SECONDS);
                inventoryService.updateInventory(productId, new InventoryUpdateRequest(20, 3));
            } catch (Throwable t) {
                unexpected.add(t);
            }
        });

        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        assertThat(unexpected).isEmpty();
        Inventory inv = inventoryRepository.findByProductId(productId).orElseThrow();
        assertThat(inv.getAvailableQuantity()).isGreaterThanOrEqualTo(0);
        assertThat(inv.getReservedQuantity()).isZero();
    }
}
