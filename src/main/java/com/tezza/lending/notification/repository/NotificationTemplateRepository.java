package com.tezza.lending.notification.repository;

import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.notification.NotificationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplate, UUID> {
    Optional<NotificationTemplate> findByEventType(NotificationEventType eventType);
}
