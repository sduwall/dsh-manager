package com.dsh.manager.service.local;

import com.dsh.manager.domain.dto.LocalCapabilityShareRequest;
import com.dsh.manager.domain.entity.LocalCapability;
import com.dsh.manager.domain.entity.LocalCapabilityShare;
import com.dsh.manager.domain.vo.LocalCapabilityVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.repository.LocalCapabilityMapper;
import com.dsh.manager.repository.LocalCapabilityShareMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.plugin.PluginSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 本地能力共享判定的单元测试（不连库）。
 *
 * <p>覆盖三条产品口径：同上传者同类型同名不能重复上传；共享要同时命中「给谁」和
 * 「在哪」；收回共享后回到私有。
 */
class LocalCapabilityServiceShareTest {

    private LocalCapabilityMapper mapper;
    private LocalCapabilityShareMapper shareMapper;
    private LocalCapabilityService service;

    @BeforeEach
    void setUp() {
        mapper = Mockito.mock(LocalCapabilityMapper.class);
        shareMapper = Mockito.mock(LocalCapabilityShareMapper.class);
        service = new LocalCapabilityService(mapper, shareMapper, Mockito.mock(PluginSettingService.class));
    }

    @Test
    void uploadRejectsDuplicateNameOfSameOwner() {
        LocalCapability exists = cap(1L, "uid-1", "u1", "PLUGIN", "my-plugin");
        when(mapper.selectOne(any())).thenReturn(exists);

        BizException e = assertThrows(BizException.class, () -> service.upload(
                "PLUGIN", "my-plugin", "1.0.0", "", "AA:BB", principal("u1"), Mockito.mock(MultipartFile.class)));
        assertTrue(e.getMessage().contains("同名"), e.getMessage());
    }

    @Test
    void sharedCapabilityMatchesOnlyWhenSubjectAndProfileHit() {
        LocalCapability shared = cap(1L, "uid-1", "u1", "PLUGIN", "my-plugin");
        shared.setShareScope("SHARED");
        stubSharedList(List.of(shared));
        when(mapper.selectGroupCodesBySub(any())).thenReturn(List.of());
        when(shareMapper.selectList(any())).thenReturn(List.of(share(1L, "CLIENT", "AA:BB", "PROFILE", "default")));

        // 命中：同一台机器（MAC 分隔符/大小写归一）且 profile 一致
        List<LocalCapabilityVO> hit = service.listAvailable(principal("u2"), "aa-bb", "default", "");
        assertEquals(1, hit.size());
        assertEquals("CLIENT", hit.get(0).getMatchedBy());

        // 未命中：profile 不一致
        assertTrue(service.listAvailable(principal("u2"), "aa-bb", "work", "").isEmpty());
        // 未命中：不是同一台机器
        assertTrue(service.listAvailable(principal("u2"), "CC:DD", "default", "").isEmpty());
    }

    @Test
    void ownerSeesOwnCapabilityEvenIfPrivate() {
        LocalCapability mine = cap(1L, "uid-1", "u1", "SKILL", "my-skill");
        stubSharedList(List.of());
        stubMineList(List.of(mine));
        when(shareMapper.selectList(any())).thenReturn(List.of());

        List<LocalCapabilityVO> list = service.listAvailable(principal("u1"), "AA:BB", "default", "");
        assertEquals(1, list.size());
        assertEquals("OWNER", list.get(0).getMatchedBy());
    }

    @Test
    void replaceSharesRejectsUnknownSubjectType() {
        when(mapper.selectOne(any())).thenReturn(cap(1L, "uid-1", "u1", "PLUGIN", "p"));
        LocalCapabilityShareRequest req = new LocalCapabilityShareRequest();
        LocalCapabilityShareRequest.ShareItem item = new LocalCapabilityShareRequest.ShareItem();
        item.setSubjectType("TENANT");
        item.setSubjectValue("t1");
        item.setTargetType("PROFILE");
        item.setTargetCode("default");
        req.setShares(List.of(item));

        assertThrows(BizException.class, () -> service.replaceShares("uid-1", req));
    }

    @Test
    void clearingSharesTurnsCapabilityBackToPrivate() {
        LocalCapability existing = cap(1L, "uid-1", "u1", "PLUGIN", "p");
        existing.setShareScope("SHARED");
        when(mapper.selectOne(any())).thenReturn(existing);
        when(mapper.updateById(Mockito.any(LocalCapability.class))).thenReturn(1);

        LocalCapabilityShareRequest req = new LocalCapabilityShareRequest();
        req.setShares(List.of());
        LocalCapabilityVO vo = service.replaceShares("uid-1", req);

        assertEquals("PRIVATE", vo.getShareScope());
        assertTrue(vo.getShares().isEmpty());
    }

    /**
     * 服务里两次 {@code selectList} 语义不同：先查已共享，再查「我上传的」。
     * 这里按 SQL 片段区分，避免桩把所有查询都当成同一个结果集。
     */
    private void stubSharedList(List<LocalCapability> shared) {
        stubList("share_scope", shared);
    }

    private void stubMineList(List<LocalCapability> mine) {
        stubList("owner_sub", mine);
    }

    private void stubList(String marker, List<LocalCapability> rows) {
        when(mapper.selectList(Mockito.argThat(w -> w != null && w.getSqlSegment().contains(marker))))
                .thenReturn(rows);
        when(mapper.selectList(Mockito.argThat(w -> w == null || !w.getSqlSegment().contains(marker))))
                .thenReturn(List.of());
    }

    private static OidcPrincipal principal(String sub) {
        return new OidcPrincipal(sub, sub, sub, "", "dsh-desktop", "openid", 0L, List.of(), List.of());
    }

    private static LocalCapability cap(Long id, String uid, String ownerSub, String type, String name) {
        LocalCapability c = new LocalCapability();
        c.setId(id);
        c.setCapUid(uid);
        c.setOwnerSub(ownerSub);
        c.setOwnerName(ownerSub);
        c.setOwnerClientId("AA:BB");
        c.setCapType(type);
        c.setCapName(name);
        c.setCapVersion("1.0.0");
        c.setDescription("");
        c.setStoragePath("target/local-capabilities/" + type.toLowerCase() + "/" + name + ".tgz");
        c.setShareScope("PRIVATE");
        c.setCreateTime(LocalDateTime.now());
        c.setUpdateTime(LocalDateTime.now());
        return c;
    }

    private static LocalCapabilityShare share(Long localId, String subjectType, String subjectValue,
                                              String targetType, String targetCode) {
        LocalCapabilityShare s = new LocalCapabilityShare();
        s.setLocalId(localId);
        s.setSubjectType(subjectType);
        s.setSubjectValue(subjectValue);
        s.setTargetType(targetType);
        s.setTargetCode(targetCode);
        return s;
    }
}
