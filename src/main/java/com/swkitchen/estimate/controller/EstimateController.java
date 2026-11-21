package com.swkitchen.estimate.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.estimate.service.EstimateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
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
}
