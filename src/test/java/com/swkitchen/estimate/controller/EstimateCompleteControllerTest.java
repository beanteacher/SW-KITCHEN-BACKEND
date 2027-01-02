package com.swkitchen.estimate.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static com.swkitchen.estimate.controller.EstimateControllerTest.expectFieldError;
import static com.swkitchen.estimate.controller.EstimateControllerTest.text;
import static com.swkitchen.estimate.controller.EstimateControllerTest.withField;
import static org.hamcrest.Matchers.contains;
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
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateRequestFileRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.estimate.service.EstimateService;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.OrderStatus;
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
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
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
class EstimateCompleteControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    EstimateRequestRepository requestRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    EstimateService estimateService;

    @Autowired
    EstimateRequestFileRepository fileRepository;

    @Autowired
    SalesOrderRepository orderRepository;

    @Autowired
    SalesOrderItemRepository orderItemRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account x;
    Account y;
    Account kim;
    EstimateRequest request;
    ProductOption workTable;
    ProductOption fridge;

    // 박담당(X)이 맡은 김주방의 견적. 재고품 작업대는 3개 있고, 신제품 냉장고는 재고를 세지 않는다
    @BeforeEach
    void setUp() throws Exception {
        x = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        x.changeStaffPhone("01055556666");
        y = accountRepository.save(Account.create("staff02", "hash", "최담당", Role.STAFF));
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        request = requestRepository.save(EstimateRequest.create(kim, sheet()));

        Category top = categoryRepository.save(Category.create(null, "작업대·싱크", "WS", 1));
        Category table = categoryRepository.save(Category.create(top, "작업대", "WT", 1));
        Product stock = productRepository.save(
            Product.create(table, "스텐 작업대", SalesType.STOCK, "대성", "국산", "강직도 좋은 스텐 작업대", "WSWT-00016"));
        workTable = optionRepository.save(ProductOption.create(
            stock,
            null,
            new Dimensions(1500, 600, 800),
            Price.of(320_000, DiscountType.NONE, null),
            3,
            "products/a.jpg"));
        Product brandNew = productRepository.save(
            Product.create(table, "업소용 냉장고", SalesType.NEW, "대성", "국산", "45박스", "WSWT-00017"));
        fridge = optionRepository.save(ProductOption.create(
            brandNew,
            "DS-45",
            new Dimensions(1260, 800, 1900),
            Price.of(1_800_000, DiscountType.NONE, null),
            null,
            "products/b.jpg"));
        em.flush();
        em.clear();
        mvc.perform(post("/api/v1/admin/estimate/{id}/assign", request.getId()).cookie(accessToken(x)))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("처음 완료하면 견적 완료 상태가 되고, 품목은 품명·규격순 번호를 받고, 재고품만 잡아 둔다. 고객 상세에 견적서가 보인다")
    void firstComplete() throws Exception {
        String items = """
            [ { "productOptionId": %d, "quantity": 2 },
              { "itemType": "CUSTOM", "itemName": "맞춤 싱크대", "spec": "2400*700*850", "quantity": 1, "unitPrice": 1200000 },
              { "productOptionId": %d, "quantity": 1, "unitPrice": 1 } ]
            """.formatted(workTable.getId(), fridge.getId());

        complete(x, null, items)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("QUOTED"))
            .andExpect(jsonPath("$.data.estimate.totalAmount").value(640_000 + 1_200_000 + 1_800_000))
            .andExpect(jsonPath("$.data.estimate.revisedAt").doesNotExist())
            .andExpect(jsonPath("$.data.estimate.items[*].itemName").value(contains("맞춤 싱크대", "스텐 작업대", "업소용 냉장고")))
            .andExpect(jsonPath("$.data.estimate.items[*].lineNo").value(contains(1, 2, 3)))
            .andExpect(jsonPath("$.data.estimate.items[1].unitPrice").value(320_000))
            .andExpect(jsonPath("$.data.estimate.items[1].spec").value("1500*600*800"))
            .andExpect(jsonPath("$.data.estimate.items[2].unitPrice").value(1_800_000));

        assertThat(reservedQty(workTable)).isEqualTo(2);
        assertThat(reservedQty(fridge)).isZero();
        mvc.perform(get("/api/v1/estimate/{id}", request.getId()).cookie(accessToken(kim)))
            .andExpect(jsonPath("$.data.assignedAt").exists())
            .andExpect(jsonPath("$.data.staffName").value("박담당"))
            .andExpect(jsonPath("$.data.staffPhone").value("01055556666"))
            .andExpect(jsonPath("$.data.estimate.hasCustomItem").value(true))
            .andExpect(jsonPath("$.data.estimate.staffName").value("박담당"))
            .andExpect(jsonPath("$.data.estimate.items[1].productCode").doesNotExist())
            .andExpect(jsonPath("$.data.estimate.items[1].amount").value(640_000));
    }

    @Test
    @DisplayName("다시 완료하면 남긴 품목은 번호와 고정 단가를 그대로 두고 수량만 바꾸며, 잡아 둔 수량은 차이만큼 바뀌고 수정일이 찍힌다")
    void reComplete() throws Exception {
        String first = complete(x, null, """
            [ { "productOptionId": %d, "quantity": 2 },
              { "itemType": "CUSTOM", "itemName": "맞춤 싱크대", "spec": "2400*700*850", "quantity": 1, "unitPrice": 1200000 } ]
            """.formatted(workTable.getId()))
            .andReturn().getResponse().getContentAsString();
        String quotedAt = JsonPath.read(first, "$.data.estimate.quotedAt");
        Integer tableItemId = JsonPath.read(first, "$.data.estimate.items[1].id");
        // 그사이 판매가가 올랐다
        jdbc.update("UPDATE product_option SET list_price = 350000, sale_price = 350000 WHERE id = ?", workTable.getId());
        em.clear();

        String second = complete(x, quotedAt, """
            [ { "id": %d, "quantity": 1, "unitPrice": 1 },
              { "itemType": "CUSTOM", "itemName": "가스 배관", "spec": "현장 시공", "quantity": 1, "unitPrice": 300000 } ]
            """.formatted(tableItemId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estimate.quotedAt").value(quotedAt))
            .andExpect(jsonPath("$.data.estimate.revisedAt").exists())
            .andExpect(jsonPath("$.data.estimate.items[*].itemName").value(contains("가스 배관", "스텐 작업대")))
            .andExpect(jsonPath("$.data.estimate.items[1].id").value(tableItemId))
            .andExpect(jsonPath("$.data.estimate.items[1].unitPrice").value(320_000))
            .andExpect(jsonPath("$.data.estimate.items[1].salePrice").value(350_000))
            .andExpect(jsonPath("$.data.estimate.totalAmount").value(320_000 + 300_000))
            .andReturn().getResponse().getContentAsString();

        assertThat(reservedQty(workTable)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_item", Integer.class)).isEqualTo(2);

        // 다음 화면은 이번 수정일로 연다. 같은 값을 보내면 다시 완료된다. 응답 시각에는 +09:00 이 붙어 있다
        String revisedAt = JsonPath.read(second, "$.data.estimate.revisedAt");
        assertThat(revisedAt).endsWith("+09:00");
        complete(x, revisedAt, "[ { \"id\": %d, \"quantity\": 1 } ]".formatted(tableItemId))
            .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"0, 3", "1, 2"})
    @DisplayName("다시 완료할 때 내 견적이 잡은 수량은 쓸 수 있고 다른 견적의 수량은 쓸 수 없다")
    void availableOnRevision(int otherQty, int available) throws Exception {
        if (otherQty > 0) {
            EstimateRequest other = requestRepository.saveAndFlush(
                EstimateRequest.create(accountRepository.getReferenceById(kim.getId()), sheet()));
            em.clear();
            mvc.perform(post("/api/v1/admin/estimate/{id}/assign", other.getId()).cookie(accessToken(x)))
                .andExpect(status().isOk());
            complete(other, x, body(null, tableItems(otherQty))).andExpect(status().isOk());
        }
        String first = complete(x, null, tableItems(available)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(first, "$.data.estimate.items[0].id");
        String quoted = JsonPath.read(first, "$.data.estimate.quotedAt");
        String kept = """
            [{"id": %d, "quantity": %d}]
            """;
        String second = complete(x, quoted, kept.formatted(id, available)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertThat(reservedQty(workTable)).isEqualTo(3);
        String revised = JsonPath.read(second, "$.data.estimate.revisedAt");
        complete(x, revised, kept.formatted(id, available + 1))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_STOCK_SHORT"))
            .andExpect(jsonPath("$.errors[0].message").value("남은 수량 " + available));
        assertThat(reservedQty(workTable)).isEqualTo(3);
    }

    private String tableItems(int quantity) {
        return """
            [{"productOptionId": %d, "quantity": %d}]
            """.formatted(workTable.getId(), quantity);
    }

    @Test
    @DisplayName("같은 품목을 두 번 보내면 뒤 칸을 알리고 견적서와 잡아 둔 수량을 유지한다")
    void repeatedItem() throws Exception {
        String first = complete(x, null, tableItems(2)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(first, "$.data.estimate.items[0].id");
        String quoted = JsonPath.read(first, "$.data.estimate.quotedAt");
        Map<String, Object> estimate = jdbc.queryForMap("SELECT * FROM estimate");
        Map<String, Object> item = jdbc.queryForMap("SELECT * FROM estimate_item");

        complete(x, quoted, """
            [{"id": %d, "quantity": 1}, {"id": %d, "quantity": 2}]
            """.formatted(id, id))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("ESTIMATE_ITEM_NOT_IN_ESTIMATE"))
            .andExpect(jsonPath("$.errors[0].field").value("items[1].id"));
        assertThat(jdbc.queryForMap("SELECT * FROM estimate")).isEqualTo(estimate);
        assertThat(jdbc.queryForMap("SELECT * FROM estimate_item")).isEqualTo(item);
        assertThat(reservedQty(workTable)).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"완료", "취소"})
    @DisplayName("주문 완료 뒤에는 담당자가 다시 완료하거나 취소해도 요청서와 견적서가 바뀌지 않는다")
    void orderedEstimate(String action) throws Exception {
        String first = complete(x, null, tableItems(2)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String quoted = JsonPath.read(first, "$.data.estimate.quotedAt");
        jdbc.update("UPDATE estimate_request SET status = 'ORDERED' WHERE id = ?", request.getId());
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM estimate_request");
        Map<String, Object> estimate = jdbc.queryForMap("SELECT * FROM estimate");
        Map<String, Object> item = jdbc.queryForMap("SELECT * FROM estimate_item");

        ResultActions result = action.equals("완료") ? complete(x, quoted, tableItems(1))
            : mvc.perform(post("/api/v1/admin/estimate/{id}/cancel", request.getId()).cookie(accessToken(x)));
        result.andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
        em.flush();
        assertThat(jdbc.queryForMap("SELECT * FROM estimate_request")).isEqualTo(before);
        assertThat(jdbc.queryForMap("SELECT * FROM estimate")).isEqualTo(estimate);
        assertThat(jdbc.queryForMap("SELECT * FROM estimate_item")).isEqualTo(item);
        assertThat(reservedQty(workTable)).isEqualTo(2);
    }

    @Test
    @DisplayName("작업대를 빼고 주문제작품을 고치면 작업대 재고가 풀리고 같은 품목 번호로 금액을 다시 계산한다")
    void reviseCustomItem() throws Exception {
        String first = complete(x, null, """
            [{"productOptionId": %d, "quantity": 2},
             {"itemType": "CUSTOM", "itemName": "맞춤 싱크대", "spec": "2400", "quantity": 2, "unitPrice": 100000}]
            """.formatted(workTable.getId())).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertThat(reservedQty(workTable)).isEqualTo(2);
        Integer id = JsonPath.read(first, "$.data.estimate.items[0].id");
        String quoted = JsonPath.read(first, "$.data.estimate.quotedAt");

        complete(x, quoted, """
            [{"id": %d, "itemType": "CUSTOM", "itemName": "맞춤 선반", "spec": "1800", "quantity": 2, "unitPrice": 150000}]
            """.formatted(id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estimate.items.length()").value(1))
            .andExpect(jsonPath("$.data.estimate.items[0].id").value(id))
            .andExpect(jsonPath("$.data.estimate.items[0].itemName").value("맞춤 선반"))
            .andExpect(jsonPath("$.data.estimate.items[0].spec").value("1800"))
            .andExpect(jsonPath("$.data.estimate.items[0].unitPrice").value(150000))
            .andExpect(jsonPath("$.data.estimate.totalAmount").value(300000));
        assertThat(reservedQty(workTable)).isZero();
    }

    @Test
    @DisplayName("화면을 연 뒤 다른 사람이 먼저 완료했으면 409 ESTIMATE_MODIFIED 이고 덮어쓰지 않는다")
    void modified() throws Exception {
        Account admin = accountRepository.save(Account.create("admin01", "hash", "관리자", Role.ADMIN));
        String items = "[ { \"productOptionId\": %d, \"quantity\": 1 } ]".formatted(workTable.getId());
        // 담당자와 관리자가 둘 다 견적서가 없을 때 화면을 열었고, 관리자가 먼저 완료했다
        complete(admin, null, items).andExpect(status().isOk());

        complete(x, null, "[ { \"productOptionId\": %d, \"quantity\": 3 } ]".formatted(workTable.getId()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_MODIFIED"));
        assertThat(reservedQty(workTable)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"STOCK", "USED"})
    @DisplayName("재고품과 중고품 수량이 모자라면 남은 수량을 알리고 아무것도 저장하지 않는다")
    void stockShort(String type) throws Exception {
        jdbc.update("UPDATE product SET sales_type = ? WHERE id = ?", type, workTable.getProduct().getId());
        complete(x, null, """
            [ { "productOptionId": %d, "quantity": 2 },
              { "productOptionId": %d, "quantity": 2 } ]
            """.formatted(workTable.getId(), workTable.getId()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_STOCK_SHORT"))
            .andExpect(jsonPath("$.errors[*].field").value(contains("items[0].quantity", "items[1].quantity")))
            .andExpect(jsonPath("$.errors[0].message").value("남은 수량 3"));

        assertThat(reservedQty(workTable)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM estimate_request", String.class)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("다른 담당자는 403, 없는 옵션은 400 OPTION_NOT_FOUND, 남의 품목 번호는 400, 주문제작품 칸이 비면 400 이다")
    void invalid() throws Exception {
        complete(y, null, "[ { \"productOptionId\": %d, \"quantity\": 1 } ]".formatted(workTable.getId()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_ASSIGNED_TO_ME"));
        complete(x, null, "[ { \"productOptionId\": 999999, \"quantity\": 1 } ]")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OPTION_NOT_FOUND"))
            .andExpect(jsonPath("$.errors[0].field").value("items[0].productOptionId"));
        complete(x, null, "[ { \"id\": 999999, \"quantity\": 1 } ]")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("ESTIMATE_ITEM_NOT_IN_ESTIMATE"));
        complete(x, null, "[ { \"itemType\": \"CUSTOM\", \"itemName\": \"맞춤 싱크대\", \"quantity\": 1 } ]")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        complete(x, null, "[]")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("견적 요청·취소 상태에서는 409 ESTIMATE_NOT_EDITABLE 이다. 고객은 견적 완료 뒤 취소할 수 없고 잡아 둔 수량도 그대로다")
    void notEditableAndCancel() throws Exception {
        complete(x, null, "[ { \"productOptionId\": %d, \"quantity\": 2 } ]".formatted(workTable.getId()))
            .andExpect(status().isOk());
        assertThat(reservedQty(workTable)).isEqualTo(2);

        mvc.perform(post("/api/v1/estimate/{id}/cancel", request.getId()).cookie(accessToken(kim)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
        em.clear();
        assertThat(reservedQty(workTable)).isEqualTo(2);

        mvc.perform(post("/api/v1/admin/estimate/{id}/cancel", request.getId()).cookie(accessToken(x)))
            .andExpect(status().isOk());
        em.clear();
        complete(x, null, "[ { \"productOptionId\": %d, \"quantity\": 1 } ]".formatted(workTable.getId()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));

        EstimateRequest requested = requestRepository.save(EstimateRequest.create(accountRepository.getReferenceById(kim.getId()), sheet()));
        em.flush();
        mvc.perform(put("/api/v1/admin/estimate/{id}/estimate", requested.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(null, "[ { \"productOptionId\": %d, \"quantity\": 1 } ]".formatted(workTable.getId())))
                .cookie(accessToken(x)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"STOCK", "USED"})
    @DisplayName("재고품과 중고품은 완료하면 잡아 두고 직원이 취소하면 돌려준다")
    void cancelByStaffReleases(String type) throws Exception {
        jdbc.update("UPDATE product SET sales_type = ? WHERE id = ?", type, workTable.getProduct().getId());
        em.clear();
        complete(x, null, "[ { \"productOptionId\": %d, \"quantity\": 3 } ]".formatted(workTable.getId()))
            .andExpect(status().isOk());

        assertThat(reservedQty(workTable)).isEqualTo(3);

        mvc.perform(post("/api/v1/admin/estimate/{id}/cancel", request.getId()).cookie(accessToken(x)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"));
        em.clear();

        assertThat(reservedQty(workTable)).isZero();

        estimateService.deleteForWithdrawal(kim.getId());
        em.flush();
        assertThat(reservedQty(workTable)).isZero();
    }

    @Test
    @DisplayName("옵션을 잡아 둔 견적 목록: 내 견적은 가게 이름·지역·요청일과 함께, 남의 견적은 담당자·수량만 준다. 관리자는 모두 고칠 수 있다. 결제 대기 장바구니 주문의 수량 합도 준다")
    void reservations() throws Exception {
        complete(x, null, """
            [ { "productOptionId": %d, "quantity": 1 }, { "productOptionId": %d, "quantity": 1 } ]
            """.formatted(workTable.getId(), workTable.getId())).andExpect(status().isOk());
        EstimateRequest ysRequest = requestRepository.save(EstimateRequest.create(accountRepository.getReferenceById(kim.getId()), sheet()));
        em.flush();
        mvc.perform(post("/api/v1/admin/estimate/{id}/assign", ysRequest.getId()).cookie(accessToken(y)));
        em.clear();
        mvc.perform(put("/api/v1/admin/estimate/{id}/estimate", ysRequest.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(null, "[ { \"productOptionId\": %d, \"quantity\": 1 } ]".formatted(workTable.getId())))
                .cookie(accessToken(y)))
            .andExpect(status().isOk());
        Account admin = accountRepository.save(Account.create("admin01", "hash", "관리자", Role.ADMIN));
        cartOrder(OrderStatus.PAYMENT_PENDING, 2);
        cartOrder(OrderStatus.EXPIRED, 5);   // 끝난 시도는 세지 않는다
        em.flush();
        em.clear();

        mvc.perform(get("/api/v1/admin/product/option/{optionId}/reservation", workTable.getId()).cookie(accessToken(x)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estimates.length()").value(2))
            .andExpect(jsonPath("$.data.estimates[0].estimateRequestId").value(request.getId()))
            .andExpect(jsonPath("$.data.estimates[0].quantity").value(2))
            .andExpect(jsonPath("$.data.estimates[0].editable").value(true))
            .andExpect(jsonPath("$.data.estimates[0].mine").value(true))
            .andExpect(jsonPath("$.data.estimates[0].storeName").value("한끼식당 광주점"))
            .andExpect(jsonPath("$.data.estimates[1].staffName").value("최담당"))
            .andExpect(jsonPath("$.data.estimates[1].editable").value(false))
            .andExpect(jsonPath("$.data.estimates[1].mine").value(false))
            .andExpect(jsonPath("$.data.estimates[1].storeName").doesNotExist())
            .andExpect(jsonPath("$.data.estimates[1].createdAt").doesNotExist())
            .andExpect(jsonPath("$.data.pendingOrderQty").value(2));
        mvc.perform(get("/api/v1/admin/product/option/{optionId}/reservation", workTable.getId()).cookie(accessToken(admin)))
            .andExpect(jsonPath("$.data.estimates[*].editable").value(contains(true, true)))
            .andExpect(jsonPath("$.data.estimates[*].mine").value(contains(false, false)));
        mvc.perform(get("/api/v1/admin/product/option/{optionId}/reservation", workTable.getId()).cookie(accessToken(kim)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("탈퇴 정리: 주문 완료가 아닌 견적과 견적서·품목·첨부를 지우고 잡아 둔 수량을 되돌린다. 주문 완료 견적은 남긴다")
    void deleteForWithdrawal() throws Exception {
        complete(x, null, "[ { \"productOptionId\": %d, \"quantity\": 2 } ]".formatted(workTable.getId()))
            .andExpect(status().isOk());
        Account customer = accountRepository.getReferenceById(kim.getId());
        EstimateRequest requested = requestRepository.save(EstimateRequest.create(customer, sheet()));
        fileRepository.save(EstimateRequestFile.create(requested, "estimates/00000000-0000-0000-0000-000000000000.pdf", "평면도.pdf", 10, 1));
        EstimateRequest ordered = requestRepository.save(EstimateRequest.create(customer, sheet()));
        em.flush();
        // 주문 기능이 아직 없어 상태를 직접 바꾼다
        jdbc.update("UPDATE estimate_request SET status = 'ORDERED', staff_account_id = ? WHERE id = ?", x.getId(), ordered.getId());
        em.clear();

        estimateService.deleteForWithdrawal(kim.getId());
        em.flush();
        em.clear();

        assertThat(jdbc.queryForList("SELECT id FROM estimate_request", Long.class)).containsExactly(ordered.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_item", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_request_file", Integer.class)).isZero();
        assertThat(reservedQty(workTable)).isZero();
    }

    // 요청마다 새로 읽는 실제와 같게, 요청 사이에 읽어 둔 엔티티를 비운다
    /** 장바구니 주문 시도. 결제 대기 수량 합에 들어가는지만 보므로 상태만 맞춘다 */
    @Test
    @DisplayName("평수·글자 수·수량·단가·품목 줄 수 끝값은 받는다")
    void completeBoundary() throws Exception {
        String longCustom = "{\"itemType\": \"CUSTOM\", \"itemName\": %s, \"spec\": %s, \"quantity\": 999, \"unitPrice\": 0}"
            .formatted(text(100), text(50));
        String priceyCustom = "{\"itemType\": \"CUSTOM\", \"itemName\": \"맞춤 싱크대\", \"spec\": \"2400\", \"quantity\": 1, \"unitPrice\": 999999999}";
        String rest = IntStream.range(0, 98)
            .mapToObj(i -> "{\"itemType\": \"CUSTOM\", \"itemName\": \"선반 %d\", \"spec\": \"900\", \"quantity\": 1, \"unitPrice\": 0}".formatted(i))
            .collect(Collectors.joining(","));
        String body = body(null, "[" + longCustom + "," + priceyCustom + "," + rest + "]");
        String[][] fields = {
            {"storeArea", "9999.9"},
            {"kitchenArea", "0.1"},
            {"address", text(200)},
            {"addressDetail", text(50)},
            {"staffComment", text(2000)}
        };
        for (String[] field : fields) {
            body = withField(body, field[0], field[1]);
        }

        complete(x, body)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estimate.items.length()").value(100));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource({"completeCases", "itemCases"})
    @DisplayName("견적서 칸이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void completeValidation(String field, String json, String message) throws Exception {
        String body = body(null, "[ { \"productOptionId\": %d, \"quantity\": 1 } ]".formatted(fridge.getId()));

        expectFieldError(complete(x, withField(body, field, json)), field, message);
    }

    static Stream<Arguments> completeCases() {
        String items101 = "[" + String.join(",", Collections.nCopies(101, "{\"itemType\": \"CUSTOM\", \"itemName\": \"선반\", \"spec\": \"900\", \"quantity\": 1, \"unitPrice\": 0}")) + "]";
        return Stream.of(
            Arguments.of("storeArea", "null", "매장 평수를 입력해 주세요."),
            Arguments.of("storeArea", "0.0", "평수는 0.1~9,999.9평입니다."),
            Arguments.of("storeArea", "10000.0", "평수는 0.1~9,999.9평입니다."),
            Arguments.of("storeArea", "6.55", "평수는 소수 첫째 자리까지입니다."),
            Arguments.of("kitchenArea", "null", "주방 평수를 입력해 주세요."),
            Arguments.of("kitchenArea", "0.0", "평수는 0.1~9,999.9평입니다."),
            Arguments.of("kitchenArea", "10000.0", "평수는 0.1~9,999.9평입니다."),
            Arguments.of("kitchenArea", "6.55", "평수는 소수 첫째 자리까지입니다."),
            Arguments.of("gasType", "null", "가스 종류를 골라 주세요."),
            Arguments.of("zipCode", "null", "주소를 검색해 주세요."),
            Arguments.of("zipCode", "\"1234\"", "우편번호 형식이 맞지 않습니다."),
            Arguments.of("address", "\" \"", "주소를 검색해 주세요."),
            Arguments.of("address", text(201), "주소는 200자 이하입니다."),
            Arguments.of("addressDetail", "\" \"", "상세 주소를 입력해 주세요."),
            Arguments.of("addressDetail", text(51), "상세 주소는 50자 이하입니다."),
            Arguments.of("staffComment", text(2001), "담당자 의견은 2,000자 이하입니다."),
            Arguments.of("items", "null", "품목을 넣어 주세요."),
            Arguments.of("items", "[]", "품목은 1~100줄입니다."),
            Arguments.of("items", items101, "품목은 1~100줄입니다."),
            Arguments.of("items[0]", "[null]", "품목을 넣어 주세요."));
    }

    // 품목 한 줄. 칸 이름은 items[0].{칸}
    static Stream<Arguments> itemCases() {
        String custom = "{\"itemType\": \"CUSTOM\", \"itemName\": %s, \"spec\": %s, \"quantity\": %s, \"unitPrice\": %s}";
        return Stream.of(
            Arguments.of("items[0].itemName", "[" + custom.formatted(text(101), "\"900\"", "1", "0") + "]", "품명은 100자 이하입니다."),
            Arguments.of("items[0].spec", "[" + custom.formatted("\"선반\"", text(51), "1", "0") + "]", "규격은 50자 이하입니다."),
            Arguments.of("items[0].quantity", "[" + custom.formatted("\"선반\"", "\"900\"", "null", "0") + "]", "수량을 입력해 주세요."),
            Arguments.of("items[0].quantity", "[" + custom.formatted("\"선반\"", "\"900\"", "0", "0") + "]", "수량은 1~999입니다."),
            Arguments.of("items[0].quantity", "[" + custom.formatted("\"선반\"", "\"900\"", "1000", "0") + "]", "수량은 1~999입니다."),
            Arguments.of("items[0].unitPrice", "[" + custom.formatted("\"선반\"", "\"900\"", "1", "-1") + "]", "단가는 0~999,999,999원입니다."),
            Arguments.of("items[0].unitPrice", "[" + custom.formatted("\"선반\"", "\"900\"", "1", "1000000000") + "]", "단가는 0~999,999,999원입니다."),
            Arguments.of("items[0].kindChosen", "[{\"quantity\": 1}]", "품목을 골라 주세요."),
            Arguments.of("items[0].customFilled", "[" + custom.formatted("\"선반\"", "\" \"", "1", "0") + "]", "주문제작품은 품명·규격·단가를 입력해 주세요."),
            Arguments.of("items[0].customFilled", "[" + custom.formatted("\"선반\"", "\"900\"", "1", "null") + "]", "주문제작품은 품명·규격·단가를 입력해 주세요."));
    }

    private void cartOrder(OrderStatus status, int quantity) {
        SalesOrder order = orderRepository.save(SalesOrder.create(
            accountRepository.getReferenceById(kim.getId()),
            "01099998888",
            null,
            Recipient.of("홍길동", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            320_000L * quantity,
            PaymentMethod.CARD,
            "pay-" + status,
            LocalDateTime.now().plusMinutes(10)));
        orderItemRepository.save(SalesOrderItem.catalog(order, 1, workTable, quantity));
        if (status == OrderStatus.EXPIRED) {
            order.expire();
        }
    }

    private ResultActions complete(Account account, String basedOn, String items) throws Exception {
        return complete(account, body(basedOn, items));
    }

    private ResultActions complete(Account account, String body) throws Exception {
        return complete(request, account, body);
    }

    private ResultActions complete(EstimateRequest target, Account account, String body) throws Exception {
        em.flush();
        em.clear();
        ResultActions result = mvc.perform(put("/api/v1/admin/estimate/{id}/estimate", target.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .cookie(accessToken(account)));
        em.flush();
        em.clear();
        return result;
    }

    private int reservedQty(ProductOption option) {
        return jdbc.queryForObject("SELECT reserved_qty FROM product_option WHERE id = ?", Integer.class, option.getId());
    }

    static String body(String basedOn, String items) {
        String based = basedOn == null ? "null" : "\"" + basedOn + "\"";
        return """
            {
              "basedOn": %s,
              "storeArea": 25.0, "kitchenArea": 7.0, "gasType": "LNG", "powerType": "THREE",
              "zipCode": "12773", "address": "경기 광주시 오포읍 문형산길 00", "addressDetail": "1층",
              "deliveryDate": "2026-12-10", "staffComment": "현장을 보니 주방이 조금 넓습니다.",
              "items": %s
            }
            """.formatted(based, items);
    }

    private static RequestSheet sheet() {
        return RequestSheet.of(
            BusinessType.KOREAN,
            StoreState.NEW,
            "한끼식당 광주점",
            null,
            null,
            Address.of("12773", "경기 광주시 오포읍 문형산길 00", "1층"),
            "경기",
            "광주시",
            "1",
            false,
            null,
            KitchenSpec.of(new BigDecimal("25.0"), new BigDecimal("6.5"), GasType.LNG, null),
            "4구 레인지가 필요합니다.",
            LocalDateTime.of(2026, 11, 20, 15, 0),
            null);
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    @Test
    @DisplayName("견적 완료와 수정 때 품명과 규격의 900이 큰 숫자보다 앞 번호로 저장된다")
    void numericLineNumbers() throws Exception {
        String first = complete(x, null, """
            [{"itemType":"CUSTOM","itemName":"1조 싱크대 1000","spec":"1000","quantity":1,"unitPrice":10000},
             {"itemType":"CUSTOM","itemName":"1조 싱크대 900","spec":"900","quantity":1,"unitPrice":10000}]
            """).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertStoredLines("900", "1000");

        String quotedAt = JsonPath.read(first, "$.data.estimate.quotedAt");
        complete(x, quotedAt, """
            [{"itemType":"CUSTOM","itemName":"싱크대","spec":"1200 × 700","quantity":1,"unitPrice":10000},
             {"itemType":"CUSTOM","itemName":"싱크대","spec":"900 × 700","quantity":1,"unitPrice":10000}]
            """).andExpect(status().isOk());
        assertStoredLines("900 × 700", "1200 × 700");
    }

    private void assertStoredLines(String first, String second) {
        assertThat(jdbc.queryForList("""
            SELECT CONCAT(i.line_no, '-', i.spec) FROM estimate_item i
            JOIN estimate e ON e.id = i.estimate_id WHERE e.estimate_request_id = ? ORDER BY i.line_no
            """, String.class, request.getId())).containsExactly("1-" + first, "2-" + second);
    }
}
