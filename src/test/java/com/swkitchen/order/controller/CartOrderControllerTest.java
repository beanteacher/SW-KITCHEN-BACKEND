package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.repository.CartItemRepository;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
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
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class CartOrderControllerTest {

    static final LocalDateTime NOW = LocalDateTime.now();
    static final ObjectMapper JSON = new ObjectMapper();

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
        identityRepository.save(AccountIdentity.create(kim, CryptoUtil.sha256("ci-kim"), LocalDate.of(1990, 5, 12), Gender.M, "01099998888", false, NOW));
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
        Cart cart = cartRepository.save(Cart.forMember(kim, NOW));
        cartItemRepository.save(CartItem.create(cart, fridge, 2, NOW));
        cartItemRepository.save(CartItem.create(cart, usedIce, 1, NOW.plusSeconds(1)));
        em.flush();
    }

    @Test
    @DisplayName("[결제하기]: 결제 창이 열린 주문을 만들고 품목을 복사하고, 중고품은 잡아 둔다. 결제 창 값을 201 로 준다")
    void createCardOrder() throws Exception {
        order(kim, body("[%d, %d]".formatted(fridge.getId(), usedIce.getId()), 4_490_000, "CARD", null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.paymentId").value(matchesPattern("^ord[0-9a-f]{32}$")))
            .andExpect(jsonPath("$.data.orderName").value("업소용 냉장고 45박스 외 1건"))
            .andExpect(jsonPath("$.data.totalAmount").value(4_490_000))
            .andExpect(jsonPath("$.data.paymentMethod").value("CARD"))
            .andExpect(jsonPath("$.data.payDueAt").exists())
            .andExpect(jsonPath("$.data.virtualAccountDueAt").doesNotExist())
            .andExpect(jsonPath("$.data.customer.name").value("김주방"))
            .andExpect(jsonPath("$.data.customer.phone").value("01099998888"));

        assertThat(jdbc.queryForObject("SELECT status FROM sales_order", String.class)).isEqualTo("PAYMENT_PENDING");
        assertThat(jdbc.queryForObject("SELECT order_no FROM sales_order", String.class)).isNull();
        assertThat(jdbc.queryForList("SELECT item_name FROM sales_order_item ORDER BY line_no", String.class))
            .containsExactly("업소용 냉장고 45박스", "제빙기 50kg");
        assertThat(reserved(usedIce)).isEqualTo(1);
        assertThat(reserved(fridge)).isZero();
    }

    @Test
    @DisplayName("구매안전서비스는 계좌 입금일 때만 붙는다. 결제 창에 줄 품목은 수량을 곱하기 전 단가다")
    void escrow() throws Exception {
        String options = "[%d, %d]".formatted(fridge.getId(), usedIce.getId());

        order(kim, body(options, 4_490_000, "VIRTUAL_ACCOUNT", null).replace("{\"optionIds\"", "{\"escrow\":true,\"optionIds\""))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.escrow").value(true))
            .andExpect(jsonPath("$.data.products[*].name").value(contains("업소용 냉장고 45박스", "제빙기 50kg")))
            .andExpect(jsonPath("$.data.products[*].amount").value(contains(1_800_000, 890_000)))
            .andExpect(jsonPath("$.data.products[*].quantity").value(contains(2, 1)));
        em.flush();
        assertThat(jdbc.queryForObject("SELECT escrow FROM sales_order", Boolean.class)).isTrue();

        order(kim, body("[%d]".formatted(fridge.getId()), 3_600_000, "CARD", null).replace("{\"optionIds\"", "{\"escrow\":true,\"optionIds\""))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.escrow").value(false));
    }

    @Test
    @DisplayName("계좌 입금이면 입금 기한(장바구니 주문은 주문한 날 자정)을 함께 준다")
    void virtualAccountDueAt() throws Exception {
        order(kim, body("[%d]".formatted(fridge.getId()), 3_600_000, "VIRTUAL_ACCOUNT", null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.virtualAccountDueAt").value(startsWith(LocalDate.now() + "T23:59:59")));
    }

    @Test
    @DisplayName("고른 옵션만 주문한다. 장바구니에 없는 옵션은 건너뛰고, 하나도 없으면 400 ORDER_CART_EMPTY")
    void onlySelected() throws Exception {
        order(kim, body("[%d, 999999]".formatted(fridge.getId()), 3_600_000, "CARD", null)).andExpect(status().isCreated());
        assertThat(jdbc.queryForList("SELECT item_name FROM sales_order_item", String.class)).containsExactly("업소용 냉장고 45박스");

        order(kim, body("[999999]", 1, "CARD", null))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("ORDER_CART_EMPTY"));
    }

    @Test
    @DisplayName("화면이 본 합계와 지금 판매가 합계가 다르면 409 ORDER_AMOUNT_CHANGED 이고 주문을 만들지 않는다")
    void amountChanged() throws Exception {
        order(kim, body("[%d]".formatted(fridge.getId()), 4_000_000, "CARD", null))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_AMOUNT_CHANGED"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order", Integer.class)).isZero();
    }

    @Test
    @DisplayName("남은 수량이 0 이 된 중고품은 409 ORDER_ITEM_UNAVAILABLE 이고 그 줄(optionIds[1])과 제품명을 알린다")
    void unavailable() throws Exception {
        jdbc.update("UPDATE product_option SET reserved_qty = 1 WHERE id = ?", usedIce.getId());
        em.clear();

        order(kim, body("[%d, %d]".formatted(fridge.getId(), usedIce.getId()), 4_490_000, "CARD", null))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_ITEM_UNAVAILABLE"))
            .andExpect(jsonPath("$.errors[0].field").value("optionIds[1]"))
            .andExpect(jsonPath("$.errors[0].message").value("제빙기 50kg"));
    }

    @Test
    @DisplayName("담은 수량이 남은 수량보다 많으면 409 ORDER_STOCK_SHORT, 로그인 때 합쳐 99개를 넘은 신제품도 막는다")
    void stockShort() throws Exception {
        jdbc.update("UPDATE cart_item SET quantity = 2 WHERE product_option_id = ?", usedIce.getId());
        jdbc.update("UPDATE cart_item SET quantity = 100 WHERE product_option_id = ?", fridge.getId());
        em.clear();

        order(kim, body("[%d, %d]".formatted(fridge.getId(), usedIce.getId()), 181_780_000, "CARD", null))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_STOCK_SHORT"))
            .andExpect(jsonPath("$.errors[0].field").value("optionIds[0]"))
            .andExpect(jsonPath("$.errors[0].message").value("99개까지 주문할 수 있습니다"))
            .andExpect(jsonPath("$.errors[1].field").value("optionIds[1]"))
            .andExpect(jsonPath("$.errors[1].message").value("남은 수량 1"));
        assertThat(reserved(usedIce)).isZero();
    }

    @Test
    @DisplayName("결제 창을 닫고 다시 누르면 예전 시도는 시간 지남이 되고 잡은 수량을 되돌려, 남은 수량 1 인 중고품을 바로 다시 주문할 수 있다")
    void retryReleasesPrevious() throws Exception {
        String body = body("[%d]".formatted(usedIce.getId()), 890_000, "CARD", null);
        order(kim, body).andExpect(status().isCreated());

        order(kim, body).andExpect(status().isCreated());
        em.flush();

        assertThat(jdbc.queryForList("SELECT status FROM sales_order ORDER BY id", String.class)).containsExactly("EXPIRED", "PAYMENT_PENDING");
        assertThat(reserved(usedIce)).isEqualTo(1);
    }

    @Test
    @DisplayName("배송지 목록에 저장을 체크했는데 이미 20개면 409 ADDRESS_LIMIT_EXCEEDED. 저장할 이름은 주문에 적어 둔다")
    void saveAddress() throws Exception {
        String save = "{\"label\":\"광주점\",\"asDefault\":true}";
        order(kim, body("[%d]".formatted(fridge.getId()), 3_600_000, "CARD", save)).andExpect(status().isCreated());
        assertThat(jdbc.queryForMap("SELECT save_address_label, save_as_default FROM sales_order"))
            .containsEntry("save_address_label", "광주점")
            .containsEntry("save_as_default", true);

        for (int i = 0; i < 20; i++) {
            jdbc.update("""
                INSERT INTO delivery_address (account_id, label, recipient_name, recipient_phone_enc, zip_code, address, address_detail, created_at, updated_at)
                VALUES (?, ?, '홍길동', 'x', '12773', '주소', '1층', NOW(), NOW())""", kim.getId(), "지점" + i);
        }
        order(kim, body("[%d]".formatted(fridge.getId()), 3_600_000, "CARD", save))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ADDRESS_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("로그인하지 않으면 401, 직원은 403. 받는 사람·번호·고른 옵션 수를 검사한다")
    void accessAndValidation() throws Exception {
        mvc.perform(post("/api/v1/order/cart").contentType(MediaType.APPLICATION_JSON).content(body("[1]", 1, "CARD", null)))
            .andExpect(status().isUnauthorized());
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        order(staff, body("[1]", 1, "CARD", null)).andExpect(status().isForbidden());

        order(kim, body("[]", 1, "CARD", null).replace("\"01012345678\"", "\"0101\""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource({"cartCases", "recipientCases"})
    @DisplayName("칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void validation(String field, String json, String message) throws Exception {
        String body = body("[%d]".formatted(fridge.getId()), 3_600_000, "CARD", null);

        expectFieldError(order(kim, withField(body, field, json)), field, message);
    }

    static Stream<Arguments> cartCases() {
        String ids101 = IntStream.rangeClosed(1, 101).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        return Stream.of(
            Arguments.of("optionIds", "[]", "주문할 상품을 골라 주세요."),
            Arguments.of("optionIds", "null", "주문할 상품을 골라 주세요."),
            Arguments.of("optionIds", ids101, "한 번에 100개까지 주문할 수 있습니다."),
            Arguments.of("optionIds[0]", "[null]", null),
            Arguments.of("expectedAmount", "null", null),
            Arguments.of("expectedAmount", "0", null),
            Arguments.of("saveAddress.label", "{\"label\":\" \",\"asDefault\":false}", "배송지 이름을 입력해 주세요."),
            Arguments.of("saveAddress.label", "{\"label\":\"%s\",\"asDefault\":false}".formatted("가".repeat(31)), "배송지 이름은 30자 이하입니다."));
    }

    /** 장바구니 주문과 견적 주문이 같이 쓰는 결제 수단·받는 사람·배송지 칸 */
    static Stream<Arguments> recipientCases() {
        return Stream.of(
            Arguments.of("paymentMethod", "null", "결제 수단을 골라 주세요."),
            Arguments.of("recipientName", "\" \"", "받는 사람을 입력해 주세요."),
            Arguments.of("recipientName", text(21), "받는 사람은 20자 이하입니다."),
            Arguments.of("recipientPhone", "null", "휴대폰 번호를 입력해 주세요."),
            Arguments.of("recipientPhone", "\"0212345678\"", "휴대폰 번호 형식이 맞지 않습니다."),
            Arguments.of("zipCode", "null", "주소를 검색해 주세요."),
            Arguments.of("zipCode", "\"1277\"", "우편번호 형식이 맞지 않습니다."),
            Arguments.of("address", "\" \"", "주소를 검색해 주세요."),
            Arguments.of("address", text(201), "주소는 200자 이하입니다."),
            Arguments.of("addressDetail", "\" \"", "상세 주소를 입력해 주세요."),
            Arguments.of("addressDetail", text(51), "상세 주소는 50자 이하입니다."),
            Arguments.of("deliveryRequest", text(101), "배송 요청 사항은 100자 이하입니다."));
    }

    /** 요청 본문의 한 칸을 json 값으로 바꾼다. 칸 이름의 [0]·.label 은 오류에 나오는 이름이라 본문에서는 뗀다 */
    static String withField(String body, String field, String json) throws Exception {
        ObjectNode node = (ObjectNode) JSON.readTree(body);
        node.set(field.replaceAll("[\\[.].*", ""), JSON.readTree(json));
        return node.toString();
    }

    /** 문구가 없으면(기본 문구) 그 칸이 오류인 것만 본다 */
    static void expectFieldError(ResultActions result, String field, String message) throws Exception {
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        String path = "$.errors[?(@.field == '%s')]".formatted(field);
        if (message == null) {
            result.andExpect(jsonPath(path).exists());
        } else {
            result.andExpect(jsonPath(path + ".message").value(hasItem(message)));
        }
    }

    private static String text(int length) {
        return "\"" + "가".repeat(length) + "\"";
    }

    private ResultActions order(Account account, String body) throws Exception {
        return mvc.perform(post("/api/v1/order/cart")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .cookie(new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()))));
    }

    private static String body(String optionIds, long expectedAmount, String method, String saveAddress) {
        return """
            {"optionIds":%s,"expectedAmount":%d,"paymentMethod":"%s","recipientName":"홍길동","recipientPhone":"01012345678",
             "zipCode":"12773","address":"경기 광주시 오포로 00","addressDetail":"1층","deliveryRequest":"오전에 와 주세요","saveAddress":%s}
            """.formatted(optionIds, expectedAmount, method, saveAddress);
    }

    private int reserved(ProductOption option) {
        em.flush();
        return jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, option.getId());
    }
}
