package com.swkitchen.estimate.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.audit.PrivacyAuditLog;
import com.swkitchen.common.audit.PrivacyAuditLogRepository;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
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
class AdminEstimateControllerTest {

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
        jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED', staff_id = ? WHERE id = ?", x.getId(), xs.getId());
        jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED', staff_id = ? WHERE id = ?", y.getId(), ys.getId());
        em.clear();
    }

    @Test
    @DisplayName("견적 요청 탭은 모든 직원에게 오래된 요청순으로 보인다. 견적서 칸은 비어 있다")
    void requestedTab() throws Exception {
        search(x, "status=REQUESTED")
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
    @DisplayName("담당자 배정 탭은 담당자에게 자기가 맡은 견적만, 관리자에게는 모두 담당자 이름과 함께 보인다")
    void assignedTab() throws Exception {
        search(x, "status=ASSIGNED")
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(xs.getId()))
            .andExpect(jsonPath("$.data.content[0].staffName").value("박담당"));
        search(x, "status=ASSIGNED&keyword=이식당")
            .andExpect(jsonPath("$.data.totalElements").value(0));
        search(admin, "status=ASSIGNED")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(xs.getId().intValue(), ys.getId().intValue())));
    }

    @Test
    @DisplayName("고객 이름·가게 이름으로 찾고 지역으로 거른다")
    void filter() throws Exception {
        search(x, "status=REQUESTED&keyword= 김주방 ")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
        search(x, "status=REQUESTED&keyword=분식")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(newer.getId().intValue())));
        search(x, "status=REQUESTED&regionSido=경기&regionSigungu=광주시")
            .andExpect(jsonPath("$.data.content[*].id").value(contains(older.getId().intValue())));
        search(x, "status=REQUESTED&keyword=100%")
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("견적 완료 탭은 견적일·수정일·합계를 준다")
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
            .andExpect(jsonPath("$.data.content[0].quotedAt").value("2026-11-24T18:00:00"))
            .andExpect(jsonPath("$.data.content[0].revisedAt").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].totalAmount").value(3_000_000));
        search(y, "status=QUOTED")
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("메뉴의 견적 요청 개수는 아무도 맡지 않은 견적 수다")
    void requestedCount() throws Exception {
        mvc.perform(get("/api/v1/admin/estimate/requested-count").cookie(accessToken(y)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.count").value(2));
    }

    @Test
    @DisplayName("탭이 없으면 400, 고객은 403 이다. 직원이 목록을 보면 이용 기록이 남는다")
    void permissionAndAudit() throws Exception {
        search(x, "")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        search(kim, "status=REQUESTED")
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/estimate/all").cookie(accessToken(x)))
            .andExpect(status().isForbidden());

        assertThat(privacyAuditLogRepository.findAll())
            .extracting(PrivacyAuditLog::getUserId, PrivacyAuditLog::getPath)
            .contains(tuple("staff01", "/api/v1/admin/estimate"));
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
