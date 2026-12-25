package com.swkitchen.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swkitchen.TestcontainersConfig;
import com.swkitchen.order.repository.SalesOrderNoSequenceRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfig.class)
class OrderNoIssuerConcurrencyTest {

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    SalesOrderNoSequenceRepository sequences;

    @Autowired
    OrderNoIssuer issuer;

    @Test
    @DisplayName("두 트랜잭션이 모두 빈 날짜를 읽은 뒤 첫 순번을 발급해도 둘 다 커밋된다")
    void firstOrders() throws Exception {
        LocalDate date = LocalDate.of(2098, 11, 22);
        CountDownLatch ready = new CountDownLatch(2);
        Callable<String> issue = () -> transactions.execute(status -> {
            assertThat(sequences.existsById(date)).isFalse();
            ready.countDown();
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
            return issuer.issue(date);
        });
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<String> first = pool.submit(issue);
            Future<String> second = pool.submit(issue);
            assertThat(List.of(first.get(), second.get()))
                .containsExactlyInAnyOrder("20981122-0001", "20981122-0002");
            assertThat(sequences.findById(date).orElseThrow().getLastNo()).isEqualTo(2);
        } finally {
            sequences.deleteById(date);
        }
    }
}
