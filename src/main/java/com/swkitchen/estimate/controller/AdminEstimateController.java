package com.swkitchen.estimate.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.service.EstimateService;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 백오피스 견적. 첨부 미리보기 말고는 요청마다 직원 이용 기록이 남는다 (PrivacyAuditFilter) */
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

    // 관리자만 쓴다 (SecurityConfig)
    @GetMapping("/all")
    public ResponseEntity<ApiResponse<PageResponse<EstimateDto.AdminSummaryResponse>>> searchAll(
            @Valid EstimateDto.AllSearchRequest request,
            Pageable pageable) {
        PageResponse<EstimateDto.AdminSummaryResponse> estimates = estimateService.searchAll(request, pageable);

        return ResponseEntity.ok(ApiResponse.success(estimates));
    }

    @GetMapping("/requested-count")
    public ResponseEntity<ApiResponse<EstimateDto.CountResponse>> countRequested() {
        EstimateDto.CountResponse count = estimateService.countRequested();

        return ResponseEntity.ok(ApiResponse.success(count));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<EstimateDto.AdminResponse>> get(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        EstimateDto.AdminResponse estimate = estimateService.getAdmin(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(estimate));
    }

    // 맡은 뒤 화면은 상세를 다시 불러 휴대폰 번호를 보여준다
    @PostMapping("/{id}/assign")
    public ResponseEntity<ApiResponse<Void>> assign(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        estimateService.assign(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PutMapping("/{id}/estimate")
    public ResponseEntity<ApiResponse<EstimateDto.AdminResponse>> complete(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody EstimateDto.CompleteRequest request) {
        EstimateDto.AdminResponse completed = estimateService.complete(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(completed));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<EstimateDto.AdminResponse>> cancel(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        EstimateDto.AdminResponse canceled = estimateService.cancelByStaff(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(canceled));
    }

    // 원본 열기·내려받기. 주소가 5분 뒤 막히므로 브라우저가 이 응답을 기억하지 않게 한다
    @GetMapping("/{id}/file/{fileId}")
    public ResponseEntity<Void> openFile(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @PathVariable Long fileId) {
        URI url = estimateService.fileUrlForStaff(accountId, id, fileId);

        return redirect(url);
    }

    // 화면 안 미리보기. 상세를 열 때 이미 기록해서 이용 기록에서 뺀다
    @GetMapping("/{id}/file/{fileId}/preview")
    public ResponseEntity<Void> previewFile(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @PathVariable Long fileId) {
        URI url = estimateService.fileUrlForStaff(accountId, id, fileId);

        return redirect(url);
    }

    private static ResponseEntity<Void> redirect(URI url) {
        return ResponseEntity.status(HttpStatus.FOUND)
            .location(url)
            .cacheControl(CacheControl.noStore())
            .build();
    }

    // 관리자만 쓴다 (SecurityConfig)
    @PatchMapping("/{id}/staff")
    public ResponseEntity<ApiResponse<EstimateDto.AdminResponse>> changeStaff(
            @PathVariable Long id,
            @Valid @RequestBody EstimateDto.StaffChangeRequest request) {
        EstimateDto.AdminResponse changed = estimateService.changeStaff(id, request);

        return ResponseEntity.ok(ApiResponse.success(changed));
    }
}
