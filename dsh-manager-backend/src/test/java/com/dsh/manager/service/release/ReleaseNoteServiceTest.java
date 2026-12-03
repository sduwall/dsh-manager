package com.dsh.manager.service.release;

import com.dsh.manager.config.ReleaseProperties;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.ReleaseQueryCondition;
import com.dsh.manager.domain.dto.ReleaseSaveRequest;
import com.dsh.manager.domain.entity.ReleaseNote;
import com.dsh.manager.domain.enums.ReleaseStatus;
import com.dsh.manager.domain.vo.ReleaseNoteVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.ReleaseNoteMapper;
import com.dsh.manager.service.cache.ReleaseLatestCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 版本发布说明 Service 单元测试：版本倒序、最新/NEW 标记不落库、版本号幂等、写后缓存失效。
 */
@ExtendWith(MockitoExtension.class)
class ReleaseNoteServiceTest {

    private static final String MD = "## 新增功能\n- 新增设置模块\n\n## 修复\n- 修复分页问题";

    @Mock
    private ReleaseNoteMapper mapper;

    @Mock
    private ReleaseLatestCache latestCache;

    private ReleaseNoteService service;

    @BeforeEach
    void setUp() {
        service = new ReleaseNoteService(mapper, new ReleaseProperties(), latestCache,
                org.mockito.Mockito.mock(com.dsh.manager.service.notice.NoticeService.class));
    }

    private ReleaseNote note(Long id, String version, ReleaseStatus status, LocalDateTime publishTime) {
        ReleaseNote entity = new ReleaseNote();
        entity.setId(id);
        entity.setVersion(version);
        entity.setTitle("标题-" + version);
        entity.setContentMd(MD);
        entity.setStatus(status.name());
        entity.setPublishTime(publishTime);
        entity.setCreateBy("admin");
        entity.setUpdateBy("admin");
        entity.setCreateTime(publishTime);
        entity.setUpdateTime(publishTime);
        return entity;
    }

    private ReleaseSaveRequest request(String version, boolean publishNow) {
        ReleaseSaveRequest req = new ReleaseSaveRequest();
        req.setVersion(version);
        req.setTitle("设置模块与稳定性更新");
        req.setContentMd(MD);
        req.setPublishNow(publishNow);
        return req;
    }

    @Test
    void list_按版本号倒序_最新版本标记latest与newFlag() {
        LocalDateTime now = LocalDateTime.now();
        ReleaseNote old = note(1L, "0.3.9", ReleaseStatus.PUBLISHED, now.minusDays(30));
        ReleaseNote newest = note(2L, "0.3.10", ReleaseStatus.PUBLISHED, now);
        when(mapper.selectForList(any(), any(), any(), anyInt())).thenReturn(new ArrayList<>(List.of(old, newest)));

        PageResult<ReleaseNoteVO> result = service.list(new ReleaseQueryCondition());

        assertThat(result.getTotal()).isEqualTo(2);
        assertThat(result.getList().get(0).getVersion()).isEqualTo("0.3.10");
        assertThat(result.getList().get(0).isLatest()).isTrue();
        assertThat(result.getList().get(0).isNewFlag()).isTrue();
        assertThat(result.getList().get(1).getVersion()).isEqualTo("0.3.9");
        assertThat(result.getList().get(1).isLatest()).isFalse();
        assertThat(result.getList().get(1).isNewFlag()).isFalse();
    }

    @Test
    void list_草稿版本不抢占最新标记() {
        LocalDateTime now = LocalDateTime.now();
        ReleaseNote draft = note(3L, "0.4.0", ReleaseStatus.DRAFT, null);
        ReleaseNote published = note(2L, "0.3.10", ReleaseStatus.PUBLISHED, now);
        ReleaseQueryCondition cond = new ReleaseQueryCondition();
        cond.setIncludeDraft(true);
        // 匹配器需判空：打桩阶段 Mockito 会以 null 实参走一遍匹配器
        when(mapper.selectForList(argThat((ReleaseQueryCondition c) -> c != null && c.includeDraft()), any(), any(), anyInt()))
                .thenReturn(new ArrayList<>(List.of(draft, published)));
        when(mapper.selectForList(argThat((ReleaseQueryCondition c) -> c != null && !c.includeDraft()), any(), any(), anyInt()))
                .thenReturn(new ArrayList<>(List.of(published)));

        PageResult<ReleaseNoteVO> result = service.list(cond);

        assertThat(result.getList().get(0).getVersion()).isEqualTo("0.4.0");
        assertThat(result.getList().get(0).isLatest()).isFalse();
        assertThat(result.getList().get(1).getVersion()).isEqualTo("0.3.10");
        assertThat(result.getList().get(1).isLatest()).isTrue();
    }

