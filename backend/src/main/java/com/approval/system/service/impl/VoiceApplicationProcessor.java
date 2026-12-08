package com.approval.system.service.impl;

import com.approval.system.common.config.AliyunOssProperties;
import com.approval.system.common.enums.ApplicationStatusEnum;
import com.approval.system.common.enums.ApplicationTypeEnum;
import com.approval.system.common.enums.OperationTypeEnum;
import com.approval.system.common.enums.VoiceStatusEnum;
import com.approval.system.common.exception.BusinessException;
import com.approval.system.entity.Application;
import com.approval.system.entity.ApplicationAttachment;
import com.approval.system.mapper.ApplicationMapper;
import com.approval.system.service.IApplicationAttachmentService;
import com.approval.system.service.IOperationLogService;
import com.approval.system.service.IVoiceApplicationService;
import com.approval.system.service.notification.ApplicationSubmittedEvent;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 语音申请的流程：创建草稿、校验并异步上传音频、音频就绪后转为待审批，以及按需转写文字。
 * 由 {@link ApplicationServiceImpl} 调用；事务边界在 ApplicationServiceImpl 的公开方法上。
 */
@Slf4j
@Component
public class VoiceApplicationProcessor {

    static final String VOICE_APPLICATION_TITLE = "语音申请";
    static final String VOICE_APPLICATION_DESCRIPTION = "语音申请，请播放语音内容";
    private static final int MAX_UPLOAD_ERROR_LENGTH = 500;

    @Autowired
    private ApplicationMapper applicationMapper;

    @Autowired
    private IOperationLogService operationLogService;

    @Autowired
    private IApplicationAttachmentService applicationAttachmentService;

    @Autowired
    private IVoiceApplicationService voiceApplicationService;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private AliyunOssProperties ossProperties;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    /**
     * 一次性创建带音频的语音申请（直接进入待审批）
     */
    public Application createWithAudio(Long applicantId, Long approverId, MultipartFile audio) {
        validateAudio(audio);

        Application application = Application.builder()
                .applicantId(applicantId)
                .approverId(approverId)
                .appType(ApplicationTypeEnum.VOICE.getCode())
                .title(VOICE_APPLICATION_TITLE)
                .description(VOICE_APPLICATION_DESCRIPTION)
                .status(ApplicationStatusEnum.PENDING.getCode())
                .voiceStatus(VoiceStatusEnum.READY.getCode())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        applicationMapper.insert(application);

        operationLogService.record(application.getId(), applicantId, OperationTypeEnum.CREATE,
                null, ApplicationStatusEnum.PENDING.getCode(), "创建语音申请");

        applicationAttachmentService.uploadApplicationAttachment(application.getId(), audio);
        eventPublisher.publishEvent(new ApplicationSubmittedEvent(application.getId(), applicantId, approverId, application.getTitle(), false));
        return application;
    }

    /**
     * 创建语音草稿，等待音频上传完成后再进入待审批
     */
    public Application createDraft(Long applicantId, Long approverId) {
        Application application = Application.builder()
                .applicantId(applicantId)
                .approverId(approverId)
                .appType(ApplicationTypeEnum.VOICE.getCode())
                .title(VOICE_APPLICATION_TITLE)
                .description(VOICE_APPLICATION_DESCRIPTION)
                .voiceStatus(VoiceStatusEnum.UPLOADING.getCode())
                .status(ApplicationStatusEnum.DRAFT.getCode())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        applicationMapper.insert(application);

        operationLogService.record(application.getId(), applicantId, OperationTypeEnum.CREATE,
                null, ApplicationStatusEnum.DRAFT.getCode(), "创建语音草稿");
        return application;
    }

    byte[] readAudio(MultipartFile audio) {
        validateAudio(audio);
        try {
            return audio.getBytes();
        } catch (java.io.IOException e) {
            throw new BusinessException(BusinessException.BAD_REQUEST, "读取语音文件失败", e);
        }
    }

    record Upload(Long id, Long applicant, String attempt, byte[] bytes, String name, String type) {}

    public void queueUpload(Application application, Long applicantId, byte[] bytes, MultipartFile audio) {
        if (!application.getApplicantId().equals(applicantId)) {
            throw BusinessException.forbidden("没有权限上传音频");
        }
        if (!ApplicationTypeEnum.VOICE.is(application.getAppType()) || !ApplicationStatusEnum.DRAFT.is(application.getStatus())) {
            throw BusinessException.badRequest("只有语音草稿可以上传音频");
        }
        String attempt = java.util.UUID.randomUUID().toString();
        if (applicationMapper.claimUpload(application.getId(), attempt) != 1) {
            throw BusinessException.conflict("该录音正在上传，请稍后重试");
        }
        eventPublisher.publishEvent(new Upload(application.getId(), applicantId, attempt, bytes,
                audio.getOriginalFilename(), audio.getContentType()));
    }

    @Autowired
    private org.springframework.transaction.support.TransactionTemplate transactions;

    @Autowired
    private com.approval.system.service.IUserRelationService relationService;

    @Async
    @org.springframework.transaction.event.TransactionalEventListener
    public void processAudioAsync(Upload job) {
        try {
            transactions.executeWithoutResult(status -> finishUpload(job));
        } catch (RuntimeException e) {
            applicationMapper.failUpload(job.id(), job.attempt(), uploadErrorMessage(e));
            log.error("处理语音申请音频失败, applicationId: {}", job.id(), e);
        }
    }

