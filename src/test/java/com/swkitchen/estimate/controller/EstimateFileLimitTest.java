package com.swkitchen.estimate.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Role;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// MockMvc 는 업로드 크기 한도를 검사하지 않아 실제 서버로 보낸다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class EstimateFileLimitTest {

    @Autowired
    JwtProvider jwtProvider;

    @LocalServerPort
    int port;

    @Test
    @DisplayName("견적 첨부가 20MB 를 넘으면 400 FILE_TOO_LARGE 이다")
    void tooLarge() throws Exception {
        byte[] content = new byte[20 * 1024 * 1024 + 1];
        String boundary = "boundary";
        byte[] head = ("--" + boundary + "\r\n"
            + "Content-Disposition: form-data; name=\"file\"; filename=\"big.pdf\"\r\n"
            + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/estimate/file"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Cookie", "access_token=" + jwtProvider.createAccessToken(1L, Role.CUSTOMER))
            .POST(HttpRequest.BodyPublishers.ofByteArrays(List.of(head, content, tail)))
            .build();

        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo("FILE_TOO_LARGE");
    }
}
