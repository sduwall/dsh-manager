package com.dsh.manager.service.plugin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.PluginPackage;
import com.dsh.manager.domain.entity.SkillPackageEntity;
import com.dsh.manager.repository.PluginPackageMapper;
import com.dsh.manager.repository.SkillPackageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 包元数据双表路由（V23）：PLUGIN 走 {@code tbl_plugin_package}，SKILL/RECIPE 走 {@code tbl_skill_package}。
 *
 * <p>所有按 capCode 定位的包操作都显式携带 capType，由本类路由。两表结构一致，
 * 查询条件用字符串列名，可安全复用。落盘目录早已按 capType 分层，与拆表方向一致。
 */
@Service
@RequiredArgsConstructor
public class PackageStore {

    private final PluginPackageMapper pluginMapper;
    private final SkillPackageMapper skillMapper;

    @SuppressWarnings({"rawtypes", "unchecked"})
    private BaseMapper mapper(String capType) {
        return CatalogStore.isSkill(capType) ? skillMapper : pluginMapper;
    }

    private PluginPackage toTableEntity(PluginPackage src, boolean skill) {
        if (skill) {
            if (src instanceof SkillPackageEntity) return src;
            SkillPackageEntity e = new SkillPackageEntity();
            BeanUtils.copyProperties(src, e);
            return e;
        }
        if (src != null && src.getClass() == PluginPackage.class) return src;
        PluginPackage e = new PluginPackage();
        BeanUtils.copyProperties(src, e);
        return e;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public PluginPackage selectOne(String capType, QueryWrapper<PluginPackage> qw) {
        return (PluginPackage) mapper(capType).selectOne(qw);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public List<PluginPackage> selectList(String capType, QueryWrapper<PluginPackage> qw) {
        return ((List<?>) mapper(capType).selectList(qw)).stream()
                .map(o -> (PluginPackage) o)
                .collect(Collectors.toList());
    }

    public void insert(String capType, PluginPackage entity) {
        boolean skill = CatalogStore.isSkill(capType);
        PluginPackage target = toTableEntity(entity, skill);
        if (skill) {
            skillMapper.insert((SkillPackageEntity) target);
        } else {
            pluginMapper.insert((PluginPackage) target);
        }
    }

    public void updateById(String capType, PluginPackage entity) {
        boolean skill = CatalogStore.isSkill(capType);
        PluginPackage target = toTableEntity(entity, skill);
        if (skill) {
            skillMapper.updateById((SkillPackageEntity) target);
        } else {
            pluginMapper.updateById((PluginPackage) target);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public void delete(String capType, QueryWrapper<PluginPackage> qw) {
        mapper(capType).delete(qw);
    }
}
