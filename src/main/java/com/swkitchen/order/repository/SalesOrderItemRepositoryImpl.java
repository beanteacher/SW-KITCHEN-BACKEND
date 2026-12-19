package com.swkitchen.order.repository;

import static com.swkitchen.order.domain.QSalesOrder.salesOrder;
import static com.swkitchen.order.domain.QSalesOrderItem.salesOrderItem;

import com.querydsl.jpa.impl.JPAQueryFactory;
import com.swkitchen.order.domain.OrderStatus;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class SalesOrderItemRepositoryImpl implements SalesOrderItemRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public int sumPendingCartQty(Long productOptionId) {
        Integer sum = queryFactory
            .select(salesOrderItem.quantity.sumAggregate())
            .from(salesOrderItem)
            .join(salesOrderItem.order, salesOrder)
            .where(
                salesOrderItem.productOption.id.eq(productOptionId),
                salesOrder.estimateRequest.isNull(),
                salesOrder.status.in(OrderStatus.AWAITING_PAYMENT))
            .fetchOne();
        return sum == null ? 0 : sum;
    }
}
