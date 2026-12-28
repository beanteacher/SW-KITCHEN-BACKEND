package com.swkitchen.support.service;

import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import com.swkitchen.member.repository.AccountIdentityRepository;
import com.swkitchen.member.repository.AccountRepository;
import com.swkitchen.support.domain.SupportDisputeRecord;
import com.swkitchen.support.domain.SupportInquiry;
import com.swkitchen.support.dto.InquiryDto;
import com.swkitchen.support.repository.SupportDisputeRecordRepository;
import com.swkitchen.support.repository.SupportInquiryRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class InquiryService {

    private final SupportInquiryRepository inquiryRepository;
    private final SupportDisputeRecordRepository disputeRecordRepository;
    private final AccountRepository accountRepository;
    private final AccountIdentityRepository accountIdentityRepository;
    private final SupportProperties properties;

    /** 탈퇴 도중에 새 글이 들어오지 않게 계정 행을 먼저 잠근다 */
    public InquiryDto.Response create(Long customerId, InquiryDto.CreateRequest request) {
        Account customer = lockCustomer(customerId);
        SupportInquiry inquiry = inquiryRepository.save(
            SupportInquiry.create(customer, request.kind(), request.title(), request.body()));

        return InquiryDto.Response.from(inquiry);
    }

    @Transactional(readOnly = true)
    public PageResponse<InquiryDto.SummaryResponse> getMyPage(Long customerId, InquiryDto.SearchRequest request, Pageable pageable) {
        return PageResponse.from(inquiryRepository
            .findByCustomerIdAndKindInOrderByCreatedAtDescIdDesc(customerId, request.board().getKinds(), pageable)
            .map(InquiryDto.SummaryResponse::from));
    }

    /** 다른 고객의 글도 없는 글과 같은 답을 줘서 있는지 알리지 않는다 */
    @Transactional(readOnly = true)
    public InquiryDto.Response getMine(Long customerId, Long id) {
        return inquiryRepository.findByIdAndCustomerId(id, customerId)
            .map(InquiryDto.Response::from)
            .orElseThrow(() -> new AppException(ErrorCode.INQUIRY_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public PageResponse<InquiryDto.AdminSummaryResponse> searchAdmin(InquiryDto.AdminSearchRequest request, Pageable pageable) {
        return PageResponse.from(
            inquiryRepository.searchAdmin(request, pageable).map(InquiryDto.AdminSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public InquiryDto.WaitingCountResponse countWaiting() {
        return new InquiryDto.WaitingCountResponse(inquiryRepository.countByAnsweredAtIsNull());
    }

    @Transactional(readOnly = true)
    public InquiryDto.AdminResponse getAdmin(Long id) {
        return inquiryRepository.findById(id)
            .map(InquiryDto.AdminResponse::from)
            .orElseThrow(() -> new AppException(ErrorCode.INQUIRY_NOT_FOUND));
    }

    /** 먼저 저장한 답변만 남는다. 늦은 직원에게는 이미 답변했다고 알린다 */
    public InquiryDto.AdminResponse answer(Long staffId, Long id, InquiryDto.AnswerRequest request) {
        long updated = inquiryRepository.answer(id, request.answer(), staffId, LocalDateTime.now());
        InquiryDto.AdminResponse inquiry = getAdmin(id);
        if (updated == 0) {
            throw new AppException(ErrorCode.INQUIRY_ALREADY_ANSWERED);
        }

        return inquiry;
    }

    /**
     * 탈퇴하는 고객의 문의를 모두 지운다. 분쟁 기록은 지우기 전에 따로 옮겨 보관하고, 보관 기간이 이미 지났으면 옮기지 않는다.
     * 옮기기가 실패하면 지우기 전에 멈추고, 문의가 계정을 가리키므로 계정을 지우기 전에 끝낸다
     */
    public void deleteForWithdrawal(Long customerId) {
        lockCustomer(customerId);
        AccountIdentity identity = accountIdentityRepository.findById(customerId)
            .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
        List<SupportInquiry> inquiries = inquiryRepository.findWithLockByCustomerIdOrderById(customerId);
        LocalDateTime now = LocalDateTime.now();
        List<SupportDisputeRecord> records = inquiries.stream()
            .filter(inquiry -> inquiry.isDispute(properties.disputeKeywords()))
            .map(inquiry -> SupportDisputeRecord.create(identity, inquiry, now))
            .filter(record -> !record.isExpired(now))
            .toList();
        disputeRecordRepository.saveAllAndFlush(records);
        inquiryRepository.deleteAll(inquiries);
        inquiryRepository.flush();
    }

    // 로그인이 남아 있어도 그 사이 탈퇴했으면 계정이 없다
    private Account lockCustomer(Long customerId) {
        return accountRepository.findWithLockById(customerId)
            .orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
    }
}
