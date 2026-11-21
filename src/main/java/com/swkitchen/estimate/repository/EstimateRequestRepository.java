package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateRequest;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateRequestRepository extends JpaRepository<EstimateRequest, Long> {
}
