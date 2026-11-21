package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.Estimate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateRepository extends JpaRepository<Estimate, Long> {
}
