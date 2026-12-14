package com.swkitchen.order.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.service.OrderService;
import com.swkitchen.order.service.PaymentConfirmService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
    private final PaymentConfirmService paymentConfirmService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<OrderDto.SummaryResponse>>> searchMine(
            @AuthenticationPrincipal Long accountId,
            Pageable pageable) {
        PageResponse<OrderDto.SummaryResponse> orders = orderService.searchMine(accountId, pageable);

        return ResponseEntity.ok(ApiResponse.success(orders));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<OrderDto.DetailResponse>> getMine(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        OrderDto.DetailResponse detail = orderService.getMine(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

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

    @PostMapping(value = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.DetailResponse>> cancelMine(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.CancelRequest request) {
        OrderDto.DetailResponse detail = orderService.cancelMine(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PostMapping(value = "/{id}/claim", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.DetailResponse>> claimMine(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.ClaimRequest request) {
        OrderDto.DetailResponse detail = orderService.claimMine(accountId, id, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(detail));
    }

    @PostMapping("/{id}/cart")
    public ResponseEntity<ApiResponse<OrderDto.RecartResponse>> recartMine(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        OrderDto.RecartResponse result = orderService.recartMine(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(result));
    }

    /** 결제 창이 끝나면 화면이 부른다. 서버가 결제 업체에 직접 물어 판정한다 */
    @PostMapping("/{id}/payment")
    public ResponseEntity<ApiResponse<OrderDto.DetailResponse>> confirmPayment(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        OrderDto.DetailResponse detail = paymentConfirmService.confirmForCustomer(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }
}
