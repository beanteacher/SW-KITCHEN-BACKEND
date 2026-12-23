package com.swkitchen.order.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.order.domain.ClaimStatus;
import com.swkitchen.order.dto.OrderDto;
import com.swkitchen.order.service.AdminClaimService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 백오피스 반품·교환 관리. 권한은 ORDER_MANAGE (SecurityConfig), 요청마다 개인정보 열람 기록에 남는다 */
@RestController
@RequestMapping("/api/v1/admin/order-claim")
@RequiredArgsConstructor
public class AdminClaimController {

    private final AdminClaimService adminClaimService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<OrderDto.AdminClaimSummaryResponse>>> search(
            @RequestParam ClaimStatus status,
            Pageable pageable) {
        PageResponse<OrderDto.AdminClaimSummaryResponse> claims = adminClaimService.search(status, pageable);

        return ResponseEntity.ok(ApiResponse.success(claims));
    }

    @GetMapping("/requested-count")
    public ResponseEntity<ApiResponse<OrderDto.CountResponse>> countRequested() {
        OrderDto.CountResponse count = adminClaimService.countRequested();

        return ResponseEntity.ok(ApiResponse.success(count));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<OrderDto.AdminClaimDetailResponse>> get(@PathVariable Long id) {
        OrderDto.AdminClaimDetailResponse detail = adminClaimService.get(id);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PutMapping(value = "/{id}/received-on", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.AdminClaimDetailResponse>> receive(
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.ClaimReceiveRequest request) {
        OrderDto.AdminClaimDetailResponse detail = adminClaimService.receive(id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<ApiResponse<OrderDto.AdminClaimDetailResponse>> approve(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        OrderDto.AdminClaimDetailResponse detail = adminClaimService.approve(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }

    @PostMapping(value = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<OrderDto.AdminClaimDetailResponse>> reject(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody OrderDto.ClaimRejectRequest request) {
        OrderDto.AdminClaimDetailResponse detail = adminClaimService.reject(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(detail));
    }
}
