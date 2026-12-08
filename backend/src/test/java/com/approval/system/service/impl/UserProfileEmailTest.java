package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.dto.UserUpdateRequest;
import com.approval.system.entity.User;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserProfileEmailTest {
    private final UserServiceImpl service = spy(new UserServiceImpl());

    @Test
    void profileCannotChangeOrClearEmail() {
        doReturn(User.builder().id(1L).email("old@test.invalid").build()).when(service).getById(1L);
        for (String value : new String[]{"new@test.invalid", ""}) {
            assertThatThrownBy(() -> service.updateUserProfile(1L, UserUpdateRequest.builder().email(value).build()))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("验证");
        }
        verify(service, never()).updateById(any(User.class));
    }

    @Test
    void echoOfCurrentEmailDoesNotWriteItBack() {
        doReturn(User.builder().id(1L).email("old@test.invalid").role(1).build()).when(service).getById(1L);
        doReturn(true).when(service).updateById(any(User.class));
        service.updateUserProfile(1L, UserUpdateRequest.builder().email("old@test.invalid").realName("A").build());
        ArgumentCaptor<User> patch = ArgumentCaptor.forClass(User.class);
        verify(service).updateById(patch.capture());
        assertThat(patch.getValue().getRealName()).isEqualTo("A");
        assertThat(patch.getValue().getEmail()).isNull();
        assertThat(patch.getValue().getRole()).isNull();
    }

    @Test
    void registrationReportsConcurrentCollision() {
        doReturn(null).when(service).findByUsername("a");
        doReturn(null).when(service).findByPhone("13800000001");
        doReturn(null).when(service).getUserByEmail("a@test.invalid");
        org.springframework.test.util.ReflectionTestUtils.setField(service, "passwordEncoder",
                mock(org.springframework.security.crypto.password.PasswordEncoder.class));
        doThrow(new DuplicateKeyException("unique")).when(service).save(any(User.class));
        assertThatThrownBy(() -> service.register("a", "13800000001", "password", "a@test.invalid", "A"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("已被使用");
    }
}
