package com.swkitchen.product.repository;

import com.swkitchen.product.domain.ProductOption;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ProductOptionRepository extends JpaRepository<ProductOption, Long> {

    // 잡아 둔 수량을 바꾸기 전에 잠근다. 여러 견적이 같은 옵션들을 잠가도 교착하지 않게 id 순서로 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<ProductOption> findWithLockByIdInOrderById(Collection<Long> ids);
}