    @Test
    void list_下发Markdown原文分节与安全HTML() {
        LocalDateTime now = LocalDateTime.now();
        when(mapper.selectForList(any(), any(), any(), anyInt()))
                .thenReturn(new ArrayList<>(List.of(note(1L, "0.3.10", ReleaseStatus.PUBLISHED, now))));

        ReleaseNoteVO vo = service.list(new ReleaseQueryCondition()).getList().get(0);

        assertThat(vo.getContentMd()).isEqualTo(MD);
        assertThat(vo.getSections()).hasSize(2);
        assertThat(vo.getSections().get(0).getLabel()).isEqualTo("新增功能");
        assertThat(vo.getContentHtml()).contains("<h3 class=\"release-section-title\">新增功能</h3>");
        assertThat(vo.getStatusLabel()).isEqualTo("已发布");
    }

    @Test
    void latest_无已发布版本_返回null() {
        when(mapper.selectForList(any(), any(), any(), anyInt())).thenReturn(new ArrayList<>());

        assertThat(service.latest()).isNull();
    }

    @Test
    void latest_命中缓存_不再查库() {
        ReleaseNoteVO cached = new ReleaseNoteVO();
        cached.setId(9L);
        cached.setVersion("0.3.10");
        when(latestCache.get()).thenReturn(cached);

        assertThat(service.latest().getVersion()).isEqualTo("0.3.10");
        verify(mapper, never()).selectForList(any(), any(), any(), anyInt());
    }

