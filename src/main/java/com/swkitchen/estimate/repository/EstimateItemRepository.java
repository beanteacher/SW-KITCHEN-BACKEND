package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateItemRepository extends JpaRepository<EstimateItem, Long> {
}
