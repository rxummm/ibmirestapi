/**
 * Vitest 全局设置：注册 vitest-axe 的 toHaveNoViolations 匹配器。
 */
import { expect } from 'vitest'
import * as matchers from 'vitest-axe/matchers'
import 'vitest-axe/extend-expect'

expect.extend(matchers)
