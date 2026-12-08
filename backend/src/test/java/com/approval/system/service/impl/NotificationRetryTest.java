package com.approval.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.approval.system.common.utils.SmsUtils;
import com.approval.system.entity.Notification;
import com.approval.system.mapper.NotificationMapper;
import com.approval.system.service.IEmailService;
import com.approval.system.service.IVoiceNotificationService;
import com.approval.system.service.notification.ApplicationDelivery;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class NotificationRetryTest {
    private final NotificationMapper mapper = mock(NotificationMapper.class);
    private final IEmailService mail = mock(IEmailService.class);
    private final IVoiceNotificationService voice = mock(IVoiceNotificationService.class);
    private final SmsUtils sms = mock(SmsUtils.class);
    private final NotificationServiceImpl service = new NotificationServiceImpl();

    NotificationRetryTest() {
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "emailService", mail);
        ReflectionTestUtils.setField(service, "voiceService", voice);
        ReflectionTestUtils.setField(service, "smsUtils", sms);
    }

    @Test void legalMaximumTitleIsStoredBeforeSendAndFailureRetriesSameDecision() {
        String title = "📬".repeat(255);
        Notification n = Notification.builder().id(8L).applicationId(9L).notifyType(2).email("a@example.org")
                .notifyTitle("申请已批准 - " + title).build();
        ApplicationDelivery t = new ApplicationDelivery(ApplicationDelivery.Kind.APPROVED, "A", "B", title, "detail");
        when(mail.sendApprovalNotification(n.getEmail(), "A", "B", title, "detail", 9L)).thenReturn(false, true);
        assertThat(service.deliverApplicationNotification(n, t)).isFalse();
        assertThat(n.getNotifyTitle().codePointCount(0, n.getNotifyTitle().length())).isEqualTo(255);
        var order = inOrder(mapper, mail);
        order.verify(mapper).insertClaimed(n, 10);
        order.verify(mail).sendApprovalNotification(n.getEmail(), "A", "B", title, "detail", 9L);
        order.verify(mapper).finish(eq(8L), eq(1), eq(1), anyString(), eq(1));
        when(mapper.findDue(4)).thenReturn(List.of(n));
        when(mapper.claim(eq(8L), eq(1), eq(10))).thenReturn(1);
        service.processPendingNotifications();
        verify(mail, times(2)).sendApprovalNotification(n.getEmail(), "A", "B", title, "detail", 9L);
        verify(mapper).finish(eq(8L), eq(2), eq(2), isNull(), isNull());
    }

    @Test void losingClaimDoesNotSendAndFinalVoiceFailureDoesNotScheduleOrChangeChannels() {
        Notification n = Notification.builder().id(8L).notifyType(4).phone("123").attemptCount(3)
                .deliveryPayload(JSON.toJSONString(new ApplicationDelivery(ApplicationDelivery.Kind.SUBMITTED,
                        "A", null, "T", null))).build();
        when(mapper.findDue(4)).thenReturn(List.of(n));
        when(mapper.claim(eq(8L), eq(3), eq(10))).thenReturn(0, 1);
        service.processPendingNotifications();
        verifyNoInteractions(voice);
        service.processPendingNotifications();
        verify(voice).notifyApproverNewApplication("123", "A", "T");
        verify(mapper).finish(eq(8L), eq(4), eq(3), anyString(), isNull());
        verifyNoInteractions(sms, mail);
    }
}
