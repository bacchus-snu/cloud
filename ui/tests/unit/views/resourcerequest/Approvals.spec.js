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
import eventBus from '@/config/eventBus'
import { getAPI, postAPI } from '@/api'
import Approvals from '@/views/resourcerequest/Approvals'
import ApproveRequestModal from '@/views/resourcerequest/ApproveRequestModal'
import DecisionModal from '@/views/resourcerequest/DecisionModal'
import QuotaDifference from '@/views/resourcerequest/QuotaDifference'
import RequestTable from '@/views/resourcerequest/RequestTable'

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

const listed = (requests) => Promise.resolve({
  listresourcelimitrequestsresponse: { count: requests.length, resourcelimitrequest: requests }
})

const waits = (request) => request.state === 'Pending' || !!request.pendingchange
const waiting = { ...mockData.approved, id: 'r-waiting', revision: 2, pendingchange: mockData.ask, effective: mockData.effective, baseline: mockData.baseline }
const views = { effective: mockData.effective, baseline: mockData.baseline }

const answers = (queue, history) => (command, params) => {
  switch (command) {
    case 'listResourceLimitRequests':
      if (params.id) {
        return listed([...queue, ...history].filter(request => request.id === params.id).slice(0, 1).map(request => ({ ...views, ...request })))
      }
      return params.account
        ? listed(history)
        : listed(queue.filter(request => (!params.state || request.state === params.state) && (!params.waiting || waits(request))))
    case 'listResourceLimitRequestChanges':
      return Promise.resolve({ listresourcelimitrequestchangesresponse: { count: mockData.journal.length, resourcelimitrequestchange: mockData.journal } })
  }
  return Promise.reject(new Error('unexpected ' + command))
}

const approver = { accountid: 'acc-me' }
const own = { ...mockData.pending, id: 'r-own', account: 'carol', accountid: approver.accountid }

const mountPage = async (queue = [mockData.pending, mockData.approved, mockData.rejected], history = [mockData.approved, mockData.rejected],
  { mocks = {}, features = mockData.features, apis = mockData.approverApis } = {}) => {
  getAPI.mockImplementation(answers(queue, history))
  postAPI.mockResolvedValue({})
  const store = common.createMockStore({
    user: { apis, features, info: approver, timezoneoffset: 0, usebrowsertimezone: false }
  })
  const i18n = common.createMockI18n('en', { en: messages })
  const router = common.createMockRouter()
  const wrapper = common.createFactory(Approvals, { router, store, i18n, mocks })
  await flushPromises()
  return wrapper
}

const buttonLabelled = (wrapper, label) => wrapper.findAll('button').find(button => button.text() === label)
const lines = (wrapper) => wrapper.findAll('.approval-list tbody tr.ant-table-row')
const labels = (row) => row.findAll('button').map(button => button.text())
const showing = async (wrapper, label) => {
  await wrapper.findAll('.ant-radio-button-wrapper').find(option => option.text() === label).find('input').setValue(true)
  await flushPromises()
}
const difference = (wrapper, item, level) => wrapper.findComponent(QuotaDifference).find(`[data-item="${item}"] .difference-${level}`).text().replace(/\s+/g, ' ')
const refusal = (errortext) => Object.assign(new Error('Request failed with status code 431'), {
  response: { status: 431, headers: {}, data: { errorresponse: { errorcode: 431, errortext } } }
})
const message = () => ({ warning: jest.fn(), success: jest.fn(), error: jest.fn() })
const movedText = messages['message.resource.limit.request.moved']
const click = async (wrapper, label) => {
  await buttonLabelled(wrapper, label).trigger('click')
  await flushPromises()
}
const gpuSent = () => {
  const params = postAPI.mock.calls[postAPI.mock.calls.length - 1][1]
  const types = Object.keys(params).filter(key => /^gpu\[\d+\]\.type$/.test(key))
  return Object.fromEntries(types.map(key => [params[key], params[key.replace('type', 'count')]]))
}
const notOffered = () => document.querySelectorAll('[data-not-offered]')
const byId = () => getAPI.mock.calls.filter(([, params]) => params.id)

