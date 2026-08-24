/**
 * Vitest 全局初始化：注册 Element Plus。
 *
 * 生产构建通过 unplugin-vue-components 按需自动引入组件，测试环境没有该插件，
 * 若不全局注册，模板里的 el-xxx 会被当作未知元素渲染，拿不到组件真实 class/props。
 */
import { config } from '@vue/test-utils'
import ElementPlus from 'element-plus'

config.global.plugins = [ElementPlus]
