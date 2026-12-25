package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.repository.CartItemRepository;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.payment.PaymentGateway;
import com.swkitchen.common.payment.PaymentGatewayException;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.common.security.JwtProvider;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

/** 결제 업체는 가짜로 바꿔 끼우고, 업체가 이렇게 답하면 주문이 어떻게 되는지 확인한다 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class PaymentConfirmControllerTest {

    static final String TODAY = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);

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
    CartRepository cartRepository;

    @Autowired
    CartItemRepository cartItemRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    ProductOption fridge;   // 신제품 1,800,000원
    ProductOption usedIce;  // 중고품 890,000원, 재고 1

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        identityRepository.save(AccountIdentity.create(kim, CryptoUtil.sha256("ci-kim"), LocalDate.of(1990, 5, 12), Gender.M, "01099998888", false, LocalDateTime.now()));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "냉장고", "UR", 1));
        Product newFridge = productRepository.save(Product.create(mid, "업소용 냉장고 45박스", SalesType.NEW, "대성", "국산", "냉장고", "RFUR-00001"));
        Product ice = productRepository.save(Product.create(mid, "제빙기 50kg", SalesType.USED, "라셀르", "국산", "제빙기", "RFUR-00002"));
        fridge = optionRepository.save(ProductOption.create(
            newFridge,
            null,
            new Dimensions(1260, 800, 1900),
            Price.of(2_000_000, DiscountType.AMOUNT, 200_000),
            null,
            "products/a.jpg"));
        usedIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(890_000, DiscountType.NONE, null),
            1,
            "products/b.jpg"));
        Cart cart = cartRepository.save(Cart.forMember(kim, LocalDateTime.now()));
        cartItemRepository.save(CartItem.create(cart, fridge, 1, LocalDateTime.now()));
        cartItemRepository.save(CartItem.create(cart, usedIce, 1, LocalDateTime.now().plusSeconds(1)));
        em.flush();
    }

    @ParameterizedTest
    @CsvSource({
        "VIRTUAL_ACCOUNT,PaymentMethodCard,CARD,false,false",
        "VIRTUAL_ACCOUNT,PaymentMethodEasyPay,CARD,true,false",
        "CARD,PaymentMethodVirtualAccount,VIRTUAL_ACCOUNT,false,true",
        "VIRTUAL_ACCOUNT,PaymentMethodVirtualAccount,VIRTUAL_ACCOUNT,true,false",
        "VIRTUAL_ACCOUNT,other,VIRTUAL_ACCOUNT,false,false",
        "VIRTUAL_ACCOUNT,,VIRTUAL_ACCOUNT,false,false"
    })
    @DisplayName("결제 완료는 실제 결제 수단과 구매안전서비스를 반영한다")
    void actualPayment(String requested, String type, String expected, boolean escrow, boolean actual) throws Exception {
        Order order = createOrder(requested, null);
        em.flush();
        jdbc.update("UPDATE sales_order SET escrow = ?", escrow);
        em.clear();
        given(paymentGateway.fetch(order.paymentId())).willReturn(
            new PaymentGateway.Payment(PaymentGateway.Status.PAID, 2_690_000, null, List.of(), actual, type));
        confirm(order.id()).andExpect(status().isOk());
        em.flush();
        assertThat(jdbc.queryForObject("SELECT payment_method FROM sales_order", String.class)).isEqualTo(expected);
        assertThat(jdbc.queryForObject("SELECT escrow FROM sales_order", Boolean.class)).isEqualTo(actual);
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAID");
    }

    @ParameterizedTest
    @CsvSource({"CARD,false", "VIRTUAL_ACCOUNT,false", "VIRTUAL_ACCOUNT,true"})
    @DisplayName("카드 주문이나 입금 기한 차이·누락에도 계좌를 닫지 않는다")
    void accountTerms(String method, boolean missing) throws Exception {
        Order order = createOrder(method, null);
        LocalDateTime due = issued(false).virtualAccount().dueAt();
        if (method.equals("VIRTUAL_ACCOUNT")) {
            due = missing ? null : due.minusSeconds(1);
        }
        given(paymentGateway.fetch(order.paymentId())).willReturn(new PaymentGateway.Payment(
            PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED, 2_690_000,
            new PaymentGateway.VirtualAccount("국민은행", "12345678901234", "성원종합주방", due), List.of()));
        confirm(order.id()).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("AWAITING_DEPOSIT"));
        em.flush();
        verify(paymentGateway, never()).closeVirtualAccount(order.paymentId());
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("AWAITING_DEPOSIT");
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("결제 완료·금액 같음: 결제 완료가 되고 주문 번호를 매기고, 중고품은 판매로 넘기고, 장바구니에서 빼고, 배송지를 저장한다")
    void paid() throws Exception {
        Order order = createOrder("CARD", "{\"label\":\"광주점\",\"asDefault\":false}");
        given(paymentGateway.fetch(order.paymentId())).willReturn(paid(2_690_000));

        confirm(order.id())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PAID"))
            .andExpect(jsonPath("$.data.orderNo").value(TODAY + "-0001"))
            .andExpect(jsonPath("$.data.orderType").value("CART"))
            .andExpect(jsonPath("$.data.items.length()").value(2))
            .andExpect(jsonPath("$.data.cancelable").value(true))
            .andExpect(jsonPath("$.data.claimable").value(false));
        em.flush();

        assertThat(jdbc.queryForMap("SELECT stock_qty, reserved_qty FROM product_option WHERE id = ?", usedIce.getId()))
            .containsEntry("stock_qty", 0)
            .containsEntry("reserved_qty", 0);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT label FROM delivery_address", String.class)).isEqualTo("광주점");
        assertThat(jdbc.queryForList("SELECT status FROM sales_order_status_history", String.class)).containsExactly("PAID");
    }

    @Test
    @DisplayName("두 번째로 온 확인(웹훅과 겹침)은 아무것도 바꾸지 않고 200 이다. 재고는 한 번만 빠진다")
    void secondConfirmDoesNothing() throws Exception {
        Order order = createOrder("CARD", null);
        given(paymentGateway.fetch(order.paymentId())).willReturn(paid(2_690_000));
        confirm(order.id()).andExpect(status().isOk());

        confirm(order.id()).andExpect(status().isOk()).andExpect(jsonPath("$.data.orderNo").value(TODAY + "-0001"));
        em.flush();

        assertThat(jdbc.queryForObject("SELECT stock_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_status_history", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("결제 금액이 다르면 결제를 취소하고 주문은 시간 지남, 잡아 둔 수량을 되돌린다. 409 PAYMENT_AMOUNT_MISMATCH")
    void amountMismatch() throws Exception {
        Order order = createOrder("CARD", null);
        given(paymentGateway.cancel(eq(order.paymentId()), eq(100L), anyString()))
            .willReturn(new PaymentGateway.Cancellation("cancel", PaymentGateway.CancelStatus.SUCCEEDED));
        given(paymentGateway.fetch(order.paymentId())).willReturn(paid(100));

        confirm(order.id())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));
        em.flush();

        verify(paymentGateway).cancel(eq(order.paymentId()), eq(100L), anyString());
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isZero();
    }

    @Test
    @DisplayName("시간이 지난 주문에 결제가 들어오면 결제를 취소하고 409 ORDER_PAYMENT_EXPIRED")
    void paidAfterExpiry() throws Exception {
        Order order = createOrder("CARD", null);
        jdbc.update("UPDATE sales_order SET status = 'EXPIRED'");
        em.clear();
        given(paymentGateway.cancel(eq(order.paymentId()), eq(2_690_000L), anyString()))
            .willReturn(new PaymentGateway.Cancellation("cancel", PaymentGateway.CancelStatus.SUCCEEDED));
        given(paymentGateway.fetch(order.paymentId())).willReturn(paid(2_690_000));

        confirm(order.id())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_PAYMENT_EXPIRED"));
        verify(paymentGateway).cancel(eq(order.paymentId()), eq(2_690_000L), anyString());
    }

    @Test
    @DisplayName("가상계좌 발급: 주문 번호를 매기고 계좌와 입금 기한을 적어 입금 대기가 된다. 입금하면 같은 번호로 결제 완료가 된다")
    void virtualAccount() throws Exception {
        Order order = createOrder("VIRTUAL_ACCOUNT", null);
        given(paymentGateway.fetch(order.paymentId())).willReturn(new PaymentGateway.Payment(
            PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED,
            2_690_000,
            new PaymentGateway.VirtualAccount("국민은행", "12345678901234", "성원종합주방", LocalDateTime.now().withHour(23).withMinute(59).withSecond(59).withNano(0)),
            List.of()));

        confirm(order.id())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("AWAITING_DEPOSIT"))
            .andExpect(jsonPath("$.data.orderNo").value(TODAY + "-0001"))
            .andExpect(jsonPath("$.data.virtualAccount.bankName").value("국민은행"))
            .andExpect(jsonPath("$.data.virtualAccount.dueAt").value(startsWith(LocalDate.now() + "T23:59:59")));
        em.flush();
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(1);

        given(paymentGateway.fetch(order.paymentId())).willReturn(paid(2_690_000));
        confirm(order.id())
            .andExpect(jsonPath("$.data.status").value("PAID"))
            .andExpect(jsonPath("$.data.orderNo").value(TODAY + "-0001"))
            .andExpect(jsonPath("$.data.virtualAccount.dueAt").doesNotExist())
            // 진행 단계 막대: 입금 대기 → 결제 완료가 일시와 함께 순서대로
            .andExpect(jsonPath("$.data.steps[*].status").value(contains("AWAITING_DEPOSIT", "PAID")))
            .andExpect(jsonPath("$.data.steps[0].createdAt").exists());
    }

    @Test
    @DisplayName("구매안전서비스를 골랐는데 일반 계좌가 발급되면 그 계좌를 닫고 주문을 시간 지남으로 바꾼다. 400 PAYMENT_NOT_COMPLETED")
    void escrowMismatch() throws Exception {
        Order order = createOrder("VIRTUAL_ACCOUNT", null);
        em.flush();
        jdbc.update("UPDATE sales_order SET escrow = TRUE");
        em.clear();
        given(paymentGateway.fetch(order.paymentId())).willReturn(issued(false));

        confirm(order.id())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("PAYMENT_NOT_COMPLETED"));
        em.flush();

        verify(paymentGateway).closeVirtualAccount(order.paymentId());
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isZero();
    }

    @Test
    @DisplayName("구매안전서비스 계좌가 발급되면 입금 대기가 된다")
    void escrowIssued() throws Exception {
        Order order = createOrder("VIRTUAL_ACCOUNT", null);
        em.flush();
        jdbc.update("UPDATE sales_order SET escrow = TRUE");
        em.clear();
        given(paymentGateway.fetch(order.paymentId())).willReturn(issued(true));

        confirm(order.id())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("AWAITING_DEPOSIT"))
            .andExpect(jsonPath("$.data.escrow").value(true));
    }

    @Test
    @DisplayName("가상계좌 발급: 결제사가 예금주를 주지 않으면(KCP) 설정한 당사 이름을 예금주로 적는다")
    void virtualAccountWithoutHolder() throws Exception {
        Order order = createOrder("VIRTUAL_ACCOUNT", null);
        given(paymentGateway.fetch(order.paymentId())).willReturn(new PaymentGateway.Payment(
            PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED,
            2_690_000,
            new PaymentGateway.VirtualAccount("기업은행", "12345678901234", null, LocalDateTime.now().withHour(23).withMinute(59).withSecond(59).withNano(0)),
            List.of()));

        confirm(order.id())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.virtualAccount.holder").value("성원종합주방"));
    }

    @Test
    @DisplayName("결제가 끝나지 않았으면 400 PAYMENT_NOT_COMPLETED 이고 주문은 그대로다")
    void notPaid() throws Exception {
        Order order = createOrder("CARD", null);
        given(paymentGateway.fetch(order.paymentId())).willReturn(new PaymentGateway.Payment(PaymentGateway.Status.NOT_PAID, 0, null, List.of()));

        confirm(order.id())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("PAYMENT_NOT_COMPLETED"));
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAYMENT_PENDING");
    }

    @Test
    @DisplayName("결제 업체를 부르지 못하면 502 PAYMENT_GATEWAY_ERROR 이고 주문은 그대로다")
    void gatewayDown() throws Exception {
        Order order = createOrder("CARD", null);
        given(paymentGateway.fetch(order.paymentId())).willThrow(new PaymentGatewayException("연결 안 됨"));

        confirm(order.id())
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_ERROR"));
        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAYMENT_PENDING");
        verify(paymentGateway, never()).cancel(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("주문 번호는 그날 1씩 늘어난다")
    void orderNoSequence() throws Exception {
        Order first = createOrder("CARD", null);
        given(paymentGateway.fetch(first.paymentId())).willReturn(paid(2_690_000));
        confirm(first.id()).andExpect(jsonPath("$.data.orderNo").value(TODAY + "-0001"));

        Cart cart = cartRepository.findByAccountId(kim.getId()).orElseThrow();
        cartItemRepository.save(CartItem.create(cart, fridge, 1, LocalDateTime.now()));
        em.flush();
        Order second = createOrder("CARD", null, "[%d]".formatted(fridge.getId()), 1_800_000);
        given(paymentGateway.fetch(second.paymentId())).willReturn(paid(1_800_000));

        confirm(second.id()).andExpect(jsonPath("$.data.orderNo").value(TODAY + "-0002"));
    }

    @Test
    @DisplayName("다른 고객의 주문 결제 확인은 404 ORDER_NOT_FOUND")
    void otherCustomer() throws Exception {
        Order order = createOrder("CARD", null);
        Account lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));

        mvc.perform(post("/api/v1/order/" + order.id() + "/payment").cookie(accessToken(lee)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    private Order createOrder(String method, String saveAddress) throws Exception {
        return createOrder(method, saveAddress, "[%d, %d]".formatted(fridge.getId(), usedIce.getId()), 2_690_000);
    }

    private Order createOrder(String method, String saveAddress, String optionIds, long amount) throws Exception {
        String json = mvc.perform(post("/api/v1/order/cart")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"optionIds":%s,"expectedAmount":%d,"paymentMethod":"%s","recipientName":"홍길동","recipientPhone":"01012345678",
                     "zipCode":"12773","address":"경기 광주시 오포로 00","addressDetail":"1층","saveAddress":%s}
                    """.formatted(optionIds, amount, method, saveAddress))
                .cookie(accessToken(kim)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return new Order(((Number) JsonPath.read(json, "$.data.orderId")).longValue(), JsonPath.read(json, "$.data.paymentId"));
    }

    private ResultActions confirm(Long orderId) throws Exception {
        return mvc.perform(post("/api/v1/order/" + orderId + "/payment").cookie(accessToken(kim)));
    }

    private static PaymentGateway.Payment issued(boolean escrow) {
        return new PaymentGateway.Payment(
            PaymentGateway.Status.VIRTUAL_ACCOUNT_ISSUED,
            2_690_000,
            new PaymentGateway.VirtualAccount("국민은행", "12345678901234", "성원종합주방", LocalDateTime.now().withHour(23).withMinute(59).withSecond(59).withNano(0)),
            List.of(),
            escrow);
    }

    private static PaymentGateway.Payment paid(long amount) {
        return new PaymentGateway.Payment(PaymentGateway.Status.PAID, amount, null, List.of());
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    private record Order(Long id, String paymentId) {
    }
}
