package com.cbsm.skuassigner;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RenameBatchRepository extends JpaRepository<RenameBatch, Long> {
    List<RenameBatch> findAllByOrderByIdDesc();
    List<RenameBatch> findByStatus(String status);
}
