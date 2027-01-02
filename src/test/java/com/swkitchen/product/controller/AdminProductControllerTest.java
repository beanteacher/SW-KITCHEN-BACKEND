package com.swkitchen.product.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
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
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.SalesOrder;
import com.swkitchen.order.domain.SalesOrderItem;
import com.swkitchen.order.repository.SalesOrderItemRepository;
import com.swkitchen.order.repository.SalesOrderRepository;
import com.swkitchen.product.domain.ProductOption;
import com.swkitchen.product.repository.ProductOptionRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
class AdminProductControllerTest {

    static final String KEY1 = "products/00000000-0000-4000-8000-000000000001.jpg";
    static final String KEY2 = "products/00000000-0000-4000-8000-000000000002.png";

    @Autowired
    MockMvc mvc;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    SalesOrderRepository orderRepository;

    @Autowired
    SalesOrderItemRepository orderItemRepository;

    @Autowired
    EntityManager em;

    Category top;
    Category fridge;

    @BeforeEach
    void setUp() {
        top = categoryRepository.save(Category.create(null, "냉장·냉동", "RF", 1));
        fridge = categoryRepository.save(Category.create(top, "업소용 냉장고", "UR", 1));
    }

    @Test
    @DisplayName("등록: 201 과 상품 코드·판매가·이미지 주소가 담긴 전체 데이터를 주고, 같은 데이터를 다시 조회할 수 있다")
    void create() throws Exception {
        String body = """
            { "categoryId": %d, "name": "업소용 냉장고 45박스", "salesType": "STOCK",
              "manufacturer": "우성", "origin": "국산", "description": "설명",
              "materials": ["STAINLESS", "PLASTIC"],
              "specs": [ { "name": "냉동 구성", "value": "1/4냉동" } ],
              "imageKeys": ["%s"], "detailImageKeys": [],
              "options": [ { "modelName": "WSM-1243RF", "widthMm": 1260, "depthMm": 800, "heightMm": 1900,
                             "listPrice": 2000000, "discountType": "RATE", "discountValue": 17, "stockQty": 3,
                             "mainImageKey": "%s", "imageKeys": ["%s"] } ] }
            """.formatted(fridge.getId(), KEY1, KEY2, KEY1);

        String response = create(body)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.category.name").value("업소용 냉장고"))
            .andExpect(jsonPath("$.data.category.parent.name").value("냉장·냉동"))
            .andExpect(jsonPath("$.data.materials[*].code", containsInAnyOrder("STAINLESS", "PLASTIC")))
            .andExpect(jsonPath("$.data.materials[?(@.code == 'STAINLESS')].name").value("스테인리스"))
            .andExpect(jsonPath("$.data.specs[0].name").value("냉동 구성"))
            .andExpect(jsonPath("$.data.images[0].key").value(KEY1))
            .andExpect(jsonPath("$.data.images[0].url").value("http://localhost:4566/sw-kitchen/" + KEY1))
            .andExpect(jsonPath("$.data.options[0].productCode").value("RFUR-00001-01"))
            .andExpect(jsonPath("$.data.options[0].modelName").value("WSM-1243RF"))
            .andExpect(jsonPath("$.data.options[0].salePrice").value(1_660_000))
            .andExpect(jsonPath("$.data.options[0].stockQty").value(3))
            .andExpect(jsonPath("$.data.options[0].reservedQty").value(0))
            .andExpect(jsonPath("$.data.options[0].mainImage.key").value(KEY2))
            .andExpect(jsonPath("$.data.options[0].images[0].key").value(KEY1))
            .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(response, "$.data.id");

        mvc.perform(get("/api/v1/admin/product/" + id).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("업소용 냉장고 45박스"))
            .andExpect(jsonPath("$.data.options[0].productCode").value("RFUR-00001-01"));
    }

