package com.haichann.url_shortener.notification.repository;

import com.haichann.url_shortener.common.base.BaseRepository;
import com.haichann.url_shortener.notification.entity.NotificationTemplate;
import java.util.Optional;

public interface NotificationTemplateRepo extends BaseRepository<NotificationTemplate, Long> {
    Optional<NotificationTemplate> findByTemplateKeyAndChannelAndIsActiveTrueAndIsDeletedFalse(String key, String channel);
}
