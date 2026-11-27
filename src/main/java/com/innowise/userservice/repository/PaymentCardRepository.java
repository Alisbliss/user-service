package com.innowise.userservice.repository;

import com.innowise.userservice.entity.PaymentCard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PaymentCardRepository extends JpaRepository<PaymentCard, Long>, JpaSpecificationExecutor<PaymentCard> {
    List<PaymentCard> findByUserId(long userId);
    long countByUserIdAndActiveTrue(long userId);
    boolean existsByNumber(String number);

    @Modifying
    @Query("UPDATE PaymentCard c SET c.active = :active, c.updatedAt = :updatedAt WHERE c.id = :id")
    int updateActive(@Param("id") Long id, @Param("active") boolean active, @Param("updatedAt") LocalDateTime updatedAt);
}