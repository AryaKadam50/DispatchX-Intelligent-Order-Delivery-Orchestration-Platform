package com.dispatchx.cart.repository;

import com.dispatchx.cart.entity.Cart;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CartRepository extends JpaRepository<Cart, Long> {

    @EntityGraph(attributePaths = {"store", "items", "items.product", "items.product.store"})
    Optional<Cart> findByCustomerId(Long customerId);
}
