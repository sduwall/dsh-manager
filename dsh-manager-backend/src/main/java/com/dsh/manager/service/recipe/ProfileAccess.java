package com.dsh.manager.service.recipe;

import java.util.Collections;
import java.util.Set;

/**
 * 当前身份在「profile 维度」上的有效权限（由该 profile 下的工作台授权推导而来）。
 *
 * <p>键同时接受 {@code profile_code} 与 {@code workspace_code}：
 * 配方的「建议 Profile」历史上实际填的是工作台码（如 {@code wall-web}），
 * 而工作台又归属一个 profile（如 {@code wall}）——两种写法都要能命中，否则继承会静默失效。
 *
 * <p>{@code manageSuper / useSuper} 是全局超权（{@code recipe:manage} / {@code recipe:use} / ADMIN），
 * 命中后不再看 key 集合。
 */
public final class ProfileAccess {

    private final boolean manageSuper;
    private final boolean useSuper;
    private final Set<String> manageKeys;
    private final Set<String> useKeys;

    private ProfileAccess(boolean manageSuper, boolean useSuper, Set<String> manageKeys, Set<String> useKeys) {
        this.manageSuper = manageSuper;
        this.useSuper = useSuper;
        this.manageKeys = manageKeys == null ? Collections.emptySet() : Set.copyOf(manageKeys);
        this.useKeys = useKeys == null ? Collections.emptySet() : Set.copyOf(useKeys);
    }

    public static ProfileAccess of(boolean manageSuper, boolean useSuper, Set<String> manageKeys, Set<String> useKeys) {
        return new ProfileAccess(manageSuper, useSuper, manageKeys, useKeys);
    }

    /** 无任何 profile 权限：普通用户、未登录或身份缺失时使用。 */
    public static ProfileAccess none() {
        return new ProfileAccess(false, false, Set.of(), Set.of());
    }

    public boolean isManageSuper() {
        return manageSuper;
    }

    public boolean isUseSuper() {
        return useSuper;
    }

    /** 该 profile 键上是否可管理（管理隐含使用）。 */
    public boolean canManage(String profileKey) {
        if (manageSuper) {
            return true;
        }
        return profileKey != null && manageKeys.contains(profileKey.trim());
    }

    /** 该 profile 键上是否可使用。 */
    public boolean canUse(String profileKey) {
        if (manageSuper || useSuper) {
            return true;
        }
        return profileKey != null && (useKeys.contains(profileKey.trim()) || manageKeys.contains(profileKey.trim()));
    }

    /** 是否在任意 profile 上有管理权（新建配方时判断「能不能给授权」用）。 */
    public boolean anyManage() {
        return manageSuper || !manageKeys.isEmpty();
    }

    @Override
    public String toString() {
        return "ProfileAccess{manageSuper=" + manageSuper + ", useSuper=" + useSuper
                + ", manageKeys=" + manageKeys + ", useKeys=" + useKeys + '}';
    }
}
