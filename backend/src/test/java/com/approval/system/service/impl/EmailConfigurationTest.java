package com.approval.system.service.impl;

import cn.hutool.extra.mail.MailUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

@ExtendWith(OutputCaptureExtension.class)
class EmailConfigurationTest {
    @Test void missingSmtpConfigurationAllowsStartupButCannotSend() {
        try (var ctx = new AnnotationConfigApplicationContext(); var mail = mockStatic(MailUtil.class)) {
            ctx.register(PropertySourcesPlaceholderConfigurer.class, EmailServiceImpl.class, ConcurrentMapCacheManager.class);
            ctx.refresh();
            assertThat(ctx.getBean(EmailServiceImpl.class).sendEmail("a@example.org", "subject", "body")).isFalse();
            mail.verifyNoInteractions();
        }
    }

    @Test void successfulSendNeverLogsTheSixDigitCode(CapturedOutput output) {
        var service = new EmailServiceImpl();
        var cache = new ConcurrentMapCacheManager();
        ReflectionTestUtils.setField(service, "cacheManager", cache);
        ReflectionTestUtils.setField(service, "mailHost", "smtp.example.org");
        ReflectionTestUtils.setField(service, "mailPort", 465);
        ReflectionTestUtils.setField(service, "fromEmail", "sender@example.org");
        ReflectionTestUtils.setField(service, "mailPassword", "test-only");
        try (var ignored = mockStatic(MailUtil.class)) {
            assertThat(service.sendVerificationCode("user@example.org")).isTrue();
            String code = cache.getCache("emailVerificationCodes").get("user@example.org", String.class);
            assertThat(code).matches("[0-9]{6}");
            assertThat(output.getOut().lines().filter(line -> line.contains("邮箱验证码发送成功")).toList())
                    .singleElement().asString().doesNotContain(code);
        }
    }
}
