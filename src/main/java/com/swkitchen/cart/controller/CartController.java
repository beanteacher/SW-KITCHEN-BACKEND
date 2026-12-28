package com.swkitchen.cart.controller;

import static com.swkitchen.common.security.AuthCookies.GUEST_CART;

import com.swkitchen.cart.dto.CartDto;
import com.swkitchen.cart.service.CartService;
import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.security.AuthCookies;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 장바구니. 비회원도 쓰므로 공개 경로이고, 로그인하지 않았으면 guest_cart 쿠키로 장바구니를 찾는다 */
@RestController
@RequestMapping("/api/v1/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;
    private final AuthCookies authCookies;

    @GetMapping
    public ResponseEntity<ApiResponse<CartDto.Response>> get(
            @AuthenticationPrincipal Long accountId,
            @CookieValue(name = GUEST_CART, required = false) String guestKey) {
        CartDto.Result result = cartService.get(accountId, guestKey);

        return respond(result);
    }

    @PostMapping(value = "/item", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<CartDto.Response>> add(
            @AuthenticationPrincipal Long accountId,
            @CookieValue(name = GUEST_CART, required = false) String guestKey,
            @Valid @RequestBody CartDto.AddRequest request) {
        CartDto.Result result = cartService.add(accountId, guestKey, request);

        return respond(result);
    }

    @PatchMapping(value = "/item/{productOptionId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<CartDto.Response>> changeQuantity(
            @AuthenticationPrincipal Long accountId,
            @CookieValue(name = GUEST_CART, required = false) String guestKey,
            @PathVariable Long productOptionId,
            @Valid @RequestBody CartDto.QuantityRequest request) {
        CartDto.Result result = cartService.changeQuantity(accountId, guestKey, productOptionId, request);

        return respond(result);
    }

    @DeleteMapping("/item")
    public ResponseEntity<ApiResponse<CartDto.Response>> remove(
            @AuthenticationPrincipal Long accountId,
            @CookieValue(name = GUEST_CART, required = false) String guestKey,
            @RequestParam @NotEmpty @Size(max = 100) List<Long> optionIds) {
        CartDto.Result result = cartService.remove(accountId, guestKey, optionIds);

        return respond(result);
    }

    // 비회원이면 쿠키를 다시 주어 6시간을 새로 센다
    private ResponseEntity<ApiResponse<CartDto.Response>> respond(CartDto.Result result) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok();
        if (result.guestKey() != null) {
            builder.header(HttpHeaders.SET_COOKIE, authCookies.guestCart(result.guestKey(), CartService.GUEST_COOKIE_TIME).toString());
        }
        return builder.body(ApiResponse.success(result.cart()));
    }
}
