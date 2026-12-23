package com.swkitchen.support.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.support.dto.ArticleDto;
import com.swkitchen.support.service.ArticleService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notice")
@RequiredArgsConstructor
public class NoticeController {

    private final ArticleService articleService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ArticleDto.NoticeSummaryResponse>>> getPage(Pageable pageable) {
        PageResponse<ArticleDto.NoticeSummaryResponse> notices = articleService.getNoticePage(pageable);

        return ResponseEntity.ok(ApiResponse.success(notices));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ArticleDto.NoticeResponse>> get(@PathVariable Long id) {
        ArticleDto.NoticeResponse notice = articleService.getNotice(id);

        return ResponseEntity.ok(ApiResponse.success(notice));
    }
}
