package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.Bank;
import com.swkitchen.order.domain.ClaimReason;
import com.swkitchen.order.domain.ClaimType;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.RefundDeadline;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderClaim;
import com.swkitchen.order.domain.SalesOrderClaimItem;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.repository.SalesOrderClaimItemRepository;
import com.swkitchen.order.repository.SalesOrderClaimRepository;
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
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class AdminClaimControllerTest {

    @MockitoBean
    PaymentGateway paymentGateway;

    @Autowired
    MockMvc mvc;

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
    SalesOrderClaimRepository claimRepository;

    @Autowired
    SalesOrderClaimItemRepository claimItemRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Account staff;
    ProductOption usedIce;
    ProductOption newSink;
    int seq;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "제빙기", "IM", 1));
        Product ice = productRepository.save(Product.create(mid, "중고 제빙기 50kg", SalesType.USED, "라셀르", "국산", "제빙기", "RFIM-00001"));
        usedIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(300_000, DiscountType.NONE, null),
            3,
            "products/b.jpg"));
        Product sink = productRepository.save(Product.create(mid, "업소용 싱크대 1구", SalesType.NEW, "대성", "국산", "싱크대", "RFIM-00002"));
        newSink = optionRepository.save(ProductOption.create(
            sink,
            null,
            new Dimensions(1000, 600, 800),
            Price.of(100_000, DiscountType.NONE, null),
            null,
            "products/s.jpg"));
    }

    @ParameterizedTest
    @EnumSource(value = ClaimType.class, names = {"RETURN", "EXCHANGE"})
    @DisplayName("재고 관리를 중단한 옵션은 반품과 교환 승인 뒤에도 수량이 비어 있다")
    void approveWithoutStock(ClaimType type) throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD);
        SalesOrderClaim claim = claim(order, type, null, 2);
        em.flush();
        jdbc.update("UPDATE product_option SET stock_qty = NULL WHERE id = ?", usedIce.getId());
        em.clear();
        given(paymentGateway.cancel(order.getPortonePaymentId(), 600_000, "반품 승인"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));
        approve(claim).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        em.flush();
        assertThat(jdbc.queryForObject("SELECT stock_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_refund", Integer.class))
            .isEqualTo(type == ClaimType.RETURN ? 1 : 0);
    }

    @Test
    @DisplayName("목록: 신청 탭은 먼저 온 신청부터, 승인 탭은 최근 처리순. 메뉴 개수는 신청 수")
    void search() throws Exception {
        SalesOrderClaim first = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.RETURN, null, 1);
        SalesOrderClaim second = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        SalesOrderClaim approvedOld = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        SalesOrderClaim approvedNew = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        approvedOld.approve(staff, LocalDateTime.now().minusDays(1));
        approvedNew.approve(staff, LocalDateTime.now());
        em.flush();
        jdbc.update("UPDATE sales_order_claim SET created_at = ? WHERE id = ?", LocalDateTime.now().minusDays(2), first.getId());

        mvc.perform(get("/api/v1/admin/order-claim?status=REQUESTED").cookie(accessToken()))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(first.getId().intValue(), second.getId().intValue())))
            .andExpect(jsonPath("$.data.content[0].items[0].itemName").value("중고 제빙기 50kg"))
            .andExpect(jsonPath("$.data.content[0].ordererName").value("김주방"));
        mvc.perform(get("/api/v1/admin/order-claim?status=APPROVED").cookie(accessToken()))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(approvedNew.getId().intValue(), approvedOld.getId().intValue())));
        mvc.perform(get("/api/v1/admin/order-claim/requested-count").cookie(accessToken()))
            .andExpect(jsonPath("$.data.count").value(2));
    }

    @Test
    @DisplayName("상세: 반품은 품목 환불 금액과 합계, 환불 계좌는 있는지만. 교환은 재고품·중고품의 지금 보이는 수량")
    void detail() throws Exception {
        SalesOrderClaim returned = claim(deliveredOrder(PaymentMethod.VIRTUAL_ACCOUNT), ClaimType.RETURN, account(), 2);
        SalesOrderClaim exchange = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        em.flush();
        em.clear();

        mvc.perform(get("/api/v1/admin/order-claim/" + returned.getId()).cookie(accessToken()))
            .andExpect(jsonPath("$.data.hasRefundAccount").value(true))
            .andExpect(jsonPath("$.data.refundAccount").doesNotExist())
            .andExpect(jsonPath("$.data.items[0].refundAmount").value(600_000))
            .andExpect(jsonPath("$.data.refundAmount").value(600_000))
            .andExpect(jsonPath("$.data.ordererPhone").value("01099998888"));
        mvc.perform(get("/api/v1/admin/order-claim/" + exchange.getId()).cookie(accessToken()))
            .andExpect(jsonPath("$.data.items[0].visibleQty").value(1))
            .andExpect(jsonPath("$.data.items[0].refundAmount").doesNotExist());
        mvc.perform(get("/api/v1/admin/order-claim/999999").cookie(accessToken()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("CLAIM_NOT_FOUND"));
    }

    @Test
    @DisplayName("카드 반품 승인: 품목 금액을 포트원 부분 취소로 돌려주고, 반품 수량·환불 합계를 늘리고, 중고품 재고를 되돌린다. 두 번째 승인은 409 CLAIM_ALREADY_PROCESSED")
    void approveCardReturn() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD);
        SalesOrderClaim claim = claim(order, ClaimType.RETURN, null, 2);
        em.flush();
        given(paymentGateway.cancel(order.getPortonePaymentId(), 600_000, "반품 승인"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));
        em.clear();

        approve(claim)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("APPROVED"))
            .andExpect(jsonPath("$.data.processedByName").value("박담당"));
        em.flush();

        Map<String, Object> refund = jdbc.queryForMap("SELECT amount, status, claim_id FROM sales_order_refund");
        assertThat(refund).containsEntry("amount", 600_000L).containsEntry("status", "DONE").containsEntry("claim_id", claim.getId());
        assertThat(jdbc.queryForObject("SELECT refunded_amount FROM sales_order", Long.class)).isEqualTo(600_000);
        assertThat(jdbc.queryForObject("SELECT returned_qty FROM sales_order_item WHERE line_no = 1", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT stock_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(3);
        approve(claim)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_ALREADY_PROCESSED"));
    }

    @Test
    @DisplayName("계좌 입금 반품 승인: 신청 때 받은 계좌로 환불 대기에 올리고 신청에서는 계좌를 지운다. 포트원은 부르지 않는다")
    void approveTransferReturn() throws Exception {
        SalesOrderClaim claim = claim(deliveredOrder(PaymentMethod.VIRTUAL_ACCOUNT), ClaimType.RETURN, account(), 1);
        em.flush();
        em.clear();

        approve(claim).andExpect(status().isOk());
        em.flush();

        Map<String, Object> refund = jdbc.queryForMap("SELECT method, status, refund_bank_code, refund_holder FROM sales_order_refund");
        assertThat(refund).containsEntry("method", "TRANSFER").containsEntry("status", "PENDING").containsEntry("refund_bank_code", "KOOKMIN");
        assertThat(jdbc.queryForObject("SELECT refund_bank_code FROM sales_order_claim", String.class)).isNull();
        verifyNoInteractions(paymentGateway);
    }

    @Test
    @DisplayName("구매안전서비스 반품 승인: 신청 때 받은 계좌를 포트원에 넘겨 돌려주고 직원 이체 목록에는 올리지 않는다")
    void approveEscrowReturn() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.VIRTUAL_ACCOUNT);
        order.useEscrow();
        SalesOrderClaim claim = claim(order, ClaimType.RETURN, account(), 1);
        em.flush();
        given(paymentGateway.cancelToAccount(eq(order.getPortonePaymentId()), eq(300_000L), eq("반품 승인"), any()))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));
        em.clear();

        approve(claim).andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForMap("SELECT method, status FROM sales_order_refund")).containsEntry("method", "ESCROW").containsEntry("status", "DONE");
        ArgumentCaptor<RefundAccount> account = ArgumentCaptor.forClass(RefundAccount.class);
        verify(paymentGateway).cancelToAccount(anyString(), anyLong(), anyString(), account.capture());
        assertThat(account.getValue().getAccountNo()).isEqualTo("12345678901234");
    }

    @Test
    @DisplayName("도착일: 신청일부터 오늘까지만 받고, 반품이면 3영업일 뒤를 환불 기한으로 준다. 처리한 뒤에는 바꿀 수 없다")
    void receive() throws Exception {
        SalesOrderClaim claim = claim(deliveredOrder(PaymentMethod.VIRTUAL_ACCOUNT), ClaimType.RETURN, account(), 1);
        em.flush();
        em.clear();
        LocalDate today = LocalDate.now();

        CartOrderControllerTest.expectFieldError(receive(claim, "null"), "receivedOn", "도착일을 골라 주세요.");
        receive(claim, "\"%s\"".formatted(today.plusDays(1)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("CLAIM_RECEIVED_ON_INVALID"))
            .andExpect(jsonPath("$.message").value("도착일은 신청일부터 오늘까지 고를 수 있습니다."));
        receive(claim, "\"%s\"".formatted(today.minusDays(1)))
            .andExpect(jsonPath("$.code").value("CLAIM_RECEIVED_ON_INVALID"));
        receive(claim, "\"%s\"".formatted(today))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.receivedOn").value(today.toString()))
            .andExpect(jsonPath("$.data.refundDueOn").value(RefundDeadline.from(today).toString()));

        approve(claim).andExpect(status().isOk());
        receive(claim, "\"%s\"".formatted(today))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_ALREADY_PROCESSED"));
        mvc.perform(get("/api/v1/admin/order/refund").cookie(accessToken()))
            .andExpect(jsonPath("$.data.content[0].dueOn").value(RefundDeadline.from(today).toString()));
    }

    @Test
    @DisplayName("교환 승인: 보낼 중고품의 보이는 수량이 모자라면 409 CLAIM_STOCK_SHORT, 넉넉하면 승인하고 재고는 그대로다")
    void approveExchange() throws Exception {
        SalesOrderClaim claim = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 2);
        em.flush();
        em.clear();

        approve(claim)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_STOCK_SHORT"));
        jdbc.update("UPDATE product_option SET stock_qty = 3 WHERE id = ?", usedIce.getId());
        em.clear();
        approve(claim).andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT stock_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_refund", Integer.class)).isZero();
    }

    @Test
    @DisplayName("거절: 사유가 비면 400, 있으면 거절 사유를 남기고 환불·재고는 그대로다")
    void reject() throws Exception {
        SalesOrderClaim claim = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.RETURN, null, 1);
        em.flush();
        em.clear();

        reject(claim, " ")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].message").value("거절 사유를 입력해 주세요."));
        reject(claim, "사용 흔적이 있어 반품할 수 없습니다")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("REJECTED"))
            .andExpect(jsonPath("$.data.rejectReason").value("사용 흔적이 있어 반품할 수 없습니다"));
        verifyNoInteractions(paymentGateway);
    }

    @Test
    @DisplayName("거절 사유는 500자까지 받고, 넘으면 400 VALIDATION_ERROR 와 문구")
    void rejectReasonLength() throws Exception {
        SalesOrderClaim claim = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.RETURN, null, 1);
        em.flush();
        em.clear();

        CartOrderControllerTest.expectFieldError(reject(claim, "가".repeat(501)), "reason", "거절 사유는 500자 이하입니다.");
        reject(claim, "가".repeat(500)).andExpect(status().isOk());
    }

    private ResultActions receive(SalesOrderClaim claim, String receivedOn) throws Exception {
        return mvc.perform(put("/api/v1/admin/order-claim/" + claim.getId() + "/received-on")
            .cookie(accessToken())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"receivedOn\":" + receivedOn + "}"));
    }

    private ResultActions approve(SalesOrderClaim claim) throws Exception {
        return mvc.perform(post("/api/v1/admin/order-claim/" + claim.getId() + "/approve").cookie(accessToken()));
    }

    private ResultActions reject(SalesOrderClaim claim, String reason) throws Exception {
        return mvc.perform(post("/api/v1/admin/order-claim/" + claim.getId() + "/reject")
            .cookie(accessToken())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"reason\":\"" + reason + "\"}"));
    }

    /** 첫 품목(중고 제빙기 2개, 판매로 넘겨 재고 1)을 quantity 만큼 신청한다 */
    private SalesOrderClaim claim(SalesOrder order, ClaimType type, RefundAccount account, int quantity) {
        SalesOrderClaim claim = claimRepository.save(SalesOrderClaim.create(order, type, ClaimReason.DEFECT, "깨져서 왔습니다", account, LocalDateTime.now()));
        claimItemRepository.save(SalesOrderClaimItem.create(claim, order.getItems().get(0), quantity));
        return claim;
    }

    /** 배송 완료 주문: 중고 제빙기 2개 + 신제품 싱크대 1개. 중고 제빙기는 처음 주문에서만 판매로 넘겨 재고가 1 이 된다 */
    private SalesOrder deliveredOrder(PaymentMethod method) {
        SalesOrder order = orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            null,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            700_000,
            method,
            "pay-" + (++seq),
            LocalDateTime.now().plusMinutes(10)));
        itemRepository.save(SalesOrderItem.catalog(order, 1, usedIce, 2));
        itemRepository.save(SalesOrderItem.catalog(order, 2, newSink, 1));
        order.pay("20261214-%04d".formatted(seq), LocalDateTime.now());
        if (seq == 1) {
            usedIce.changeReservedQty(2);
            usedIce.sell(2);
        }
        order.ready(DeliveryMethod.DIRECT);
        order.deliver(LocalDateTime.now().minusDays(1));
        return order;
    }

    private static RefundAccount account() {
        return RefundAccount.of(Bank.KOOKMIN, "12345678901234", "김주방");
    }

    private Cookie accessToken() {
        return accessToken(staff);
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=REQUESTED", "/1", "/requested-count"})
    @DisplayName("로그인하지 않으면 조회할 수 없다")
    void anonymousRead(String path) throws Exception {
        mvc.perform(get("/api/v1/admin/order-claim" + path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=REQUESTED", "/1", "/requested-count"})
    @DisplayName("고객은 관리 화면을 조회할 수 없다")
    void customerRead(String path) throws Exception {
        mvc.perform(get("/api/v1/admin/order-claim" + path).cookie(accessToken(kim)))
            .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?status=NOPE"})
    @DisplayName("신청 상태가 없거나 잘못되면 조회를 거절한다")
    void invalidStatus(String query) throws Exception {
        mvc.perform(get("/api/v1/admin/order-claim" + query).cookie(accessToken()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("거절 목록은 승인 건을 빼고 최근에 거절한 순으로 나온다")
    void rejected() throws Exception {
        SalesOrderClaim recent = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        SalesOrderClaim old = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        SalesOrderClaim approved = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        LocalDateTime at = LocalDateTime.now();
        recent.reject(staff, "기한 경과", at);
        old.reject(staff, "기한 경과", at.minusDays(1));
        approved.approve(staff, at);
        em.flush();

        expectPage("REJECTED", 1, recent.getId());
        expectPage("REJECTED", 2, old.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"REQUESTED", "APPROVED", "REJECTED"})
    @DisplayName("시각이 같으면 신청은 작은 번호부터, 처리한 건은 큰 번호부터 나온다")
    void tiedPages(String tab) throws Exception {
        SalesOrderClaim first = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        SalesOrderClaim second = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        SalesOrderClaim other = claim(deliveredOrder(PaymentMethod.CARD), ClaimType.EXCHANGE, null, 1);
        LocalDateTime at = LocalDateTime.now();
        boolean requested = "REQUESTED".equals(tab);
        if (requested) {
            other.approve(staff, at);
        } else if ("APPROVED".equals(tab)) {
            first.approve(staff, at);
            second.approve(staff, at);
        } else {
            first.reject(staff, "기한 경과", at);
            second.reject(staff, "기한 경과", at);
        }
        em.flush();
        jdbc.update("UPDATE sales_order_claim SET created_at = ? WHERE id IN (?, ?)", at, first.getId(), second.getId());

        expectPage(tab, 1, requested ? first.getId() : second.getId());
        expectPage(tab, 2, requested ? second.getId() : first.getId());
    }

    private void expectPage(String tab, int page, Long expected) throws Exception {
        mvc.perform(get("/api/v1/admin/order-claim?status={tab}", tab).param("size", "1").param("page", String.valueOf(page))
                .cookie(accessToken()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(page))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(expected.intValue())));
    }
}
