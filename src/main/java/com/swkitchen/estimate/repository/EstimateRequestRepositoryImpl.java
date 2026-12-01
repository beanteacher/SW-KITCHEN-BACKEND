package com.swkitchen.estimate.repository;

import static com.swkitchen.estimate.domain.QEstimate.estimate;
import static com.swkitchen.estimate.domain.QEstimateItem.estimateItem;
import static com.swkitchen.estimate.domain.QEstimateRequest.estimateRequest;

import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.swkitchen.common.repository.LikePattern;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.QAccount;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.dto.EstimateDto;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@RequiredArgsConstructor
public class EstimateRequestRepositoryImpl implements EstimateRequestRepositoryCustom {

    private final JPAQueryFactory queryFactory;
    private final EntityManager em;

    // 견적 수정일은 견적서에 있어 견적서가 없는 요청도 나오게 바깥 조인한다
    @Override
    public Page<EstimateDto.RequestWithRevisedAt> findCustomerPage(Long customerId, Pageable pageable) {
        List<EstimateDto.RequestWithRevisedAt> rows = queryFactory
            .select(Projections.constructor(EstimateDto.RequestWithRevisedAt.class, estimateRequest, estimate.revisedAt))
            .from(estimateRequest)
            .leftJoin(estimate).on(estimate.estimateRequest.eq(estimateRequest))
            .where(estimateRequest.customer.id.eq(customerId))
            .orderBy(estimateRequest.createdAt.desc(), estimateRequest.id.desc())
            .offset(pageable.getOffset())
            .limit(pageable.getPageSize())
            .fetch();
        Long total = queryFactory
            .select(estimateRequest.count())
            .from(estimateRequest)
            .where(estimateRequest.customer.id.eq(customerId))
            .fetchOne();

        return new PageImpl<>(rows, pageable, total);
    }

