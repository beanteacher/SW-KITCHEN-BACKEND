package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
class AdminOrderCancelTest {

    static final String ACCOUNT = """
        , "refundAccount": { "bankCode": "KOOKMIN", "accountNo": "12345678901234", "holder": "김주방" }""";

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
    Account staff;
    ProductOption usedIce;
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
            Price.of(890_000, DiscountType.NONE, null),
            3,
            "products/b.jpg"));
    }

    @Test
    @DisplayName("카드 주문: 배송 중이어도 취소하고 판매한 수량을 재고로 되돌리고, 사유로 포트원 결제를 취소해 환불 완료한다. 취소한 직원·사유가 남는다")
    void card() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD, null);
        order.ready(DeliveryMethod.PARCEL);
        order.registerTracking("CJ대한통운", "684912345678");
        em.flush();
        given(paymentGateway.cancel(order.getPortonePaymentId(), 890_000, "고객 요청 - 다른 제품으로 변경"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));
        em.clear();

        cancel(order, version(order), "고객 요청 - 다른 제품으로 변경", "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.canceledByName").value("박담당"))
            .andExpect(jsonPath("$.data.cancelReason").value("고객 요청 - 다른 제품으로 변경"))
            .andExpect(jsonPath("$.data.refunds[0].status").value("DONE"))
            .andExpect(jsonPath("$.data.actions").isEmpty());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT stock_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT changed_by_account_id FROM sales_order_status_history WHERE status = 'CANCELED'", Long.class))
            .isEqualTo(staff.getId());
    }

    @Test
    @DisplayName("계좌 입금으로 낸 주문은 환불 계좌가 없으면 400 REFUND_ACCOUNT_REQUIRED, 있으면 환불 대기에 올리고 포트원은 부르지 않는다")
    void transfer() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT, null);
        em.clear();

        cancel(order, version(order), "재고 착오", "")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_REQUIRED"));
        cancel(order, version(order), "재고 착오", ACCOUNT)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.refunds[0].method").value("TRANSFER"))
            .andExpect(jsonPath("$.data.refunds[0].status").value("PENDING"))
            .andExpect(jsonPath("$.data.refunds[0].holder").value("김주방"));
        verifyNoInteractions(paymentGateway);
    }

    @Test
    @DisplayName("입금 대기 견적 주문: 주문을 취소하고 가상계좌를 닫고, 견적도 취소해 견적이 잡아 둔 수량을 되돌린다")
    void estimateAwaitingDeposit() throws Exception {
        EstimateRequest request = quotedEstimate();
        SalesOrder order = newOrder(PaymentMethod.VIRTUAL_ACCOUNT, request);
        order.awaitDeposit("20261214-0099", "국민은행", "1234", "성원주방", LocalDateTime.now().plusDays(3));
        em.flush();
        em.clear();

        cancel(order, version(order), "고객 요청", "").andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM estimate_request", String.class)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isZero();
        verify(paymentGateway).closeVirtualAccount(order.getPortonePaymentId());
    }

    @Test
    @DisplayName("결제 완료 견적 주문: 견적도 취소하고, 판매로 넘긴 수량은 재고로 돌아온다 (견적의 잡아 둔 수량은 이미 0)")
    void estimatePaid() throws Exception {
        EstimateRequest request = quotedEstimate();
        SalesOrder order = paidOrder(PaymentMethod.CARD, request);
        usedIce.sell(1);
        request.markOrdered();
        em.flush();
        given(paymentGateway.cancel(order.getPortonePaymentId(), 890_000, "현장 사정"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", PaymentGateway.CancelStatus.SUCCEEDED));
        em.clear();

        cancel(order, version(order), "현장 사정", "").andExpect(status().isOk());
        em.flush();

        Map<String, Object> option = jdbc.queryForMap("SELECT stock_qty, reserved_qty FROM product_option WHERE id = ?", usedIce.getId());
        assertThat(option).containsEntry("stock_qty", 3).containsEntry("reserved_qty", 0);
        assertThat(jdbc.queryForObject("SELECT status FROM estimate_request", String.class)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("배송 완료 주문은 409 ORDER_NOT_CANCELABLE, 사유가 비면 400 VALIDATION_ERROR")
    void rejected() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.CARD, null);
        order.ready(DeliveryMethod.DIRECT);
        order.deliver(LocalDateTime.now());
        em.flush();
        em.clear();

        cancel(order, version(order), " ", "")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("reason"));
        cancel(order, version(order), "고객 요청", "")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_CANCELABLE"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("cancelCases")
    @DisplayName("칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다. 주문은 그대로다")
    void validation(String field, String json, String message) throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT, null);
        em.clear();
        String body = "{ \"version\": %d, \"reason\": \"재고 착오\"%s }".formatted(version(order), ACCOUNT);

        CartOrderControllerTest.expectFieldError(
            mvc.perform(post("/api/v1/admin/order/" + order.getId() + "/cancel")
                .cookie(new Cookie("access_token", jwtProvider.createAccessToken(staff.getId(), staff.getRole())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(CartOrderControllerTest.withField(body, field, json))),
            field,
            message);
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAID");
    }

    /** 환불 계좌 칸은 고객 취소와 같은 묶음을 쓴다 */
    static Stream<Arguments> cancelCases() {
        return Stream.concat(
            Stream.of(
                Arguments.of("reason", "\" \"", "취소 사유를 입력해 주세요."),
                Arguments.of("reason", "\"%s\"".formatted("가".repeat(501)), "취소 사유는 500자 이하입니다.")),
            OrderCancelControllerTest.refundAccountCases());
    }

    @Test
    @DisplayName("취소 사유 500자는 받는다")
    void reasonBoundary() throws Exception {
        SalesOrder order = paidOrder(PaymentMethod.VIRTUAL_ACCOUNT, null);
        em.clear();

        cancel(order, version(order), "가".repeat(500), ACCOUNT).andExpect(status().isOk());
    }

    private ResultActions cancel(SalesOrder order, int version, String reason, String refundAccount) throws Exception {
        return mvc.perform(post("/api/v1/admin/order/" + order.getId() + "/cancel")
            .cookie(new Cookie("access_token", jwtProvider.createAccessToken(staff.getId(), staff.getRole())))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{ \"version\": %d, \"reason\": \"%s\"%s }".formatted(version, reason, refundAccount)));
    }

    private int version(SalesOrder order) {
        return jdbc.queryForObject("SELECT version FROM sales_order WHERE id = ?", Integer.class, order.getId());
    }

    /** 결제 완료 주문. 중고 제빙기 1개를 판매로 넘긴 것으로 본다 (장바구니 주문) */
    private SalesOrder paidOrder(PaymentMethod method, EstimateRequest estimateRequest) {
        SalesOrder order = newOrder(method, estimateRequest);
        order.pay("20261214-%04d".formatted(seq), LocalDateTime.now());
        if (estimateRequest == null) {
            usedIce.changeReservedQty(1);
            usedIce.sell(1);
        }
        em.flush();
        return order;
    }

    private SalesOrder newOrder(PaymentMethod method, EstimateRequest estimateRequest) {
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
        itemRepository.save(SalesOrderItem.catalog(order, 1, usedIce, 1));
        return order;
    }

    /** 견적 완료 견적. 중고 제빙기 1개를 잡아 두었다 */
    private EstimateRequest quotedEstimate() {
        EstimateRequest request = estimateRequestRepository.save(EstimateRequest.create(kim, sheet()));
        request.changeStaff(staff);
        request.quote();
        Estimate estimate = estimateRepository.save(Estimate.create(
            request,
            request.getSheet().getKitchen(),
            request.getSheet().getAddress(),
            null,
            null,
            890_000,
            staff,
            LocalDateTime.now()));
        estimateItemRepository.save(EstimateItem.catalog(estimate, 1, usedIce, 1));
        usedIce.changeReservedQty(1);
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
