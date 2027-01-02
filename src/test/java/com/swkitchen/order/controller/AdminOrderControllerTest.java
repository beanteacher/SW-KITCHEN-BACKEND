package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.audit.PrivacyAuditLog;
import com.swkitchen.common.audit.PrivacyAuditLogRepository;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.payment.PaymentGatewayException;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.Bank;
import com.swkitchen.order.domain.DeliveryMethod;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.RefundAccount;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.domain.SalesOrderStatusHistory;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.order.repository.SalesOrderStatusHistoryRepository;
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
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class AdminOrderControllerTest {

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
    SalesOrderRefundRepository refundRepository;

    @Autowired
    SalesOrderStatusHistoryRepository historyRepository;

    @Autowired
    PrivacyAuditLogRepository auditLogRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @MockitoBean
    PaymentGateway paymentGateway;

    Account kim;
    Account staff;
    ProductOption fridge;
    int seq;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "냉장고", "UR", 1));
        Product product = productRepository.save(Product.create(mid, "업소용 냉장고 45박스", SalesType.NEW, "대성", "국산", "냉장고", "RFUR-00001"));
        fridge = optionRepository.save(ProductOption.create(
            product,
            null,
            new Dimensions(1260, 800, 1900),
            Price.of(1_800_000, DiscountType.NONE, null),
            null,
            "products/fridge.jpg"));
    }

    @Test
    @DisplayName("목록: 탭의 상태만 최신 주문순, 주문 번호는 같을 때·주문한 사람·받는 사람 이름은 일부만 맞아도, 기간은 주문일로 찾는다")
    void search() throws Exception {
        SalesOrder older = paidOrder("김주방", "홍길동", LocalDateTime.of(2026, 12, 1, 10, 0));
        SalesOrder newer = paidOrder("이식당", "박받음", LocalDateTime.of(2026, 12, 10, 10, 0));
        SalesOrder ready = paidOrder("최가게", "최가게", LocalDateTime.of(2026, 12, 11, 10, 0));
        ready.ready(DeliveryMethod.DIRECT);
        em.flush();

        search("status=PAID")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue(), older.getId().intValue())))
            .andExpect(jsonPath("$.data.content[0].ordererName").value("이식당"))
            .andExpect(jsonPath("$.data.content[0].representativeItemName").value("업소용 냉장고 45박스"))
            .andExpect(jsonPath("$.data.content[0].orderType").value("CART"));
        search("status=PAID&keyword=" + older.getOrderNo())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
        mvc.perform(get("/api/v1/admin/order?status=PAID&keyword={keyword}", "받").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue())));
        search("status=PAYMENT_PENDING")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(get("/api/v1/admin/order/paid-count").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.count").value(2));
    }

    @Test
    @DisplayName("상세: 주문한 사람·상품 코드·상태 기록(직원만 이름)·이체 전 환불 계좌·할 수 있는 버튼을 준다. 보이지 않는 시도는 404")
    void detail() throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        historyRepository.save(SalesOrderStatusHistory.of(order, null, LocalDateTime.now()));
        order.ready(DeliveryMethod.PARCEL);
        historyRepository.save(SalesOrderStatusHistory.of(order, staff, LocalDateTime.now().plusSeconds(1)));
        refundRepository.save(SalesOrderRefund.transfer(order, null, 10_000, RefundAccount.of(Bank.KOOKMIN, "12345678901234", "김주방")));
        SalesOrder hidden = newOrder("김주방", "홍길동");
        em.flush();
        em.clear();

        mvc.perform(get("/api/v1/admin/order/" + order.getId()).cookie(accessToken(staff)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.ordererName").value("김주방"))
            .andExpect(jsonPath("$.data.ordererPhone").value("01099998888"))
            .andExpect(jsonPath("$.data.items[0].productCode").value("RFUR-00001-01"))
            .andExpect(jsonPath("$.data.items[0].productOptionId").value(fridge.getId()))
            .andExpect(jsonPath("$.data.history[*].status").value(contains("PAID", "READY")))
            .andExpect(jsonPath("$.data.history[0].changedByName").doesNotExist())
            .andExpect(jsonPath("$.data.history[1].changedByName").value("박담당"))
            .andExpect(jsonPath("$.data.refunds[0].method").value("TRANSFER"))
            .andExpect(jsonPath("$.data.refunds[0].bankName").value("국민은행"))
            .andExpect(jsonPath("$.data.refunds[0].accountNo").value("12345678901234"))
            .andExpect(jsonPath("$.data.actions").value(contains("TRACKING", "CANCEL")));
        mvc.perform(get("/api/v1/admin/order/" + hidden.getId()).cookie(accessToken(staff)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    @DisplayName("고객은 403. 목록·상세는 개인정보 열람 기록에 남고 개수는 남기지 않는다")
    void accessAndAudit() throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        em.flush();

        mvc.perform(get("/api/v1/admin/order?status=PAID").cookie(accessToken(kim))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/order/paid-count").cookie(accessToken(staff))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/order/" + order.getId()).cookie(accessToken(staff))).andExpect(status().isOk());

        assertThat(auditLogRepository.findAll())
            .extracting(PrivacyAuditLog::getPath)
            .containsExactly("/api/v1/admin/order", "/api/v1/admin/order/" + order.getId());
    }

    @Test
    @DisplayName("택배: 배송 준비 완료 → 운송장 등록(배송 중) → 운송장 변경(상태 그대로·기록 없음) → 배송 완료. 바꿀 때마다 바꾼 직원과 상태를 기록한다")
    void parcelFlow() throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        em.clear();

        post(order, "ready", "{\"version\":%d,\"deliveryMethod\":\"PARCEL\"}".formatted(1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("READY"))
            .andExpect(jsonPath("$.data.actions").value(contains("TRACKING", "CANCEL")));
        tracking(order, 2, "CJ대한통운", "684912345678")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("SHIPPING"))
            .andExpect(jsonPath("$.data.actions").value(contains("TRACKING", "DELIVER", "CANCEL")));
        tracking(order, 3, "롯데택배", "1234-5678")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("SHIPPING"))
            .andExpect(jsonPath("$.data.courier").value("롯데택배"));
        post(order, "deliver", "{\"version\":4}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("DELIVERED"))
            .andExpect(jsonPath("$.data.deliveredAt").exists())
            .andExpect(jsonPath("$.data.actions").isEmpty());

        assertThat(jdbc.queryForList("SELECT status FROM sales_order_status_history WHERE changed_by_account_id = ? ORDER BY id", String.class, staff.getId()))
            .containsExactly("READY", "SHIPPING", "DELIVERED");
    }

    @Test
    @DisplayName("직접 배달은 운송장 없이 배송 준비 완료에서 배송 완료. 상태가 맞지 않으면 409 ORDER_STATUS_CHANGE_NOT_ALLOWED, version 이 다르면 409 ORDER_MODIFIED")
    void directAndRejected() throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        em.clear();

        post(order, "deliver", "{\"version\":1}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_STATUS_CHANGE_NOT_ALLOWED"));
        post(order, "ready", "{\"version\":0,\"deliveryMethod\":\"DIRECT\"}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_MODIFIED"));
        post(order, "ready", "{\"version\":1,\"deliveryMethod\":\"DIRECT\"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.actions").value(contains("DELIVER", "CANCEL")));
        tracking(order, 2, "CJ대한통운", "684912345678")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_STATUS_CHANGE_NOT_ALLOWED"));
        post(order, "deliver", "{\"version\":2}").andExpect(status().isOk());
    }

    @Test
    @DisplayName("구매안전서비스 택배: 운송장을 처음 등록할 때 한 번만 포트원에 배송 정보를 보낸다")
    void escrowParcel() throws Exception {
        SalesOrder order = escrowOrder();

        post(order, "ready", "{\"version\":%d,\"deliveryMethod\":\"PARCEL\"}".formatted(order.getVersion())).andExpect(status().isOk());
        tracking(order, order.getVersion() + 1, "CJ대한통운", "684912345678").andExpect(status().isOk());
        tracking(order, order.getVersion() + 2, "롯데택배", "1234-5678").andExpect(status().isOk());

        ArgumentCaptor<PaymentGateway.Delivery> delivery = ArgumentCaptor.forClass(PaymentGateway.Delivery.class);
        verify(paymentGateway).registerDelivery(eq(order.getPortonePaymentId()), delivery.capture());
        assertThat(delivery.getValue().courier()).isEqualTo("CJ대한통운");
        assertThat(delivery.getValue().invoiceNumber()).isEqualTo("684912345678");
    }

    @Test
    @DisplayName("구매안전서비스 직접 배달: 배송 완료 때 주문 번호로 보낸다")
    void escrowDirect() throws Exception {
        SalesOrder order = escrowOrder();
        int version = order.getVersion();
        post(order, "ready", "{\"version\":%d,\"deliveryMethod\":\"DIRECT\"}".formatted(version)).andExpect(status().isOk());
        post(order, "deliver", "{\"version\":%d}".formatted(version + 1)).andExpect(status().isOk());

        ArgumentCaptor<PaymentGateway.Delivery> delivery = ArgumentCaptor.forClass(PaymentGateway.Delivery.class);
        verify(paymentGateway).registerDelivery(anyString(), delivery.capture());
        assertThat(delivery.getValue().courier()).isNull();
        assertThat(delivery.getValue().invoiceNumber()).isEqualTo(order.getOrderNo());
    }

    @Test
    @DisplayName("구매안전서비스 배송 정보를 포트원이 받지 않으면 502 PAYMENT_GATEWAY_ERROR")
    void escrowDeliveryFailed() throws Exception {
        SalesOrder order = escrowOrder();
        int version = order.getVersion();
        post(order, "ready", "{\"version\":%d,\"deliveryMethod\":\"DIRECT\"}".formatted(version)).andExpect(status().isOk());
        willThrow(new PaymentGatewayException("연결 안 됨")).given(paymentGateway).registerDelivery(anyString(), any());

        post(order, "deliver", "{\"version\":%d}".formatted(version + 1))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_ERROR"));
    }

    @Test
    @DisplayName("견적 주문은 택배로 배송 준비 완료할 수 없고, 운송장 번호는 숫자와 - 만 받는다")
    void estimateParcelAndValidation() throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        em.flush();
        jdbc.update("""
            INSERT INTO estimate_request (customer_account_id, staff_account_id, status, business_type, zip_code, address, address_detail, region_sido,
              store_state, store_area, kitchen_area, gas_type, requirement, floor, has_elevator, custom_agreed_at, created_at, updated_at)
            VALUES (?, ?, 'ORDERED', 'KOREAN', '12773', '경기 광주시', '1층', '경기', 'NEW', 25.0, 6.5, 'LNG', '4구 레인지', '1', FALSE, NOW(), NOW(), NOW())
            """, kim.getId(), staff.getId());
        Long requestId = jdbc.queryForObject("SELECT MAX(id) FROM estimate_request", Long.class);
        jdbc.update("UPDATE sales_order SET estimate_request_id = ? WHERE id = ?", requestId, order.getId());
        em.clear();

        post(order, "ready", "{\"version\":1,\"deliveryMethod\":\"PARCEL\"}")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_STATUS_CHANGE_NOT_ALLOWED"));
        post(order, "ready", "{\"version\":1,\"deliveryMethod\":\"DIRECT\"}").andExpect(status().isOk());
        tracking(order, 2, "CJ대한통운", "abc")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("trackingNo"))
            .andExpect(jsonPath("$.errors[0].message").value("운송장 번호를 숫자로 입력해 주세요."));
    }

    @Test
    @DisplayName("환불 대기: 직원이 이체할 환불만 오래된 순으로 계좌를 풀어 준다. 선택 환불 완료는 이체 대기만 끝내고 끝난 줄·카드 환불은 건너뛴다")
    void pendingRefunds() throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        SalesOrderRefund first = refundRepository.save(SalesOrderRefund.transfer(order, null, 10_000, RefundAccount.of(Bank.KOOKMIN, "111", "김주방")));
        SalesOrderRefund second = refundRepository.save(SalesOrderRefund.transfer(order, null, 20_000, RefundAccount.of(Bank.SHINHAN, "222", "김주방")));
        SalesOrderRefund card = refundRepository.save(SalesOrderRefund.portOnePending(order, null, 30_000, "cancel-1"));
        em.flush();

        mvc.perform(get("/api/v1/admin/order/refund").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(first.getId().intValue(), second.getId().intValue())))
            .andExpect(jsonPath("$.data.content[0].kind").value("CANCEL"))
            .andExpect(jsonPath("$.data.content[0].orderNo").value(order.getOrderNo()))
            .andExpect(jsonPath("$.data.content[0].bankCode").value("KOOKMIN"))
            .andExpect(jsonPath("$.data.content[0].accountNo").value("111"));
        mvc.perform(get("/api/v1/admin/order/refund/pending-count").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.count").value(2));

        jdbc.update("UPDATE sales_order_refund SET created_at = ? WHERE id IN (?, ?)",
            LocalDateTime.now(), first.getId(), second.getId());
        expectPages("/refund", first.getId(), second.getId());

        completeRefunds(first.getId(), card.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.completed").value(1))
            .andExpect(jsonPath("$.data.skipped").value(contains(card.getId().intValue())));
        completeRefunds(first.getId(), second.getId())
            .andExpect(jsonPath("$.data.completed").value(1))
            .andExpect(jsonPath("$.data.skipped").value(contains(first.getId().intValue())));
        em.flush();

        assertThat(jdbc.queryForList("SELECT CONCAT(status, ':', COALESCE(completed_source, '-'), ':', COALESCE(refund_holder, '-')) FROM sales_order_refund ORDER BY id", String.class))
            .containsExactly("DONE:STAFF:-", "DONE:STAFF:-", "PENDING:-:-");
        assertThat(jdbc.queryForObject("SELECT completed_by_account_id FROM sales_order_refund WHERE id = ?", Long.class, first.getId())).isEqualTo(staff.getId());
    }

    @ParameterizedTest(name = "{0} {1} = {2}")
    @MethodSource("bodyCases")
    @DisplayName("배송 준비·운송장·배송 완료·환불 완료 요청의 칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void validation(String action, String field, String json, String message) throws Exception {
        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        String base = switch (action) {
            case "ready" -> "{\"version\":1,\"deliveryMethod\":\"DIRECT\"}";
            case "tracking" -> "{\"version\":1,\"courier\":\"CJ대한통운\",\"trackingNo\":\"684912345678\"}";
            case "deliver" -> "{\"version\":1}";
            default -> "{\"refundIds\":[1]}";
        };
        String body = CartOrderControllerTest.withField(base, field, json);
        ResultActions result = switch (action) {
            case "tracking" -> mvc.perform(put("/api/v1/admin/order/" + order.getId() + "/tracking")
                .cookie(accessToken(staff))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
            case "refund" -> post("/api/v1/admin/order/refund/complete", body);
            default -> post(order, action, body);
        };

        CartOrderControllerTest.expectFieldError(result, field, message);
    }

    /** 문구가 null 이면 기본 문구라 칸만 본다 */
    static Stream<Arguments> bodyCases() {
        String ids101 = IntStream.rangeClosed(1, 101).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        return Stream.of(
            Arguments.of("ready", "version", "null", null),
            Arguments.of("ready", "deliveryMethod", "null", "배송 방법을 골라 주세요."),
            Arguments.of("tracking", "version", "null", null),
            Arguments.of("tracking", "courier", "\" \"", "택배사를 골라 주세요."),
            Arguments.of("tracking", "courier", "\"%s\"".formatted("가".repeat(21)), "택배사를 골라 주세요."),
            Arguments.of("tracking", "trackingNo", "null", "운송장 번호를 숫자로 입력해 주세요."),
            Arguments.of("tracking", "trackingNo", "\"abc\"", "운송장 번호를 숫자로 입력해 주세요."),
            Arguments.of("tracking", "trackingNo", "\"%s\"".formatted("1".repeat(31)), "운송장 번호를 숫자로 입력해 주세요."),
            Arguments.of("deliver", "version", "null", null),
            Arguments.of("refund", "refundIds", "[]", "환불 완료할 건을 골라 주세요."),
            Arguments.of("refund", "refundIds", "null", "환불 완료할 건을 골라 주세요."),
            Arguments.of("refund", "refundIds", ids101, "한 번에 100건까지 고를 수 있습니다."),
            Arguments.of("refund", "refundIds[0]", "[null]", null));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("searchCases")
    @DisplayName("목록 조건이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void searchValidation(String query, String field, String message) throws Exception {
        CartOrderControllerTest.expectFieldError(search(query), field, message);
    }

    static Stream<Arguments> searchCases() {
        return Stream.of(
            Arguments.of("status=NOPE", "status", "값이 올바르지 않습니다."),
            Arguments.of("status=PAID&from=2026-02-31", "from", "값이 올바르지 않습니다."),
            Arguments.of("status=PAID&to=어제", "to", "값이 올바르지 않습니다."),
            Arguments.of("status=PAID&from=2026-12-02&to=2026-12-01", "periodValid", "주문 기간의 시작일이 끝날보다 늦습니다."),
            Arguments.of("keyword=a", "status", "탭을 골라 주세요."),
            Arguments.of("status=PAYMENT_PENDING", "visibleStatus", "탭을 골라 주세요."),
            Arguments.of("status=PAID&keyword=" + "1".repeat(21), "keyword", "검색어는 20자 이하입니다."));
    }

    @Test
    @DisplayName("검색어 20자, 택배사 20자, 운송장 번호 30자, 환불 완료 100건은 받는다")
    void boundary() throws Exception {
        search("status=PAID&keyword=" + "1".repeat(20)).andExpect(status().isOk());

        SalesOrder order = paidOrder("김주방", "홍길동", LocalDateTime.now());
        em.clear();
        post(order, "ready", "{\"version\":1,\"deliveryMethod\":\"PARCEL\"}").andExpect(status().isOk());
        tracking(order, 2, "가".repeat(20), "1".repeat(30))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.trackingNo").value("1".repeat(30)));

        String ids100 = IntStream.rangeClosed(1, 100).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        post("/api/v1/admin/order/refund/complete", "{\"refundIds\":" + ids100 + "}").andExpect(status().isOk());
    }

    private ResultActions completeRefunds(Long... ids) throws Exception {
        String body = "{\"refundIds\":[" + String.join(",", Arrays.stream(ids).map(String::valueOf).toList()) + "]}";
        return post("/api/v1/admin/order/refund/complete", body);
    }

    private ResultActions post(String url, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(url).cookie(accessToken(staff)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions post(SalesOrder order, String action, String body) throws Exception {
        return post("/api/v1/admin/order/" + order.getId() + "/" + action, body);
    }

    private ResultActions tracking(SalesOrder order, int version, String courier, String trackingNo) throws Exception {
        return mvc.perform(put("/api/v1/admin/order/" + order.getId() + "/tracking")
            .cookie(accessToken(staff))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":%d,\"courier\":\"%s\",\"trackingNo\":\"%s\"}".formatted(version, courier, trackingNo)));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/order?" + query).cookie(accessToken(staff)));
    }

    private SalesOrder escrowOrder() {
        SalesOrder order = newOrder("김주방", "홍길동", PaymentMethod.VIRTUAL_ACCOUNT);
        order.useEscrow();
        order.pay("20261214-%04d".formatted(seq), LocalDateTime.now());
        em.flush();
        em.clear();
        return order;
    }

    private SalesOrder paidOrder(String ordererName, String recipientName, LocalDateTime createdAt) {
        SalesOrder order = newOrder(ordererName, recipientName);
        order.pay("20261214-%04d".formatted(seq), createdAt);
        em.flush();
        jdbc.update("UPDATE sales_order SET created_at = ?, orderer_name = ? WHERE id = ?", createdAt, ordererName, order.getId());
        em.refresh(order);
        return order;
    }

    private SalesOrder newOrder(String ordererName, String recipientName) {
        return newOrder(ordererName, recipientName, PaymentMethod.CARD);
    }

    private SalesOrder newOrder(String ordererName, String recipientName, PaymentMethod method) {
        SalesOrder order = orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            null,
            Recipient.of(recipientName, "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            1_800_000,
            method,
            "pay-" + (++seq),
            LocalDateTime.now().plusMinutes(10)));
        itemRepository.save(SalesOrderItem.catalog(order, 1, fridge, 1));
        return order;
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=PAID", "/1", "/paid-count", "/refund", "/refund/pending-count"})
    @DisplayName("로그인하지 않으면 조회할 수 없다")
    void anonymousRead(String path) throws Exception {
        mvc.perform(get("/api/v1/admin/order" + path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/1", "/paid-count", "/refund", "/refund/pending-count"})
    @DisplayName("고객은 관리 화면을 조회할 수 없다")
    void customerRead(String path) throws Exception {
        mvc.perform(get("/api/v1/admin/order" + path).cookie(accessToken(kim)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("주문일은 시작일 자정부터 종료일 마지막 초까지 포함한다")
    void orderDay() throws Exception {
        LocalDateTime start = LocalDateTime.of(2026, 12, 1, 0, 0);
        paidOrder("전날", "받음", start.minusSeconds(1));
        SalesOrder first = paidOrder("시작", "받음", start);
        SalesOrder last = paidOrder("마지막", "받음", start.plusDays(1).minusSeconds(1));
        paidOrder("다음날", "받음", start.plusDays(1));

        search("status=PAID&from=2026-12-01&to=2026-12-01")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(last.getId().intValue(), first.getId().intValue())))
            .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"이름", "주문 번호", "번호 일부"})
    @DisplayName("다른 상태의 주문이나 번호 일부만 맞는 주문은 검색 결과와 건수에서 빠진다")
    void excludedKeyword(String kind) throws Exception {
        SalesOrder order = paidOrder("김주방", "받음", LocalDateTime.now());
        String keyword = order.getOrderNo();
        if ("번호 일부".equals(kind)) {
            keyword = keyword.substring(0, 8);
        } else {
            order.ready(DeliveryMethod.DIRECT);
            em.flush();
            if ("이름".equals(kind)) {
                keyword = order.getOrdererName();
            }
        }

        mvc.perform(get("/api/v1/admin/order?status=PAID").param("keyword", keyword).cookie(accessToken(staff)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").isEmpty())
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"%", "_"})
    @DisplayName("이름에 검색 기호가 그대로 들어간 주문만 찾는다")
    void literalKeyword(String keyword) throws Exception {
        SalesOrder match = paidOrder("김" + keyword + "방", "받음", LocalDateTime.now());
        paidOrder("김주방", "받음", LocalDateTime.now());

        mvc.perform(get("/api/v1/admin/order?status=PAID").param("keyword", keyword).cookie(accessToken(staff)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(match.getId().intValue())))
            .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    @DisplayName("같은 시각에 주문하면 번호가 큰 주문부터 한 쪽에 하나씩 나온다")
    void tiedPages() throws Exception {
        LocalDateTime at = LocalDateTime.of(2026, 12, 1, 10, 0);
        SalesOrder first = paidOrder("김주방", "받음", at);
        SalesOrder second = paidOrder("이식당", "받음", at);
        paidOrder("최가게", "받음", at).ready(DeliveryMethod.DIRECT);
        em.flush();

        expectPages("?status=PAID", second.getId(), first.getId());
    }

    private void expectPages(String path, Long first, Long second) throws Exception {
        for (int page = 1; page <= 3; page++) {
            ResultActions result = mvc.perform(get("/api/v1/admin/order" + path)
                    .param("size", "1").param("page", String.valueOf(page)).cookie(accessToken(staff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2));
            if (page == 3) {
                result.andExpect(jsonPath("$.data.content").isEmpty());
            } else {
                result.andExpect(jsonPath("$.data.content[*].id").value(contains((page == 1 ? first : second).intValue())));
            }
        }
    }
}
