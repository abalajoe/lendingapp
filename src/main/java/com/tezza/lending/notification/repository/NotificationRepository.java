package com.tezza.lending.notification.repository;

import com.tezza.lending.notification.NotificationEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<NotificationEvent, UUID> {
    List<NotificationEvent> findByLoanId(UUID loanId);
    List<NotificationEvent> findByStatus(String status);
}