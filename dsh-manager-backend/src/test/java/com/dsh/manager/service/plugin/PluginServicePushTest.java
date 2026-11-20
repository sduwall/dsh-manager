package com.dsh.manager.service.plugin;

import com.dsh.manager.domain.dto.CatalogChangeEvent;
import com.dsh.manager.domain.dto.PluginInfoRequest;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.entity.PluginPackage;
import com.dsh.manager.repository.CatalogMapper;
import com.dsh.manager.repository.PluginPackageMapper;
import com.dsh.manager.service.push.CentrifugoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PluginServicePushTest {

    private PluginSettingService settingService;
    private PluginPackageMapper packageMapper;
    private CatalogMapper catalogMapper;
    private CentrifugoService centrifugoService;
    private PluginService service;

    @BeforeEach
    void setUp() {
        settingService = mock(PluginSettingService.class);
        packageMapper = mock(PluginPackageMapper.class);
        catalogMapper = mock(CatalogMapper.class);
        centrifugoService = mock(CentrifugoService.class);
        service = new PluginService(settingService, packageMapper, catalogMapper, centrifugoService);
    }

    private CatalogEntity online(String capCode) {
        CatalogEntity e = new CatalogEntity();
        e.setId(7L);
        e.setCapCode(capCode);
        e.setCapType("SKILL");
        e.setName(capCode);
        e.setVersion("1.0.0");
        e.setStatus(1);
        return e;
    }

    @Test
    void offlineStatusChangePublishesOfflineEvent() {
        when(catalogMapper.selectById(7L)).thenReturn(online("dsh-skill-demo"));

        PluginInfoRequest req = new PluginInfoRequest();
        req.setId(7L);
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
        verify(catalogMapper).updateById(any(CatalogEntity.class));
    }

    @Test
    void metadataOnlyChangePublishesUpdatedEvent() {
        when(catalogMapper.selectById(7L)).thenReturn(online("dsh-plugin-demo"));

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
        when(catalogMapper.selectById(7L)).thenReturn(e);
        when(packageMapper.selectList(any())).thenReturn(List.<PluginPackage>of());

        service.deleteCatalog(7L);

        ArgumentCaptor<CatalogChangeEvent> captor = ArgumentCaptor.forClass(CatalogChangeEvent.class);
        verify(centrifugoService).publishCatalogChange(captor.capture());
        assertEquals(CatalogChangeEvent.OFFLINE, captor.getValue().getEventType());
        assertEquals("dsh-plugin-demo", captor.getValue().getCapCode());
        verify(catalogMapper).deleteById(7L);
    }
}
