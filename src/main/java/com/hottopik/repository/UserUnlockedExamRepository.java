package com.hottopik.repository;

import com.hottopik.entity.UserUnlockedExam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;

@Repository
public interface UserUnlockedExamRepository extends JpaRepository<UserUnlockedExam, Long> {
    boolean existsByUserIdAndExamId(Long userId, Long examId);

    List<UserUnlockedExam> findByUserIdOrderByUnlockedAtDesc(Long userId);

    @Query("SELECT u.examId FROM UserUnlockedExam u WHERE u.userId = :userId")
    Set<Long> findExamIdsByUserId(@Param("userId") Long userId);
}
