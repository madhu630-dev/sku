package com.cbsm.skuassigner;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RenameHistoryItemRepository extends JpaRepository<RenameHistoryItem, Long> {
    List<RenameHistoryItem> findByBatchIdOrderByIdAsc(Long batchId);
}
