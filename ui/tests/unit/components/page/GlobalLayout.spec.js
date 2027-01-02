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
import GlobalLayout from '@/components/page/GlobalLayout'
import AnnouncementBanner from '@/components/header/AnnouncementBanner'

jest.mock('axios', () => mockAxios)
jest.mock('@/api', () => ({ getAPI: jest.fn(), postAPI: jest.fn(), callAPI: jest.fn() }))
jest.mock('@/store', () => ({ getters: { features: {}, apis: {}, userInfo: {}, zones: [], project: {} } }))
jest.mock('@/vue-app', () => ({ vueProps: { $localStorage: { set: jest.fn(), get: jest.fn(() => null) }, $config: {} } }))

describe('Components > Page > GlobalLayout.vue', () => {
  let observers
  let bottom
  let wrapper
  let resized

  const bannersResize = async () => {
    observers.forEach(observer => observer.callback())
    await wrapper.vm.$nextTick()
  }
  const scrollTo = async (y, height) => {
    bottom = height - y
    window.dispatchEvent(new Event('scroll'))
    await wrapper.vm.$nextTick()
  }
  const tops = () => ['global-header', 'side-menu'].map(name => wrapper.find(name + '-stub').element.style.getPropertyValue('top'))

  beforeEach(async () => {
    jest.spyOn(console, 'warn').mockImplementation(() => {})
    observers = []
    bottom = 0
    window.ResizeObserver = jest.fn().mockImplementation(callback => {
      const observer = { callback, observe: jest.fn(), disconnect: jest.fn() }
      observers.push(observer)
      return observer
    })
    wrapper = common.createFactory(GlobalLayout, {
      store: common.createMockStore({
        app: { device: 'desktop', layout: 'sidemenu', theme: 'light', sidebar: true, fixedHeader: true, fixSiderbar: true },
        user: { apis: {}, info: {} },
        permission: { addRouters: [{ path: '/', children: [] }] }
      }, { SetDarkMode: jest.fn() }),
      i18n: common.createMockI18n(),
      mocks: { $config: { theme: {} } },
      stubs: {
        AnnouncementBanner: true,
        ResourceLimitExpiryBanner: true,
        InstanceAccessModal: true,
        SideMenu: true,
        GlobalHeader: true,
        GlobalFooter: true,
        Drawer: true,
        Setting: true,
        AAffix: { template: '<div><slot /></div>' }
      }
    })
    wrapper.find('.layout-banners').element.getBoundingClientRect = () => ({ bottom })
    await wrapper.vm.$nextTick()
    resized = jest.fn()
    window.addEventListener('resize', resized)
  })

  afterEach(() => {
    window.removeEventListener('resize', resized)
    delete window.ResizeObserver
    jest.restoreAllMocks()
  })

  it('watches the height of both banners', () => {
    const banners = wrapper.find('.layout-banners')
    expect(banners.find('announcement-banner-stub').exists()).toBe(true)
    expect(banners.find('resource-limit-expiry-banner-stub').exists()).toBe(true)
    expect(observers).toHaveLength(1)
    expect(observers[0].observe).toHaveBeenCalledWith(banners.element)
    wrapper.unmount()
  })

  it('starts the fixed header and side menu below the banners, however high they are, and at the top once they are closed', async () => {
    expect(tops()).toEqual(['0px', '0px'])
    for (const height of [38, 114, 0]) {
      bottom = height
      await bannersResize()
      expect(tops()).toEqual([height + 'px', height + 'px'])
    }
    wrapper.unmount()
  })

  it('has every affixed toolbar measured again when the height of the banners changes, and not for a scroll', async () => {
    await bannersResize()
    expect(resized).toHaveBeenCalledTimes(1)
    await scrollTo(10, 38)
    expect(resized).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it('moves the header and the side menu up with the banners as they scroll away', async () => {
    bottom = 38
    await bannersResize()
    await scrollTo(10, 38)
    expect(tops()).toEqual(['28px', '28px'])
    await scrollTo(500, 38)
    expect(tops()).toEqual(['0px', '0px'])
    await scrollTo(0, 38)
    expect(tops()).toEqual(['38px', '38px'])
    wrapper.unmount()
  })

  it('stops watching when it is gone', () => {
    const removed = jest.spyOn(window, 'removeEventListener')
    wrapper.unmount()
    expect(observers[0].disconnect).toHaveBeenCalledTimes(1)
    expect(removed.mock.calls.map(([type]) => type)).toContain('scroll')
  })

  it('has an announcement that scrolls with the page, as the header below it does', () => {
    wrapper.unmount()
    const banner = common.createFactory(AnnouncementBanner, {
      store: common.createMockStore(),
      mocks: { $config: { announcementBanner: { enabled: true, message: 'The beta has started.' } } }
    })
    return banner.vm.$nextTick().then(() => {
      expect(banner.text()).toContain('The beta has started.')
      expect(banner.findComponent({ name: 'AAffix' }).exists()).toBe(false)
      banner.unmount()
    })
  })
})
