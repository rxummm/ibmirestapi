/// <reference types="vite/client" />
declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<Record<string, unknown>, Record<string, unknown>, unknown>
  export default component
}

/**
 * wangEditor 的 Vue 组件包在 package.json 的 exports 里只导出 JS，
 * 没有暴露 dist/src/index.d.ts，导致 TS 无法解析其类型。
 * 这里做最小环境声明；编辑器实例与配置类型仍从 @wangeditor/editor 获取。
 */
declare module '@wangeditor/editor-for-vue' {
  import type { DefineComponent } from 'vue'
  import type { IDomEditor, IEditorConfig, IToolbarConfig } from '@wangeditor/editor'

  export const Editor: DefineComponent<
    {
      modelValue?: string
      defaultConfig?: Partial<IEditorConfig>
      defaultHtml?: string
      mode?: 'default' | 'simple'
    },
    Record<string, unknown>,
    unknown
  >
  export const Toolbar: DefineComponent<
    {
      editor?: IDomEditor | null
      defaultConfig?: Partial<IToolbarConfig>
      mode?: 'default' | 'simple'
    },
    Record<string, unknown>,
    unknown
  >
}
