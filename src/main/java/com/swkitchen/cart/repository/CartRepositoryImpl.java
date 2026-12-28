package com.swkitchen.cart.repository;

import static com.swkitchen.cart.domain.QCart.cart;
import static com.swkitchen.cart.domain.QCartItem.cartItem;

import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CartRepositoryImpl implements CartRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public long deleteGuestCartsUsedBefore(LocalDateTime cutoff) {
        BooleanExpression expiredGuest = cart.account.isNull().and(cart.lastUsedAt.lt(cutoff));
        // 줄이 장바구니를 가리키므로 줄을 먼저 지운다
        queryFactory
            .delete(cartItem)
            .where(cartItem.cart.id.in(JPAExpressions.select(cart.id).from(cart).where(expiredGuest)))
            .execute();
        return queryFactory.delete(cart).where(expiredGuest).execute();
    }
}
