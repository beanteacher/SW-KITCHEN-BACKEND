package com.swkitchen.order.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 고객의 주문. 결제는 고객 계정으로만 한다 (비회원은 로그인 화면으로 간다) */
@RestController
@RequestMapping("/api/v1/order")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping(value = "/cart", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.PaymentWindowResponse>> createCartOrder(
            @AuthenticationPrincipal Long accountId,
            @Valid @RequestBody OrderDto.CartOrderRequest request) {
        OrderDto.PaymentWindowResponse window = orderService.createCartOrder(accountId, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(window));
    }

    @PostMapping(value = "/estimate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.PaymentWindowResponse>> createEstimateOrder(
            @AuthenticationPrincipal Long accountId,
            @Valid @RequestBody OrderDto.EstimateOrderRequest request) {
        OrderDto.PaymentWindowResponse window = orderService.createEstimateOrder(accountId, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(window));
    }
}
