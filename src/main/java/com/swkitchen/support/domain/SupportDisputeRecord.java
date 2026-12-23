package com.swkitchen.support.domain;

import com.swkitchen.common.security.EncryptedStringConverter;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.AccountIdentity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 탈퇴한 고객의 분쟁 기록. 계정이 지워진 뒤에도 남아야 해서 고객 이름·휴대폰 번호를 복사해 둔다. 고치지 않는다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SupportDisputeRecord {

    private static final int KEEP_YEARS = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String customerName;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "phone_enc", nullable = false, length = 100)
    private String phone;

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

    @Column(nullable = false)
    private LocalDateTime inquiredAt;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    // 옮긴 시각이자 탈퇴한 시각
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static SupportDisputeRecord create(AccountIdentity identity, SupportInquiry inquiry, LocalDateTime withdrawnAt) {
        LocalDateTime keepFrom = inquiry.getAnsweredAt() == null ? inquiry.getCreatedAt() : inquiry.getAnsweredAt();
        SupportDisputeRecord record = new SupportDisputeRecord();
        record.customerName = identity.getAccount().getName();
        record.phone = identity.getPhone();
        record.kind = inquiry.getKind();
        record.title = inquiry.getTitle();
        record.body = inquiry.getBody();
        record.answer = inquiry.getAnswer();
        record.staff = inquiry.getStaff();
        record.answeredAt = inquiry.getAnsweredAt();
        record.inquiredAt = inquiry.getCreatedAt();
        record.expiresAt = keepFrom.plusYears(KEEP_YEARS);
        record.createdAt = withdrawnAt;
        return record;
    }

    public boolean isExpired(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }
}
