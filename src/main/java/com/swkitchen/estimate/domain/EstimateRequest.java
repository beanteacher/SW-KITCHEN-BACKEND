package com.swkitchen.estimate.domain;

import com.swkitchen.member.domain.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 견적 요청 한 건: 고객이 쓴 요청서와 진행 상태(상태·담당자). 견적서는 견적 완료 뒤 Estimate 한 행으로 따로 둔다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EstimateRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 주문 완료된 견적의 고객이 탈퇴하면 비운다 (주문 기록으로 남긴다)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_account_id")
    private Account customer;

    // 견적 요청 상태에서는 비어 있다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_account_id")
    private Account staff;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EstimateStatus status;

    @Embedded
    private RequestSheet sheet;

    // 읽기용. 저장·삭제는 EstimateRequestFileRepository 로 하고, 첨부가 만들어질 때 함께 맞춘다
    @OneToMany(mappedBy = "estimateRequest")
    @OrderBy("sortOrder")
    private List<EstimateRequestFile> files = new ArrayList<>();

    private LocalDateTime assignedAt;

    private LocalDateTime canceledAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // 담당자 변경·상태 변경을 포함한 모든 변경. 견적서를 다시 완료한 견적 수정일은 Estimate.revisedAt 이다
    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    // 요청서 수정 화면을 연 사이 다른 곳에서 먼저 고쳤으면 저장을 거부한다
    @Version
    @Column(nullable = false)
    private int version;

    public static EstimateRequest create(Account customer, RequestSheet sheet) {
        EstimateRequest request = new EstimateRequest();
        request.customer = customer;
        request.sheet = sheet;
        request.status = EstimateStatus.REQUESTED;
        return request;
    }

    // 담당자만 바꾼다. 견적서의 수정일·완료한 사람은 그대로다
    public void changeStaff(Account staff) {
        this.staff = staff;
    }

    public void quote() {
        this.status = EstimateStatus.QUOTED;
    }

    // 맡은 뒤에 취소해도 누가 맡았는지 남긴다
    /** 고객이 견적 주문을 결제했다 */
    public void markOrdered() {
        this.status = EstimateStatus.ORDERED;
    }

    /** 주문 완료된 견적의 고객이 탈퇴하면 고객 번호만 끊고 견적은 주문 기록으로 남긴다 */
    public void detachCustomer() {
        this.customer = null;
    }

    /** 고객은 견적서를 받기 전(견적 요청·담당자 배정)까지만 취소한다. 그 뒤에는 담당자에게 문의한다 */
    public boolean isCancelableByCustomer() {
        return status == EstimateStatus.REQUESTED || status == EstimateStatus.ASSIGNED;
    }

    public void cancel(LocalDateTime canceledAt) {
        this.status = EstimateStatus.CANCELED;
        this.canceledAt = canceledAt;
    }

    public void changeSheet(RequestSheet sheet) {
        this.sheet = sheet;
    }

    public List<EstimateRequestFile> getFiles() {
        return Collections.unmodifiableList(files);
    }

    // EstimateRequestFile.create 만 부른다
    void addFile(EstimateRequestFile file) {
        files.add(file);
    }

    public void removeFile(EstimateRequestFile file) {
        files.remove(file);
    }
}
