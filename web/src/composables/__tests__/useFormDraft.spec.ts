import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, nextTick, reactive } from 'vue'
import { useFormDraft, type FormDraft } from '../useFormDraft'
import { formDraftKey } from '../../constants/storageKeys'

const SCOPE = 'demo:create'

function mountDraft() {
  const form = reactive({ name: '', remark: '' })
  let api!: FormDraft

  const Host = defineComponent({
    setup() {
      api = useFormDraft({
        form,
        scope: SCOPE,
        enabled: () => true,
      })
      return {}
    },
    template: '<div />',
  })

  const wrapper = mount(Host)
  return { wrapper, form, api }
}

describe('useFormDraft', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('persists unsubmitted changes after the debounce', async () => {
    const { wrapper, form } = mountDraft()

    form.name = 'draft name'
    await nextTick()
    vi.advanceTimersByTime(400)

    expect(JSON.parse(localStorage.getItem(formDraftKey(SCOPE)) ?? 'null')).toEqual({
      name: 'draft name',
      remark: '',
    })
    wrapper.unmount()
  })

  it('restores a saved draft into the form', async () => {
    const { wrapper, form, api } = mountDraft()
    localStorage.setItem(formDraftKey(SCOPE), JSON.stringify({ name: 'saved', remark: 'note' }))

    expect(api.restore()).toBe(true)
    expect(form.name).toBe('saved')
    expect(form.remark).toBe('note')
    wrapper.unmount()
  })

  it('clears the draft after a successful submit', async () => {
    const { wrapper, form, api } = mountDraft()
    form.name = 'to submit'
    await nextTick()
    vi.advanceTimersByTime(400)
    expect(localStorage.getItem(formDraftKey(SCOPE))).not.toBeNull()

    api.clear()
    expect(localStorage.getItem(formDraftKey(SCOPE))).toBeNull()
    wrapper.unmount()
  })

  it('ignores malformed drafts', () => {
    localStorage.setItem(formDraftKey(SCOPE), '[1,2,3]')
    const { wrapper, api } = mountDraft()
    expect(api.restore()).toBe(false)
    wrapper.unmount()
  })
})
