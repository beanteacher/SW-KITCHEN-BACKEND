package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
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
import com.swkitchen.common.security.CryptoUtil;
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
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.domain.Gender;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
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
import java.time.temporal.ChronoUnit;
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
class EstimateOrderControllerTest {

    // DB 는 마이크로초까지 저장한다. 화면이 보내는 basedOn 과 맞도록 같은 정밀도로 만든다
    static final LocalDateTime QUOTED_AT = LocalDateTime.now().minusDays(1).truncatedTo(ChronoUnit.MICROS);

    @MockitoBean
    PaymentGateway paymentGateway;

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
    EstimateRequestRepository requestRepository;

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
    EstimateRequest request;
    ProductOption usedIce;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        identityRepository.save(AccountIdentity.create(kim, CryptoUtil.sha256("ci-kim"), LocalDate.of(1990, 5, 12), Gender.M, "01099998888", false, QUOTED_AT));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "제빙기", "IM", 1));
        Product ice = productRepository.save(Product.create(mid, "제빙기 50kg", SalesType.USED, "라셀르", "국산", "제빙기", "RFIM-00001"));
        usedIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(890_000, DiscountType.NONE, null),
            1,
            "products/b.jpg"));
        usedIce.changeReservedQty(1);   // 견적 완료 때 잡아 둔 수량

        request = requestRepository.save(EstimateRequest.create(kim, sheet()));
        request.changeStaff(staff);
        request.quote();
        Estimate estimate = estimateRepository.save(Estimate.create(
            request,
            request.getSheet().getKitchen(),
            request.getSheet().getAddress(),
            null,
            null,
            7_890_000,
            staff,
            QUOTED_AT));
        estimateItemRepository.save(EstimateItem.custom(estimate, 1, "맞춤 기역자 스텐 작업대", "2400*700*850", 1, 7_000_000));
        estimateItemRepository.save(EstimateItem.catalog(estimate, 2, usedIce, 1));
        em.flush();
    }

    @Test
    @DisplayName("[결제하기]: 견적서 품목·단가·합계를 복사한 주문을 만든다. 잡아 둔 수량은 견적이 이미 잡았으므로 그대로다")
    void create() throws Exception {
        order(kim, body(QUOTED_AT))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.orderName").value("맞춤 기역자 스텐 작업대 외 1건"))
            .andExpect(jsonPath("$.data.totalAmount").value(7_890_000));
        em.flush();

        assertThat(jdbc.queryForObject("SELECT estimate_request_id FROM sales_order", Long.class)).isEqualTo(request.getId());
        assertThat(jdbc.queryForList("SELECT CONCAT(item_type, ':', unit_price) FROM sales_order_item ORDER BY line_no", String.class))
            .containsExactly("CUSTOM:7000000", "USED:890000");
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("견적서에 주문제작품이 있으면 취소·반품 제한 동의가 있어야 하고, 동의한 시각을 주문에 남긴다")
    void customAgreement() throws Exception {
        order(kim, body(QUOTED_AT).replace("\"customAgreed\":true,", ""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("CUSTOM_AGREEMENT_REQUIRED"))
            .andExpect(jsonPath("$.message").value("주문제작품 안내에 동의해 주세요."));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order", Integer.class)).isZero();

        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());
        em.flush();
        assertThat(jdbc.queryForObject("SELECT custom_agreed_at FROM sales_order", LocalDateTime.class)).isNotNull();
    }

    @Test
    @DisplayName("계좌 입금이면 입금 기한은 주문한 날부터 7일째 되는 날 자정이다")
    void depositDueAt() throws Exception {
        order(kim, body(QUOTED_AT).replace("\"CARD\"", "\"VIRTUAL_ACCOUNT\""))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.virtualAccountDueAt").value(startsWith(LocalDate.now().plusDays(6) + "T23:59:59")));
    }

    @Test
    @DisplayName("화면이 본 뒤 담당자가 다시 견적 완료했으면 409 ESTIMATE_MODIFIED 이고 주문을 만들지 않는다")
    void estimateChanged() throws Exception {
        order(kim, body(QUOTED_AT.minusHours(1)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_MODIFIED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order", Integer.class)).isZero();
    }

    @Test
    @DisplayName("견적 완료가 아니거나 입금을 기다리는 주문이 있으면 409 ESTIMATE_NOT_PAYABLE. 결제 창을 닫고 다시 누르면 예전 시도는 시간 지남이 된다")
    void notPayable() throws Exception {
        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());
        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());
        em.flush();
        assertThat(jdbc.queryForList("SELECT status FROM sales_order ORDER BY id", String.class)).containsExactly("EXPIRED", "PAYMENT_PENDING");

        jdbc.update("UPDATE sales_order SET status = 'AWAITING_DEPOSIT', order_no = '20261210-0001' WHERE status = 'PAYMENT_PENDING'");
        order(kim, body(QUOTED_AT))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_PAYABLE"));

        jdbc.update("UPDATE estimate_request SET status = 'ORDERED'");
        em.clear();
        order(kim, body(QUOTED_AT)).andExpect(jsonPath("$.code").value("ESTIMATE_NOT_PAYABLE"));
    }

    @Test
    @DisplayName("다른 고객의 견적은 404 ESTIMATE_NOT_FOUND")
    void otherCustomer() throws Exception {
        Account lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));
        identityRepository.save(AccountIdentity.create(lee, CryptoUtil.sha256("ci-lee"), LocalDate.of(1991, 1, 1), Gender.F, "01011112222", false, QUOTED_AT));

        order(lee, body(QUOTED_AT))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));
    }

    @Test
    @DisplayName("고객이 결제 창을 열어 둔 동안 담당자가 [견적 완료]를 누르면 409 ESTIMATE_PAYMENT_IN_PROGRESS 이다")
    void blockCompleteWhilePaying() throws Exception {
        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());

        mvc.perform(put("/api/v1/admin/estimate/" + request.getId() + "/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"basedOn":"%s","storeArea":25,"kitchenArea":6.5,"gasType":"LNG","zipCode":"12773","address":"경기 광주시 오포읍 문형산길 00",
                     "addressDetail":"1층","items":[{"itemType":"CUSTOM","itemName":"맞춤 기역자 스텐 작업대","spec":"2400*700*850","quantity":1,"unitPrice":6000000}]}
                    """.formatted(QUOTED_AT))
                .cookie(accessToken(staff)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_PAYMENT_IN_PROGRESS"));
    }

    @Test
    @DisplayName("견적 상세 orderId: 결제 창만 연 시도는 null, 입금 대기·결제 완료 주문이면 그 주문 id, 주문이 취소되면 다시 null")
    void detailOrderId() throws Exception {
        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());
        em.flush();
        detail().andExpect(jsonPath("$.data.orderId").value(nullValue()));

        Long orderId = jdbc.queryForObject("SELECT id FROM sales_order", Long.class);
        jdbc.update("UPDATE sales_order SET status = 'AWAITING_DEPOSIT', order_no = '20261210-0001'");
        detail().andExpect(jsonPath("$.data.orderId").value(orderId));

        jdbc.update("UPDATE sales_order SET status = 'CANCELED'");
        detail().andExpect(jsonPath("$.data.orderId").value(nullValue()));
    }

    @Test
    @DisplayName("직원이 견적을 취소하면 입금 대기 주문도 취소(취소한 직원·사유·상태 기록)하고 가상계좌를 닫는다")
    void staffCancelClosesDeposit() throws Exception {
        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());
        em.flush();
        jdbc.update("UPDATE sales_order SET status = 'AWAITING_DEPOSIT', order_no = '20261210-0001'");
        em.clear();

        staffCancel().andExpect(status().isOk());
        em.flush();

        Map<String, Object> order = jdbc.queryForMap("SELECT status, cancel_reason, canceled_by_account_id, portone_payment_id FROM sales_order");
        assertThat(order).containsEntry("status", "CANCELED").containsEntry("cancel_reason", "견적 취소").containsEntry("canceled_by_account_id", staff.getId());
        assertThat(jdbc.queryForObject("SELECT changed_by_account_id FROM sales_order_status_history WHERE status = 'CANCELED'", Long.class)).isEqualTo(staff.getId());
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isZero();
        verify(paymentGateway).closeVirtualAccount((String) order.get("portone_payment_id"));
    }

    @Test
    @DisplayName("직원이 견적을 취소할 때 결제 창이 열린 시도는 시간 지남으로 끝내고 포트원은 부르지 않는다 (뒤늦게 결제되면 결제 확인이 취소한다)")
    void staffCancelExpiresPending() throws Exception {
        order(kim, body(QUOTED_AT)).andExpect(status().isCreated());
        em.flush();
        em.clear();

        staffCancel().andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("EXPIRED");
        verifyNoInteractions(paymentGateway);
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource({"estimateCases", "com.swkitchen.order.controller.CartOrderControllerTest#recipientCases"})
    @DisplayName("칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void validation(String field, String json, String message) throws Exception {
        String body = CartOrderControllerTest.withField(body(QUOTED_AT), field, json);

        CartOrderControllerTest.expectFieldError(order(kim, body), field, message);
    }

    static Stream<Arguments> estimateCases() {
        return Stream.of(
            Arguments.of("estimateRequestId", "null", null),
            Arguments.of("basedOn", "null", null));
    }

    private ResultActions staffCancel() throws Exception {
        return mvc.perform(post("/api/v1/admin/estimate/" + request.getId() + "/cancel").cookie(accessToken(staff)));
    }

    private ResultActions detail() throws Exception {
        em.clear();
        return mvc.perform(get("/api/v1/estimate/" + request.getId()).cookie(accessToken(kim)));
    }

    private ResultActions order(Account account, String body) throws Exception {
        return mvc.perform(post("/api/v1/order/estimate").contentType(MediaType.APPLICATION_JSON).content(body).cookie(accessToken(account)));
    }

    private String body(LocalDateTime basedOn) {
        return """
            {"estimateRequestId":%d,"basedOn":"%s","customAgreed":true,"paymentMethod":"CARD","recipientName":"김주방","recipientPhone":"01099998888",
             "zipCode":"12773","address":"경기 광주시 오포읍 문형산길 00","addressDetail":"1층"}
            """.formatted(request.getId(), basedOn);
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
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
