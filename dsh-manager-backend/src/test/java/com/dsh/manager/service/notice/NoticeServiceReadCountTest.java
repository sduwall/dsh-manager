package com.dsh.manager.service.notice;

import com.dsh.manager.domain.dto.NoticeQueryCondition;
import com.dsh.manager.domain.entity.Notice;
import com.dsh.manager.domain.vo.NoticeReadersVO;
import com.dsh.manager.domain.vo.NoticeVO;
import com.dsh.manager.repository.NoticeMapper;
import com.dsh.manager.repository.NoticeReadMapper;
import com.dsh.manager.service.push.CentrifugoService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 管理端「已读」口径：管控端人数与客户端台数必须分开算。
 *
 * <p>原来两者混在一个 COUNT(*)，列表上的数字既不是人数也不是台数，
 * 一个人在多台机器看过还会重复计数，运营没法判断公告有没有真正触达。
 */
class NoticeServiceReadCountTest {

    @Test
    void readCountsSplitConsolePeopleAndClientDevices() {
        NoticeMapper noticeMapper = mock(NoticeMapper.class);
        NoticeReadMapper readMapper = mock(NoticeReadMapper.class);

        Notice n = new Notice();
        n.setId(7L);
        n.setTitle("版本修正");
        n.setContent("正文");
        n.setCategory("SYSTEM");
        n.setLevel("INFO");
        n.setTargetType("ALL");
        n.setTargetKey("");
        n.setCreateTime(LocalDateTime.now());

        when(noticeMapper.selectCount(any())).thenReturn(1L);
        when(noticeMapper.selectList(any())).thenReturn(List.of(n));
        // 管控端 3 个账号看过，客户端 5 台设备看过
        when(noticeMapper.countReads(any())).thenReturn(List.of(
                Map.of("noticeId", 7L, "consoleCnt", 3L, "clientCnt", 5L)));

        NoticeService service = new NoticeService(noticeMapper, readMapper, mock(CentrifugoService.class),
                mock(com.dsh.manager.repository.UserGroupMapper.class),
                mock(com.dsh.manager.repository.UserGroupMemberMapper.class),
                mock(com.dsh.manager.repository.ClientSessionReportMapper.class));
        NoticeVO vo = service.page(new NoticeQueryCondition()).getList().get(0);

        assertEquals(3L, vo.getReadCountConsole(), "管控端按账号去重，单位是人");
        assertEquals(5L, vo.getReadCountClient(), "客户端按 clientId 去重，单位是台");
        assertEquals(8L, vo.getReadCount(), "总数只是两者之和，不能拿它当人数");
    }

    @Test
    void readersDetailMapsAccountsAndDevices() {
        NoticeMapper noticeMapper = mock(NoticeMapper.class);
        NoticeReadMapper readMapper = mock(NoticeReadMapper.class);

        Notice n = new Notice();
        n.setId(9L);
        n.setTitle("证书更新通知");
        when(noticeMapper.selectById(9L)).thenReturn(n);

        // 驱动可能回 Timestamp，这里刻意用 Timestamp 验证转换
        java.sql.Timestamp readAt = java.sql.Timestamp.valueOf("2026-12-03 10:00:00");
        when(readMapper.listConsoleReaders(9L)).thenReturn(List.of(
                Map.of("reader", "u-1", "username", "zhangsan", "displayName", "张三", "readTime", readAt)));
        when(readMapper.listClientReaders(9L)).thenReturn(List.of(
                Map.of("reader", "AA:BB:CC:DD:EE:FF", "readTime", readAt,
                        "userName", "李四", "department", "运维部", "ip", "10.0.0.8",
                        "dshStatus", "ONLINE", "lastHeartbeatTime", readAt)));

        NoticeReadersVO vo = new NoticeService(noticeMapper, readMapper, mock(CentrifugoService.class),
                mock(com.dsh.manager.repository.UserGroupMapper.class),
                mock(com.dsh.manager.repository.UserGroupMemberMapper.class),
                mock(com.dsh.manager.repository.ClientSessionReportMapper.class))
                .readers(9L);

        assertEquals(1, vo.getConsoleTotal());
        assertEquals("张三", vo.getConsoleReaders().get(0).getDisplayName());
        assertEquals("zhangsan", vo.getConsoleReaders().get(0).getUsername());
        assertEquals(1, vo.getClientTotal());
        assertEquals("李四", vo.getClientReaders().get(0).getUserName());
        assertEquals("运维部", vo.getClientReaders().get(0).getDepartment());
        assertEquals("ONLINE", vo.getClientReaders().get(0).getDshStatus());
        assertNotNull(vo.getClientReaders().get(0).getReadTime());
    }
}
