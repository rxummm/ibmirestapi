<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { useAdminSession } from '../composables/useAdminSession'

/**
 * 显示令牌剩余时间（当前隐藏），并驱动会话续期 / 到期退出逻辑。
 * 逻辑在 useAdminSession，本组件只负责展示。
 */
const { t } = useI18n()
const { remainingText, isWarning } = useAdminSession()
</script>

<template>
  <!-- 按需求隐藏倒计时显示；逻辑与文案保留，后续需要展示时恢复下面的 el-tag 即可。
  <el-tag
    :type="isWarning ? 'danger' : 'success'"
    effect="plain"
    class="token-countdown"
    :title="t('header.tokenRemaining')"
  >
    {{ t('header.tokenLeft', { time: remainingText }) }}
  </el-tag>
  -->
  <time class="token-countdown" :class="{ 'is-warning': isWarning }" hidden aria-hidden="true">{{
    t('header.tokenLeft', { time: remainingText })
  }}</time>
</template>

<style scoped>
.token-countdown {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

/* 小屏幕空间有限：隐藏倒计时，但组件仍挂着，到期自动登出逻辑不受影响。 */
@media (max-width: 768px) {
  .token-countdown {
    display: none;
  }
}
</style>
