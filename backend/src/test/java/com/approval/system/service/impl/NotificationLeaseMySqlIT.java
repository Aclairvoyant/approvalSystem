package com.approval.system.service.impl;

import com.approval.system.entity.Notification;
import com.approval.system.mapper.NotificationMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import static org.assertj.core.api.Assertions.assertThat;

/** Explicit test on the isolated server; all writes use a connection-private temporary table. */
class NotificationLeaseMySqlIT {
    @Test void deadlinesSurviveDatabaseSessionZoneChanges() throws Exception {
        int port = Integer.parseInt(System.getenv("APPROVAL_TEST_MYSQL_PORT"));
        var url = "jdbc:mysql://127.0.0.1:" + port + "/approval_concurrency_test?useSSL=false&allowPublicKeyRetrieval=true";
        try (var ds = new SingleConnectionDataSource(url, "root", "", true)) {
            var jdbc = new JdbcTemplate(ds);
            jdbc.execute("CREATE TEMPORARY TABLE notification_lease_shape LIKE notifications");
            jdbc.execute("CREATE TEMPORARY TABLE notifications LIKE notification_lease_shape");
            var config = new MybatisConfiguration();
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setConfiguration(config);
            factory.setDataSource(ds);
            var sessions = new SqlSessionTemplate(factory.getObject());
            config.addMapper(NotificationMapper.class);
            var mapper = sessions.getMapper(NotificationMapper.class);
            jdbc.execute("SET time_zone='-08:00'");
            var n = Notification.builder().applicationId(1L).notifyUserId(2L).notifyType(2).build();
            assertThat(mapper.insertClaimed(n, 10)).isOne();
            assertThat(n.getId()).isNotNull();
            assertThat(jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND,UTC_TIMESTAMP(),next_attempt_at) FROM notifications",
                    Integer.class)).isBetween(598, 600);
            jdbc.execute("SET time_zone='+09:00'");
            assertThat(mapper.findDue(4)).isEmpty();
            assertThat(mapper.claim(n.getId(), 1, 10)).isZero();
            assertThat(mapper.finish(n.getId(), 1, 1, "retry", 1)).isOne();
            assertThat(jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND,UTC_TIMESTAMP(),next_attempt_at) FROM notifications",
                    Integer.class)).isBetween(58, 60);
            jdbc.execute("SET time_zone='-08:00'");
            assertThat(mapper.findDue(4)).isEmpty();
            jdbc.execute("UPDATE notifications SET next_attempt_at=UTC_TIMESTAMP()");
            assertThat(mapper.findDue(4)).hasSize(1);
            assertThat(mapper.claim(n.getId(), 1, 10)).isOne();
            assertThat(mapper.claim(n.getId(), 1, 10)).isZero();
            assertThat(mapper.finish(n.getId(), 2, 2, null, null)).isOne();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE sent_at IS NOT NULL AND next_attempt_at IS NULL",
                    Integer.class)).isOne();
        }
    }
}
