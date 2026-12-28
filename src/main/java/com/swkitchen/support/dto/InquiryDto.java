package com.swkitchen.support.dto;

import com.swkitchen.member.domain.Account;
import com.swkitchen.support.domain.InquiryBoard;
import com.swkitchen.support.domain.InquiryKind;
import com.swkitchen.support.domain.InquiryStatus;
import com.swkitchen.support.domain.SupportInquiry;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public class InquiryDto {

    // ── API 요청·응답 (Request / Response) ──

    // 내용은 받은 글자를 그대로 저장한다. 공백·줄바꿈뿐이면 빈칸으로 본다
    public record CreateRequest(
            @NotNull(message = "문의 종류를 선택해 주세요.") InquiryKind kind,
            @NotBlank(message = "제목을 입력해 주세요.") @Size(max = 200, message = "제목은 200자 이하입니다.") String title,
            @NotBlank(message = "내용을 입력해 주세요.") @Size(max = 10_000, message = "내용은 10,000자 이하입니다.") String body) {

        public CreateRequest {
            title = title == null ? null : title.strip();
            body = body == null || body.isBlank() ? null : body;
        }
    }

    public record SearchRequest(@NotNull(message = "문의 게시판을 선택해 주세요.") InquiryBoard board) {
    }

    public record AdminSearchRequest(InquiryKind kind, InquiryStatus status) {
    }

    public record AnswerRequest(
            @NotBlank(message = "답변을 입력해 주세요.") @Size(max = 10_000, message = "답변은 10,000자 이하입니다.") String answer) {

        public AnswerRequest {
            answer = answer == null || answer.isBlank() ? null : answer;
        }
    }

    public record SummaryResponse(Long id, InquiryKind kind, String title, InquiryStatus status, LocalDateTime createdAt) {

        public static SummaryResponse from(SupportInquiry inquiry) {
            return new SummaryResponse(
                inquiry.getId(),
                inquiry.getKind(),
                inquiry.getTitle(),
                inquiry.status(),
                inquiry.getCreatedAt());
        }
    }

    // 답한 직원 이름은 고객에게 주지 않는다
    public record Response(
            Long id,
            InquiryKind kind,
            String title,
            String body,
            InquiryStatus status,
            String answer,
            LocalDateTime answeredAt,
            LocalDateTime createdAt) {

        public static Response from(SupportInquiry inquiry) {
            return new Response(
                inquiry.getId(),
                inquiry.getKind(),
                inquiry.getTitle(),
                inquiry.getBody(),
                inquiry.status(),
                inquiry.getAnswer(),
                inquiry.getAnsweredAt(),
                inquiry.getCreatedAt());
        }
    }

    public record AdminSummaryResponse(
            Long id,
            InquiryKind kind,
            String title,
            String customerName,
            InquiryStatus status,
            LocalDateTime createdAt) {

        public static AdminSummaryResponse from(SupportInquiry inquiry) {
            return new AdminSummaryResponse(
                inquiry.getId(),
                inquiry.getKind(),
                inquiry.getTitle(),
                inquiry.getCustomer().getName(),
                inquiry.status(),
                inquiry.getCreatedAt());
        }
    }

    // 휴대폰 번호·생년월일·성별은 직원에게 주지 않는다
    public record AdminResponse(
            Long id,
            InquiryKind kind,
            String title,
            String body,
            String customerName,
            InquiryStatus status,
            String answer,
            String answeredByName,
            LocalDateTime answeredAt,
            LocalDateTime createdAt) {

        public static AdminResponse from(SupportInquiry inquiry) {
            Account staff = inquiry.getStaff();

            return new AdminResponse(
                inquiry.getId(),
                inquiry.getKind(),
                inquiry.getTitle(),
                inquiry.getBody(),
                inquiry.getCustomer().getName(),
                inquiry.status(),
                inquiry.getAnswer(),
                staff == null ? null : staff.getName(),
                inquiry.getAnsweredAt(),
                inquiry.getCreatedAt());
        }
    }

    public record WaitingCountResponse(long count) {
    }
}
