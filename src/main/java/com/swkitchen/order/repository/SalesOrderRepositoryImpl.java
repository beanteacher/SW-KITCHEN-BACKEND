package com.swkitchen.order.repository;

import static com.swkitchen.order.domain.QSalesOrder.salesOrder;

import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.swkitchen.common.repository.LikePattern;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.dto.OrderDto;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@RequiredArgsConstructor
public class SalesOrderRepositoryImpl implements SalesOrderRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<SalesOrder> searchAdmin(OrderDto.AdminSearchRequest request, Pageable pageable) {
        BooleanExpression[] conditions = {
            salesOrder.status.eq(request.status()),
            keywordMatches(request.keyword()),
            createdFrom(request.from()),
            createdTo(request.to())
        };

        List<SalesOrder> orders = queryFactory
            .selectFrom(salesOrder)
            .where(conditions)
            .orderBy(salesOrder.createdAt.desc(), salesOrder.id.desc())
            .offset(pageable.getOffset())
            .limit(pageable.getPageSize())
            .fetch();
        Long total = queryFactory
            .select(salesOrder.count())
            .from(salesOrder)
            .where(conditions)
            .fetchOne();

        return new PageImpl<>(orders, pageable, total);
    }

    /**
     * 주문 번호는 같을 때, 주문한 사람·받는 사람 이름은 일부만 맞아도 찾는다.
     * 주문 번호 칸은 영문 전용(ascii)이라 한글 검색어와 비교하면 MySQL 이 오류를 내서 영문 검색어일 때만 비교한다
     */
    private static BooleanExpression keywordMatches(String keyword) {
        if (keyword == null) {
            return null;
        }
        String pattern = LikePattern.contains(keyword);
        BooleanExpression nameMatches = salesOrder.ordererName.like(pattern, LikePattern.ESCAPE)
            .or(salesOrder.recipient.name.like(pattern, LikePattern.ESCAPE));
        if (!StandardCharsets.US_ASCII.newEncoder().canEncode(keyword)) {
            return nameMatches;
        }
        return salesOrder.orderNo.eq(keyword).or(nameMatches);
    }

    private static BooleanExpression createdFrom(LocalDate from) {
        return from == null ? null : salesOrder.createdAt.goe(from.atStartOfDay());
    }

    private static BooleanExpression createdTo(LocalDate to) {
        return to == null ? null : salesOrder.createdAt.lt(to.plusDays(1).atStartOfDay());
    }
}
