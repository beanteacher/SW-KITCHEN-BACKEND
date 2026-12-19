package com.swkitchen.cart.repository;

import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.domain.CartItemId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItem, CartItemId> {
}
