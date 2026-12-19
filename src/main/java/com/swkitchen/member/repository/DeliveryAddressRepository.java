package com.swkitchen.member.repository;

import com.swkitchen.member.domain.DeliveryAddress;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryAddressRepository extends JpaRepository<DeliveryAddress, Long> {

    // 기본 배송지가 맨 앞, 나머지는 저장한 순서
    List<DeliveryAddress> findByAccountIdOrderByDefaultAddressDescCreatedAtAscIdAsc(Long accountId);

    Optional<DeliveryAddress> findByAccountIdAndDefaultAddressTrue(Long accountId);

    Optional<DeliveryAddress> findByIdAndAccountId(Long id, Long accountId);

    long countByAccountId(Long accountId);

    void deleteByAccountId(Long accountId);
}
