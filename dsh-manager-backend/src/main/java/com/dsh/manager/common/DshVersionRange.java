package com.dsh.manager.common;

import java.util.ArrayList;
import java.util.List;

/**
 * dsh 版本区间表达式（管控端「兼容性预检」用）。
 *
 * <p>为什么不引入 semver 依赖：这里只需要「能不能接受某个版本」和「两个区间有没有交集」两件事，
 * 而管控端要在保存表单时就给出结论（不能等客户端 install 才被 dsh 的
 * {@code installation rejected: incompatible with dsh x.y.z} 拒掉），所以自带一份极简实现，
 * 语义对齐 npm semver 的常用子集：
 *
 * <ul>
 *   <li>{@code *} / 空串 —— 不限制；</li>
 *   <li>{@code >=0.2.0-rc.2 <0.3.0} —— 空格或逗号分隔的比较式，全部满足才算命中；</li>
 *   <li>{@code ^0.2.0} —— {@code >=0.2.0 <0.3.0}；{@code ~0.2.0} —— {@code >=0.2.0 <0.2.1}；</li>
 *   <li>{@code 0.2.2-rc.5} —— 精确匹配。</li>
 * </ul>
 *
 * <p>版本比较按 semver 2.0 的前缀规则：major/minor/patch 数字比较，数字相同再比 prerelease；
 * 有 prerelease 的版本小于同号的正式版本（{@code 0.2.2-rc.5 < 0.2.2}）。
 * prerelease 内部按标识符逐段比较：纯数字按数值、其余按字典序，缺项的一方更小。
 */
public final class DshVersionRange {

    /** 不限制任何版本。 */
    public static final DshVersionRange ANY = new DshVersionRange(null, null);

    private final Bound lower;
    private final Bound upper;

    private DshVersionRange(Bound lower, Bound upper) {
        this.lower = lower;
        this.upper = upper;
    }

    /** 解析表达式；语法非法时抛出 {@link IllegalArgumentException}（消息可直接回显给运营）。 */
    public static DshVersionRange parse(String text) {
        if (text == null) {
            return ANY;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty() || "*".equals(trimmed)) {
            return ANY;
        }
        Bound lower = null;
        Bound upper = null;
        for (String token : trimmed.split("[,\\s]+")) {
            if (token.isEmpty() || "*".equals(token)) {
                continue;
            }
            String op = operatorOf(token);
            String rawVersion = token.substring(op.length()).trim();
            if (rawVersion.isEmpty()) {
                throw new IllegalArgumentException("版本区间缺少版本号：" + token);
            }
            Version version = Version.parse(rawVersion);
            switch (op) {
                case ">=" -> lower = tighter(lower, new Bound(version, true), true);
                case ">" -> lower = tighter(lower, new Bound(version, false), true);
                case "<=" -> upper = tighter(upper, new Bound(version, true), false);
                case "<" -> upper = tighter(upper, new Bound(version, false), false);
                case "=", "" -> {
                    lower = tighter(lower, new Bound(version, true), true);
                    upper = tighter(upper, new Bound(version, true), false);
                }
                case "^" -> {
                    lower = tighter(lower, new Bound(version, true), true);
                    // npm caret 语义：0.x 只放行到下一个 minor（^0.2.0 = >=0.2.0 <0.3.0），
                    // 1.x 及以上才放行到下一个 major。
                    Version caretUpper = version.major() == 0
                            ? Version.of(0, version.minor() + 1, 0)
                            : Version.of(version.major() + 1, 0, 0);
                    upper = tighter(upper, new Bound(caretUpper, false), false);
                }
                case "~" -> {
                    lower = tighter(lower, new Bound(version, true), true);
                    upper = tighter(upper, new Bound(Version.of(version.major(), version.minor() + 1, 0), false), false);
                }
                default -> throw new IllegalArgumentException("不支持的版本区间运算符：" + op);
            }
        }
        DshVersionRange range = new DshVersionRange(lower, upper);
        if (range.isEmpty()) {
            throw new IllegalArgumentException("版本区间为空（下界高于上界）：" + text);
        }
        return range;
    }

    /** 解析失败时返回 {@link #ANY}，供「读历史脏数据不该炸」的展示路径使用。 */
    public static DshVersionRange parseLenient(String text) {
        try {
            return parse(text);
        } catch (RuntimeException ignored) {
            return ANY;
        }
    }

    /** 该版本是否落在区间内。 */
    public boolean accepts(String version) {
        Version v;
        try {
            v = Version.parse(version);
        } catch (RuntimeException e) {
            return false;
        }
        if (lower != null) {
            int cmp = v.compareTo(lower.version());
            if (cmp < 0 || (cmp == 0 && !lower.inclusive())) {
                return false;
            }
        }
        if (upper != null) {
            int cmp = v.compareTo(upper.version());
            if (cmp > 0 || (cmp == 0 && !upper.inclusive())) {
                return false;
            }
        }
        return true;
    }

    /** 两个区间是否有交集（`*` 与任何区间都相交）。 */
    public boolean intersects(DshVersionRange other) {
        if (other == null) {
            return true;
        }
        DshVersionRange merged = merge(this, other);
        return !merged.isEmpty();
    }

