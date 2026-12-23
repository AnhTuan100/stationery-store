package com.stationery.store.inventory;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence gateway for stock import history records (FR-06).
 */
public interface StockImportRecordRepository extends JpaRepository<StockImportRecord, Long> {

    List<StockImportRecord> findAllByOrderByImportedAtDesc();

    List<StockImportRecord> findTop10ByOrderByImportedAtDescIdDesc();

    List<StockImportRecord> findByProductIdOrderByImportedAtDesc(String productId);
}
