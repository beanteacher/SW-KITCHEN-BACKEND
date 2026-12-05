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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 고객의 견적 요청. 첨부 업로드의 X-Requested-With 헤더 검사는 SecurityConfig 에 있다 */
@RestController
@RequestMapping("/api/v1/estimate")
@RequiredArgsConstructor
public class EstimateController {

    private final EstimateService estimateService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<EstimateDto.SummaryResponse>>> searchMine(
            @AuthenticationPrincipal Long accountId,
            Pageable pageable) {
        PageResponse<EstimateDto.SummaryResponse> estimates = estimateService.searchMine(accountId, pageable);

        return ResponseEntity.ok(ApiResponse.success(estimates));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<EstimateDto.Response>> getMine(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        EstimateDto.Response estimate = estimateService.getMine(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(estimate));
    }

    // 주소가 5분 뒤 막히므로 브라우저가 이 응답을 기억하지 않게 한다
    @GetMapping("/{id}/file/{fileId}")
    public ResponseEntity<Void> openFile(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @PathVariable Long fileId) {
        URI url = estimateService.fileUrl(accountId, id, fileId);

        return ResponseEntity.status(HttpStatus.FOUND)
            .location(url)
            .cacheControl(CacheControl.noStore())
            .build();
    }

    @PostMapping(value = "/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<EstimateDto.FileUploadResponse>> uploadFile(
            @AuthenticationPrincipal Long accountId,
            @RequestPart("file") MultipartFile file) {
        EstimateDto.FileUploadResponse uploaded = estimateService.uploadFile(accountId, file);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(uploaded));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<EstimateDto.Response>> create(
            @AuthenticationPrincipal Long accountId,
            @Valid @RequestBody EstimateDto.CreateRequest request) {
        EstimateDto.Response created = estimateService.create(accountId, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(created));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<EstimateDto.Response>> update(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody EstimateDto.UpdateRequest request) {
        EstimateDto.Response updated = estimateService.update(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<EstimateDto.Response>> cancel(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        EstimateDto.Response canceled = estimateService.cancel(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(canceled));
    }
}
