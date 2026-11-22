package com.dsh.manager.service.plugin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.CatalogChangeEvent;
import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.dto.PluginInfoRequest;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.entity.PluginPackage;
import com.dsh.manager.service.push.CentrifugoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PluginServicePushTest {

    private PluginSettingService settingService;
    private CatalogStore catalogStore;
    private PackageStore packageStore;
    private CentrifugoService centrifugoService;
    private PluginService service;

    @BeforeEach
    void setUp() {
        settingService = mock(PluginSettingService.class);
        catalogStore = mock(CatalogStore.class);
        packageStore = mock(PackageStore.class);
        centrifugoService = mock(CentrifugoService.class);
        service = new PluginService(settingService, catalogStore, packageStore, centrifugoService);
    }

    private CatalogEntity online(String capCode) {
        return online(capCode, "SKILL");
    }

    private CatalogEntity online(String capCode, String capType) {
        CatalogEntity e = new CatalogEntity();
        e.setId(7L);
        e.setCapCode(capCode);
        e.setCapType(capType);
        e.setName(capCode);
        e.setVersion("1.0.0");
        e.setStatus(1);
        return e;
    }

    @Test
    void offlineStatusChangePublishesOfflineEvent() {
        when(catalogStore.selectById(eq("SKILL"), eq(7L))).thenReturn(online("dsh-skill-demo"));

        PluginInfoRequest req = new PluginInfoRequest();
        req.setId(7L);
        req.setCapType("SKILL");
        req.setStatus(0);
        service.updateCatalogInfo(req);

        ArgumentCaptor<CatalogChangeEvent> captor = ArgumentCaptor.forClass(CatalogChangeEvent.class);
        verify(centrifugoService).publishCatalogChange(captor.capture());
        CatalogChangeEvent event = captor.getValue();
        assertEquals(CatalogChangeEvent.OFFLINE, event.getEventType());
        assertEquals("dsh-skill-demo", event.getCapCode());
        assertEquals("SKILL", event.getCapType());
        assertEquals(0, event.getStatus());
        assertTrue(event.getEventTime() > 0);
        verify(catalogStore).updateById(eq("SKILL"), any(CatalogEntity.class));
    }

    @Test
    void metadataOnlyChangePublishesUpdatedEvent() {
        when(catalogStore.selectById(eq("PLUGIN"), eq(7L))).thenReturn(online("dsh-plugin-demo", "PLUGIN"));

        PluginInfoRequest req = new PluginInfoRequest();
        req.setId(7L);
        req.setDescription("new description");
        service.updateCatalogInfo(req);

        ArgumentCaptor<CatalogChangeEvent> captor = ArgumentCaptor.forClass(CatalogChangeEvent.class);
        verify(centrifugoService).publishCatalogChange(captor.capture());
        assertEquals(CatalogChangeEvent.UPDATED, captor.getValue().getEventType());
        assertEquals(1, captor.getValue().getStatus());
    }

    @Test
    void deleteCatalogPublishesOfflineEvent() {
        CatalogEntity e = online("dsh-plugin-demo");
        when(catalogStore.selectById(anyString(), eq(7L))).thenReturn(e);
        when(packageStore.selectList(anyString(), any())).thenReturn(List.<PluginPackage>of());

        service.deleteCatalog("SKILL", 7L);

        ArgumentCaptor<CatalogChangeEvent> captor = ArgumentCaptor.forClass(CatalogChangeEvent.class);
        verify(centrifugoService).publishCatalogChange(captor.capture());
        assertEquals(CatalogChangeEvent.OFFLINE, captor.getValue().getEventType());
        assertEquals("dsh-plugin-demo", captor.getValue().getCapCode());
        verify(catalogStore).deleteById("SKILL", 7L);
    }

    @Test
    void sameCodeAcrossTypesCanCoexist() {
        // 拆表后插件 foo 与技能 foo 各自表内唯一，互不干扰：
        // 上传技能时只查技能表，不触碰插件表的数据。
        when(settingService.getStoragePath()).thenReturn(System.getProperty("java.io.tmpdir"));
        when(packageStore.selectOne(eq("SKILL"), any())).thenReturn(null);

        PluginPackage pkg = assertDoesNotThrow(() ->
                service.storeUpload("shared-code", "1.0.0", "skill.tgz",
                        new ByteArrayInputStream(new byte[]{1}), 1, "SKILL"));

        assertNotNull(pkg);
        verify(packageStore).insert(eq("SKILL"), any(PluginPackage.class));
        verify(packageStore, never()).insert(eq("PLUGIN"), any(PluginPackage.class));
    }

    @Test
    void uploadUsesTypeScopedDirectory(@TempDir Path root) throws Exception {
        when(settingService.getStoragePath()).thenReturn(root.toString());

        PluginPackage pkg = service.storeUpload("skill-demo", "1.2.0", "skill.tgz",
                new ByteArrayInputStream(new byte[]{1, 2, 3}), 3, "SKILL");

        Path expectedDir = root.resolve("SKILL").resolve("skill-demo").resolve("1.2.0");
        assertTrue(Paths.get(pkg.getStoragePath()).startsWith(expectedDir));
        assertTrue(Files.exists(Paths.get(pkg.getStoragePath())));
    }

    @Test
    void listCatalogRoutesToTargetTable() {
        service.listCatalog("server", "keyword", "SKILL");

        ArgumentCaptor<QueryWrapper> captor = ArgumentCaptor.forClass(QueryWrapper.class);
        verify(catalogStore).selectList(eq("SKILL"), captor.capture());
        // 关键字过滤仍在，但类型过滤不再靠列（分表已隔离）
        assertTrue(captor.getValue().getSqlSegment().contains("install_method"));
    }

    @Test
    void editRoutesToTypeTable() {
        when(catalogStore.selectById(eq("PLUGIN"), eq(7L))).thenReturn(online("x", "PLUGIN"));

        PluginInfoRequest req = new PluginInfoRequest();
        req.setId(7L);
        req.setCapType("PLUGIN");
        req.setDescription("d");
        service.updateCatalogInfo(req);

        verify(catalogStore).updateById(eq("PLUGIN"), any(CatalogEntity.class));
        verify(catalogStore, never()).updateById(eq("SKILL"), any(CatalogEntity.class));
    }

    @Test
    void updateCatalogInfoPersistsAccessRule() {
        CatalogEntity e = online("x", "PLUGIN");
        when(catalogStore.selectById(eq("PLUGIN"), eq(7L))).thenReturn(e);

        PluginInfoRequest req = new PluginInfoRequest();
        req.setId(7L);
        req.setCapType("PLUGIN");
        String rule = "{\"logic\":\"OR\",\"conditions\":[{\"type\":\"MAC\",\"values\":[\"AA:BB\"]}]}";
        req.setAccessRule(rule);
        service.updateCatalogInfo(req);

        assertEquals(rule, e.getAccessRule());
    }

    @Test
    void isAccessAllowedChecksCatalogRule() {
        CatalogEntity e = online("gated", "PLUGIN");
        e.setAccessRule("{\"logic\":\"AND\",\"conditions\":[{\"type\":\"USER\",\"values\":[\"alice\"]}]}");
        when(catalogStore.selectOne(eq("PLUGIN"), any(QueryWrapper.class))).thenReturn(e);

        assertTrue(service.isAccessAllowed("PLUGIN", "gated",
                ClientAccessContext.builder().user("alice").build()));
        assertFalse(service.isAccessAllowed("PLUGIN", "gated",
                ClientAccessContext.builder().user("bob").build()));
    }

    @Test
    void isAccessAllowedDefaultsTrueWhenNoCatalogEntry() {
        when(catalogStore.selectOne(eq("PLUGIN"), any(QueryWrapper.class))).thenReturn(null);
        assertTrue(service.isAccessAllowed("PLUGIN", "unknown", ClientAccessContext.builder().build()));
    }
}
