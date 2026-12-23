package com.swkitchen.support.dto;

import com.swkitchen.support.domain.SupportArticle;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 공지와 FAQ. 저장하는 곳은 같고, FAQ 는 제목·본문을 질문·답변이라는 이름으로 주고받는다 */
public class ArticleDto {

    // ── API 요청·응답 (Request / Response) ──

    public record NoticeCreateRequest(
            @NotBlank(message = "제목을 입력해 주세요.") @Size(max = 200, message = "제목은 200자 이하입니다.") String title,
            @NotBlank(message = "본문을 입력해 주세요.") @Size(max = 10_000, message = "본문은 10,000자 이하입니다.") String body,
            @NotNull(message = "공개 여부를 선택해 주세요.") Boolean published) {

        public NoticeCreateRequest {
            title = strip(title);
            body = blankToNull(body);
        }
    }

    public record NoticeUpdateRequest(
            @NotBlank(message = "제목을 입력해 주세요.") @Size(max = 200, message = "제목은 200자 이하입니다.") String title,
            @NotBlank(message = "본문을 입력해 주세요.") @Size(max = 10_000, message = "본문은 10,000자 이하입니다.") String body,
            @NotNull(message = "공개 여부를 선택해 주세요.") Boolean published) {

        public NoticeUpdateRequest {
            title = strip(title);
            body = blankToNull(body);
        }
    }

    public record FaqCreateRequest(
            @NotBlank(message = "질문을 입력해 주세요.") @Size(max = 200, message = "질문은 200자 이하입니다.") String question,
            @NotBlank(message = "답변을 입력해 주세요.") @Size(max = 10_000, message = "답변은 10,000자 이하입니다.") String answer,
            @NotNull(message = "공개 여부를 선택해 주세요.") Boolean published) {

        public FaqCreateRequest {
            question = strip(question);
            answer = blankToNull(answer);
        }
    }

    public record FaqUpdateRequest(
            @NotBlank(message = "질문을 입력해 주세요.") @Size(max = 200, message = "질문은 200자 이하입니다.") String question,
            @NotBlank(message = "답변을 입력해 주세요.") @Size(max = 10_000, message = "답변은 10,000자 이하입니다.") String answer,
            @NotNull(message = "공개 여부를 선택해 주세요.") Boolean published) {

        public FaqUpdateRequest {
            question = strip(question);
            answer = blankToNull(answer);
        }
    }

    public record FaqSearchRequest(@Size(max = 50, message = "검색어는 50자 이하입니다.") String keyword) {

        public FaqSearchRequest {
            keyword = keyword == null || keyword.isBlank() ? null : keyword.strip();
        }
    }

    public record NoticeSummaryResponse(Long id, String title, LocalDateTime publishedAt) {

        public static NoticeSummaryResponse from(SupportArticle article) {
            return new NoticeSummaryResponse(article.getId(), article.getTitle(), article.getPublishedAt());
        }
    }

    public record NoticeResponse(Long id, String title, String body, LocalDateTime publishedAt) {

        public static NoticeResponse from(SupportArticle article) {
            return new NoticeResponse(article.getId(), article.getTitle(), article.getBody(), article.getPublishedAt());
        }
    }

    // 같은 화면에서 답을 펼치므로 목록에 답변까지 준다
    public record FaqResponse(Long id, String question, String answer) {

        public static FaqResponse from(SupportArticle article) {
            return new FaqResponse(article.getId(), article.getTitle(), article.getBody());
        }
    }

    public record AdminNoticeSummaryResponse(
            Long id,
            String title,
            boolean published,
            LocalDateTime publishedAt,
            LocalDateTime createdAt) {

        public static AdminNoticeSummaryResponse from(SupportArticle article) {
            return new AdminNoticeSummaryResponse(
                article.getId(),
                article.getTitle(),
                article.isPublished(),
                article.getPublishedAt(),
                article.getCreatedAt());
        }
    }

    public record AdminNoticeResponse(
            Long id,
            String title,
            String body,
            boolean published,
            LocalDateTime publishedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {

        public static AdminNoticeResponse from(SupportArticle article) {
            return new AdminNoticeResponse(
                article.getId(),
                article.getTitle(),
                article.getBody(),
                article.isPublished(),
                article.getPublishedAt(),
                article.getCreatedAt(),
                article.getUpdatedAt());
        }
    }

    public record AdminFaqSummaryResponse(
            Long id,
            String question,
            boolean published,
            LocalDateTime publishedAt,
            LocalDateTime createdAt) {

        public static AdminFaqSummaryResponse from(SupportArticle article) {
            return new AdminFaqSummaryResponse(
                article.getId(),
                article.getTitle(),
                article.isPublished(),
                article.getPublishedAt(),
                article.getCreatedAt());
        }
    }

    public record AdminFaqResponse(
            Long id,
            String question,
            String answer,
            boolean published,
            LocalDateTime publishedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {

        public static AdminFaqResponse from(SupportArticle article) {
            return new AdminFaqResponse(
                article.getId(),
                article.getTitle(),
                article.getBody(),
                article.isPublished(),
                article.getPublishedAt(),
                article.getCreatedAt(),
                article.getUpdatedAt());
        }
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    // 본문은 받은 글자를 그대로 저장한다. 공백·줄바꿈뿐이면 빈칸으로 본다
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
