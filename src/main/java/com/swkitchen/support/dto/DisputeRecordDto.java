package com.swkitchen.support.dto;

import com.swkitchen.member.domain.Account;
import com.swkitchen.support.domain.InquiryKind;
import com.swkitchen.support.domain.SupportDisputeRecord;
import java.time.LocalDateTime;

public class DisputeRecordDto {

    // ── API 요청·응답 (Request / Response) ──

    public record SummaryResponse(
            Long id,
            InquiryKind kind,
            String title,
            String customerName,
            LocalDateTime inquiredAt,
            LocalDateTime answeredAt,
            LocalDateTime expiresAt) {

        public static SummaryResponse from(SupportDisputeRecord record) {
            return new SummaryResponse(
                record.getId(),
                record.getKind(),
                record.getTitle(),
                record.getCustomerName(),
                record.getInquiredAt(),
                record.getAnsweredAt(),
                record.getExpiresAt());
        }
    }

    public record Response(
            Long id,
            InquiryKind kind,
            String title,
            String customerName,
            String phone,
            String body,
            String answer,
            String answeredByName,
            LocalDateTime inquiredAt,
            LocalDateTime answeredAt,
            LocalDateTime withdrawnAt,
            LocalDateTime expiresAt) {

        public static Response from(SupportDisputeRecord record) {
            Account staff = record.getStaff();

            return new Response(
                record.getId(),
                record.getKind(),
                record.getTitle(),
                record.getCustomerName(),
                record.getPhone(),
                record.getBody(),
                record.getAnswer(),
                staff == null ? null : staff.getName(),
                record.getInquiredAt(),
                record.getAnsweredAt(),
                record.getCreatedAt(),
                record.getExpiresAt());
        }
    }
}
