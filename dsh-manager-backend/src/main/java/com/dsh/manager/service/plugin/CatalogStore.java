package com.dsh.manager.service.plugin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.entity.SkillCatalogEntity;
import com.dsh.manager.repository.CatalogMapper;
import com.dsh.manager.repository.SkillCatalogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 市场目录双表路由（V23）：PLUGIN 走 {@code tbl_plugin_catalog}，SKILL/RECIPE 走 {@code tbl_skill_catalog}。
 *
 * <p>拆表后 cap_code 只在各自表内唯一，插件与技能可同名同版本。所有按 capCode 定位的操作
 * 都必须显式携带 capType，由本类路由，避免 ThreadLocal 隐式状态导致的串表风险。
 * 两表结构完全一致，QueryWrapper 用字符串列名，可安全复用。
 */
@Service
@RequiredArgsConstructor
public class CatalogStore {

    private final CatalogMapper pluginMapper;
    private final SkillCatalogMapper skillMapper;

    /** SKILL 与 RECIPE 都归入技能表；其余（含 null）按插件表处理。 */
    public static boolean isSkill(String capType) {
        return capType != null
                && ("SKILL".equalsIgnoreCase(capType) || "RECIPE".equalsIgnoreCase(capType));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private BaseMapper mapper(String capType) {
        return isSkill(capType) ? skillMapper : pluginMapper;
    }

    /** 入参统一为基类实体，按目标表转成对应子类，避免 Mapper 泛型不匹配。 */
    private CatalogEntity toTableEntity(CatalogEntity src, boolean skill) {
        if (skill) {
            if (src instanceof SkillCatalogEntity) return src;
            SkillCatalogEntity e = new SkillCatalogEntity();
            BeanUtils.copyProperties(src, e);
            return e;
        }
        if (src != null && src.getClass() == CatalogEntity.class) return src;
        CatalogEntity e = new CatalogEntity();
        BeanUtils.copyProperties(src, e);
        return e;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public CatalogEntity selectOne(String capType, QueryWrapper<CatalogEntity> qw) {
        return (CatalogEntity) mapper(capType).selectOne(qw);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public CatalogEntity selectById(String capType, Long id) {
        return (CatalogEntity) mapper(capType).selectById(id);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public List<CatalogEntity> selectList(String capType, QueryWrapper<CatalogEntity> qw) {
        return ((List<?>) mapper(capType).selectList(qw)).stream()
                .map(o -> (CatalogEntity) o)
                .collect(Collectors.toList());
    }

    public void insert(String capType, CatalogEntity entity) {
        boolean skill = isSkill(capType);
        CatalogEntity target = toTableEntity(entity, skill);
        if (skill) {
            skillMapper.insert((SkillCatalogEntity) target);
        } else {
            pluginMapper.insert((CatalogEntity) target);
        }
    }

    public void updateById(String capType, CatalogEntity entity) {
        boolean skill = isSkill(capType);
        CatalogEntity target = toTableEntity(entity, skill);
        if (skill) {
            skillMapper.updateById((SkillCatalogEntity) target);
        } else {
            pluginMapper.updateById((CatalogEntity) target);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void deleteById(String capType, Long id) {
        mapper(capType).deleteById(id);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void delete(String capType, QueryWrapper<CatalogEntity> qw) {
        mapper(capType).delete(qw);
    }
}
