package com.swkitchen.estimate.controller;

import static com.swkitchen.estimate.controller.EstimateControllerTest.expectFieldError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.category.domain.Category;
import com.swkitchen.category.repository.CategoryRepository;
import com.swkitchen.common.audit.PrivacyAuditLog;
import com.swkitchen.common.audit.PrivacyAuditLogRepository;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.common.storage.AttachmentType;
import com.swkitchen.common.storage.EstimateFileStorage;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateItem;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateItemRepository;
import com.swkitchen.estimate.repository.EstimateRepository;
import com.swkitchen.estimate.repository.EstimateRequestFileRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.domain.AccountStatus;
import com.swkitchen.member.domain.Gender;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.order.domain.PaymentMethod;
import com.swkitchen.order.domain.Recipient;
import com.swkitchen.order.domain.SalesOrder;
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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class AdminEstimateControllerTest {

    static final byte[] PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    EstimateRequestRepository requestRepository;

    @Autowired
    EstimateRepository estimateRepository;

    @Autowired
    PrivacyAuditLogRepository privacyAuditLogRepository;

    @Autowired
    AccountIdentityRepository identityRepository;

    @Autowired
    EstimateItemRepository itemRepository;

    @Autowired
    EstimateRequestFileRepository fileRepository;

    @Autowired
    EstimateFileStorage fileStorage;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ProductOptionRepository optionRepository;

    @Autowired
    SalesOrderRepository orderRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account x;
    Account y;
    Account admin;
    Account kim;
    EstimateRequest older;
    EstimateRequest newer;
    EstimateRequest xs;
    EstimateRequest ys;

    // 견적 요청 2건(김주방 경기 광주시, 이식당 서울 강남구), X 가 맡은 것 1건, Y 가 맡은 것 1건
    @BeforeEach
    void setUp() {
        x = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        y = accountRepository.save(Account.create("staff02", "hash", "최담당", Role.STAFF));
        admin = accountRepository.save(Account.create("admin01", "hash", "관리자", Role.ADMIN));
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        Account lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));

        older = requestRepository.save(EstimateRequest.create(kim, sheet(null, "경기", "광주시", LocalDate.of(2027, 1, 10))));
        newer = requestRepository.save(EstimateRequest.create(lee, sheet("강남 분식", "서울", "강남구", LocalDate.of(2026, 12, 20))));
        xs = requestRepository.save(EstimateRequest.create(kim, sheet("한끼식당 광주점", "경기", "광주시", null)));
        ys = requestRepository.save(EstimateRequest.create(lee, sheet("이식당 본점", "경기", "광주시", null)));
        em.flush();
        createdAt(older, "2026-11-18 10:00:00");
        createdAt(newer, "2026-11-19 10:00:00");
        createdAt(xs, "2026-11-17 10:00:00");
        createdAt(ys, "2026-11-16 10:00:00");
        // 맡기 기능이 아직 없어 상태를 직접 바꾼다
        jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED', staff_account_id = ? WHERE id = ?", x.getId(), xs.getId());
        jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED', staff_account_id = ? WHERE id = ?", y.getId(), ys.getId());
        em.clear();
    }

    @Test
    @DisplayName("견적 요청은 모든 직원에게 오래된 요청순으로 보인다. 견적서 칸은 비어 있다")
    void requestedTab() throws Exception {
        search(x, "status=REQUESTED&orderBy=CREATED_ASC")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue(), newer.getId().intValue())))
            .andExpect(jsonPath("$.data.content[0].customerName").value("김주방"))
            .andExpect(jsonPath("$.data.content[0].storeArea").value(25.0))
            .andExpect(jsonPath("$.data.content[0].staffName").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].totalAmount").doesNotExist());
        search(x, "status=REQUESTED&orderBy=OPEN_DATE_ASC")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue(), older.getId().intValue())));
    }

    @Test
    @DisplayName("견적 요청에서 정렬을 지정하지 않으면 최신 요청부터 보인다")
    void requestedDefaultsToNewestFirst() throws Exception {
        search(x, "status=REQUESTED")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue(), older.getId().intValue())));
    }

    @Test
    @DisplayName("관리자는 배정된 견적을 담당자 이름과 함께 본다")
    void assignedTab() throws Exception {
        search(admin, "status=ASSIGNED")
            .andExpect(jsonPath("$.data.content[0].staffName").value("박담당"))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue(), ys.getId().intValue())));
    }

    @Test
    @DisplayName("고객 이름·가게 이름으로 찾고 지역으로 거른다. 시·도 없이 시·군·구만 보내면 400 이다")
    void filter() throws Exception {
        search(x, "status=REQUESTED&keyword= 김주방 ")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
        search(x, "status=REQUESTED&keyword=분식")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue())));
        search(x, "status=REQUESTED&regionSido=경기&regionSigungu=광주시")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
        search(x, "status=REQUESTED&regionSigungu=광주시")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].message").value("시·도를 먼저 골라 주세요."));
    }

    @Test
    @DisplayName("견적 완료 상태에서는 견적일·수정일·합계를 준다")
    void quotedTab() throws Exception {
        EstimateRequest request = requestRepository.findById(xs.getId()).orElseThrow();
        estimateRepository.saveAndFlush(Estimate.create(
            request,
            request.getSheet().getKitchen(),
            request.getSheet().getAddress(),
            null,
            null,
            3_000_000,
            x,
            LocalDateTime.of(2026, 11, 24, 18, 0)));
        // 견적 완료 기능이 아직 없어 상태를 직접 바꾼다
        jdbc.update("UPDATE estimate_request SET status = 'QUOTED' WHERE id = ?", xs.getId());
        em.clear();

        search(x, "status=QUOTED")
            .andExpect(jsonPath("$.data.content[0].id").value(xs.getId()))
            .andExpect(jsonPath("$.data.content[0].quotedAt").value("2026-11-24T18:00:00+09:00"))
            .andExpect(jsonPath("$.data.content[0].revisedAt").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].totalAmount").value(3_000_000));
        search(y, "status=QUOTED")
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("견적 완료 목록은 최근 요청순이고 견적일 순서도 지정할 수 있다")
    void quotedOrder() throws Exception {
        // 먼저 요청한 ys 를 나중에 견적했다
        quote(xs, LocalDateTime.of(2026, 11, 20, 9, 0));
        quote(ys, LocalDateTime.of(2026, 11, 25, 9, 0));

        search(admin, "status=QUOTED")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue(), ys.getId().intValue())));
        search(admin, "status=QUOTED&orderBy=QUOTED_ASC")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue(), ys.getId().intValue())));
        search(admin, "status=QUOTED&orderBy=QUOTED_DESC")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(ys.getId().intValue(), xs.getId().intValue())));
    }

    private void quote(EstimateRequest target, LocalDateTime quotedAt) {
        EstimateRequest request = requestRepository.findById(target.getId()).orElseThrow();
        estimateRepository.saveAndFlush(Estimate.create(
            request, request.getSheet().getKitchen(), request.getSheet().getAddress(), null, null, 1_000_000, admin, quotedAt));
        jdbc.update("UPDATE estimate_request SET status = 'QUOTED' WHERE id = ?", target.getId());
        em.clear();
    }

    @Test
    @DisplayName("담당 배정을 누르면 내가 맡아 담당자 배정 상태가 되고 version 이 오른다. 견적 요청 목록에서 빠지고 메뉴의 요청 건수가 줄어든다")
    void assign() throws Exception {
        assign(older, x)
            .andExpect(status().isOk());

        assertThat(jdbc.queryForMap("SELECT status, staff_account_id, version, assigned_at IS NOT NULL AS assigned FROM estimate_request WHERE id = ?", older.getId()))
            .containsEntry("status", "ASSIGNED")
            .containsEntry("staff_account_id", x.getId())
            .containsEntry("version", 1)
            .containsEntry("assigned", 1L);
        search(x, "status=REQUESTED")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue())));
        mvc.perform(get("/api/v1/admin/estimate/requested-count").cookie(accessToken(x)))
            .andExpect(jsonPath("$.data.count").value(1));
    }

    @Test
    @DisplayName("이미 다른 담당자가 맡았으면 409 ESTIMATE_ALREADY_ASSIGNED, 취소됐으면 409 ESTIMATE_NOT_EDITABLE, 없으면 404 다")
    void assignNotAllowed() throws Exception {
        assign(older, x).andExpect(status().isOk());

        assign(older, y)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_ALREADY_ASSIGNED"));
        assertThat(jdbc.queryForObject("SELECT staff_account_id FROM estimate_request WHERE id = ?", Long.class, older.getId())).isEqualTo(x.getId());

        // 취소 기능은 고객 쪽에만 있어 상태를 직접 바꾼다
        jdbc.update("UPDATE estimate_request SET status = 'CANCELED' WHERE id = ?", newer.getId());
        assign(newer, y)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));

        mvc.perform(post("/api/v1/admin/estimate/{id}/assign", 999_999L).cookie(accessToken(y)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));
    }

    @Test
    @DisplayName("견적 요청 상태의 작성 화면은 모든 직원이 보지만 휴대폰 번호가 비어 있고, 맡으면 휴대폰 번호가 보인다")
    void detailPhoneAfterAssign() throws Exception {
        identityRepository.save(AccountIdentity.create(
            accountRepository.getReferenceById(kim.getId()), CryptoUtil.sha256("ci-kim"), LocalDate.of(1990, 5, 12), Gender.M, "01012345678", false, LocalDateTime.now()));
        em.flush();

        detail(older, y)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("REQUESTED"))
            .andExpect(jsonPath("$.data.customerName").value("김주방"))
            .andExpect(jsonPath("$.data.customerPhone").doesNotExist())
            .andExpect(jsonPath("$.data.request.requirement").value("4구 레인지가 필요합니다."))
            .andExpect(jsonPath("$.data.estimate").doesNotExist());

        assign(older, x).andExpect(status().isOk());
        detail(older, x)
            .andExpect(jsonPath("$.data.customerPhone").value("01012345678"))
            .andExpect(jsonPath("$.data.staffId").value(x.getId()))
            .andExpect(jsonPath("$.data.staffName").value("박담당"));
    }

    @Test
    @DisplayName("맡은 뒤의 견적은 다른 담당자에게 403 ESTIMATE_NOT_ASSIGNED_TO_ME 이고, 관리자는 본다. 없으면 404 다")
    void detailVisibility() throws Exception {
        detail(xs, y)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_ASSIGNED_TO_ME"));
        detail(xs, x).andExpect(status().isOk());
        detail(xs, admin).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"detail", "estimate", "cancel", "staff", "file"})
    @DisplayName("없는 견적 번호는 404, 숫자가 아닌 견적 번호는 400이다")
    void invalidEstimateId(String action) throws Exception {
        mvc.perform(adminRequest(action, "999999").cookie(accessToken(admin)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));
        mvc.perform(adminRequest(action, "abc").cookie(accessToken(admin)))
            .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"estimate", "cancel", "assign", "staff", "file"})
    @DisplayName("견적 처리와 첨부 열기는 비로그인 401, 고객 403이다")
    void staffOnly(String action) throws Exception {
        String id = (action.equals("assign") ? older : xs).getId().toString();
        mvc.perform(adminRequest(action, id)).andExpect(status().isUnauthorized());
        mvc.perform(adminRequest(action, id).cookie(accessToken(kim))).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder adminRequest(String action, String id) {
        String path = "/api/v1/admin/estimate/" + id;
        return switch (action) {
            case "detail" -> get(path);
            case "file" -> get(path + "/file/1");
            case "assign", "cancel" -> post(path + "/" + action);
            case "staff" -> patch(path + "/staff").contentType(MediaType.APPLICATION_JSON)
                .content("{\"staffId\": %d}".formatted(y.getId()));
            case "estimate" -> put(path + "/estimate").contentType(MediaType.APPLICATION_JSON)
                .content(EstimateCompleteControllerTest.body(null, """
                    [{"itemType": "CUSTOM", "itemName": "선반", "spec": "1800", "quantity": 1, "unitPrice": 150000}]
                    """));
            default -> throw new IllegalArgumentException(action);
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"ORDERED", "CANCELED"})
    @DisplayName("주문 완료나 취소 뒤에는 관리자가 담당자를 바꿀 수 없다")
    void closedStaffChange(String state) throws Exception {
        jdbc.update("UPDATE estimate_request SET status = ? WHERE id = ?", state, xs.getId());
        em.clear();
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM estimate_request WHERE id = ?", xs.getId());
        changeStaff(xs, admin, y.getId()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
        em.flush();
        assertThat(jdbc.queryForMap("SELECT * FROM estimate_request WHERE id = ?", xs.getId())).isEqualTo(before);
    }

    @Test
    @DisplayName("주문이 된 견적은 맡지 않은 담당자도 주문 상세에서 읽는다. 결제 창만 열린 시도는 주문으로 보지 않는다")
    void orderedEstimateVisibleToAllStaff() throws Exception {
        EstimateRequest request = requestRepository.findById(xs.getId()).orElseThrow();
        SalesOrder order = orderRepository.save(SalesOrder.create(
            kim,
            "01099998888",
            request,
            Recipient.of("김주방", "01012345678", Address.of("12773", "경기 광주시 오포로 00", "1층"), null),
            null,
            1_000_000,
            PaymentMethod.CARD,
            "pay-ordered-estimate",
            LocalDateTime.now().plusMinutes(10)));
        em.flush();

        detail(xs, y)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_ASSIGNED_TO_ME"));

        order.pay("20261216-0001", LocalDateTime.now());
        em.flush();

        detail(xs, y)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(xs.getId()));
    }

    @Test
    @DisplayName("견적서가 있으면 품목의 고정 단가와 함께 카탈로그 품목의 지금 판매가·보이는 수량을 준다")
    void detailWithEstimate() throws Exception {
        Category top = categoryRepository.save(Category.create(null, "작업대·싱크", "WS", 1));
        Category table = categoryRepository.save(Category.create(top, "작업대", "WT", 1));
        Product product = productRepository.save(
            Product.create(table, "스텐 작업대", SalesType.STOCK, "대성", "국산", "강직도 좋은 스텐 작업대", "WSWT-00016"));
        ProductOption workTable = optionRepository.save(ProductOption.create(
            product,
            null,
            new Dimensions(1500, 600, 800),
            Price.of(320_000, DiscountType.NONE, null),
            3,
            "products/a.jpg"));
        EstimateRequest request = requestRepository.findById(xs.getId()).orElseThrow();
        Estimate estimate = estimateRepository.save(Estimate.create(
            request,
            request.getSheet().getKitchen(),
            request.getSheet().getAddress(),
            LocalDate.of(2026, 12, 10),
            "현장을 보니 주방이 조금 넓습니다.",
            1_840_000,
            x,
            LocalDateTime.of(2026, 11, 24, 18, 0)));
        itemRepository.save(EstimateItem.catalog(estimate, 1, workTable, 2));
        itemRepository.save(EstimateItem.custom(estimate, 2, "맞춤 싱크대", "2400*700*850", 1, 1_200_000));
        em.flush();
        // 넣은 뒤 판매가가 올랐다. 견적서 단가는 그대로다
        jdbc.update("UPDATE product_option SET list_price = 350000, sale_price = 350000 WHERE id = ?", workTable.getId());
        em.clear();

        detail(xs, x)
            .andExpect(jsonPath("$.data.estimate.totalAmount").value(1_840_000))
            .andExpect(jsonPath("$.data.estimate.quotedAt").value("2026-11-24T18:00:00+09:00"))
            .andExpect(jsonPath("$.data.estimate.items[0].productOptionId").value(workTable.getId()))
            .andExpect(jsonPath("$.data.estimate.items[0].productCode").value("WSWT-00016-01"))
            .andExpect(jsonPath("$.data.estimate.items[0].unitPrice").value(320_000))
            .andExpect(jsonPath("$.data.estimate.items[0].amount").value(640_000))
            .andExpect(jsonPath("$.data.estimate.items[0].salePrice").value(350_000))
            .andExpect(jsonPath("$.data.estimate.items[0].visibleQty").value(3))
            .andExpect(jsonPath("$.data.estimate.items[1].itemType").value("CUSTOM"))
            .andExpect(jsonPath("$.data.estimate.items[1].productOptionId").doesNotExist())
            .andExpect(jsonPath("$.data.estimate.items[1].salePrice").doesNotExist());
    }

    @Test
    @DisplayName("직원 취소: 견적 요청은 아무 직원이나, 맡은 뒤에는 맡은 담당자만 취소한다. 이미 취소면 409 다")
    void cancelByStaff() throws Exception {
        cancel(older, y)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"));
        cancel(xs, y)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_ASSIGNED_TO_ME"));
        cancel(xs, x)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.staffName").value("박담당"));
        em.clear();
        cancel(xs, admin)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
    }

    @Test
    @DisplayName("첨부 열기·미리보기는 302 로 5분짜리 주소에 보낸다. 열기만 이용 기록에 남고, 남이 맡은 견적의 첨부는 403 이다")
    void openAndPreviewFile() throws Exception {
        String key = fileStorage.upload(PDF, AttachmentType.detect(PDF), kim.getId());
        EstimateRequest request = requestRepository.findById(xs.getId()).orElseThrow();
        Long fileId = fileRepository.save(EstimateRequestFile.create(request, key, "평면도.pdf", PDF.length, 1)).getId();
        em.flush();
        em.clear();
        privacyAuditLogRepository.deleteAll();

        mvc.perform(get("/api/v1/admin/estimate/{id}/file/{fileId}", xs.getId(), fileId).cookie(accessToken(x)))
            .andExpect(status().isFound())
            .andExpect(header().string("Location", containsString(key)));
        mvc.perform(get("/api/v1/admin/estimate/{id}/file/{fileId}/preview", xs.getId(), fileId).cookie(accessToken(x)))
            .andExpect(status().isFound())
            .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/api/v1/admin/estimate/{id}/file/{fileId}", xs.getId(), fileId).cookie(accessToken(y)))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/estimate/{id}/file/{fileId}", xs.getId(), fileId + 1).cookie(accessToken(x)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_FILE_NOT_FOUND"));

        assertThat(privacyAuditLogRepository.findAll())
            .extracting(PrivacyAuditLog::getPath)
            .noneMatch(path -> path.endsWith("/preview"))
            .contains("/api/v1/admin/estimate/%d/file/%d".formatted(xs.getId(), fileId));
    }

    @Test
    @DisplayName("상태를 생략하면 관리자는 견적 요청을 제외하고 배정 전에 취소된 견적도 본다")
    void adminSearchWithoutStatus() throws Exception {
        cancel(older, y).andExpect(status().isOk());

        search(admin, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(
                older.getId().intValue(), xs.getId().intValue(), ys.getId().intValue())));
        search(y, "")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(ys.getId().intValue())));
    }

    @Test
    @DisplayName("관리자는 견적을 상태·담당자·요청 기간·지역으로 거른다. 기본은 최신 요청순이다")
    void adminEstimateSearch() throws Exception {
        jdbc.update("UPDATE estimate_request SET status = 'CANCELED' WHERE id = ?", ys.getId());

        search(admin, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(
                xs.getId().intValue(), ys.getId().intValue())));
        search(admin, "staffId=" + y.getId())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(ys.getId().intValue())));
        search(admin, "status=CANCELED&staffId=" + y.getId())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(ys.getId().intValue())));
        search(admin, "status=CANCELED&staffId=" + x.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").isEmpty());
        search(admin, "status=REQUESTED&from=2026-11-17&to=2026-11-18")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
        search(admin, "from=2026-11-17&to=2026-11-18")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue())));
        search(admin, "regionSido=경기&regionSigungu=광주시&keyword=한끼")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue())));
        search(admin, "from=2026-11-19&to=2026-11-18")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("서울과 부산에 중구가 있으면 서울 중구 조회에는 서울 견적만, 부산 조회에는 부산 견적만 나온다")
    void distinguishSameDistrictBySido() throws Exception {
        String sql = "UPDATE estimate_request SET region_sido = ?, region_sigungu = '중구' WHERE id = ?";
        jdbc.update(sql, "서울", xs.getId());
        jdbc.update(sql, "부산", ys.getId());

        search(admin, "regionSido=서울&regionSigungu=중구")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue())));
        search(admin, "regionSido=부산")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(ys.getId().intValue())));
    }

    @Test
    @DisplayName("관리자가 담당자를 X 에서 Y 로 바꾸면 Y 의 목록에 나오고 X 의 목록에서 빠진다")
    void changeStaff() throws Exception {
        changeStaff(xs, admin, y.getId())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.staffName").value("최담당"));

        search(y, "status=ASSIGNED")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue(), ys.getId().intValue())));
        search(x, "status=ASSIGNED")
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("담당자 바꾸기: 담당자는 403, 견적 요청·취소는 409, 고객·정지 계정으로는 404 STAFF_NOT_FOUND 다")
    void changeStaffNotAllowed() throws Exception {
        Account suspended = accountRepository.save(Account.create("staff03", "hash", "정지담당", Role.STAFF));
        suspended.changeStatus(AccountStatus.SUSPENDED);
        em.flush();

        changeStaff(xs, x, y.getId())
            .andExpect(status().isForbidden());
        changeStaff(older, admin, y.getId())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
        changeStaff(xs, admin, kim.getId())
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("STAFF_NOT_FOUND"));
        changeStaff(xs, admin, suspended.getId())
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("STAFF_NOT_FOUND"));
    }

    @Test
    @DisplayName("메뉴의 견적 요청 개수는 아무도 맡지 않은 견적 수다")
    void requestedCount() throws Exception {
        mvc.perform(get("/api/v1/admin/estimate/requested-count").cookie(accessToken(y)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.count").value(2));
    }

    @Test
    @DisplayName("담당자는 상태 없이 요청일로 자기 견적을 거를 수 있다")
    void staffSearch() throws Exception {
        search(x, "from=2026-11-17&to=2026-11-17")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue())));
        search(x, "from=2026-11-18")
            .andExpect(jsonPath("$.data.content").isEmpty());
        search(x, "to=2026-11-16")
            .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    @DisplayName("담당자는 자신이나 다른 담당자의 번호로 검색하면 403 이다")
    void staffFilterForbidden() throws Exception {
        search(x, "staffId=" + x.getId())
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        search(x, "status=REQUESTED&staffId=" + y.getId())
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("고객은 403 이고 직원이 목록을 보면 이용 기록이 남는다")
    void permissionAndAudit() throws Exception {
        search(x, "").andExpect(status().isOk());
        search(kim, "").andExpect(status().isForbidden());

        assertThat(privacyAuditLogRepository.findAll())
            .extracting(PrivacyAuditLog::getUserId, PrivacyAuditLog::getPath)
            .contains(tuple("staff01", "/api/v1/admin/estimate"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"staffId=999999", "staffId={customer}", "status=REQUESTED&staffId={staff}", "keyword=없는가게"})
    @DisplayName("관리자 조회 조건에 맞는 견적이 없으면 빈 목록과 전체 0건을 돌려준다")
    void emptyAdminSearch(String query) throws Exception {
        expectEmptySearch(admin, query.replace("{customer}", kim.getId().toString()).replace("{staff}", x.getId().toString()));
    }

    private void expectEmptySearch(Account account, String query) throws Exception {
        search(account, query)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").isArray())
            .andExpect(jsonPath("$.data.content").isEmpty())
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ASSIGNED", "QUOTED", "ORDERED", "CANCELED"})
    @DisplayName("상태를 지정하거나 생략해도 담당자가 맡은 견적만 목록과 전체 건수에 들어간다")
    void staffVisibility(String state) throws Exception {
        jdbc.update("UPDATE estimate_request SET status = ? WHERE id IN (?, ?)", state, xs.getId(), ys.getId());
        if ("CANCELED".equals(state)) {
            cancel(older, y).andExpect(status().isOk());
        }

        expectOwnEstimate("status=" + state);
        expectOwnEstimate("");
    }

    private void expectOwnEstimate(String query) throws Exception {
        search(x, query)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[0].staffName").value("박담당"))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue())))
            .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"이식당", "별빛분식"})
    @DisplayName("다른 담당자의 고객 이름이나 가게 이름으로 찾아도 견적이 보이지 않는다")
    void otherStaffKeyword(String keyword) throws Exception {
        jdbc.update("UPDATE estimate_request SET store_name = ? WHERE id = ?", "별빛분식", ys.getId());
        expectEmptySearch(x, "status=ASSIGNED&keyword=" + keyword);
    }

    @Test
    @DisplayName("요청일은 시작일 자정부터 종료일 마지막 초까지 포함하고 다음 날 자정은 제외한다")
    void requestDay() throws Exception {
        cancel(older, y).andExpect(status().isOk());
        cancel(newer, y).andExpect(status().isOk());
        createdAt(newer, "2026-11-16 23:59:59");
        createdAt(xs, "2026-11-17 00:00:00");
        createdAt(ys, "2026-11-17 23:59:59");
        createdAt(older, "2026-11-18 00:00:00");

        search(admin, "from=2026-11-17&to=2026-11-17")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(ys.getId().intValue(), xs.getId().intValue())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"%", "_"})
    @DisplayName("검색어의 퍼센트와 밑줄은 가게 이름에 있는 문자 그대로 찾는다")
    void literalKeyword(String symbol) throws Exception {
        jdbc.update("UPDATE estimate_request SET store_name = ? WHERE id = ?", "한" + symbol + "끼", older.getId());
        jdbc.update("UPDATE estimate_request SET store_name = ? WHERE id = ?", "한X끼", newer.getId());

        search(x, "status=REQUESTED&keyword=한" + symbol + "끼")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREATED_ASC", "CREATED_DESC"})
    @DisplayName("요청 시각이 같으면 번호순으로 페이지를 나누고 조건에 맞는 전체 건수와 쪽수를 준다")
    void tiedPages(String orderBy) throws Exception {
        createdAt(newer, "2026-11-18 10:00:00");
        boolean lowerIdFirst = "CREATED_ASC".equals(orderBy);
        expectPage(orderBy, 1, lowerIdFirst ? older : newer);
        expectPage(orderBy, 2, lowerIdFirst ? newer : older);
    }

    private void expectPage(String orderBy, int page, EstimateRequest expected) throws Exception {
        search(admin, "status=REQUESTED&size=1&page=" + page + "&orderBy=" + orderBy)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(page))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(expected.getId().intValue())))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2));
    }

    @Test
    @DisplayName("마지막 쪽을 넘겨도 전체 건수를 유지하고 빈 목록을 준다")
    void pastLastPage() throws Exception {
        search(admin, "status=REQUESTED&size=1&page=3")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").isEmpty())
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2));
    }

    @Test
    @DisplayName("페이지 크기는 최대 100건이다")
    void pageSizeLimit() throws Exception {
        search(admin, "size=1000")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.size").value(100));
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUOTED_ASC", "QUOTED_DESC"})
    @DisplayName("견적일이 없는 견적은 정렬 방향과 관계없이 마지막에 온다")
    void missingQuoteDateLast(String orderBy) throws Exception {
        quote(xs, LocalDateTime.of(2026, 11, 20, 9, 0));

        search(admin, "orderBy=" + orderBy)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue(), ys.getId().intValue())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/admin/estimate", "/api/v1/admin/estimate/requested-count"})
    @DisplayName("로그인하지 않으면 견적 목록과 요청 건수 조회는 401이다")
    void unauthenticated(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("고객의 견적 요청 건수 조회는 403이다")
    void requestedCountForbidden() throws Exception {
        mvc.perform(get("/api/v1/admin/estimate/requested-count").cookie(accessToken(kim)))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("검색어·시·도·시·군·구 20자와 같은 날 기간은 받는다")
    void searchBoundary() throws Exception {
        String twenty = "가".repeat(20);
        String query = "keyword=%s&regionSido=%s&regionSigungu=%s".formatted(twenty, twenty, twenty);

        search(x, "status=REQUESTED&" + query).andExpect(status().isOk());
        search(admin, query + "&from=2026-12-01&to=2026-12-01").andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("estimateCases")
    @DisplayName("견적 목록 조회 조건이 틀리면 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void estimateValidation(String field, String query, String message) throws Exception {
        expectFieldError(search(admin, query), field, message);
    }

    static Stream<Arguments> estimateCases() {
        String long21 = "가".repeat(21);
        return Stream.of(
            Arguments.of("status", "status=PAID", "값이 올바르지 않습니다."),
            Arguments.of("staffId", "staffId=abc", "값이 올바르지 않습니다."),
            Arguments.of("from", "from=2026-13-01", "값이 올바르지 않습니다."),
            Arguments.of("from", "from=어제", "값이 올바르지 않습니다."),
            Arguments.of("to", "to=2026-02-31", "값이 올바르지 않습니다."),
            Arguments.of("orderBy", "orderBy=PRICE", "값이 올바르지 않습니다."),
            Arguments.of("keyword", "keyword=" + long21, "검색어는 20자 이하입니다."),
            Arguments.of("regionSido", "regionSido=" + long21, "시·도는 20자 이하입니다."),
            Arguments.of("regionSigungu", "regionSido=경기&regionSigungu=" + long21, "시·군·구는 20자 이하입니다."),
            Arguments.of("regionSidoChosen", "regionSigungu=광주시", "시·도를 먼저 골라 주세요."),
            Arguments.of("periodValid", "from=2026-12-02&to=2026-12-01", "요청 기간의 시작일이 끝날보다 늦습니다."));
    }

    @Test
    @DisplayName("담당자를 고르지 않고 바꾸면 400 이다")
    void changeStaffWithoutStaff() throws Exception {
        expectFieldError(changeStaff(xs, admin, null), "staffId", "담당자를 골라 주세요.");
    }

    private ResultActions cancel(EstimateRequest request, Account account) throws Exception {
        return mvc.perform(post("/api/v1/admin/estimate/{id}/cancel", request.getId()).cookie(accessToken(account)));
    }

    private ResultActions detail(EstimateRequest request, Account account) throws Exception {
        return mvc.perform(get("/api/v1/admin/estimate/{id}", request.getId()).cookie(accessToken(account)));
    }

    private ResultActions assign(EstimateRequest request, Account account) throws Exception {
        return mvc.perform(post("/api/v1/admin/estimate/{id}/assign", request.getId()).cookie(accessToken(account)));
    }

    private ResultActions changeStaff(EstimateRequest request, Account account, Long staffId) throws Exception {
        return mvc.perform(patch("/api/v1/admin/estimate/{id}/staff", request.getId())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"staffId\": %d}".formatted(staffId))
            .cookie(accessToken(account)));
    }

    private ResultActions search(Account account, String query) throws Exception {
        return mvc.perform(get("/api/v1/admin/estimate?" + query).cookie(accessToken(account)));
    }

    private void createdAt(EstimateRequest request, String at) {
        jdbc.update("UPDATE estimate_request SET created_at = ? WHERE id = ?", at, request.getId());
    }

    private static RequestSheet sheet(String storeName, String sido, String sigungu, LocalDate openDate) {
        return RequestSheet.of(
            BusinessType.KOREAN,
            StoreState.NEW,
            storeName,
            openDate,
            "한식 백반",
            Address.of("12773", "경기 광주시 오포읍 문형산길 00", "1층"),
            sido,
            sigungu,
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
}
