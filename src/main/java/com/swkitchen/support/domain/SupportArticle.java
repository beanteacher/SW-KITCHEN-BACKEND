package com.swkitchen.support.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 공지 한 건 또는 FAQ 한 건. FAQ 는 title 에 질문, body 에 답변을 둔다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SupportArticle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, columnDefinition = "varchar(16)")
    private ArticleKind kind;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String body;

    // 게시일. 비어 있으면 숨긴 글이다
    private LocalDateTime publishedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public static SupportArticle create(ArticleKind kind, String title, String body, boolean published, LocalDateTime now) {
        SupportArticle article = new SupportArticle();
        article.kind = kind;
        article.change(title, body, published, now);
        return article;
    }

    /** 숨긴 글을 공개하면 게시일을 새로 넣고, 공개 중에 내용만 고치면 게시일을 그대로 둔다 */
    public void change(String title, String body, boolean published, LocalDateTime now) {
        this.title = title;
        this.body = body;
        if (!published) {
            this.publishedAt = null;
        } else if (publishedAt == null) {
            this.publishedAt = now;
        }
    }

    public boolean isPublished() {
        return publishedAt != null;
    }
}
