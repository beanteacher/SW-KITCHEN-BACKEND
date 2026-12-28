package com.swkitchen.support.repository;

import com.swkitchen.support.domain.ArticleKind;
import com.swkitchen.support.domain.SupportArticle;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupportArticleRepository extends JpaRepository<SupportArticle, Long>, SupportArticleRepositoryCustom {

    Page<SupportArticle> findByKindOrderByCreatedAtDescIdDesc(ArticleKind kind, Pageable pageable);

    Optional<SupportArticle> findByIdAndKind(Long id, ArticleKind kind);

    Optional<SupportArticle> findByIdAndKindAndPublishedAtIsNotNull(Long id, ArticleKind kind);
}
