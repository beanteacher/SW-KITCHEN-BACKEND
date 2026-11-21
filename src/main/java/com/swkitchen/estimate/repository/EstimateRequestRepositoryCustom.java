package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.dto.EstimateDto;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface EstimateRequestRepositoryCustom {

    Page<EstimateDto.RequestWithRevisedAt> findCustomerPage(Long customerId, Pageable pageable);

    void increaseVersion(EstimateRequest request);

    // 아직 아무도 맡지 않았을 때만 맡긴다. 바뀐 행 수(0 또는 1)를 돌려준다
    long assign(Long id, Long staffId, LocalDateTime assignedAt);

    // staffId 가 있으면 견적 요청 상태 말고는 그 직원이 맡은 견적만 읽는다
    Page<EstimateDto.AdminRow> searchAdmin(EstimateDto.AdminSearchRequest request, Long staffId, Pageable pageable);

    Page<EstimateDto.AdminRow> searchAll(EstimateDto.AllSearchRequest request, Pageable pageable);

    // 견적 완료 상태의 견적서가 그 옵션을 잡아 둔 수량. 한 견적에 같은 옵션 줄이 여럿이면 더한다
    List<EstimateDto.ReservationRow> findReservations(Long optionId);
}
