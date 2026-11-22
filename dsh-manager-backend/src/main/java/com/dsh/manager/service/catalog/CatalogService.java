package com.dsh.manager.service.catalog;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.AccessRule;
import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.service.plugin.CatalogStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 插件 / 技能 / Recipe 市场目录服务（C3 收尾：真·可安装市场）。
 *
 * <p>V23 起目录按类型分表：PLUGIN 走插件表，SKILL/RECIPE 走技能表。
 * 列表按 type 选表；未传 type 时按两种类型分别查询并合并（客户端只传 type，此处仅兼容兜底）。
 * 数据仍来自运营维护的静态目录，与能力分析日志解耦。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogService {

    private final CatalogStore catalogStore;

    /** 列表：仅上架项，按更新时间倒序；按 type 选表。客户端调用，不做访问条件过滤。 */
    public List<CatalogVO> list(String type, String keyword, String tag) {
        return list(type, keyword, tag, null);
    }

    /**
     * 带访问条件过滤的列表（客户端市场入口）。
     * ctx 为 null 时不按条件过滤（兼容管理端 / 旧调用）。
     */
    public List<CatalogVO> list(String type, String keyword, String tag, ClientAccessContext ctx) {
        if (StringUtils.hasText(type)) {
            return listFrom(type, keyword, tag, ctx);
        }
        // 未指定 type：分表各自查再合并（不 union SQL，避免跨表 union 的复杂度）。
        List<CatalogVO> all = new java.util.ArrayList<>(listFrom("PLUGIN", keyword, tag, ctx));
        all.addAll(listFrom("SKILL", keyword, tag, ctx));
        return all;
    }

    private List<CatalogVO> listFrom(String type, String keyword, String tag) {
        return listFrom(type, keyword, tag, null);
    }

    private List<CatalogVO> listFrom(String type, String keyword, String tag, ClientAccessContext ctx) {
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("status", 1);
        // 分表后表内可能混有 SKILL/RECIPE（技能表），保留 cap_type 过滤以精确区分。
        if (StringUtils.hasText(type)) {
            qw.eq("cap_type", type.toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            qw.and(w -> w.like("name", keyword).or().like("description", keyword));
        }
        if (StringUtils.hasText(tag)) {
            qw.like("tags", tag);
        }
        qw.orderByDesc("update_time");
        return catalogStore.selectList(type, qw).stream()
                .filter(e -> allowed(e, ctx))
                .map(CatalogVO::from)
                .collect(Collectors.toList());
    }

    /** 访问条件过滤：ctx 为 null（管理端/旧调用）时不过滤；否则按 rule 判定。 */
    private boolean allowed(CatalogEntity e, ClientAccessContext ctx) {
        if (ctx == null) {
            return true;
        }
        return AccessRule.parse(e.getAccessRule()).matches(ctx);
    }

    /**
     * 详情：按 id 或 capCode 查，仅返回上架项。客户端未传 type 时按插件表优先、
     * 技能表兜底查找（同名时优先插件，与客户端 tab 展示顺序一致）。
     */
    public CatalogVO detail(Long id, String capCode) {
        return detail(id, capCode, null);
    }

    /** 带访问条件过滤的详情（客户端入口）；ctx=null 时不过滤。 */
    public CatalogVO detail(Long id, String capCode, ClientAccessContext ctx) {
        return detailFrom("PLUGIN", id, capCode, true, ctx);
    }

    /** 指定类型的详情（管理端 / 明确类型的调用方使用）。 */
    public CatalogVO detail(String type, Long id, String capCode) {
        return detail(type, id, capCode, null);
    }

    /** 指定类型 + 访问条件过滤的详情。 */
    public CatalogVO detail(String type, Long id, String capCode, ClientAccessContext ctx) {
        CatalogVO vo = detailFrom(type, id, capCode, false, ctx);
        if (vo == null && !"PLUGIN".equalsIgnoreCase(type)) {
            vo = detailFrom("PLUGIN", id, capCode, false, ctx);
        }
        return vo;
    }

    private CatalogVO detailFrom(String type, Long id, String capCode, boolean fallback) {
        return detailFrom(type, id, capCode, fallback, null);
    }

    private CatalogVO detailFrom(String type, Long id, String capCode, boolean fallback, ClientAccessContext ctx) {
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("status", 1);
        CatalogEntity e = null;
        if (id != null) {
            qw.eq("id", id);
            e = catalogStore.selectOne(type, qw);
        } else if (StringUtils.hasText(capCode)) {
            qw.eq("cap_code", capCode);
            e = catalogStore.selectOne(type, qw);
        }
        if (e == null && fallback) {
            QueryWrapper<CatalogEntity> qw2 = new QueryWrapper<>();
            qw2.eq("status", 1);
            if (id != null) qw2.eq("id", id);
            else if (StringUtils.hasText(capCode)) qw2.eq("cap_code", capCode);
            e = catalogStore.selectOne("SKILL", qw2);
        }
        // 访问条件不满足时按「未找到」处理，避免暴露无权限条目。
        if (e != null && !allowed(e, ctx)) {
            return null;
        }
        return CatalogVO.from(e);
    }
}
