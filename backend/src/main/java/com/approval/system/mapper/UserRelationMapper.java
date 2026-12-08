package com.approval.system.mapper;

import com.approval.system.entity.UserRelation;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserRelationMapper extends BaseMapper<UserRelation> {
    @org.apache.ibatis.annotations.Select("SELECT id FROM users WHERE id = #{id} FOR UPDATE")
    Long lockMember(Long id);
}
