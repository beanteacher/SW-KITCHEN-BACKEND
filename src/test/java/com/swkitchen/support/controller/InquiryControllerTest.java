package com.swkitchen.support.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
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
class InquiryControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    SupportInquiryRepository inquiryRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account kim;
    Account lee;
    Account staff;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
    }

    @ParameterizedTest
    @CsvSource({"GENERAL", "AS", "CUSTOM"})
    @DisplayName("문의를 등록하면 201 이고 답변 대기로 한 건 저장된다. 내용은 HTML·줄바꿈까지 받은 글자 그대로다")
    void create(String kind) throws Exception {
        create(kim, body(kind, "  온도가 내려가지 않습니다 ", "<b>어제</b>부터\\n10도입니다. "))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.id").exists())
            .andExpect(jsonPath("$.data.kind").value(kind))
            .andExpect(jsonPath("$.data.title").value("온도가 내려가지 않습니다"))
            .andExpect(jsonPath("$.data.body").value("<b>어제</b>부터\n10도입니다. "))
            .andExpect(jsonPath("$.data.status").value("WAITING"))
            .andExpect(jsonPath("$.data.answer").isEmpty())
            .andExpect(jsonPath("$.data.answeredAt").isEmpty())
            .andExpect(jsonPath("$.data.createdAt").exists());
        assertThat(inquiryRepository.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_request", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_order", Integer.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\\n\\t ", "\u3000"})
    @DisplayName("제목·내용이 비었거나 공백·줄바꿈뿐이면 400 이고 칸마다 문구를 준다")
    void blank(String blank) throws Exception {
        create(kim, body("GENERAL", blank, blank))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors.length()").value(2))
            .andExpect(jsonPath("$.errors[?(@.field == 'title')].message").value("제목을 입력해 주세요."))
            .andExpect(jsonPath("$.errors[?(@.field == 'body')].message").value("내용을 입력해 주세요."));
        assertThat(inquiryRepository.count()).isZero();
    }

    @Test
    @DisplayName("종류가 없거나 정해 둔 값이 아니면 400")
    void kindInvalid() throws Exception {
        create(kim, "{\"title\":\"제목\",\"body\":\"내용\"}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("kind"))
            .andExpect(jsonPath("$.errors[0].message").value("문의 종류를 선택해 주세요."));
        create(kim, body("ETC", "제목", "내용")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("제목 200자·내용 10,000자까지 받고, 한 글자라도 넘으면 400")
    void lengthLimit() throws Exception {
        create(kim, body("GENERAL", "가".repeat(200), "나".repeat(10_000))).andExpect(status().isCreated());
        create(kim, body("GENERAL", "가".repeat(201), "나".repeat(10_001)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field == 'title')].message").value("제목은 200자 이하입니다."))
            .andExpect(jsonPath("$.errors[?(@.field == 'body')].message").value("내용은 10,000자 이하입니다."));
    }

    @Test
    @DisplayName("목록은 고른 게시판의 내 글만 최신 등록순이고, 다른 고객의 글은 건수에도 없다")
    void myPage() throws Exception {
        SupportInquiry general = save(kim, InquiryKind.GENERAL, "배송 문의");
        SupportInquiry as = save(kim, InquiryKind.AS, "냉장고 문의");
        SupportInquiry custom = save(kim, InquiryKind.CUSTOM, "싱크대 제작");
        save(lee, InquiryKind.GENERAL, "이식당의 문의");

        mvc.perform(get("/api/v1/inquiry").param("board", "PERSONAL").cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[0].id").value(as.getId()))
            .andExpect(jsonPath("$.data.content[0].status").value("WAITING"))
            .andExpect(jsonPath("$.data.content[1].id").value(general.getId()))
            .andExpect(jsonPath("$.data.content[1].body").doesNotExist());
        mvc.perform(get("/api/v1/inquiry").param("board", "CUSTOM").cookie(accessToken(kim)))
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(custom.getId()));
    }

    @Test
    @DisplayName("게시판을 고르지 않은 목록 요청은 400")
    void boardRequired() throws Exception {
        mvc.perform(get("/api/v1/inquiry").cookie(accessToken(kim)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("board"));
        mvc.perform(get("/api/v1/inquiry").param("board", "ETC").cookie(accessToken(kim)))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("작성자는 답변과 답변일을 보고, 답한 직원 이름은 받지 않는다")
    void answered() throws Exception {
        SupportInquiry inquiry = save(kim, InquiryKind.AS, "냉장고 문의");
        inquiryRepository.answer(inquiry.getId(), "확인하겠습니다.", staff.getId(), LocalDateTime.now());

        mvc.perform(get("/api/v1/inquiry/{id}", inquiry.getId()).cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ANSWERED"))
            .andExpect(jsonPath("$.data.answer").value("확인하겠습니다."))
            .andExpect(jsonPath("$.data.answeredAt").exists())
            .andExpect(jsonPath("$.data.answeredByName").doesNotExist());
    }

    @Test
    @DisplayName("다른 고객의 글과 없는 글은 똑같이 404 INQUIRY_NOT_FOUND 이고 내용을 주지 않는다")
    void othersInquiry() throws Exception {
        SupportInquiry inquiry = save(kim, InquiryKind.GENERAL, "김주방의 문의");

        for (Long id : List.of(inquiry.getId(), 999_999L)) {
            mvc.perform(get("/api/v1/inquiry/{id}", id).cookie(accessToken(lee)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INQUIRY_NOT_FOUND"))
                .andExpect(jsonPath("$.data").doesNotExist());
        }
    }

    @Test
    @DisplayName("비회원은 401, 직원은 403")
    void forbidden() throws Exception {
        mvc.perform(get("/api/v1/inquiry").param("board", "PERSONAL")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/inquiry").contentType(MediaType.APPLICATION_JSON).content(body("GENERAL", "제목", "내용")))
            .andExpect(status().isUnauthorized());
        create(staff, body("GENERAL", "제목", "내용")).andExpect(status().isForbidden());
    }

    private ResultActions create(Account account, String json) throws Exception {
        return mvc.perform(post("/api/v1/inquiry")
            .cookie(accessToken(account))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
    }

    private static String body(String kind, String title, String body) {
        return "{\"kind\":\"%s\",\"title\":\"%s\",\"body\":\"%s\"}".formatted(kind, title, body);
    }

    private SupportInquiry save(Account customer, InquiryKind kind, String title) {
        return inquiryRepository.saveAndFlush(SupportInquiry.create(customer, kind, title, "내용"));
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }
}
