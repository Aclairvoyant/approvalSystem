package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.common.utils.OssUtils;
import com.approval.system.entity.ApplicationAttachment;
import com.approval.system.mapper.ApplicationAttachmentMapper;
import com.approval.system.service.IApplicationAttachmentService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
public class ApplicationAttachmentServiceImpl extends ServiceImpl<ApplicationAttachmentMapper, ApplicationAttachment> implements IApplicationAttachmentService {

    @Autowired
    private OssUtils ossUtils;

    @Override
    @org.springframework.transaction.annotation.Transactional
    public ApplicationAttachment uploadApplicationAttachment(Long applicationId, MultipartFile file) {
        try {
            // 上传文件到OSS
            OssUtils.StoredObject object = ossUtils.uploadObject(file);
            ossUtils.cleanupOnRollback(object);

            // 保存附件记录
            ApplicationAttachment attachment = ApplicationAttachment.builder()
                    .applicationId(applicationId)
                    .fileName(file.getOriginalFilename())
                    .ossKey(object.key())
                    .fileUrl(object.url())
                    .fileType(file.getContentType())
                    .fileSize(file.getSize())
                    .createdAt(LocalDateTime.now())
                    .build();

            if (!this.save(attachment)) {
                throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "保存附件失败");
            }
            return attachment;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("上传申请附件失败，applicationId: {}", applicationId, e);
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "上传附件失败，请稍后重试", e);
        }
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public ApplicationAttachment uploadApplicationAttachment(Long applicationId, byte[] data, String fileName, String fileType, long fileSize) {
        try {
            OssUtils.StoredObject object = ossUtils.uploadObject(data, fileName, fileType);
            ossUtils.cleanupOnRollback(object);

            ApplicationAttachment attachment = ApplicationAttachment.builder()
                    .applicationId(applicationId)
                    .fileName(fileName)
                    .ossKey(object.key())
                    .fileUrl(object.url())
                    .fileType(fileType)
                    .fileSize(fileSize)
                    .createdAt(LocalDateTime.now())
                    .build();

            if (!this.save(attachment)) {
                throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "保存附件失败");
            }
            return attachment;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("上传申请语音附件失败，applicationId: {}", applicationId, e);
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "上传附件失败，请稍后重试", e);
        }
    }

    @Override
    public List<ApplicationAttachment> getApplicationAttachments(Long applicationId) {
        QueryWrapper<ApplicationAttachment> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("application_id", applicationId);
        queryWrapper.orderByDesc("created_at");
        return this.list(queryWrapper);
    }

    @Override
    public void deleteAttachment(Long attachmentId) {
        ApplicationAttachment attachment = this.getById(attachmentId);
        if (attachment != null) {
            ossUtils.deleteFile(ossUtils.attachmentKey(attachment.getOssKey(), attachment.getFileUrl()));
            this.removeById(attachmentId);
        }
    }
}
