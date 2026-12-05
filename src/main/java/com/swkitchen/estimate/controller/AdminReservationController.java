package com.swkitchen.estimate.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.service.EstimateService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 제품 저장이 STOCK_BELOW_RESERVED 로 막혔을 때 제품 화면이 부른다. 권한은 제품 관리(PRODUCT_MANAGE)를 따른다 */
@RestController
@RequestMapping("/api/v1/admin/product/option")
@RequiredArgsConstructor
public class AdminReservationController {

    private final EstimateService estimateService;

    @GetMapping("/{optionId}/reservation")
    public ResponseEntity<ApiResponse<List<EstimateDto.ReservationResponse>>> findReservations(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long optionId) {
        List<EstimateDto.ReservationResponse> reservations = estimateService.findReservations(accountId, optionId);

        return ResponseEntity.ok(ApiResponse.success(reservations));
    }
}
