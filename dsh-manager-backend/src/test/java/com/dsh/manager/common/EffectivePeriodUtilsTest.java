package com.dsh.manager.common;

import com.dsh.manager.domain.dto.EffectivePeriod;
import com.dsh.manager.domain.vo.EffectivePeriodVO;
import com.dsh.manager.exception.ParamValidateException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 生效时间区间工具测试：左闭右开语义、边界校验、重叠判定与展示格式化。
 */
class EffectivePeriodUtilsTest {

    @Test
    void toStorage_空列表_返回null表示全天生效() {
        assertThat(EffectivePeriodUtils.toStorage(null)).isNull();
        assertThat(EffectivePeriodUtils.toStorage(List.of())).isNull();
    }

    @Test
    void toStorage_乱序输入_按起始小时升序归一化() {
        String storage = EffectivePeriodUtils.toStorage(List.of(
                new EffectivePeriod(10, 15),
                new EffectivePeriod(1, 4)));
        assertThat(storage).isEqualTo("1-4,10-15");
    }

    @Test
    void toStorage_相邻区间_不算重叠() {
        String storage = EffectivePeriodUtils.toStorage(List.of(
                new EffectivePeriod(1, 4),
                new EffectivePeriod(4, 9)));
        assertThat(storage).isEqualTo("1-4,4-9");
    }

    @Test
    void toStorage_区间重叠_抛ParamValidateException() {
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(
                new EffectivePeriod(1, 5),
                new EffectivePeriod(4, 9))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("存在重叠");
    }

    @Test
    void toStorage_起止小时为空_抛ParamValidateException() {
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(1, null))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("不能为空");
    }

    @Test
    void toStorage_起始小时越界_抛ParamValidateException() {
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(24, 24))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("起始小时必须在 0~23 之间");
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(-1, 4))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("起始小时必须在 0~23 之间");
    }

    @Test
    void toStorage_结束小时越界_抛ParamValidateException() {
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(0, 0))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("结束小时必须在 1~24 之间");
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(0, 25))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("结束小时必须在 1~24 之间");
    }

    @Test
    void toStorage_边界值0到24_校验通过() {
        assertThat(EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(0, 24)))).isEqualTo("0-24");
        assertThat(EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(23, 24)))).isEqualTo("23-24");
    }

    @Test
    void toStorage_起始等于结束_抛ParamValidateException() {
        assertThatThrownBy(() -> EffectivePeriodUtils.toStorage(List.of(new EffectivePeriod(5, 5))))
                .isInstanceOf(ParamValidateException.class)
                .hasMessageContaining("起始小时必须小于结束小时");
    }

    @Test
    void fromStorage_空值_返回空列表() {
        assertThat(EffectivePeriodUtils.fromStorage(null)).isEmpty();
        assertThat(EffectivePeriodUtils.fromStorage("  ")).isEmpty();
    }

    @Test
    void fromStorage_正常字符串_解析为区间列表() {
        List<EffectivePeriod> periods = EffectivePeriodUtils.fromStorage("1-4, 10-15");
        assertThat(periods).hasSize(2);
        assertThat(periods.get(0).getStartHour()).isEqualTo(1);
        assertThat(periods.get(0).getEndHour()).isEqualTo(4);
        assertThat(periods.get(1).getStartHour()).isEqualTo(10);
        assertThat(periods.get(1).getEndHour()).isEqualTo(15);
    }

    @Test
    void fromStorage_含脏数据片段_跳过非法片段() {
        List<EffectivePeriod> periods = EffectivePeriodUtils.fromStorage("1-4,abc,,9-,-8,10-15");
        assertThat(periods).hasSize(2);
        assertThat(periods.get(0).getStartHour()).isEqualTo(1);
        assertThat(periods.get(1).getStartHour()).isEqualTo(10);
    }

    @Test
    void toView_小时补分钟且不补前导零() {
        List<EffectivePeriodVO> view = EffectivePeriodUtils.toView("1-4,10-15");
        assertThat(view).hasSize(2);
        assertThat(view.get(0).getStartHour()).isEqualTo("1:00");
        assertThat(view.get(0).getEndHour()).isEqualTo("4:00");
        assertThat(view.get(1).getStartHour()).isEqualTo("10:00");
        assertThat(view.get(1).getEndHour()).isEqualTo("15:00");
    }

    @Test
    void toView_结束小时24_返回24冒号00() {
        List<EffectivePeriodVO> view = EffectivePeriodUtils.toView("22-24");
        assertThat(view).hasSize(1);
        assertThat(view.get(0).getStartHour()).isEqualTo("22:00");
        assertThat(view.get(0).getEndHour()).isEqualTo("24:00");
    }

    @Test
    void toView_空存储_返回空列表() {
        assertThat(EffectivePeriodUtils.toView(null)).isEmpty();
    }

    @Test
    void isEffectiveAt_空存储_全天生效() {
        assertThat(EffectivePeriodUtils.isEffectiveAt(null, 0)).isTrue();
        assertThat(EffectivePeriodUtils.isEffectiveAt("", 23)).isTrue();
    }

    @Test
    void isEffectiveAt_左闭右开_结束小时不生效() {
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4", 0)).isFalse();
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4", 1)).isTrue();
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4", 3)).isTrue();
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4", 4)).isFalse();
    }

    @Test
    void isEffectiveAt_多区间_命中任一即生效() {
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4,10-15", 12)).isTrue();
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4,10-15", 15)).isFalse();
        assertThat(EffectivePeriodUtils.isEffectiveAt("1-4,10-15", 9)).isFalse();
    }

    @Test
    void isEffectiveAt_结束小时24_覆盖到23点() {
        assertThat(EffectivePeriodUtils.isEffectiveAt("22-24", 22)).isTrue();
        assertThat(EffectivePeriodUtils.isEffectiveAt("22-24", 23)).isTrue();
        assertThat(EffectivePeriodUtils.isEffectiveAt("22-24", 21)).isFalse();
    }
}
