package com.swkitchen.order.service;

import com.swkitchen.order.domain.SalesOrder;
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

    private Map<Long, ProductOption> lock(SalesOrder order) {
        Set<Long> ids = stocked(order).map(item -> item.getProductOption().getId()).collect(Collectors.toCollection(TreeSet::new));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return optionRepository.findWithLockByIdInOrderById(ids).stream()
            .collect(Collectors.toMap(ProductOption::getId, Function.identity()));
    }

    private static Stream<SalesOrderItem> stocked(SalesOrder order) {
        return order.getItems().stream().filter(item -> item.getItemType().isStocked());
    }
}
