package com.swkitchen.support.service;

import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.support.dto.DisputeRecordDto;
import com.swkitchen.support.repository.SupportDisputeRecordRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class DisputeRecordService {

    private final SupportDisputeRecordRepository disputeRecordRepository;

    public PageResponse<DisputeRecordDto.SummaryResponse> getPage(Pageable pageable) {
        return PageResponse.from(disputeRecordRepository
            .findByExpiresAtAfterOrderByCreatedAtDescIdDesc(LocalDateTime.now(), pageable)
            .map(DisputeRecordDto.SummaryResponse::from));
    }

    public DisputeRecordDto.Response get(Long id) {
        return disputeRecordRepository.findByIdAndExpiresAtAfter(id, LocalDateTime.now())
            .map(DisputeRecordDto.Response::from)
            .orElseThrow(() -> new AppException(ErrorCode.DISPUTE_RECORD_NOT_FOUND));
    }
}
