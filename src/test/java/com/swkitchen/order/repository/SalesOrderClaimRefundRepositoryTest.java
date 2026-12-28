package com.swkitchen.order.repository;

import static com.swkitchen.order.repository.OrderFixture.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.Bank;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.RefundMethod;
import com.swkitchen.order.domain.RefundSource;
import com.swkitchen.order.domain.RefundStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.product.repository.ProductOptionRepository;
import com.swkitchen.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@RepositoryTest
class SalesOrderClaimRefundRepositoryTest {

    @Autowired
    SalesOrderRepository orderRepository;

    @Autowired
    SalesOrderItemRepository itemRepository;

    @Autowired
    SalesOrderClaimRepository claimRepository;

    @Autowired
    SalesOrderClaimItemRepository claimItemRepository;

    @Autowired
    SalesOrderRefundRepository refundRepository;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    OrderFixture fx;
    SalesOrder order;
    SalesOrderItem sinks;

    @BeforeEach
    void setUp() {
        fx = OrderFixture.create(accountRepository, categoryRepository, productRepository, optionRepository);
        order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 1_500_000));
        sinks = itemRepository.saveAndFlush(SalesOrderItem.catalog(order, 1, fx.newSink(), 2));
        order.pay("20261210-0001", NOW);
        order.ready(DeliveryMethod.DIRECT);
        order.deliver(NOW.plusDays(1));
        orderRepository.saveAndFlush(order);
    }

    @Test
    @DisplayName("반품 신청과 품목을 저장하고 읽는다. 환불 계좌 번호는 DB 에 암호문으로 있다")
    void saveClaim() {
        SalesOrderClaim claim = claimRepository.saveAndFlush(returnClaim(account()));
        claimItemRepository.saveAndFlush(SalesOrderClaimItem.create(claim, sinks, 1));
        em.clear();

        SalesOrderClaim saved = orderRepository.findById(order.getId()).orElseThrow().getClaims().get(0);
        String stored = jdbc.queryForObject("SELECT refund_account_no_enc FROM sales_order_claim WHERE id = ?", String.class, claim.getId());

        assertThat(saved.getStatus()).isEqualTo(ClaimStatus.REQUESTED);
        assertThat(saved.getItems()).singleElement().satisfies(item -> assertThat(item.amount()).isEqualTo(750_000));
        assertThat(saved.getRefundAccount().getAccountNo()).isEqualTo("11012345678");
        assertThat(stored).isNotEqualTo("11012345678");
        assertThat(claimRepository.countByStatus(ClaimStatus.REQUESTED)).isEqualTo(1);
    }

    @Test
    @DisplayName("승인하거나 거절하면 신청의 환불 계좌는 지워진다. 처리한 신청에 계좌가 남으면 DB 가 막는다")
    void processedClaimHasNoAccount() {
        SalesOrderClaim claim = claimRepository.saveAndFlush(returnClaim(account()));

        claim.approve(fx.staff(), NOW.plusDays(2));
        claimRepository.saveAndFlush(claim);
        em.clear();

        assertThat(claimRepository.findById(claim.getId()).orElseThrow().getRefundAccount()).isNull();

        SalesOrderClaim other = claimRepository.saveAndFlush(returnClaim(account()));
        assertThatThrownBy(() -> jdbc.update("UPDATE sales_order_claim SET status = 'APPROVED', processed_at = NOW() WHERE id = ?", other.getId()))
            .hasMessageContaining("ck_sales_order_claim_refund");
    }

    @Test
    @DisplayName("거절에는 사유가 있어야 하고, 처리한 신청에는 처리 시각이 있어야 한다")
    void rejectNeedsReason() {
        SalesOrderClaim claim = claimRepository.saveAndFlush(returnClaim(null));

        assertThatThrownBy(() -> jdbc.update("UPDATE sales_order_claim SET status = 'REJECTED', processed_at = NOW() WHERE id = ?", claim.getId()))
            .hasMessageContaining("ck_sales_order_claim_reject");
        assertThatThrownBy(() -> jdbc.update("UPDATE sales_order_claim SET status = 'APPROVED' WHERE id = ?", claim.getId()))
            .hasMessageContaining("ck_sales_order_claim_processed");

        claim.reject(fx.staff(), "사용 흔적이 있어 반품할 수 없습니다.", NOW.plusDays(2));
        claimRepository.saveAndFlush(claim);
        em.clear();

        assertThat(claimRepository.findById(claim.getId()).orElseThrow().getRejectReason()).startsWith("사용 흔적");
    }

    @Test
    @DisplayName("신청 수량은 1 이상이다")
    void claimItemQuantity() {
        SalesOrderClaim claim = claimRepository.saveAndFlush(returnClaim(null));

        assertThatThrownBy(() -> claimItemRepository.saveAndFlush(SalesOrderClaimItem.create(claim, sinks, 0)))
            .hasMessageContaining("ck_sales_order_claim_item_qty");
    }

    @Test
    @DisplayName("카드 환불은 포트원 취소 번호와 함께 바로 환불 완료로 남는다")
    void cardRefund() {
        refundRepository.saveAndFlush(SalesOrderRefund.portOne(order, null, 1_500_000, "cancel-1", NOW));
        em.clear();

        SalesOrderRefund saved = orderRepository.findById(order.getId()).orElseThrow().getRefunds().get(0);
        assertThat(saved.getStatus()).isEqualTo(RefundStatus.DONE);
        assertThat(saved.getCompletedSource()).isEqualTo(RefundSource.PORTONE);
        assertThat(saved.getCompletedBy()).isNull();
        assertThat(refundRepository.countByMethodAndStatus(RefundMethod.TRANSFER, RefundStatus.PENDING)).isZero();
    }

    @Test
    @DisplayName("이체 환불은 계좌를 들고 환불 대기로 시작하고, 직원이 환불 완료하면 계좌가 지워진다. 두 번 완료해도 한 번만 바뀐다")
    void transferRefund() {
        SalesOrderRefund refund = refundRepository.saveAndFlush(SalesOrderRefund.transfer(order, null, 1_500_000, account()));
        assertThat(refundRepository.countByMethodAndStatus(RefundMethod.TRANSFER, RefundStatus.PENDING)).isEqualTo(1);

        List<SalesOrderRefund> locked = refundRepository.findByIdInOrderByIdAsc(List.of(refund.getId()));
        boolean first = locked.get(0).complete(RefundSource.STAFF, fx.staff(), NOW.plusDays(1));
        boolean second = locked.get(0).complete(RefundSource.BANK_SYNC, null, NOW.plusDays(2));
        refundRepository.saveAndFlush(locked.get(0));
        em.clear();

        SalesOrderRefund saved = refundRepository.findById(refund.getId()).orElseThrow();
        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(saved.getStatus()).isEqualTo(RefundStatus.DONE);
        assertThat(saved.getCompletedSource()).isEqualTo(RefundSource.STAFF);
        assertThat(saved.getCompletedBy().getName()).isEqualTo("박담당");
        assertThat(saved.getRefundAccount()).isNull();
    }

    @Test
    @DisplayName("계좌는 이체 환불이 대기일 때만 남는다. 카드 환불은 처리 중(대기)일 수 있지만 포트원 취소 번호가 꼭 있다")
    void refundConstraints() {
        SalesOrderRefund transfer = refundRepository.saveAndFlush(SalesOrderRefund.transfer(order, null, 750_000, account()));
        SalesOrderRefund card = refundRepository.saveAndFlush(SalesOrderRefund.portOnePending(order, null, 750_000, "cancel-1"));

        assertThatThrownBy(() -> jdbc.update(
            "UPDATE sales_order_refund SET status = 'DONE', completed_source = 'STAFF', completed_at = NOW() WHERE id = ?",
            transfer.getId()))
            .hasMessageContaining("ck_sales_order_refund_account");
        assertThatThrownBy(() -> jdbc.update("UPDATE sales_order_refund SET portone_cancellation_id = NULL WHERE id = ?", card.getId()))
            .hasMessageContaining("ck_sales_order_refund_card");
    }

    @Test
    @DisplayName("같은 포트원 취소 번호로 두 번 남길 수 없다")
    void uniqueCancellation() {
        refundRepository.saveAndFlush(SalesOrderRefund.portOne(order, null, 750_000, "cancel-1", NOW));

        assertThatThrownBy(() -> refundRepository.saveAndFlush(SalesOrderRefund.portOne(order, null, 750_000, "cancel-1", NOW)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("반품 승인으로 생긴 환불은 그 신청과 이어진다")
    void refundFromClaim() {
        SalesOrderClaim claim = claimRepository.saveAndFlush(returnClaim(account()));
        RefundAccount moved = claim.getRefundAccount();
        claim.approve(fx.staff(), NOW.plusDays(2));
        claimRepository.saveAndFlush(claim);
        refundRepository.saveAndFlush(SalesOrderRefund.transfer(order, claim, 750_000, moved));
        em.clear();

        SalesOrderRefund saved = orderRepository.findById(order.getId()).orElseThrow().getRefunds().get(0);
        assertThat(saved.getClaim().getId()).isEqualTo(claim.getId());
        assertThat(saved.getRefundAccount().getHolder()).isEqualTo("김주방");
    }

    private SalesOrderClaim returnClaim(RefundAccount account) {
        return SalesOrderClaim.create(order, ClaimType.RETURN, ClaimReason.CHANGE_OF_MIND, "주방 자리가 좁아 들어가지 않습니다.", account, NOW.plusDays(2));
    }

    private static RefundAccount account() {
        return RefundAccount.of(Bank.SHINHAN, "11012345678", "김주방");
    }
}
