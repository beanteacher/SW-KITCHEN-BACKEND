package com.swkitchen.order.repository;

import static com.swkitchen.order.repository.OrderFixture.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.estimate.domain.ItemType;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.OrderStatus;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.domain.SalesOrderNoSequence;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.product.repository.ProductOptionRepository;
import com.swkitchen.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@RepositoryTest
class SalesOrderRepositoryTest {

    @Autowired
    SalesOrderRepository orderRepository;

    @Autowired
    SalesOrderItemRepository itemRepository;

    @Autowired
    SalesOrderStatusHistoryRepository historyRepository;

    @Autowired
    SalesOrderNoSequenceRepository sequenceRepository;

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

    @BeforeEach
    void setUp() {
        fx = OrderFixture.create(accountRepository, categoryRepository, productRepository, optionRepository);
    }

    @Test
    @DisplayName("주문과 품목을 저장한다. 품목은 그때 옵션의 구분·품명·규격·상품 코드·판매가를 복사하고 줄 순서로 읽힌다")
    void saveWithItems() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 2_390_000));
        itemRepository.saveAndFlush(SalesOrderItem.catalog(order, 2, fx.newSink(), 2));
        itemRepository.saveAndFlush(SalesOrderItem.catalog(order, 1, fx.usedIceMaker(), 1));
        em.clear();

        SalesOrder saved = orderRepository.findByPortonePaymentId("pay-1").orElseThrow();

        assertThat(saved.getStatus()).isEqualTo(OrderStatus.PAYMENT_PENDING);
        assertThat(saved.getOrderNo()).isNull();
        assertThat(saved.getOrdererName()).isEqualTo("김주방");
        assertThat(saved.getRecipient().getAddress().getZipCode()).isEqualTo("12773");
        assertThat(saved.getItems()).extracting(SalesOrderItem::getItemName).containsExactly("제빙기 50kg", "업소용 싱크대 1구");
        SalesOrderItem used = saved.getItems().get(0);
        assertThat(used.getItemType()).isEqualTo(ItemType.USED);
        assertThat(used.getSpec()).isEqualTo("600*700*1000");
        assertThat(used.getProductCode()).isEqualTo(fx.usedIceMaker().getProductCode());
        assertThat(used.getUnitPrice()).isEqualTo(890_000);
        assertThat(saved.getItems().get(1).amount()).isEqualTo(1_500_000);
    }

    @Test
    @DisplayName("주문한 사람·받는 사람 휴대폰 번호는 DB 에 암호문으로 있다")
    void phonesEncrypted() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));

        String orderer = jdbc.queryForObject("SELECT orderer_phone_enc FROM sales_order WHERE id = ?", String.class, order.getId());
        String recipient = jdbc.queryForObject("SELECT recipient_phone_enc FROM sales_order WHERE id = ?", String.class, order.getId());

        assertThat(orderer).isNotEqualTo("01099998888");
        assertThat(recipient).isNotEqualTo("01012345678");
    }

    @Test
    @DisplayName("결제가 끝나면 주문 번호가 생긴다. 보이는 주문인데 번호가 없으면 DB 가 막는다")
    void orderNoOnlyWhenVisible() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));

        assertThatThrownBy(() -> jdbc.update("UPDATE sales_order SET status = 'PAID' WHERE id = ?", order.getId()))
            .hasMessageContaining("ck_sales_order_no");

        order.pay("20261210-0001", NOW);
        orderRepository.saveAndFlush(order);
        em.clear();

        SalesOrder paid = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(paid.getOrderNo()).isEqualTo("20261210-0001");
        assertThat(paid.getPayDueAt()).isNull();
    }

    @Test
    @DisplayName("가상계좌를 받을 때 매긴 번호는 입금이 끝나도 그대로다")
    void depositKeepsOrderNo() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));

        order.awaitDeposit("20261210-0001", "국민은행", "123456789012", "성원종합주방", NOW.withHour(23).withMinute(59));
        orderRepository.saveAndFlush(order);
        order.pay("20261210-0002", NOW.plusHours(2));
        orderRepository.saveAndFlush(order);
        em.clear();

        SalesOrder paid = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(paid.getOrderNo()).isEqualTo("20261210-0001");
        assertThat(paid.getVbankName()).isEqualTo("국민은행");
    }

    @Test
    @DisplayName("결제하지 않고 끝난 시도는 번호 없이 남는다")
    void expireWithoutNo() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));

        order.expire();
        orderRepository.saveAndFlush(order);
        em.clear();

        assertThat(orderRepository.findById(order.getId()).orElseThrow().getOrderNo()).isNull();
    }

    @Test
    @DisplayName("결제 번호와 주문 번호는 겹칠 수 없다")
    void uniqueNumbers() {
        SalesOrder first = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));
        first.pay("20261210-0001", NOW);
        orderRepository.saveAndFlush(first);

        assertThatThrownBy(() -> orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000)))
            .isInstanceOf(DataIntegrityViolationException.class);
        em.clear();

        SalesOrder second = orderRepository.saveAndFlush(fx.cardOrder("pay-2", 890_000));
        second.pay("20261210-0001", NOW);
        assertThatThrownBy(() -> orderRepository.saveAndFlush(second))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("운송장은 택배일 때만 넣을 수 있다")
    void trackingOnlyForParcel() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));
        order.pay("20261210-0001", NOW);
        order.ready(DeliveryMethod.DIRECT);
        order.registerTracking("CJ대한통운", "684912345678");

        assertThatThrownBy(() -> orderRepository.saveAndFlush(order))
            .hasMessageContaining("ck_sales_order_tracking");
    }

    @Test
    @DisplayName("환불 합계는 결제 금액을 넘을 수 없다")
    void refundWithinTotal() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));
        order.pay("20261210-0001", NOW);
        order.increaseRefundedAmount(890_001);

        assertThatThrownBy(() -> orderRepository.saveAndFlush(order))
            .hasMessageContaining("ck_sales_order_amount");
    }

    @Test
    @DisplayName("반품 수량은 주문 수량을 넘을 수 없다")
    void returnedWithinQuantity() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 1_500_000));
        SalesOrderItem item = itemRepository.saveAndFlush(SalesOrderItem.catalog(order, 1, fx.newSink(), 2));
        item.addReturned(3);

        assertThatThrownBy(() -> itemRepository.saveAndFlush(item))
            .hasMessageContaining("ck_sales_order_item_qty");
    }

    @Test
    @DisplayName("주문제작품만 옵션이 비어 있다")
    void customHasNoOption() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 1_000_000));
        String insert = "INSERT INTO sales_order_item (sales_order_id, line_no, item_type, product_option_id, item_name, spec, quantity, unit_price) VALUES (?, ?, ?, ?, '품목', '규격', 1, 1000)";

        jdbc.update(insert, order.getId(), 1, "CUSTOM", null);
        assertThatThrownBy(() -> jdbc.update(insert, order.getId(), 2, "CUSTOM", fx.newSink().getId()))
            .hasMessageContaining("ck_sales_order_item_option");
        assertThatThrownBy(() -> jdbc.update(insert, order.getId(), 3, "NEW", null))
            .hasMessageContaining("ck_sales_order_item_option");
    }

    @Test
    @DisplayName("주문에 쓰인 옵션은 지울 수 없다")
    void orderedOptionNotDeletable() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 750_000));
        itemRepository.saveAndFlush(SalesOrderItem.catalog(order, 1, fx.newSink(), 1));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM product_option WHERE id = ?", fx.newSink().getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("화면을 연 사이 다른 곳에서 먼저 바꾸면 저장을 거부한다")
    void optimisticLock() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));
        order.pay("20261210-0001", NOW);
        orderRepository.saveAndFlush(order);
        jdbc.update("UPDATE sales_order SET version = version + 1 WHERE id = ?", order.getId());

        order.ready(DeliveryMethod.DIRECT);

        assertThatThrownBy(() -> orderRepository.saveAndFlush(order))
            .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("상태 기록은 바뀐 순서로 읽고, 직원이 바꾼 것만 직원이 남는다")
    void statusHistory() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));
        order.pay("20261210-0001", NOW);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(SalesOrderStatusHistory.of(order, null, NOW));
        order.ready(DeliveryMethod.PARCEL);
        orderRepository.saveAndFlush(order);
        historyRepository.saveAndFlush(SalesOrderStatusHistory.of(order, fx.staff(), NOW.plusHours(1)));
        em.clear();

        List<SalesOrderStatusHistory> history = historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId());

        assertThat(history).extracting(SalesOrderStatusHistory::getStatus).containsExactly(OrderStatus.PAID, OrderStatus.READY);
        assertThat(history.get(0).getChangedBy()).isNull();
        assertThat(history.get(1).getChangedBy().getName()).isEqualTo("박담당");
    }

    @Test
    @DisplayName("주문 번호는 날짜마다 1부터 1씩 늘고, 순번 행은 잠가서 읽는다")
    void orderNoSequence() {
        SalesOrderNoSequence today = sequenceRepository.saveAndFlush(SalesOrderNoSequence.create(LocalDate.of(2026, 12, 10)));
        SalesOrderNoSequence tomorrow = sequenceRepository.saveAndFlush(SalesOrderNoSequence.create(LocalDate.of(2026, 12, 11)));

        assertThat(today.issue()).isEqualTo("20261210-0001");
        assertThat(today.issue()).isEqualTo("20261210-0002");
        assertThat(tomorrow.issue()).isEqualTo("20261211-0001");
        sequenceRepository.saveAndFlush(today);
        em.clear();

        assertThat(sequenceRepository.findByOrderDate(LocalDate.of(2026, 12, 10)).orElseThrow().getLastNo()).isEqualTo(2);
        assertThat(sequenceRepository.findByOrderDate(LocalDate.of(2026, 12, 12))).isEmpty();
    }

    @Test
    @DisplayName("탈퇴한 고객의 주문은 고객 번호만 끊기고 주문한 사람 이름은 남는다")
    void detachCustomer() {
        SalesOrder order = orderRepository.saveAndFlush(fx.cardOrder("pay-1", 890_000));
        order.pay("20261210-0001", NOW);

        order.detachCustomer();
        orderRepository.saveAndFlush(order);
        em.clear();

        SalesOrder saved = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(saved.getCustomer()).isNull();
        assertThat(saved.getOrdererName()).isEqualTo("김주방");
    }
}
