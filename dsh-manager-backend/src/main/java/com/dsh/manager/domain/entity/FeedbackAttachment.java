package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/** 意见反馈截图附件元信息（文件本体落本地磁盘，DB 只记相对路径）。 */
@Data
@TableName("tbl_feedback_attachment")
public class FeedbackAttachment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long feedbackId;

    private String userId;

    private String fileName;

    private String storagePath;

    private String contentType;

    private Long fileSize;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