    // 첨부만 바뀌어도 요청서가 바뀐 것이라 번호를 바로 올린다. 요청서 칸이 그대로면 JPA 가 올리지 않고, 저장이 끝날 때 올리면 응답에 옛 번호가 나간다
    @Override
    public void increaseVersion(EstimateRequest request) {
        em.lock(request, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
    }

    private static final QAccount CUSTOMER = new QAccount("customer");
    private static final QAccount STAFF = new QAccount("staff");

    @Override
    public Page<EstimateDto.AdminRow> searchAdmin(EstimateDto.AdminSearchRequest request, Long staffId, Pageable pageable) {
        BooleanExpression[] conditions = {
            estimateRequest.status.eq(request.status()),
            assignedTo(request.status(), staffId),
            customerOrStoreNameMatches(request.keyword()),
            regionEq(request.regionSido(), request.regionSigungu())
        };
        return adminPage(conditions, request.orderBy(), pageable);
    }

    @Override
    public Page<EstimateDto.AdminRow> searchAll(EstimateDto.AllSearchRequest request, Pageable pageable) {
        BooleanExpression[] conditions = {
            request.status() == null || request.status().isEmpty() ? null : estimateRequest.status.in(request.status()),
            request.staffId() == null ? null : estimateRequest.staff.id.eq(request.staffId()),
            request.from() == null ? null : estimateRequest.createdAt.goe(request.from().atStartOfDay()),
            request.to() == null ? null : estimateRequest.createdAt.lt(request.to().plusDays(1).atStartOfDay()),
            customerOrStoreNameMatches(request.keyword()),
            regionEq(request.regionSido(), request.regionSigungu())
        };
        return adminPage(conditions, request.orderBy(), pageable);
    }

    private Page<EstimateDto.AdminRow> adminPage(BooleanExpression[] conditions, EstimateDto.AdminOrderBy orderBy, Pageable pageable) {
        List<EstimateDto.AdminRow> rows = queryFactory
            .select(Projections.constructor(
                EstimateDto.AdminRow.class,
                estimateRequest,
                CUSTOMER.name,
                STAFF.name,
                estimate.quotedAt,
                estimate.revisedAt,
                estimate.totalAmount))
            .from(estimateRequest)
            .join(estimateRequest.customer, CUSTOMER)
            .leftJoin(estimateRequest.staff, STAFF)
            .leftJoin(estimate).on(estimate.estimateRequest.eq(estimateRequest))
            .where(conditions)
            .orderBy(orderOf(orderBy))
            .offset(pageable.getOffset())
            .limit(pageable.getPageSize())
            .fetch();
        Long total = queryFactory
            .select(estimateRequest.count())
            .from(estimateRequest)
            .join(estimateRequest.customer, CUSTOMER)
            .where(conditions)
            .fetchOne();

        return new PageImpl<>(rows, pageable, total);
    }

    // 견적 요청은 아직 아무도 맡지 않아 모든 직원에게 보인다
    private static BooleanExpression assignedTo(EstimateStatus status, Long staffId) {
        if (staffId == null || status == EstimateStatus.REQUESTED) {
            return null;
        }
        return estimateRequest.staff.id.eq(staffId);
    }

    private static BooleanExpression customerOrStoreNameMatches(String keyword) {
        if (keyword == null) {
            return null;
        }
        String pattern = LikePattern.contains(keyword);
        return CUSTOMER.name.like(pattern, LikePattern.ESCAPE)
            .or(estimateRequest.sheet.storeName.like(pattern, LikePattern.ESCAPE));
    }

    private static BooleanExpression regionEq(String sido, String sigungu) {
        BooleanExpression sidoEq = sido == null ? null : estimateRequest.sheet.regionSido.eq(sido);
        BooleanExpression sigunguEq = sigungu == null ? null : estimateRequest.sheet.regionSigungu.eq(sigungu);
        if (sidoEq == null) {
            return sigunguEq;
        }
        return sigunguEq == null ? sidoEq : sidoEq.and(sigunguEq);
    }

    // 같은 값이면 먼저 요청한 순. 오픈 예정일·견적일이 없는 요청(견적 전에 취소 등)은 맨 뒤에 둔다
    private static OrderSpecifier<?>[] orderOf(EstimateDto.AdminOrderBy orderBy) {
        OrderSpecifier<?> oldest = estimateRequest.createdAt.asc();
        return switch (orderBy) {
            case CREATED_ASC -> new OrderSpecifier<?>[] {oldest, estimateRequest.id.asc()};
            case CREATED_DESC -> new OrderSpecifier<?>[] {estimateRequest.createdAt.desc(), estimateRequest.id.desc()};
            case OPEN_DATE_ASC -> new OrderSpecifier<?>[] {estimateRequest.sheet.openDate.asc().nullsLast(), oldest, estimateRequest.id.asc()};
            case QUOTED_DESC -> new OrderSpecifier<?>[] {estimate.quotedAt.desc().nullsLast(), oldest, estimateRequest.id.asc()};
            case QUOTED_ASC -> new OrderSpecifier<?>[] {estimate.quotedAt.asc().nullsLast(), oldest, estimateRequest.id.asc()};
        };
    }

    // 두 직원이 동시에 눌러도 DB 가 한 줄씩 바꿔 먼저 누른 한 사람만 1 행을 얻는다.
    // 고객이 요청서를 고치는 중이면 그 잠금이 풀릴 때까지 기다린다. 읽어 둔 견적은 옛 값이 되므로 비운다
    @Override
    public long assign(Long id, Long staffId, LocalDateTime assignedAt) {
        em.flush();
        long updated = queryFactory
            .update(estimateRequest)
            .set(estimateRequest.staff, em.getReference(Account.class, staffId))
            .set(estimateRequest.status, EstimateStatus.ASSIGNED)
            .set(estimateRequest.assignedAt, assignedAt)
            .set(estimateRequest.version, estimateRequest.version.add(1))
            .set(estimateRequest.updatedAt, assignedAt)
            .where(estimateRequest.id.eq(id), estimateRequest.status.eq(EstimateStatus.REQUESTED))
            .execute();
        em.clear();
        return updated;
    }

    @Override
    public List<EstimateDto.ReservationRow> findReservations(Long optionId) {
        return queryFactory
            .select(Projections.constructor(
                EstimateDto.ReservationRow.class,
                estimateRequest.id,
                STAFF.id,
                STAFF.name,
                estimateItem.quantity.sumAggregate(),
                estimateRequest.sheet.storeName,
                estimateRequest.sheet.regionSido,
                estimateRequest.sheet.regionSigungu,
                estimateRequest.createdAt))
            .from(estimateItem)
            .join(estimateItem.estimate, estimate)
            .join(estimate.estimateRequest, estimateRequest)
            .join(estimateRequest.staff, STAFF)
            .where(estimateItem.productOption.id.eq(optionId), estimateRequest.status.eq(EstimateStatus.QUOTED))
            .groupBy(
                estimateRequest.id,
                STAFF.id,
                STAFF.name,
                estimateRequest.sheet.storeName,
                estimateRequest.sheet.regionSido,
                estimateRequest.sheet.regionSigungu,
                estimateRequest.createdAt)
            .orderBy(estimateRequest.createdAt.asc(), estimateRequest.id.asc())
            .fetch();
    }
}
