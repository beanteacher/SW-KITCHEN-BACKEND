package com.swkitchen.member.repository;

import com.swkitchen.member.domain.Account;
import com.swkitchen.member.domain.Role;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface AccountRepository extends JpaRepository<Account, Long>, AccountRepositoryCustom {

    Optional<Account> findByUserId(String userId);

    // 문의 등록과 탈퇴가 같은 계정 행을 먼저 잠가 서로 기다린다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findWithLockById(Long id);

    boolean existsByUserId(String userId);

    List<Account> findByRoleInOrderByIdAsc(Collection<Role> roles);
}
