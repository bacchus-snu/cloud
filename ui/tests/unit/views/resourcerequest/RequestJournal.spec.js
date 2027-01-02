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

import { flushPromises } from '@vue/test-utils'

import mockAxios from '../../../mock/mockAxios'
import common from '../../../common'
import mockData from '../../../mockData/ResourceLimitRequest.mock.json'
import messages from '@public/locales/en.json'
import { getAPI } from '@/api'
import RequestJournal from '@/views/resourcerequest/RequestJournal'

jest.mock('axios', () => mockAxios)
jest.mock('@/vue-app', () => ({
  vueProps: {
    $localStorage: {
      set: jest.fn((key, value) => {}),
      get: jest.fn((key) => null)
    }
  }
}))
jest.mock('@/api', () => ({ getAPI: jest.fn(), postAPI: jest.fn() }))

const answer = (journal) => Promise.resolve({
  listresourcelimitrequestchangesresponse: { count: journal.length, resourcelimitrequestchange: journal }
})

const mountJournal = async (journal, request = { ...mockData.approved, revision: 3 }) => {
  getAPI.mockImplementation(() => answer(journal))
  const store = common.createMockStore({
    user: { apis: mockData.userApis, features: mockData.features, timezoneoffset: 0, usebrowsertimezone: false }
  })
  const wrapper = common.createFactory(RequestJournal, {
    store, router: common.createMockRouter(), i18n: common.createMockI18n('en', { en: messages }), props: { request }
  })
  await flushPromises()
  return wrapper
}

const textOf = (node) => node.text().replace(/\s+/g, ' ')

