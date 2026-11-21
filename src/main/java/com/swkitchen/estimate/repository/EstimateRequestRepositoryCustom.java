package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.dto.EstimateDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface EstimateRequestRepositoryCustom {

    Page<EstimateDto.RequestWithRevisedAt> findCustomerPage(Long customerId, Pageable pageable);

    void increaseVersion(EstimateRequest request);

    // staffId 가 있으면 견적 요청 상태 말고는 그 직원이 맡은 견적만 읽는다
    Page<EstimateDto.AdminRow> searchAdmin(EstimateDto.AdminSearchRequest request, Long staffId, Pageable pageable);
}
