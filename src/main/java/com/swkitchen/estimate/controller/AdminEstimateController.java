package com.swkitchen.estimate.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.service.EstimateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 백오피스 견적. 요청마다 직원 이용 기록이 남는다 (PrivacyAuditFilter) */
@RestController
@RequestMapping("/api/v1/admin/estimate")
@RequiredArgsConstructor
public class AdminEstimateController {

    private final EstimateService estimateService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<EstimateDto.AdminSummaryResponse>>> search(
            @AuthenticationPrincipal Long accountId,
            @Valid EstimateDto.AdminSearchRequest request,
            Pageable pageable) {
        PageResponse<EstimateDto.AdminSummaryResponse> estimates = estimateService.searchAdmin(accountId, request, pageable);

        return ResponseEntity.ok(ApiResponse.success(estimates));
    }

    @GetMapping("/requested-count")
    public ResponseEntity<ApiResponse<EstimateDto.CountResponse>> countRequested() {
        EstimateDto.CountResponse count = estimateService.countRequested();

        return ResponseEntity.ok(ApiResponse.success(count));
    }
}
