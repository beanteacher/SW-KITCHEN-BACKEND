package com.swkitchen.order.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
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
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class MyOrderControllerTest {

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
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Account lee;
    ProductOption fridge;
    ProductOption sink;
    int seq;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "냉장고", "UR", 1));
        Product p1 = productRepository.save(Product.create(mid, "업소용 냉장고 45박스", SalesType.NEW, "대성", "국산", "냉장고", "RFUR-00001"));
        Product p2 = productRepository.save(Product.create(mid, "업소용 싱크대 1구", SalesType.NEW, "대성", "국산", "싱크대", "RFUR-00002"));
        fridge = optionRepository.save(ProductOption.create(p1, null, new Dimensions(1260, 800, 1900), Price.of(1_800_000, DiscountType.NONE, null), null, "products/fridge.jpg"));
        sink = optionRepository.save(ProductOption.create(p2, null, new Dimensions(1000, 600, 800), Price.of(750_000, DiscountType.NONE, null), null, "products/sink.jpg"));
    }

    @Test
    @DisplayName("주문 내역은 내 주문 중 보이는 것만 최신순으로 주고, 대표 품명·이미지·품목 수를 준다")
    void searchMine() throws Exception {
        SalesOrder older = paidOrder(kim, LocalDateTime.now().minusDays(2));
        SalesOrder newer = paidOrder(kim, LocalDateTime.now().minusDays(1));
        order(kim, "pay-hidden");                 // 결제 창이 열린 채 남은 시도는 보이지 않는다
        paidOrder(lee, LocalDateTime.now());      // 다른 고객의 주문
        em.flush();

        mvc.perform(get("/api/v1/order").cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue(), older.getId().intValue())))
            .andExpect(jsonPath("$.data.content[0].representativeItemName").value("업소용 냉장고 45박스"))
            .andExpect(jsonPath("$.data.content[0].representativeImageUrl").value(endsWith("products/fridge.jpg")))
            .andExpect(jsonPath("$.data.content[0].itemCount").value(2))
            .andExpect(jsonPath("$.data.content[0].orderType").value("CART"))
            .andExpect(jsonPath("$.data.content[0].cancelable").value(true));

        expectPage(1, newer.getId());
        expectPage(2, older.getId());
    }

    @Test
    @DisplayName("주문 상세: 받는 사람·품목을 주문 때 값으로 준다. 다른 고객의 주문·보이지 않는 시도는 404 ORDER_NOT_FOUND")
    void getMine() throws Exception {
        SalesOrder mine = paidOrder(kim, LocalDateTime.now());
        SalesOrder hidden = order(kim, "pay-hidden");
        em.flush();

        mvc.perform(get("/api/v1/order/" + mine.getId()).cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.recipientName").value("홍길동"))
            .andExpect(jsonPath("$.data.items[*].itemName").value(contains("업소용 냉장고 45박스", "업소용 싱크대 1구")))
            .andExpect(jsonPath("$.data.items[0].unitPrice").value(1_800_000));
        mvc.perform(get("/api/v1/order/" + mine.getId()).cookie(accessToken(lee)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        mvc.perform(get("/api/v1/order/" + hidden.getId()).cookie(accessToken(kim))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("배송 준비가 끝나면 취소할 수 없고, 배송 완료일로부터 3개월까지 반품·교환을 신청할 수 있다. 단순 변심은 7일까지다")
    void cancelableAndClaimable() throws Exception {
        SalesOrder ready = paidOrder(kim, LocalDateTime.now());
        ready.ready(DeliveryMethod.DIRECT);
        SalesOrder delivered = paidOrder(kim, LocalDateTime.now());
        delivered.ready(DeliveryMethod.DIRECT);
        delivered.deliver(LocalDateTime.now().minusDays(7));
        SalesOrder defectOnly = paidOrder(kim, LocalDateTime.now());
        defectOnly.ready(DeliveryMethod.DIRECT);
        defectOnly.deliver(LocalDateTime.now().minusDays(8));
        SalesOrder tooLate = paidOrder(kim, LocalDateTime.now());
        tooLate.ready(DeliveryMethod.DIRECT);
        tooLate.deliver(LocalDateTime.now().minusMonths(3).minusDays(1));
        em.flush();

        mvc.perform(get("/api/v1/order/" + ready.getId()).cookie(accessToken(kim)))
            .andExpect(jsonPath("$.data.cancelable").value(false))
            .andExpect(jsonPath("$.data.claimable").value(false));
        mvc.perform(get("/api/v1/order/" + delivered.getId()).cookie(accessToken(kim)))
            .andExpect(jsonPath("$.data.claimable").value(true))
            .andExpect(jsonPath("$.data.items[0].claimableQty").value(1))
            .andExpect(jsonPath("$.data.items[0].changeOfMindAllowed").value(true));
        mvc.perform(get("/api/v1/order/" + defectOnly.getId()).cookie(accessToken(kim)))
            .andExpect(jsonPath("$.data.claimable").value(true))
            .andExpect(jsonPath("$.data.items[0].changeOfMindAllowed").value(false));
        mvc.perform(get("/api/v1/order/" + tooLate.getId()).cookie(accessToken(kim)))
            .andExpect(jsonPath("$.data.claimable").value(false))
            .andExpect(jsonPath("$.data.items[0].claimableQty").value(0));
    }

    private SalesOrder paidOrder(Account customer, LocalDateTime paidAt) {
        SalesOrder order = order(customer, "pay-" + (++seq));
        order.pay("20261214-%04d".formatted(seq), paidAt);
        em.flush();
        jdbc.update("UPDATE sales_order SET created_at = ? WHERE id = ?", paidAt, order.getId());
        return order;
    }

    private SalesOrder order(Account customer, String paymentId) {
        SalesOrder order = orderRepository.save(SalesOrder.create(
            customer,
            "01099998888",
            null,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            2_550_000,
            PaymentMethod.CARD,
            paymentId,
            LocalDateTime.now().plusMinutes(10)));
        itemRepository.save(SalesOrderItem.catalog(order, 1, fridge, 1));
        itemRepository.save(SalesOrderItem.catalog(order, 2, sink, 1));
        return order;
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    private void expectPage(int page, Long expected) throws Exception {
        mvc.perform(get("/api/v1/order").param("size", "1").param("page", String.valueOf(page))
                .cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(page))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(expected.intValue())));
    }
}
