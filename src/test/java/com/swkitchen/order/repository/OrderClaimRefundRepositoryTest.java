package com.swkitchen.order.repository;

import static com.swkitchen.order.repository.OrderFixture.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.CustomerOrder;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.OrderClaim;
import com.swkitchen.order.domain.OrderClaimItem;
import com.swkitchen.order.domain.OrderItem;
import com.swkitchen.order.domain.OrderRefund;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.RefundSource;
import com.swkitchen.order.domain.RefundStatus;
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
class OrderClaimRefundRepositoryTest {

    @Autowired
    CustomerOrderRepository orderRepository;

    @Autowired
    OrderItemRepository itemRepository;

    @Autowired
    OrderClaimRepository claimRepository;

    @Autowired
    OrderClaimItemRepository claimItemRepository;

    @Autowired
    OrderRefundRepository refundRepository;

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
    CustomerOrder order;
    OrderItem sinks;

    @BeforeEach
    void setUp() {
        fx = OrderFixture.create(accountRepository, categoryRepository, productRepository, optionRepository);
        order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 1_500_000));
        sinks = itemRepository.saveAndFlush(OrderItem.catalog(order, 1, fx.newSink(), 2));
        order.pay("20261210-0001", NOW);
        order.ready(DeliveryMethod.DIRECT);
        order.deliver(NOW.plusDays(1));
        orderRepository.saveAndFlush(order);
    }

    @Test
    @DisplayName("반품 신청과 품목을 저장하고 읽는다. 환불 계좌 번호는 DB 에 암호문으로 있다")
    void saveClaim() {
        OrderClaim claim = claimRepository.saveAndFlush(returnClaim(account()));
        claimItemRepository.saveAndFlush(OrderClaimItem.create(claim, sinks, 1));
        em.clear();

        OrderClaim saved = claimRepository.findByOrderIdOrderByIdAsc(order.getId()).get(0);
        String stored = jdbc.queryForObject("SELECT refund_account_no_enc FROM order_claim WHERE id = ?", String.class, claim.getId());

        assertThat(saved.getStatus()).isEqualTo(ClaimStatus.REQUESTED);
        assertThat(saved.getItems()).singleElement().satisfies(item -> assertThat(item.amount()).isEqualTo(750_000));
        assertThat(saved.getRefundAccount().getAccountNo()).isEqualTo("11012345678");
        assertThat(stored).isNotEqualTo("11012345678");
        assertThat(claimRepository.countByStatus(ClaimStatus.REQUESTED)).isEqualTo(1);
    }

    @Test
    @DisplayName("승인하거나 거절하면 신청의 환불 계좌는 지워진다. 처리한 신청에 계좌가 남으면 DB 가 막는다")
    void processedClaimHasNoAccount() {
        OrderClaim claim = claimRepository.saveAndFlush(returnClaim(account()));

        claim.approve(fx.staff(), NOW.plusDays(2));
        claimRepository.saveAndFlush(claim);
        em.clear();

        assertThat(claimRepository.findById(claim.getId()).orElseThrow().getRefundAccount()).isNull();

        OrderClaim other = claimRepository.saveAndFlush(returnClaim(account()));
        assertThatThrownBy(() -> jdbc.update("UPDATE order_claim SET status = 'APPROVED', processed_at = NOW() WHERE id = ?", other.getId()))
            .hasMessageContaining("ck_order_claim_refund");
    }

    @Test
    @DisplayName("거절에는 사유가 있어야 하고, 처리한 신청에는 처리 시각이 있어야 한다")
    void rejectNeedsReason() {
        OrderClaim claim = claimRepository.saveAndFlush(returnClaim(null));

        assertThatThrownBy(() -> jdbc.update("UPDATE order_claim SET status = 'REJECTED', processed_at = NOW() WHERE id = ?", claim.getId()))
            .hasMessageContaining("ck_order_claim_reject");
        assertThatThrownBy(() -> jdbc.update("UPDATE order_claim SET status = 'APPROVED' WHERE id = ?", claim.getId()))
            .hasMessageContaining("ck_order_claim_processed");

        claim.reject(fx.staff(), "사용 흔적이 있어 반품할 수 없습니다.", NOW.plusDays(2));
        claimRepository.saveAndFlush(claim);
        em.clear();

        assertThat(claimRepository.findById(claim.getId()).orElseThrow().getRejectReason()).startsWith("사용 흔적");
    }

    @Test
    @DisplayName("신청 수량은 1 이상이다")
    void claimItemQuantity() {
        OrderClaim claim = claimRepository.saveAndFlush(returnClaim(null));

        assertThatThrownBy(() -> claimItemRepository.saveAndFlush(OrderClaimItem.create(claim, sinks, 0)))
            .hasMessageContaining("ck_order_claim_item_qty");
    }

    @Test
    @DisplayName("카드 환불은 포트원 취소 번호와 함께 바로 환불 완료로 남는다")
    void cardRefund() {
        refundRepository.saveAndFlush(OrderRefund.card(order, null, 1_500_000, "cancel-1", NOW));
        em.clear();

        OrderRefund saved = refundRepository.findByOrderIdOrderByIdAsc(order.getId()).get(0);
        assertThat(saved.getStatus()).isEqualTo(RefundStatus.DONE);
        assertThat(saved.getCompletedSource()).isEqualTo(RefundSource.PORTONE);
        assertThat(saved.getCompletedBy()).isNull();
        assertThat(refundRepository.countByStatus(RefundStatus.PENDING)).isZero();
    }

    @Test
    @DisplayName("이체 환불은 계좌를 들고 환불 대기로 시작하고, 직원이 환불 완료하면 계좌가 지워진다. 두 번 완료해도 한 번만 바뀐다")
    void transferRefund() {
        OrderRefund refund = refundRepository.saveAndFlush(OrderRefund.transfer(order, null, 1_500_000, account()));
        assertThat(refundRepository.countByStatus(RefundStatus.PENDING)).isEqualTo(1);

        List<OrderRefund> locked = refundRepository.findByIdInOrderByIdAsc(List.of(refund.getId()));
        boolean first = locked.get(0).complete(RefundSource.STAFF, fx.staff(), NOW.plusDays(1));
        boolean second = locked.get(0).complete(RefundSource.BANK_SYNC, null, NOW.plusDays(2));
        refundRepository.saveAndFlush(locked.get(0));
        em.clear();

        OrderRefund saved = refundRepository.findById(refund.getId()).orElseThrow();
        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(saved.getStatus()).isEqualTo(RefundStatus.DONE);
        assertThat(saved.getCompletedSource()).isEqualTo(RefundSource.STAFF);
        assertThat(saved.getCompletedBy().getName()).isEqualTo("박담당");
        assertThat(saved.getRefundAccount()).isNull();
    }

    @Test
    @DisplayName("계좌는 이체 환불이 대기일 때만 남는다. 카드 환불은 대기일 수 없다")
    void refundConstraints() {
        OrderRefund transfer = refundRepository.saveAndFlush(OrderRefund.transfer(order, null, 750_000, account()));
        OrderRefund card = refundRepository.saveAndFlush(OrderRefund.card(order, null, 750_000, "cancel-1", NOW));

        assertThatThrownBy(() -> jdbc.update(
            "UPDATE order_refund SET status = 'DONE', completed_source = 'STAFF', completed_at = NOW() WHERE id = ?",
            transfer.getId()))
            .hasMessageContaining("ck_order_refund_account");
        assertThatThrownBy(() -> jdbc.update(
            "UPDATE order_refund SET status = 'PENDING', completed_source = NULL, completed_at = NULL WHERE id = ?",
            card.getId()))
            .hasMessageContaining("ck_order_refund_card");
    }

    @Test
    @DisplayName("같은 포트원 취소 번호로 두 번 남길 수 없다")
    void uniqueCancellation() {
        refundRepository.saveAndFlush(OrderRefund.card(order, null, 750_000, "cancel-1", NOW));

        assertThatThrownBy(() -> refundRepository.saveAndFlush(OrderRefund.card(order, null, 750_000, "cancel-1", NOW)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("반품 승인으로 생긴 환불은 그 신청과 이어진다")
    void refundFromClaim() {
        OrderClaim claim = claimRepository.saveAndFlush(returnClaim(account()));
        RefundAccount moved = claim.getRefundAccount();
        claim.approve(fx.staff(), NOW.plusDays(2));
        claimRepository.saveAndFlush(claim);
        refundRepository.saveAndFlush(OrderRefund.transfer(order, claim, 750_000, moved));
        em.clear();

        OrderRefund saved = refundRepository.findByOrderIdOrderByIdAsc(order.getId()).get(0);
        assertThat(saved.getClaim().getId()).isEqualTo(claim.getId());
        assertThat(saved.getRefundAccount().getHolder()).isEqualTo("김주방");
    }

    private OrderClaim returnClaim(RefundAccount account) {
        return OrderClaim.create(order, ClaimType.RETURN, ClaimReason.CHANGE_OF_MIND, "주방 자리가 좁아 들어가지 않습니다.", account, NOW.plusDays(2));
    }

    private static RefundAccount account() {
        return RefundAccount.of("088", "11012345678", "김주방");
    }
}
