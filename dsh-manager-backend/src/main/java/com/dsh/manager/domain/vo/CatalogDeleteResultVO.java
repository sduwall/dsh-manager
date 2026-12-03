package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 删除插件/技能的返回体：记录这次删除是否强制、清掉了多少引用、下线了多少在线客户端。
 *
 * <p>普通删除要求引用为空；强制删除会先把工作台里的引用条目摘掉，再删除目录，
 * 最后把正在使用这些工作台/配置的客户端强制下线。
 */
@Data
public class CatalogDeleteResultVO {

    private Long id;
    private String capCode;
    private String capType;
    /** 是否走了强制删除。 */
    private boolean forced;

    /** 被清理引用的工作台数量。 */
    private int removedWorkspaceCount;
    /** 被清理引用的配方数量。 */
    private int removedRecipeCount;
    /** 本次涉及的工作台编码（强制删除时非空）。 */
    private List<String> workspaceCodes = new ArrayList<>();
    /** 本次涉及的配方编码（强制删除时非空）。 */
    private List<String> recipeCodes = new ArrayList<>();
    /** 本次涉及的 profile（强制删除时非空）。 */
    private List<String> profileCodes = new ArrayList<>();
    /** 已在实时通道断开连接的客户端数；通道未配置时为 0。 */
    private int notifiedClientCount;
    /** 通知/断开过程中的异常说明，成功为空。 */
    private String notice;
}
