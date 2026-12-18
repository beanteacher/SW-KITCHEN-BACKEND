package com.swkitchen.cart.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.cart.service.GuestCartCleaner;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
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
import java.util.Arrays;
import java.util.UUID;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class CartControllerTest {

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
    CartRepository cartRepository;

    @Autowired
    GuestCartCleaner guestCartCleaner;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account customer;
    Account staff;
    ProductOption fridge;     // 신제품: 99개까지
    ProductOption usedTable;  // 중고품: 재고 3, 다른 견적이 1개 잡아 둠 → 남은 수량 2

    @BeforeEach
    void setUp() {
        customer = accountRepository.save(Account.create("kitchen01", passwordEncoder.encode("pass1234"), "김주방", Role.CUSTOMER));
        staff = accountRepository.save(Account.create("staff01", passwordEncoder.encode("pass1234"), "박담당", Role.STAFF));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "냉장고", "UR", 1));
        Product newFridge = productRepository.save(Product.create(mid, "업소용 냉장고 45박스", SalesType.NEW, "대성", "국산", "냉장고", "RFUR-00001"));
        Product used = productRepository.save(Product.create(mid, "중고 테이블 냉동고", SalesType.USED, "라셀르", "국산", "냉동고", "RFUR-00002"));
        fridge = optionRepository.save(ProductOption.create(
            newFridge,
            null,
            new Dimensions(1260, 800, 1900),
            Price.of(2_000_000, DiscountType.AMOUNT, 200_000),
            null,
            "products/fridge.jpg"));
        usedTable = optionRepository.save(ProductOption.create(
            used,
            null,
            new Dimensions(1500, 700, 800),
            Price.of(400_000, DiscountType.NONE, null),
            3,
            "products/table.jpg"));
        usedTable.changeReservedQty(1);
        em.flush();
    }

    @Test
    @DisplayName("비회원이 담으면 장바구니를 만들고 guest_cart 쿠키(HttpOnly, /api/v1, 6시간)를 준다. DB 에는 쿠키 값의 해시만 있다")
    void guestAddCreatesCookie() throws Exception {
        MvcResult result = add(null, null, fridge, 2)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[0].productOptionId").value(fridge.getId()))
            .andExpect(jsonPath("$.data.items[0].productName").value("업소용 냉장고 45박스"))
            .andExpect(jsonPath("$.data.items[0].manufacturer").value("대성"))
            .andExpect(jsonPath("$.data.items[0].salesType").value("NEW"))
            .andExpect(jsonPath("$.data.items[0].spec").value("1260*800*1900"))
            .andExpect(jsonPath("$.data.items[0].listPrice").value(2_000_000))
            .andExpect(jsonPath("$.data.items[0].salePrice").value(1_800_000))
            .andExpect(jsonPath("$.data.items[0].quantity").value(2))
            .andExpect(jsonPath("$.data.items[0].maxQty").value(99))
            .andExpect(jsonPath("$.data.items[0].purchasable").value(true))
            .andExpect(cookie().httpOnly("guest_cart", true))
            .andExpect(cookie().path("guest_cart", "/api/v1"))
            .andExpect(cookie().maxAge("guest_cart", 6 * 60 * 60))
            .andReturn();

        String key = result.getResponse().getCookie("guest_cart").getValue();
        assertThat(cartRepository.findByGuestKeyHash(CryptoUtil.sha256(key))).isPresent();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart WHERE guest_key_hash = ?", Integer.class, key)).isZero();
    }

    @Test
    @DisplayName("같은 쿠키로 다시 담으면 같은 장바구니에 담기고, 같은 옵션은 수량을 더한다")
    void guestAddSameOption() throws Exception {
        Cookie guest = guestCookie(add(null, null, fridge, 2).andReturn());

        add(null, guest, usedTable, 1).andExpect(status().isOk());
        add(null, guest, fridge, 3)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].productOptionId").value(contains(fridge.getId().intValue(), usedTable.getId().intValue())))
            .andExpect(jsonPath("$.data.items[0].quantity").value(5));

        assertThat(cartRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("쿠키도 장바구니도 없으면 빈 장바구니이고 쿠키를 만들지 않는다")
    void emptyGuestCart() throws Exception {
        mvc.perform(get("/api/v1/cart"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items").isEmpty())
            .andExpect(cookie().doesNotExist("guest_cart"));
    }

    @Test
    @DisplayName("마지막으로 쓴 뒤 6시간이 지난 비회원 장바구니는 빈 장바구니로 보이고, 정리 작업이 지운다")
    void expiredGuestCart() throws Exception {
        Cookie guest = guestCookie(add(null, null, fridge, 1).andReturn());
        em.flush();
        jdbc.update("UPDATE cart SET last_used_at = NOW(6) - INTERVAL 7 HOUR");
        em.clear();

        mvc.perform(get("/api/v1/cart").cookie(guest))
            .andExpect(jsonPath("$.data.items").isEmpty());

        guestCartCleaner.deleteExpired();
        assertThat(cartRepository.count()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item", Integer.class)).isZero();
    }

    @Test
    @DisplayName("신제품은 99개까지, 재고품·중고품은 남은 수량까지 담는다. 넘으면 409 CART_QTY_EXCEEDED 이고 담지 않는다")
    void quantityLimit() throws Exception {
        add(customer, null, usedTable, 3)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CART_QTY_EXCEEDED"))
            .andExpect(jsonPath("$.errors[0].field").value("quantity"))
            .andExpect(jsonPath("$.errors[0].message").value("남은 수량 2"));
        add(customer, null, fridge, 60).andExpect(status().isOk());
        add(customer, null, fridge, 40)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors[0].message").value("99개까지 담을 수 있습니다"));

        mvc.perform(get("/api/v1/cart").cookie(accessToken(customer)))
            .andExpect(jsonPath("$.data.items[0].quantity").value(60))
            .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    @DisplayName("담는 수량은 1~99 이다. 없는 옵션은 400 OPTION_NOT_FOUND")
    void addValidation() throws Exception {
        add(customer, null, fridge, 0).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        add(customer, null, fridge, 100).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/cart/item")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productOptionId\":999999,\"quantity\":1}")
                .cookie(accessToken(customer)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OPTION_NOT_FOUND"));
    }

    @Test
    @DisplayName("고객은 회원 장바구니를 쓰고 쿠키를 받지 않는다. 담당자·관리자는 403 CART_STAFF_NOT_ALLOWED")
    void memberAndStaff() throws Exception {
        add(customer, null, fridge, 1)
            .andExpect(status().isOk())
            .andExpect(cookie().doesNotExist("guest_cart"));
        assertThat(cartRepository.findByAccountId(customer.getId())).isPresent();

        add(staff, null, fridge, 1)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CART_STAFF_NOT_ALLOWED"));
        mvc.perform(get("/api/v1/cart").cookie(accessToken(staff)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("수량 바꾸기: 남은 수량까지만 받고, 장바구니에 없는 옵션은 404 CART_ITEM_NOT_FOUND")
    void changeQuantity() throws Exception {
        add(customer, null, usedTable, 1);

        changeQty(customer, usedTable, 2).andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].quantity").value(2));
        changeQty(customer, usedTable, 3).andExpect(status().isConflict()).andExpect(jsonPath("$.errors[0].message").value("남은 수량 2"));
        changeQty(customer, fridge, 1).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CART_ITEM_NOT_FOUND"));
    }

    @Test
    @DisplayName("다른 고객이 사서 남은 수량이 0 이 되면 줄은 남고 구매할 수 없음(maxQty 0)으로 보인다")
    void soldOutLineStays() throws Exception {
        add(customer, null, usedTable, 1);
        em.flush();
        jdbc.update("UPDATE product_option SET reserved_qty = 3 WHERE id = ?", usedTable.getId());
        em.clear();

        mvc.perform(get("/api/v1/cart").cookie(accessToken(customer)))
            .andExpect(jsonPath("$.data.items[0].quantity").value(1))
            .andExpect(jsonPath("$.data.items[0].maxQty").value(0))
            .andExpect(jsonPath("$.data.items[0].purchasable").value(false));
    }

    @Test
    @DisplayName("빼기: 고른 옵션만 빼고 없는 옵션은 건너뛴다. 옵션 id 가 없거나 100개를 넘으면 400")
    void remove() throws Exception {
        add(customer, null, fridge, 1);
        add(customer, null, usedTable, 1);

        mvc.perform(delete("/api/v1/cart/item")
                .param("optionIds", fridge.getId().toString(), "999999")
                .cookie(accessToken(customer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].productOptionId").value(contains(usedTable.getId().intValue())));
        mvc.perform(delete("/api/v1/cart/item").cookie(accessToken(customer)))
            .andExpect(status().isBadRequest());
        String[] tooMany = new String[101];
        Arrays.fill(tooMany, "1");
        mvc.perform(delete("/api/v1/cart/item").param("optionIds", tooMany).cookie(accessToken(customer)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("고객 로그인 때 비회원 장바구니를 합친다. 같은 옵션은 수량을 더하고 99개를 넘어도 줄이지 않는다. 비회원 쿠키는 지운다")
    void mergeOnLogin() throws Exception {
        add(customer, null, fridge, 60);
        Cookie guest = guestCookie(add(null, null, fridge, 50).andReturn());
        add(null, guest, usedTable, 1);

        login("kitchen01", guest)
            .andExpect(status().isOk())
            .andExpect(cookie().maxAge("guest_cart", 0));

        mvc.perform(get("/api/v1/cart").cookie(accessToken(customer)))
            .andExpect(jsonPath("$.data.items[*].productOptionId").value(contains(fridge.getId().intValue(), usedTable.getId().intValue())))
            .andExpect(jsonPath("$.data.items[0].quantity").value(110))
            .andExpect(jsonPath("$.data.items[0].maxQty").value(99));
        assertThat(cartRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("회원 장바구니가 없으면 비회원 장바구니가 그대로 회원 장바구니가 된다")
    void claimOnLogin() throws Exception {
        Cookie guest = guestCookie(add(null, null, fridge, 2).andReturn());

        login("kitchen01", guest).andExpect(status().isOk());

        assertThat(cartRepository.findByAccountId(customer.getId()).orElseThrow().getGuestKeyHash()).isNull();
        assertThat(cartRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("직원이 로그인하면 합치지 않고 비회원 쿠키만 지운다")
    void staffLoginDoesNotMerge() throws Exception {
        Cookie guest = guestCookie(add(null, null, fridge, 2).andReturn());

        login("staff01", guest)
            .andExpect(status().isOk())
            .andExpect(cookie().maxAge("guest_cart", 0));

        assertThat(cartRepository.findByAccountId(staff.getId())).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("addCases")
    @DisplayName("담기: 옵션·수량이 비었거나 1~99 밖이면 400 VALIDATION_ERROR 이고 그 칸을 알린다")
    void addFieldValidation(String body, String field) throws Exception {
        ResultActions result = mvc.perform(post("/api/v1/cart/item")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body.replace("OPTION_ID", fridge.getId().toString()))
            .cookie(accessToken(customer)));

        expectFieldError(result, field);
    }

    static Stream<Arguments> addCases() {
        return Stream.of(
            Arguments.of("{\"productOptionId\":null,\"quantity\":1}", "productOptionId"),
            Arguments.of("{\"productOptionId\":OPTION_ID,\"quantity\":null}", "quantity"),
            Arguments.of("{\"productOptionId\":OPTION_ID,\"quantity\":0}", "quantity"),
            Arguments.of("{\"productOptionId\":OPTION_ID,\"quantity\":100}", "quantity"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("quantityCases")
    @DisplayName("수량 변경: 수량이 비었거나 1~99 밖이면 400 VALIDATION_ERROR 이고 그 칸을 알린다")
    void changeQtyFieldValidation(String body) throws Exception {
        ResultActions result = mvc.perform(patch("/api/v1/cart/item/" + fridge.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .cookie(accessToken(customer)));

        expectFieldError(result, "quantity");
    }

    static Stream<Arguments> quantityCases() {
        return Stream.of(
            Arguments.of("{\"quantity\":null}"),
            Arguments.of("{\"quantity\":0}"),
            Arguments.of("{\"quantity\":100}"));
    }

    @Test
    @DisplayName("담기·수량 변경: 수량 1과 99는 칸 검사를 통과한다")
    void quantityBoundary() throws Exception {
        add(customer, null, fridge, 1).andExpect(status().isOk());
        changeQty(customer, fridge, 99).andExpect(status().isOk());
    }

    /** 기본 문구라 문구는 보지 않고 그 칸이 오류인 것만 본다 */
    static void expectFieldError(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field == '%s')]".formatted(field)).exists());
    }

    private ResultActions add(Account account, Cookie guest, ProductOption option, int quantity) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/cart/item")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"productOptionId\":%d,\"quantity\":%d}".formatted(option.getId(), quantity));
        if (account != null) {
            request.cookie(accessToken(account));
        }
        if (guest != null) {
            request.cookie(guest);
        }
        return mvc.perform(request);
    }

    private ResultActions changeQty(Account account, ProductOption option, int quantity) throws Exception {
        return mvc.perform(patch("/api/v1/cart/item/" + option.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"quantity\":%d}".formatted(quantity))
            .cookie(accessToken(account)));
    }

    private ResultActions login(String userId, Cookie guest) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
            .with(request -> {
                // 로그인 시도 제한은 IP 마다 세므로 테스트마다 다른 IP 로 보낸다
                request.setRemoteAddr("test-" + UUID.randomUUID());
                return request;
            })
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"userId\":\"%s\",\"password\":\"pass1234\"}".formatted(userId))
            .cookie(guest));
    }

    private static Cookie guestCookie(MvcResult result) {
        return new Cookie("guest_cart", result.getResponse().getCookie("guest_cart").getValue());
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }
}
