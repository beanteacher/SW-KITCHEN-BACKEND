package com.swkitchen.member.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swkitchen.RepositoryTest;
import com.swkitchen.estimate.domain.Address;
import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.DeliveryAddress;
import com.swkitchen.member.domain.Role;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@RepositoryTest
class DeliveryAddressRepositoryTest {

    @Autowired
    DeliveryAddressRepository addressRepository;

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    Account customer;
    Account other;

    @BeforeEach
    void setUp() {
        customer = accountRepository.saveAndFlush(Account.create("kimjubang", "hash", "김주방", Role.CUSTOMER));
        other = accountRepository.saveAndFlush(Account.create("leesikdang", "hash", "이식당", Role.CUSTOMER));
    }

    @Test
    @DisplayName("기본 배송지가 맨 앞, 나머지는 저장한 순서로 읽는다. 다른 고객의 배송지는 섞이지 않는다")
    void listOrder() {
        addressRepository.saveAndFlush(address(customer, "본사", false));
        addressRepository.saveAndFlush(address(customer, "광주점", true));
        addressRepository.saveAndFlush(address(customer, "분당점", false));
        addressRepository.saveAndFlush(address(other, "신림점", true));
        em.clear();

        assertThat(addressRepository.findByAccountIdOrderByDefaultAddressDescCreatedAtAscIdAsc(customer.getId()))
            .extracting(DeliveryAddress::getLabel)
            .containsExactly("광주점", "본사", "분당점");
        assertThat(addressRepository.countByAccountId(customer.getId())).isEqualTo(3);
        assertThat(addressRepository.findByAccountIdAndDefaultAddressTrue(customer.getId()).orElseThrow().getLabel()).isEqualTo("광주점");
    }

    @Test
    @DisplayName("받는 사람 휴대폰 번호는 DB 에 암호문으로 있고 읽으면 원래 번호다")
    void phoneEncrypted() {
        DeliveryAddress saved = addressRepository.saveAndFlush(address(customer, "본사", true));
        em.clear();

        String stored = jdbc.queryForObject("SELECT recipient_phone_enc FROM delivery_address WHERE id = ?", String.class, saved.getId());

        assertThat(stored).isNotEqualTo("01012345678");
        assertThat(addressRepository.findById(saved.getId()).orElseThrow().getRecipientPhone()).isEqualTo("01012345678");
    }

    @Test
    @DisplayName("한 고객에 기본 배송지는 하나뿐이다. 다른 고객은 각자 기본을 가진다")
    void oneDefaultPerCustomer() {
        addressRepository.saveAndFlush(address(customer, "본사", true));
        addressRepository.saveAndFlush(address(other, "신림점", true));

        assertThatThrownBy(() -> addressRepository.saveAndFlush(address(customer, "광주점", true)))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("기본을 바꿀 때 예전 기본을 먼저 풀고 저장하면 새 기본을 정할 수 있다")
    void changeDefault() {
        DeliveryAddress head = addressRepository.saveAndFlush(address(customer, "본사", true));
        DeliveryAddress branch = addressRepository.saveAndFlush(address(customer, "광주점", false));

        head.unsetDefault();
        addressRepository.saveAndFlush(head);
        branch.makeDefault();
        addressRepository.saveAndFlush(branch);
        em.clear();

        assertThat(addressRepository.findByAccountIdAndDefaultAddressTrue(customer.getId()).orElseThrow().getLabel()).isEqualTo("광주점");
    }

    @Test
    @DisplayName("다른 고객의 배송지 번호로는 찾지 못한다")
    void ownerOnly() {
        DeliveryAddress mine = addressRepository.saveAndFlush(address(customer, "본사", true));

        assertThat(addressRepository.findByIdAndAccountId(mine.getId(), customer.getId())).isPresent();
        assertThat(addressRepository.findByIdAndAccountId(mine.getId(), other.getId())).isEmpty();
    }

    @Test
    @DisplayName("탈퇴하면 그 고객의 배송지를 모두 지운다")
    void deleteByAccount() {
        addressRepository.saveAndFlush(address(customer, "본사", true));
        addressRepository.saveAndFlush(address(customer, "광주점", false));
        addressRepository.saveAndFlush(address(other, "신림점", true));

        addressRepository.deleteByAccountId(customer.getId());
        em.flush();

        assertThat(addressRepository.countByAccountId(customer.getId())).isZero();
        assertThat(addressRepository.countByAccountId(other.getId())).isEqualTo(1);
    }

    private static DeliveryAddress address(Account account, String label, boolean defaultAddress) {
        return DeliveryAddress.create(
            account,
            label,
            "홍길동",
            "01012345678",
            Address.of("12773", "경기 광주시 오포로 00", "1층"),
            defaultAddress);
    }
}
