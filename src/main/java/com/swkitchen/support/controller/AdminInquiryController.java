package com.swkitchen.support.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.support.dto.InquiryDto;
import com.swkitchen.support.service.InquiryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/inquiry")
@RequiredArgsConstructor
public class AdminInquiryController {

    private final InquiryService inquiryService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<InquiryDto.AdminSummaryResponse>>> search(
            @Valid InquiryDto.AdminSearchRequest request,
            Pageable pageable) {
        PageResponse<InquiryDto.AdminSummaryResponse> inquiries = inquiryService.searchAdmin(request, pageable);

        return ResponseEntity.ok(ApiResponse.success(inquiries));
    }

    @GetMapping("/waiting-count")
    public ResponseEntity<ApiResponse<InquiryDto.WaitingCountResponse>> countWaiting() {
        InquiryDto.WaitingCountResponse count = inquiryService.countWaiting();

        return ResponseEntity.ok(ApiResponse.success(count));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<InquiryDto.AdminResponse>> get(@PathVariable Long id) {
        InquiryDto.AdminResponse inquiry = inquiryService.getAdmin(id);

        return ResponseEntity.ok(ApiResponse.success(inquiry));
    }

    @PostMapping("/{id}/answer")
    public ResponseEntity<ApiResponse<InquiryDto.AdminResponse>> answer(
            @AuthenticationPrincipal Long accountId,
            @PathVariable Long id,
            @Valid @RequestBody InquiryDto.AnswerRequest request) {
        InquiryDto.AdminResponse inquiry = inquiryService.answer(accountId, id, request);

        return ResponseEntity.ok(ApiResponse.success(inquiry));
    }
}
