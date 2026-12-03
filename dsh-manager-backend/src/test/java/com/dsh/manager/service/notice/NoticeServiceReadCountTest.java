package com.dsh.manager.service.notice;

import com.dsh.manager.domain.dto.NoticeQueryCondition;
import com.dsh.manager.domain.entity.Notice;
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

        NoticeService service = new NoticeService(noticeMapper, readMapper, mock(CentrifugoService.class));
        NoticeVO vo = service.page(new NoticeQueryCondition()).getList().get(0);

        assertEquals(3L, vo.getReadCountConsole(), "管控端按账号去重，单位是人");
        assertEquals(5L, vo.getReadCountClient(), "客户端按 clientId 去重，单位是台");
        assertEquals(8L, vo.getReadCount(), "总数只是两者之和，不能拿它当人数");
    }
}
