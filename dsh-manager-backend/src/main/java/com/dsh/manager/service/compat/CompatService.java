package com.dsh.manager.service.compat;

import com.dsh.manager.common.DshVersionRange;
import com.dsh.manager.domain.dto.CompatCheckRequest;
import com.dsh.manager.domain.vo.CompatCheckVO;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 配置期兼容性预检：判断「工作台/配方声明的 dsh 版本区间」与「它引用的插件/技能要求的区间」
 * 是否相交，可选再判断客户端当前运行时版本是否落在区间内。
 *
 * <p>为什么放在配置期：客户端真正 install 时 dsh 只会给一句
 * {@code installation rejected: incompatible with dsh 0.2.2-rc.5}，运营到那时才发现配错，
 * 成本高且已经下发。这里把结论前移到保存表单，冲突当场可见。
 *
 * <p>判定口径：
 * <ul>
 *   <li>目标区间为 {@code *} —— 视为未声明，不算冲突，但给出提示（放宽口径避免误报）；</li>
 *   <li>条目区间为 {@code *} —— 该条目不限版本，永远兼容；</li>
 *   <li>两个区间交集为空 —— 冲突，并给出各自区间；</li>
 *   <li>{@code dshVersion} 不在目标区间内 —— {@code runtimeAccepted=false}，单独回显。</li>
 * </ul>
 */
@Service
public class CompatService {

    public CompatCheckVO check(CompatCheckRequest req) {
        CompatCheckVO vo = new CompatCheckVO();
        DshVersionRange target = DshVersionRange.parseLenient(req.getDshVersionRange());
        vo.setEffectiveRange(target.toString());

        String dshVersion = req.getDshVersion() == null ? "" : req.getDshVersion().trim();
        if (!dshVersion.isEmpty()) {
            vo.setRuntimeAccepted(target.accepts(dshVersion));
            if (!target.accepts(dshVersion)) {
                vo.getNotices().add("客户端 dsh " + dshVersion + " 不在该条目的适用区间 " + target + " 内");
            }
        }
        if (target.isAny()) {
            vo.getNotices().add("未声明适用 dsh 版本区间（*），无法据此判断兼容性");
        }

        List<CompatCheckRequest.Item> items = req.getItems();
        if (items != null) {
            for (CompatCheckRequest.Item item : items) {
                if (item == null) {
                    continue;
                }
                String name = item.getName() == null ? "" : item.getName().trim();
                DshVersionRange itemRange = DshVersionRange.parseLenient(item.getDshVersionRange());
                if (itemRange.isAny()) {
                    if (!name.isEmpty()) {
                        vo.getNotices().add(name + " 未声明 dsh 版本区间");
                    }
                    continue;
                }
                if (target.isAny()) {
                    // 目标没声明 → 不做冲突判定（会把所有限定版本的条目都判红，误报太多）。
                    continue;
                }
                DshVersionRange overlap = target.intersection(itemRange);
                if (overlap == null) {
                    CompatCheckVO.Conflict conflict = new CompatCheckVO.Conflict();
                    conflict.setName(name);
                    conflict.setCapType(item.getCapType());
                    conflict.setItemRange(itemRange.toString());
                    conflict.setTargetRange(target.toString());
                    conflict.setReason(name + " 要求 dsh " + itemRange
                            + "，与适用区间 " + target + " 无交集");
                    vo.getConflicts().add(conflict);
                }
            }
        }
        vo.setCompatible(vo.getConflicts().isEmpty());
        return vo;
    }
}
