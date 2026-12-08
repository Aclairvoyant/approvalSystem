package com.approval.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.approval.system.common.enums.NotifyTypeEnum;
import com.approval.system.common.enums.SendStatusEnum;
import com.approval.system.common.utils.SmsUtils;
import com.approval.system.entity.Notification;
import com.approval.system.mapper.NotificationMapper;
import com.approval.system.service.IEmailService;
import com.approval.system.service.INotificationService;
import com.approval.system.service.IVoiceNotificationService;
import com.approval.system.service.notification.ApplicationDelivery;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
public class NotificationServiceImpl extends ServiceImpl<NotificationMapper, Notification> implements INotificationService {
    static final int MAX_ATTEMPTS = 4;
    private static final int LEASE_MINUTES = 10;

    @Autowired private SmsUtils smsUtils;
    @Autowired private IEmailService emailService;
    @Autowired private IVoiceNotificationService voiceService;

    @Override
    @Async
    public void sendSmsNotification(Long applicationId, Long userId, String phone, String title, String content) {
        start(record(applicationId, userId, NotifyTypeEnum.SMS.getCode(), title, content, phone, null));
    }

    @Override
    @Async
    public void sendEmailNotification(Long applicationId, Long userId, String email, String title, String content) {
        start(record(applicationId, userId, NotifyTypeEnum.EMAIL.getCode(), title, content, null, email));
    }

    @Override
    public boolean deliverApplicationNotification(Notification notification, ApplicationDelivery template) {
        notification.setDeliveryPayload(JSON.toJSONString(template));
        return start(notification);
    }

    private boolean start(Notification n) {
        // Reserve the initial attempt when inserting, before the scheduler can see the row.
        n.setAttemptCount(1);
        n.setSendStatus(SendStatusEnum.PENDING.getCode());
        n.setNotifyTitle(limitTitle(n.getNotifyTitle()));
        baseMapper.insertClaimed(n, LEASE_MINUTES);
        return finishDelivery(n, 1);
    }

    @Override
    public void processPendingNotifications() {
        baseMapper.expireFinalAttempt(MAX_ATTEMPTS);
        for (Notification n : baseMapper.findDue(MAX_ATTEMPTS)) {
            int previous = n.getAttemptCount();
            if (baseMapper.claim(n.getId(), previous, LEASE_MINUTES) == 1) {
                finishDelivery(n, previous + 1);
            }
        }
    }

    private boolean finishDelivery(Notification n, int attempt) {
        boolean success = false;
        try {
            success = deliver(n);
        } catch (RuntimeException e) {
            log.warn("通知发送异常，notificationId: {}, attempt: {}", n.getId(), attempt, e);
        }
        boolean retry = !success && attempt < MAX_ATTEMPTS;
        SendStatusEnum status = success ? SendStatusEnum.SENT : retry ? SendStatusEnum.PENDING : SendStatusEnum.FAILED;
        baseMapper.finish(n.getId(), attempt, status.getCode(), success ? null : "通知发送失败",
                retry ? 1 << (attempt - 1) : null);
        return success;
    }

    private boolean deliver(Notification n) {
        NotifyTypeEnum channel = NotifyTypeEnum.getByCode(n.getNotifyType());
        if (n.getDeliveryPayload() == null) {
            if (channel == NotifyTypeEnum.EMAIL) return emailService.sendEmail(n.getEmail(), n.getNotifyTitle(), n.getNotifyContent());
            if (channel == NotifyTypeEnum.SMS) return smsUtils.sendSms(n.getPhone(), n.getNotifyTitle(), n.getNotifyContent());
            return false;
        }
        ApplicationDelivery t = JSON.parseObject(n.getDeliveryPayload(), ApplicationDelivery.class);
        if (channel == NotifyTypeEnum.VOICE && t.kind() == ApplicationDelivery.Kind.SUBMITTED) {
            return voiceService.notifyApproverNewApplication(n.getPhone(), t.applicant(), t.title());
        }
        if (channel != NotifyTypeEnum.EMAIL) return false;
        return switch (t.kind()) {
            case SUBMITTED -> emailService.sendApplicationNotification(n.getEmail(), t.applicant(), t.title(), n.getApplicationId());
            case APPROVED -> emailService.sendApprovalNotification(n.getEmail(), t.applicant(), t.approver(), t.title(), t.detail(), n.getApplicationId());
            case REJECTED -> emailService.sendRejectionNotification(n.getEmail(), t.applicant(), t.approver(), t.title(), t.detail(), n.getApplicationId());
        };
    }

    private static Notification record(Long applicationId, Long userId, Integer type,
                                       String title, String content, String phone, String email) {
        return Notification.builder().applicationId(applicationId).notifyUserId(userId).notifyType(type)
                .notifyTitle(limitTitle(title)).notifyContent(content).phone(phone).email(email)
                .attemptCount(0).sendStatus(SendStatusEnum.PENDING.getCode()).createdAt(LocalDateTime.now()).build();
    }

    static String limitTitle(String title) {
        return title == null || title.codePointCount(0, title.length()) <= 255 ? title
                : title.substring(0, title.offsetByCodePoints(0, 255));
    }

    @Override
    public Notification createNotification(Long applicationId, Long userId, Integer type, String title,
                                           String content, String phone, String email) {
        Notification n = record(applicationId, userId, type, title, content, phone, email);
        save(n);
        return n;
    }

    @Override
    public Notification createSentNotification(Long applicationId, Long userId, Integer type, String title,
                                               String content, String phone, String email, boolean success) {
        Notification n = record(applicationId, userId, type, title, content, phone, email);
        n.setAttemptCount(1);
        n.setSendStatus(success ? SendStatusEnum.SENT.getCode() : SendStatusEnum.FAILED.getCode());
        n.setSentAt(success ? LocalDateTime.now() : null);
        n.setSendError(success ? null : "发送失败");
        save(n);
        return n;
    }
}
