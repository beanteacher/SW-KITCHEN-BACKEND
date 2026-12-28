package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateItem;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateItemRepository;
import com.swkitchen.estimate.repository.EstimateRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.DeliveryMethod;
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
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
class OrderCancelControllerTest {

    static final String ACCOUNT = """
        "refundAccount": { "bankCode": "KOOKMIN", "accountNo": "12345678901234", "holder": "김주방" }""";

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
    EstimateRequestRepository estimateRequestRepository;

    @Autowired
    EstimateRepository estimateRepository;

    @Autowired
    EstimateItemRepository estimateItemRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    ProductOption stockIce;   // 재고품, 재고 3
    int seq;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "제빙기", "IM", 1));
        Product ice = productRepository.save(Product.create(mid, "제빙기 50kg", SalesType.STOCK, "라셀르", "국산", "제빙기", "RFIM-00001"));
        stockIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(890_000, DiscountType.NONE, null),
            3,
            "products/b.jpg"));
    }

    @Test
    @DisplayName("재고 관리를 중단한 옵션은 취소 후에도 수량이 비어 있다")
    void cancelWithoutStock() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD);
        em.flush();
        jdbc.update("UPDATE product_option SET stock_qty = NULL WHERE id = ?", stockIce.getId());
        em.clear();
        given(paymentGateway.cancel("pay-1", 890_000, "고객 주문 취소"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));
        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.refunds[0].status").value("DONE"));
        em.flush();
        assertThat(stock().get("stock_qty")).isNull();
    }

    @Test
    @DisplayName("카드로 결제 완료한 주문: 포트원 결제 취소로 바로 환불 완료가 되고, 판매한 재고가 돌아오며 주문 취소가 된다")
    void cancelCard() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD);
        given(paymentGateway.cancel("pay-1", 890_000, "고객 주문 취소")).willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));

        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.refundedAmount").value(890_000))
            .andExpect(jsonPath("$.data.refunds[0].status").value("DONE"))
            .andExpect(jsonPath("$.data.cancelable").value(false));

        Map<String, Object> refund = jdbc.queryForMap("SELECT method, status, portone_cancellation_id, completed_source FROM sales_order_refund");
        assertThat(refund).containsEntry("method", "CARD").containsEntry("status", "DONE")
            .containsEntry("portone_cancellation_id", "cancel-1").containsEntry("completed_source", "PORTONE");
        assertThat(stock()).containsEntry("stock_qty", 3).containsEntry("reserved_qty", 0);
        assertThat(jdbc.queryForList("SELECT status FROM sales_order_status_history", String.class)).containsExactly("CANCELED");
    }

    @Test
    @DisplayName("카드 취소를 포트원이 처리 중이라고 답하면 주문은 취소되고 환불은 환불 대기로 남는다")
    void cancelCardRequested() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD);
        given(paymentGateway.cancel("pay-1", 890_000, "고객 주문 취소")).willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.REQUESTED));

        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.refunds[0].status").value("PENDING"));

        Map<String, Object> refund = jdbc.queryForMap("SELECT method, status, portone_cancellation_id, completed_source FROM sales_order_refund");
        assertThat(refund).containsEntry("method", "CARD").containsEntry("status", "PENDING")
            .containsEntry("portone_cancellation_id", "cancel-1").containsEntry("completed_source", null);
    }

    @Test
    @DisplayName("계좌 입금으로 결제 완료한 주문: 환불 계좌가 없으면 400 REFUND_ACCOUNT_REQUIRED, 있으면 직원이 이체할 환불 대기가 되고 계좌는 응답에 없다")
    void cancelTransfer() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT);

        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_REQUIRED"));
        cancel(order, "{\"version\": %d, %s}".formatted(order.getVersion(), ACCOUNT))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.refunds[0].status").value("PENDING"))
            .andExpect(jsonPath("$.data.refunds[0].accountNo").doesNotExist());

        Map<String, Object> refund = jdbc.queryForMap("SELECT method, status, refund_bank_code, refund_account_no_enc FROM sales_order_refund");
        assertThat(refund).containsEntry("method", "TRANSFER").containsEntry("status", "PENDING").containsEntry("refund_bank_code", "KOOKMIN");
        assertThat((String) refund.get("refund_account_no_enc")).isNotBlank().isNotEqualTo("12345678901234");
        verify(paymentGateway, never()).cancel(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("입금 대기 주문: 돈이 없어 환불 없이 가상계좌만 닫고, 잡아 둔 수량을 되돌린다")
    void cancelAwaitingDeposit() throws Exception {
        SalesOrder order = order(PaymentMethod.VIRTUAL_ACCOUNT, null);
        order.awaitDeposit("20261214-0001", "국민은행", "12345678901234", "성원종합주방", LocalDateTime.now().plusDays(1));
        em.flush();

        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.refundedAmount").value(0));

        verify(paymentGateway).closeVirtualAccount("pay-1");
        assertThat(stock()).containsEntry("stock_qty", 3).containsEntry("reserved_qty", 0);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_refund", Integer.class)).isZero();
    }

    @Test
    @DisplayName("배송 준비가 끝난 주문과 결제한 주문제작품이 있는 주문은 409 ORDER_NOT_CANCELABLE")
    void notCancelable() throws Exception {
        SalesOrder ready = paidOrder(PaymentMethod.CARD);
        ready.ready(DeliveryMethod.DIRECT);
        SalesOrder estimateOrder = estimateOrder(true);
        estimateOrder.pay("20261214-0099", LocalDateTime.now());
        em.flush();

        cancel(ready, "{\"version\": %d}".formatted(ready.getVersion()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_CANCELABLE"));
        cancel(estimateOrder, "{\"version\": %d}".formatted(estimateOrder.getVersion()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_CANCELABLE"));
    }

    @Test
    @DisplayName("주문제작품이 없는 견적 주문은 결제한 뒤에도 고객이 취소하고, 그 견적도 취소된다")
    void cancelPaidEstimateOrder() throws Exception {
        SalesOrder order = estimateOrder(false);
        order.pay("20261214-0099", LocalDateTime.now());
        order.getEstimateRequest().markOrdered();
        stockIce.sell(1);
        em.flush();
        given(paymentGateway.cancel(order.getPortonePaymentId(), 890_000, "고객 주문 취소"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));

        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"));

        assertThat(stock()).containsEntry("stock_qty", 3).containsEntry("reserved_qty", 0);
        assertThat(jdbc.queryForObject("SELECT status FROM estimate_request", String.class)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("입금 전 견적 주문은 주문제작품이 있어도 취소하고, 견적은 견적 완료로 남아 다시 결제할 수 있다")
    void cancelAwaitingEstimateOrder() throws Exception {
        SalesOrder order = estimateOrder(true);
        order.awaitDeposit("20261214-0099", "국민은행", "12345678901234", "성원종합주방", LocalDateTime.now().plusDays(6));
        em.flush();

        cancel(order, "{\"version\": %d}".formatted(order.getVersion())).andExpect(status().isOk());

        // 견적이 잡아 둔 수량도 그대로다
        assertThat(stock()).containsEntry("reserved_qty", 1);
        assertThat(jdbc.queryForObject("SELECT status FROM estimate_request", String.class)).isEqualTo("QUOTED");
        verify(paymentGateway).closeVirtualAccount(order.getPortonePaymentId());
    }

    @Test
    @DisplayName("구매안전서비스로 낸 주문: 환불 계좌가 필요하고, 직원 이체 없이 포트원이 그 계좌로 돌려준다")
    void cancelEscrow() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT);
        order.useEscrow();
        em.flush();
        given(paymentGateway.cancelToAccount(eq("pay-1"), eq(890_000L), eq("고객 주문 취소"), any()))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.REQUESTED));

        cancel(order, "{\"version\": %d}".formatted(order.getVersion()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_REQUIRED"));
        cancel(order, "{\"version\": %d, %s}".formatted(order.getVersion(), ACCOUNT))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.refunds[0].status").value("PENDING"));

        Map<String, Object> refund = jdbc.queryForMap("SELECT method, status, refund_account_no_enc FROM sales_order_refund");
        assertThat(refund).containsEntry("method", "ESCROW").containsEntry("status", "PENDING").containsEntry("refund_account_no_enc", null);
    }

    @Test
    @DisplayName("화면이 본 version 이 다르면 409 ORDER_MODIFIED 이고 주문은 그대로다")
    void modified() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD);

        cancel(order, "{\"version\": %d}".formatted(order.getVersion() - 1))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_MODIFIED"));

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAID");
    }

    @Test
    @DisplayName("다른 고객의 주문은 404 ORDER_NOT_FOUND")
    void othersOrder() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD);
        Account lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));

        mvc.perform(post("/api/v1/order/" + order.getId() + "/cancel")
                .cookie(new Cookie("access_token", jwtProvider.createAccessToken(lee.getId(), lee.getRole())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": %d}".formatted(order.getVersion())))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("refundAccountCases")
    @DisplayName("칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다. 주문은 그대로다")
    void validation(String field, String json, String message) throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT);
        String body = "{\"version\": %d, %s}".formatted(order.getVersion(), ACCOUNT);

        CartOrderControllerTest.expectFieldError(cancel(order, CartOrderControllerTest.withField(body, field, json)), field, message);
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAID");
    }

    /** 주문 취소·반품 신청·직원 취소가 같이 쓰는 환불 계좌 칸 */
    static Stream<Arguments> refundAccountCases() {
        return Stream.of(
            Arguments.of("version", "null", null),
            Arguments.of("refundAccount.bankCode", account("null", "\"12345678901234\"", "\"김주방\""), "은행을 골라 주세요."),
            Arguments.of("refundAccount.accountNo", account("\"KOOKMIN\"", "null", "\"김주방\""), "계좌 번호를 입력해 주세요."),
            Arguments.of("refundAccount.accountNo", account("\"KOOKMIN\"", "\"123-456\"", "\"김주방\""), "계좌 번호는 숫자만 20자까지 입력해 주세요."),
            Arguments.of("refundAccount.accountNo", account("\"KOOKMIN\"", "\"%s\"".formatted("1".repeat(21)), "\"김주방\""), "계좌 번호는 숫자만 20자까지 입력해 주세요."),
            Arguments.of("refundAccount.holder", account("\"KOOKMIN\"", "\"12345678901234\"", "\" \""), "예금주를 입력해 주세요."),
            Arguments.of("refundAccount.holder", account("\"KOOKMIN\"", "\"12345678901234\"", "\"%s\"".formatted("가".repeat(21))), "예금주는 20자 이하입니다."));
    }

    @Test
    @DisplayName("계좌 번호 20자리·예금주 20자는 받는다")
    void accountBoundary() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT);

        cancel(order, "{\"version\": %d, \"refundAccount\": %s}".formatted(order.getVersion(),
                account("\"KOOKMIN\"", "\"%s\"".formatted("1".repeat(20)), "\"%s\"".formatted("가".repeat(20)))))
            .andExpect(status().isOk());
    }

    static String account(String bankCode, String accountNo, String holder) {
        return "{\"bankCode\": %s, \"accountNo\": %s, \"holder\": %s}".formatted(bankCode, accountNo, holder);
    }

    @Test
    @DisplayName("포트원 은행 코드가 아닌 은행(옛 3자리 숫자 코드 등)은 400 VALIDATION_ERROR 이고 주문은 그대로다")
    void unknownBank() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT);

        cancel(order, "{\"version\": %d, \"refundAccount\": { \"bankCode\": \"004\", \"accountNo\": \"12345678901234\", \"holder\": \"김주방\" }}"
                .formatted(order.getVersion()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAID");
    }

    /** 결제 완료한 장바구니 주문. 재고품 1개를 판매로 넘겨 재고가 2 다 */
    private SalesOrder paidOrder(PaymentMethod method) {
        SalesOrder order = order(method, null);
        order.pay("20261214-%04d".formatted(seq), LocalDateTime.now());
        stockIce.sell(1);
        em.flush();
        return order;
    }

    /** 재고품 1개짜리 견적 주문. custom 이면 주문제작품 줄도 있다 */
    private SalesOrder estimateOrder(boolean custom) {
        EstimateRequest estimateRequest = EstimateRequest.create(kim, sheet());
        estimateRequest.changeStaff(accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF)));
        estimateRequest.quote();
        SalesOrder order = order(PaymentMethod.CARD, estimateRequestRepository.save(estimateRequest));
        if (custom) {
            Estimate estimate = estimateRepository.save(Estimate.create(
                estimateRequest,
                estimateRequest.getSheet().getKitchen(),
                estimateRequest.getSheet().getAddress(),
                null,
                null,
                890_000,
                estimateRequest.getStaff(),
                LocalDateTime.now()));
            EstimateItem line = estimateItemRepository.save(EstimateItem.custom(estimate, 2, "맞춤 싱크대", "2400*700*850", 1, 1_200_000));
            itemRepository.save(SalesOrderItem.fromEstimate(order, line));
        }
        return order;
    }

    /** 결제 창이 열린 주문. 재고품 1개를 잡아 둔다 */
    private SalesOrder order(PaymentMethod method, EstimateRequest estimateRequest) {
        SalesOrder order = orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            estimateRequest,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            890_000,
            method,
            "pay-" + (++seq),
            LocalDateTime.now().plusMinutes(10)));
        itemRepository.save(SalesOrderItem.catalog(order, 1, stockIce, 1));
        stockIce.changeReservedQty(1);
        em.flush();
        return order;
    }

    private ResultActions cancel(SalesOrder order, String body) throws Exception {
        return mvc.perform(post("/api/v1/order/" + order.getId() + "/cancel")
            .cookie(new Cookie("access_token", jwtProvider.createAccessToken(kim.getId(), kim.getRole())))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private Map<String, Object> stock() {
        em.flush();
        return jdbc.queryForMap("SELECT stock_qty, reserved_qty FROM product_option WHERE id = ?", stockIce.getId());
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
