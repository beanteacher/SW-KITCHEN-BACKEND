package com.swkitchen.product.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Role;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class ProductCodeConcurrencyTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("처음 쓰는 접두어로 동시에 등록해도 모두 201이고 상품 번호가 1부터 빠짐없이 이어진다")
    void firstPrefix() throws Exception {
        Category top = categoryRepository.save(Category.create(null, "주방", "ZQ", 1));
        Category middle = categoryRepository.save(Category.create(top, "싱크대", "SX", 1));
        int count = 8;
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            List<Future<String>> responses = new ArrayList<>();
            String token = jwtProvider.createAccessToken(1L, Role.STAFF);
            for (int i = 0; i < count; i++) {
                responses.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    return register(middle.getId(), token);
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<String> codes = new ArrayList<>();
            for (Future<String> response : responses) {
                codes.add(response.get(30, TimeUnit.SECONDS));
            }
            assertThat(codes).containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, count)
                .mapToObj(i -> "ZQSX-%05d-01".formatted(i)).toList());
        } finally {
            jdbc.update("DELETE FROM product_option WHERE product_id IN (SELECT id FROM product WHERE category_id = ?)",
                middle.getId());
            jdbc.update("DELETE FROM product WHERE category_id = ?", middle.getId());
            jdbc.update("DELETE FROM product_code_sequence WHERE prefix = 'ZQSX'");
            categoryRepository.deleteById(middle.getId());
            categoryRepository.deleteById(top.getId());
        }
    }

    private String register(Long categoryId, String token) throws Exception {
        String body = """
            {"categoryId":%d,"name":"싱크대","salesType":"STOCK","manufacturer":"우성","origin":"국산",
             "options":[{"widthMm":900,"depthMm":600,"heightMm":800,"listPrice":10000,
                         "discountType":"NONE","stockQty":1,"mainImageKey":"%s"}]}
            """.formatted(categoryId, AdminProductControllerTest.KEY1);
        String response = mvc.perform(post("/api/v1/admin/product").cookie(new Cookie("access_token", token))
            .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.options[0].productCode");
    }
}
