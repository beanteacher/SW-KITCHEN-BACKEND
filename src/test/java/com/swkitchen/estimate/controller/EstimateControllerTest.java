package com.swkitchen.estimate.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class EstimateControllerTest {

    static final byte[] PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    Account kim;
    Account lee;

    @BeforeEach
    void setUp() {
        kim = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        lee = accountRepository.save(Account.create("kitchen02", "hash", "이식당", Role.CUSTOMER));
    }

    @Test
    @DisplayName("첨부를 올리면 201 과 키·이름·크기를 준다. PDF 도 받는다")
    void uploadFile() throws Exception {
        upload(new MockMultipartFile("file", "평면도.pdf", "application/pdf", PDF), kim)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.key").value(matchesPattern("estimates/[0-9a-f-]{36}\\.pdf")))
            .andExpect(jsonPath("$.data.originalName").value("평면도.pdf"))
            .andExpect(jsonPath("$.data.sizeBytes").value(PDF.length));
    }

    @Test
    @DisplayName("이름만 PDF 인 파일은 400 FILE_INVALID_TYPE 이다")
    void invalidFile() throws Exception {
        byte[] text = "이름만 도면".getBytes(StandardCharsets.UTF_8);

        upload(new MockMultipartFile("file", "평면도.pdf", "application/pdf", text), kim)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("FILE_INVALID_TYPE"));
    }

    @Test
    @DisplayName("요청서를 보내면 201 과 상세를 준다. 견적 요청 상태이고 첨부 크기는 저장소에서 읽는다")
    void create() throws Exception {
        String key = uploadedKey(kim);

        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "null", "true", key))
                .cookie(accessToken(kim)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("REQUESTED"))
            .andExpect(jsonPath("$.data.request.storeName").value("한끼식당 광주점"))
            .andExpect(jsonPath("$.data.request.kitchenArea").value(6.5))
            .andExpect(jsonPath("$.data.request.customAgreedAt").exists())
            .andExpect(jsonPath("$.data.request.files[0].originalName").value("평면도.pdf"))
            .andExpect(jsonPath("$.data.request.files[0].sizeBytes").value(PDF.length));

        Long customerId = jdbc.queryForObject("SELECT customer_id FROM estimate_request", Long.class);
        assertThat(customerId).isEqualTo(kim.getId());
    }

    @Test
    @DisplayName("주문제작품 안내에 동의하지 않거나, 신규 창업인데 철거 여부를 보내면 400 이다")
    void invalidRequest() throws Exception {
        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "true", "false", null))
                .cookie(accessToken(kim)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field == 'customAgreement')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field == 'needsDemolition')]").exists());
    }

    @Test
    @DisplayName("다른 고객이 올린 첨부 키를 넣으면 400 FILE_NOT_FOUND 이고 아무것도 저장하지 않는다")
    void othersFile() throws Exception {
        String leesKey = uploadedKey(lee);

        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("OPERATING", "true", "true", leesKey))
                .cookie(accessToken(kim)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("FILE_NOT_FOUND"))
            .andExpect(jsonPath("$.errors[0].field").value("files[0].key"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_request", Integer.class)).isZero();
    }

    @Test
    @DisplayName("로그인 안 하면 401, 직원은 403, 첨부 업로드에 X-Requested-With 헤더가 없으면 403 이다")
    void permission() throws Exception {
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));

        mvc.perform(post("/api/v1/estimate").contentType(MediaType.APPLICATION_JSON).content(body("NEW", "null", "true", null)))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "null", "true", null))
                .cookie(accessToken(staff)))
            .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/v1/estimate/file")
                .file(new MockMultipartFile("file", "평면도.pdf", "application/pdf", PDF))
                .cookie(accessToken(kim)))
            .andExpect(status().isForbidden());
    }

    private String uploadedKey(Account account) throws Exception {
        String response = upload(new MockMultipartFile("file", "평면도.pdf", "application/pdf", PDF), account)
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.key");
    }

    private ResultActions upload(MockMultipartFile file, Account account) throws Exception {
        return mvc.perform(multipart("/api/v1/estimate/file")
            .file(file)
            .header("X-Requested-With", "XMLHttpRequest")
            .cookie(accessToken(account)));
    }

    private static String body(String storeState, String needsDemolition, String customAgreement, String fileKey) {
        String files = fileKey == null ? "[]" : "[{\"key\": \"%s\", \"originalName\": \"평면도.pdf\"}]".formatted(fileKey);
        return """
            {
              "businessType": "KOREAN", "storeState": "%s", "storeName": "한끼식당 광주점",
              "zipCode": "12773", "address": "경기 광주시 오포읍 문형산길 00", "addressDetail": "1층",
              "regionSido": "경기", "regionSigungu": "광주시",
              "storeArea": 25.0, "kitchenArea": 6.5, "gasType": "LNG", "powerType": "THREE",
              "openDate": "2026-12-15", "mainMenu": "한식 백반", "floor": "1", "hasElevator": false,
              "needsDemolition": %s, "contactTime": "평일 오후", "requirement": "4구 레인지가 필요합니다.",
              "customAgreement": %s, "files": %s
            }
            """.formatted(storeState, needsDemolition, customAgreement, files);
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }
}
