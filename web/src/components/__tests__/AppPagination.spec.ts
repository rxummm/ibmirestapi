import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import AppPagination from '../AppPagination.vue'

const PaginationStub = {
  name: 'ElPagination',
  props: ['total', 'page', 'size', 'pageSizes', 'currentPage', 'pageSize', 'layout', 'background'],
  emits: ['current-change', 'size-change'],
  template: `
    <div class="pagination-stub">
      <button class="next" @click="$emit('current-change', 2)">next</button>
      <button class="size" @click="$emit('size-change', 50)">size</button>
    </div>
  `,
}

interface PaginationProps {
  total?: number
  page?: number
  size?: number
}

function mountPagination(props: PaginationProps) {
  return mount(AppPagination, {
    props,
    global: { components: { ElPagination: PaginationStub } },
  })
}

describe('AppPagination', () => {
  it('renders nothing when there is no data', () => {
    expect(mountPagination({ total: 0 }).find('.pagination-stub').exists()).toBe(false)
  })

  it('converts the 0-based page prop to the 1-based Element Plus page', () => {
    const wrapper = mountPagination({ total: 10, page: 2, size: 20 })
    const stub = wrapper.findComponent(PaginationStub)
    expect(stub.props('currentPage')).toBe(3)
    expect(stub.props('pageSize')).toBe(20)
  })

  it('emits a 0-based page when Element Plus reports a 1-based page', async () => {
    const wrapper = mountPagination({ total: 10 })
    await wrapper.find('.next').trigger('click')
    expect(wrapper.emitted('update:page')).toEqual([[1]])
  })

  it('forwards size changes', async () => {
    const wrapper = mountPagination({ total: 10 })
    await wrapper.find('.size').trigger('click')
    expect(wrapper.emitted('update:size')).toEqual([[50]])
  })
})
