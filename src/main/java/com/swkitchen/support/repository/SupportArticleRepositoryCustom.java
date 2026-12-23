package com.swkitchen.support.repository;

import com.swkitchen.support.domain.ArticleKind;
import com.swkitchen.support.domain.SupportArticle;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SupportArticleRepositoryCustom {

    /** 공개한 글만 최신 게시일순. keyword 가 있으면 제목(질문)이나 본문(답변)에 들어 있는 글만 */
    Page<SupportArticle> searchPublished(ArticleKind kind, String keyword, Pageable pageable);
}
