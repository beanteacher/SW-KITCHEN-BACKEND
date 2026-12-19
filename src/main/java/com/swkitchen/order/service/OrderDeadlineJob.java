package com.swkitchen.order.service;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 결제 마감이 지난 주문을 1분마다 끝내고, 보이지 않는 오래된 결제 시도를 하루 한 번 지운다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderDeadlineJob {

    /** 결제 시도 기록(시간 지남)을 이만큼 두었다가 지운다 */
    static final int EXPIRED_KEEP_DAYS = 7;

    private final OrderDeadlineService deadlineService;

    @Scheduled(fixedRate = 1, timeUnit = TimeUnit.MINUTES)
    public void closeOverdue() {
        LocalDateTime now = LocalDateTime.now();
        for (Long orderId : deadlineService.findOverdue(now)) {
            try {
                deadlineService.closeOverdue(orderId, now);
            } catch (RuntimeException e) {
                // 결제 업체 오류 등. 주문은 그대로이고 다음 정리 때 다시 한다
                log.warn("결제 마감이 지난 주문을 끝내지 못했습니다: order={}, {}", orderId, e.getMessage());
            }
        }
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void deleteOldExpired() {
        int deleted = deadlineService.deleteExpiredBefore(LocalDateTime.now().minusDays(EXPIRED_KEEP_DAYS));
        log.info("오래된 결제 시도 {}건을 지웠습니다", deleted);
    }
}
