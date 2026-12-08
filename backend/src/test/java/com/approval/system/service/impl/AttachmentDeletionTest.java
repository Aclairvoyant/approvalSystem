package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.common.utils.OssUtils;
import com.approval.system.entity.ApplicationAttachment;
import com.approval.system.entity.ApprovalAttachment;
import com.approval.system.mapper.ApplicationAttachmentMapper;
import com.approval.system.mapper.ApprovalAttachmentMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AttachmentDeletionTest {
    @Test
    void failedObjectDeletionKeepsBothTypesOfDatabaseRecordForRetry() {
        var oss = mock(OssUtils.class);
        when(oss.attachmentKey("saved", null)).thenReturn("saved");
        doThrow(BusinessException.conflict("删除失败")).when(oss).deleteFile("saved");
        var attachments = new ApplicationAttachmentServiceImpl();
        var applications = mock(ApplicationAttachmentMapper.class);
        ReflectionTestUtils.setField(attachments, "baseMapper", applications);
        ReflectionTestUtils.setField(attachments, "ossUtils", oss);
        when(applications.selectById(1L)).thenReturn(ApplicationAttachment.builder().id(1L).ossKey("saved").build());
        assertThatThrownBy(() -> attachments.deleteAttachment(1L)).isInstanceOf(BusinessException.class);
        verify(applications, never()).deleteById(1L);

        var replies = new ApprovalAttachmentServiceImpl();
        var approvals = mock(ApprovalAttachmentMapper.class);
        ReflectionTestUtils.setField(replies, "baseMapper", approvals);
        ReflectionTestUtils.setField(replies, "ossUtils", oss);
        when(approvals.selectById(2L)).thenReturn(ApprovalAttachment.builder().id(2L).ossKey("saved").build());
        assertThatThrownBy(() -> replies.deleteAttachment(2L)).isInstanceOf(BusinessException.class);
        verify(approvals, never()).deleteById(2L);
        verify(oss, times(2)).deleteFile("saved");
    }
}
