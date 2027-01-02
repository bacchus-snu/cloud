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
import { getAPI, postAPI } from '@/api'
import MyRequests from '@/views/resourcerequest/MyRequests'
import RequestForm from '@/views/resourcerequest/RequestForm'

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

const change = 'Request a change'
const waiting = { ...mockData.approved, revision: 2, pendingchange: mockData.ask, effective: mockData.effective, baseline: mockData.baseline }
const inState = (state, rest = {}) => ({ ...mockData.approved, id: 'r-' + state.toLowerCase(), state, ...rest })

// The quota views come with the entries that wait, and with the one asked by its ID.
const answers = (requests, failing = []) => (command, params = {}) => {
  if (failing.includes(command)) {
    return Promise.reject(new Error(command + ' failed'))
  }
  switch (command) {
    case 'listResourceLimitRequests':
      if (params.id) {
        const found = requests.filter(request => request.id === params.id)
          .map(request => ({ effective: mockData.effective, baseline: mockData.baseline, ...request }))
        return Promise.resolve({ listresourcelimitrequestsresponse: { count: found.length, resourcelimitrequest: found } })
      }
      return Promise.resolve({ listresourcelimitrequestsresponse: { count: requests.length, resourcelimitrequest: requests } })
    case 'listResourceLimits':
      return Promise.resolve({ listresourcelimitsresponse: { count: mockData.limits.length, resourcelimit: mockData.limits } })
    case 'listResourceLimitRequestChanges':
      return Promise.resolve({ listresourcelimitrequestchangesresponse: { count: mockData.journal.length, resourcelimitrequestchange: mockData.journal } })
  }
  return Promise.reject(new Error('unexpected ' + command))
}

const mountPage = async (requests, query = {}, mocks = {}, features = mockData.features, failing = [], apis = mockData.userApis) => {
  getAPI.mockImplementation(answers(requests, failing))
  const store = common.createMockStore({
    user: { apis, features, info: {}, timezoneoffset: 0, usebrowsertimezone: false }
  })
  const i18n = common.createMockI18n('en', { en: messages })
  const router = common.createMockRouter()
  router.push({ path: '/', query })
  await router.isReady()
  const wrapper = common.createFactory(MyRequests, { router, store, i18n, mocks })
  await flushPromises()
  return wrapper
}

const buttonLabelled = (wrapper, label) => wrapper.findAll('button').find(button => button.text() === label)
const lines = (wrapper) => wrapper.findAll('.request-list tbody tr.ant-table-row')
const labels = (row) => row.findAll('button').map(button => button.text())
const difference = (wrapper, item, level) => wrapper.find(`[data-item="${item}"] .difference-${level}`).text().replace(/\s+/g, ' ')

