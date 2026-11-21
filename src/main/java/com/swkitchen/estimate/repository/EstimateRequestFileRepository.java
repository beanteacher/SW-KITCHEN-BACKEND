package com.swkitchen.estimate.repository;

import com.swkitchen.estimate.domain.EstimateRequestFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EstimateRequestFileRepository extends JpaRepository<EstimateRequestFile, Long> {
}
