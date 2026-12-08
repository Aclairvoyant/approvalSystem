package com.approval.system.mapper;

import com.approval.system.entity.Notification;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface NotificationMapper extends BaseMapper<Notification> {
    // DATETIME has no zone: all queue deadlines and comparisons use the database UTC clock.
    @Insert("INSERT INTO notifications (application_id,notify_user_id,notify_type,notify_title,notify_content,phone,email,"
            + "delivery_payload,send_status,attempt_count,next_attempt_at) VALUES (#{n.applicationId},#{n.notifyUserId},"
            + "#{n.notifyType},#{n.notifyTitle},#{n.notifyContent},#{n.phone},#{n.email},#{n.deliveryPayload},1,1,"
            + "TIMESTAMPADD(MINUTE,#{leaseMinutes},UTC_TIMESTAMP()))")
    @Options(useGeneratedKeys=true, keyProperty="n.id")
    int insertClaimed(@Param("n") Notification n, @Param("leaseMinutes") int leaseMinutes);

    @Select("SELECT * FROM notifications WHERE send_status=1 AND attempt_count < #{max} "
            + "AND (next_attempt_at IS NULL OR next_attempt_at <= UTC_TIMESTAMP()) ORDER BY id LIMIT 100")
    List<Notification> findDue(int max);

    @Update("UPDATE notifications SET attempt_count=attempt_count+1, next_attempt_at=TIMESTAMPADD(MINUTE,#{leaseMinutes},UTC_TIMESTAMP()) "
            + "WHERE id=#{id} AND send_status=1 AND attempt_count=#{previous} "
            + "AND (next_attempt_at IS NULL OR next_attempt_at <= UTC_TIMESTAMP())")
    int claim(@Param("id") long id, @Param("previous") int previous, @Param("leaseMinutes") int leaseMinutes);

    @Update("UPDATE notifications SET send_status=#{status}, send_error=#{error}, "
            + "sent_at=CASE WHEN #{status}=2 THEN CURRENT_TIMESTAMP ELSE NULL END, "
            + "next_attempt_at=TIMESTAMPADD(MINUTE,#{delayMinutes,jdbcType=INTEGER},UTC_TIMESTAMP()) "
            + "WHERE id=#{id} AND send_status=1 AND attempt_count=#{attempt}")
    int finish(@Param("id") long id, @Param("attempt") int attempt, @Param("status") int status,
               @Param("error") String error, @Param("delayMinutes") Integer delayMinutes);

    @Update("UPDATE notifications SET send_status=3, next_attempt_at=NULL, send_error='最后一次发送结果未知' "
            + "WHERE send_status=1 AND attempt_count >= #{max} AND next_attempt_at <= UTC_TIMESTAMP()")
    int expireFinalAttempt(int max);
}
