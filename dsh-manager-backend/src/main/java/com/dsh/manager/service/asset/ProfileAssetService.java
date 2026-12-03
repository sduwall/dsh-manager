package com.dsh.manager.service.asset;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.repository.ProfileAssetMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作台 / 配方的插件与技能引用（{@code tbl_profile_asset}）读写入口。
 *
 * <p>一次归属（一个工作台或一个配方）的所有条目按 {@code sort_order} 排序；
 * 写入统一走"整组替换"（删旧行 + 插新行），但每行是独立记录，
 * 增删一条不再需要重写整段 JSON。
 */
@Service
@RequiredArgsConstructor
public class ProfileAssetService {

    private final ProfileAssetMapper mapper;

    /** 批量读取并按归属分组；同一归属内按 sort_order、id 升序。 */
    public Map<Long, List<ProfileAsset>> grouped(String ownerType, Collection<Long> ownerIds) {
        if (ownerIds == null || ownerIds.isEmpty()) {
            return Collections.emptyMap();
        }
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.eq("owner_type", ownerType)
                .in("owner_id", ownerIds)
                .orderByAsc("sort_order")
                .orderByAsc("id");
        List<ProfileAsset> rows = mapper.selectList(qw);
        Map<Long, List<ProfileAsset>> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (ProfileAsset row : rows) {
            result.computeIfAbsent(row.getOwnerId(), k -> new ArrayList<>()).add(row);
        }
        return result;
    }

    /** 单个归属的全部条目。 */
    public List<ProfileAsset> list(String ownerType, Long ownerId) {
        return new ArrayList<>(grouped(ownerType, List.of(ownerId)).getOrDefault(ownerId, List.of()));
    }

    /** 单个归属下发给客户端的值列表（spec 去重，保持顺序）。 */
    public List<String> specs(String ownerType, Long ownerId) {
        List<String> result = new ArrayList<>();
        for (ProfileAsset a : list(ownerType, ownerId)) {
            if (StringUtils.hasText(a.getSpec()) && !result.contains(a.getSpec())) {
                result.add(a.getSpec());
            }
        }
        return result;
    }

    /** 整组替换：先删旧行，再按顺序插入；source/空值统一整理在这里。 */
    public void replace(String ownerType, Long ownerId, List<ProfileAsset> assets) {
        deleteByOwner(ownerType, ownerId);
        if (assets == null || assets.isEmpty()) {
            return;
        }
        int order = 0;
        Set<String> dedupe = new LinkedHashSet<>();
        for (ProfileAsset a : assets) {
            if (a == null || !StringUtils.hasText(a.getSpec())) {
                continue;
            }
            String key = a.getCapType() + "|" + a.getSpec().trim();
            if (!dedupe.add(key)) {
                continue;
            }
            a.setId(null);
            a.setOwnerType(ownerType);
            a.setOwnerId(ownerId);
            a.setSpec(a.getSpec().trim());
            a.setCapType(a.getCapType() == null ? "" : a.getCapType());
            a.setCapCode(a.getCapCode() == null ? "" : a.getCapCode());
            a.setEntryId(a.getEntryId() == null ? "" : a.getEntryId());
            a.setSource(StringUtils.hasText(a.getSource()) ? a.getSource() : ProfileAsset.SOURCE_MANUAL);
            a.setSortOrder(order++);
            a.setCreateTime(LocalDateTime.now());
            a.setUpdateTime(LocalDateTime.now());
            mapper.insert(a);
        }
    }

    /** 删除某个归属的全部条目（工作台/配方删除时调用）。 */
    public void deleteByOwner(String ownerType, Long ownerId) {
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.eq("owner_type", ownerType).eq("owner_id", ownerId);
        mapper.delete(qw);
    }

    /** 按目录标识查找引用行（能力码或引用 id 命中，限定能力类型避免两表同名串味）。 */
    public List<ProfileAsset> findByCap(String capType, Collection<String> capCodes,
                                       Collection<String> entryIds) {
        if (!StringUtils.hasText(capType) || (isEmpty(capCodes) && isEmpty(entryIds))) {
            return List.of();
        }
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.eq("cap_type", capType);
        qw.and(w -> {
            boolean first = true;
            if (!isEmpty(capCodes)) {
                w.in("cap_code", capCodes);
                first = false;
            }
            if (!isEmpty(entryIds)) {
                if (!first) {
                    w.or();
                }
                w.in("entry_id", entryIds);
            }
        });
        qw.orderByAsc("owner_type").orderByAsc("owner_id").orderByAsc("sort_order");
        List<ProfileAsset> rows = mapper.selectList(qw);
        return rows == null ? List.of() : rows;
    }

    /** 某类归属下"未命中目录"的手工行（{@code cap_type} 为空串），用于兜底比对包规格。 */
    public List<ProfileAsset> listManual(String ownerType) {
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.eq("owner_type", ownerType).eq("cap_type", "");
        List<ProfileAsset> rows = mapper.selectList(qw);
        return rows == null ? List.of() : rows;
    }

    /** 某类归属下"有该类能力引用行"的归属 id 集合（判断是否空白名单 = 不裁剪）。 */
    public Set<Long> ownersHavingCap(String ownerType, String capType) {
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.select("owner_id").eq("owner_type", ownerType).eq("cap_type", capType);
        List<ProfileAsset> rows = mapper.selectList(qw);
        Set<Long> result = new LinkedHashSet<>();
        if (rows != null) {
            for (ProfileAsset row : rows) {
                if (row.getOwnerId() != null) {
                    result.add(row.getOwnerId());
                }
            }
        }
        return result;
    }

    /** 强制删除时摘掉命中的引用行，返回清理条数。 */
    public int deleteByCap(String capType, Collection<String> capCodes, Collection<String> entryIds) {
        if (!StringUtils.hasText(capType) || (isEmpty(capCodes) && isEmpty(entryIds))) {
            return 0;
        }
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.eq("cap_type", capType);
        qw.and(w -> {
            boolean first = true;
            if (!isEmpty(capCodes)) {
                w.in("cap_code", capCodes);
                first = false;
            }
            if (!isEmpty(entryIds)) {
                if (!first) {
                    w.or();
                }
                w.in("entry_id", entryIds);
            }
        });
        return mapper.delete(qw);
    }

    /** 强制删除兜底：按原始规格删除手工行（{@code cap_type} 为空串时按 spec 精确匹配）。 */
    public int deleteBySpecs(String ownerType, Collection<String> specs) {
        if (isEmpty(specs)) {
            return 0;
        }
        QueryWrapper<ProfileAsset> qw = new QueryWrapper<>();
        qw.eq("owner_type", ownerType).eq("cap_type", "").in("spec", specs);
        return mapper.delete(qw);
    }

    private static boolean isEmpty(Collection<String> values) {
        return values == null || values.isEmpty();
    }
}
