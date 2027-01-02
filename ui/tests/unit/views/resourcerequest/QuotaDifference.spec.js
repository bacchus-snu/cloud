// Licensed to the Apache Software Foundation (ASF) under one
// or more contributor license agreements.  See the NOTICE file
// distributed with this work for additional information
// regarding copyright ownership.  The ASF licenses this file
// to you under the Apache License, Version 2.0 (the
// "License"); you may not use this file except in compliance
// with the License.  You may obtain a copy of the License at
//
//   http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.

import mockAxios from '../../../mock/mockAxios'
import common from '../../../common'
import mockData from '../../../mockData/ResourceLimitRequest.mock.json'
import messages from '@public/locales/en.json'
import QuotaDifference from '@/views/resourcerequest/QuotaDifference'

jest.mock('axios', () => mockAxios)
jest.mock('@/vue-app', () => ({
  vueProps: {
    $localStorage: {
      set: jest.fn((key, value) => {}),
      get: jest.fn((key) => null)
    }
  }
}))

const mountDifference = (props) => common.createFactory(QuotaDifference, {
  store: common.createMockStore({ user: { apis: {}, features: mockData.features } }),
  i18n: common.createMockI18n('en', { en: messages }),
  props
})

const cell = (wrapper, item, level) => wrapper.find(`[data-item="${item}"] .difference-${level}`).text().replace(/\s+/g, ' ')

describe('Views > Resource requests > QuotaDifference.vue', () => {
  beforeEach(() => {
    jest.spyOn(Date, 'now').mockReturnValue(Date.parse(mockData.now))
  })

  const request = { ...mockData.approved, effective: mockData.effective, baseline: mockData.baseline }
  const values = { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } }

  it('writes unlimited as such, without a number for the difference', () => {
    const wrapper = mountDifference({
      request: { ...request, effective: { cpu: -1, memory: 1536, storage: 20, gpu: {} }, baseline: { cpu: -1, memory: -1, storage: 20, gpu: {} } },
      values: { ...values, cpu: 4 },
      expiry: '2026-11-30'
    })

    expect(cell(wrapper, 'cpu', 'account')).toContain('Unlimited')
    expect(cell(wrapper, 'cpu', 'account')).not.toContain('→')
    expect(cell(wrapper, 'memory', 'account')).toBe('1.5 → Unlimited')
    expect(cell(wrapper, 'storage', 'account')).toBe('20 → 500 (+480)')
    wrapper.unmount()
  })

  it('marks a rise and a fall, and shows what does not move quietly', () => {
    const wrapper = mountDifference({ request, values: { ...values, cpu: 16, storage: 100 }, expiry: '2026-11-30' })

    expect(wrapper.find('[data-item="cpu"] .difference-request .difference-up').exists()).toBe(true)
    expect(wrapper.find('[data-item="storage"] .difference-request .difference-down').exists()).toBe(true)
    expect(wrapper.find('[data-item="memory"] .difference-request .difference-quiet').text()).toBe('32')
    expect(wrapper.find('[data-item="expiry"] .difference-request .difference-quiet').text()).toBe('2026-11-30')
    wrapper.unmount()
  })

  it('writes an end that is taken away or never was', () => {
    const wrapper = mountDifference({ request, values, expiry: null })
    expect(cell(wrapper, 'expiry', 'request')).toBe('2026-11-30 → No end date')
    wrapper.unmount()

    const open = mountDifference({ request: { ...request, approvedexpiry: undefined }, values, expiry: null })
    expect(cell(open, 'expiry', 'request')).toBe('No end date')
    open.unmount()
  })

  it('has no column for the account where the server gives no quota for it', () => {
    const wrapper = mountDifference({ request: mockData.approved, values, expiry: '2026-11-30' })

    expect(wrapper.findAll('th').map(head => head.text())).toEqual(['Item', 'This request'])
    expect(wrapper.find('.difference-account').exists()).toBe(false)
    wrapper.unmount()
  })

  it('writes a quota that is not known now as a move from a dash', () => {
    const wrapper = mountDifference({
      request: { ...request, effective: { memory: 32768, storage: 500, gpu: {} }, baseline: { cpu: 2, memory: 4096, storage: 20, gpu: { a6000: 1 } } },
      values,
      expiry: '2026-11-30'
    })

    expect(cell(wrapper, 'cpu', 'account')).toBe('— → 8')
    expect(wrapper.find('[data-item="cpu"] .difference-account .difference-quiet').exists()).toBe(false)
    expect(cell(wrapper, 'gpu:a6000', 'account')).toBe('— → 1')
    wrapper.unmount()
  })

  it('asks for a date while one is required and none is chosen', async () => {
    const wrapper = mountDifference({ request, values, expiry: null, expiryRequired: true })
    expect(cell(wrapper, 'expiry', 'request')).toBe('2026-11-30 → choose a date')

    await wrapper.setProps({ expiry: '2026-12-01' })
    expect(cell(wrapper, 'expiry', 'request')).toBe('2026-11-30 → 2026-12-01')
    wrapper.unmount()
  })
})
