package com.swkitchen.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.swkitchen.TestcontainersConfig;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.repository.EstimateRequestFileRepository;
import com.swkitchen.estimate.repository.EstimateRequestRepository;
import com.swkitchen.estimate.service.EstimateService;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.exception.SdkClientException;

// 저장소 삭제는 저장이 끝난 뒤에 일어나서 실제로 저장하고, 끝나면 직접 지운다
@SpringBootTest
@Import(TestcontainersConfig.class)
class FileDeleteFailureLoggerTest {

    @MockitoSpyBean
    EstimateFileStorage fileStorage;

    @Autowired
    EstimateService estimateService;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    EstimateRequestRepository requestRepository;

    @Autowired
    EstimateRequestFileRepository fileRepository;

    @Autowired
    TransactionTemplate transaction;

    @Autowired
    JdbcTemplate jdbc;

    // 파일에 쓰는 것은 logback-spring.xml 설정이라, 이 로거로 기록이 나가는지만 본다
    Logger logger = (Logger) LoggerFactory.getLogger(FileDeleteFailureLogger.class);
    ListAppender<ILoggingEvent> recorded = new ListAppender<>();

    @BeforeEach
    void attach() {
        recorded.start();
        logger.addAppender(recorded);
    }

    @AfterEach
    void cleanUp() {
        logger.detachAppender(recorded);
        jdbc.update("DELETE FROM estimate_request_file");
        jdbc.update("DELETE FROM estimate_request");
        jdbc.update("DELETE FROM account");
    }

    @Test
    @DisplayName("탈퇴가 저장된 뒤 S3 에서 첨부를 못 지우면 탈퇴는 그대로 끝나고, 그 키를 삭제 실패 기록에 남긴다")
    void recordsUndeletedFile() {
        String key = "estimates/%s.pdf".formatted(UUID.randomUUID());
        Account customer = accountRepository.save(Account.create("kitchen01", "hash", "김주방", Role.CUSTOMER));
        EstimateRequest request = requestRepository.save(EstimateRequest.create(customer, sheet()));
        fileRepository.save(EstimateRequestFile.create(request, key, "평면도.pdf", 10, 1));
        doThrow(SdkClientException.create("S3 에 닿지 않습니다")).when(fileStorage).delete(anyString());

        transaction.executeWithoutResult(status -> estimateService.deleteForWithdrawal(customer.getId()));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM estimate_request", Integer.class)).isZero();
        assertThat(recorded.list)
            .extracting(ILoggingEvent::getFormattedMessage)
            .singleElement()
            .satisfies(message -> assertThat(message).contains("key=" + key).contains("S3 에 닿지 않습니다"));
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
