package com.dsh.manager.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记「只读接口」：即使使用 POST（为了传复杂查询条件），也不产生审计记录。
 *
 * <p>为什么不按方法名/路径猜：`/query`、`/list` 只是命名习惯，靠猜总有一天把真正的写
 * 操作当查询放过；反过来把查询记成写操作又会让审计表充满噪音。所以由接口自己声明语义，
 * 审计拦截器读 {@code HandlerMethod} 上的该注解精确跳过。
 *
 * <p>用法：标在 Controller 方法上（也可标在整个 Controller 上，适用于纯查询控制器）。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface ReadOnlyApi {
}
