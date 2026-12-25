package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.payment.PaymentCancelFailureLogger;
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
import com.swkitchen.order.domain.SalesOrderRefund;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRefundRepository;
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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
@TestPropertySource(properties = "portone.webhook-secret=" + PaymentWebhookControllerTest.SECRET)
class PaymentWebhookControllerTest {

    static final String SECRET = "whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw";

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
    SalesOrderItemRepository orderItemRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    SalesOrderRefundRepository refundRepository;

    SalesOrder order;

    // 파일에 쓰는 것은 logback-spring.xml 설정이라, 이 로거로 기록이 나가는지만 본다
    Logger logger = (Logger) LoggerFactory.getLogger(PaymentCancelFailureLogger.class);
    ListAppender<ILoggingEvent> recorded = new ListAppender<>();

    @BeforeEach
    void attach() {
        recorded.start();
        logger.addAppender(recorded);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(recorded);
    }

    @BeforeEach
    void setUp() {
        Account kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "냉장고", "UR", 1));
        Product fridge = productRepository.save(Product.create(mid, "업소용 냉장고 45박스", SalesType.NEW, "대성", "국산", "냉장고", "RFUR-00001"));
        ProductOption option = optionRepository.save(ProductOption.create(
            fridge,
            null,
            new Dimensions(1260, 800, 1900),
            Price.of(1_800_000, DiscountType.NONE, null),
            null,
            "products/a.jpg"));
        order = orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            null,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            1_800_000,
            PaymentMethod.CARD,
            "ord_webhook",
            LocalDateTime.now().plusMinutes(10)));
        orderItemRepository.save(SalesOrderItem.catalog(order, 1, option, 1));
        em.flush();
    }

    @ParameterizedTest
    @EnumSource(value = PaymentGateway.CancelStatus.class, names = {"SUCCEEDED", "REQUESTED"})
    @DisplayName("이미 취소가 끝났거나 진행 중이면 자동 취소를 요청하지 않는다")
    void alreadyCancelled(PaymentGateway.CancelStatus status) throws Exception {
        order.expire();
        em.flush();
        given(paymentGateway.fetch("ord_webhook")).willReturn(new PaymentGateway.Payment(
            PaymentGateway.Status.PAID, 1_800_000, null, cancelledPayment(status).cancellations()));
        webhook(event("Transaction.Paid", "ord_webhook"), true).andExpect(status().isOk());
        verify(paymentGateway, never()).cancel("ord_webhook", 1_800_000, "결제 시간이 지남");
        assertThat(recorded.list).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = PaymentGateway.CancelStatus.class, names = {"SUCCEEDED", "REQUESTED"})
    @DisplayName("자동 취소가 처리 중일 때만 즉시 확인 기록을 남긴다")
    void automaticCancellationSucceeded(PaymentGateway.CancelStatus initial) throws Exception {
        order.expire();
        em.flush();
        given(paymentGateway.cancel("ord_webhook", 1_800_000, "결제 시간이 지남"))
            .willReturn(new PaymentGateway.Cancellation("cancel-1", initial));
        PaymentGateway.Payment paid = new PaymentGateway.Payment(PaymentGateway.Status.PAID, 1_800_000, null, List.of());
        given(paymentGateway.fetch("ord_webhook")).willReturn(paid);
        webhook(event("Transaction.Paid", "ord_webhook"), true).andExpect(status().isOk());
        verify(paymentGateway).cancel("ord_webhook", 1_800_000, "결제 시간이 지남");
        if (initial == PaymentGateway.CancelStatus.REQUESTED) {
            assertThat(recorded.list).extracting(ILoggingEvent::getFormattedMessage).singleElement()
                .satisfies(message -> assertThat(message).contains("paymentId=ord_webhook", "cancellationId=cancel-1", "처리 중이라 포트원에서 결과 확인 필요"));
        } else {
            assertThat(recorded.list).isEmpty();
        }
    }

    @Test
    @DisplayName("서명이 맞는 결제 완료 웹훅이면 결제 확인과 같은 처리로 결제 완료가 된다")
    void paid() throws Exception {
        given(paymentGateway.fetch("ord_webhook")).willReturn(new PaymentGateway.Payment(PaymentGateway.Status.PAID, 1_800_000, null, List.of()));

        webhook(event("Transaction.Paid", "ord_webhook"), true).andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAID");
    }

    @Test
    @DisplayName("서명이 틀리면 401 이고 주문을 건드리지 않는다")
    void badSignature() throws Exception {
        webhook(event("Transaction.Paid", "ord_webhook"), false).andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAYMENT_PENDING");
    }

    @Test
    @DisplayName("결제 업체를 부르지 못하면 502 로 답해 포트원이 다시 보내게 한다")
    void gatewayDown() throws Exception {
        given(paymentGateway.fetch("ord_webhook")).willThrow(new PaymentGatewayException("연결 안 됨"));

        webhook(event("Transaction.Paid", "ord_webhook"), true).andExpect(status().isBadGateway());
    }

    @Test
    @DisplayName("결제가 끝나지 않았거나 우리 주문이 아니거나 모르는 알림 종류면 200 으로 넘긴다 (다시 받아도 결과가 같다)")
    void ignoredEvents() throws Exception {
        given(paymentGateway.fetch("ord_webhook")).willReturn(new PaymentGateway.Payment(PaymentGateway.Status.NOT_PAID, 0, null, List.of()));
        given(paymentGateway.fetch("ord_unknown")).willReturn(new PaymentGateway.Payment(PaymentGateway.Status.PAID, 1, null, List.of()));

        webhook(event("Transaction.Ready", "ord_webhook"), true).andExpect(status().isOk());
        webhook(event("Transaction.Paid", "ord_unknown"), true).andExpect(status().isOk());
        webhook("{\"type\":\"BillingKey.Issued\",\"data\":{\"billingKey\":\"x\"}}", true).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAYMENT_PENDING");
    }

    @Test
    @DisplayName("처리 중이던 카드 환불은 취소 완료 웹훅이 오면 포트원 쪽 환불 완료가 된다")
    void cardRefundSucceeded() throws Exception {
        canceledWithPendingRefund();
        given(paymentGateway.fetch("ord_webhook")).willReturn(cancelledPayment(PaymentGateway.CancelStatus.SUCCEEDED));

        webhook(event("Transaction.Cancelled", "ord_webhook"), true).andExpect(status().isOk());
        em.flush();

        Map<String, Object> refund = jdbc.queryForMap("SELECT status, completed_source, completed_at FROM sales_order_refund");
        assertThat(refund).containsEntry("status", "DONE").containsEntry("completed_source", "PORTONE");
        assertThat(refund.get("completed_at")).isNotNull();
        assertThat(recorded.list).isEmpty();
    }

    @Test
    @DisplayName("처리 중이던 구매안전서비스 환불도 취소 완료 웹훅이 오면 포트원 쪽 환불 완료가 된다")
    void escrowRefundSucceeded() throws Exception {
        jdbc.update("UPDATE sales_order SET payment_method = 'VIRTUAL_ACCOUNT', escrow = TRUE WHERE id = ?", order.getId());
        em.refresh(order);
        canceledWithPendingRefund();
        given(paymentGateway.fetch("ord_webhook")).willReturn(cancelledPayment(PaymentGateway.CancelStatus.SUCCEEDED));

        webhook(event("Transaction.Cancelled", "ord_webhook"), true).andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForMap("SELECT method, status, completed_source FROM sales_order_refund"))
            .containsEntry("method", "ESCROW")
            .containsEntry("status", "DONE")
            .containsEntry("completed_source", "PORTONE");
    }

    @Test
    @DisplayName("처리 중이던 카드 취소가 실패로 끝나면 환불 대기로 두고 결제 취소 실패 기록에 남긴다")
    void cardRefundFailed() throws Exception {
        canceledWithPendingRefund();
        given(paymentGateway.fetch("ord_webhook")).willReturn(cancelledPayment(PaymentGateway.CancelStatus.FAILED));

        webhook(event("Transaction.Cancelled", "ord_webhook"), true).andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order_refund", String.class)).isEqualTo("PENDING");
        assertThat(recorded.list)
            .extracting(ILoggingEvent::getFormattedMessage)
            .singleElement()
            .satisfies(message -> assertThat(message).contains("paymentId=ord_webhook").contains("cancellationId=cancel-1"));
    }

    @Test
    @DisplayName("아직 처리 중이면 환불 대기 그대로 두고 기록도 남기지 않는다")
    void cardRefundStillRequested() throws Exception {
        canceledWithPendingRefund();
        given(paymentGateway.fetch("ord_webhook")).willReturn(cancelledPayment(PaymentGateway.CancelStatus.REQUESTED));

        webhook(event("Transaction.Cancelled", "ord_webhook"), true).andExpect(status().isOk());
        em.flush();

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order_refund", String.class)).isEqualTo("PENDING");
        assertThat(recorded.list).isEmpty();
    }

    /** 결제한 뒤 고객이 취소했고, 포트원이 취소를 처리 중이라고 답한 주문 */
    private void canceledWithPendingRefund() {
        LocalDateTime now = LocalDateTime.now();
        order.pay("20261214-0001", now);
        order.cancel(null, null, now);
        refundRepository.save(SalesOrderRefund.portOnePending(order, null, 1_800_000, "cancel-1"));
        em.flush();
    }

    private static PaymentGateway.Payment cancelledPayment(PaymentGateway.CancelStatus cancelStatus) {
        return new PaymentGateway.Payment(
            PaymentGateway.Status.NOT_PAID,
            1_800_000,
            null,
            List.of(new PaymentGateway.Cancellation("cancel-1", cancelStatus)));
    }

    private ResultActions webhook(String body, boolean validSignature) throws Exception {
        String id = "msg_test";
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = validSignature ? sign(id + "." + timestamp + "." + body) : "v1,AAAA";
        return mvc.perform(post("/api/v1/portone/webhook")
            .contentType(MediaType.APPLICATION_JSON)
            .header("webhook-id", id)
            .header("webhook-timestamp", timestamp)
            .header("webhook-signature", signature)
            .content(body));
    }

    private static String event(String type, String paymentId) {
        return "{\"type\":\"%s\",\"timestamp\":\"2026-12-11T10:00:00Z\",\"data\":{\"storeId\":\"store-1\",\"paymentId\":\"%s\",\"transactionId\":\"tx-1\"}}"
            .formatted(type, paymentId);
    }

    private static String sign(String content) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(SECRET.substring("whsec_".length())), "HmacSHA256"));
        return "v1," + Base64.getEncoder().encodeToString(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
    }
}
