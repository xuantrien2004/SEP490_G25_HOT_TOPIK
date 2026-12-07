package com.hottopik.repository.subscription;

import com.hottopik.entity.subscription.VipCompensation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VipCompensationRepository extends JpaRepository<VipCompensation, Long> {

    List<VipCompensation> findTop200ByOrderByCreatedAtDescIdDesc();
}
