package com.swkitchen.support.service;

import com.swkitchen.support.repository.SupportDisputeRecordRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 보관 기한이 지난 분쟁 기록을 하루 한 번 지운다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DisputeRecordCleaner {

    private final SupportDisputeRecordRepository disputeRecordRepository;

    @Scheduled(cron = "0 10 5 * * *", zone = "Asia/Seoul")
    @Transactional
    public void deleteExpired() {
        int deleted = disputeRecordRepository.deleteByExpiresAtLessThanEqual(LocalDateTime.now());
        log.info("보관 기간이 지난 분쟁 기록 {}건을 지웠습니다", deleted);
    }
}
