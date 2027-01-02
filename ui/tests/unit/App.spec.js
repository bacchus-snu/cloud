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

import dayjs from 'dayjs'

import mockAxios from '../mock/mockAxios'
import common from '../common'
import App from '@/App'

jest.mock('axios', () => mockAxios)
jest.mock('@/vue-app', () => ({ vueProps: { $localStorage: { set: jest.fn(), get: jest.fn(() => null) } } }))

describe('App.vue', () => {
  const mountApp = (language) => {
    window.less = { modifyVars: jest.fn() }
    jest.spyOn(console, 'log').mockImplementation(() => {})
    return common.createFactory(App, {
      i18n: common.createMockI18n(language, { en: {}, ko_KR: {}, fr_FR: {} }),
      store: common.createMockStore(),
      mocks: { $config: { theme: {} } },
      stubs: { 'router-view': { template: '<div><a-date-picker /><a-pagination :total="100" showSizeChanger /></div>' } }
    })
  }
  const shown = (wrapper) => [wrapper.find('input').attributes('placeholder'), wrapper.find('.ant-select-selection-item').text()]

  afterEach(() => {
    jest.restoreAllMocks()
  })

  it('gives the widgets the chosen language, also when it is changed', async () => {
    const wrapper = mountApp('en')
    expect(shown(wrapper)).toEqual(['Select date', '10 / page'])
    wrapper.vm.$i18n.locale = 'ko_KR'
    await wrapper.vm.$nextTick()
    expect(shown(wrapper)).toEqual(['날짜 선택', '10 / 쪽'])
    wrapper.vm.$i18n.locale = 'en'
    await wrapper.vm.$nextTick()
    expect(shown(wrapper)).toEqual(['Select date', '10 / page'])
    wrapper.unmount()
  })

  it('gives them English in a language it has no strings of theirs for', () => {
    const wrapper = mountApp('fr_FR')
    expect(shown(wrapper)).toEqual(['Select date', '10 / page'])
    wrapper.unmount()
  })

  it('has the Korean names of the months and days for the pickers, and leaves other dates as they are', () => {
    expect(dayjs('2027-01-02').locale('ko').format('MMMM dddd')).toBe('1월 토요일')
    expect(dayjs.locale()).toBe('en')
  })
})
