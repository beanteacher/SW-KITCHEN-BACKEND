package com.swkitchen.support.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.CryptoUtil;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.domain.Gender;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.support.domain.InquiryKind;
import com.swkitchen.support.domain.SupportInquiry;
import com.swkitchen.support.repository.SupportDisputeRecordRepository;
import com.swkitchen.support.repository.SupportInquiryRepository;
import com.swkitchen.support.service.DisputeRecordCleaner;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class WithdrawInquiryTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    AccountIdentityRepository identityRepository;

    @Autowired
    SupportInquiryRepository inquiryRepository;

    @Autowired
    SupportDisputeRecordRepository recordRepository;

    @Autowired
    DisputeRecordCleaner cleaner;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Account lee;
    Account staff;
    Account admin;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", passwordEncoder.encode("abcd123!"), "김주방", Role.CUSTOMER));
        identityRepository.save(AccountIdentity.create(kim, CryptoUtil.sha256("ci-kim"), LocalDate.of(1990, 5, 12), Gender.M, "01011112222", false, LocalDateTime.now()));
        lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        admin = accountRepository.save(Account.create("admin01", "hash", "최관리", Role.ADMIN));
    }

    @Test
    @DisplayName("탈퇴하면 문의를 모두 지우고, A/S 문의와 제목·내용·답변에 분쟁 낱말이 있는 문의만 옮긴다. 다른 고객의 문의는 그대로다")
    void archiveDisputes() throws Exception {
        save(kim, InquiryKind.AS, "온도 문의", "내용", null, 1);
        save(kim, InquiryKind.GENERAL, "내용에 낱말", "환불해 주세요", null, 1);
        save(kim, InquiryKind.CUSTOM, "답변에 낱말", "내용", "교환해 드립니다", 1);
        save(kim, InquiryKind.GENERAL, "파손 문의", "내용", null, 1);
        save(kim, InquiryKind.GENERAL, "배송 지역", "내용", "가능합니다", 1);
        save(lee, InquiryKind.AS, "이식당의 문의", "내용", null, 1);

        withdraw().andExpect(status().isOk());

        assertThat(accountRepository.findById(kim.getId())).isEmpty();
        assertThat(jdbc.queryForList("SELECT title FROM support_inquiry", String.class)).containsExactly("이식당의 문의");
        assertThat(jdbc.queryForList("SELECT title FROM support_dispute_record ORDER BY id", String.class))
            .containsExactly("온도 문의", "내용에 낱말", "답변에 낱말", "파손 문의");
        assertThat(jdbc.queryForList("SELECT phone_enc FROM support_dispute_record", String.class))
            .noneMatch(phone -> phone.contains("01011112222"));
    }

    @Test
    @DisplayName("보관 기한은 답변일, 답변이 없으면 등록일부터 3년이고, 이미 지난 글은 옮기지 않고 지운다")
    void expiresAt() throws Exception {
        SupportInquiry answered = save(kim, InquiryKind.AS, "답변한 글", "내용", "답변", 24 * 400);
        SupportInquiry waiting = save(kim, InquiryKind.AS, "대기 글", "내용", null, 24 * 30);
        save(kim, InquiryKind.AS, "3년 지난 글", "내용", null, 24 * 365 * 4);
        em.clear();
        LocalDateTime answeredAt = inquiryRepository.findById(answered.getId()).orElseThrow().getAnsweredAt();
        LocalDateTime createdAt = inquiryRepository.findById(waiting.getId()).orElseThrow().getCreatedAt();

        withdraw().andExpect(status().isOk());

        assertThat(jdbc.queryForList("SELECT expires_at FROM support_dispute_record ORDER BY id", LocalDateTime.class))
            .containsExactly(answeredAt.plusYears(3), createdAt.plusYears(3));
        assertThat(inquiryRepository.count()).isZero();
    }

    @Test
    @DisplayName("비밀번호가 틀려 탈퇴가 거절되면 문의가 그대로 남고 기록도 생기지 않는다")
    void rejected() throws Exception {
        save(kim, InquiryKind.AS, "온도 문의", "내용", null, 1);

        withdraw("wrong123!").andExpect(status().isBadRequest());

        assertThat(inquiryRepository.count()).isEqualTo(1);
        assertThat(recordRepository.count()).isZero();
    }

    @Test
    @DisplayName("관리자는 분쟁 기록의 이름·휴대폰 번호·문의·답변을 읽고, 담당자와 고객은 403 이다")
    void read() throws Exception {
        save(kim, InquiryKind.AS, "온도 문의", "내용", "확인했습니다", 1);
        withdraw().andExpect(status().isOk());
        Long id = jdbc.queryForObject("SELECT id FROM support_dispute_record", Long.class);

        mvc.perform(get("/api/v1/admin/dispute-record").cookie(accessToken(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].customerName").value("김주방"))
            .andExpect(jsonPath("$.data.content[0].expiresAt").exists())
            .andExpect(jsonPath("$.data.content[0].phone").doesNotExist());
        mvc.perform(get("/api/v1/admin/dispute-record/{id}", id).cookie(accessToken(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.phone").value("01011112222"))
            .andExpect(jsonPath("$.data.body").value("내용"))
            .andExpect(jsonPath("$.data.answer").value("확인했습니다"))
            .andExpect(jsonPath("$.data.answeredByName").value("박담당"))
            .andExpect(jsonPath("$.data.withdrawnAt").exists());
        for (Account account : List.of(staff, lee)) {
            mvc.perform(get("/api/v1/admin/dispute-record").cookie(accessToken(account))).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/admin/dispute-record/{id}", id).cookie(accessToken(account))).andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("보관 기한이 지난 기록은 정리 작업 전에도 보이지 않고, 정리 작업이 그 기록만 지운다")
    void expired() throws Exception {
        save(kim, InquiryKind.AS, "지난 글", "내용", null, 1);
        save(kim, InquiryKind.AS, "남은 글", "내용", null, 1);
        withdraw().andExpect(status().isOk());
        jdbc.update("UPDATE support_dispute_record SET expires_at = ? WHERE title = '지난 글'", LocalDateTime.now().minusMinutes(1));
        em.clear();
        Long id = jdbc.queryForObject("SELECT id FROM support_dispute_record WHERE title = '지난 글'", Long.class);

        mvc.perform(get("/api/v1/admin/dispute-record").cookie(accessToken(admin)))
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].title").value("남은 글"));
        mvc.perform(get("/api/v1/admin/dispute-record/{id}", id).cookie(accessToken(admin)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("DISPUTE_RECORD_NOT_FOUND"));

        cleaner.deleteExpired();
        em.flush();

        assertThat(jdbc.queryForList("SELECT title FROM support_dispute_record", String.class)).containsExactly("남은 글");
    }

    private ResultActions withdraw() throws Exception {
        return withdraw("abcd123!");
    }

    private ResultActions withdraw(String password) throws Exception {
        ResultActions result = mvc.perform(post("/api/v1/member/me/withdraw")
            .cookie(accessToken(kim))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"password\":\"%s\"}".formatted(password)));
        em.flush();
        return result;
    }

    /** answer 가 null 이면 답변 대기. 답변일은 등록하고 한 시간 뒤로 둔다 */
    private SupportInquiry save(Account customer, InquiryKind kind, String title, String body, String answer, int hoursAgo) {
        LocalDateTime createdAt = LocalDateTime.now().minusHours(hoursAgo);
        SupportInquiry inquiry = inquiryRepository.saveAndFlush(SupportInquiry.create(customer, kind, title, body));
        if (answer != null) {
            inquiryRepository.answer(inquiry.getId(), answer, staff.getId(), createdAt.plusHours(1));
        }
        jdbc.update("UPDATE support_inquiry SET created_at = ? WHERE id = ?", createdAt, inquiry.getId());
        em.clear();
        return inquiry;
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/1"})
    @DisplayName("로그인하지 않으면 조회할 수 없다")
    void anonymousRead(String path) throws Exception {
        mvc.perform(get("/api/v1/admin/dispute-record" + path)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("탈퇴할 때 함께 보관한 분쟁 기록을 큰 번호부터 한 쪽에 하나씩 조회한다")
    void disputePages() throws Exception {
        save(kim, InquiryKind.AS, "온도 문의", "내용", null, 2);
        save(kim, InquiryKind.AS, "수리 문의", "내용", null, 1);
        withdraw().andExpect(status().isOk());
        List<Long> ids = jdbc.queryForList("SELECT id FROM support_dispute_record ORDER BY id DESC", Long.class);

        expectPage(1, ids.get(0));
        expectPage(2, ids.get(1));
    }

    private void expectPage(int page, Long expected) throws Exception {
        mvc.perform(get("/api/v1/admin/dispute-record").param("size", "1").param("page", String.valueOf(page))
                .cookie(accessToken(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.page").value(page))
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.totalPages").value(2))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(expected.intValue())));
    }
}
