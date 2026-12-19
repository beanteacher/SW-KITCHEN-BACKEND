package com.swkitchen.cart.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.swkitchen.member.domain.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GuestCartMergerTest {

    @Mock
    CartService cartService;

    @InjectMocks
    GuestCartMerger merger;

    @Test
    @DisplayName("합치기가 실패해도 예외를 던지지 않아 로그인은 그대로 되고, 비회원 쿠키는 남긴다")
    void failureKeepsCookie() {
        willThrow(new IllegalStateException("DB 오류")).given(cartService).mergeGuestCart(1L, "key");

        assertThat(merger.mergeAfterLogin(1L, Role.CUSTOMER, "key")).isFalse();
    }

    @Test
    @DisplayName("고객이면 합치고 쿠키를 지운다. 직원이면 합치지 않고 쿠키만 지운다. 쿠키가 없으면 아무것도 하지 않는다")
    void byRole() {
        assertThat(merger.mergeAfterLogin(1L, Role.CUSTOMER, "key")).isTrue();
        verify(cartService).mergeGuestCart(1L, "key");

        assertThat(merger.mergeAfterLogin(2L, Role.STAFF, "key")).isTrue();
        verify(cartService, never()).mergeGuestCart(2L, "key");

        assertThat(merger.mergeAfterLogin(1L, Role.CUSTOMER, null)).isFalse();
    }
}
