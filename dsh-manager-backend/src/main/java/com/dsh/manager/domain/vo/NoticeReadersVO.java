package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 某条通知的已读明细：到底「哪些人 / 哪些设备」读过。
 *
 * <p>列表上的「3 人 / 5 台」只是计数，运营判断公告有没有真的触达时，
 * 还需要看到具体账号、客户端对应的使用者与部门。
 */
@Data
public class NoticeReadersVO {

    private Long noticeId;

    private String title;

    private long consoleTotal;

    private long clientTotal;

    /** 管控端读者：账号维度，带显示名。 */
    private List<ConsoleReader> consoleReaders = new ArrayList<>();

    /** 客户端读者：设备维度，尽量补上使用该设备的账号与部门。 */
    private List<ClientReader> clientReaders = new ArrayList<>();

    @Data
    public static class ConsoleReader {
        /** OIDC sub。 */
        private String reader;
        private String username;
        private String displayName;
        private LocalDateTime readTime;
    }

    @Data
    public static class ClientReader {
        /** clientId（MAC 优先）。 */
        private String reader;
        private LocalDateTime readTime;
        /** 该设备最近一次会话上报的账号，可能为空（未登录 / 未上报）。 */
        private String userName;
        private String department;
        private String ip;
        /** ONLINE / OFFLINE，来自最近一次会话上报。 */
        private String dshStatus;
        private LocalDateTime lastHeartbeatTime;
    }
}
