package com.swkitchen.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.payment.PaymentGatewayException;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.product.domain.Dimensions;
import com.swkitchen.product.domain.DiscountType;
import com.swkitchen.product.domain.Price;
import com.swkitchen.product.domain.Product;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.domain.SalesType;
import com.swkitchen.product.repository.ProductOptionRepository;
import com.swkitchen.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestcontainersConfig.class)
@Transactional
class OrderDeadlineJobTest {

    @MockitoBean
    PaymentGateway paymentGateway;

    @Autowired
    OrderDeadlineJob job;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    SalesOrderRepository orderRepository;

    @Autowired
    SalesOrderItemRepository itemRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    ProductOption usedIce;  // 재고품, 재고 2

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "제빙기", "IM", 1));
        Product ice = productRepository.save(Product.create(mid, "제빙기 50kg", SalesType.STOCK, "라셀르", "국산", "제빙기", "RFIM-00001"));
        usedIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(890_000, DiscountType.NONE, null),
            2,
            "products/b.jpg"));
    }

    @Test
    @DisplayName("결제 창 마감이 지난 주문은 시간 지남이 되고 잡아 둔 재고품이 다시 보인다. 마감 전 주문은 그대로다")
    void expireCardOrder() {
        SalesOrder overdue = order("pay-1", LocalDateTime.now().minusMinutes(1));
        SalesOrder waiting = order("pay-2", LocalDateTime.now().plusMinutes(5));

        job.closeOverdue();
        em.flush();

        assertThat(status(overdue)).isEqualTo("EXPIRED");
        assertThat(status(waiting)).isEqualTo("PAYMENT_PENDING");
        assertThat(reserved()).isEqualTo(1);   // 마감 전 주문이 잡은 1개만 남는다
    }

    @Test
    @DisplayName("입금 기한이 지난 주문은 가상계좌를 닫고 사유 \"미입금 자동 취소\"로 주문 취소가 되며 상태 기록이 남는다")
    void cancelOverdueDeposit() {
        SalesOrder order = order("pay-1", LocalDateTime.now().plusMinutes(5));
        order.awaitDeposit("20261214-0001", "국민은행", "12345678901234", "성원종합주방", LocalDateTime.now().minusSeconds(1));
        em.flush();

        job.closeOverdue();
        em.flush();

        verify(paymentGateway).closeVirtualAccount("pay-1");
        assertThat(status(order)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT cancel_reason FROM sales_order WHERE id = ?", String.class, order.getId()))
            .isEqualTo("미입금 자동 취소");
        assertThat(reserved()).isZero();
        assertThat(jdbc.queryForList("SELECT status FROM sales_order_status_history", String.class)).containsExactly("CANCELED");
    }

    @Test
    @DisplayName("가상계좌를 닫지 못하면 그 주문은 입금 대기로 두고 다음 정리 때 다시 한다")
    void gatewayDownKeepsOrder() {
        SalesOrder order = order("pay-1", LocalDateTime.now().plusMinutes(5));
        order.awaitDeposit("20261214-0001", "국민은행", "12345678901234", "성원종합주방", LocalDateTime.now().minusSeconds(1));
        em.flush();
        willThrow(new PaymentGatewayException("연결 안 됨")).given(paymentGateway).closeVirtualAccount("pay-1");

        job.closeOverdue();
        em.flush();

        assertThat(status(order)).isEqualTo("AWAITING_DEPOSIT");
        assertThat(reserved()).isEqualTo(1);
    }

    @Test
    @DisplayName("7일 지난 결제 시도(시간 지남)는 품목과 함께 지운다")
    void deleteOldExpired() {
        SalesOrder old = order("pay-1", LocalDateTime.now().minusMinutes(1));
        SalesOrder recent = order("pay-2", LocalDateTime.now().minusMinutes(1));
        job.closeOverdue();
        em.flush();
        jdbc.update("UPDATE sales_order SET created_at = NOW(6) - INTERVAL 8 DAY WHERE id = ?", old.getId());
        em.clear();

        job.deleteOldExpired();
        em.flush();

        assertThat(jdbc.queryForList("SELECT id FROM sales_order", Long.class)).containsExactly(recent.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_item", Integer.class)).isEqualTo(1);
    }

    /** 결제 창이 열린 장바구니 주문. 재고품 1개를 잡아 둔다 */
    private SalesOrder order(String paymentId, LocalDateTime payDueAt) {
        SalesOrder order = orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            null,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            890_000,
            PaymentMethod.VIRTUAL_ACCOUNT,
            paymentId,
            payDueAt));
        itemRepository.save(SalesOrderItem.catalog(order, 1, usedIce, 1));
        usedIce.changeReservedQty(1);
        em.flush();
        return order;
    }

    private String status(SalesOrder order) {
        return jdbc.queryForObject("SELECT status FROM sales_order WHERE id = ?", String.class, order.getId());
    }

    private int reserved() {
        return jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId());
    }
}
