package com.swkitchen.estimate.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.common.security.JwtProvider;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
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
class EstimateAssignConcurrencyTest {

    static final int STAFF_COUNT = 10;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    EstimateRequestRepository requestRepository;

    @Autowired
    JwtProvider jwtProvider;

    @Autowired
    JdbcTemplate jdbc;

    @LocalServerPort
    int port;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM privacy_audit_log");
        jdbc.update("DELETE FROM estimate_request");
        jdbc.update("DELETE FROM account");
    }

    @Test
    @DisplayName("직원 10명이 같은 견적 요청의 담당 배정을 동시에 누르면 한 명만 맡고 나머지는 409 ESTIMATE_ALREADY_ASSIGNED 다")
    void onlyOneAssigns() throws Exception {
        Account customer = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        EstimateRequest request = requestRepository.save(EstimateRequest.create(customer, sheet()));
        List<Account> staffs = new ArrayList<>();
        for (int i = 0; i < STAFF_COUNT; i++) {
            staffs.add(accountRepository.save(Account.create("staff%02d".formatted(i), "hash", "담당" + i, Role.STAFF)));
        }

        CountDownLatch start = new CountDownLatch(1);
        HttpClient client = HttpClient.newHttpClient();
        List<Future<HttpResponse<String>>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(STAFF_COUNT)) {
            for (Account staff : staffs) {
                HttpRequest assign = HttpRequest.newBuilder(URI.create("http://localhost:%d/api/v1/admin/estimate/%d/assign".formatted(port, request.getId())))
                    .header("Cookie", "access_token=" + jwtProvider.createAccessToken(staff.getId(), staff.getRole()))
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
                responses.add(pool.submit(() -> {
                    start.await();
                    return client.send(assign, HttpResponse.BodyHandlers.ofString());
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
            assertThat(conflictCodes).hasSize(STAFF_COUNT - 1).containsOnly("ESTIMATE_ALREADY_ASSIGNED");
        }

        Long staffId = jdbc.queryForObject("SELECT staff_account_id FROM estimate_request WHERE id = ?", Long.class, request.getId());
        Integer version = jdbc.queryForObject("SELECT version FROM estimate_request WHERE id = ?", Integer.class, request.getId());
        assertThat(staffs).extracting(Account::getId).contains(staffId);
        assertThat(version).isEqualTo(1);
    }

    private static RequestSheet sheet() {
        return RequestSheet.of(
            BusinessType.KOREAN,
            StoreState.NEW,
            "한끼식당 광주점",
            null,
            null,
            Address.of("12773", "경기 광주시 오포읍 문형산길 00", "1층"),
            "경기",
            "광주시",
            "1",
            false,
            null,
            KitchenSpec.of(new BigDecimal("25.0"), new BigDecimal("6.5"), GasType.LNG, null),
            "4구 레인지가 필요합니다.",
            LocalDateTime.of(2026, 11, 20, 15, 0),
            null);
    }
}