    @Test
    void create_立即发布_写入PUBLISHED与发布时间并失效缓存() {
        LocalDateTime now = LocalDateTime.now();
        when(mapper.countByVersion(eq("0.3.10"), isNull())).thenReturn(0L);
        doAnswer(invocation -> {
            ReleaseNote entity = invocation.getArgument(0);
            entity.setId(9L);
            return 1;
        }).when(mapper).insertRelease(any());

        ReleaseNote inserted = note(9L, "0.3.10", ReleaseStatus.PUBLISHED, now);
        when(mapper.selectEnabledById(9L)).thenReturn(inserted);
        when(mapper.selectForList(any(), any(), any(), anyInt())).thenReturn(new ArrayList<>(List.of(inserted)));

        ReleaseNoteVO vo = service.create(request("0.3.10", true));

        ArgumentCaptor<ReleaseNote> captor = ArgumentCaptor.forClass(ReleaseNote.class);
        verify(mapper).insertRelease(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("PUBLISHED");
        assertThat(captor.getValue().getPublishTime()).isNotNull();
        assertThat(vo.getStatus()).isEqualTo("PUBLISHED");
        verify(latestCache).evict();
    }

    @Test
    void create_存草稿_状态为DRAFT且无发布时间() {
        when(mapper.countByVersion(eq("0.4.0"), isNull())).thenReturn(0L);
        doAnswer(invocation -> {
            ReleaseNote entity = invocation.getArgument(0);
            entity.setId(10L);
            return 1;
        }).when(mapper).insertRelease(any());
        when(mapper.selectEnabledById(10L)).thenReturn(note(10L, "0.4.0", ReleaseStatus.DRAFT, null));
        when(mapper.selectForList(any(), any(), any(), anyInt()))
                .thenReturn(new ArrayList<>(List.of(note(10L, "0.4.0", ReleaseStatus.DRAFT, null))));

        service.create(request("0.4.0", false));

        ArgumentCaptor<ReleaseNote> captor = ArgumentCaptor.forClass(ReleaseNote.class);
        verify(mapper).insertRelease(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("DRAFT");
        assertThat(captor.getValue().getPublishTime()).isNull();
    }

    @Test
    void create_版本号重复_抛40901() {
        when(mapper.countByVersion(eq("0.3.10"), isNull())).thenReturn(1L);

        assertThatThrownBy(() -> service.create(request("0.3.10", true)))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.VERSION_ALREADY_EXISTS);
        verify(mapper, never()).insertRelease(any());
    }

    @Test
    void create_版本号不做格式校验_接受非常规版本() {
        when(mapper.countByVersion(eq("版本一"), isNull())).thenReturn(0L);
        doAnswer(inv -> {
            ReleaseNote entity = inv.getArgument(0);
            entity.setId(11L);
            return 1;
        }).when(mapper).insertRelease(any());
        ReleaseNote inserted = note(11L, "版本一", ReleaseStatus.PUBLISHED, LocalDateTime.now());
        when(mapper.selectEnabledById(11L)).thenReturn(inserted);
        when(mapper.selectForList(any(), any(), any(), anyInt())).thenReturn(new ArrayList<>(List.of(inserted)));

        ReleaseNoteVO vo = service.create(request("版本一", true));

        // 版本号不再做格式校验，非常规值原样落库
        assertThat(vo.getVersion()).isEqualTo("版本一");
        ArgumentCaptor<ReleaseNote> captor = ArgumentCaptor.forClass(ReleaseNote.class);
        verify(mapper).insertRelease(captor.capture());
        assertThat(captor.getValue().getVersion()).isEqualTo("版本一");
    }

    @Test
    void update_修改版本号_写入version且不改写发布时间() {
        LocalDateTime publishedAt = LocalDateTime.now().minusDays(3);
        ReleaseNote existing = note(1L, "0.3.10", ReleaseStatus.PUBLISHED, publishedAt);
        when(mapper.selectEnabledById(1L)).thenReturn(existing);
        when(mapper.countByVersion(eq("0.3.11"), eq(1L))).thenReturn(0L);
        when(mapper.updateRelease(any())).thenReturn(1);

        ReleaseSaveRequest req = request("0.3.11", false);
        service.update(1L, req);

        ArgumentCaptor<ReleaseNote> captor = ArgumentCaptor.forClass(ReleaseNote.class);
        verify(mapper).updateRelease(captor.capture());
        // 版本号必须落库（曾漏写 SET version，导致改版本号静默失效）
        assertThat(captor.getValue().getVersion()).isEqualTo("0.3.11");
        // 已发布版本编辑后仍为发布态，且不走 updateStatus 重写 publish_time
        verify(mapper, never()).updateStatus(anyLong(), any(), any());
        verify(latestCache).evict();
    }

    @Test
    void publish_已发布_幂等不重复更新但失效缓存() {
        LocalDateTime now = LocalDateTime.now();
        ReleaseNote published = note(1L, "0.3.10", ReleaseStatus.PUBLISHED, now);
        when(mapper.selectEnabledById(1L)).thenReturn(published);
        when(mapper.selectForList(any(), any(), any(), anyInt())).thenReturn(new ArrayList<>(List.of(published)));

        service.publish(1L);

        verify(mapper, never()).updateStatus(anyLong(), any(), any());
        verify(latestCache).evict();
    }

    @Test
    void offline_下线版本_状态置为OFFLINE() {
        LocalDateTime now = LocalDateTime.now();
        when(mapper.selectEnabledById(1L)).thenReturn(note(1L, "0.3.10", ReleaseStatus.PUBLISHED, now));
        when(mapper.selectForList(any(), any(), any(), anyInt()))
                .thenReturn(new ArrayList<>(List.of(note(1L, "0.3.10", ReleaseStatus.OFFLINE, now))));

        service.offline(1L);

        verify(mapper).updateStatus(eq(1L), eq("OFFLINE"), any());
        verify(latestCache).evict();
    }

    @Test
    void delete_记录不存在_抛40403() {
        when(mapper.logicDeleteById(eq(1L), any())).thenReturn(0);

        assertThatThrownBy(() -> service.delete(1L))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.RELEASE_NOT_FOUND);
    }
}
