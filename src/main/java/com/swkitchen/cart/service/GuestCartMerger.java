package com.swkitchen.cart.service;

import com.swkitchen.member.domain.Role;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 로그인·가입을 마친 뒤 비회원 장바구니를 회원 장바구니로 합친다. 아이디·소셜 로그인과 가입 뒤 로그인이 모두 부른다.
 * 합치기는 로그인과 따로 된 트랜잭션이라, 실패해도 로그인은 그대로 되고 비회원 장바구니가 남는다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GuestCartMerger {

    private final CartService cartService;

    /** 비회원 장바구니 쿠키를 지워야 하면 true. 합쳤거나 직원 로그인이면 지우고, 합치지 못했으면 남겨 둔다 */
    public boolean mergeAfterLogin(Long accountId, Role role, String guestKey) {
        if (guestKey == null || guestKey.isBlank()) {
            return false;
        }
        // 직원 계정은 장바구니를 쓰지 않는다. 합치지 않고 쿠키만 지운다
        if (role != Role.CUSTOMER) {
            return true;
        }
        try {
            cartService.mergeGuestCart(accountId, guestKey);
            return true;
        } catch (RuntimeException e) {
            log.warn("비회원 장바구니를 합치지 못했습니다. 계정 {}", accountId, e);
            return false;
        }
    }
}
