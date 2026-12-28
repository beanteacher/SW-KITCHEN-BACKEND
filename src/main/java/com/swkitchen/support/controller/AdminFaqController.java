package com.swkitchen.support.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.support.dto.ArticleDto;
import com.swkitchen.support.service.ArticleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/faq")
@RequiredArgsConstructor
public class AdminFaqController {

    private final ArticleService articleService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ArticleDto.AdminFaqSummaryResponse>>> getPage(Pageable pageable) {
        PageResponse<ArticleDto.AdminFaqSummaryResponse> faqs = articleService.getAdminFaqPage(pageable);

        return ResponseEntity.ok(ApiResponse.success(faqs));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ArticleDto.AdminFaqResponse>> get(@PathVariable Long id) {
        ArticleDto.AdminFaqResponse faq = articleService.getAdminFaq(id);

        return ResponseEntity.ok(ApiResponse.success(faq));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ArticleDto.AdminFaqResponse>> create(@Valid @RequestBody ArticleDto.FaqCreateRequest request) {
        ArticleDto.AdminFaqResponse faq = articleService.createFaq(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(faq));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ArticleDto.AdminFaqResponse>> update(
            @PathVariable Long id,
            @Valid @RequestBody ArticleDto.FaqUpdateRequest request) {
        ArticleDto.AdminFaqResponse faq = articleService.updateFaq(id, request);

        return ResponseEntity.ok(ApiResponse.success(faq));
    }
}