    void finishUpload(Upload job) {
        Application draft = applicationMapper.lockById(job.id());
        if (draft == null || !job.attempt().equals(draft.getVoiceUploadAttempt())
                || !ApplicationStatusEnum.DRAFT.is(draft.getStatus())) {
            return;
        }

        relationService.requireActiveRelation(job.applicant(), draft.getApproverId());
        applicationAttachmentService.uploadApplicationAttachment(job.id(), job.bytes(), job.name(), job.type(), job.bytes().length);
        if (applicationMapper.finishUpload(job.id(), job.attempt()) != 1) {
            throw BusinessException.conflict("语音草稿状态已改变");
        }
        operationLogService.record(job.id(), job.applicant(), OperationTypeEnum.MODIFY,
                ApplicationStatusEnum.DRAFT.getCode(), ApplicationStatusEnum.PENDING.getCode(), "语音上传完成，提交审批");
        eventPublisher.publishEvent(new ApplicationSubmittedEvent(job.id(), job.applicant(), draft.getApproverId(), draft.getTitle(), false));
    }

    /**
     * 转写语音申请（调用方已校验访问权限）。已转写过时直接返回缓存文本。
     */
    public String transcribe(Application application, String language) {
        if (!ApplicationTypeEnum.VOICE.is(application.getAppType())) {
            throw BusinessException.badRequest("不是语音申请");
        }
        if (StringUtils.hasText(application.getVoiceTranscript())) {
            return application.getVoiceTranscript();
        }

        ApplicationAttachment audioAttachment = findVoiceAttachment(application.getId());
        byte[] audioBytes = downloadAudio(audioAttachment);
        String transcript = voiceApplicationService.transcribe(
                audioBytes,
                audioAttachment.getFileType(),
                audioAttachment.getFileName(),
                language
        );
        if (!StringUtils.hasText(transcript)) {
            throw BusinessException.badRequest("未能识别出语音内容，请重试");
        }

        applicationMapper.updateTranscript(application.getId(), transcript);
        return transcript;
    }

    /**
     * 校验语音文件：非空、WAV、不超过 OSS 单文件上限。审批时的语音回复也走这里。
     */
    public void validateAudio(MultipartFile audio) {
        if (audio == null || audio.isEmpty()) {
            throw BusinessException.badRequest("语音内容为空");
        }

        String contentType = audio.getContentType();
        String filename = audio.getOriginalFilename();
        String lowerName = filename == null ? "" : filename.toLowerCase();
        boolean wavAudio = lowerName.endsWith(".wav")
                || "audio/wav".equals(contentType)
                || "audio/x-wav".equals(contentType)
                || "audio/wave".equals(contentType);
        if (!wavAudio) {
            throw BusinessException.badRequest("仅支持 WAV 语音文件");
        }

        Long maxFileSize = ossProperties == null ? null : ossProperties.getMaxFileSize();
        if (maxFileSize != null && maxFileSize > 0 && audio.getSize() > maxFileSize) {
            throw BusinessException.badRequest("语音文件大小超过限制");
        }
    }

    /**
     * 失败原因会展示给申请人，只保留业务提示，其他异常用通用文案
     */
    private String uploadErrorMessage(Exception e) {
        String message = e instanceof BusinessException ? e.getMessage() : null;
        if (!StringUtils.hasText(message)) {
            return "语音上传失败";
        }
        return message.length() > MAX_UPLOAD_ERROR_LENGTH ? message.substring(0, MAX_UPLOAD_ERROR_LENGTH) : message;
    }

    private ApplicationAttachment findVoiceAttachment(Long applicationId) {
        List<ApplicationAttachment> attachments = applicationAttachmentService.list(
                new LambdaQueryWrapper<ApplicationAttachment>()
                        .eq(ApplicationAttachment::getApplicationId, applicationId)
                        .likeRight(ApplicationAttachment::getFileType, "audio/")
                        .orderByDesc(ApplicationAttachment::getCreatedAt));
        if (attachments == null || attachments.isEmpty()) {
            throw BusinessException.notFound("未找到语音文件");
        }
        return attachments.get(0);
    }

    private byte[] downloadAudio(ApplicationAttachment attachment) {
        validateTrustedVoiceUrl(attachment.getFileUrl());
        try {
            ResponseEntity<byte[]> response = restTemplate.getForEntity(attachment.getFileUrl(), byte[].class);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null || response.getBody().length == 0) {
                throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "读取语音文件失败");
            }
            return response.getBody();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("下载语音文件失败，attachmentId: {}", attachment.getId(), e);
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "读取语音文件失败", e);
        }
    }

    private void validateTrustedVoiceUrl(String fileUrl) {
        String bucketUrl = ossProperties == null ? null : ossProperties.getBucketUrl();
        if (!StringUtils.hasText(bucketUrl) || !StringUtils.hasText(fileUrl)) {
            return;
        }
        String normalizedBucketUrl = bucketUrl.endsWith("/") ? bucketUrl : bucketUrl + "/";
        if (!fileUrl.startsWith(normalizedBucketUrl)) {
            throw BusinessException.badRequest("语音文件来源不可信");
        }
    }
}
