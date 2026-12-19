package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateItem;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateItemRepository extends JpaRepository<EstimateItem, Long> {

    // 견적에 쓰인 옵션은 지울 수 없다 (견적서 품목이 옵션을 가리킨다)
    boolean existsByProductOptionIdIn(Collection<Long> productOptionIds);
}
