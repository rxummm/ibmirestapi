<script setup lang="ts">
import { useI18n } from 'vue-i18n'

/**
 * 统一空态：包一层 el-empty，默认文案走 i18n，操作按钮通过默认插槽传入。
 */
interface Props {
  /** 空态说明；留空时使用 common.noData */
  description?: string
  /** 插画尺寸 */
  imageSize?: number
}

withDefaults(defineProps<Props>(), {
  description: '',
  imageSize: 64,
})

const { t } = useI18n()
</script>

<template>
  <el-empty :image-size="imageSize" :description="description || t('common.noData')">
    <slot />
  </el-empty>
</template>
