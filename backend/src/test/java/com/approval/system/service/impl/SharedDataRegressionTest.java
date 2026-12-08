package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.entity.ApplicationComment;
import com.approval.system.entity.DailyItem;
import com.approval.system.mapper.ApplicationCommentMapper;
import com.approval.system.mapper.DailyItemMapper;
import com.approval.system.mapper.UserMapper;
import com.approval.system.service.IUserRelationService;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SharedDataRegressionTest {
    @Test void partnerCanClearDateWithoutChangingSharedParticipants() throws Exception {
        DailyItemMapper mapper = mock(DailyItemMapper.class);
        IUserRelationService relations = mock(IUserRelationService.class);
        DailyItemServiceImpl service = new DailyItemServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "userRelationService", relations);
        DailyItem existing = DailyItem.builder().id(5L).creatorId(1L).partnerId(2L).targetDate(LocalDate.now()).build();
        when(mapper.selectOne(any(), eq(true))).thenReturn(existing);
        DailyItem result = service.updateItem(2L, 5L, DailyItem.builder().title("edited").build());
        assertThat(result.getCreatorId()).isEqualTo(1L);
        assertThat(result.getPartnerId()).isEqualTo(2L);
        assertThat(result.getTargetDate()).isNull();
        verify(mapper).updateById(existing);
        assertThat(DailyItem.class.getDeclaredField("targetDate").getAnnotation(TableField.class).updateStrategy())
                .isEqualTo(FieldStrategy.ALWAYS);
        verifyNoInteractions(relations);
    }

    @Test void replyToMissingOrUnrelatedParentCannotBeSaved() {
        var mapper = mock(ApplicationCommentMapper.class);
        var service = new ApplicationCommentServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        assertThatThrownBy(() -> service.createComment(1L, 2L, "reply", 3L)).isInstanceOf(BusinessException.class);
        verify(mapper, never()).insert(any(ApplicationComment.class));
    }

    @Test void deletionHidesContentButKeepsLiveDescendantsAndHistoricalOrphans() {
        var mapper = mock(ApplicationCommentMapper.class);
        var service = new ApplicationCommentServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "userMapper", mock(UserMapper.class));
        var parent = ApplicationComment.builder().id(1L).userId(5L).content("private text").deletedAt(LocalDateTime.now()).build();
        var reply = ApplicationComment.builder().id(2L).parentId(1L).content("reply").userId(6L).build();
        var orphan = ApplicationComment.builder().id(3L).parentId(99L).userId(5L).build();
        var deletedLeaf = ApplicationComment.builder().id(4L).userId(5L).deletedAt(LocalDateTime.now()).build();
        when(mapper.selectThread(8L)).thenReturn(List.of(parent, reply, orphan, deletedLeaf));
        var result = service.getApplicationComments(8L);
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getContent()).isEqualTo("该评论已删除");
        assertThat(result.get(0).getUserId()).isNull();
        assertThat(result.get(0).isDeleted()).isTrue();
        assertThat(result.get(0).getReplies().get(0).isDeleted()).isFalse();
        assertThat(result.get(0).getReplies()).singleElement().extracting("content").isEqualTo("reply");
        assertThat(result.get(1).getParentId()).isNull();
    }
}
