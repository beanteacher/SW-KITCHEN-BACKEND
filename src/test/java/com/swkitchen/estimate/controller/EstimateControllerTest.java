package com.swkitchen.estimate.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.common.storage.EstimateFileStorage;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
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
import org.springframework.test.context.transaction.TestTransaction;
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

    @Autowired
    EstimateFileStorage fileStorage;

    @Autowired
    EntityManager em;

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

        Long customerId = jdbc.queryForObject("SELECT customer_account_id FROM estimate_request", Long.class);
        assertThat(customerId).isEqualTo(kim.getId());
    }

    @Test
    @DisplayName("견적 문의 목록은 자기 견적만 최신 요청순으로 준다")
    void searchMine() throws Exception {
        create(kim);
        create(lee);
        create(kim);
        List<Long> kimsIds = jdbc.queryForList("SELECT id FROM estimate_request WHERE customer_account_id = ? ORDER BY id DESC", Long.class, kim.getId());

        mvc.perform(get("/api/v1/estimate").cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[*].id").value(contains(kimsIds.stream().map(Long::intValue).toArray())))
            .andExpect(jsonPath("$.data.content[0].storeName").value("한끼식당 광주점"))
            .andExpect(jsonPath("$.data.content[0].customerName").value("김주방"))
            .andExpect(jsonPath("$.data.content[0].regionSigungu").value("광주시"))
            .andExpect(jsonPath("$.data.content[0].status").value("REQUESTED"))
            .andExpect(jsonPath("$.data.content[0].revisedAt").value(nullValue()));
    }

    @Test
    @DisplayName("견적 상세는 요청서와 첨부를 준다. 다른 고객의 견적이나 없는 견적은 404 ESTIMATE_NOT_FOUND 이다")
    void getMine() throws Exception {
        String key = uploadedKey(kim);
        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "null", "true", key))
                .cookie(accessToken(kim)))
            .andExpect(status().isCreated());
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);

        mvc.perform(get("/api/v1/estimate/{id}", id).cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(id))
            .andExpect(jsonPath("$.data.customerName").value("김주방"))
            .andExpect(jsonPath("$.data.status").value("REQUESTED"))
            .andExpect(jsonPath("$.data.request.requirement").value("4구 레인지가 필요합니다."))
            .andExpect(jsonPath("$.data.request.files[0].originalName").value("평면도.pdf"))
            .andExpect(jsonPath("$.data.request.files[0].key").value(key));
        mvc.perform(get("/api/v1/estimate/{id}", id).cookie(accessToken(lee)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));
        mvc.perform(get("/api/v1/estimate/{id}", id + 1).cookie(accessToken(kim)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));
    }

    @Test
    @DisplayName("요청서를 고치면 200 과 바뀐 상세를 준다. 동의는 다시 받지 않고, 남긴 첨부는 번호가 그대로이며, 빠진 첨부는 저장이 끝난 뒤 저장소에서도 지운다")
    void update() throws Exception {
        String keptKey = uploadedKey(kim);
        String removedKey = uploadedKey(kim);
        String addedKey = uploadedKey(kim);
        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "null", "true", null).replace("\"files\": []", files(keptKey, removedKey)))
                .cookie(accessToken(kim)))
            .andExpect(status().isCreated());
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);
        Long keptId = jdbc.queryForObject("SELECT id FROM estimate_request_file WHERE file_key = ?", Long.class, keptKey);
        String agreedAt = jdbc.queryForObject("SELECT custom_agreed_at FROM estimate_request", String.class);

        try {
            String updated = withVersion(body("NEW", "null", "null", null), 0)
                .replace("\"kitchenArea\": 6.5", "\"kitchenArea\": 4.0")
                .replace("\"files\": []", files(addedKey, keptKey));
            mvc.perform(put("/api/v1/estimate/{id}", id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(updated)
                    .cookie(accessToken(kim)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.request.kitchenArea").value(4.0))
                .andExpect(jsonPath("$.data.request.files.length()").value(2))
                .andExpect(jsonPath("$.data.request.files[1].id").value(keptId));

            assertThat(jdbc.queryForList("SELECT file_key FROM estimate_request_file ORDER BY sort_order", String.class))
                .containsExactly(addedKey, keptKey);
            assertThat(jdbc.queryForObject("SELECT custom_agreed_at FROM estimate_request", String.class)).isEqualTo(agreedAt);
            assertThat(fileStorage.find(removedKey)).isPresent();

            TestTransaction.flagForCommit();
            TestTransaction.end();

            assertThat(fileStorage.find(removedKey)).isEmpty();
            assertThat(fileStorage.find(keptKey)).isPresent();
            assertThat(fileStorage.find(addedKey)).isPresent();
        } finally {
            // 저장소 삭제는 저장이 끝나야 일어나서 이 테스트만 저장했다. 다른 테스트가 보지 않게 지운다
            jdbc.update("DELETE FROM estimate_request_file");
            jdbc.update("DELETE FROM estimate_request");
            jdbc.update("DELETE FROM account WHERE id IN (?, ?)", kim.getId(), lee.getId());
        }
    }

    @Test
    @DisplayName("첨부를 열면 302 로 5분짜리 주소에 보내고, 그 주소에서 원본을 받는다. 다른 고객의 견적이나 이 견적의 첨부가 아니면 각각 404 ESTIMATE_NOT_FOUND, ESTIMATE_FILE_NOT_FOUND 다")
    void openFile() throws Exception {
        String key = uploadedKey(kim);
        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "null", "true", key))
                .cookie(accessToken(kim)))
            .andExpect(status().isCreated());
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);
        Long fileId = jdbc.queryForObject("SELECT id FROM estimate_request_file", Long.class);

        String location = mvc.perform(get("/api/v1/estimate/{id}/file/{fileId}", id, fileId).cookie(accessToken(kim)))
            .andExpect(status().isFound())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andReturn().getResponse().getHeader("Location");

        assertThat(location).contains(key).contains("X-Amz-Expires=300");
        HttpResponse<byte[]> opened = HttpClient.newHttpClient()
            .send(HttpRequest.newBuilder(URI.create(location)).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(opened.statusCode()).isEqualTo(200);
        assertThat(opened.body()).isEqualTo(PDF);
        assertThat(opened.headers().firstValue("Content-Disposition")).hasValueSatisfying(value -> assertThat(value).startsWith("inline"));

        mvc.perform(get("/api/v1/estimate/{id}/file/{fileId}", id, fileId).cookie(accessToken(lee)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));
        mvc.perform(get("/api/v1/estimate/{id}/file/{fileId}", id, fileId + 1).cookie(accessToken(kim)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_FILE_NOT_FOUND"));
    }

    @Test
    @DisplayName("수정 화면을 연 사이 다른 곳에서 먼저 저장했으면 409 ESTIMATE_MODIFIED 다. 첨부만 바꿔도 먼저 저장한 것으로 본다")
    void updateModified() throws Exception {
        String key = uploadedKey(kim);
        create(kim);
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);
        // 요청마다 새로 읽는 실제와 같게, 요청할 때 만든 견적을 비운다
        em.clear();

        // 두 화면이 모두 version 0 으로 열었고, 한쪽이 첨부만 더해 저장했다
        update(id, kim, body("NEW", "null", "null", key))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.version").value(1));
        em.clear();

        update(id, kim)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_MODIFIED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_request_file", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 고객의 요청서는 404, 담당자가 맡았으면 409 ESTIMATE_ALREADY_ASSIGNED, 취소됐으면 409 ESTIMATE_NOT_EDITABLE 이다")
    void updateNotAllowed() throws Exception {
        create(kim);
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));

        update(id, lee)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));

        // 맡기·취소 기능이 아직 없어 상태를 직접 바꾼다. 읽어 둔 견적은 옛 값이 되므로 비운다
        jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED', staff_account_id = ? WHERE id = ?", staff.getId(), id);
        em.clear();
        update(id, kim)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_ALREADY_ASSIGNED"));

        jdbc.update("UPDATE estimate_request SET status = 'CANCELED' WHERE id = ?", id);
        em.clear();
        update(id, kim)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
    }

    @Test
    @DisplayName("취소하면 200 과 취소 상태의 상세를 준다. 맡은 견적도 담당자를 남긴 채 취소된다")
    void cancel() throws Exception {
        create(kim);
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        // 맡기 기능이 아직 없어 상태를 직접 바꾼다. 읽어 둔 견적은 옛 값이 되므로 비운다
        jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED', staff_account_id = ? WHERE id = ?", staff.getId(), id);
        em.clear();

        cancel(id, kim)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELED"))
            .andExpect(jsonPath("$.data.staffName").value("박담당"))
            .andExpect(jsonPath("$.data.canceledAt").value(endsWith("+09:00")));

        assertThat(jdbc.queryForObject("SELECT staff_account_id FROM estimate_request", Long.class)).isEqualTo(staff.getId());
        assertThat(jdbc.queryForObject("SELECT canceled_at IS NOT NULL FROM estimate_request", Boolean.class)).isTrue();
    }

    @Test
    @DisplayName("다른 고객의 견적 취소는 404, 이미 취소했거나 견적 완료·주문 완료면 409 ESTIMATE_NOT_EDITABLE 이다")
    void cancelNotAllowed() throws Exception {
        create(kim);
        Long id = jdbc.queryForObject("SELECT id FROM estimate_request", Long.class);

        cancel(id, lee)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_FOUND"));

        cancel(id, kim).andExpect(status().isOk());
        cancel(id, kim)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));

        // 견적서 작성·결제를 거치지 않고 상태만 직접 바꾼다
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        for (String status : List.of("QUOTED", "ORDERED")) {
            jdbc.update("UPDATE estimate_request SET status = ?, staff_account_id = ?, canceled_at = NULL WHERE id = ?", status, staff.getId(), id);
            em.clear();
            cancel(id, kim)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ESTIMATE_NOT_EDITABLE"));
        }
    }

    @Test
    @DisplayName("세종특별자치시처럼 시·군·구가 없는 주소도 요청을 받는다")
    void createWithoutSigungu() throws Exception {
        String sejong = body("NEW", "null", "true", null)
            .replace("\"regionSido\": \"경기\", \"regionSigungu\": \"광주시\"", "\"regionSido\": \"세종특별자치시\", \"regionSigungu\": \"\"");

        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(sejong)
                .cookie(accessToken(kim)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.request.regionSido").value("세종특별자치시"))
            .andExpect(jsonPath("$.data.request.regionSigungu").value(nullValue()));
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

    private void create(Account account) throws Exception {
        mvc.perform(post("/api/v1/estimate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("NEW", "null", "true", null))
                .cookie(accessToken(account)))
            .andExpect(status().isCreated());
    }

    private ResultActions update(Long id, Account account) throws Exception {
        return update(id, account, body("NEW", "null", "null", null));
    }

    private ResultActions update(Long id, Account account, String body) throws Exception {
        return mvc.perform(put("/api/v1/estimate/{id}", id)
            .contentType(MediaType.APPLICATION_JSON)
            .content(withVersion(body, 0))
            .cookie(accessToken(account)));
    }

    private static String withVersion(String body, int version) {
        return body.replaceFirst("\\{", "{\"version\": %d,".formatted(version));
    }

    private ResultActions cancel(Long id, Account account) throws Exception {
        return mvc.perform(post("/api/v1/estimate/{id}/cancel", id).cookie(accessToken(account)));
    }

    private static String files(String... keys) {
        String items = Arrays.stream(keys)
            .map(key -> "{\"key\": \"%s\", \"originalName\": \"평면도.pdf\"}".formatted(key))
            .collect(Collectors.joining(", "));
        return "\"files\": [" + items + "]";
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
