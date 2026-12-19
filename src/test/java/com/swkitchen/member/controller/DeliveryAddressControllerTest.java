package com.swkitchen.member.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import jakarta.servlet.http.Cookie;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
class DeliveryAddressControllerTest {

    static final String URL = "/api/v1/member/me/delivery-address";
    static final ObjectMapper JSON = new ObjectMapper();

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
    @DisplayName("처음 저장한 배송지는 체크하지 않아도 기본이 된다. 201 과 목록을 주고 받는 사람 번호는 풀어서 준다")
    void firstIsDefault() throws Exception {
        create(kim, "본사", false)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data[0].label").value("본사"))
            .andExpect(jsonPath("$.data[0].isDefault").value(true))
            .andExpect(jsonPath("$.data[0].recipientPhone").value("01012345678"))
            .andExpect(jsonPath("$.data[0].zipCode").value("12773"));

        String stored = jdbc.queryForObject("SELECT recipient_phone_enc FROM delivery_address", String.class);
        assertThat(stored).isNotEqualTo("01012345678");
    }

    @Test
    @DisplayName("기본으로 체크해 등록하면 예전 기본이 풀린다. 목록은 기본이 맨 앞, 나머지는 저장한 순서")
    void createAsDefault() throws Exception {
        create(kim, "본사", false);
        create(kim, "분당점", false);

        create(kim, "광주점", true)
            .andExpect(jsonPath("$.data[*].label").value(contains("광주점", "본사", "분당점")))
            .andExpect(jsonPath("$.data[*].isDefault").value(contains(true, false, false)));
    }

    @Test
    @DisplayName("[기본 배송지로 설정]하면 그 배송지만 기본이 된다")
    void makeDefault() throws Exception {
        create(kim, "본사", false);
        Long branch = idOf(create(kim, "광주점", false), 1);

        mvc.perform(post(URL + "/" + branch + "/default").cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].label").value(contains("광주점", "본사")))
            .andExpect(jsonPath("$.data[*].isDefault").value(contains(true, false)));
    }

