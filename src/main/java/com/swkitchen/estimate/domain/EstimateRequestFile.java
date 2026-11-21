package com.swkitchen.estimate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 요청서 첨부 하나. 파일은 공개 주소가 없는 저장소에 두고 키만 적는다 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EstimateRequestFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "estimate_request_id", nullable = false, updatable = false)
    private EstimateRequest estimateRequest;

    @Column(nullable = false, length = 100)
    private String fileKey;

    @Column(nullable = false, length = 200)
    private String originalName;

    @Column(nullable = false)
    private int sizeBytes;

    @Column(nullable = false)
    private int sortOrder;

    public static EstimateRequestFile create(EstimateRequest request, String fileKey, String originalName, int sizeBytes, int sortOrder) {
        EstimateRequestFile file = new EstimateRequestFile();
        file.estimateRequest = request;
        file.fileKey = fileKey;
        file.originalName = originalName;
        file.sizeBytes = sizeBytes;
        file.sortOrder = sortOrder;
        request.addFile(file);
        return file;
    }

    public void changeSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }
}
