package com.approval.system.mapper;

import com.approval.system.entity.Application;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ApplicationMapper extends BaseMapper<Application> {
    @org.apache.ibatis.annotations.Select("SELECT * FROM applications WHERE id = #{id} FOR UPDATE")
    Application lockById(Long id);

    @org.apache.ibatis.annotations.Update("UPDATE applications SET voice_transcript=#{transcript} WHERE id=#{id}")
    int updateTranscript(@org.apache.ibatis.annotations.Param("id") Long id,
                         @org.apache.ibatis.annotations.Param("transcript") String transcript);
    @org.apache.ibatis.annotations.Update("UPDATE applications SET voice_upload_attempt=#{attempt}, voice_upload_claimed_at=NOW(), " +
            "voice_status=1, voice_upload_error=NULL WHERE id=#{id} AND status=4 AND " +
            "(voice_upload_attempt IS NULL OR voice_upload_claimed_at <= NOW() - INTERVAL 10 MINUTE)")
    int claimUpload(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("attempt") String attempt);

    @org.apache.ibatis.annotations.Update("UPDATE applications SET status=1, voice_status=2, voice_upload_attempt=NULL, " +
            "voice_upload_claimed_at=NULL, voice_upload_error=NULL WHERE id=#{id} AND status=4 AND voice_upload_attempt=#{attempt}")
    int finishUpload(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("attempt") String attempt);

    @org.apache.ibatis.annotations.Update("UPDATE applications SET voice_status=3, voice_upload_attempt=NULL, " +
            "voice_upload_claimed_at=NULL, voice_upload_error=#{error} WHERE id=#{id} AND status=4 AND voice_upload_attempt=#{attempt}")
    int failUpload(@org.apache.ibatis.annotations.Param("id") Long id, @org.apache.ibatis.annotations.Param("attempt") String attempt,
                   @org.apache.ibatis.annotations.Param("error") String error);
}

