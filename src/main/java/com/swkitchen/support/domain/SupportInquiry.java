package com.swkitchen.support.domain;

import com.swkitchen.member.domain.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 고객 문의 한 건과 직원 답변. 답변은 먼저 저장한 것만 남도록 Repository 의 조건 UPDATE 로만 넣는다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SupportInquiry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_account_id", nullable = false)
    private Account customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, columnDefinition = "varchar(16)")
    private InquiryKind kind;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String body;

    @Column(columnDefinition = "text")
    private String answer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_account_id")
    private Account staff;

    private LocalDateTime answeredAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public static SupportInquiry create(Account customer, InquiryKind kind, String title, String body) {
        SupportInquiry inquiry = new SupportInquiry();
        inquiry.customer = customer;
        inquiry.kind = kind;
        inquiry.title = title;
        inquiry.body = body;
        return inquiry;
    }

    public InquiryStatus status() {
        return answeredAt == null ? InquiryStatus.WAITING : InquiryStatus.ANSWERED;
    }

    /** A/S 문의이거나 제목·내용·답변에 분쟁 낱말이 하나라도 있으면 분쟁 기록이다 */
    public boolean isDispute(Collection<String> keywords) {
        if (kind == InquiryKind.AS) {
            return true;
        }
        return Stream.of(title, body, answer == null ? "" : answer)
            .anyMatch(text -> keywords.stream().anyMatch(text::contains));
    }
}
