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
@RequestMapping("/api/v1/admin/notice")
@RequiredArgsConstructor
public class AdminNoticeController {

    private final ArticleService articleService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<ArticleDto.AdminNoticeSummaryResponse>>> getPage(Pageable pageable) {
        PageResponse<ArticleDto.AdminNoticeSummaryResponse> notices = articleService.getAdminNoticePage(pageable);

        return ResponseEntity.ok(ApiResponse.success(notices));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ArticleDto.AdminNoticeResponse>> get(@PathVariable Long id) {
        ArticleDto.AdminNoticeResponse notice = articleService.getAdminNotice(id);

        return ResponseEntity.ok(ApiResponse.success(notice));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ArticleDto.AdminNoticeResponse>> create(@Valid @RequestBody ArticleDto.NoticeCreateRequest request) {
        ArticleDto.AdminNoticeResponse notice = articleService.createNotice(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(notice));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ArticleDto.AdminNoticeResponse>> update(
            @PathVariable Long id,
            @Valid @RequestBody ArticleDto.NoticeUpdateRequest request) {
        ArticleDto.AdminNoticeResponse notice = articleService.updateNotice(id, request);

        return ResponseEntity.ok(ApiResponse.success(notice));
    }
}
