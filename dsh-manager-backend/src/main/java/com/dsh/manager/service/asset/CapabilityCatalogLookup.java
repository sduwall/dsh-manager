package com.dsh.manager.service.asset;

import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.repository.CatalogMapper;
import com.dsh.manager.repository.SkillCatalogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把工作台里的引用 id / 配方里的 pnpm 规格，反查成目录条目的能力标识。
 *
 * <p>引用关系落表时需要 {@code cap_code}、{@code entry_id} 才能按索引反查；
 * 手工输入的规格如果与目录的安装规格（忽略版本号）、能力码或引用 id 对得上，
 * 也算命中，否则记为 MANUAL（不进入引用匹配）。
 *
 * <p>目录表规模是几十行，这里直接整表读取后内存比对，不引入额外索引与缓存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CapabilityCatalogLookup {

    private final CatalogMapper pluginMapper;
    private final SkillCatalogMapper skillMapper;

    /** 命中结果：能力类型 + 能力码 + 引用 id。 */
    public record Resolved(String capType, String capCode, String entryId) {
    }

    /** 工作台：按插件 entry id 批量反查能力码，返回 entryId → capCode。 */
    public Map<String, String> pluginCapCodesByEntryIds(Collection<String> entryIds) {
        return capCodesByEntryIds(pluginMapper.selectList(null), entryIds);
    }

    /** 工作台：按技能目录名批量反查能力码，返回 entryId → capCode。 */
    public Map<String, String> skillCapCodesByEntryIds(Collection<String> entryIds) {
        return capCodesByEntryIds(skillMapper.selectList(null), entryIds);
    }

    /**
     * 按声明类型解析规格到目录条目：管控端已经把插件和技能分开维护，因此只在对应目录里找，
     * 不会把同名规格错认成另一类能力。
     */
    public Resolved resolveSpec(String capType, String spec) {
        if (!StringUtils.hasText(spec)) {
            return null;
        }
        return "SKILL".equalsIgnoreCase(capType)
                ? matchIn(skillMapper.selectList(null), "SKILL", spec)
                : matchIn(pluginMapper.selectList(null), "PLUGIN", spec);
    }

    private Resolved matchIn(List<? extends CatalogEntity> rows, String capType, String spec) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        String target = spec.trim();
        String name = packageName(target);
        // 先精确，再包名
        for (CatalogEntity e : rows) {
            if (StringUtils.hasText(e.getInstallSpec()) && target.equals(e.getInstallSpec().trim())) {
                return toResolved(capType, e);
            }
        }
        for (CatalogEntity e : rows) {
            if (!StringUtils.hasText(e.getInstallSpec())) {
                continue;
            }
            String specName = packageName(e.getInstallSpec().trim());
            if (name.equals(specName)) {
                return toResolved(capType, e);
            }
        }
        for (CatalogEntity e : rows) {
            if (StringUtils.hasText(e.getCapCode()) && target.equals(e.getCapCode().trim())) {
                return toResolved(capType, e);
            }
        }
        for (CatalogEntity e : rows) {
            if (StringUtils.hasText(e.getEntryId()) && target.equals(e.getEntryId().trim())) {
                return toResolved(capType, e);
            }
        }
        return null;
    }

    private Map<String, String> capCodesByEntryIds(List<? extends CatalogEntity> rows, Collection<String> entryIds) {
        Map<String, String> result = new LinkedHashMap<>();
        if (rows == null || entryIds == null || entryIds.isEmpty()) {
            return result;
        }
        for (CatalogEntity e : rows) {
            if (StringUtils.hasText(e.getEntryId()) && StringUtils.hasText(e.getCapCode())
                    && entryIds.contains(e.getEntryId().trim())) {
                result.putIfAbsent(e.getEntryId().trim(), e.getCapCode().trim());
            }
        }
        return result;
    }

    private static Resolved toResolved(String capType, CatalogEntity e) {
        return new Resolved(capType, e.getCapCode() == null ? "" : e.getCapCode(),
                e.getEntryId() == null ? "" : e.getEntryId());
    }

    /** 取包名（去掉 @version 后缀），兼容 scoped 包与 git 规格（无版本后缀则原样）。 */
    static String packageName(String spec) {
        String s = spec.trim();
        if (s.isEmpty()) {
            return s;
        }
        if (s.startsWith("@")) {
            int slash = s.indexOf('/');
            int at = s.indexOf('@', 1);
            return slash > 0 && at > slash ? s.substring(0, at) : s;
        }
        int at = s.indexOf('@');
        return at > 0 ? s.substring(0, at) : s;
    }
}

