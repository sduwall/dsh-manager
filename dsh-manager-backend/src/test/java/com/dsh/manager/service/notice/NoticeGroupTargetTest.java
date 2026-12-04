package com.dsh.manager.service.notice;

import com.dsh.manager.domain.dto.NoticeCreateRequest;
import com.dsh.manager.domain.entity.Notice;
import com.dsh.manager.domain.entity.UserGroup;
import com.dsh.manager.domain.vo.NoticeVO;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.ClientSessionReportMapper;
import com.dsh.manager.repository.NoticeMapper;
import com.dsh.manager.repository.NoticeReadMapper;
import com.dsh.manager.repository.UserGroupMapper;
import com.dsh.manager.repository.UserGroupMemberMapper;
import com.dsh.manager.service.push.CentrifugoService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 分组通知：一个组发一条，组内成员的管控端账号和客户端设备都要收到。
 *
 * <p>这里锁两件事：① 组码必须真实存在，否则发布时静默丢通知；
 * ② 推送要同时展开成员的账号频道和他们的设备频道，缺一边就会出现
 * 「管控端收到了、客户端没收到」这种半送达。
 */
class NoticeGroupTargetTest {

    private static final String GROUP_CODE = "ops";

    private NoticeService service(NoticeMapper noticeMapper, NoticeReadMapper readMapper,
                                  CentrifugoService centrifugo, UserGroupMapper groupMapper,
                                  UserGroupMemberMapper memberMapper, ClientSessionReportMapper reportMapper) {
        return new NoticeService(noticeMapper, readMapper, centrifugo, groupMapper, memberMapper, reportMapper);
    }

    @Test
    void createRejectsUnknownGroupCode() {
        NoticeMapper noticeMapper = mock(NoticeMapper.class);
        UserGroupMapper groupMapper = mock(UserGroupMapper.class);
        when(groupMapper.selectByCode("ghost")).thenReturn(null);

        NoticeCreateRequest req = new NoticeCreateRequest();
        req.setTitle("运维值班调整");
        req.setTargetType("GROUP");
        req.setTargetKey("ghost");

        NoticeService svc = service(noticeMapper, mock(NoticeReadMapper.class), mock(CentrifugoService.class),
                groupMapper, mock(UserGroupMemberMapper.class), mock(ClientSessionReportMapper.class));

        ParamValidateException ex = assertThrows(ParamValidateException.class, () -> svc.create(req, null));
        assertEquals("分组不存在：ghost", ex.getMessage());
        verify(noticeMapper, never()).insert(any(Notice.class));
    }

    @Test
    void createPublishesToMemberAccountsAndTheirDevices() {
        NoticeMapper noticeMapper = mock(NoticeMapper.class);
        CentrifugoService centrifugo = mock(CentrifugoService.class);
        UserGroupMapper groupMapper = mock(UserGroupMapper.class);
        UserGroupMemberMapper memberMapper = mock(UserGroupMemberMapper.class);
        ClientSessionReportMapper reportMapper = mock(ClientSessionReportMapper.class);

        when(groupMapper.selectByCode(GROUP_CODE)).thenReturn(new UserGroup());
        when(memberMapper.listSubsByGroupCode(GROUP_CODE)).thenReturn(List.of("u-1", "u-2"));
        when(reportMapper.listClientIdsBySubs(List.of("u-1", "u-2")))
                .thenReturn(List.of("AA:BB:CC:DD:EE:01"));

        NoticeCreateRequest req = new NoticeCreateRequest();
        req.setTitle("机房断电演练");
        req.setTargetType("group"); // 小写也要能收
        req.setTargetKey(" ops ");  // 前后空格要被 trim

        NoticeService svc = service(noticeMapper, mock(NoticeReadMapper.class), centrifugo,
                groupMapper, memberMapper, reportMapper);

        NoticeVO vo = svc.create(req, null);

        assertEquals("GROUP", vo.getTargetType());
        assertEquals(GROUP_CODE, vo.getTargetKey(), "组码要 trim 后落库");
        assertEquals(2, vo.getPushUserCount(), "投递口径：组内 2 个账号");
        assertEquals(1, vo.getPushClientCount(), "投递口径：这些账号名下有 1 台设备");

        ArgumentCaptor<String> channels = ArgumentCaptor.forClass(String.class);
        verify(centrifugo, org.mockito.Mockito.times(3)).publish(channels.capture(), any());
        assertEquals(List.of(
                        CentrifugoService.noticeUserChannel("u-1"),
                        CentrifugoService.noticeUserChannel("u-2"),
                        CentrifugoService.noticeClientChannel("AA:BB:CC:DD:EE:01")),
                channels.getAllValues(),
                "两个组员各一条账号频道，加上他们的设备频道");
        verify(reportMapper).listClientIdsBySubs(eq(List.of("u-1", "u-2")));
    }

    @Test
    void emptyGroupStillStoresNoticeButPushesNothing() {
        NoticeMapper noticeMapper = mock(NoticeMapper.class);
        CentrifugoService centrifugo = mock(CentrifugoService.class);
        UserGroupMapper groupMapper = mock(UserGroupMapper.class);
        UserGroupMemberMapper memberMapper = mock(UserGroupMemberMapper.class);

        when(groupMapper.selectByCode(GROUP_CODE)).thenReturn(new UserGroup());
        when(memberMapper.listSubsByGroupCode(GROUP_CODE)).thenReturn(List.of());

        NoticeCreateRequest req = new NoticeCreateRequest();
        req.setTitle("空组公告");
        req.setTargetType("GROUP");
        req.setTargetKey(GROUP_CODE);

        com.dsh.manager.domain.vo.NoticeVO vo = service(noticeMapper, mock(NoticeReadMapper.class), centrifugo,
                groupMapper, memberMapper, mock(ClientSessionReportMapper.class)).create(req, null);

        verify(noticeMapper).insert(any(Notice.class));
        assertEquals(0, vo.getPushUserCount(), "空组：0 个账号");
        assertEquals(0, vo.getPushClientCount(), "空组：0 台设备");
        verify(centrifugo, never()).publish(any(), any());
    }
}
