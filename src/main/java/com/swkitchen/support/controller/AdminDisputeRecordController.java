package com.swkitchen.support.controller;

import com.swkitchen.common.dto.ApiResponse;
import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.support.dto.DisputeRecordDto;
import com.swkitchen.support.service.DisputeRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/dispute-record")
@RequiredArgsConstructor
public class AdminDisputeRecordController {

    private final DisputeRecordService disputeRecordService;

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<DisputeRecordDto.SummaryResponse>>> getPage(Pageable pageable) {
        PageResponse<DisputeRecordDto.SummaryResponse> records = disputeRecordService.getPage(pageable);

        return ResponseEntity.ok(ApiResponse.success(records));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<DisputeRecordDto.Response>> get(@PathVariable Long id) {
        DisputeRecordDto.Response record = disputeRecordService.get(id);

        return ResponseEntity.ok(ApiResponse.success(record));
    }
}
