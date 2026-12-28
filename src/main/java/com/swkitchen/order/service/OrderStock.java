package com.swkitchen.order.service;

import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.repository.ProductOptionRepository;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 주문의 재고품·중고품 수량. 옵션 행은 늘 id 순서로 잠가 다른 주문·견적과 교착하지 않는다.
 * 신제품·주문제작은 재고를 세지 않아 건드리지 않는다
 */
@Component
@RequiredArgsConstructor
public class OrderStock {

    private final ProductOptionRepository optionRepository;

    /** 결제가 끝났다. 잡아 둔 수량을 판매로 넘긴다 (재고와 잡아 둔 수량이 함께 준다) */
    public void sell(SalesOrder order) {
        Map<Long, ProductOption> options = lock(order);
        stocked(order).forEach(item -> options.get(item.getProductOption().getId()).sell(item.getQuantity()));
    }

    /**
     * 결제하지 않고 끝난 주문이 잡아 둔 수량을 되돌린다. 견적 주문은 견적이 잡아 둔 수량이라 되돌리지 않는다
     * (견적은 견적 완료로 남아 다시 결제할 수 있다)
     */
    public void release(SalesOrder order) {
        if (order.isEstimateOrder()) {
            return;
        }
        Map<Long, ProductOption> options = lock(order);
        stocked(order).forEach(item -> options.get(item.getProductOption().getId()).changeReservedQty(-item.getQuantity()));
    }

    /** 결제가 끝난 뒤 취소했다. 판매로 넘긴 수량을 재고로 되돌린다 (견적 주문도 판매로 넘겼으므로 같다) */
    public void restock(SalesOrder order) {
        Map<Long, ProductOption> options = lock(order);
        stocked(order).forEach(item -> options.get(item.getProductOption().getId()).restock(item.getQuantity()));
    }

    /** 반품 승인: 돌아온 재고품·중고품을 재고로 되돌린다 */
    public void restockReturned(SalesOrderClaim claim) {
        Map<Long, ProductOption> options = lock(stocked(claim).map(SalesOrderClaimItem::getOrderItem));
        stocked(claim).forEach(item -> options.get(item.getOrderItem().getProductOption().getId()).restock(item.getQuantity()));
    }

    /**
     * 교환 승인: 보낼 재고품·중고품의 보이는 수량이 교환 수량 이상인지 옵션을 잠그고 본다.
     * 돌아온 수량을 더하고 보낼 수량을 빼면 같은 옵션이라 재고는 그대로다
     */
    public boolean canExchange(SalesOrderClaim claim) {
        Map<Long, ProductOption> options = lock(stocked(claim).map(SalesOrderClaimItem::getOrderItem));
        return stocked(claim).allMatch(item -> {
            Integer available = options.get(item.getOrderItem().getProductOption().getId()).visibleQty();
            return available == null || available >= item.getQuantity();
        });
    }

    private Map<Long, ProductOption> lock(SalesOrder order) {
        return lock(stocked(order));
    }

    private Map<Long, ProductOption> lock(Stream<SalesOrderItem> items) {
        Set<Long> ids = items.map(item -> item.getProductOption().getId()).collect(Collectors.toCollection(TreeSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return optionRepository.findWithLockByIdInOrderById(ids).stream()
            .collect(Collectors.toMap(ProductOption::getId, Function.identity()));
    }

    private static Stream<SalesOrderClaimItem> stocked(SalesOrderClaim claim) {
        return claim.getItems().stream().filter(item -> item.getOrderItem().getItemType().isStocked());
    }

    private static Stream<SalesOrderItem> stocked(SalesOrder order) {
        return order.getItems().stream().filter(item -> item.getItemType().isStocked());
    }
}
