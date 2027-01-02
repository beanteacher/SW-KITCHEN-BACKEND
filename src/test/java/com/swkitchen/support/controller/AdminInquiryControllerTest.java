package com.swkitchen.support.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.audit.PrivacyAuditLog;
import com.swkitchen.common.audit.PrivacyAuditLogRepository;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.support.domain.InquiryKind;
import com.swkitchen.support.domain.SupportInquiry;
import com.swkitchen.support.repository.SupportInquiryRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
class AdminInquiryControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    SupportInquiryRepository inquiryRepository;

    @Autowired
    PrivacyAuditLogRepository privacyAuditLogRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Account staff;
    Account admin;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        admin = accountRepository.save(Account.create("admin01", "hash", "최관리", Role.ADMIN));
    }

    @Test
    @DisplayName("담당자·관리자는 모든 게시판의 문의를 최신순으로 보고, 고객 이름만 받는다")
    void searchAll() throws Exception {
        save(InquiryKind.GENERAL, "첫째", 3);
        save(InquiryKind.CUSTOM, "둘째", 2);
        save(InquiryKind.AS, "셋째", 1);

        for (Account account : List.of(staff, admin)) {
            mvc.perform(get("/api/v1/admin/inquiry").cookie(accessToken(account)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].title").value("셋째"))
                .andExpect(jsonPath("$.data.content[0].customerName").value("김주방"))
                .andExpect(jsonPath("$.data.content[0].phone").doesNotExist())
                .andExpect(jsonPath("$.data.content[2].title").value("첫째"));
        }
    }

    @Test
    @DisplayName("A/S 와 답변 대기를 함께 고르면 둘 다 맞는 글만 오래된 순이고, 답변 완료는 최신순이다")
    void filter() throws Exception {
        save(InquiryKind.AS, "오래된 대기", 5);
        save(InquiryKind.AS, "새 대기", 1);
        save(InquiryKind.GENERAL, "일반 대기", 4);
        answered(save(InquiryKind.AS, "오래된 완료", 6));
        answered(save(InquiryKind.AS, "새 완료", 3));

        mvc.perform(get("/api/v1/admin/inquiry").param("kind", "AS").param("status", "WAITING").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[0].title").value("오래된 대기"))
            .andExpect(jsonPath("$.data.content[1].title").value("새 대기"));
        mvc.perform(get("/api/v1/admin/inquiry").param("status", "ANSWERED").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[0].title").value("새 완료"))
            .andExpect(jsonPath("$.data.content[1].title").value("오래된 완료"));
    }

    @Test
    @DisplayName("답변하면 답변 완료가 되고 메뉴의 대기 개수가 하나 준다")
    void answer() throws Exception {
        SupportInquiry inquiry = save(InquiryKind.AS, "첫째", 3);
        save(InquiryKind.CUSTOM, "둘째", 2);
        save(InquiryKind.GENERAL, "셋째", 1);
        waitingCount(3);

        answer(staff, inquiry.getId(), "확인했습니다.\\n연락드리겠습니다.")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ANSWERED"))
            .andExpect(jsonPath("$.data.answer").value("확인했습니다.\n연락드리겠습니다."))
            .andExpect(jsonPath("$.data.answeredByName").value("박담당"))
            .andExpect(jsonPath("$.data.answeredAt").exists());
        waitingCount(2);
    }

    @Test
    @DisplayName("공백뿐인 답변은 400 이고 답변 대기로 남는다. 10,000자까지 받는다")
    void answerInvalid() throws Exception {
        SupportInquiry inquiry = save(InquiryKind.GENERAL, "문의", 1);

        answer(staff, inquiry.getId(), " \\n ")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("answer"))
            .andExpect(jsonPath("$.errors[0].message").value("답변을 입력해 주세요."));
        answer(staff, inquiry.getId(), "가".repeat(10_001))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].message").value("답변은 10,000자 이하입니다."));
        waitingCount(1);
        answer(staff, inquiry.getId(), "가".repeat(10_000)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("이미 답변한 문의에 다시 답하면 409 이고 먼저 저장한 답변이 남는다")
    void alreadyAnswered() throws Exception {
        SupportInquiry inquiry = save(InquiryKind.GENERAL, "문의", 1);
        answer(staff, inquiry.getId(), "먼저 한 답변").andExpect(status().isOk());

        answer(admin, inquiry.getId(), "늦은 답변")
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INQUIRY_ALREADY_ANSWERED"))
            .andExpect(jsonPath("$.message").value("다른 직원이 이미 답변했습니다."));
        mvc.perform(get("/api/v1/admin/inquiry/{id}", inquiry.getId()).cookie(accessToken(admin)))
            .andExpect(jsonPath("$.data.answer").value("먼저 한 답변"))
            .andExpect(jsonPath("$.data.answeredByName").value("박담당"));
    }

    @Test
    @DisplayName("없는 문의는 상세·답변 모두 404 INQUIRY_NOT_FOUND")
    void notFound() throws Exception {
        mvc.perform(get("/api/v1/admin/inquiry/999999").cookie(accessToken(staff)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"));
        answer(staff, 999_999L, "답변").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("고객은 403, 비회원은 401")
    void forbidden() throws Exception {
        SupportInquiry inquiry = save(InquiryKind.GENERAL, "문의", 1);

        mvc.perform(get("/api/v1/admin/inquiry").cookie(accessToken(kim))).andExpect(status().isForbidden());
        answer(kim, inquiry.getId(), "답변").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/inquiry")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("이용 기록: 목록·상세·답변을 남기고, 개수 요청은 남기지 않으며, 답변 본문은 어디에도 없다")
    void auditLog() throws Exception {
        SupportInquiry inquiry = save(InquiryKind.GENERAL, "문의", 1);
        mvc.perform(get("/api/v1/admin/inquiry").cookie(accessToken(staff)));
        mvc.perform(get("/api/v1/admin/inquiry/{id}", inquiry.getId()).cookie(accessToken(staff)));
        answer(staff, inquiry.getId(), "비밀 답변");
        waitingCount(0);

        assertThat(privacyAuditLogRepository.findAll())
            .extracting(PrivacyAuditLog::getPath)
            .containsExactly(
                "/api/v1/admin/inquiry",
                "/api/v1/admin/inquiry/" + inquiry.getId(),
                "/api/v1/admin/inquiry/" + inquiry.getId() + "/answer");
        assertThat(privacyAuditLogRepository.findAll()).allSatisfy(log -> assertThat(log.getQuery()).isNull());
    }

    private void waitingCount(int count) throws Exception {
        mvc.perform(get("/api/v1/admin/inquiry/waiting-count").cookie(accessToken(staff)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.count").value(count));
    }

    private ResultActions answer(Account account, Long id, String answer) throws Exception {
        return mvc.perform(post("/api/v1/admin/inquiry/{id}/answer", id)
            .cookie(accessToken(account))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"answer\":\"%s\"}".formatted(answer)));
    }

    private void answered(SupportInquiry inquiry) {
        inquiryRepository.answer(inquiry.getId(), "답변", staff.getId(), LocalDateTime.now());
    }

    private SupportInquiry save(InquiryKind kind, String title, int hoursAgo) {
        SupportInquiry inquiry = inquiryRepository.saveAndFlush(SupportInquiry.create(kim, kind, title, "내용"));
        jdbc.update("UPDATE support_inquiry SET created_at = ? WHERE id = ?", LocalDateTime.now().minusHours(hoursAgo), inquiry.getId());
        em.clear();
        return inquiry;
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"kind", "status"})
    @DisplayName("없는 문의 종류나 상태를 보낸 칸에 오류를 표시한다")
    void invalidFilter(String field) throws Exception {
        mvc.perform(get("/api/v1/admin/inquiry").param(field, "NOPE").cookie(accessToken(staff)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[0].field").value(field))
            .andExpect(jsonPath("$.errors[0].message").value("값이 올바르지 않습니다."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "WAITING", "ANSWERED"})
    @DisplayName("같은 시각의 문의는 답변 대기에서만 작은 번호부터 나오고 조건에 맞는 문의만 센다")
    void tiedPages(String tab) throws Exception {
        SupportInquiry first = save(InquiryKind.AS, "첫 문의", 2);
        SupportInquiry second = save(InquiryKind.AS, "둘째 문의", 1);
        save(InquiryKind.GENERAL, "다른 종류", 3);
        boolean waiting = "WAITING".equals(tab);
        if ("ANSWERED".equals(tab)) {
            answered(first);
            answered(second);
            save(InquiryKind.AS, "대기 중", 3);
        } else if (waiting) {
            answered(save(InquiryKind.AS, "답변 완료", 3));
        }
        jdbc.update("UPDATE support_inquiry SET created_at = ? WHERE id IN (?, ?)",
            LocalDateTime.now().minusHours(2), first.getId(), second.getId());

        String query = tab.isEmpty() ? "" : "&status=" + tab;
        expectPage(query, 1, waiting ? first.getId() : second.getId());
        expectPage(query, 2, waiting ? second.getId() : first.getId());
    }

    private void expectPage(String query, int page, Long expected) throws Exception {
        mvc.perform(get("/api/v1/admin/inquiry?kind=AS" + query).param("size", "1").param("page", String.valueOf(page))
                .cookie(accessToken(staff)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(page))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(expected.intValue())));
    }
}