describe('Views > Resource requests > MyRequests.vue', () => {
  beforeEach(() => {
    jest.clearAllMocks()
    Element.prototype.scrollIntoView = jest.fn()
    jest.spyOn(console, 'warn').mockImplementation(() => {})
    jest.spyOn(Date, 'now').mockReturnValue(Date.parse(mockData.now))
  })

  it('request list shows state, values, expiry and the effective quota', async () => {
    const wrapper = await mountPage([mockData.pending, mockData.approved, mockData.rejected])

    const rows = wrapper.findAll('.request-list tbody tr.ant-table-row')
    expect(rows).toHaveLength(3)

    const pending = rows[0].text()
    expect(pending).toContain('Pending')
    expect(pending).toContain('16 vCPU')
    expect(pending).toContain('64 GiB RAM')
    expect(pending).toContain('1000 GiB storage')
    expect(pending).toContain('a100-40g × 4')
    expect(pending).toContain('2026-12-31')
    expect(pending).toContain('thesis experiments')

    const approved = rows[1].text()
    expect(approved).toContain('Approved')
    expect(approved).toContain('8 vCPU')
    expect(approved).toContain('32 GiB RAM')
    expect(approved).toContain('500 GiB storage')
    expect(approved).toContain('a100-40g × 2')
    expect(approved).toContain('2026-11-30')
    expect(approved).toContain('half for now')

    expect(rows[2].text()).toContain('Rejected')

    const quota = (name) => wrapper.find('.effective-quota [data-quota="' + name + '"] .quota-value').text()
    expect(quota('cpu')).toBe('8')
    expect(quota('memory')).toBe('32 GiB')
    expect(quota('storage')).toBe('500 GiB')
    expect(quota('gpu:a100-40g')).toBe('2')
    expect(quota('gpu:a6000')).toBe('0')
    expect(wrapper.find('.effective-quota [data-quota="gpu:cpu"]').exists()).toBe(false)
    wrapper.unmount()
  })

  it('offers each request what its owner may do with it', async () => {
    const wrapper = await mountPage([
      mockData.pending, mockData.approved, waiting, mockData.rejected, inState('Expired'), inState('Revoked'),
      inState('Expired', { id: 'r-expired-waiting', pendingchange: mockData.ask }), inState('Cancelled')
    ])

    expect(lines(wrapper).map(labels)).toEqual([
      ['Cancel request', 'History'],
      [change, 'Give up', 'History'],
      [change, 'Withdraw change', 'Give up', 'History'],
      [change, 'History'],
      [change, 'History'],
      [change, 'History'],
      [change, 'Withdraw change', 'History'],
      ['History']
    ])
    wrapper.unmount()
  })

  it('offers no change, withdrawal or history to a role without their commands', async () => {
    const { createResourceLimitRequestChange, cancelResourceLimitRequestChange, listResourceLimitRequestChanges, ...apis } = mockData.userApis
    const wrapper = await mountPage([mockData.pending, waiting, mockData.rejected], { change: 'r-rejected' }, {}, mockData.features, [], apis)

    expect(lines(wrapper).map(labels)).toEqual([['Cancel request'], ['Give up'], []])
    expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
    wrapper.unmount()
  })

  it('tags a request whose change waits, with why it is asked and what it would do to the request and to the quota', async () => {
    const wrapper = await mountPage([waiting, mockData.rejected])

    const [line, other] = lines(wrapper)
    expect(line.findAll('.ant-tag').map(tag => tag.text())).toEqual(['Approved', 'Change waiting'])
    expect(line.text()).toContain('one GPU is enough')
    expect(other.findAll('.ant-tag').map(tag => tag.text())).toEqual(['Rejected'])

    expect(wrapper.findAll('.quota-difference')).toHaveLength(1)
    expect(difference(wrapper, 'cpu', 'request')).toBe('8 → 32 (+24)')
    expect(difference(wrapper, 'cpu', 'account')).toBe('8 → 32 (+24)')
    expect(difference(wrapper, 'memory', 'request')).toBe('32')
    expect(wrapper.find('[data-item="memory"] .difference-request .difference-quiet').exists()).toBe(true)
    expect(difference(wrapper, 'storage', 'account')).toBe('500 → 200 (−300)')
    expect(difference(wrapper, 'gpu:a100-40g', 'request')).toBe('2 → 1 (−1)')
    expect(difference(wrapper, 'gpu:a100-40g', 'account')).toContain('Another request or the default quota keeps it at this.')
    expect(wrapper.findAll('.difference-held')).toHaveLength(1)
    expect(difference(wrapper, 'expiry', 'request')).toBe('2026-11-30 → 2026-12-31')
    wrapper.unmount()
  })

  it('shows what a first request would give, from nothing in force', async () => {
    const wrapper = await mountPage([mockData.pending])

    expect(difference(wrapper, 'cpu', 'request')).toBe('0 → 16 (+16)')
    expect(difference(wrapper, 'cpu', 'account')).toBe('8 → 16 (+8)')
    expect(difference(wrapper, 'expiry', 'request')).toBe('— → 2026-12-31')
    wrapper.unmount()
  })

  it('notes the outcome of the last change that was rejected or withdrawn', async () => {
    const last = (state, comment, rest = {}) => ({ ...mockData.approved, id: 'r-' + state + Object.keys(rest), lastchange: { kind: 'Ask', state, comment }, ...rest })
    const wrapper = await mountPage([
      last('Rejected', 'too many'), last('Cancelled'), last('Cancelled', undefined, { pendingchange: mockData.ask }), last('Approved', 'fine'),
      { ...mockData.approved, lastchange: { kind: 'Approve', state: 'Recorded', comment: 'half for now' } }
    ])

    const notes = lines(wrapper).map(line => line.find('.request-last-change'))
    expect(notes[0].text()).toBe('Change request rejected: too many')
    expect(notes[1].text()).toBe('Change request cancelled')
    expect(notes.slice(2).map(note => note.exists())).toEqual([false, false, false])
    wrapper.unmount()
  })

  it('asks for a change of a grant, prefilled with what is in force', async () => {
    const wrapper = await mountPage([mockData.approved])
    expect(wrapper.findComponent(RequestForm).exists()).toBe(false)

    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()

    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequests', { id: 'r-approved' })
    const form = wrapper.findComponent(RequestForm)
    expect(form.vm.form).toMatchObject({
      cpu: 8, memoryGib: 32, storage: 500, gpu: { 'a100-40g': 2 }, expiry: '2026-11-30', reason: ''
    })
    expect(form.find('.request-form-replaces').exists()).toBe(false)

    Object.assign(form.vm.form, { cpu: 16, reason: 'larger runs' })
    postAPI.mockResolvedValue({})
    await form.find('form').trigger('submit')
    await flushPromises()

    expect(postAPI).toHaveBeenCalledTimes(1)
    expect(postAPI).toHaveBeenCalledWith('createResourceLimitRequestChange', {
      id: 'r-approved',
      revision: 1,
      cpu: 16,
      memory: 32768,
      storage: 500,
      'gpu[0].type': 'a100-40g',
      'gpu[0].count': 2,
      expiry: '2026-11-30',
      reason: 'larger runs'
    })
    expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
    wrapper.unmount()
  })

  it('computes the difference again while the values of a change are typed, and says what a lowering does', async () => {
    const wrapper = await mountPage([mockData.approved])
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()

    const form = wrapper.findComponent(RequestForm)
    expect(difference(form, 'cpu', 'request')).toBe('8')
    expect(form.find('.request-form-lowers').exists()).toBe(false)

    form.vm.form.cpu = 16
    form.vm.form.expiry = '2026-12-31'
    await flushPromises()
    expect(difference(form, 'cpu', 'request')).toBe('8 → 16 (+8)')
    expect(difference(form, 'cpu', 'account')).toBe('8 → 16 (+8)')
    expect(difference(form, 'expiry', 'request')).toBe('2026-11-30 → 2026-12-31')
    expect(form.find('.request-form-lowers').exists()).toBe(false)

    form.vm.form.gpu['a100-40g'] = 1
    await flushPromises()
    expect(difference(form, 'gpu:a100-40g', 'request')).toBe('2 → 1 (−1)')
    expect(form.find('.request-form-lowers').text()).toContain('takes effect as soon as it is approved')

    form.vm.form.gpu['a100-40g'] = 2
    form.vm.form.expiry = '2026-11-01'
    await flushPromises()
    expect(form.find('.request-form-lowers').exists()).toBe(true)
    wrapper.unmount()
  })

  it('opens the form of a waiting change with that change, and says that it is replaced', async () => {
    const wrapper = await mountPage([waiting])
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()

    const form = wrapper.findComponent(RequestForm)
    expect(form.vm.form).toMatchObject({ cpu: 32, storage: 200, gpu: { 'a100-40g': 1 }, expiry: '2026-12-31', reason: 'one GPU is enough' })
    expect(form.find('.request-form-replaces').exists()).toBe(true)
    await form.find('form').trigger('submit')
    await flushPromises()
    expect(postAPI).toHaveBeenCalledWith('createResourceLimitRequestChange', expect.objectContaining({ id: 'r-approved', revision: 2, cpu: 32, reason: 'one GPU is enough' }))
    wrapper.unmount()
  })

  it('shows the quota a new request would give while it is typed', async () => {
    const wrapper = await mountPage([])
    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()

    const form = wrapper.findComponent(RequestForm)
    form.vm.form.cpu = 16
    form.vm.form.storage = 100
    await flushPromises()
    expect(difference(form, 'cpu', 'request')).toBe('0 → 16 (+16)')
    expect(difference(form, 'cpu', 'account')).toBe('8 → 16 (+8)')
    expect(difference(form, 'storage', 'account')).toContain('500')
    expect(form.find('[data-item="storage"] .difference-held').exists()).toBe(true)
    wrapper.unmount()
  })

  it('opens the change of the grant that the expiry banner links to', async () => {
    const wrapper = await mountPage([mockData.pending, mockData.approved], { change: 'r-approved' })

    const form = wrapper.findComponent(RequestForm)
    expect(form.exists()).toBe(true)
    expect(form.vm.form).toMatchObject({ cpu: 8, memoryGib: 32, storage: 500, gpu: { 'a100-40g': 2 } })
    wrapper.unmount()
  })

  it('opens no change of a request that takes none', async () => {
    const wrapper = await mountPage([mockData.pending], { change: 'r-pending' })

    expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
    wrapper.unmount()
  })

  it('offers no second request while one waits for a decision, and a change all the same', async () => {
    const wrapper = await mountPage([mockData.pending, mockData.approved])

    expect(buttonLabelled(wrapper, 'New request').attributes('disabled')).toBeDefined()
    expect(buttonLabelled(wrapper, change).attributes('disabled')).toBeUndefined()
    expect(buttonLabelled(wrapper, 'Cancel request').attributes('disabled')).toBeUndefined()
    wrapper.unmount()
  })

  it('offers a new request while a change waits, and from the open form of a change', async () => {
    const wrapper = await mountPage([waiting])
    expect(buttonLabelled(wrapper, 'New request').attributes('disabled')).toBeUndefined()

    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()
    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    expect(wrapper.findComponent(RequestForm).vm.form).toMatchObject({ cpu: 0, reason: '' })
    wrapper.unmount()
  })

  it('withdraws a waiting change by the ID of the change', async () => {
    postAPI.mockResolvedValue({})
    const confirm = jest.fn(({ onOk }) => onOk())
    const wrapper = await mountPage([waiting], {}, { $confirm: confirm })

    await buttonLabelled(wrapper, 'Withdraw change').trigger('click')
    await flushPromises()
    expect(confirm).toHaveBeenCalledWith(expect.objectContaining({ title: messages['message.resource.limit.request.confirm.withdraw'] }))
    expect(postAPI).toHaveBeenCalledWith('cancelResourceLimitRequestChange', { id: 'c-ask' })
    expect(getAPI.mock.calls.filter(([command]) => command === 'listResourceLimitRequests')).toHaveLength(2)

    await buttonLabelled(wrapper, 'Give up').trigger('click')
    await flushPromises()
    expect(confirm).toHaveBeenLastCalledWith(expect.objectContaining({ title: messages['message.resource.limit.request.confirm.giveup.waiting'] }))
    wrapper.unmount()
  })

  it('lists the requests again when a withdrawal is refused, since the change may be decided by now', async () => {
    postAPI.mockRejectedValue(new Error('not pending'))
    const notifyError = jest.fn()
    const wrapper = await mountPage([waiting], {}, { $confirm: ({ onOk }) => onOk(), $notifyError: notifyError })

    await buttonLabelled(wrapper, 'Withdraw change').trigger('click')
    await flushPromises()
    expect(notifyError).toHaveBeenCalledTimes(1)
    expect(getAPI.mock.calls.filter(([command, params]) => command === 'listResourceLimitRequests' && !params.id)).toHaveLength(2)
    wrapper.unmount()
  })

  it('opens and closes the history of a request on its line', async () => {
    const wrapper = await mountPage([mockData.approved])
    expect(wrapper.find('.request-journal').exists()).toBe(false)

    await buttonLabelled(wrapper, 'History').trigger('click')
    await flushPromises()
    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequestChanges', { id: 'r-approved' })
    expect(wrapper.findAll('.request-journal .journal-entry')).toHaveLength(4)

    await buttonLabelled(wrapper, 'History').trigger('click')
    await flushPromises()
    expect(wrapper.find('.request-journal').exists()).toBe(false)
    wrapper.unmount()
  })

  it('cancels a pending request, and gives up a grant, with cancelResourceLimitRequest', async () => {
    postAPI.mockResolvedValue({})
    const confirm = jest.fn(({ onOk }) => onOk())
    const wrapper = await mountPage([mockData.pending, mockData.approved], {}, { $confirm: confirm })

    await buttonLabelled(wrapper, 'Cancel request').trigger('click')
    await flushPromises()
    expect(confirm).toHaveBeenCalledTimes(1)
    expect(postAPI).toHaveBeenLastCalledWith('cancelResourceLimitRequest', { id: 'r-pending' })

    await buttonLabelled(wrapper, 'Give up').trigger('click')
    await flushPromises()
    expect(postAPI).toHaveBeenLastCalledWith('cancelResourceLimitRequest', { id: 'r-approved' })
    expect(getAPI.mock.calls.filter(([command]) => command === 'listResourceLimitRequests')).toHaveLength(3)
    wrapper.unmount()
  })

  it('asks for a new request with the expiry the server proposes, and nothing prefilled', async () => {
    postAPI.mockResolvedValue({ createresourcelimitrequestresponse: { resourcelimitrequest: { id: 'r-new' } } })
    const wrapper = await mountPage([])

    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    const form = wrapper.findComponent(RequestForm)
    expect(form.vm.form).toMatchObject({ cpu: 0, memoryGib: 0, storage: 0, gpu: { 'a100-40g': 0, a6000: 0 }, expiry: '2026-11-19', reason: '' })

    Object.assign(form.vm.form, { cpu: 2, memoryGib: 8, reason: 'a course' })
    form.vm.form.gpu.a6000 = 1
    await form.find('form').trigger('submit')
    await flushPromises()

    expect(postAPI).toHaveBeenCalledWith('createResourceLimitRequest', {
      cpu: 2, memory: 8192, storage: 0, 'gpu[0].type': 'a6000', 'gpu[0].count': 1, expiry: '2026-11-19', reason: 'a course'
    })
    expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
    wrapper.unmount()
  })

  it('shows the guide and its example with the form only, and fills in none of the example', async () => {
    const wrapper = await mountPage([mockData.rejected])
    expect(wrapper.find('.request-guide').exists()).toBe(false)

    await buttonLabelled(wrapper, 'New request').trigger('click')
    const guide = wrapper.find('.request-guide')
    expect(guide.findAll('.request-guide-tips li')).toHaveLength(4)
    expect(guide.findAll('dt').map(term => term.text())).toEqual(['vCPUs / memory', 'Storage', 'GPU', 'Expires', 'Reason'])
    expect(guide.text()).toContain('1 × a100-40g')
    expect(wrapper.findAll('.request-form-hint').filter(hint => hint.text().startsWith('Only used to run without a GPU'))).toHaveLength(2)
    expect(wrapper.findComponent(RequestForm).vm.form).toMatchObject({ cpu: 0, memoryGib: 0, storage: 0, reason: '' })
  })

  it('refuses a request without an expiry date while the server requires one', async () => {
    const wrapper = await mountPage([])

    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    const form = wrapper.findComponent(RequestForm)
    form.vm.form.expiry = null
    await form.find('form').trigger('submit')
    await flushPromises()

    expect(postAPI).not.toHaveBeenCalled()
    expect(form.text()).toContain('Please choose an expiry date.')
    wrapper.unmount()
  })

  it('makes no request, and offers none, while the server does not allow the account to request', async () => {
    const wrapper = await mountPage([mockData.approved], {}, {}, { ...mockData.features, resourcelimitrequestallowed: false })

    expect(getAPI).not.toHaveBeenCalled()
    expect(wrapper.find('.ant-alert').text()).toContain('The limits of this account are not set by requests.')
    expect(buttonLabelled(wrapper, 'New request')).toBeUndefined()
    expect(wrapper.find('.request-list').exists()).toBe(false)
    wrapper.unmount()
  })

  it('takes the GPU types from the server\'s capabilities and asks for no offerings', async () => {
    const wrapper = await mountPage([mockData.approved])

    expect(getAPI.mock.calls.map(call => call[0])).not.toContain('listServiceOfferings')
    expect(wrapper.find('.ant-alert-warning').exists()).toBe(false)
    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    expect(wrapper.findComponent(RequestForm).props('gpuTypes')).toEqual(['a100-40g', 'a6000'])
    expect(Object.keys(wrapper.findComponent(RequestForm).vm.form.gpu)).toEqual(['a100-40g', 'a6000'])

    wrapper.unmount()
    const other = await mountPage([mockData.approved], {}, {}, { ...mockData.features, quotagputypes: ['h100'] })
    await buttonLabelled(other, 'New request').trigger('click')
    await flushPromises()
    expect(Object.keys(other.findComponent(RequestForm).vm.form.gpu)).toEqual(['h100'])
    other.unmount()
  })

  it('says that the GPU types are unknown where the server lists none, offers no GPU inputs, and does not pretend to know the CPU quota', async () => {
    const features = { ...mockData.features }
    delete features.quotagputypes
    const wrapper = await mountPage([mockData.approved], {}, {}, features)

    expect(wrapper.find('.ant-alert-warning').text()).toContain('GPU types could not be loaded')
    expect(wrapper.find('.effective-quota [data-quota="cpu"] .quota-value').text()).toBe('\u2014')

    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    expect(wrapper.findComponent(RequestForm).vm.form.gpu).toEqual({})
    wrapper.unmount()
  })

  it('reports a failed fetch of the limits instead of showing an empty summary silently', async () => {
    const notifyError = jest.fn()
    const wrapper = await mountPage([mockData.approved], {}, { $notifyError: notifyError }, mockData.features, ['listResourceLimits'])

    expect(notifyError).toHaveBeenCalledTimes(1)
    expect(notifyError.mock.calls[0][0].message).toBe('listResourceLimits failed')
    expect(wrapper.find('.effective-quota [data-quota="storage"] .quota-value').text()).toBe('\u2014')
    wrapper.unmount()
  })

  it('has no warning about GPU types while they are known', async () => {
    const wrapper = await mountPage([mockData.approved])

    expect(wrapper.find('.ant-alert-warning').exists()).toBe(false)
    wrapper.unmount()
  })

  it('asks the server for the quota views of the lines that wait', async () => {
    const wrapper = await mountPage([waiting])
    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequests', { quotaviews: true })
    wrapper.unmount()
  })

  describe('a request that moves while its owner looks at it', () => {
    const moved = messages['message.resource.limit.request.moved']
    const mocks = () => ({ $message: { warning: jest.fn(), success: jest.fn(), info: jest.fn() }, $notifyError: jest.fn(), $confirm: ({ onOk }) => onOk() })
    const openForm = async (request, given) => {
      const wrapper = await mountPage([request], {}, given)
      await buttonLabelled(wrapper, change).trigger('click')
      await flushPromises()
      return { wrapper, form: wrapper.findComponent(RequestForm) }
    }
    const refuse = async (form, now) => {
      form.vm.form.cpu = 16
      postAPI.mockRejectedValue(new Error('whatever the server says'))
      getAPI.mockImplementation(answers(now))
      await form.find('form').trigger('submit')
      await flushPromises()
    }

    it.each([
      ['revoked', { state: 'Revoked', revision: 2 }],
      ['asked to change from a second tab', { revision: 2, pendingchange: mockData.ask }]
    ])('has its form closed when it was %s', async (what, now) => {
      const given = mocks()
      const { wrapper, form } = await openForm(mockData.approved, given)
      await refuse(form, [{ ...mockData.approved, ...now }])

      expect(postAPI).toHaveBeenCalledWith('createResourceLimitRequestChange', expect.objectContaining({ revision: 1 }))
      expect(given.$notifyError).not.toHaveBeenCalled()
      expect(given.$message.warning).toHaveBeenCalledWith(moved)
      expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
      wrapper.unmount()
    })

    it('has its form closed when the change it would replace was replaced from a second tab', async () => {
      const given = mocks()
      const { wrapper, form } = await openForm(waiting, given)
      await refuse(form, [{ ...waiting, revision: 4, pendingchange: { ...mockData.ask, id: 'c-newer' } }])

      expect(postAPI).toHaveBeenCalledWith('createResourceLimitRequestChange', expect.objectContaining({ revision: 2 }))
      expect(given.$message.warning).toHaveBeenCalledWith(moved)
      expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
      wrapper.unmount()
    })

    it('keeps its form with what was typed when the refusal is about the input', async () => {
      const given = mocks()
      const { wrapper, form } = await openForm(mockData.approved, given)
      form.vm.form.reason = 'typed'
      await refuse(form, [mockData.approved])

      expect(given.$notifyError).toHaveBeenCalledTimes(1)
      expect(given.$message.warning).not.toHaveBeenCalled()
      expect(wrapper.findComponent(RequestForm).vm.form.reason).toBe('typed')
      wrapper.unmount()
    })

    it('keeps its form and its line when the list cannot be read again', async () => {
      const given = mocks()
      const { wrapper, form } = await openForm(mockData.approved, given)
      postAPI.mockRejectedValue(new Error('Network Error'))
      getAPI.mockRejectedValue(new Error('Network Error'))
      form.vm.form.cpu = 16
      await form.find('form').trigger('submit')
      await flushPromises()

      expect(wrapper.findComponent(RequestForm).exists()).toBe(true)
      expect(lines(wrapper)).toHaveLength(1)
      wrapper.unmount()
    })

    it.each([['Withdraw change', waiting], ['Give up', mockData.approved], ['Cancel request', mockData.pending]])(
      'is said to have moved when %s is refused for it, and not otherwise', async (label, request) => {
        const given = mocks()
        const wrapper = await mountPage([request], {}, given)
        postAPI.mockRejectedValue(new Error('no'))
        await buttonLabelled(wrapper, label).trigger('click')
        await flushPromises()
        expect(given.$notifyError).toHaveBeenCalledTimes(1)
        expect(given.$message.warning).not.toHaveBeenCalled()

        getAPI.mockImplementation(answers([{ ...request, state: 'Revoked', pendingchange: undefined, revision: 9 }]))
        await buttonLabelled(wrapper, label).trigger('click')
        await flushPromises()
        expect(given.$message.warning).toHaveBeenCalledWith(moved)
        expect(given.$notifyError).toHaveBeenCalledTimes(1)
        wrapper.unmount()
      })

    it.each([
      ['returns nothing', () => Promise.resolve({ listresourcelimitrequestsresponse: {} })],
      ['returns one that takes no change', () => answers([{ ...mockData.approved, state: 'Cancelled' }])('listResourceLimitRequests', { id: 'r-approved' })]
    ])('is said to have moved when its fetch %s, and the list is read again', async (what, fetched) => {
      const given = mocks()
      const wrapper = await mountPage([mockData.approved], {}, given)
      const answer = answers([{ ...mockData.approved, state: 'Cancelled', revision: 2 }])
      getAPI.mockImplementation((command, params) => params.id ? fetched() : answer(command, params))
      await buttonLabelled(wrapper, change).trigger('click')
      await flushPromises()

      expect(given.$message.warning).toHaveBeenCalledWith(moved)
      expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
      expect(lines(wrapper)[0].text()).toContain('Cancelled')
      wrapper.unmount()
    })
  })

  it('shows the error alone when the request to change cannot be read', async () => {
    const warning = jest.fn()
    const notifyError = jest.fn()
    const wrapper = await mountPage([mockData.approved], {}, { $message: { warning }, $notifyError: notifyError })
    const failure = new Error('Network Error')
    getAPI.mockRejectedValue(failure)
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()

    expect(notifyError.mock.calls).toEqual([[failure]])
    expect(warning).not.toHaveBeenCalled()
    expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
    wrapper.unmount()
  })

  describe('a grant whose expiry passes while its owner looks at it', () => {
    const due = { ...mockData.approved, approvedexpiry: '2026-10-19T14:59:59+0000' }
    const expired = { ...due, state: 'Expired', revision: 2, lastchange: { kind: 'Expire', state: 'Recorded' } }
    const open = async (now = due) => {
      const mocks = { $message: { warning: jest.fn(), success: jest.fn() }, $notifyError: jest.fn(), $confirm: ({ onOk }) => onOk() }
      const wrapper = await mountPage([due], {}, mocks)
      getAPI.mockImplementation(answers([now]))
      await buttonLabelled(wrapper, change).trigger('click')
      await flushPromises()
      return { wrapper, mocks, form: wrapper.findComponent(RequestForm) }
    }

    it('opens the form on the expired request after the sweep', async () => {
      const { wrapper, mocks, form } = await open(expired)
      expect(form.props('request').state).toBe('Expired')
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      wrapper.unmount()
    })

    it('keeps the form and what was typed when the refused call itself expired it, and takes a second try', async () => {
      const { wrapper, mocks, form } = await open()
      Object.assign(form.vm.form, { cpu: 3, reason: 'typed' })
      getAPI.mockImplementation(answers([expired]))
      postAPI.mockRejectedValueOnce(new Error('about the input'))
      await form.find('form').trigger('submit')
      await flushPromises()

      expect(form.props('request').state).toBe('Expired')
      expect(form.vm.form).toMatchObject({ cpu: 3, reason: 'typed' })
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      postAPI.mockResolvedValue({})
      await form.find('form').trigger('submit')
      await flushPromises()
      expect(postAPI.mock.calls.map(([, params]) => [params.revision, params.cpu])).toEqual([[1, 3], [1, 3]])
      expect(wrapper.findComponent(RequestForm).exists()).toBe(false)
      wrapper.unmount()
    })

    it('gets the answer of the server alone when it is given up', async () => {
      const mocks = { $message: { warning: jest.fn(), success: jest.fn() }, $notifyError: jest.fn(), $confirm: ({ onOk }) => onOk() }
      const wrapper = await mountPage([due], {}, mocks)
      getAPI.mockImplementation(answers([expired]))
      postAPI.mockRejectedValue(new Error('is Expired'))
      await buttonLabelled(wrapper, 'Give up').trigger('click')
      await flushPromises()

      expect(mocks.$notifyError).toHaveBeenCalledTimes(1)
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      expect(labels(lines(wrapper)[0])).toEqual([change, 'History'])
      wrapper.unmount()
    })
  })

  it('judges a refusal by the request itself, not by a list that is older than the form and cannot be read again', async () => {
    const warning = jest.fn()
    const wrapper = await mountPage([mockData.approved], {}, { $message: { warning }, $notifyError: jest.fn() })
    const newer = { ...mockData.approved, revision: 5 }
    getAPI.mockImplementation((command, params) => params.id ? answers([newer])(command, params) : Promise.reject(new Error('Network Error')))
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()
    postAPI.mockRejectedValue(new Error('about the input'))
    wrapper.findComponent(RequestForm).vm.form.cpu = 16
    await wrapper.findComponent(RequestForm).find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.findComponent(RequestForm).props('request').revision).toBe(5)
    expect(warning).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('offers to give up an approved request whatever the clock of the browser says', async () => {
    Date.now.mockReturnValue(Date.parse('2040-01-01T00:00:00Z'))
    const wrapper = await mountPage([mockData.approved])
    expect(labels(lines(wrapper)[0])).toEqual([change, 'Give up', 'History'])
    wrapper.unmount()
  })

  it('leaves the form that was opened while another was being fetched', async () => {
    const wrapper = await mountPage([mockData.approved])
    let release
    getAPI.mockImplementation((command, params) => new Promise(resolve => { release = () => resolve(answers([mockData.approved])(command, params)) }))
    await buttonLabelled(wrapper, change).trigger('click')
    await buttonLabelled(wrapper, 'New request').trigger('click')
    wrapper.findComponent(RequestForm).vm.form.reason = 'typed'
    release()
    await flushPromises()

    expect(wrapper.findComponent(RequestForm).props('request')).toBeNull()
    expect(wrapper.findComponent(RequestForm).vm.form.reason).toBe('typed')
    wrapper.unmount()
  })

  it('shows nothing in force by a grant past its expiry, and offers what the state of the server allows', async () => {
    const lapsed = { ...mockData.approved, approvedexpiry: '2026-10-19T14:59:59+0000' }
    const wrapper = await mountPage([lapsed])
    expect(labels(lines(wrapper)[0])).toEqual([change, 'Give up', 'History'])

    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()
    const form = wrapper.findComponent(RequestForm)
    expect(form.vm.form).toMatchObject({ cpu: 8, expiry: '2026-11-19' })
    form.vm.form.cpu = 1
    await flushPromises()
    expect(difference(form, 'cpu', 'request')).toBe('0 → 1 (+1)')
    expect(form.find('.request-form-lowers').exists()).toBe(false)
    wrapper.unmount()
  })

  it('asks for the date in the difference while it is required and empty', async () => {
    const wrapper = await mountPage([mockData.approved])
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()
    const form = wrapper.findComponent(RequestForm)
    form.vm.form.expiry = null
    await flushPromises()
    expect(difference(form, 'expiry', 'request')).toBe('2026-11-30 → choose a date')
    wrapper.unmount()
  })

  it('brings the form into view and puts the cursor in its first field, whichever way it opens', async () => {
    const seen = async (wrapper) => {
      const form = wrapper.findComponent(RequestForm)
      expect(Element.prototype.scrollIntoView).toHaveBeenCalledTimes(1)
      expect(Element.prototype.scrollIntoView.mock.instances[0]).toBe(form.element)
      expect(focus).toHaveBeenCalledTimes(1)
      expect(focus.mock.instances[0]).toBe(form.find('input').element)
      Element.prototype.scrollIntoView.mockClear()
      focus.mockClear()
    }
    const focus = jest.spyOn(HTMLInputElement.prototype, 'focus')
    const wrapper = await mountPage([mockData.approved, mockData.rejected])
    await lines(wrapper)[1].findAll('button')[0].trigger('click')
    await flushPromises()
    await seen(wrapper)
    await lines(wrapper)[0].findAll('button')[0].trigger('click')
    await flushPromises()
    await seen(wrapper)
    wrapper.unmount()

    const linked = await mountPage([mockData.approved], { change: 'r-approved' })
    await seen(linked)
    linked.unmount()
    focus.mockRestore()
  })

  it('does not send what the server would refuse, and says why beside the button', async () => {
    const same = messages['message.resource.limit.request.nothing.differs']
    const zero = messages['message.resource.limit.request.all.zero']
    const wrapper = await mountPage([mockData.approved])
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()
    const form = wrapper.findComponent(RequestForm)
    const note = () => form.find('.request-form-unsendable')
    const submit = () => form.find('button[type="submit"]')
    const send = async () => {
      await flushPromises()
      await form.find('form').trigger('submit')
      await flushPromises()
    }

    await send()
    expect(note().text()).toBe(same)
    expect(submit().attributes('disabled')).toBeDefined()
    Object.assign(form.vm.form, { cpu: 0, memoryGib: 0, storage: 0, gpu: { 'a100-40g': 0 } })
    await send()
    expect(note().text()).toBe(zero)
    expect(postAPI).not.toHaveBeenCalled()

    Object.assign(form.vm.form, { cpu: 8, memoryGib: 32, storage: 500, gpu: { 'a100-40g': 2 }, expiry: '2026-12-01' })
    await flushPromises()
    expect(note().exists()).toBe(false)
    expect(submit().attributes('disabled')).toBeUndefined()

    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    expect(wrapper.find('.request-form-unsendable').text()).toBe(zero)
    wrapper.unmount()
  })

  it('asks for the reason of the change in the form of a change, and for the reason in that of a request', async () => {
    const reasonLabel = () => wrapper.findComponent(RequestForm).findAll('label').map(label => label.text()).pop()
    const wrapper = await mountPage([mockData.approved])
    await buttonLabelled(wrapper, change).trigger('click')
    await flushPromises()
    expect(reasonLabel()).toBe('Reason for the change')
    await buttonLabelled(wrapper, 'New request').trigger('click')
    await flushPromises()
    expect(reasonLabel()).toBe('Reason')
    wrapper.unmount()
  })
})
