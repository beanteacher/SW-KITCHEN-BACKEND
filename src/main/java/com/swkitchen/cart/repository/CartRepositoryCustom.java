package com.swkitchen.cart.repository;

import java.time.LocalDateTime;

public interface CartRepositoryCustom {

    /** 마지막으로 쓴 시각이 기준보다 앞선 비회원 장바구니를 줄과 함께 지우고, 지운 장바구니 수를 돌려준다 */
    long deleteGuestCartsUsedBefore(LocalDateTime cutoff);
}
