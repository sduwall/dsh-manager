package com.dsh.manager.controller.release;

import com.dsh.manager.domain.dto.ReleaseSaveRequest;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.release.ReleaseNoteService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** 发版记录：查询对所有已登录用户开放，写操作统一校验 release:record:manage。 */
@ExtendWith(MockitoExtension.class)
class ReleaseControllerPermissionTest {

    @Mock
    private ReleaseNoteService releaseNoteService;
    @Mock
    private AccessGuard accessGuard;
    @InjectMocks
    private ReleaseController controller;

    @Test
    void 查询接口不校验管理权限() {
        controller.list(null);
        controller.latest();
        controller.detail(1L);

        verifyNoInteractions(accessGuard);
    }

    @Test
    void 写接口统一校验发版记录管理权限() {
        ReleaseSaveRequest req = new ReleaseSaveRequest();
        controller.create(req);
        controller.update(1L, req);
        controller.publish(1L);
        controller.offline(1L);
        controller.delete(1L);

        verify(accessGuard, times(5)).require(Permission.RELEASE_RECORD_MANAGE);
        verifyNoMoreInteractions(accessGuard);
        verify(releaseNoteService).create(req);
        verify(releaseNoteService).update(1L, req);
        verify(releaseNoteService).publish(1L);
        verify(releaseNoteService).offline(1L);
        verify(releaseNoteService).delete(1L);
    }
}