    @Test
    @DisplayName("관리 목록: 신규 등록순 페이지로 주고, 재고품은 옵션별 재고·잡아 둔·보이는 수량을, 신제품은 null 을 준다")
    void search() throws Exception {
        create("""
            { "categoryId": %d, "name": "업소용 냉장고", "salesType": "NEW", "manufacturer": "우성", "origin": "국산",
              "options": [ { "modelName": "WSM-1243RF", "widthMm": 1200, "depthMm": 600, "heightMm": 800,
                             "listPrice": 10000, "discountType": "NONE", "mainImageKey": "%s" } ] }
            """.formatted(fridge.getId(), KEY1))
            .andExpect(status().isCreated());
        create("""
            { "categoryId": %d, "name": "재고 냉장고", "salesType": "STOCK", "manufacturer": "우성", "origin": "국산",
              "options": [ { "widthMm": 1200, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "RATE", "discountValue": 10, "stockQty": 3, "mainImageKey": "%s" } ] }
            """.formatted(fridge.getId(), KEY1))
            .andExpect(status().isCreated());

        search("categoryId=" + fridge.getId() + "&size=1")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(1))
            .andExpect(jsonPath("$.data.size").value(1))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[0].name").value("재고 냉장고"))
            .andExpect(jsonPath("$.data.content[0].categoryName").value("냉장·냉동 > 업소용 냉장고"))
            .andExpect(jsonPath("$.data.content[0].manufacturer").value("우성"))
            .andExpect(jsonPath("$.data.content[0].options[0].productCode").value("RFUR-00002-01"))
            .andExpect(jsonPath("$.data.content[0].options[0].widthMm").value(1200))
            .andExpect(jsonPath("$.data.content[0].options[0].depthMm").value(600))
            .andExpect(jsonPath("$.data.content[0].options[0].heightMm").value(800))
            .andExpect(jsonPath("$.data.content[0].options[0].salePrice").value(9_000))
            .andExpect(jsonPath("$.data.content[0].options[0].stockQty").value(3))
            .andExpect(jsonPath("$.data.content[0].options[0].reservedQty").value(0))
            .andExpect(jsonPath("$.data.content[0].options[0].visibleQty").value(3));
        search("categoryId=" + fridge.getId() + "&size=1&page=2")
            .andExpect(jsonPath("$.data.page").value(2))
            .andExpect(jsonPath("$.data.content[0].name").value("업소용 냉장고"))
            .andExpect(jsonPath("$.data.content[0].options[0].modelName").value("WSM-1243RF"))
            .andExpect(jsonPath("$.data.content[0].options[0].stockQty").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].options[0].visibleQty").doesNotExist());
        mvc.perform(get("/api/v1/admin/product").cookie(accessToken(Role.STAFF))
                .param("categoryId", fridge.getId().toString())
                .param("keyword", "  1243rf ")
                .param("salesType", "NEW", "USED"))
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].name").value("업소용 냉장고"));
    }

    @Test
    @DisplayName("관리 목록: 없는 판매 구분·50자 넘는 검색어는 400, 고객은 403 이다")
    void searchErrors() throws Exception {
        search("salesType=RENTAL")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("salesType"))
            .andExpect(jsonPath("$.errors[0].message").value("값이 올바르지 않습니다."));
        search("keyword=" + "가".repeat(51))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("keyword"))
            .andExpect(jsonPath("$.errors[0].message").value("검색어는 50자 이하입니다."));
        mvc.perform(get("/api/v1/admin/product").cookie(accessToken(Role.CUSTOMER)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("입력 오류: 400 과 함께 옵션·칸 경로로 항목별 오류를 한 번에 준다")
    void validationErrors() throws Exception {
        String body = """
            { "categoryId": %d, "name": "", "salesType": "USED", "manufacturer": "우성", "origin": "국산",
              "imageKeys": ["products/abc.gif"],
              "options": [
                { "widthMm": 1200, "depthMm": 600, "heightMm": 800, "listPrice": 10000, "discountType": "NONE",
                  "stockQty": 1, "mainImageKey": "%s" },
                { "widthMm": 1200, "depthMm": 600, "heightMm": 800, "listPrice": 10000, "discountType": "AMOUNT",
                  "discountValue": 10000, "mainImageKey": "%s" } ] }
            """.formatted(fridge.getId(), KEY1, KEY1);

        create(body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "imageKeys[0]",
                "options[1].discountValue", "options[1].stockQty")));
    }

    @Test
    @DisplayName("없는 재질 값은 400 이다")
    void unknownMaterial() throws Exception {
        create("""
            { "categoryId": %d, "name": "냉장고", "salesType": "NEW", "manufacturer": "우성", "origin": "국산",
              "materials": ["WOOD"], "options": [] }
            """.formatted(fridge.getId()))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("업무 오류: 대분류에 넣으면 400, 없는 제품 조회는 404")
    void businessErrors() throws Exception {
        create("""
            { "categoryId": %d, "name": "냉장고", "salesType": "NEW", "manufacturer": "우성", "origin": "국산",
              "options": [ { "widthMm": 1200, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "NONE", "mainImageKey": "%s" } ] }
            """.formatted(top.getId(), KEY1))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("CATEGORY_NOT_MIDDLE"))
            .andExpect(jsonPath("$.errors[0].field").value("categoryId"));

        mvc.perform(get("/api/v1/admin/product/999999").cookie(accessToken(Role.STAFF)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @DisplayName("수정: 200 과 고친 전체 데이터를 주고, 낡은 version 은 409, 겹치는 치수는 400 이다")
    void update() throws Exception {
        String created = create("""
            { "categoryId": %d, "name": "냉장고", "salesType": "STOCK", "manufacturer": "우성", "origin": "국산",
              "options": [ { "widthMm": 1200, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "NONE", "stockQty": 1, "mainImageKey": "%s" } ] }
            """.formatted(fridge.getId(), KEY1))
            .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.data.id");
        int optionId = JsonPath.read(created, "$.data.options[0].id");
        int firstVersion = optionVersion(id);
        int secondVersion = optionVersion(id);
        String template = """
            { "categoryId": %d, "name": "냉장고 2", "salesType": "STOCK", "manufacturer": "우성", "origin": "국산",
              "options": [ { "id": %d, "version": %d, "widthMm": 1200, "depthMm": 600, "heightMm": 800,
                             "listPrice": 20000, "discountType": "NONE", "stockQty": 2, "mainImageKey": "%s" },
                           { "widthMm": %d, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "NONE", "stockQty": 1, "mainImageKey": "%s" } ] }
            """;

        update(id, template.formatted(fridge.getId(), optionId, firstVersion, KEY1, 1200, KEY1))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OPTION_SIZE_DUPLICATE"))
            .andExpect(jsonPath("$.errors[0].field").value("options[1].widthMm"));

        update(id, template.formatted(fridge.getId(), optionId, firstVersion, KEY1, 1500, KEY1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("냉장고 2"))
            .andExpect(jsonPath("$.data.options[0].version").value(1))
            .andExpect(jsonPath("$.data.options[0].listPrice").value(20000))
            .andExpect(jsonPath("$.data.options[1].productCode").value("RFUR-00001-02"));

        // 다른 화면에서 처음 읽은 버전으로 이름과 가격을 바꾼다
        em.flush();
        em.clear();
        update(id, template.formatted(fridge.getId(), optionId, secondVersion, KEY1, 1600, KEY1)
            .replace("냉장고 2", "냉장고 3").replace("20000,", "30000,"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
            .andExpect(jsonPath("$.errors[0].field").value("options[0].version"));
        em.flush();
        em.clear();
        mvc.perform(get("/api/v1/admin/product/" + id).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("냉장고 2"))
            .andExpect(jsonPath("$.data.options[0].listPrice").value(20000));
    }

    private int optionVersion(int id) throws Exception {
        em.flush();
        em.clear();
        String response = mvc.perform(get("/api/v1/admin/product/" + id).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.options[0].version");
    }

    @Test
    @DisplayName("권한: 로그인 안 하면 401, 고객은 403, 관리자는 등록할 수 있다")
    void permission() throws Exception {
        String body = """
            { "categoryId": %d, "name": "냉장고", "salesType": "NEW", "manufacturer": "우성", "origin": "국산",
              "options": [ { "widthMm": 1200, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "NONE", "mainImageKey": "%s" } ] }
            """.formatted(fridge.getId(), KEY1);

        mvc.perform(post("/api/v1/admin/product").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/admin/product").cookie(accessToken(Role.CUSTOMER))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/product/1")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/admin/product/1").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/admin/product/1").cookie(accessToken(Role.CUSTOMER))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        update(999999, body).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
        mvc.perform(get("/api/v1/admin/product/1").cookie(accessToken(Role.CUSTOMER)))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/product").cookie(accessToken(Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("삭제: 고른 제품을 옵션·사양·재질·이미지와 함께 지운다. 그 제품만 있던 분류는 지울 수 있게 된다")
    void deleteProducts() throws Exception {
        int first = createSimple("냉장고 A", 1200);
        int second = createSimple("냉장고 B", 1500);

        mvc.perform(delete("/api/v1/admin/product").param("ids", "" + first, "" + second, "" + first)
                .cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk());
        // 요청마다 트랜잭션이 끝나는 실제 서버처럼 지운 결과를 DB 에 반영하고 다시 읽는다
        em.flush();
        em.clear();

        mvc.perform(get("/api/v1/admin/product/" + first).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/product/" + second))
            .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/admin/category/" + fridge.getId()).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("삭제 가능한 제품만 지우고 중복을 제외한 실패 사유를 요청 순서로 돌려준다")
    void deleteBlocked() throws Exception {
        int free = createSimple("냉장고 A", 1200);
        int held = createSimple("냉장고 B", 1500);
        // 잡아 둔 수량은 주방 설계 기능이 바꾼다. 아직 없어 DB 에 직접 넣는다
        jdbc.update("UPDATE product_option SET reserved_qty = 1 WHERE product_id = ?", held);
        // 테스트 트랜잭션 하나에서 요청이 이어지므로, 앞서 읽어 둔 옵션을 버리고 DB 값을 다시 읽게 한다
        em.flush();
        em.clear();

        mvc.perform(delete("/api/v1/admin/product").param("ids", "" + free, "" + held, "" + free, "999999", "" + held)
                .cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.deletedCount").value(1))
            .andExpect(jsonPath("$.data.failedCount").value(2))
            .andExpect(jsonPath("$.data.failed.length()").value(2))
            .andExpect(jsonPath("$.data.failed[0].id").value(held))
            .andExpect(jsonPath("$.data.failed[0].name").value("냉장고 B"))
            .andExpect(jsonPath("$.data.failed[0].code").value("PRODUCT_IN_USE"))
            .andExpect(jsonPath("$.data.failed[0].message").value("잡아 둔 수량 있음"))
            .andExpect(jsonPath("$.data.failed[1].id").value(999999))
            .andExpect(jsonPath("$.data.failed[1].name").value(nullValue()))
            .andExpect(jsonPath("$.data.failed[1].code").value("PRODUCT_NOT_FOUND"))
            .andExpect(jsonPath("$.data.failed[1].message").value("이미 삭제된 제품"));
        em.flush();
        em.clear();
        mvc.perform(get("/api/v1/admin/product/" + free).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isNotFound());
        assertThat(optionRepository.findAll())
            .noneMatch(option -> option.getProduct().getId() == free);
        mvc.perform(get("/api/v1/admin/product/" + held).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.images[0].key").value(KEY1))
            .andExpect(jsonPath("$.data.options[0].reservedQty").value(1))
            .andExpect(jsonPath("$.data.options[0].images[0].key").value(KEY2));
    }

    @Test
    @DisplayName("삭제: 고르지 않았거나 100개를 넘으면 400, 로그인 안 하면 401, 고객은 403 이다")
    void deleteErrors() throws Exception {
        int id = createSimple("냉장고 A", 1200);
        String[] tooMany = new String[101];
        for (int i = 0; i < tooMany.length; i++) {
            tooMany[i] = String.valueOf(i + 1000000);
        }

        mvc.perform(delete("/api/v1/admin/product").param("ids", Arrays.copyOf(tooMany, 100))
                .cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/admin/product").cookie(accessToken(Role.STAFF)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("ids"))
            .andExpect(jsonPath("$.errors[0].message").value("삭제할 제품을 골라 주세요."));
        mvc.perform(delete("/api/v1/admin/product").param("ids", tooMany).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("ids"))
            .andExpect(jsonPath("$.errors[0].message").value("한 번에 100개까지 삭제할 수 있습니다."));
        mvc.perform(delete("/api/v1/admin/product").param("ids", "" + id))
            .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/admin/product").param("ids", "" + id).cookie(accessToken(Role.CUSTOMER)))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/product/" + id).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"주문", "견적"})
    @DisplayName("주문이나 견적에만 쓰인 제품은 삭제 실패 목록에 남고 그 옵션을 빼고 저장하면 409 이다")
    void usedProduct(String usage) throws Exception {
        int productId = createSimple("냉장고 B", 1500);
        ProductOption option = optionRepository.findAll().stream()
            .filter(o -> o.getProduct().getId() == productId)
            .findFirst()
            .orElseThrow();
        Account customer = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        if (usage.equals("견적")) {
            Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
            RequestSheet sheet = RequestSheet.of(BusinessType.KOREAN, StoreState.NEW, "한끼식당", null, null,
                Address.of("12773", "경기 광주시 오포로 00", "1층"), "경기", "광주시", "1", false, null,
                KitchenSpec.of(new BigDecimal("25.0"), new BigDecimal("6.5"), GasType.LNG, null),
                "냉장고가 필요합니다.", LocalDateTime.now(), null);
            EstimateRequest request = EstimateRequest.create(customer, sheet);
            request.changeStaff(staff);
            request.quote();
            request.cancel(LocalDateTime.now());
            em.persist(request);
            Estimate estimate = Estimate.create(request, sheet.getKitchen(), sheet.getAddress(), null, null,
                10_000, staff, LocalDateTime.now());
            em.persist(estimate);
            em.persist(EstimateItem.catalog(estimate, 1, option, 1));
        } else {
            SalesOrder order = orderRepository.save(SalesOrder.create(
                customer,
                "01099998888",
                null,
                Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
                null,
                10_000,
                PaymentMethod.CARD,
                "pay-1",
                LocalDateTime.now().plusMinutes(10)));
            orderItemRepository.save(SalesOrderItem.catalog(order, 1, option, 1));
        }
        em.flush();

        mvc.perform(delete("/api/v1/admin/product").param("ids", "" + productId).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deletedCount").value(0))
            .andExpect(jsonPath("$.data.failedCount").value(1))
            .andExpect(jsonPath("$.data.failed[0].code").value("PRODUCT_IN_USE"))
            .andExpect(jsonPath("$.data.failed[0].id").value(productId))
            .andExpect(jsonPath("$.data.failed[0].message").value("주문·견적에 사용"));
        update(productId, """
            { "categoryId": %d, "name": "냉장고 B", "salesType": "STOCK", "manufacturer": "우성", "origin": "국산",
              "options": [ { "widthMm": 1800, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "NONE", "stockQty": 1, "mainImageKey": "%s" } ] }
            """.formatted(fridge.getId(), KEY1))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("OPTION_IN_USE"))
            .andExpect(jsonPath("$.errors[0].message").value(option.getProductCode()));
        em.flush();
        em.clear();
        mvc.perform(get("/api/v1/admin/product/" + productId).cookie(accessToken(Role.STAFF)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.options.length()").value(1))
            .andExpect(jsonPath("$.data.options[0].id").value(option.getId().intValue()));
    }

    // 재고품 옵션 하나에 재질·사양·이미지·상세 이미지·옵션 이미지를 모두 단 제품
    private int createSimple(String name, int widthMm) throws Exception {
        String response = create("""
            { "categoryId": %d, "name": "%s", "salesType": "STOCK", "manufacturer": "우성", "origin": "국산",
              "materials": ["STAINLESS"], "specs": [ { "name": "소비전력", "value": "1300W" } ],
              "imageKeys": ["%s"], "detailImageKeys": ["%s"],
              "options": [ { "widthMm": %d, "depthMm": 600, "heightMm": 800, "listPrice": 10000,
                             "discountType": "NONE", "stockQty": 2, "mainImageKey": "%s", "imageKeys": ["%s"] } ] }
            """.formatted(fridge.getId(), name, KEY1, KEY2, widthMm, KEY1, KEY2))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.id");
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/api/v1/admin/product").cookie(accessToken(Role.STAFF))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/product?" + query).cookie(accessToken(Role.STAFF)));
    }

    private ResultActions update(int id, String body) throws Exception {
        return mvc.perform(put("/api/v1/admin/product/" + id).cookie(accessToken(Role.STAFF))
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Cookie accessToken(Role role) {
        return new Cookie("access_token", jwtProvider.createAccessToken(1L, role));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("제품 수정 후 기존 옵션의 번호와 상품 코드를 유지하고 버전을 한 번 올린다")
    @CsvSource({
        "두 옵션 맞바꿈, 1200, 900, 1500, 0",
        "세 옵션 순환, 1200, 1500, 900, 0",
        "새 옵션이 비운 치수 사용, 1800, 1200, 1500, 900",
        "기존 옵션이 삭제한 치수 사용, 1200, 0, 1500, 0",
        "치수 그대로 재고만 수정, 900, 1200, 1500, 0"
    })
    void changeDimensions(String scenario, int first, int second, int third, int added) throws Exception {
        String template = """
            {"categoryId":%d,"name":"냉장고","salesType":"STOCK","manufacturer":"우성","origin":"국산",
             "options":[%s]}
            """;
        String created = create(template.formatted(fridge.getId(), String.join(",",
            optionBody(null, 900, 1), optionBody(null, 1200, 1), optionBody(null, 1500, 1))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.data.id");
        em.flush();
        em.clear();
        List<Long> ids = optionIds(id);
        List<String> options = new ArrayList<>();
        int[] widths = {first, second, third};
        for (int i = 0; i < widths.length; i++) {
            if (widths[i] != 0) {
                options.add(optionBody(ids.get(i), widths[i], 2));
            }
        }
        if (added != 0) {
            options.add(optionBody(null, added, 2));
        }
        update(id, template.formatted(fridge.getId(), String.join(",", options))).andExpect(status().isOk());
        em.flush();
        em.clear();

        List<Long> saved = optionIds(id);
        assertThat(saved).hasSize(options.size());
        for (int i = 0; i < widths.length; i++) {
            if (widths[i] == 0) {
                assertThat(saved).doesNotContain(ids.get(i));
            } else {
                assertOption(ids.get(i), i + 1, widths[i], 1);
            }
        }
        if (added != 0) {
            Long newId = saved.getLast();
            assertThat(ids).doesNotContain(newId);
            assertOption(newId, 4, added, 0);
        }
    }

    @Test
    @DisplayName("기존 옵션의 깊이만 수정하면 가로와 높이는 그대로 저장된다")
    void changeDepthOnly() throws Exception {
        String template = """
            {"categoryId":%d,"name":"냉장고","salesType":"STOCK","manufacturer":"우성","origin":"국산",
             "options":[%s]}
            """;
        String created = create(template.formatted(fridge.getId(), optionBody(null, 900, 1)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.data.id");
        em.flush();
        em.clear();
        Long optionId = optionIds(id).getFirst();

        update(id, template.formatted(fridge.getId(), optionBody(optionId, 900, 700, 1)))
            .andExpect(status().isOk());
        em.flush();
        em.clear();

        ProductOption saved = optionRepository.findById(optionId).orElseThrow();
        assertThat(saved.getDimensions().spec()).isEqualTo("900*700*800");
    }

    private List<Long> optionIds(int id) {
        return jdbc.queryForList("SELECT id FROM product_option WHERE product_id = ? ORDER BY option_no", Long.class, id);
    }

    private void assertOption(Long id, int number, int width, int version) {
        ProductOption option = optionRepository.findById(id).orElseThrow();
        assertThat(option.getProductCode()).isEqualTo("RFUR-00001-%02d".formatted(number));
        assertThat(option.getDimensions().spec()).isEqualTo(width + "*600*800");
        assertThat(option.getVersion()).isEqualTo(version);
    }

    private String optionBody(Long id, int width, int stock) {
        return optionBody(id, width, 600, stock);
    }

    private String optionBody(Long id, int width, int depth, int stock) {
        String existing = id == null ? "" : "\"id\":%d,\"version\":0,".formatted(id);
        return """
            {%s"widthMm":%d,"depthMm":%d,"heightMm":800,"listPrice":10000,
             "discountType":"NONE","stockQty":%d,"mainImageKey":"%s"}
            """.formatted(existing, width, depth, stock, KEY1);
    }
}
