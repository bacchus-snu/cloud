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
import { message, notification } from 'ant-design-vue'
import settle from 'axios/lib/core/settle'

import common from '../../../common'
import mockData from '../../../mockData/ResourceLimitRequest.mock.json'
import messages from '@public/locales/en.json'
import { axios } from '@/utils/request'
import Approvals from '@/views/resourcerequest/Approvals'
import ApproveRequestModal from '@/views/resourcerequest/ApproveRequestModal'

jest.mock('@/vue-app', () => ({ vueProps: { $localStorage: { set: jest.fn(), get: jest.fn(() => null) }, $config: {} } }))

// The api helper, the http client and the error notice are the real ones; only the wire is replaced.
describe('a refusal of the server, as the api helper rejects with it', () => {
  const grant = { ...mockData.approved, effective: mockData.effective, baseline: mockData.baseline }
  const errortext = 'The expiry date 2026-10-01 is in the past'
  let listed
  let sent

  beforeEach(() => {
    jest.spyOn(console, 'warn').mockImplementation(() => {})
    jest.spyOn(console, 'log').mockImplementation(() => {})
    jest.spyOn(Date, 'now').mockReturnValue(Date.parse(mockData.now))
    listed = [grant]
    sent = []
    axios.defaults.adapter = (config) => new Promise((resolve, reject) => {
      const posted = new URLSearchParams(config.data || '')
      const refused = posted.get('command') === 'amendResourceLimitRequest'
      sent.push(config.params ? config.params.command : posted.get('command'))
      const data = refused
        ? { amendresourcelimitrequestresponse: { uuidList: [], errorcode: 431, cserrorcode: 4350, errortext } }
        : { listresourcelimitrequestsresponse: { count: listed.length, resourcelimitrequest: listed } }
      settle(resolve, reject, { status: refused ? 431 : 200, statusText: '', headers: {}, config, data: JSON.stringify(data) })
    })
  })

  afterEach(() => {
    notification.destroy()
    message.destroy()
    document.body.innerHTML = ''
    jest.restoreAllMocks()
  })

  const refuse = async (now) => {
    const wrapper = common.createFactory(Approvals, {
      router: common.createMockRouter(),
      i18n: common.createMockI18n('en', { en: messages }),
      store: common.createMockStore({ user: { apis: mockData.approverApis, features: mockData.features, info: { accountid: 'acc-me' } } })
    })
    await flushPromises()
    await wrapper.findAll('button').find(button => button.text() === 'Change').trigger('click')
    await flushPromises()
    const modal = wrapper.findComponent(ApproveRequestModal)
    expect(modal.props('request').id).toBe('r-approved')
    Object.assign(modal.vm.form, { cpu: 9, comment: 'typed' })
    listed = now
    await modal.vm.submit()
    await flushPromises()
    await flushPromises()
    return { wrapper, modal }
  }

  it('is shown in the words of the server, and keeps the dialog while the request is as it was', async () => {
    const { wrapper, modal } = await refuse([grant])

    expect(sent).toEqual(['listResourceLimitRequests', 'listResourceLimitRequests', 'amendResourceLimitRequest', 'listResourceLimitRequests', 'listResourceLimitRequests'])
    expect(document.body.textContent).toContain(errortext)
    expect(modal.props('request').id).toBe('r-approved')
    expect(modal.vm.form.comment).toBe('typed')
    wrapper.unmount()
  })

  it('gives way to our own message, and closes the dialog, when the request moved', async () => {
    const { wrapper, modal } = await refuse([{ ...grant, state: 'Revoked', revision: 2 }])

    expect(document.body.textContent).not.toContain(errortext)
    expect(document.body.textContent).toContain(messages['message.resource.limit.request.moved'])
    expect(modal.props('request')).toBeNull()
    wrapper.unmount()
  })
})
