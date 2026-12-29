package com.cateringbox.repository;

import com.cateringbox.model.QuantityIncreaseHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuantityIncreaseHistoryRepository extends JpaRepository<QuantityIncreaseHistory, Long> {
  List<QuantityIncreaseHistory> findByOrderIdOrderByIdAsc(Long orderId);
}
