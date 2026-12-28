package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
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
class OrderClaimControllerTest {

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
    ProductOption stockIce;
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
    @DisplayName("카드 주문 반품: 신청만 남기고 돈·재고는 그대로다. 보낸 환불 계좌는 버리고, 신청한 만큼 신청할 수 있는 수량이 줄어든다")
    void claimCard() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(1));
        Long itemId = order.getItems().get(0).getId();

        claim(order, body("RETURN", true, item(itemId, 1), ACCOUNT))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.claims[0].status").value("REQUESTED"))
            .andExpect(jsonPath("$.data.claims[0].claimType").value("RETURN"))
            .andExpect(jsonPath("$.data.claims[0].items[0].quantity").value(1))
            .andExpect(jsonPath("$.data.items[0].claimableQty").value(1))
            .andExpect(jsonPath("$.data.refundedAmount").value(0));
        // 신청 품목은 키를 직접 채워 커밋 때 들어가므로, 테스트 트랜잭션 안에서 SQL 로 보려면 먼저 내보낸다
        em.flush();

        Map<String, Object> saved = jdbc.queryForMap("SELECT status, reason_type, refund_account_no_enc, notice_agreed_at FROM sales_order_claim");
        assertThat(saved).containsEntry("status", "REQUESTED").containsEntry("reason_type", "DEFECT").containsEntry("refund_account_no_enc", null);
        assertThat(saved.get("notice_agreed_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT quantity FROM sales_order_claim_item", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_refund", Integer.class)).isZero();
        verifyNoInteractions(paymentGateway);
    }

    @Test
    @DisplayName("계좌 입금 주문 반품: 환불 계좌가 없으면 400 REFUND_ACCOUNT_REQUIRED, 있으면 암호화해 신청에 두고 응답에는 없다")
    void claimTransferReturn() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.VIRTUAL_ACCOUNT, LocalDateTime.now().minusDays(1));
        Long itemId = order.getItems().get(0).getId();

        claim(order, body("RETURN", true, item(itemId, 1), null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("REFUND_ACCOUNT_REQUIRED"));
        claim(order, body("RETURN", true, item(itemId, 1), ACCOUNT))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.claims[0].refundAccount").doesNotExist());

        Map<String, Object> saved = jdbc.queryForMap("SELECT refund_bank_code, refund_account_no_enc, refund_holder FROM sales_order_claim");
        assertThat(saved).containsEntry("refund_bank_code", "KOOKMIN").containsEntry("refund_holder", "김주방");
        assertThat((String) saved.get("refund_account_no_enc")).isNotBlank().isNotEqualTo("12345678901234");
    }

    @Test
    @DisplayName("계좌 입금 주문이라도 교환은 돈이 오가지 않아 환불 계좌 없이 받는다")
    void claimTransferExchange() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.VIRTUAL_ACCOUNT, LocalDateTime.now().minusDays(1));

        claim(order, body("EXCHANGE", true, item(order.getItems().get(0).getId(), 1), null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.claims[0].claimType").value("EXCHANGE"));
    }

    @Test
    @DisplayName("처리 중인 신청 수량을 빼고 남은 수량보다 많이 신청하면 409 CLAIM_NOT_ALLOWED 이고 errors 에 그 품목과 남은 수량을 담는다")
    void overQuantity() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(1));
        Long itemId = order.getItems().get(0).getId();
        claim(order, body("RETURN", true, item(itemId, 1), null)).andExpect(status().isCreated());

        claim(order, body("EXCHANGE", true, item(itemId, 2), null))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"))
            .andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"))
            .andExpect(jsonPath("$.errors[0].message").value("남은 수량 1개 - 수량을 줄여 주세요"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_claim", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("배송 완료 전이거나 배송 완료 3개월이 지난 주문은 불량·파손이어도 409 CLAIM_NOT_ALLOWED")
    void windowClosed() throws Exception {
        SalesOrder notDelivered = paidOrder(PaymentMethod.CARD);
        SalesOrder tooLate = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusMonths(3).minusDays(1));

        claim(notDelivered, body("RETURN", true, item(notDelivered.getItems().get(0).getId(), 1), null))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"));
        claim(tooLate, body("RETURN", true, item(tooLate.getItems().get(0).getId(), 1), null))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"))
            .andExpect(jsonPath("$.message").value("지금은 반품·교환을 신청할 수 없습니다. 상품에 문제가 있으면 고객센터로 연락해 주세요."));
    }

    @Test
    @DisplayName("배송 완료 7일이 지나면 단순 변심은 409 이고 그 품목에 문구를 담는다. 불량·파손은 3개월까지 받는다")
    void changeOfMindWindow() throws Exception {
        SalesOrder lastDay = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(7));
        SalesOrder late = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(8));
        SalesOrder threeMonths = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusMonths(3));

        claim(lastDay, changeOfMind(lastDay)).andExpect(status().isCreated());
        claim(late, changeOfMind(late))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"))
            .andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"))
            .andExpect(jsonPath("$.errors[0].message").value("단순 변심은 배송 완료일로부터 7일 이내에만 신청할 수 있습니다"));
        claim(threeMonths, body("RETURN", true, item(threeMonths.getItems().get(0).getId(), 1), null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.items[0].changeOfMindAllowed").value(false))
            .andExpect(jsonPath("$.data.items[0].claimableQty").value(1));
    }

    @Test
    @DisplayName("주문제작품은 단순 변심이면 409 이고 그 품목에 문구를 담는다. 불량·파손이면 받는다")
    void customItem() throws Exception {
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        EstimateRequest request = estimateRequestRepository.save(EstimateRequest.create(kim, sheet()));
        Estimate estimate = estimateRepository.save(Estimate.create(
            request,
            request.getSheet().getKitchen(),
            request.getSheet().getAddress(),
            null,
            null,
            7_000_000,
            staff,
            LocalDateTime.now().minusDays(3)));
        EstimateItem custom = estimateItemRepository.save(EstimateItem.custom(estimate, 1, "맞춤 기역자 스텐 작업대", "2400*700*850", 1, 7_000_000));
        SalesOrder order = newOrder(PaymentMethod.CARD, request, 7_000_000);
        itemRepository.save(SalesOrderItem.fromEstimate(order, custom));
        deliver(order, LocalDateTime.now().minusDays(1));

        claim(order, changeOfMind(order))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CLAIM_NOT_ALLOWED"))
            .andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"))
            .andExpect(jsonPath("$.errors[0].message").value("주문제작품은 단순 변심으로 반품·교환할 수 없습니다"));
        claim(order, body("RETURN", true, item(order.getItems().get(0).getId(), 1), null)).andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("claimCases")
    @DisplayName("칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다. 신청은 남지 않는다")
    void validation(String field, String json, String message) throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(1));
        Long itemId = order.getItems().get(0).getId();
        String body = CartOrderControllerTest.withField(body("RETURN", true, item(itemId, 1), null), field, json.replace("ITEM_ID", itemId.toString()));

        CartOrderControllerTest.expectFieldError(claim(order, body), field, message);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_claim", Integer.class)).isZero();
    }

    /** 문구가 null 이면 기본 문구라 칸만 본다. ITEM_ID 는 그 주문의 품목 id 로 바꾼다 */
    static Stream<Arguments> claimCases() {
        return Stream.of(
            Arguments.of("claimType", "null", "반품·교환을 골라 주세요."),
            Arguments.of("reasonType", "null", "사유를 선택해 주세요."),
            Arguments.of("reasonDetail", "\" \"", "설명을 입력해 주세요."),
            Arguments.of("reasonDetail", "\"%s\"".formatted("가".repeat(1001)), "설명은 1,000자 이하입니다."),
            Arguments.of("noticeAgreed", "false", "안내를 확인하고 체크해 주세요."),
            Arguments.of("items", "[]", "반품할 상품을 선택해 주세요."),
            Arguments.of("items", "null", "반품할 상품을 선택해 주세요."),
            Arguments.of("items[0]", "[null]", null),
            Arguments.of("items[0].orderItemId", "[{\"orderItemId\": null, \"quantity\": 1}]", null),
            Arguments.of("items[0].quantity", "[{\"orderItemId\": ITEM_ID, \"quantity\": null}]", null),
            Arguments.of("items[0].quantity", "[{\"orderItemId\": ITEM_ID, \"quantity\": 0}]", "수량은 1개 이상입니다."));
    }

    @Test
    @DisplayName("설명은 1,000자까지 받는다")
    void reasonDetailBoundary() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(1));
        String body = CartOrderControllerTest.withField(
            body("EXCHANGE", true, item(order.getItems().get(0).getId(), 1), null), "reasonDetail", "\"%s\"".formatted("가".repeat(1000)));

        claim(order, body).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("이 주문의 품목이 아니거나 같은 품목을 두 번 보내면 400 VALIDATION_ERROR 이고 신청은 남지 않는다")
    void wrongItems() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(1));
        Long itemId = order.getItems().get(0).getId();

        claim(order, body("RETURN", true, item(itemId, 1) + ", " + item(999_999L, 1), null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[0].field").value("items[1].orderItemId"));
        claim(order, body("RETURN", true, item(itemId, 1) + ", " + item(itemId, 1), null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("items[1].orderItemId"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_claim", Integer.class)).isZero();
    }

    @Test
    @DisplayName("다른 고객의 주문은 404 ORDER_NOT_FOUND")
    void othersOrder() throws Exception {
        SalesOrder order = deliveredOrder(PaymentMethod.CARD, LocalDateTime.now().minusDays(1));
        Account lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));

        mvc.perform(post("/api/v1/order/" + order.getId() + "/claim")
                .cookie(new Cookie("access_token", jwtProvider.createAccessToken(lee.getId(), lee.getRole())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("RETURN", true, item(order.getItems().get(0).getId(), 1), null)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    /** 재고품 2개를 산 장바구니 주문을 deliveredAt 에 배송 완료한다 */
    private SalesOrder deliveredOrder(PaymentMethod method, LocalDateTime deliveredAt) {
        SalesOrder order = paidOrder(method);
        deliver(order, deliveredAt);
        return order;
    }

    private SalesOrder paidOrder(PaymentMethod method) {
        SalesOrder order = newOrder(method, null, 1_780_000);
        itemRepository.save(SalesOrderItem.catalog(order, 1, stockIce, 2));
        order.pay("20261214-%04d".formatted(seq), LocalDateTime.now().minusDays(10));
        em.flush();
        return order;
    }

    private SalesOrder newOrder(PaymentMethod method, EstimateRequest estimateRequest, long totalAmount) {
        return orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            estimateRequest,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            totalAmount,
            method,
            "pay-" + (++seq),
            LocalDateTime.now().plusMinutes(10)));
    }

    private void deliver(SalesOrder order, LocalDateTime deliveredAt) {
        if (order.getOrderNo() == null) {
            order.pay("20261214-%04d".formatted(seq), deliveredAt.minusDays(2));
        }
        order.ready(DeliveryMethod.DIRECT);
        order.deliver(deliveredAt);
        em.flush();
    }

    private static String body(String claimType, boolean noticeAgreed, String items, String refundAccount) {
        String account = refundAccount == null ? "" : ", " + refundAccount;
        return """
            { "claimType": "%s", "reasonType": "DEFECT", "reasonDetail": "문이 찌그러져 왔습니다.", "noticeAgreed": %s,
              "items": [ %s ]%s }""".formatted(claimType, noticeAgreed, items, account);
    }

    private static String changeOfMind(SalesOrder order) {
        return body("RETURN", true, item(order.getItems().get(0).getId(), 1), null).replace("DEFECT", "CHANGE_OF_MIND");
    }

    private static String item(Long orderItemId, int quantity) {
        return "{ \"orderItemId\": %d, \"quantity\": %d }".formatted(orderItemId, quantity);
    }

    private ResultActions claim(SalesOrder order, String body) throws Exception {
        return mvc.perform(post("/api/v1/order/" + order.getId() + "/claim")
            .cookie(new Cookie("access_token", jwtProvider.createAccessToken(kim.getId(), kim.getRole())))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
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
