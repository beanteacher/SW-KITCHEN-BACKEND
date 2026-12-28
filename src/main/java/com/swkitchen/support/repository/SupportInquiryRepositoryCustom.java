package com.swkitchen.support.repository;

import com.swkitchen.support.domain.SupportInquiry;
import com.swkitchen.support.dto.InquiryDto;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SupportInquiryRepositoryCustom {

    Page<SupportInquiry> searchAdmin(InquiryDto.AdminSearchRequest request, Pageable pageable);

    /** 답변 대기인 문의에만 답변을 넣는다. 바뀐 행 수를 돌려준다 */
    long answer(Long id, String answer, Long staffId, LocalDateTime answeredAt);
}
