package com.approval.system.mapper;

import com.approval.system.entity.GameTaskRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface GameTaskRecordMapper extends BaseMapper<GameTaskRecord> {
    String JOIN = "UPDATE game_task_records r JOIN game_tasks t ON t.id = r.task_id ";
    String DEADLINE = "TIMESTAMPADD(SECOND, t.time_limit, r.created_at)";
    String EXPIRE = JOIN + "SET r.task_status = 4, r.completed_at = CURRENT_TIMESTAMP "
            + "WHERE r.task_status = 1 AND t.time_limit > 0 AND CURRENT_TIMESTAMP >= " + DEADLINE;

    @Update(EXPIRE + " AND r.game_id = #{gameId}")
    int expireForGame(long gameId);

    @Update(EXPIRE + " AND r.id = #{recordId}")
    int expireRecord(long recordId);

    @Update(JOIN + "SET r.task_status = #{status}, r.completion_note = #{note}, r.completed_at = CURRENT_TIMESTAMP "
            + "WHERE r.id = #{id} AND r.executor_player_id = #{user} AND r.task_status = 1 "
            + "AND (t.time_limit IS NULL OR t.time_limit <= 0 OR CURRENT_TIMESTAMP < " + DEADLINE + ")")
    int finishActive(@Param("id") long id, @Param("user") long user,
                     @Param("status") int status, @Param("note") String note);
}
