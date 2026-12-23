package com.swkitchen.support.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.support.domain.ArticleKind;
import com.swkitchen.support.domain.SupportArticle;
import com.swkitchen.support.repository.SupportArticleRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class ArticleControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    SupportArticleRepository articleRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    EntityManager em;

    Account staff;
    Account kim;

    @BeforeEach
    void setUp() {
        staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
    }

    @Test
    @DisplayName("비회원도 공개한 공지만 최신 게시일순으로 본다. 숨긴 공지와 FAQ 는 목록·건수·상세에 없다")
    void publicNotice() throws Exception {
        SupportArticle old = save(ArticleKind.NOTICE, "옛 공지", "본문", 5);
        SupportArticle recent = save(ArticleKind.NOTICE, "새 공지", "<script>본문</script>", 1);
        SupportArticle hidden = save(ArticleKind.NOTICE, "숨긴 공지", "본문", null);
        SupportArticle faq = save(ArticleKind.FAQ, "질문", "답변", 1);

        mvc.perform(get("/api/v1/notice"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[0].id").value(recent.getId()))
            .andExpect(jsonPath("$.data.content[0].publishedAt").exists())
            .andExpect(jsonPath("$.data.content[1].id").value(old.getId()));
        mvc.perform(get("/api/v1/notice/{id}", recent.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.body").value("<script>본문</script>"));
        for (SupportArticle article : List.of(hidden, faq)) {
            mvc.perform(get("/api/v1/notice/{id}", article.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTICE_NOT_FOUND"));
        }
    }

    @Test
    @DisplayName("FAQ 는 질문이나 답변에 검색어가 있으면 나오고, 비우면 전체, %·_ 는 글자 그대로 찾는다")
    void searchFaq() throws Exception {
        save(ArticleKind.FAQ, "견적은 어떻게 요청하나요?", "로그인 후 요청해 주세요.", 2);
        save(ArticleKind.FAQ, "배송비가 있나요?", "배송비는 없습니다. 할인은 10%입니다.", 1);
        save(ArticleKind.FAQ, "숨긴 질문", "로그인", null);

        faqCount("견적", 1);
        faqCount("로그인", 1);
        faqCount("%", 1);
        faqCount("_", 0);
        faqCount("없는 낱말", 0);
        faqCount("  ", 2);
        mvc.perform(get("/api/v1/faq").param("keyword", "가".repeat(51)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].message").value("검색어는 50자 이하입니다."));
        faqCount("가".repeat(50), 0);
    }

    @Test
    @DisplayName("숨김으로 만든 공지는 공개한 뒤에만 고객에게 보이고, 다시 숨기면 404 다")
    void publishAndHide() throws Exception {
        send(post("/api/v1/admin/notice"), notice("연말 안내", "본문", false))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.published").value(false))
            .andExpect(jsonPath("$.data.publishedAt").isEmpty())
            .andExpect(jsonPath("$.data.updatedAt").exists());
        Long id = articleRepository.findAll().get(0).getId();
        mvc.perform(get("/api/v1/notice/{id}", id)).andExpect(status().isNotFound());

        send(put("/api/v1/admin/notice/{id}", id), notice("연말 안내", "본문", true))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.publishedAt").isNotEmpty());
        mvc.perform(get("/api/v1/notice/{id}", id)).andExpect(status().isOk());

        send(put("/api/v1/admin/notice/{id}", id), notice("연말 안내", "본문", false)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/notice/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/notice").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].published").value(false));
    }

    @Test
    @DisplayName("공개 중에 내용만 고치면 게시일을 유지하고, 숨겼다가 다시 공개하면 새 게시일이 된다")
    void publishedAt() throws Exception {
        SupportArticle article = save(ArticleKind.NOTICE, "공지", "본문", 24);
        LocalDateTime first = articleRepository.findById(article.getId()).orElseThrow().getPublishedAt();

        send(put("/api/v1/admin/notice/{id}", article.getId()), notice("고친 공지", "고친 본문", true)).andExpect(status().isOk());
        assertThat(reload(article).getPublishedAt()).isEqualTo(first);
        assertThat(reload(article).getTitle()).isEqualTo("고친 공지");

        send(put("/api/v1/admin/notice/{id}", article.getId()), notice("공지", "본문", false));
        send(put("/api/v1/admin/notice/{id}", article.getId()), notice("공지", "본문", true));
        assertThat(reload(article).getPublishedAt()).isAfter(first.plusHours(23));
    }

    @Test
    @DisplayName("FAQ 를 만들고 고치고 상세로 본다. 공지 주소로는 FAQ 를 열 수 없다")
    void adminFaq() throws Exception {
        send(post("/api/v1/admin/faq"), faq(" 질문 ", "답변", true))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.question").value("질문"))
            .andExpect(jsonPath("$.data.answer").value("답변"));
        Long id = articleRepository.findAll().get(0).getId();
        send(put("/api/v1/admin/faq/{id}", id), faq("고친 질문", "고친 답변", true))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.question").value("고친 질문"));

        mvc.perform(get("/api/v1/admin/faq/{id}", id).cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.answer").value("고친 답변"));
        mvc.perform(get("/api/v1/admin/faq").cookie(accessToken(staff)))
            .andExpect(jsonPath("$.data.content[0].question").value("고친 질문"));
        mvc.perform(get("/api/v1/admin/notice/{id}", id).cookie(accessToken(staff)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOTICE_NOT_FOUND"));
        send(put("/api/v1/admin/faq/999999"), faq("질문", "답변", true))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("FAQ_NOT_FOUND"));
    }

    @Test
    @DisplayName("필수 칸이 비면 숨김이어도 저장하지 않고 칸마다 문구를 준다")
    void blank() throws Exception {
        for (boolean create : new boolean[] {true, false}) {
            send(create ? post("/api/v1/admin/notice") : put("/api/v1/admin/notice/1"), "{\"title\":\" \",\"body\":\"\\n\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'title')].message").value("제목을 입력해 주세요."))
                .andExpect(jsonPath("$.errors[?(@.field == 'body')].message").value("본문을 입력해 주세요."))
                .andExpect(jsonPath("$.errors[?(@.field == 'published')].message").value("공개 여부를 선택해 주세요."));
            send(create ? post("/api/v1/admin/faq") : put("/api/v1/admin/faq/1"), faq(" ", " ", false))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'question')].message").value("질문을 입력해 주세요."))
                .andExpect(jsonPath("$.errors[?(@.field == 'answer')].message").value("답변을 입력해 주세요."));
        }
        assertThat(articleRepository.count()).isZero();
    }

    @Test
    @DisplayName("제목·질문 200자, 본문·답변 10,000자까지 받는다")
    void lengthLimit() throws Exception {
        String title = "가".repeat(200);
        String body = "나".repeat(10_000);

        send(post("/api/v1/admin/notice"), notice(title, body, false)).andExpect(status().isCreated());
        send(post("/api/v1/admin/faq"), faq(title, body, false)).andExpect(status().isCreated());
        send(post("/api/v1/admin/notice"), notice(title + "가", body + "나", false))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field == 'title')].message").value("제목은 200자 이하입니다."))
            .andExpect(jsonPath("$.errors[?(@.field == 'body')].message").value("본문은 10,000자 이하입니다."));
        send(post("/api/v1/admin/faq"), faq(title + "가", body + "나", false))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field == 'question')].message").value("질문은 200자 이하입니다."))
            .andExpect(jsonPath("$.errors[?(@.field == 'answer')].message").value("답변은 10,000자 이하입니다."));
    }

    @Test
    @DisplayName("고객은 관리 주소를 쓸 수 없다. 고객 403, 비회원 401")
    void forbidden() throws Exception {
        for (String path : List.of("/api/v1/admin/notice", "/api/v1/admin/faq")) {
            mvc.perform(get(path).cookie(accessToken(kim))).andExpect(status().isForbidden());
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    private void faqCount(String keyword, int count) throws Exception {
        mvc.perform(get("/api/v1/faq").param("keyword", keyword))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(count));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
        return mvc.perform(request.cookie(accessToken(staff)).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String notice(String title, String body, boolean published) {
        return "{\"title\":\"%s\",\"body\":\"%s\",\"published\":%s}".formatted(title, body, published);
    }

    private static String faq(String question, String answer, boolean published) {
        return "{\"question\":\"%s\",\"answer\":\"%s\",\"published\":%s}".formatted(question, answer, published);
    }

    private SupportArticle reload(SupportArticle article) {
        em.flush();
        em.clear();
        return articleRepository.findById(article.getId()).orElseThrow();
    }

    /** publishedHoursAgo 가 null 이면 숨긴 글 */
    private SupportArticle save(ArticleKind kind, String title, String body, Integer publishedHoursAgo) {
        boolean published = publishedHoursAgo != null;
        LocalDateTime at = LocalDateTime.now().minusHours(published ? publishedHoursAgo : 0);
        SupportArticle article = articleRepository.saveAndFlush(SupportArticle.create(kind, title, body, published, at));
        em.clear();
        return article;
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }
}
