package com.swkitchen.support.repository;

import static com.swkitchen.support.domain.QSupportInquiry.supportInquiry;

import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.swkitchen.member.domain.Account;
import com.swkitchen.support.domain.InquiryStatus;
import com.swkitchen.support.domain.SupportInquiry;
import com.swkitchen.support.dto.InquiryDto;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@RequiredArgsConstructor
public class SupportInquiryRepositoryImpl implements SupportInquiryRepositoryCustom {

    private final JPAQueryFactory queryFactory;
    private final EntityManager em;

    @Override
    public Page<SupportInquiry> searchAdmin(InquiryDto.AdminSearchRequest request, Pageable pageable) {
        BooleanExpression[] conditions = {
            request.kind() == null ? null : supportInquiry.kind.eq(request.kind()),
            statusEq(request.status())
        };

        List<SupportInquiry> inquiries = queryFactory
            .selectFrom(supportInquiry)
            .join(supportInquiry.customer).fetchJoin()
            .where(conditions)
            .orderBy(orderOf(request.status()))
            .offset(pageable.getOffset())
            .limit(pageable.getPageSize())
            .fetch();
        Long total = queryFactory
            .select(supportInquiry.count())
            .from(supportInquiry)
            .where(conditions)
            .fetchOne();

        return new PageImpl<>(inquiries, pageable, total);
    }

    // 두 직원이 동시에 답해도 DB 가 한 줄씩 바꿔 먼저 저장한 한 사람만 1 행을 얻는다. 읽어 둔 문의는 옛 값이 되므로 비운다
    @Override
    public long answer(Long id, String answer, Long staffId, LocalDateTime answeredAt) {
        em.flush();
        long updated = queryFactory
            .update(supportInquiry)
            .set(supportInquiry.answer, answer)
            .set(supportInquiry.staff, em.getReference(Account.class, staffId))
            .set(supportInquiry.answeredAt, answeredAt)
            .set(supportInquiry.updatedAt, answeredAt)
            .where(supportInquiry.id.eq(id), supportInquiry.answeredAt.isNull())
            .execute();
        em.clear();
        return updated;
    }

    private static BooleanExpression statusEq(InquiryStatus status) {
        if (status == null) {
            return null;
        }
        return status == InquiryStatus.WAITING ? supportInquiry.answeredAt.isNull() : supportInquiry.answeredAt.isNotNull();
    }

    // 답변 대기만 볼 때는 오래 기다린 글이 먼저다
    private static OrderSpecifier<?>[] orderOf(InquiryStatus status) {
        if (status == InquiryStatus.WAITING) {
            return new OrderSpecifier<?>[] {supportInquiry.createdAt.asc(), supportInquiry.id.asc()};
        }
        return new OrderSpecifier<?>[] {supportInquiry.createdAt.desc(), supportInquiry.id.desc()};
    }
}
