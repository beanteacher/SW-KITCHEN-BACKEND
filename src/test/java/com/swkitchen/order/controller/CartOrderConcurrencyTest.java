package com.swkitchen.order.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 여러 요청이 각자 트랜잭션으로 저장돼야 해서 실제 서버에 보내고, 끝나면 직접 지운다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class CartOrderConcurrencyTest {

    static final int CUSTOMER_COUNT = 8;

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
    TransactionTemplate tx;

    @LocalServerPort
    int port;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM sales_order_item");
        jdbc.update("DELETE FROM sales_order");
        jdbc.update("DELETE FROM cart_item");
        jdbc.update("DELETE FROM cart");
        jdbc.update("DELETE FROM product_option");
        jdbc.update("DELETE FROM product");
        jdbc.update("DELETE FROM category WHERE parent_id IS NOT NULL");
        jdbc.update("DELETE FROM category");
        jdbc.update("DELETE FROM account_identity");
        jdbc.update("DELETE FROM account");
    }

    @Test
    @DisplayName("고객 8명이 남은 수량 1 인 중고품을 동시에 [결제하기]하면 한 명만 주문이 만들어지고 나머지는 409, 잡아 둔 수량은 1 이다")
    void onlyOneReserves() throws Exception {
        List<Account> customers = new ArrayList<>();
        // 준비 데이터는 한 트랜잭션으로 넣는다 (본인확인 정보는 계정과 같은 트랜잭션에서 저장해야 한다)
        ProductOption usedIce = tx.execute(status -> prepare(customers));
        String body = """
            {"optionIds":[%d],"expectedAmount":890000,"paymentMethod":"CARD","recipientName":"홍길동","recipientPhone":"01012345678",
             "zipCode":"12773","address":"경기 광주시 오포로 00","addressDetail":"1층"}
            """.formatted(usedIce.getId());

        CountDownLatch start = new CountDownLatch(1);
        HttpClient client = HttpClient.newHttpClient();
        List<Future<HttpResponse<String>>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(CUSTOMER_COUNT)) {
            for (Account customer : customers) {
                HttpRequest order = HttpRequest.newBuilder(URI.create("http://localhost:%d/api/v1/order/cart".formatted(port)))
                    .header("Cookie", "access_token=" + jwtProvider.createAccessToken(customer.getId(), customer.getRole()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
                responses.add(pool.submit(() -> {
                    start.await();
                    return client.send(order, HttpResponse.BodyHandlers.ofString());
                }));
            }
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            List<String> conflictCodes = new ArrayList<>();
            for (Future<HttpResponse<String>> future : responses) {
                HttpResponse<String> response = future.get();
                statuses.add(response.statusCode());
                if (response.statusCode() == 409) {
                    conflictCodes.add(JsonPath.read(response.body(), "$.code"));
                }
            }

            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
            // 잠금을 기다린 뒤에는 남은 수량이 0 이라 "구매할 수 없음" 또는 "남은 수량 모자람" 중 하나로 막힌다
            assertThat(conflictCodes).hasSize(CUSTOMER_COUNT - 1).isSubsetOf("ORDER_ITEM_UNAVAILABLE", "ORDER_STOCK_SHORT");
        }

        assertThat(jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, usedIce.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order", Integer.class)).isEqualTo(1);
    }

    private ProductOption prepare(List<Account> customers) {
        Category top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        Category mid = categoryRepository.save(Category.create(top, "제빙기", "IM", 1));
        Product ice = productRepository.save(Product.create(mid, "제빙기 50kg", SalesType.USED, "라셀르", "국산", "제빙기", "RFIM-00001"));
        ProductOption usedIce = optionRepository.save(ProductOption.create(
            ice,
            null,
            new Dimensions(600, 700, 1000),
            Price.of(890_000, DiscountType.NONE, null),
            1,
            "products/b.jpg"));
        for (int i = 0; i < CUSTOMER_COUNT; i++) {
            Account customer = accountRepository.save(Account.create("kitchen%02d".formatted(i), "hash", "고객" + i, Role.CUSTOMER));
            identityRepository.save(AccountIdentity.create(
                customer, CryptoUtil.sha256("ci-" + i), LocalDate.of(1990, 1, 1), Gender.M, "01000000000", false, LocalDateTime.now()));
            Cart cart = cartRepository.save(Cart.forMember(customer, LocalDateTime.now()));
            cartItemRepository.save(CartItem.create(cart, usedIce, 1, LocalDateTime.now()));
            customers.add(customer);
        }
        return usedIce;
    }
}
