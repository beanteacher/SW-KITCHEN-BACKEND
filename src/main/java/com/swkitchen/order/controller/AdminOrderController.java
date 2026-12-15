package com.swkitchen.order.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.service.AdminOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 백오피스 주문 관리. 권한은 ORDER_MANAGE (SecurityConfig), 요청마다 개인정보 열람 기록에 남는다 */
@RestController
@RequestMapping("/api/v1/admin/order")
@RequiredArgsConstructor
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<OrderDto.AdminSummaryResponse>>> search(
            @Valid OrderDto.AdminSearchRequest request,
            Pageable pageable) {
        PageResponse<OrderDto.AdminSummaryResponse> orders = adminOrderService.search(request, pageable);

        return ResponseEntity.ok(ApiResponse.success(orders));
    }

    @GetMapping("/paid-count")
    public ResponseEntity<ApiResponse<OrderDto.CountResponse>> countPaid() {
        OrderDto.CountResponse count = adminOrderService.countPaid();

        return ResponseEntity.ok(ApiResponse.success(count));
    }

    @GetMapping("/refund")
    public ResponseEntity<ApiResponse<PageResponse<OrderDto.PendingRefundResponse>>> searchPendingRefunds(Pageable pageable) {
        PageResponse<OrderDto.PendingRefundResponse> refunds = adminOrderService.searchPendingRefunds(pageable);

        return ResponseEntity.ok(ApiResponse.success(refunds));
    }

    @GetMapping("/refund/pending-count")
    public ResponseEntity<ApiResponse<OrderDto.CountResponse>> countPendingRefunds() {
        OrderDto.CountResponse count = adminOrderService.countPendingRefunds();

        return ResponseEntity.ok(ApiResponse.success(count));
    }

    @PostMapping(value = "/refund/complete", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.RefundCompleteResponse>> completeRefunds(
            @AuthenticationPrincipal Long accountId,
            @Valid @RequestBody OrderDto.RefundCompleteRequest request) {
        OrderDto.RefundCompleteResponse result = adminOrderService.completeRefunds(accountId, request);

        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<OrderDto.AdminDetailResponse>> get(@PathVariable Long id) {
        OrderDto.AdminDetailResponse detail = adminOrderService.get(id);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PostMapping(value = "/{id}/ready", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.AdminDetailResponse>> ready(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.ReadyRequest request) {
        OrderDto.AdminDetailResponse detail = adminOrderService.ready(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PutMapping(value = "/{id}/tracking", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.AdminDetailResponse>> registerTracking(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.TrackingRequest request) {
        OrderDto.AdminDetailResponse detail = adminOrderService.registerTracking(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PostMapping(value = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.AdminDetailResponse>> cancel(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.StaffCancelRequest request) {
        OrderDto.AdminDetailResponse detail = adminOrderService.cancel(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PostMapping(value = "/{id}/deliver", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.AdminDetailResponse>> deliver(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.VersionRequest request) {
        OrderDto.AdminDetailResponse detail = adminOrderService.deliver(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }
}