    /** 两个区间的交集；无交集时返回 {@code null}。 */
    public DshVersionRange intersection(DshVersionRange other) {
        if (other == null) {
            return this;
        }
        DshVersionRange merged = merge(this, other);
        return merged.isEmpty() ? null : merged;
    }

    public boolean isAny() {
        return lower == null && upper == null;
    }

    private static DshVersionRange merge(DshVersionRange a, DshVersionRange b) {
        Bound low = a.lower;
        if (b.lower != null) {
            low = tighter(low, b.lower, true);
        }
        Bound high = a.upper;
        if (b.upper != null) {
            high = tighter(high, b.upper, false);
        }
        return new DshVersionRange(low, high);
    }

    private boolean isEmpty() {
        if (lower == null || upper == null) {
            return false;
        }
        int cmp = lower.version().compareTo(upper.version());
        if (cmp > 0) {
            return true;
        }
        return cmp == 0 && !(lower.inclusive() && upper.inclusive());
    }

    /** 取更紧的那个界：下界取更大者、上界取更小者；相等时含端点的那一侧更紧。 */
    private static Bound tighter(Bound current, Bound candidate, boolean isLower) {
        if (current == null) {
            return candidate;
        }
        int cmp = current.version().compareTo(candidate.version());
        // 下界越大越紧、上界越小越紧，所以两者符号相反：cmp<0 时下界更紧、上界更松。
        int direction = isLower ? -cmp : cmp;
        if (direction > 0) {
            return candidate;
        }
        if (direction == 0) {
            boolean currentInclusive = current.inclusive();
            boolean candidateInclusive = candidate.inclusive();
            if (currentInclusive != candidateInclusive) {
                return candidateInclusive ? candidate : current;
            }
        }
        return current;
    }

    private static String operatorOf(String token) {
        for (String op : new String[] {">=", "<=", "^", "~", ">", "<", "="}) {
            if (token.startsWith(op)) {
                return op;
            }
        }
        return "";
    }

    @Override
    public String toString() {
        if (isAny()) {
            return "*";
        }
        List<String> parts = new ArrayList<>();
        if (lower != null) {
            parts.add((lower.inclusive() ? ">=" : ">") + lower.version());
        }
        if (upper != null) {
            parts.add((upper.inclusive() ? "<=" : "<") + upper.version());
        }
        return String.join(" ", parts);
    }

    private record Bound(Version version, boolean inclusive) {
    }

    /** semver 版本号（major.minor.patch + 可选 prerelease / build 忽略）。 */
    public record Version(int major, int minor, int patch, String prerelease) implements Comparable<Version> {

        public static Version of(int major, int minor, int patch) {
            return new Version(major, minor, patch, "");
        }

        public static Version parse(String text) {
            String raw = text.trim();
            if (raw.startsWith("v") || raw.startsWith("V")) {
                raw = raw.substring(1);
            }
            // 丢掉 build 元数据（+xxx），它不参与比较。
            int plus = raw.indexOf('+');
            if (plus >= 0) {
                raw = raw.substring(0, plus);
            }
            String core = raw;
            String pre = "";
            int dash = raw.indexOf('-');
            if (dash >= 0) {
                core = raw.substring(0, dash);
                pre = raw.substring(dash + 1);
            }
            String[] nums = core.split("\\.");
            if (nums.length < 2 || nums.length > 3) {
                throw new IllegalArgumentException("版本号格式非法：" + text);
            }
            try {
                int major = Integer.parseInt(nums[0]);
                int minor = Integer.parseInt(nums[1]);
                int patch = nums.length == 3 ? Integer.parseInt(nums[2]) : 0;
                if (patch < 0 || minor < 0 || major < 0) {
                    throw new IllegalArgumentException("版本号不能为负：" + text);
                }
                return new Version(major, minor, patch, pre.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("版本号格式非法：" + text);
            }
        }

        @Override
        public int compareTo(Version other) {
            if (major != other.major) {
                return Integer.compare(major, other.major);
            }
            if (minor != other.minor) {
                return Integer.compare(minor, other.minor);
            }
            if (patch != other.patch) {
                return Integer.compare(patch, other.patch);
            }
            // 无 prerelease 的正式版本更大。
            if (prerelease.isEmpty() && other.prerelease.isEmpty()) {
                return 0;
            }
            if (prerelease.isEmpty()) {
                return 1;
            }
            if (other.prerelease.isEmpty()) {
                return -1;
            }
            String[] mine = prerelease.split("\\.");
            String[] theirs = other.prerelease.split("\\.");
            for (int i = 0; i < Math.max(mine.length, theirs.length); i++) {
                if (i >= mine.length) {
                    return -1;
                }
                if (i >= theirs.length) {
                    return 1;
                }
                int cmp = compareIdentifier(mine[i], theirs[i]);
                if (cmp != 0) {
                    return cmp;
                }
            }
            return 0;
        }

        private static int compareIdentifier(String a, String b) {
            boolean aNumeric = a.chars().allMatch(Character::isDigit);
            boolean bNumeric = b.chars().allMatch(Character::isDigit);
            if (aNumeric && bNumeric) {
                int cmp = Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
                return cmp;
            }
            if (aNumeric) {
                return -1;
            }
            if (bNumeric) {
                return 1;
            }
            return a.compareTo(b);
        }

        @Override
        public String toString() {
            return major + "." + minor + "." + patch + (prerelease.isEmpty() ? "" : "-" + prerelease);
        }
    }
}
