package com.swkitchen.support.service;

import com.swkitchen.common.dto.PageResponse;
import com.swkitchen.common.exception.AppException;
import com.swkitchen.common.exception.ErrorCode;
import com.swkitchen.support.domain.ArticleKind;
import com.swkitchen.support.domain.SupportArticle;
import com.swkitchen.support.dto.ArticleDto;
import com.swkitchen.support.repository.SupportArticleRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공지와 FAQ. 고객에게는 공개한 글만 주고, 직원에게는 숨긴 글까지 준다. 지우지 않고 숨긴다 */
@Service
@Transactional
@RequiredArgsConstructor
public class ArticleService {

    private final SupportArticleRepository articleRepository;

    @Transactional(readOnly = true)
    public PageResponse<ArticleDto.NoticeSummaryResponse> getNoticePage(Pageable pageable) {
        return PageResponse.from(articleRepository
            .searchPublished(ArticleKind.NOTICE, null, pageable)
            .map(ArticleDto.NoticeSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public ArticleDto.NoticeResponse getNotice(Long id) {
        return articleRepository.findByIdAndKindAndPublishedAtIsNotNull(id, ArticleKind.NOTICE)
            .map(ArticleDto.NoticeResponse::from)
            .orElseThrow(() -> new AppException(ErrorCode.NOTICE_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public PageResponse<ArticleDto.FaqResponse> searchFaq(ArticleDto.FaqSearchRequest request, Pageable pageable) {
        return PageResponse.from(articleRepository
            .searchPublished(ArticleKind.FAQ, request.keyword(), pageable)
            .map(ArticleDto.FaqResponse::from));
    }

    @Transactional(readOnly = true)
    public PageResponse<ArticleDto.AdminNoticeSummaryResponse> getAdminNoticePage(Pageable pageable) {
        return PageResponse.from(articleRepository
            .findByKindOrderByCreatedAtDescIdDesc(ArticleKind.NOTICE, pageable)
            .map(ArticleDto.AdminNoticeSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public ArticleDto.AdminNoticeResponse getAdminNotice(Long id) {
        return ArticleDto.AdminNoticeResponse.from(findNotice(id));
    }

    public ArticleDto.AdminNoticeResponse createNotice(ArticleDto.NoticeCreateRequest request) {
        SupportArticle notice = articleRepository.save(SupportArticle.create(
            ArticleKind.NOTICE,
            request.title(),
            request.body(),
            request.published(),
            LocalDateTime.now()));

        return ArticleDto.AdminNoticeResponse.from(notice);
    }

    public ArticleDto.AdminNoticeResponse updateNotice(Long id, ArticleDto.NoticeUpdateRequest request) {
        SupportArticle notice = findNotice(id);
        notice.change(request.title(), request.body(), request.published(), LocalDateTime.now());
        // 응답의 수정 일시는 저장할 때 정해진다
        articleRepository.flush();

        return ArticleDto.AdminNoticeResponse.from(notice);
    }

    @Transactional(readOnly = true)
    public PageResponse<ArticleDto.AdminFaqSummaryResponse> getAdminFaqPage(Pageable pageable) {
        return PageResponse.from(articleRepository
            .findByKindOrderByCreatedAtDescIdDesc(ArticleKind.FAQ, pageable)
            .map(ArticleDto.AdminFaqSummaryResponse::from));
    }

    @Transactional(readOnly = true)
    public ArticleDto.AdminFaqResponse getAdminFaq(Long id) {
        return ArticleDto.AdminFaqResponse.from(findFaq(id));
    }

    public ArticleDto.AdminFaqResponse createFaq(ArticleDto.FaqCreateRequest request) {
        SupportArticle faq = articleRepository.save(SupportArticle.create(
            ArticleKind.FAQ,
            request.question(),
            request.answer(),
            request.published(),
            LocalDateTime.now()));

        return ArticleDto.AdminFaqResponse.from(faq);
    }

    public ArticleDto.AdminFaqResponse updateFaq(Long id, ArticleDto.FaqUpdateRequest request) {
        SupportArticle faq = findFaq(id);
        faq.change(request.question(), request.answer(), request.published(), LocalDateTime.now());
        articleRepository.flush();

        return ArticleDto.AdminFaqResponse.from(faq);
    }

    private SupportArticle findNotice(Long id) {
        return articleRepository.findByIdAndKind(id, ArticleKind.NOTICE)
            .orElseThrow(() -> new AppException(ErrorCode.NOTICE_NOT_FOUND));
    }

    private SupportArticle findFaq(Long id) {
        return articleRepository.findByIdAndKind(id, ArticleKind.FAQ)
            .orElseThrow(() -> new AppException(ErrorCode.FAQ_NOT_FOUND));
    }
}
