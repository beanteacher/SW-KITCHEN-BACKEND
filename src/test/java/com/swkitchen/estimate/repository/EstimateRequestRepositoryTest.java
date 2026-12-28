package com.swkitchen.estimate.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.estimate.domain.BusinessType;
import com.swkitchen.estimate.domain.Estimate;
import com.swkitchen.estimate.domain.EstimateRequest;
import com.swkitchen.estimate.domain.EstimateRequestFile;
import com.swkitchen.estimate.domain.EstimateStatus;
import com.swkitchen.estimate.domain.GasType;
import com.swkitchen.estimate.domain.KitchenSpec;
import com.swkitchen.estimate.domain.PowerType;
import com.swkitchen.estimate.domain.RequestSheet;
import com.swkitchen.estimate.domain.StoreState;
import com.swkitchen.estimate.dto.EstimateDto;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import com.swkitchen.member.repository.AccountRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

@RepositoryTest
class EstimateRequestRepositoryTest {

    @Autowired
    EstimateRequestRepository requestRepository;

    @Autowired
    EstimateRequestFileRepository fileRepository;

    @Autowired
    EstimateRepository estimateRepository;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account customer;

    @BeforeEach
    void setUp() {
        customer = accountRepository.saveAndFlush(Account.create("kimjubang", "hash", "김주방", Role.CUSTOMER));
    }

    @Test
    @DisplayName("요청서를 저장하고 다시 읽는다. 첨부는 순서대로 읽힌다")
    void saveAndRead() {
        EstimateRequest request = requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "1", null)));
        fileRepository.saveAndFlush(EstimateRequestFile.create(request, "estimates/b.pdf", "평면도.pdf", 2_000, 2));
        fileRepository.saveAndFlush(EstimateRequestFile.create(request, "estimates/a.jpg", "주방 사진.jpg", 1_000, 1));
        em.clear();

        EstimateRequest saved = requestRepository.findById(request.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(EstimateStatus.REQUESTED);
        assertThat(saved.getStaff()).isNull();
        assertThat(saved.getSheet().getBusinessType()).isEqualTo(BusinessType.KOREAN);
        assertThat(saved.getSheet().getAddress().getZipCode()).isEqualTo("12773");
        assertThat(saved.getSheet().getKitchen().getKitchenArea()).isEqualByComparingTo("6.5");
        assertThat(saved.getSheet().getKitchen().getPowerType()).isNull();
        assertThat(saved.getFiles()).extracting(EstimateRequestFile::getOriginalName).containsExactly("주방 사진.jpg", "평면도.pdf");
    }

    @Test
    @DisplayName("담당자 없이 담당자 배정 상태가 되는 것은 DB 가 막는다")
    void assignedNeedsStaff() {
        EstimateRequest request = requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "1", null)));

        // 맡기 기능이 아직 없어 상태를 직접 바꾼다
        assertThatThrownBy(() -> jdbc.update("UPDATE estimate_request SET status = 'ASSIGNED' WHERE id = ?", request.getId()))
            .hasMessageContaining("ck_estimate_request_staff");
    }

    @Test
    @DisplayName("견적 요청 상태에서 취소하면 담당자 없이 취소가 된다")
    void canceledWithoutStaff() {
        EstimateRequest request = requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "1", null)));

        int updated = jdbc.update("UPDATE estimate_request SET status = 'CANCELED' WHERE id = ?", request.getId());

        assertThat(updated).isEqualTo(1);
    }

    @Test
    @DisplayName("층은 지하 1~9층, 지상 1~99층만 받는다")
    void floorRange() {
        assertThatThrownBy(() -> requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "B10", null))))
            .hasMessageContaining("ck_estimate_request_floor");
    }

    @Test
    @DisplayName("철거 여부는 리모델링일 때만 둔다")
    void demolitionOnlyForRemodel() {
        assertThatThrownBy(() -> requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "1", true))))
            .hasMessageContaining("ck_estimate_request_demolition");
    }

    @Test
    @DisplayName("고객 목록은 자기 견적만 최신 요청순으로 읽고, 견적서가 있으면 수정일을 붙인다")
    void findCustomerPage() {
        Account other = accountRepository.saveAndFlush(Account.create("leesikdang", "hash", "이식당", Role.CUSTOMER));
        Account staff = accountRepository.saveAndFlush(Account.create("staff01", "hash", "박담당", Role.STAFF));
        EstimateRequest first = requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "1", null)));
        EstimateRequest second = requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "2", null)));
        requestRepository.saveAndFlush(EstimateRequest.create(other, sheet(StoreState.NEW, "1", null)));
        Estimate estimate = estimateRepository.saveAndFlush(Estimate.create(
            first,
            first.getSheet().getKitchen(),
            first.getSheet().getAddress(),
            null,
            null,
            0,
            staff,
            LocalDateTime.of(2026, 11, 24, 18, 0)));
        // 다시 완료하는 기능이 아직 없어 수정일을 직접 넣는다
        jdbc.update("UPDATE estimate SET revised_at = '2026-11-25 11:00:00' WHERE id = ?", estimate.getId());
        em.clear();

        Page<EstimateDto.RequestWithRevisedAt> page = requestRepository.findCustomerPage(customer.getId(), PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(row -> row.request().getId()).containsExactly(second.getId(), first.getId());
        assertThat(page.getContent()).extracting(EstimateDto.RequestWithRevisedAt::revisedAt)
            .containsExactly(null, LocalDateTime.of(2026, 11, 25, 11, 0));
    }

    @Test
    @DisplayName("탈퇴한 고객의 견적은 고객 번호만 끊기고 요청서는 남는다")
    void detachCustomer() {
        EstimateRequest request = requestRepository.saveAndFlush(EstimateRequest.create(customer, sheet(StoreState.NEW, "1", null)));

        request.detachCustomer();
        requestRepository.saveAndFlush(request);
        em.clear();

        EstimateRequest saved = requestRepository.findById(request.getId()).orElseThrow();
        assertThat(saved.getCustomer()).isNull();
        assertThat(saved.getSheet().getAddress().getZipCode()).isEqualTo("12773");
    }

    static RequestSheet sheet(StoreState storeState, String floor, Boolean needsDemolition) {
        return RequestSheet.of(
            BusinessType.KOREAN,
            storeState,
            "한끼식당 광주점",
            LocalDate.of(2026, 12, 15),
            "한식 백반",
            Address.of("12773", "경기 광주시 오포읍 문형산길 00", "1층"),
            "경기",
            "광주시",
            floor,
            false,
            needsDemolition,
            KitchenSpec.of(new BigDecimal("25"), new BigDecimal("6.5"), GasType.LNG, null),
            "4구 레인지와 냉장고 2대가 필요합니다.",
            LocalDateTime.of(2026, 11, 20, 15, 0),
            "평일 오후");
    }
}