describe('Views > Resource requests > RequestJournal.vue', () => {
  beforeEach(() => {
    jest.clearAllMocks()
    jest.spyOn(console, 'warn').mockImplementation(() => {})
  })

  it('tells what happened, who did it, when and why, in the order of the server', async () => {
    const wrapper = await mountJournal(mockData.journal)

    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequestChanges', { id: 'r-approved' })
    const entries = wrapper.findAll('.journal-entry')
    expect(entries.map(entry => entry.find('.journal-kind').text())).toEqual(['Requested', 'Approved', 'Change requested', 'Expired'])
    expect(textOf(entries[1])).toContain('bacchus')
    expect(textOf(entries[1])).toContain('2026')
    expect(textOf(entries[1])).toContain('half for now')
    expect(textOf(entries[3])).toContain('System')
    wrapper.unmount()
  })

  it('shows what was in force before and after', async () => {
    const wrapper = await mountJournal(mockData.journal)

    const entries = wrapper.findAll('.journal-entry')
    expect(textOf(entries[1].find('.journal-states'))).toBe('Pending → Approved')
    expect(textOf(entries[1].find('.journal-before'))).toBe('Nothing in force')
    expect(textOf(entries[1].find('.journal-after'))).toContain('8 vCPU')
    expect(textOf(entries[1].find('.journal-after'))).toContain('2026-11-30')
    expect(textOf(entries[3].find('.journal-before'))).toContain('a100-40g × 2')
    expect(textOf(entries[3].find('.journal-after'))).toBe('Nothing in force')
    wrapper.unmount()
  })

  it('shows what a change asked for, how it ended and by whom, and no before and after when it changed nothing', async () => {
    const wrapper = await mountJournal(mockData.journal)

    const ask = wrapper.findAll('.journal-entry')[2]
    expect(ask.find('.ant-tag').text()).toBe('Rejected')
    expect(textOf(ask.find('.journal-asked'))).toContain('128 vCPU')
    expect(textOf(ask)).toContain('more cores')
    expect(textOf(ask.find('.journal-decision'))).toContain('bacchus')
    expect(textOf(ask.find('.journal-decision'))).toContain('too many')
    expect(ask.find('.journal-before').exists()).toBe(false)
    wrapper.unmount()
  })

  it('shows before and after of a change that took effect', async () => {
    const approved = { ...mockData.journal[1], state: 'Approved', afterapprovedcpu: 128, afterapprovedgpu: {} }
    const wrapper = await mountJournal([approved])

    expect(textOf(wrapper.find('.journal-before'))).toContain('8 vCPU')
    expect(textOf(wrapper.find('.journal-after'))).toContain('128 vCPU')
    wrapper.unmount()
  })

  it('shows a waiting change without a decision', async () => {
    const wrapper = await mountJournal([mockData.ask])

    expect(wrapper.find('.ant-tag').text()).toBe('Pending')
    expect(wrapper.find('.journal-decision').exists()).toBe(false)
    expect(wrapper.find('.journal-states').exists()).toBe(false)
    wrapper.unmount()
  })

  it('reads the journal again when the request has moved', async () => {
    const wrapper = await mountJournal(mockData.journal)
    await wrapper.setProps({ request: { ...mockData.approved, revision: 4 } })
    await flushPromises()

    expect(getAPI).toHaveBeenCalledTimes(2)
    wrapper.unmount()
  })

  it('reports a failure instead of an empty history', async () => {
    const notifyError = jest.fn()
    getAPI.mockImplementation(() => Promise.reject(new Error('failed')))
    const store = common.createMockStore({ user: { apis: mockData.userApis, features: mockData.features } })
    const failed = common.createFactory(RequestJournal, {
      store, router: common.createMockRouter(), i18n: common.createMockI18n('en', { en: messages }), mocks: { $notifyError: notifyError }, props: { request: mockData.approved }
    })
    await flushPromises()
    expect(notifyError).toHaveBeenCalledTimes(1)
    expect(failed.findAll('.journal-entry')).toHaveLength(0)
    failed.unmount()
  })

  describe('starts with the request as it was made', () => {
    const made = (wrapper) => wrapper.findAll('.journal-entry')[0]

    it('from before the first thing that happened to it, since an approved change has replaced what was asked', async () => {
      const first = { ...mockData.journal[0], beforereason: 'the first reason' }
      const now = { ...mockData.approved, cpu: 128, reason: 'the reason of the change' }
      const wrapper = await mountJournal([first, { ...mockData.ask, id: 'c-9' }], now)

      expect(made(wrapper).find('.journal-kind').text()).toBe('Requested')
      const text = textOf(made(wrapper))
      expect(text).toContain('30 Aug 2026')
      expect(text).toContain('16 vCPU')
      expect(text).toContain('a100-40g × 4')
      expect(text).toContain('2026-12-31')
      expect(text).toContain('the first reason')
      expect(text).not.toContain('the reason of the change')
      wrapper.unmount()
    })

    it.each([['nothing has happened', []], ['only a change waits', [mockData.ask]]])('from the request itself while %s', async (what, journal) => {
      const wrapper = await mountJournal(journal, mockData.pending)
      expect(wrapper.findAll('.journal-entry')).toHaveLength(journal.length + 1)
      expect(textOf(made(wrapper))).toContain('16 vCPU')
      expect(textOf(made(wrapper))).toContain('thesis experiments')
      wrapper.unmount()
    })
  })

  describe('a cancelled change', () => {
    const ended = { ...mockData.ask, state: 'Cancelled', decider: 'alice', decided: '2026-10-19T07:00:00+0000' }
    const newer = { ...mockData.ask, id: 'c-newer', created: '2026-10-19T07:00:00+0000' }
    const tagOf = async (journal) => {
      const wrapper = await mountJournal(journal)
      const tag = wrapper.find('.ant-tag').text()
      wrapper.unmount()
      return tag
    }

    it('is said to be replaced by the change that was asked for in the same step', async () => {
      expect(await tagOf([ended, newer])).toBe('Replaced by a newer change request')
      expect(await tagOf([ended, mockData.journal[2], { ...newer, state: 'Approved' }])).toBe('Replaced by a newer change request')
    })

    it('stays cancelled when it was withdrawn, or cancelled by something else', async () => {
      expect(await tagOf([ended])).toBe('Cancelled')
      expect(await tagOf([ended, { ...newer, created: '2026-10-19T07:00:05+0000' }])).toBe('Cancelled')
      expect(await tagOf([{ ...ended, decider: 'bacchus' }, newer])).toBe('Cancelled')
    })
  })
})
