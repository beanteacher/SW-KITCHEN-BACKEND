package com.swkitchen.estimate.domain;

import com.swkitchen.member.domain.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 견적서. 견적 요청마다 하나이고 [견적 완료] 때 만든다. 중간 저장이 없어 담당자가 고치는 동안
 * 고객은 DB 에 있는 예전 견적서를 본다
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Estimate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "estimate_request_id", nullable = false, updatable = false)
    private EstimateRequest estimateRequest;

    // 현장에서 확인한 값. 작성 화면은 처음에 요청서 값으로 채워 보여준다
    @Embedded
    private KitchenSpec kitchen;

    @Embedded
    private Address address;

    private LocalDate deliveryDate;

    @Column(columnDefinition = "text")
    private String staffComment;

    // 목록에 보이는 합계. 완료할 때마다 품목으로 계산해 둔다
    @Column(nullable = false)
    private long totalAmount;

    // 처음 완료한 시각 = 견적일
    @Column(nullable = false, updatable = false)
    private LocalDateTime quotedAt;

    // 견적 수정일: 마지막으로 다시 완료한 시각. 담당자만 바뀌면 그대로다
    private LocalDateTime revisedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "revised_by_account_id", nullable = false)
    private Account revisedBy;

    // 읽기용. 저장·삭제는 EstimateItemRepository 로 하고, 품목이 만들어질 때 함께 맞춘다
    @OneToMany(mappedBy = "estimate")
    @OrderBy("lineNo")
    private List<EstimateItem> items = new ArrayList<>();

    public static Estimate create(
            EstimateRequest request,
            KitchenSpec kitchen,
            Address address,
            LocalDate deliveryDate,
            String staffComment,
            long totalAmount,
            Account completedBy,
            LocalDateTime completedAt) {
        Estimate estimate = new Estimate();
        estimate.estimateRequest = request;
        estimate.kitchen = kitchen;
        estimate.address = address;
        estimate.deliveryDate = deliveryDate;
        estimate.staffComment = staffComment;
        estimate.totalAmount = totalAmount;
        estimate.revisedBy = completedBy;
        estimate.quotedAt = completedAt;
        return estimate;
    }

    // 다시 완료하면 덮어쓴다. 견적일은 그대로 두고 수정일과 완료한 사람을 적는다
    public void revise(
            KitchenSpec kitchen,
            Address address,
            LocalDate deliveryDate,
            String staffComment,
            long totalAmount,
            Account revisedBy,
            LocalDateTime revisedAt) {
        this.kitchen = kitchen;
        this.address = address;
        this.deliveryDate = deliveryDate;
        this.staffComment = staffComment;
        this.totalAmount = totalAmount;
        this.revisedBy = revisedBy;
        this.revisedAt = revisedAt;
    }

    /** 화면이 연 시점과 비교하는 값. 다시 완료했으면 수정일, 아니면 견적일 */
    public LocalDateTime lastCompletedAt() {
        return revisedAt == null ? quotedAt : revisedAt;
    }

    public void removeItem(EstimateItem item) {
        items.remove(item);
    }

    public List<EstimateItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    // EstimateItem 의 팩토리만 부른다
    void addItem(EstimateItem item) {
        items.add(item);
    }
}
