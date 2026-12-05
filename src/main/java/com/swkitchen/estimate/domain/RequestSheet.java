package com.swkitchen.estimate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 고객이 쓴 요청서. 담당자가 맡은 뒤에는 바꾸지 않는다 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RequestSheet {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BusinessType businessType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StoreState storeState;

    @Column(length = 100)
    private String storeName;

    private LocalDate openDate;

    @Column(length = 200)
    private String mainMenu;

    @Embedded
    private Address address;

    // 목록의 지역. 주소를 잘라 쓰지 않고 주소 검색이 주는 시·도, 시·군·구를 따로 둔다
    @Column(nullable = false, length = 20)
    private String regionSido;

    // 세종특별자치시처럼 시·군·구가 없는 곳은 비어 있다
    @Column(length = 20)
    private String regionSigungu;

    // 엘리베이터 버튼 글자 그대로: B1, 1, 2 …
    @Column(nullable = false, length = 3)
    private String floor;

    @Column(nullable = false)
    private boolean hasElevator;

    // 리모델링일 때만 받는다
    private Boolean needsDemolition;

    @Embedded
    private KitchenSpec kitchen;

    @Column(nullable = false, columnDefinition = "text")
    private String requirement;

    // 주문제작품 환불 불가 동의. 요청 때 필수
    @Column(nullable = false)
    private LocalDateTime customAgreedAt;

    @Column(length = 100)
    private String contactTime;

    public static RequestSheet of(
            BusinessType businessType,
            StoreState storeState,
            String storeName,
            LocalDate openDate,
            String mainMenu,
            Address address,
            String regionSido,
            String regionSigungu,
            String floor,
            boolean hasElevator,
            Boolean needsDemolition,
            KitchenSpec kitchen,
            String requirement,
            LocalDateTime customAgreedAt,
            String contactTime) {
        RequestSheet value = new RequestSheet();
        value.businessType = businessType;
        value.storeState = storeState;
        value.storeName = storeName;
        value.openDate = openDate;
        value.mainMenu = mainMenu;
        value.address = address;
        value.regionSido = regionSido;
        value.regionSigungu = regionSigungu;
        value.floor = floor;
        value.hasElevator = hasElevator;
        value.needsDemolition = needsDemolition;
        value.kitchen = kitchen;
        value.requirement = requirement;
        value.customAgreedAt = customAgreedAt;
        value.contactTime = contactTime;
        return value;
    }
}
