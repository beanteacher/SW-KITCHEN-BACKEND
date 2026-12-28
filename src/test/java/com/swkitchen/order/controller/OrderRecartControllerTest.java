package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.domain.CartItem;
import com.swkitchen.cart.repository.CartItemRepository;
import com.swkitchen.cart.repository.CartRepository;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class OrderRecartControllerTest {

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
    CartRepository cartRepository;

    @Autowired
    CartItemRepository cartItemRepository;

    @Autowired
    EstimateRequestRepository estimateRequestRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Category mid;
    ProductOption fridge;
    ProductOption usedRange;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        mid = categoryRepository.save(Category.create(top, "냉장고", "UR", 1));
        fridge = option("업소용 냉장고 45박스", SalesType.NEW, "RFUR-00001", null);
        usedRange = option("중고 가스레인지 4구", SalesType.USED, "RFUR-00002", 3);
    }

    @Test
    @DisplayName("같은 품명 중 한 규격만 담기면 주문 품목 번호와 주문 당시 규격으로 구분한다")
    void recartDifferentSpecs() throws Exception {
        ProductOption other = option("중고 가스레인지 4구", SalesType.USED, "RFUR-00003", 1);
        Dimensions large = new Dimensions(900, 700, 1000);
        other.change(null, large, Price.of(500_000, DiscountType.NONE, null), 1, "products/x.jpg");
        SalesOrder order = paidOrder(kim, usedRange, 1, other, 1);
        other.change(null, usedRange.getDimensions(), Price.of(500_000, DiscountType.NONE, null), 0, "products/x.jpg");
        em.flush();

        recart(kim, order)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.added.length()").value(1))
            .andExpect(jsonPath("$.data.added[0].orderItemId").value(order.getItems().get(0).getId()))
            .andExpect(jsonPath("$.data.added[0].spec").value(usedRange.getDimensions().spec()))
            .andExpect(jsonPath("$.data.skipped.length()").value(1))
            .andExpect(jsonPath("$.data.skipped[0].orderItemId").value(order.getItems().get(1).getId()))
            .andExpect(jsonPath("$.data.skipped[0].spec").value(large.spec()));
    }

    @Test
    @DisplayName("다 담기면 added 에 주문 때 수량으로 담고 skipped 는 비어 있다. 이미 담긴 옵션은 수량을 더한다")
    void recartAll() throws Exception {
        SalesOrder order = paidOrder(kim, fridge, 2, usedRange, 1);
        Cart cart = cartRepository.save(Cart.forMember(kim, LocalDateTime.now()));
        cartItemRepository.save(CartItem.create(cart, fridge, 1, LocalDateTime.now()));

        recart(kim, order)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.added.length()").value(2))
            .andExpect(jsonPath("$.data.added[0].itemName").value("업소용 냉장고 45박스"))
            .andExpect(jsonPath("$.data.added[0].quantity").value(2))
            .andExpect(jsonPath("$.data.added[1].quantity").value(1))
            .andExpect(jsonPath("$.data.skipped").isEmpty());
        assertThat(cartQty(fridge)).isEqualTo(3);
        assertThat(cartQty(usedRange)).isEqualTo(1);
    }

    @Test
    @DisplayName("남은 수량이 모자라면 그만큼으로 줄여 added 와 skipped(QTY_REDUCED) 에 함께 담고, 판매가 끝난 품목은 UNAVAILABLE 로 건너뛴다")
    void recartPartial() throws Exception {
        ProductOption soldOut = option("중고 제빙기", SalesType.USED, "RFUR-00003", 1);
        SalesOrder order = paidOrder(kim, usedRange, 5, soldOut, 1);
        soldOut.change(null, new Dimensions(600, 700, 1000), Price.of(500_000, DiscountType.NONE, null), 0, "products/x.jpg");
        em.flush();

        recart(kim, order)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.added.length()").value(1))
            .andExpect(jsonPath("$.data.added[0].itemName").value("중고 가스레인지 4구"))
            .andExpect(jsonPath("$.data.added[0].quantity").value(3))
            .andExpect(jsonPath("$.data.skipped.length()").value(2))
            .andExpect(jsonPath("$.data.skipped[0].reason").value("QTY_REDUCED"))
            .andExpect(jsonPath("$.data.skipped[1].itemName").value("중고 제빙기"))
            .andExpect(jsonPath("$.data.skipped[1].reason").value("UNAVAILABLE"));
        assertThat(cartQty(usedRange)).isEqualTo(3);
    }

    @Test
    @DisplayName("이미 살 수 있는 만큼 담겨 있으면 담지 않고 QTY_REDUCED, 하나도 못 담으면 200 에 added 가 비어 있다")
    void recartNothing() throws Exception {
        SalesOrder order = paidOrder(kim, usedRange, 1, null, 0);
        Cart cart = cartRepository.save(Cart.forMember(kim, LocalDateTime.now()));
        cartItemRepository.save(CartItem.create(cart, usedRange, 3, LocalDateTime.now()));

        recart(kim, order)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.added").isEmpty())
            .andExpect(jsonPath("$.data.skipped[0].reason").value("QTY_REDUCED"));
        assertThat(cartQty(usedRange)).isEqualTo(3);
    }

    @Test
    @DisplayName("장바구니가 없으면 새로 만들어 담는다")
    void recartNewCart() throws Exception {
        SalesOrder order = paidOrder(kim, fridge, 1, null, 0);

        recart(kim, order).andExpect(status().isOk());
        assertThat(cartQty(fridge)).isEqualTo(1);
    }

    @Test
    @DisplayName("견적 주문과 다른 고객의 주문은 404 ORDER_NOT_FOUND 이고 아무것도 담지 않는다")
    void notFound() throws Exception {
        EstimateRequest request = estimateRequestRepository.save(EstimateRequest.create(kim, sheet()));
        SalesOrder estimateOrder = newOrder(kim, request);
        estimateOrder.pay("20261214-0099", LocalDateTime.now());
        SalesOrder mine = paidOrder(kim, fridge, 1, null, 0);
        Account lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));
        em.flush();

        recart(kim, estimateOrder)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        recart(lee, mine)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        assertThat(cartRepository.findByAccountId(kim.getId())).isEmpty();
        assertThat(cartRepository.findByAccountId(lee.getId())).isEmpty();
    }

    private ResultActions recart(Account account, SalesOrder order) throws Exception {
        return mvc.perform(post("/api/v1/order/" + order.getId() + "/cart").cookie(accessToken(account)));
    }

    private Integer cartQty(ProductOption option) {
        em.flush();
        return jdbc.queryForObject(
            "SELECT ci.quantity FROM cart_item ci JOIN cart c ON c.id = ci.cart_id WHERE c.account_id = ? AND ci.product_option_id = ?",
            Integer.class,
            kim.getId(),
            option.getId());
    }

    private ProductOption option(String name, SalesType salesType, String codePrefix, Integer stockQty) {
        Product product = productRepository.save(Product.create(mid, name, salesType, "대성", "국산", name, codePrefix));
        return optionRepository.save(ProductOption.create(
            product,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(500_000, DiscountType.NONE, null),
            stockQty,
            "products/x.jpg"));
    }

    /** second 가 null 이면 품목 하나 */
    private SalesOrder paidOrder(Account customer, ProductOption first, int firstQty, ProductOption second, int secondQty) {
        SalesOrder order = newOrder(customer, null);
        itemRepository.save(SalesOrderItem.catalog(order, 1, first, firstQty));
        if (second != null) {
            itemRepository.save(SalesOrderItem.catalog(order, 2, second, secondQty));
        }
        order.pay("20261214-%04d".formatted(order.getId()), LocalDateTime.now());
        em.flush();
        return order;
    }

    private SalesOrder newOrder(Account customer, EstimateRequest estimateRequest) {
        return orderRepository.save(SalesOrder.create(
            customer,
            "01099998888",
            estimateRequest,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            1_000_000,
            PaymentMethod.CARD,
            "pay-" + System.nanoTime(),
            LocalDateTime.now().plusMinutes(10)));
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
