package com.swkitchen.support.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.support.dto.InquiryDto;
import com.swkitchen.support.service.InquiryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inquiry")
@RequiredArgsConstructor
public class InquiryController {

    private final InquiryService inquiryService;

    @PostMapping
    public ResponseEntity<ApiResponse<InquiryDto.Response>> create(
            @AuthenticationPrincipal Long accountId,
            @Valid @RequestBody InquiryDto.CreateRequest request) {
        InquiryDto.Response inquiry = inquiryService.create(accountId, request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(inquiry));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<InquiryDto.SummaryResponse>>> getPage(
            @AuthenticationPrincipal Long accountId,
            @Valid InquiryDto.SearchRequest request,
            Pageable pageable) {
        PageResponse<InquiryDto.SummaryResponse> inquiries = inquiryService.getMyPage(accountId, request, pageable);

        return ResponseEntity.ok(ApiResponse.success(inquiries));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<InquiryDto.Response>> get(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id) {
        InquiryDto.Response inquiry = inquiryService.getMine(accountId, id);

        return ResponseEntity.ok(ApiResponse.success(inquiry));
    }
}