    @Test
    @DisplayName("수정은 칸만 바꾸고 기본 여부는 그대로다")
    void update() throws Exception {
        Long id = idOf(create(kim, "본사", false), 0);

        mvc.perform(put(URL + "/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("본사 창고", "01098765432", null))
                .cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].label").value("본사 창고"))
            .andExpect(jsonPath("$.data[0].recipientPhone").value("01098765432"))
            .andExpect(jsonPath("$.data[0].isDefault").value(true));
    }

    @Test
    @DisplayName("기본 배송지를 지우면 다른 배송지를 기본으로 올리지 않는다")
    void deleteDefault() throws Exception {
        Long head = idOf(create(kim, "본사", false), 0);
        create(kim, "광주점", false);

        mvc.perform(delete(URL + "/" + head).cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[*].label").value(contains("광주점")))
            .andExpect(jsonPath("$.data[0].isDefault").value(false));
    }

    @Test
    @DisplayName("21번째는 409 ADDRESS_LIMIT_EXCEEDED 이고 저장되지 않는다")
    void limit() throws Exception {
        for (int i = 1; i <= 20; i++) {
            create(kim, "지점" + i, false).andExpect(status().isCreated());
        }

        create(kim, "지점21", false)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ADDRESS_LIMIT_EXCEEDED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery_address", Integer.class)).isEqualTo(20);
    }

    @Test
    @DisplayName("다른 고객의 배송지는 수정·기본 설정·삭제 모두 404 ADDRESS_NOT_FOUND 이고, 목록에도 섞이지 않는다")
    void otherCustomer() throws Exception {
        Long kims = idOf(create(kim, "본사", false), 0);

        mvc.perform(put(URL + "/" + kims).contentType(MediaType.APPLICATION_JSON).content(body("가로채기", "01011112222", null)).cookie(accessToken(lee)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ADDRESS_NOT_FOUND"));
        mvc.perform(post(URL + "/" + kims + "/default").cookie(accessToken(lee))).andExpect(status().isNotFound());
        mvc.perform(delete(URL + "/" + kims).cookie(accessToken(lee))).andExpect(status().isNotFound());
        mvc.perform(get(URL).cookie(accessToken(lee))).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("글자 수 끝값과 10자리 휴대폰 번호는 등록·수정 모두 통과한다")
    void boundary() throws Exception {
        String body = """
            {"label":"%s","recipientName":"%s","recipientPhone":"0111234567","zipCode":"12773","address":"%s","addressDetail":"%s"}
            """.formatted("가".repeat(30), "가".repeat(20), "가".repeat(200), "가".repeat(50));

        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body).cookie(accessToken(kim)))
            .andExpect(status().isCreated());
        Long id = idOf(mvc.perform(get(URL).cookie(accessToken(kim))), 0);
        mvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body).cookie(accessToken(kim)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].recipientPhone").value("0111234567"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("fieldCases")
    @DisplayName("칸이 틀리면 등록·수정 모두 400 VALIDATION_ERROR 이고 그 칸과 문구를 알린다")
    void validation(String field, String json, String message) throws Exception {
        String body = withField(body("본사", "01012345678", false), field, json);
        expectFieldError(mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body).cookie(accessToken(kim))), field, message);

        Long id = idOf(create(kim, "본사", false), 0);
        expectFieldError(mvc.perform(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(body).cookie(accessToken(kim))), field, message);
    }

    static Stream<Arguments> fieldCases() {
        return Stream.of(
            Arguments.of("label", "\" \"", "배송지 이름을 입력해 주세요."),
            Arguments.of("label", text(31), "배송지 이름은 30자 이하입니다."),
            Arguments.of("recipientName", "\" \"", "받는 사람을 입력해 주세요."),
            Arguments.of("recipientName", text(21), "받는 사람은 20자 이하입니다."),
            Arguments.of("recipientPhone", "null", "휴대폰 번호를 입력해 주세요."),
            Arguments.of("recipientPhone", "\"0101234\"", "휴대폰 번호 형식이 맞지 않습니다."),
            Arguments.of("zipCode", "null", "주소를 검색해 주세요."),
            Arguments.of("zipCode", "\"1277\"", "우편번호 형식이 맞지 않습니다."),
            Arguments.of("address", "\" \"", "주소를 검색해 주세요."),
            Arguments.of("address", text(201), "주소는 200자 이하입니다."),
            Arguments.of("addressDetail", "\" \"", "상세 주소를 입력해 주세요."),
            Arguments.of("addressDetail", text(51), "상세 주소는 50자 이하입니다."));
    }

    @Test
    @DisplayName("로그인하지 않으면 401, 직원은 403")
    void access() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        Account staff = accountRepository.save(Account.create("staff01", "hash", "박담당", Role.STAFF));
        mvc.perform(get(URL).cookie(accessToken(staff))).andExpect(status().isForbidden());
    }

    /** 요청 본문의 한 칸을 json 값으로 바꾼다 */
    static String withField(String body, String field, String json) throws Exception {
        ObjectNode node = (ObjectNode) JSON.readTree(body);
        node.set(field.replaceAll("[\\[.].*", ""), JSON.readTree(json));
        return node.toString();
    }

    static void expectFieldError(ResultActions result, String field, String message) throws Exception {
        result.andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field == '%s')].message".formatted(field)).value(hasItem(message)));
    }

    static String text(int length) {
        return "\"" + "가".repeat(length) + "\"";
    }

    private ResultActions create(Account account, String label, boolean isDefault) throws Exception {
        return mvc.perform(post(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(label, "01012345678", isDefault))
            .cookie(accessToken(account)));
    }

    private static String body(String label, String phone, Boolean isDefault) {
        String flag = isDefault == null ? "" : ",\"isDefault\":" + isDefault;
        return """
            {"label":"%s","recipientName":"홍길동","recipientPhone":"%s","zipCode":"12773","address":"경기 광주시 오포로 00","addressDetail":"1층"%s}
            """.formatted(label, phone, flag);
    }

    private static Long idOf(ResultActions result, int index) throws Exception {
        String json = result.andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.data[" + index + "].id")).longValue();
    }

    private Cookie accessToken(Account account) {
        return new Cookie("access_token", jwtProvider.createAccessToken(account.getId(), account.getRole()));
    }
}
