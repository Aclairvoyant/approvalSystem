package com.approval.system.mapper;

import com.approval.system.entity.ApplicationComment;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
public interface ApplicationCommentMapper extends BaseMapper<ApplicationComment> {
    @Select("SELECT * FROM application_comments WHERE application_id = #{applicationId} ORDER BY created_at, id")
    List<ApplicationComment> selectThread(Long applicationId);
}
