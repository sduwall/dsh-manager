package com.dsh.manager.service.catalog;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.repository.CatalogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 插件 / 技能 / Recipe 市场目录服务（C3 收尾：真·可安装市场）。
 *
 * <p>数据来自 {@code tbl_plugin_catalog}（运营可维护的静态目录），与能力分析日志解耦。
 * 列表仅返回上架(status=1)项；支持按类型 / 关键字 / 标签过滤。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogService {

    private final CatalogMapper catalogMapper;

    /** 列表：仅上架项，按更新时间倒序；可按 type / keyword / tag 过滤。 */
    public List<CatalogVO> list(String type, String keyword, String tag) {
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("status", 1);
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
        return catalogMapper.selectList(qw).stream()
                .map(CatalogVO::from)
                .collect(Collectors.toList());
    }

    /** 详情：按 id 或 capCode 查，仅返回上架项；命中返回，未命中返回 null（由 Controller 转 1001）。 */
    public CatalogVO detail(Long id, String capCode) {
        CatalogEntity e = null;
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("status", 1);
        if (id != null) {
            qw.eq("id", id);
            e = catalogMapper.selectOne(qw);
        } else if (StringUtils.hasText(capCode)) {
            qw.eq("cap_code", capCode);
            e = catalogMapper.selectOne(qw);
        }
        return CatalogVO.from(e);
    }
}
