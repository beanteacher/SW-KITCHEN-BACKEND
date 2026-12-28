package com.swkitchen.cart.service;

import com.swkitchen.cart.domain.Cart;
import com.swkitchen.cart.repository.CartRepository;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 마지막으로 쓴 뒤 6시간이 지난 비회원 장바구니를 지운다. 그 전에도 조회할 때는 빈 장바구니로 본다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuestCartCleaner {

    private final CartRepository cartRepository;

    @Scheduled(fixedRate = 1, timeUnit = TimeUnit.HOURS)
    @Transactional
    public void deleteExpired() {
        long deleted = cartRepository.deleteGuestCartsUsedBefore(LocalDateTime.now().minusHours(Cart.GUEST_TTL_HOURS));
        log.info("6시간 지난 비회원 장바구니 {}개를 지웠습니다", deleted);
    }
}