describe('Views > Resource requests > Approvals.vue', () => {
  beforeEach(() => {
    document.body.innerHTML = ''
    jest.clearAllMocks()
    jest.spyOn(console, 'warn').mockImplementation(() => {})
    jest.spyOn(Date, 'now').mockReturnValue(Date.parse(mockData.now))
  })

  it('lists what waits for a decision of every account first, with what was asked', async () => {
    const wrapper = await mountPage()

    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequests', expect.objectContaining({ listall: true, waiting: true, quotaviews: true }))
    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequests', expect.not.objectContaining({ state: expect.anything() }))
    const rows = wrapper.findAll('.approval-list tbody tr.ant-table-row')
    expect(rows).toHaveLength(1)
    const text = rows[0].text()
    expect(text).toContain('alice')
    expect(text).toContain('ROOT/students')
    expect(text).toContain('16 vCPU')
    expect(text).toContain('a100-40g × 4')
    expect(text).toContain('2026-12-31')
    expect(text).toContain('thesis experiments')
    expect(buttonLabelled(wrapper, 'Approve')).toBeTruthy()
    expect(buttonLabelled(wrapper, 'Reject')).toBeTruthy()
    wrapper.unmount()
  })

  it('offers a grant for revoking, not a pending request', async () => {
    const wrapper = await mountPage()
    await wrapper.findAll('.ant-radio-button-wrapper').find(label => label.text() === 'Approved').find('input').setValue(true)
    await flushPromises()

    expect(getAPI).toHaveBeenLastCalledWith('listResourceLimitRequests', expect.objectContaining({ listall: true, state: 'Approved' }))
    expect(buttonLabelled(wrapper, 'Revoke')).toBeTruthy()
    expect(buttonLabelled(wrapper, 'Approve')).toBeFalsy()
    wrapper.unmount()
  })

  it('approves with the values and the expiry the approver adjusted', async () => {
    const changed = jest.fn()
    eventBus.on('resource-limit-request-changed', changed)
    const wrapper = await mountPage()
    await buttonLabelled(wrapper, 'Approve').trigger('click')
    await flushPromises()

    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(modal.props('request').id).toBe('r-pending')
    expect(modal.vm.form).toMatchObject({
      cpu: 16, memoryGib: 64, storage: 1000, gpu: { 'a100-40g': 4, a6000: 0 }, expiry: '2026-12-31'
    })

    Object.assign(modal.vm.form, { cpu: 8, memoryGib: 32, storage: 500, expiry: '2026-11-30', comment: 'half for now' })
    modal.vm.form.gpu['a100-40g'] = 2
    await modal.vm.submit()
    await flushPromises()

    expect(postAPI).toHaveBeenCalledWith('approveResourceLimitRequest', {
      id: 'r-pending',
      cpu: 8,
      memory: 32768,
      storage: 500,
      'gpu[0].type': 'a100-40g',
      'gpu[0].count': 2,
      'gpu[1].type': 'a6000',
      'gpu[1].count': 0,
      expiry: '2026-11-30',
      comment: 'half for now'
    })
    expect(changed).toHaveBeenCalled()
    expect(getAPI.mock.calls.filter(([command, params]) => command === 'listResourceLimitRequests' && !params.account && !params.id)).toHaveLength(2)
    eventBus.off('resource-limit-request-changed', changed)
    wrapper.unmount()
  })

  it('starts the expiry of an approval anew when the requested day has passed', async () => {
    const stale = { ...mockData.pending, expiry: '2026-10-01T14:59:59+0000' }
    const wrapper = await mountPage([stale])
    await buttonLabelled(wrapper, 'Approve').trigger('click')
    await flushPromises()

    expect(wrapper.findComponent(ApproveRequestModal).vm.form.expiry).toBe('2026-11-19')
    wrapper.unmount()
  })

  it('rejects with the reason', async () => {
    const wrapper = await mountPage()
    await buttonLabelled(wrapper, 'Reject').trigger('click')
    await flushPromises()

    const modal = wrapper.findComponent(DecisionModal)
    expect(modal.props('kind')).toBe('reject')
    modal.vm.reason = 'ask for less'
    await modal.vm.submit()
    await flushPromises()

    expect(postAPI).toHaveBeenCalledWith('rejectResourceLimitRequest', { id: 'r-pending', reason: 'ask for less' })
    wrapper.unmount()
  })

  it('shows the requests of an account and revokes a grant from it', async () => {
    const wrapper = await mountPage()
    await buttonLabelled(wrapper, 'Requests of the account').trigger('click')
    await flushPromises()

    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequests', { account: 'alice', domainid: 'dom-students', listall: true, quotaviews: true })
    const history = wrapper.findAllComponents(RequestTable).find(table => table.classes('history-list'))
    const rows = history.findAll('tbody tr.ant-table-row')
    expect(rows).toHaveLength(2)
    expect(rows[0].text()).toContain('a100-40g × 2')
    expect(rows[0].text()).toContain('a100-40g × 4')

    await history.findAll('button').find(button => button.text() === 'Revoke').trigger('click')
    await flushPromises()
    const modal = wrapper.findComponent(DecisionModal)
    expect(modal.props('kind')).toBe('revoke')
    modal.vm.reason = 'left the lab'
    await modal.vm.submit()
    await flushPromises()

    expect(postAPI).toHaveBeenCalledWith('revokeResourceLimitRequest', { id: 'r-approved', revision: 1, reason: 'left the lab' })
    wrapper.unmount()
  })

  it('offers no decision on the approver\'s own request, which another approver decides', async () => {
    const wrapper = await mountPage([mockData.pending, own])

    const rows = wrapper.findAll('.approval-list tbody tr.ant-table-row')
    expect(rows).toHaveLength(2)
    expect(labels(rows[0])).toEqual(['Approve', 'Reject', 'Requests of the account', 'History'])
    expect(labels(rows[1])).toEqual(['Requests of the account', 'History'])
    wrapper.unmount()
  })

  it('offers no revoke on the approver\'s own grant, which its owner gives up', async () => {
    const ownGrant = { ...mockData.approved, id: 'r-own-grant', account: 'carol', accountid: approver.accountid }
    const wrapper = await mountPage([mockData.approved, ownGrant])
    await wrapper.findAll('.ant-radio-button-wrapper').find(label => label.text() === 'Approved').find('input').setValue(true)
    await flushPromises()

    const rows = wrapper.findAll('.approval-list tbody tr.ant-table-row')
    expect(rows.map(labels)).toEqual([['Change', 'Revoke', 'Requests of the account', 'History'], ['Requests of the account', 'History']])
    wrapper.unmount()
  })

  it('takes the GPU types for the approval from the server\'s capabilities and asks for no offerings', async () => {
    const wrapper = await mountPage()

    expect(getAPI.mock.calls.map(call => call[0])).not.toContain('listServiceOfferings')
    await buttonLabelled(wrapper, 'Approve').trigger('click')
    await flushPromises()
    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(modal.props('gpuTypes')).toEqual(['a100-40g', 'a6000'])
    expect(Object.keys(modal.vm.form.gpu)).toEqual(['a100-40g', 'a6000'])
    wrapper.unmount()
  })

  it('offers only the GPU types the request names where the server lists none', async () => {
    const features = { ...mockData.features }
    delete features.quotagputypes
    const wrapper = await mountPage(undefined, undefined, { features })

    expect(getAPI.mock.calls.map(call => call[0])).not.toContain('listServiceOfferings')
    await buttonLabelled(wrapper, 'Approve').trigger('click')
    await flushPromises()
    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(modal.props('gpuTypes')).toEqual([])
    expect(Object.keys(modal.vm.form.gpu)).toEqual(['a100-40g'])
    wrapper.unmount()
  })

  it('opens with what waits: pending requests and requests whose change waits, in the order of the server', async () => {
    const wrapper = await mountPage([waiting, mockData.pending, mockData.approved])

    expect(wrapper.find('.ant-radio-button-wrapper-checked').text()).toBe('Waiting for a decision')
    expect(lines(wrapper).map(line => line.findAll('.ant-tag').map(tag => tag.text()))).toEqual([['Approved', 'Change waiting'], ['Pending']])
    expect(wrapper.findAllComponents(QuotaDifference)).toHaveLength(2)
    expect(difference(wrapper, 'cpu', 'request')).toBe('8 → 32 (+24)')
    expect(difference(wrapper, 'storage', 'account')).toBe('500 → 200 (−300)')
    wrapper.unmount()
  })

  it('offers each request what an administrator may do with it', async () => {
    const inState = (state, rest = {}) => ({ ...mockData.approved, id: 'r-' + state + Object.keys(rest), state, ...rest })
    const ask = { pendingchange: mockData.ask }
    const wrapper = await mountPage([
      mockData.pending, mockData.approved, waiting, mockData.rejected, inState('Expired'), inState('Revoked'), inState('Cancelled'),
      inState('Rejected', ask), inState('Expired', ask), inState('Revoked', ask), { ...waiting, id: 'r-own-waiting', accountid: approver.accountid }
    ])
    await showing(wrapper, 'All')

    const always = ['Requests of the account', 'History']
    expect(lines(wrapper).map(labels)).toEqual([
      ['Approve', 'Reject', ...always],
      ['Change', 'Revoke', ...always],
      ['Approve', 'Reject', 'Revoke', ...always],
      ['Change', ...always],
      ['Change', ...always],
      ['Change', ...always],
      ['Change', ...always],
      ['Approve', 'Reject', ...always],
      ['Approve', 'Reject', ...always],
      ['Approve', 'Reject', ...always],
      always
    ])
    wrapper.unmount()
  })

  it('offers no decision whose command the role does not have', async () => {
    const { approveResourceLimitRequestChange, rejectResourceLimitRequestChange, amendResourceLimitRequest, ...apis } = mockData.approverApis
    const wrapper = await mountPage([waiting, mockData.approved], [], { apis })
    await showing(wrapper, 'All')

    expect(lines(wrapper).map(labels)).toEqual([['Revoke', 'Requests of the account', 'History'], ['Revoke', 'Requests of the account', 'History']])
    wrapper.unmount()
  })

  it('approves a waiting change by its ID with the revision shown, and computes the difference while values are edited', async () => {
    const wrapper = await mountPage([waiting])
    await buttonLabelled(wrapper, 'Approve').trigger('click')
    await flushPromises()

    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(modal.vm.form).toMatchObject({ cpu: 32, memoryGib: 32, storage: 200, gpu: { 'a100-40g': 1, a6000: 0 }, expiry: '2026-12-31' })
    const shown = () => modal.findComponent(QuotaDifference)
    expect(shown().props('values')).toMatchObject({ cpu: 32, memory: 32768 })
    Object.assign(modal.vm.form, { cpu: 12, expiry: '2026-12-01' })
    await flushPromises()
    expect(difference(modal, 'cpu', 'request')).toBe('8 → 12 (+4)')
    expect(difference(modal, 'cpu', 'account')).toBe('8 → 12 (+4)')
    expect(difference(modal, 'expiry', 'request')).toBe('2026-11-30 → 2026-12-01')

    await modal.vm.submit()
    await flushPromises()
    expect(postAPI).toHaveBeenCalledTimes(1)
    expect(postAPI).toHaveBeenCalledWith('approveResourceLimitRequestChange', {
      id: 'c-ask',
      revision: 2,
      cpu: 12,
      memory: 32768,
      storage: 200,
      'gpu[0].type': 'a100-40g',
      'gpu[0].count': 1,
      'gpu[1].type': 'a6000',
      'gpu[1].count': 0,
      expiry: '2026-12-01'
    })
    wrapper.unmount()
  })

  it('shows what the approval of a first request gives while values are edited', async () => {
    const wrapper = await mountPage()
    await buttonLabelled(wrapper, 'Approve').trigger('click')
    await flushPromises()

    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(difference(modal, 'cpu', 'account')).toBe('8 → 16 (+8)')
    modal.vm.form.cpu = 4
    await flushPromises()
    expect(difference(modal, 'cpu', 'request')).toBe('0 → 4 (+4)')
    expect(modal.findComponent(QuotaDifference).find('[data-item="cpu"] .difference-held').exists()).toBe(true)
    wrapper.unmount()
  })

  it('rejects a waiting change by its ID with the revision shown, and revokes its grant by the ID of the request', async () => {
    const wrapper = await mountPage([waiting])
    await buttonLabelled(wrapper, 'Reject').trigger('click')
    await flushPromises()
    const modal = wrapper.findComponent(DecisionModal)
    modal.vm.reason = 'too many'
    await modal.vm.submit()
    await flushPromises()
    expect(postAPI).toHaveBeenLastCalledWith('rejectResourceLimitRequestChange', { id: 'c-ask', revision: 2, reason: 'too many' })

    await buttonLabelled(wrapper, 'Revoke').trigger('click')
    await flushPromises()
    await modal.vm.submit()
    await flushPromises()
    expect(postAPI).toHaveBeenLastCalledWith('revokeResourceLimitRequest', { id: 'r-waiting', revision: 2 })
    wrapper.unmount()
  })

  describe('a direct change', () => {
    const openOn = async (request, options) => {
      const wrapper = await mountPage([request], [], options)
      await showing(wrapper, 'All')
      await buttonLabelled(wrapper, 'Change').trigger('click')
      await flushPromises()
      return { wrapper, modal: wrapper.findComponent(ApproveRequestModal) }
    }

    it('starts from what is in force, needs a comment and sends the revision shown', async () => {
      const error = jest.fn()
      const { wrapper, modal } = await openOn(mockData.approved, { mocks: { $message: { error, success: jest.fn() } } })

      expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequests', { id: 'r-approved', listall: true })
      expect(modal.vm.form).toMatchObject({ cpu: 8, memoryGib: 32, storage: 500, gpu: { 'a100-40g': 2, a6000: 0 }, expiry: '2026-11-30', comment: '' })
      modal.vm.form.cpu = 16
      await flushPromises()
      expect(difference(modal, 'cpu', 'request')).toBe('8 → 16 (+8)')
      expect(difference(modal, 'cpu', 'account')).toBe('8 → 16 (+8)')

      modal.vm.form.comment = '   '
      await modal.vm.submit()
      expect(postAPI).not.toHaveBeenCalled()
      expect(error).toHaveBeenCalledWith(messages['message.resource.limit.request.amend.comment.required'])

      modal.vm.form.comment = 'asked by mail'
      await modal.vm.submit()
      await flushPromises()
      expect(postAPI).toHaveBeenCalledWith('amendResourceLimitRequest', {
        id: 'r-approved',
        revision: 1,
        cpu: 16,
        memory: 32768,
        storage: 500,
        'gpu[0].type': 'a100-40g',
        'gpu[0].count': 2,
        'gpu[1].type': 'a6000',
        'gpu[1].count': 0,
        expiry: '2026-11-30',
        comment: 'asked by mail'
      })
      wrapper.unmount()
    })

    it('starts from what was asked when nothing was ever granted, with an expiry that is ahead', async () => {
      const { wrapper, modal } = await openOn(mockData.rejected)
      expect(modal.vm.form).toMatchObject({ cpu: 64, memoryGib: 256, storage: 0, expiry: '2026-11-19' })
      expect(difference(modal, 'cpu', 'request')).toBe('0 → 64 (+64)')
      wrapper.unmount()
    })

    it('keeps an expiry beyond the window, and a grant without an end, as they are', async () => {
      const far = await openOn({ ...mockData.approved, approvedexpiry: '2027-12-31T14:59:59+0000' })
      expect(far.modal.vm.form.expiry).toBe('2027-12-31')
      far.wrapper.unmount()

      const open = await openOn({ ...mockData.approved, approvedexpiry: undefined })
      expect(open.modal.vm.form.expiry).toBeNull()
      Object.assign(open.modal.vm.form, { cpu: 9, comment: 'same end' })
      await open.modal.vm.submit()
      expect(postAPI).toHaveBeenCalledWith('amendResourceLimitRequest', expect.not.objectContaining({ expiry: expect.anything() }))
      open.wrapper.unmount()
    })

    it.each([
      ['given back', { state: 'Cancelled', revision: 2 }],
      ['changed by another administrator', { approvedcpu: 64, revision: 2 }],
      ['revoked', { state: 'Revoked', revision: 2 }],
      ['asked to change', { revision: 2, pendingchange: mockData.ask }]
    ])('does not open on a request that was %s since it was listed', async (what, now) => {
      const $message = message()
      const wrapper = await mountPage([mockData.approved], [], { mocks: { $message } })
      await showing(wrapper, 'All')
      getAPI.mockImplementation(answers([{ ...mockData.approved, ...now }], []))
      const listings = getAPI.mock.calls.length
      await click(wrapper, 'Change')

      expect(wrapper.findComponent(ApproveRequestModal).props('request')).toBeNull()
      expect($message.warning).toHaveBeenCalledWith(movedText)
      expect(getAPI.mock.calls.length).toBe(listings + 2)
      wrapper.unmount()
    })

    it('shows the state of the request', async () => {
      const { wrapper, modal } = await openOn({ ...mockData.approved, state: 'Revoked' })
      expect(modal.findAllComponents({ name: 'ATag' }).map(tag => tag.text())).toEqual(['Revoked'])
      wrapper.unmount()
    })

    it('names only the GPU types that are offered or in force', async () => {
      const gpu = { approvedgpu: { 'a100-40g': 2, k80: 1 } }
      const ended = await openOn({ ...mockData.approved, ...gpu, state: 'Expired' })
      ended.modal.vm.form.comment = 'again'
      await ended.modal.vm.submit()
      expect(gpuSent()).toEqual({ 'a100-40g': 2, a6000: 0 })
      ended.wrapper.unmount()

      const inForce = await openOn({ ...mockData.approved, ...gpu })
      inForce.modal.vm.form.gpu.k80 = 0
      inForce.modal.vm.form.comment = 'without the old one'
      await inForce.modal.vm.submit()
      expect(gpuSent()).toEqual({ 'a100-40g': 2, a6000: 0, k80: 0 })
      inForce.wrapper.unmount()
    })
  })

  describe('a refusal', () => {
    const dialogs = [
      ['Approve', ApproveRequestModal, waiting], ['Reject', DecisionModal, waiting], ['Revoke', DecisionModal, waiting],
      ['Change', ApproveRequestModal, mockData.approved], ['Approve', ApproveRequestModal, mockData.pending], ['Reject', DecisionModal, mockData.pending]
    ]
    const refused = async (label, dialog, request, now, answered = false) => {
      const mocks = { $message: message(), $notifyError: jest.fn() }
      const wrapper = await mountPage([request], [], { mocks })
      await showing(wrapper, 'All')
      await click(wrapper, label)
      const modal = wrapper.findComponent(dialog)
      if (dialog === ApproveRequestModal) {
        Object.assign(modal.vm.form, { cpu: 3, comment: 'typed' })
      } else {
        modal.vm.reason = 'typed'
      }
      const error = refusal('whatever the server says')
      postAPI.mockRejectedValue(error)
      getAPI.mockImplementation(answers(now, []))
      const listings = getAPI.mock.calls.length
      await modal.vm.submit()
      await flushPromises()
      expect(mocks.$notifyError.mock.calls).toEqual(answered ? [[error]] : [])
      expect(getAPI.mock.calls.slice(listings).filter(([, params]) => params.id)).toEqual([['listResourceLimitRequests', { id: request.id, listall: true }]])
      expect(getAPI.mock.calls.slice(listings).filter(([, params]) => !params.id)).toHaveLength(1)
      return { wrapper, modal, mocks }
    }

    it.each(dialogs)('of %s keeps the dialog with what was typed while the request is as it was', async (label, dialog, request) => {
      const { wrapper, modal, mocks } = await refused(label, dialog, request, [request], true)

      expect(modal.props('request').id).toBe(request.id)
      expect(dialog === ApproveRequestModal ? modal.vm.form : { cpu: 3, comment: modal.vm.reason }).toMatchObject({ cpu: 3, comment: 'typed' })
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      wrapper.unmount()
    })

    it.each(dialogs)('of %s closes the dialog when the request has moved, and says so', async (label, dialog, request) => {
      const { wrapper, modal, mocks } = await refused(label, dialog, request, [{ ...request, revision: request.revision + 1 }])

      expect(modal.props('request')).toBeNull()
      expect(mocks.$message.warning).toHaveBeenCalledWith(movedText)
      wrapper.unmount()
    })

    it('closes the dialog when the request is gone', async () => {
      const { wrapper, modal, mocks } = await refused('Approve', ApproveRequestModal, waiting, [])

      expect(modal.props('request')).toBeNull()
      expect(mocks.$message.warning).toHaveBeenCalledWith(movedText)
      wrapper.unmount()
    })

    it('of a request opened from those of its account is judged by that list too', async () => {
      const $message = message()
      const wrapper = await mountPage([waiting], [mockData.approved], { mocks: { $message, $notifyError: jest.fn() } })
      await click(wrapper, 'Requests of the account')
      const history = wrapper.findAllComponents(RequestTable).find(table => table.classes('history-list'))
      await history.findAll('button').find(button => button.text() === 'Revoke').trigger('click')
      postAPI.mockRejectedValue(refusal('no'))
      await wrapper.findComponent(DecisionModal).vm.submit()
      await flushPromises()

      expect(wrapper.findComponent(DecisionModal).props('request').id).toBe('r-approved')
      expect($message.warning).not.toHaveBeenCalled()
      wrapper.unmount()
    })

    it('keeps the dialog when the list cannot be read again', async () => {
      const wrapper = await mountPage([waiting], [], { mocks: { $message: message(), $notifyError: jest.fn() } })
      await click(wrapper, 'Reject')
      postAPI.mockRejectedValue(new Error('Network Error'))
      getAPI.mockRejectedValue(new Error('Network Error'))
      await wrapper.findComponent(DecisionModal).vm.submit()
      await flushPromises()

      expect(wrapper.findComponent(DecisionModal).props('request').id).toBe('r-waiting')
      wrapper.unmount()
    })
  })

  describe('a grant whose expiry passes', () => {
    const expired = (request) => ({ ...request, state: 'Expired', revision: request.revision + 1, lastchange: { kind: 'Expire', state: 'Recorded' } })
    const due = (request) => ({ ...request, approvedexpiry: '2026-10-19T14:59:59+0000' })
    const open = async (request, label) => {
      const mocks = { $message: message(), $notifyError: jest.fn() }
      const wrapper = await mountPage([request], [], { mocks })
      await showing(wrapper, 'All')
      await click(wrapper, label)
      return { wrapper, mocks }
    }

    it.each([['Change', due(mockData.approved), 'amendResourceLimitRequest'], ['Approve', due(waiting), 'approveResourceLimitRequestChange']])(
      'still opens for %s after the sweep, on the expired request and with the revision that was shown', async (label, request, command) => {
        const mocks = { $message: message() }
        const wrapper = await mountPage([request], [], { mocks })
        await showing(wrapper, 'All')
        getAPI.mockImplementation(answers([expired(request)], []))
        await click(wrapper, label)

        const modal = wrapper.findComponent(ApproveRequestModal)
        expect(modal.props('request').state).toBe('Expired')
        modal.vm.form.comment = 'go on'
        await modal.vm.submit()
        expect(postAPI).toHaveBeenCalledWith(command, expect.objectContaining({ revision: request.revision }))
        expect(mocks.$message.warning).not.toHaveBeenCalled()
        wrapper.unmount()
      })

    it.each([['Change', due(mockData.approved)], ['Approve', due(waiting)]])(
      'keeps the dialog of %s and what was typed when the refused call itself expired it, and takes a second try', async (label, request) => {
        const { wrapper, mocks } = await open(request, label)
        const modal = wrapper.findComponent(ApproveRequestModal)
        Object.assign(modal.vm.form, { cpu: 3, comment: 'typed', expiry: '2026-12-02' })
        getAPI.mockImplementation(answers([expired(request)], []))
        postAPI.mockRejectedValueOnce(refusal('about the input'))
        await modal.vm.submit()
        await flushPromises()

        expect(modal.props('request').state).toBe('Expired')
        expect(modal.vm.form).toMatchObject({ cpu: 3, comment: 'typed', expiry: '2026-12-02' })
        expect(mocks.$notifyError).toHaveBeenCalledTimes(1)
        expect(mocks.$message.warning).not.toHaveBeenCalled()

        await modal.vm.submit()
        await flushPromises()
        expect(postAPI).toHaveBeenCalledTimes(2)
        expect(postAPI.mock.calls[1][1]).toMatchObject({ revision: request.revision, cpu: 3 })
        expect(modal.props('request')).toBeNull()
        wrapper.unmount()
      })

    it('keeps the rejection of its change and the reason', async () => {
      const request = due(waiting)
      const { wrapper, mocks } = await open(request, 'Reject')
      const modal = wrapper.findComponent(DecisionModal)
      modal.vm.reason = 'typed'
      getAPI.mockImplementation(answers([expired(request)], []))
      postAPI.mockRejectedValueOnce(refusal('about the input'))
      await modal.vm.submit()
      await flushPromises()

      expect(modal.props('request').state).toBe('Expired')
      expect(modal.vm.reason).toBe('typed')
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      await modal.vm.submit()
      expect(postAPI).toHaveBeenLastCalledWith('rejectResourceLimitRequestChange', { id: 'c-ask', revision: 2, reason: 'typed' })
      wrapper.unmount()
    })

    it('leaves nothing to revoke: the dialog closes with the answer of the server alone', async () => {
      const request = due(mockData.approved)
      const { wrapper, mocks } = await open(request, 'Revoke')
      getAPI.mockImplementation(answers([expired(request)], []))
      postAPI.mockRejectedValueOnce(refusal('only a grant can be revoked'))
      await wrapper.findComponent(DecisionModal).vm.submit()
      await flushPromises()

      expect(wrapper.findComponent(DecisionModal).props('request')).toBeNull()
      expect(mocks.$notifyError).toHaveBeenCalledTimes(1)
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      expect(labels(lines(wrapper)[0])).not.toContain('Revoke')
      wrapper.unmount()
    })

    it('takes the GPU type that only it gave out of the grant, and says so', async () => {
      const request = due({ ...mockData.approved, approvedgpu: { k80: 1 } })
      const { wrapper } = await open(request, 'Change')
      const modal = wrapper.findComponent(ApproveRequestModal)
      expect(modal.vm.form.gpu).toEqual({ 'a100-40g': 0, a6000: 0, k80: 1 })
      modal.vm.form.gpu.a6000 = 2
      modal.vm.form.comment = 'typed'
      getAPI.mockImplementation(answers([expired(request)], []))
      postAPI.mockRejectedValueOnce(refusal('k80 is not a GPU type'))
      await modal.vm.submit()
      await flushPromises()

      expect(modal.vm.form.gpu).toEqual({ 'a100-40g': 0, a6000: 2 })
      expect(notOffered()).toHaveLength(1)
      wrapper.unmount()
    })
  })

  it.each([['the page or the filter', () => listed([])], ['a list that cannot be read', () => Promise.reject(new Error('Network Error'))]])(
    'keeps a dialog whose line is missing for %s, while the request itself is as it was', async (what, list) => {
      const mocks = { $message: message(), $notifyError: jest.fn() }
      const wrapper = await mountPage([waiting], [], { mocks })
      await click(wrapper, 'Approve')
      const modal = wrapper.findComponent(ApproveRequestModal)
      modal.vm.form.comment = 'typed'
      getAPI.mockImplementation((command, params) => params.id ? answers([waiting], [])(command, params) : list())
      postAPI.mockRejectedValue(refusal('about the input'))
      await modal.vm.submit()
      await flushPromises()

      expect(modal.props('request').id).toBe('r-waiting')
      expect(modal.vm.form.comment).toBe('typed')
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      wrapper.unmount()
    })

  it('keeps a dialog when the request cannot be read again, and shows that error', async () => {
    const mocks = { $message: message(), $notifyError: jest.fn() }
    const wrapper = await mountPage([waiting], [], { mocks })
    await click(wrapper, 'Approve')
    const failure = new Error('Network Error')
    getAPI.mockImplementation((command, params) => params.id ? Promise.reject(failure) : listed([]))
    postAPI.mockRejectedValue(refusal('about the input'))
    await wrapper.findComponent(ApproveRequestModal).vm.submit()
    await flushPromises()

    expect(wrapper.findComponent(ApproveRequestModal).props('request').id).toBe('r-waiting')
    expect(mocks.$notifyError).toHaveBeenCalledWith(failure)
    wrapper.unmount()
  })

  it('shows a GPU type that was asked for and is not offered, and that it will not be granted', async () => {
    const wrapper = await mountPage([{ ...waiting, pendingchange: { ...mockData.ask, gpu: { 'a100-40g': 1, k80: 3 } } }])
    await click(wrapper, 'Approve')

    expect(notOffered()).toHaveLength(1)
    const text = notOffered()[0].textContent
    expect(text).toContain('k80')
    expect(text).toContain('3')
    expect(text).toContain(messages['message.resource.limit.request.gpu.not.offered'])
    expect(notOffered()[0].querySelector('input')).toBeNull()
    await wrapper.findComponent(ApproveRequestModal).vm.submit()
    expect(gpuSent()).toEqual({ 'a100-40g': 1, a6000: 0 })
    wrapper.unmount()
  })

  it('offers the actions of the state of the server, and keeps the GPU types in force, whatever the clock of the browser says', async () => {
    Date.now.mockReturnValue(Date.parse('2040-01-01T00:00:00Z'))
    const wrapper = await mountPage([{ ...mockData.approved, approvedgpu: { k80: 1 } }])
    await showing(wrapper, 'All')
    expect(labels(lines(wrapper)[0])).toEqual(['Change', 'Revoke', 'Requests of the account', 'History'])
    await click(wrapper, 'Change')
    expect(wrapper.findComponent(ApproveRequestModal).vm.form.gpu.k80).toBe(1)
    wrapper.unmount()
  })

  it('reads a waiting change again when it is opened, and shows the quota as it is then', async () => {
    const wrapper = await mountPage([waiting])
    getAPI.mockImplementation(answers([{ ...waiting, effective: { ...mockData.effective, cpu: 20 } }], []))
    await click(wrapper, 'Approve')

    expect(byId()).toEqual([['listResourceLimitRequests', { id: 'r-waiting', listall: true }]])
    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(difference(modal, 'cpu', 'account')).toBe('20 → 32 (+12)')
    await modal.vm.submit()
    expect(postAPI).toHaveBeenCalledWith('approveResourceLimitRequestChange', expect.objectContaining({ id: 'c-ask', revision: 2 }))
    wrapper.unmount()
  })

  it.each([
    ['replaced', { revision: 4, pendingchange: { ...mockData.ask, id: 'c-newer' } }],
    ['withdrawn', { revision: 3, pendingchange: undefined }],
    ['revoked', { revision: 4, state: 'Revoked', pendingchange: undefined }]
  ])('does not open the approval of a change that was %s since it was listed', async (what, now) => {
    const $message = message()
    const wrapper = await mountPage([waiting], [], { mocks: { $message } })
    getAPI.mockImplementation(answers([{ ...waiting, ...now }], []))
    await click(wrapper, 'Approve')

    expect(wrapper.findComponent(ApproveRequestModal).props('request')).toBeNull()
    expect($message.warning).toHaveBeenCalledWith(movedText)
    wrapper.unmount()
  })

  it('approves a change with the GPU types that are offered or in force, and drops the others', async () => {
    const ask = { ...mockData.ask, gpu: { 'a100-40g': 1, k80: 1 } }
    const ended = await mountPage([{ ...waiting, state: 'Expired', pendingchange: ask }])
    await click(ended, 'Approve')
    await ended.findComponent(ApproveRequestModal).vm.submit()
    expect(gpuSent()).toEqual({ 'a100-40g': 1, a6000: 0 })
    ended.unmount()

    const inForce = await mountPage([{ ...waiting, approvedgpu: { k80: 1 }, pendingchange: mockData.ask }])
    await click(inForce, 'Approve')
    await inForce.findComponent(ApproveRequestModal).vm.submit()
    expect(gpuSent()).toEqual({ 'a100-40g': 1, a6000: 0, k80: 0 })
    inForce.unmount()
  })

  it('says that a revocation cancels the change that waits, where one does', async () => {
    const wrapper = await mountPage([waiting, mockData.approved])
    await showing(wrapper, 'All')
    const text = messages['message.resource.limit.request.confirm.revoke.waiting']
    expect(text).toContain('cancelled')
    await click(wrapper, 'Revoke')
    expect(document.body.textContent).toContain(text)

    wrapper.findComponent(DecisionModal).vm.$emit('cancel')
    await lines(wrapper)[1].findAll('button').find(button => button.text() === 'Revoke').trigger('click')
    await flushPromises()
    expect(wrapper.findComponent(DecisionModal).props('request').id).toBe('r-approved')
    expect(document.body.textContent).not.toContain(text)
    wrapper.unmount()
  })

  it('shows nothing in force by a grant past its expiry, and offers what the state of the server allows', async () => {
    const lapsed = { ...mockData.approved, approvedexpiry: '2026-10-19T14:59:59+0000' }
    const wrapper = await mountPage([lapsed, { ...waiting, approvedexpiry: lapsed.approvedexpiry }])
    await showing(wrapper, 'All')

    expect(lines(wrapper).map(labels)).toEqual([
      ['Change', 'Revoke', 'Requests of the account', 'History'], ['Approve', 'Reject', 'Revoke', 'Requests of the account', 'History']
    ])
    expect(difference(wrapper, 'cpu', 'request')).toBe('0 → 32 (+32)')
    await click(wrapper, 'Change')
    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(modal.vm.form.expiry).toBe('2026-11-19')
    expect(difference(modal, 'cpu', 'request')).toBe('0 → 8 (+8)')
    wrapper.unmount()
  })

  it('asks for the date in the difference while it is required and empty', async () => {
    const wrapper = await mountPage([waiting])
    await click(wrapper, 'Approve')
    const modal = wrapper.findComponent(ApproveRequestModal)
    modal.vm.form.expiry = null
    await flushPromises()
    expect(difference(modal, 'expiry', 'request')).toBe('2026-11-30 → choose a date')
    wrapper.unmount()
  })

  describe('a dialog opened while another is being fetched', () => {
    const held = async (now) => {
      const mocks = { $message: message(), $notifyError: jest.fn() }
      const wrapper = await mountPage([mockData.approved, waiting], [], { mocks })
      await showing(wrapper, 'All')
      const release = {}
      const answer = answers([{ ...mockData.approved, ...now }, waiting], [])
      getAPI.mockImplementation((command, params) => params.id === 'r-approved'
        ? new Promise((resolve, reject) => Object.assign(release, { resolve: () => resolve(answer(command, params)), reject }))
        : answer(command, params))
      await click(wrapper, 'Change')
      return { wrapper, mocks, release }
    }

    it('is not replaced by the late answer', async () => {
      const { wrapper, release } = await held({})
      await click(wrapper, 'Approve')
      release.resolve()
      await flushPromises()

      const modal = wrapper.findComponent(ApproveRequestModal)
      expect(modal.props('request').id).toBe('r-waiting')
      expect(modal.props('amends')).toBe(false)
      wrapper.unmount()
    })

    it.each([['says that the request moved', 'resolve'], ['fails', 'reject']])('is not closed by a late answer that %s', async (what, how) => {
      const { wrapper, mocks, release } = await held({ revision: 9 })
      await click(wrapper, 'Reject')
      release[how](new Error('late'))
      await flushPromises()

      expect(wrapper.findComponent(DecisionModal).props('request').id).toBe('r-waiting')
      expect(wrapper.findComponent(ApproveRequestModal).props('request')).toBeNull()
      expect(mocks.$message.warning).not.toHaveBeenCalled()
      wrapper.unmount()
    })
  })

  it('opens the history of a request on its line', async () => {
    const wrapper = await mountPage([waiting])
    await buttonLabelled(wrapper, 'History').trigger('click')
    await flushPromises()

    expect(getAPI).toHaveBeenCalledWith('listResourceLimitRequestChanges', { id: 'r-waiting' })
    expect(wrapper.findAll('.journal-entry')).toHaveLength(4)
    expect(wrapper.findComponent(QuotaDifference).exists()).toBe(true)
    wrapper.unmount()
  })

  it('keeps every dialog above the drawer with the requests of the account', async () => {
    const wrapper = await mountPage([waiting])
    const drawer = wrapper.findComponent({ name: 'ADrawer' }).props('zIndex') || 1000
    const dialogs = wrapper.findAllComponents({ name: 'AModal' })
    expect(dialogs).toHaveLength(2)
    dialogs.forEach(dialog => expect(dialog.props('zIndex')).toBeGreaterThan(drawer))
    wrapper.unmount()
  })

  it('says when the change of a line was asked for, with its reason', async () => {
    const wrapper = await mountPage([waiting, mockData.pending])
    const asked = lines(wrapper).map(line => line.find('.request-ask'))
    expect(asked[0].text()).toContain('19 Oct 2026')
    expect(asked[0].text()).toContain('Reason for the change: one GPU is enough')
    expect(asked[1].exists()).toBe(false)
    wrapper.unmount()
  })

  describe('a grant that the server would refuse', () => {
    const same = messages['message.resource.limit.request.nothing.differs']
    const zero = messages['message.resource.limit.request.all.zero']
    const blocked = () => {
      const note = document.querySelector('.approve-unsendable')
      return note && note.textContent.trim()
    }
    const okButton = (modal) => modal.findComponent({ name: 'AModal' }).props('okButtonProps')
    const open = async (request, label) => {
      const wrapper = await mountPage([request], [], { mocks: { $message: message() } })
      await showing(wrapper, 'All')
      await click(wrapper, label)
      return { wrapper, modal: wrapper.findComponent(ApproveRequestModal) }
    }
    const inForce = { cpu: 8, memoryGib: 32, storage: 500, gpu: { 'a100-40g': 2, a6000: 0 }, expiry: '2026-11-30' }
    const nothing = { cpu: 0, memoryGib: 0, storage: 0, gpu: { 'a100-40g': 0, a6000: 0 } }

    it.each([['Change', mockData.approved], ['Approve', waiting]])('is not sent by %s: what is in force, or all zeros', async (label, request) => {
      const { wrapper, modal } = await open(request, label)
      Object.assign(modal.vm.form, { ...inForce, comment: 'why' })
      await flushPromises()
      expect(blocked()).toBe(same)
      expect(okButton(modal)).toEqual({ disabled: true })
      await modal.vm.submit()

      Object.assign(modal.vm.form, nothing)
      await flushPromises()
      expect(blocked()).toBe(zero)
      await modal.vm.submit()
      expect(postAPI).not.toHaveBeenCalled()

      modal.vm.form.cpu = 9
      await flushPromises()
      expect(blocked()).toBeNull()
      expect(okButton(modal)).toEqual({ disabled: false })
      await modal.vm.submit()
      expect(postAPI).toHaveBeenCalledTimes(1)
      wrapper.unmount()
    })

    it('is sent for the values of a grant that has ended, and for a first request', async () => {
      const ended = await open({ ...mockData.approved, state: 'Expired' }, 'Change')
      expect(blocked()).toBeNull()
      ended.wrapper.unmount()

      const first = await open(mockData.pending, 'Approve')
      Object.assign(first.modal.vm.form, nothing)
      await flushPromises()
      expect(blocked()).toBeNull()
      first.wrapper.unmount()
    })
  })

  it('marks the comment as required for a change, and not for an approval', async () => {
    const wrapper = await mountPage([mockData.approved, waiting])
    await showing(wrapper, 'All')
    await click(wrapper, 'Change')
    expect(document.querySelector('.approve-comment .approve-required')).not.toBeNull()
    wrapper.findComponent(ApproveRequestModal).vm.$emit('cancel')
    await click(wrapper, 'Approve')
    expect(document.querySelector('.approve-comment .approve-required')).toBeNull()
    wrapper.unmount()
  })
})
