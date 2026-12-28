package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.repository.CartItemRepository;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.domain.DeliveryAddress;
import com.swkitchen.member.domain.Gender;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.member.repository.DeliveryAddressRepository;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.order.repository.SalesOrderClaimItemRepository;
import com.swkitchen.order.repository.SalesOrderClaimRepository;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.service.EstimateService;
import com.swkitchen.order.service.OrderDeadlineService;
import com.swkitchen.order.service.WithdrawnOrderCleaner;
import com.swkitchen.product.domain.Dimensions;
import com.swkitchen.product.domain.DiscountType;
import com.swkitchen.product.domain.Price;
import com.swkitchen.product.domain.Product;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.domain.SalesType;
import com.swkitchen.product.repository.ProductOptionRepository;
import com.swkitchen.product.repository.ProductRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** 주문이 있는 고객의 탈퇴와, 탈퇴한 고객의 주문 기록 보관 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class WithdrawOrderTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    AccountIdentityRepository identityRepository;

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
    SalesOrderClaimRepository claimRepository;

    @Autowired
    SalesOrderClaimItemRepository claimItemRepository;

    @Autowired
    SalesOrderRefundRepository refundRepository;

    @Autowired
    SalesOrderStatusHistoryRepository historyRepository;

    @Autowired
    CartRepository cartRepository;

    @Autowired
    CartItemRepository cartItemRepository;

    @Autowired
    DeliveryAddressRepository addressRepository;

    @Autowired
    EstimateRequestRepository estimateRequestRepository;

    @Autowired
    WithdrawnOrderCleaner cleaner;

    @Autowired
    EstimateService estimates;

    @Autowired
    OrderDeadlineService deadlines;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Account staff;
    ProductOption usedIce;
    int seq;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", passwordEncoder.encode("abcd123!"), "김주방", Role.CUSTOMER));
        identityRepository.save(AccountIdentity.create(kim, CryptoUtil.sha256("ci-kim"), LocalDate.of(1990, 5, 12), Gender.M, "01011112222", false, LocalDateTime.now()));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "제빙기", "IM", 1));
        Product ice = productRepository.save(Product.create(mid, "중고 제빙기 50kg", SalesType.USED, "라셀르", "국산", "제빙기", "RFIM-00001"));
        usedIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(890_000, DiscountType.NONE, null),
            3,
            "products/b.jpg"));
    }

    @Test
    @DisplayName("배송 완료 전 주문이 있으면 409 WITHDRAW_ORDER_IN_PROGRESS 이고 계정은 그대로다")
    void blockedBeforeDelivery() throws Exception {
        paidOrder(null);
        em.flush();

        withdraw()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("WITHDRAW_ORDER_IN_PROGRESS"));
        assertThat(accountRepository.findById(kim.getId())).isPresent();
    }

    @Test
    @DisplayName("배송 완료 주문이라도 처리 중인 반품·교환 신청이 있으면 409 WITHDRAW_ORDER_IN_PROGRESS")
    void blockedByClaim() throws Exception {
        SalesOrder order = paidOrder(null);
        order.ready(DeliveryMethod.DIRECT);
        order.deliver(LocalDateTime.now().minusDays(1));
        claimRepository.save(SalesOrderClaim.create(order, ClaimType.RETURN, ClaimReason.DEFECT, "깨짐", null, LocalDateTime.now()));
        em.flush();

        withdraw()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("WITHDRAW_ORDER_IN_PROGRESS"));
    }

    @Test
    @DisplayName("탈퇴되면 주문·주문 완료 견적은 고객 번호만 끊어 남기고, 결제 창이 열린 시도는 시간 지남으로 끝내 잡은 수량을 되돌리고, 장바구니·배송지는 지운다")
    void detach() throws Exception {
        EstimateRequest ordered = orderedEstimate();
        SalesOrder delivered = paidOrder(ordered);
        delivered.ready(DeliveryMethod.DIRECT);
        delivered.deliver(LocalDateTime.now().minusDays(30));
        SalesOrder pending = newOrder(null);
        itemRepository.save(SalesOrderItem.catalog(pending, 1, usedIce, 2));
        usedIce.changeReservedQty(2);
        Cart cart = cartRepository.save(Cart.forMember(kim, LocalDateTime.now()));
        cartItemRepository.save(CartItem.create(cart, usedIce, 1, LocalDateTime.now()));
        addressRepository.save(DeliveryAddress.create(kim, "가게", "김주방", "01011112222", Address.of("12773", "경기 광주시 오포로 00", "1층"), true));
        em.flush();

        withdraw().andExpect(status().isOk());
        em.flush();

        assertThat(accountRepository.findById(kim.getId())).isEmpty();
        assertThat(jdbc.queryForList("SELECT status FROM sales_order WHERE customer_account_id IS NULL ORDER BY id", String.class))
            .containsExactly("DELIVERED", "EXPIRED");
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT customer_account_id FROM estimate_request WHERE id = ?", Long.class, ordered.getId())).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_address", Integer.class)).isZero();
    }

    @Test
    @DisplayName("정리 작업은 탈퇴한 고객의 5년 지난 주문을 환불·신청·상태 기록·품목·견적과 함께 지우고, 5년이 안 됐거나 탈퇴하지 않은 고객의 주문은 남긴다")
    void deleteAfterFiveYears() {
        EstimateRequest ordered = orderedEstimate();
        SalesOrder old = paidOrder(ordered);
        SalesOrderClaim claim = claimRepository.save(SalesOrderClaim.create(old, ClaimType.RETURN, ClaimReason.DEFECT, "깨짐", null, LocalDateTime.now()));
        claimItemRepository.save(SalesOrderClaimItem.create(claim, old.getItems().get(0), 1));
        refundRepository.save(SalesOrderRefund.portOne(old, claim, 1_000, "cancel-1", LocalDateTime.now()));
        SalesOrder recent = paidOrder(null);
        SalesOrder notWithdrawn = paidOrder(null);
        old.detachCustomer();
        recent.detachCustomer();
        em.flush();
        ordered.detachCustomer();
        em.flush();
        LocalDateTime sixYearsAgo = LocalDateTime.now().minusYears(6);
        jdbc.update("UPDATE sales_order SET created_at = ? WHERE id IN (?, ?)", sixYearsAgo, old.getId(), notWithdrawn.getId());
        em.clear();

        cleaner.deleteExpired();
        em.flush();

        assertThat(jdbc.queryForList("SELECT id FROM sales_order ORDER BY id", Long.class)).containsExactly(recent.getId(), notWithdrawn.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_claim", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_refund", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_status_history WHERE sales_order_id = ?", Integer.class, old.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_request", Integer.class)).isZero();
    }

    @Test
    @DisplayName("결제 뒤 취소와 입금 전 취소 모두 탈퇴 뒤 주문자 이름만 보인다")
    void canceledEstimates() throws Exception {
        EstimateRequest paid = orderedEstimate();
        paidOrder(paid).cancel(staff, null, LocalDateTime.now());
        paid.cancel(LocalDateTime.now());
        EstimateRequest unpaid = quotedEstimate();
        SalesOrder waiting = newOrder(unpaid, PaymentMethod.VIRTUAL_ACCOUNT);
        waiting.awaitDeposit("20261214-0099", "국민은행", "123456789", "김주방", LocalDateTime.now().plusDays(1));
        waiting.cancel(null, null, LocalDateTime.now());
        em.flush();

        withdraw().andExpect(status().isOk());
        em.flush();
        em.clear();
        for (EstimateRequest request : List.of(paid, unpaid)) {
            assertThat(jdbc.queryForObject("SELECT status FROM estimate_request WHERE id = ? AND customer_account_id IS NULL",
                String.class, request.getId())).isEqualTo("CANCELED");
            EstimateDto.AdminResponse detail = estimates.getAdmin(staff.getId(), request.getId());
            assertThat(detail.customerName()).isEqualTo("김주방");
            assertThat(detail.customerPhone()).isNull();
        }
    }

    @Test
    @DisplayName("결제 창만 열고 탈퇴하면 견적을 취소하고 만료 주문 정리 때 함께 지운다")
    void expiredEstimate() throws Exception {
        EstimateRequest request = quotedEstimate();
        SalesOrder order = newOrder(request);
        em.flush();
        withdraw().andExpect(status().isOk());
        em.flush();
        assertThat(jdbc.queryForObject("SELECT status FROM estimate_request WHERE customer_account_id IS NULL", String.class))
            .isEqualTo("CANCELED");
        jdbc.update("UPDATE sales_order SET created_at = ? WHERE id = ?", LocalDateTime.now().minusDays(8), order.getId());
        em.clear();
        assertThat(deadlines.deleteExpiredBefore(LocalDateTime.now().minusDays(7))).isEqualTo(1);
        em.flush();
        assertThat(estimateRequestRepository.existsById(request.getId())).isFalse();
    }

    @Test
    @DisplayName("오래된 취소 주문을 지워도 배송 완료 주문이 남아 있으면 견적을 보관한다")
    void sharedEstimate() {
        EstimateRequest request = orderedEstimate();
        SalesOrder old = paidOrder(request);
        old.cancel(staff, null, LocalDateTime.now());
        SalesOrder recent = paidOrder(request);
        recent.ready(DeliveryMethod.DIRECT);
        recent.deliver(LocalDateTime.now());
        old.detachCustomer();
        recent.detachCustomer();
        request.detachCustomer();
        em.flush();
        jdbc.update("UPDATE sales_order SET created_at = ? WHERE id = ?", LocalDateTime.now().minusYears(6), old.getId());
        em.clear();
        cleaner.deleteExpired();
        em.flush();
        assertThat(orderRepository.existsById(old.getId())).isFalse();
        assertThat(orderRepository.existsById(recent.getId())).isTrue();
        assertThat(estimateRequestRepository.existsById(request.getId())).isTrue();
    }

    private ResultActions withdraw() throws Exception {
        return mvc.perform(post("/api/v1/member/me/withdraw")
            .cookie(new Cookie("access_token", jwtProvider.createAccessToken(kim.getId(), kim.getRole())))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"password\":\"abcd123!\"}"));
    }

    /** 결제 완료 주문 (품목 하나, 상태 기록 하나) */
    private SalesOrder paidOrder(EstimateRequest estimateRequest) {
        SalesOrder order = newOrder(estimateRequest);
        itemRepository.save(SalesOrderItem.catalog(order, 1, usedIce, 1));
        order.pay("20261214-%04d".formatted(++seq), LocalDateTime.now());
        historyRepository.save(SalesOrderStatusHistory.of(order, null, LocalDateTime.now()));
        return order;
    }

    private SalesOrder newOrder(EstimateRequest estimateRequest) {
        return newOrder(estimateRequest, PaymentMethod.CARD);
    }

    private SalesOrder newOrder(EstimateRequest estimateRequest, PaymentMethod method) {
        return orderRepository.save(SalesOrder.create(
            kim,
            "01011112222",
            estimateRequest,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            890_000,
            method,
            "pay-" + (++seq),
            LocalDateTime.now().plusMinutes(10)));
    }

    private EstimateRequest orderedEstimate() {
        EstimateRequest request = quotedEstimate();
        request.markOrdered();
        return request;
    }

    private EstimateRequest quotedEstimate() {
        EstimateRequest request = estimateRequestRepository.save(EstimateRequest.create(kim, sheet()));
        request.changeStaff(staff);
        request.quote();
        return request;
    }

    private static RequestSheet sheet() {
        return RequestSheet.of(
            BusinessType.KOREAN,
            StoreState.NEW,
            "한끼식당 광주점",
            LocalDate.of(2026, 12, 15),
            "한식 백반",
            Address.of("12773", "경기 광주시 오포읍 문형산길 00", "1층"),
            "경기",
            "광주시",
            "1",
            false,
            null,
            KitchenSpec.of(new BigDecimal("25"), new BigDecimal("6.5"), GasType.LNG, null),
            "4구 레인지와 냉장고 2대가 필요합니다.",
            LocalDateTime.of(2026, 11, 20, 15, 0),
            "평일 오후");
    }
}
