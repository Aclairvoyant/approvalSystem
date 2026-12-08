package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.entity.Application;
import com.approval.system.mapper.ApplicationMapper;
import com.approval.system.mapper.OperationLogMapper;
import com.approval.system.mapper.UserRelationMapper;
import com.approval.system.service.notification.ApplicationDecidedEvent;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Explicit IT: the caller must initialize an isolated approval_concurrency_test schema using database.sql. */
class ApprovalConcurrencyMySqlIT {
    @Test
    void invitationsAndDecisionsHaveOneWinnerAndLateTranscriptPreservesDecision() throws Exception {
        int port = Integer.parseInt(System.getenv("APPROVAL_TEST_MYSQL_PORT"));
        var ds = new DriverManagerDataSource("jdbc:mysql://127.0.0.1:" + port
                + "/approval_concurrency_test?useSSL=false&allowPublicKeyRetrieval=true", "root", "");
        var jdbc = new JdbcTemplate(ds);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var config = new MybatisConfiguration();
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(config);
        SqlSessionFactory sessions = factory.getObject();
        for (Class<?> mapper : Set.of(ApplicationMapper.class, UserRelationMapper.class, OperationLogMapper.class)) {
            config.addMapper(mapper);
        }
        var sql = new SqlSessionTemplate(sessions);
        var relations = new UserRelationServiceImpl();
        ReflectionTestUtils.setField(relations, "baseMapper", sql.getMapper(UserRelationMapper.class));
        var mapper = sql.getMapper(ApplicationMapper.class);
        var apps = new ApplicationServiceImpl();
        ReflectionTestUtils.setField(apps, "baseMapper", mapper);
        ReflectionTestUtils.setField(apps, "relationService", relations);
        ReflectionTestUtils.setField(apps, "operationLogService",
                ApplicationServiceTestSupport.operationLogService(sql.getMapper(OperationLogMapper.class)));
        var notifications = new AtomicInteger();
        ReflectionTestUtils.setField(apps, "eventPublisher", (ApplicationEventPublisher) event -> {
            if (event instanceof ApplicationDecidedEvent) notifications.incrementAndGet();
        });
        for (int i = 1; i <= 3; i++) {
            jdbc.update("INSERT INTO users (id,username,phone,password) VALUES (?,?,?,?)",
                    1000 + i, "concurrent-" + i, "test-" + i, "unused");
        }
        Long a = 1001L, b = 1002L, c = 1003L;
        tx.executeWithoutResult(s -> relations.initiateRelationRequest(a, b));
        tx.executeWithoutResult(s -> relations.initiateRelationRequest(a, c));
        race(tx, () -> relations.acceptRelationRequest(b, a), () -> relations.acceptRelationRequest(c, a));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_relations WHERE relation_type=2 AND user_id=?", Integer.class, a)).isOne();
        Long partner = relations.getActivePartnerId(a);
        Application app = tx.execute(s -> apps.createApplication(a, partner, "并发验证", null, null, false));
        race(tx, () -> apps.approveApplication(app.getId(), partner, "批准"), () -> apps.rejectApplication(app.getId(), partner, "驳回"));
        mapper.updateTranscript(app.getId(), "迟到的转写");
        Application persisted = mapper.selectById(app.getId());
        assertThat(persisted.getStatus()).isIn(2, 3);
        assertThat(persisted.getVoiceTranscript()).isEqualTo("迟到的转写");
        assertThat(jdbc.queryForList("SELECT new_status FROM operation_logs WHERE application_id=? AND operation_type IN (2,3)",
                Integer.class, app.getId())).containsExactly(persisted.getStatus());
        assertThat(notifications.get()).isOne();

        Application draft = Application.builder().applicantId(a).approverId(partner).title("语音").appType(2).status(4).voiceStatus(1).build();
        mapper.insert(draft);
        assertThat(mapper.claimUpload(draft.getId(), "attempt1")).isOne();
        assertThat(mapper.claimUpload(draft.getId(), "attempt2")).isZero();
        assertThat(mapper.failUpload(draft.getId(), "attempt1", "失败")).isOne();
        assertThat(mapper.claimUpload(draft.getId(), "attempt2")).isOne();
        assertThat(mapper.failUpload(draft.getId(), "attempt1", "过期回调")).isZero();
        assertThat(mapper.finishUpload(draft.getId(), "attempt2")).isOne();
        assertThat(mapper.selectById(draft.getId()).getVoiceUploadError()).isNull();
    }

    private static void race(TransactionTemplate tx, Runnable left, Runnable right) throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(2);
        var start = new CyclicBarrier(2);
        try {
            var futures = java.util.stream.Stream.of(left, right).map(action -> threads.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                try {
                    tx.executeWithoutResult(status -> action.run());
                    return true;
                } catch (BusinessException expected) {
                    return false;
                }
            })).toList();
            assertThat(java.util.List.of(futures.get(0).get(15, TimeUnit.SECONDS), futures.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        } finally {
            threads.shutdownNow();
        }
    }
}
