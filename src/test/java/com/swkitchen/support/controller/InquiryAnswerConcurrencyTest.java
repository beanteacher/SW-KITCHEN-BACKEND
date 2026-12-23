package com.swkitchen.support.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.support.domain.InquiryKind;
import com.swkitchen.support.domain.SupportInquiry;
import com.swkitchen.support.repository.SupportInquiryRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 여러 요청이 각자 트랜잭션으로 저장돼야 해서 실제 서버에 보내고, 끝나면 직접 지운다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class InquiryAnswerConcurrencyTest {

    static final int STAFF_COUNT = 10;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    SupportInquiryRepository inquiryRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @LocalServerPort
    int port;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM privacy_audit_log");
        jdbc.update("DELETE FROM support_inquiry");
        jdbc.update("DELETE FROM account");
    }

    @Test
    @DisplayName("직원 10명이 같은 문의에 동시에 답하면 한 답변만 저장되고 나머지는 409 INQUIRY_ALREADY_ANSWERED 다")
    void onlyOneAnswers() throws Exception {
        Account customer = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        SupportInquiry inquiry = inquiryRepository.save(SupportInquiry.create(customer, InquiryKind.GENERAL, "문의", "내용"));
        List<Account> staffs = new ArrayList<>();
        for (int i = 0; i < STAFF_COUNT; i++) {
            staffs.add(accountRepository.save(Account.create("staff%02d".formatted(i), "hash", "담당" + i, Role.STAFF)));
        }

        CountDownLatch start = new CountDownLatch(1);
        HttpClient client = HttpClient.newHttpClient();
        List<Future<HttpResponse<String>>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(STAFF_COUNT)) {
            for (Account staff : staffs) {
                HttpRequest answer = HttpRequest.newBuilder(URI.create("http://localhost:%d/api/v1/admin/inquiry/%d/answer".formatted(port, inquiry.getId())))
                    .header("Cookie", "access_token=" + jwtProvider.createAccessToken(staff.getId(), staff.getRole()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"answer\":\"%s 의 답변\"}".formatted(staff.getUserId())))
                    .build();
                responses.add(pool.submit(() -> {
                    start.await();
                    return client.send(answer, HttpResponse.BodyHandlers.ofString());
                }));
            }
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            List<String> conflictCodes = new ArrayList<>();
            for (Future<HttpResponse<String>> future : responses) {
                HttpResponse<String> response = future.get();
                statuses.add(response.statusCode());
                if (response.statusCode() == 409) {
                    conflictCodes.add(JsonPath.read(response.body(), "$.code"));
                }
            }

            assertThat(statuses).containsOnly(200, 409);
            assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
            assertThat(conflictCodes).hasSize(STAFF_COUNT - 1).containsOnly("INQUIRY_ALREADY_ANSWERED");
        }

        Long staffId = jdbc.queryForObject("SELECT staff_account_id FROM support_inquiry WHERE id = ?", Long.class, inquiry.getId());
        String answer = jdbc.queryForObject("SELECT answer FROM support_inquiry WHERE id = ?", String.class, inquiry.getId());
        Account winner = staffs.stream().filter(staff -> staff.getId().equals(staffId)).findFirst().orElseThrow();
        assertThat(answer).isEqualTo(winner.getUserId() + " 의 답변");
    }
}
