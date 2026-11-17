package com.dsh.manager.controller.release;

import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.release.AppPackageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** 安装包：列表 / 更新检查 / 下载记录对所有已登录用户开放，写操作需 release:package:manage。 */
@ExtendWith(MockitoExtension.class)
class AppPackageControllerPermissionTest {

    @Mock
    private AppPackageService appPackageService;
    @Mock
    private AccessGuard accessGuard;
    @InjectMocks
    private AppPackageController controller;

    @Test
    void 查询接口不校验管理权限() {
        controller.list();
        controller.latest(null);
        controller.downloadLogs(null);

        verifyNoInteractions(accessGuard);
    }

    @Test
    void 写接口统一校验安装包管理权限() {
        controller.upload(null, "1.0.0", "windows", "", "", false, false);
        controller.publish(1L);
        controller.offline(1L);
        controller.delete(1L);

        verify(accessGuard, times(4)).require(Permission.RELEASE_PACKAGE_MANAGE);
        verifyNoMoreInteractions(accessGuard);
    }
}
