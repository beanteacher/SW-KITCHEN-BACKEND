package com.swkitchen.support.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.support.dto.ArticleDto;
import com.swkitchen.support.service.ArticleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/faq")
@RequiredArgsConstructor
public class FaqController {

    private final ArticleService articleService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ArticleDto.FaqResponse>>> search(
            @Valid ArticleDto.FaqSearchRequest request,
            Pageable pageable) {
        PageResponse<ArticleDto.FaqResponse> faqs = articleService.searchFaq(request, pageable);

        return ResponseEntity.ok(ApiResponse.success(faqs));
    }
}
