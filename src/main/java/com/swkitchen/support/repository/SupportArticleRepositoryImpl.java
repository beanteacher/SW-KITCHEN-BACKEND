package com.swkitchen.support.repository;

import static com.swkitchen.support.domain.QSupportArticle.supportArticle;

import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.swkitchen.common.repository.LikePattern;
import com.swkitchen.support.domain.ArticleKind;
import com.swkitchen.support.domain.SupportArticle;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@RequiredArgsConstructor
public class SupportArticleRepositoryImpl implements SupportArticleRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<SupportArticle> searchPublished(ArticleKind kind, String keyword, Pageable pageable) {
        BooleanExpression[] conditions = {
            supportArticle.kind.eq(kind),
            supportArticle.publishedAt.isNotNull(),
            titleOrBodyMatches(keyword)
        };

        List<SupportArticle> articles = queryFactory
            .selectFrom(supportArticle)
            .where(conditions)
            .orderBy(supportArticle.publishedAt.desc(), supportArticle.id.desc())
            .offset(pageable.getOffset())
            .limit(pageable.getPageSize())
            .fetch();
        Long total = queryFactory
            .select(supportArticle.count())
            .from(supportArticle)
            .where(conditions)
            .fetchOne();

        return new PageImpl<>(articles, pageable, total);
    }

    private static BooleanExpression titleOrBodyMatches(String keyword) {
        if (keyword == null) {
            return null;
        }
        String pattern = LikePattern.contains(keyword);
        return supportArticle.title.like(pattern, LikePattern.ESCAPE)
            .or(supportArticle.body.like(pattern, LikePattern.ESCAPE));
    }
}
