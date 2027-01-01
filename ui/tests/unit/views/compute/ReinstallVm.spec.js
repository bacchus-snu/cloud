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

import fs from 'fs'
import path from 'path'
import { flushPromises } from '@vue/test-utils'

import common from '../../../common'
import { getAPI, postAPI } from '@/api'
import ReinstallVm from '@/views/compute/ReinstallVm'
import minimalUser from '../../../mockData/MinimalUserApis.mock.json'

jest.mock('@/api', () => ({ getAPI: jest.fn(), postAPI: jest.fn(), callAPI: jest.fn() }))
jest.mock('@/store', () => ({
  getters: { features: {}, apis: {}, userInfo: { roletype: 'User', domainid: 'd-1', account: 'student', accountid: 'acc-1' }, zones: [] }
}))
jest.mock('@/vue-app', () => ({ vueProps: { $localStorage: { set: jest.fn(), get: jest.fn(() => null) }, $config: {} } }))

const en = JSON.parse(fs.readFileSync(path.join(__dirname, '../../../../public/locales/en.json'), 'utf8'))
const ko = JSON.parse(fs.readFileSync(path.join(__dirname, '../../../../public/locales/ko_KR.json'), 'utf8'))
const GiB = 1024 * 1024 * 1024

const vm = { id: 'vm-1', name: 'lab', zoneid: 'z-1', account: 'student', domainid: 'd-1', templateid: 't-current' }

let state

const answer = (command, params = {}) => {
  switch (command) {
    case 'listCapabilities':
      return { listcapabilitiesresponse: { capability: state.capabilities } }
    case 'listResourceLimits':
      return { listresourcelimitsresponse: { resourcelimit: [] } }
    case 'listAccounts':
      return { listaccountsresponse: { account: [{ id: 'acc-1', remainingstoragequota: state.remaining, taggedresources: [] }] } }
    case 'listTemplates':
      return params.id === 't-current'
        ? { listtemplatesresponse: { count: 1, template: [{ id: 't-current', size: state.currentGiB * GiB }] } }
        : { listtemplatesresponse: { count: 0 } }
    case 'listDiskOfferings':
      return { listdiskofferingsresponse: { count: 0 } }
    case 'listVolumes':
      return state.rootGiB === undefined
        ? { listvolumesresponse: {} }
        : { listvolumesresponse: { count: 1, volume: [{ id: 'vol-root', type: 'ROOT', virtualmachineid: params.virtualmachineid, size: state.rootGiB * GiB, templateid: state.rootTemplate === undefined ? 't-current' : state.rootTemplate, templatedisplaytext: state.rootTemplateText }] } }
    case 'listOsCategories':
      return { listoscategoriesresponse: { oscategory: [{ id: 'c-1', name: 'Linux' }] } }
    default:
      return {}
  }
}

const open = async (without = [], { features = {}, locale = 'en', resource = vm, real = [], config = {} } = {}) => {
  const apis = Object.fromEntries(minimalUser.apis.filter(name => !without.includes(name)).map(name => [name, {
    params: name === 'restoreVirtualMachine' ? ['diskofferingid', 'rootdisksize', 'expunge'].map(param => ({ name: param, description: param })) : []
  }]))
  global.allowedApis = apis
  const store = common.createMockStore({ user: { apis, info: { roletype: 'User', domainid: 'd-1', account: 'student', accountid: 'acc-1' }, features } })
  const $pollJob = jest.fn()
  const wrapper = common.createFactory(ReinstallVm, {
    store,
    i18n: common.createMockI18n(locale, { en, ko_KR: ko }),
    props: { resource },
    provide: { parentFetchData: jest.fn() },
    mocks: { $config: config, $pollJob, $notifyError: jest.fn() },
    stubs: Object.fromEntries(['OsBasedImageSelection', 'TemplateIsoSelection', 'DiskOfferingSelection', 'DiskSizeSelection']
      .filter(name => !real.includes(name)).map(name => [name, true]))
  })
  await flushPromises()
  await flushPromises()
  wrapper.$pollJob = $pollJob
  return wrapper
}

const sizeInput = (wrapper) => wrapper.findAllComponents({ name: 'DiskSizeSelection' }).find(input => input.props('inputDecorator') === 'rootdisksize')

describe('ReinstallVm root disk size', () => {
  beforeEach(() => {
    jest.clearAllMocks()
    state = { capabilities: { rootdisksizemin: 10, rootdisksizedefault: 20 }, remaining: 77, currentGiB: 5, rootGiB: 50 }
    getAPI.mockImplementation((command, params) => command in global.allowedApis
      ? Promise.resolve(answer(command, params))
      : Promise.reject(Object.assign(new Error(command + ' is not available'), { response: { status: 432, headers: {} } })))
    postAPI.mockImplementation(() => Promise.resolve({ restorevmresponse: { jobid: 'job-1' } }))
  })

  it('bounds the new root size as the OS-disk step does: the floor and default from listCapabilities, the remaining storage quota above', async () => {
    const wrapper = await open()
    await wrapper.setData({ overrideDiskSize: true })
    await flushPromises()
    const input = sizeInput(wrapper)
    expect(input.props('minDiskSize')).toBe(10)
    expect(input.props('initialDiskSize')).toBe(20)
    expect(input.props('maxDiskSize')).toBe(77 + 50)
  })

  it('lets the new root take the quota that is left and the root it replaces, as the server counts the change', async () => {
    state.remaining = 0
    state.rootGiB = 50
    const wrapper = await open()
    await wrapper.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(getAPI).toHaveBeenCalledWith('listVolumes', expect.objectContaining({ virtualmachineid: 'vm-1', type: 'ROOT' }))
    expect(sizeInput(wrapper).props('maxDiskSize')).toBe(50)

    state.remaining = 10
    state.rootGiB = 20
    const other = await open()
    await other.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(sizeInput(other).props('maxDiskSize')).toBe(30)
  })

  it('leaves the size unbounded above while the root it replaces is unknown', async () => {
    state.rootGiB = undefined
    const unreadable = await open()
    await unreadable.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(sizeInput(unreadable).props('maxDiskSize')).toBeNull()

    state.rootGiB = 50
    getAPI.mockClear()
    const denied = await open(['listVolumes'])
    await denied.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(getAPI.mock.calls.map(call => call[0])).not.toContain('listVolumes')
    expect(sizeInput(denied).props('maxDiskSize')).toBeNull()
  })

  it('labels the switch with what it does: it changes the size of the OS disk', async () => {
    const wrapper = await open()
    expect(wrapper.text()).toContain(en['label.os.disk.size.change'])
    expect(en['label.os.disk.size.change']).not.toBe(en['label.os.disk'])
  })

  it('raises the floor to the size of the template it is reinstalled from, the chosen one first', async () => {
    state.currentGiB = 31
    const current = await open()
    await current.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(sizeInput(current).props('minDiskSize')).toBe(31)
    expect(sizeInput(current).props('initialDiskSize')).toBe(31)

    state.currentGiB = 5
    const wrapper = await open()
    wrapper.vm.options.templates = { executable: { count: 1, template: [{ id: 't-12', size: 12.5 * GiB }] } }
    wrapper.vm.updateFieldValue('templateid', 't-12')
    await wrapper.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(sizeInput(wrapper).props('minDiskSize')).toBe(13)
    expect(sizeInput(wrapper).props('initialDiskSize')).toBe(20)
  })

  it('leaves the size unbounded above when the quota is unlimited, and sends the size chosen', async () => {
    state.remaining = -1
    const wrapper = await open()
    await wrapper.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(sizeInput(wrapper).props('maxDiskSize')).toBeNull()

    wrapper.vm.updateFieldValue('overrideRootDiskSize', 40)
    wrapper.vm.handleSubmit()
    await flushPromises()
    expect(postAPI.mock.calls[0][0]).toBe('restoreVirtualMachine')
    expect(postAPI.mock.calls[0][1]).toMatchObject({ virtualmachineid: 'vm-1', rootdisksize: 40 })
  })

  it('calls only commands the student role keeps', async () => {
    await open()
    expect(getAPI.mock.calls.map(call => call[0]).filter(command => !minimalUser.apis.includes(command))).toEqual([])
    expect(getAPI.mock.calls.map(call => call[0])).toEqual(expect.arrayContaining(['listCapabilities', 'listAccounts', 'listResourceLimits', 'listVolumes']))
  })

  it('does not call the quota lists when the role lacks them, and then bounds nothing above', async () => {
    const wrapper = await open(['listAccounts', 'listResourceLimits'])
    await wrapper.setData({ overrideDiskSize: true })
    await flushPromises()
    expect(getAPI.mock.calls.map(call => call[0])).not.toContain('listAccounts')
    expect(sizeInput(wrapper).props('maxDiskSize')).toBeNull()
    expect(sizeInput(wrapper).props('minDiskSize')).toBe(10)
  })
})

describe('ReinstallVm names the instance', () => {
  beforeEach(() => {
    jest.clearAllMocks()
    state = { capabilities: { rootdisksizemin: 10, rootdisksizedefault: 20 }, remaining: 77, currentGiB: 5, rootGiB: 50 }
    getAPI.mockImplementation((command, params) => Promise.resolve(answer(command, params)))
    postAPI.mockImplementation(() => Promise.resolve({ restorevmresponse: { jobid: 'job-1' } }))
  })

  it('by its visible name in the notice of the job, and never by its hostname', async () => {
    const wrapper = await open([], { resource: { ...vm, name: 'i-2-34-VM', displayname: 'lab' } })
    wrapper.vm.handleSubmit()
    await flushPromises()
    const notice = JSON.stringify(Object.fromEntries(Object.entries(wrapper.$pollJob.mock.calls[0][0]).filter(([, value]) => typeof value !== 'function')))
    expect(notice).toContain('lab')
    expect(notice).not.toContain('i-2-34-VM')
  })

  it('by its hostname when it has no visible name', async () => {
    const wrapper = await open([], { resource: { ...vm, name: 'old-vm' } })
    wrapper.vm.handleSubmit()
    await flushPromises()
    expect(wrapper.$pollJob.mock.calls[0][0].loadingMessage).toContain('old-vm')
  })
})

describe('ReinstallVm when the cloud deletes a volume at once', () => {
  beforeEach(() => {
    jest.clearAllMocks()
    state = { capabilities: { rootdisksizemin: 10, rootdisksizedefault: 20 }, remaining: 77, currentGiB: 5, rootGiB: 50 }
    getAPI.mockImplementation((command, params) => command in global.allowedApis
      ? Promise.resolve(answer(command, params))
      : Promise.reject(Object.assign(new Error(command + ' is not available'), { response: { status: 432, headers: {} } })))
  })

  const warning = (wrapper) => wrapper.find('.ant-alert').text()

  it('says that the current root disk is replaced and deleted at once and cannot be recovered', async () => {
    state.capabilities = { ...state.capabilities, expungeondestroy: true }
    const wrapper = await open()
    expect(warning(wrapper)).toContain(en['message.reinstall.vm.now'])
    expect(en['message.reinstall.vm.now']).toMatch(/deleted at once/)
    expect(en['message.reinstall.vm.now']).toMatch(/cannot be recovered/)
    expect(warning(wrapper)).toContain(en['message.reinstall.vm'])
  })

  it('says nothing more when the server keeps replaced disks or does not say', async () => {
    for (const capabilities of [{}, { expungeondestroy: false }]) {
      state.capabilities = { rootdisksizemin: 10, ...capabilities }
      const wrapper = await open()
      expect(warning(wrapper)).toContain(en['message.reinstall.vm'])
      expect(warning(wrapper)).not.toContain(en['message.reinstall.vm.now'])
    }
  })

  it('goes by what the server says, and by the session when the server cannot be asked', async () => {
    state.capabilities = { expungeondestroy: false }
    const stale = await open([], { features: { expungeondestroy: true } })
    expect(warning(stale)).not.toContain(en['message.reinstall.vm.now'])

    getAPI.mockImplementation((command, params) => command === 'listCapabilities'
      ? Promise.reject(new Error('down'))
      : Promise.resolve(answer(command, params)))
    const fallback = await open([], { features: { expungeondestroy: true } })
    expect(warning(fallback)).toContain(en['message.reinstall.vm.now'])
  })

  const expungeSwitch = (wrapper) => wrapper.findAll('.ant-form-item').find(item => item.text().includes(en['label.expunge']))
  const reinstall = async (wrapper) => {
    postAPI.mockImplementation(() => Promise.resolve({ restorevmresponse: { jobid: 'job-1' } }))
    wrapper.vm.handleSubmit()
    await flushPromises()
    return postAPI.mock.calls[0][1]
  }

  it('shows no expunge switch and sends no expunge parameter, since the replaced disk goes at once', async () => {
    state.capabilities = { ...state.capabilities, expungeondestroy: true }
    const wrapper = await open()
    expect(expungeSwitch(wrapper)).toBeUndefined()
    const params = await reinstall(wrapper)
    expect(params).toMatchObject({ virtualmachineid: 'vm-1' })
    expect(params).not.toHaveProperty('expunge')
  })

  it('keeps the expunge switch and its parameter while the server keeps replaced disks or does not say', async () => {
    for (const capabilities of [{}, { expungeondestroy: false }]) {
      jest.clearAllMocks()
      state.capabilities = { rootdisksizemin: 10, ...capabilities }
      const wrapper = await open()
      expect(expungeSwitch(wrapper)).toBeDefined()
      await wrapper.setData({ expungeDisk: true })
      const params = await reinstall(wrapper)
      expect(params.expunge).toBe(true)
    }
  })

  it('goes by the session for the switch when the server cannot be asked', async () => {
    getAPI.mockImplementation((command, params) => command === 'listCapabilities'
      ? Promise.reject(new Error('down'))
      : Promise.resolve(answer(command, params)))
    const wrapper = await open([], { features: { expungeondestroy: true } })
    expect(expungeSwitch(wrapper)).toBeUndefined()
  })

  it('is worded in Korean', async () => {
    state.capabilities = { expungeondestroy: true }
    const wrapper = await open([], { locale: 'ko_KR' })
    expect(ko['message.reinstall.vm.now']).toBeTruthy()
    expect(ko['message.reinstall.vm.now']).not.toBe(en['message.reinstall.vm.now'])
    expect(warning(wrapper)).toContain(ko['message.reinstall.vm.now'])
  })
})

describe('ReinstallVm lists the templates the offering runs', () => {
  const tagged = (id, types) => ({ id, size: 5 * GiB, tags: types ? [{ key: 'gpu', value: types }] : [] })
  const templates = [tagged('t-plain'), tagged('t-a6000', 'a6000'), tagged('t-gtx', 'gtx1080')]

  const listedFor = async (offering) => {
    getAPI.mockImplementation((command, params) => Promise.resolve(command === 'listServiceOfferings'
      ? { listserviceofferingsresponse: { count: 1, serviceoffering: [offering] } }
      : answer(command, params)))
    const wrapper = await open([], { resource: { ...vm, serviceofferingid: offering.id } })
    wrapper.vm.options.templates = { executable: { count: 3, template: templates } }
    await flushPromises()
    return wrapper.vm.fittingTemplates.executable.template.map(template => template.id)
  }

  beforeEach(() => {
    jest.clearAllMocks()
    state = { capabilities: {}, remaining: 77, currentGiB: 5, rootGiB: 50 }
  })

  it('every one for an offering without a GPU', async () => {
    expect(await listedFor({ id: 'o-cpu', hosttags: 'cpu' })).toEqual(['t-plain', 't-a6000', 't-gtx'])
  })

  it('only those made for its GPU type for an offering with a GPU', async () => {
    expect(await listedFor({ id: 'o-gpu', hosttags: 'a6000', vgpuprofileid: 'p-1' })).toEqual(['t-a6000'])
  })
})

describe('ReinstallVm takes the template of the root volume for the present image', () => {
  const tagged = (id, types) => ({ id, displaytext: id, size: 5 * GiB, tags: types ? [{ key: 'gpu', value: types }] : [] })
  const templates = [tagged('t-first'), tagged('t-plain'), tagged('t-nvidia', 'a6000')]
  const gpuOffering = { id: 'o-gpu', hosttags: 'a6000', vgpuprofileid: 'p-1' }
  const cpuOffering = { id: 'o-cpu', hosttags: 'cpu' }

  const legacy = { real: ['TemplateIsoSelection'], config: { imageSelectionInterface: 'legacy' } }

  const show = async (offering, { without = [], real = ['OsBasedImageSelection'], config = {}, resource = {}, volumes, lookup } = {}) => {
    getAPI.mockImplementation((command, params) => {
      if (command === 'listServiceOfferings') {
        return Promise.resolve({ listserviceofferingsresponse: { count: 1, serviceoffering: [offering] } })
      }
      if (command === 'listTemplates' && !params.id) {
        return Promise.resolve({ listtemplatesresponse: { count: templates.length, template: templates } })
      }
      if (command === 'listTemplates') {
        return lookup ? lookup() : Promise.resolve({ listtemplatesresponse: { count: 1, template: templates.filter(t => t.id === params.id) } })
      }
      if (command === 'listVolumes' && volumes) {
        return volumes()
      }
      return Promise.resolve(answer(command, params))
    })
    const wrapper = await open(without, { resource: { ...vm, templateid: 't-plain', serviceofferingid: offering.id, ...resource }, real, config })
    await flushPromises()
    return wrapper
  }

  const presentChoice = (wrapper) => wrapper.find('.present-image')
  const keepChosen = (wrapper) => presentChoice(wrapper).classes().includes('ant-radio-wrapper-checked')
  const okButton = (wrapper) => wrapper.findAll('button').find(button => button.text() === en['label.ok'])
  const listed = (wrapper) => wrapper.findAll('.ant-list .ant-radio-wrapper')
  const checkedInList = (wrapper) => wrapper.findAll('.ant-list .ant-radio-wrapper-checked')

  const submit = async (wrapper) => {
    wrapper.vm.handleSubmit()
    await flushPromises()
    return postAPI.mock.calls[postAPI.mock.calls.length - 1][1]
  }

  beforeEach(() => {
    jest.clearAllMocks()
    state = { capabilities: {}, remaining: 77, currentGiB: 5, rootGiB: 50, rootTemplate: 't-nvidia', rootTemplateText: 'Ubuntu NVIDIA' }
    postAPI.mockImplementation(() => Promise.resolve({ restorevmresponse: { jobid: 'job-1' } }))
  })

  it('so a GPU instance with a replaced root has the root\'s image as the present one, and the instance\'s is not offered', async () => {
    const wrapper = await show(gpuOffering)
    expect(presentChoice(wrapper).text()).toContain('Ubuntu NVIDIA')
    expect(wrapper.vm.fittingTemplates.executable.template.map(t => t.id)).toEqual(['t-nvidia'])
    expect(getAPI).toHaveBeenCalledWith('listTemplates', expect.objectContaining({ id: 't-nvidia' }))
  })

  it('and sends no template while the chosen one is the present one, in either image selection', async () => {
    for (const options of [{}, legacy]) {
      const wrapper = await show(cpuOffering, options)
      expect(await submit(wrapper)).not.toHaveProperty('templateid')
    }
  })

  it('and sends the template chosen instead of the present one', async () => {
    const wrapper = await show(cpuOffering)
    wrapper.vm.updateFieldValue('templateid', 't-plain')
    expect((await submit(wrapper)).templateid).toBe('t-plain')
  })

  it('and chooses nothing when a root without a template is not of an ISO install', async () => {
    state.rootTemplate = null
    for (const options of [{}, legacy]) {
      const wrapper = await show(cpuOffering, { ...options, resource: { templateformat: 'QCOW2' } })
      expect(wrapper.findAllComponents({ name: options.real ? 'TemplateIsoSelection' : 'OsBasedImageSelection' })).toHaveLength(1)
      expect(await submit(wrapper)).not.toHaveProperty('templateid')
    }
  })

  it('but sends the ISO of an instance installed from one, which the server cannot tell from the root', async () => {
    state.rootTemplate = null
    for (const options of [{}, legacy]) {
      const wrapper = await show(cpuOffering, { ...options, resource: { templateid: 't-iso', templateformat: 'ISO' } })
      expect((await submit(wrapper)).templateid).toBe('t-iso')
    }
  })

  it('and chooses nothing when the root volume cannot be read', async () => {
    const resource = { templateformat: 'ISO' }
    for (const options of [{ without: ['listVolumes'] }, { volumes: () => Promise.reject(new Error('down')) }]) {
      for (const selection of [{}, legacy]) {
        const wrapper = await show(cpuOffering, { ...options, ...selection, resource })
        expect(await submit(wrapper)).not.toHaveProperty('templateid')
      }
    }
  })

  it('names the present image, chosen from the start, and leaves the list unchosen', async () => {
    for (const options of [{}, legacy]) {
      const wrapper = await show(cpuOffering, options)
      expect(presentChoice(wrapper).text()).toBe(en['label.reinstall.vm.same.image'] + ': Ubuntu NVIDIA')
      expect(keepChosen(wrapper)).toBe(true)
      expect(checkedInList(wrapper)).toHaveLength(0)
      expect(wrapper.find('.present-image-removed').exists()).toBe(false)
    }
  })

  it('names the present image also when it is hidden from the user, and sends nothing for it', async () => {
    state.rootTemplate = 't-old'
    const wrapper = await show(cpuOffering, { lookup: () => Promise.reject(Object.assign(new Error('denied'), { response: { status: 531 } })) })
    expect(listed(wrapper).map(row => row.text()).join()).not.toContain('Ubuntu NVIDIA')
    expect(presentChoice(wrapper).text()).toContain('Ubuntu NVIDIA')
    expect(keepChosen(wrapper)).toBe(true)
    expect(wrapper.find('.present-image-removed').exists()).toBe(false)
    expect(await submit(wrapper)).not.toHaveProperty('templateid')
  })

  it('says that a removed image is gone, and sends nothing until a template is chosen', async () => {
    state.rootTemplate = 't-gone'
    const wrapper = await show(cpuOffering, { lookup: () => Promise.resolve({ listtemplatesresponse: {} }) })
    expect(wrapper.find('.present-image-removed').text()).toContain(en['message.reinstall.vm.image.removed'])
    expect(presentChoice(wrapper).exists()).toBe(false)
    expect(okButton(wrapper).attributes('disabled')).toBeDefined()
    wrapper.vm.handleSubmit()
    await flushPromises()
    expect(postAPI).not.toHaveBeenCalled()

    await listed(wrapper)[1].find('input').setValue()
    await flushPromises()
    expect(okButton(wrapper).attributes('disabled')).toBeUndefined()
    expect((await submit(wrapper)).templateid).toBe('t-plain')
  })

  it('goes to another template and back to the present image', async () => {
    for (const options of [{}, legacy]) {
      jest.clearAllMocks()
      const wrapper = await show(cpuOffering, options)
      wrapper.vm.updateFieldValue('templateid', 't-plain')
      await flushPromises()
      expect(keepChosen(wrapper)).toBe(false)
      expect((await submit(wrapper)).templateid).toBe('t-plain')

      await presentChoice(wrapper).find('input').setValue()
      await flushPromises()
      expect(keepChosen(wrapper)).toBe(true)
      expect(checkedInList(wrapper)).toHaveLength(0)
      expect(await submit(wrapper)).not.toHaveProperty('templateid')
    }
  })

  it('names the ISO of an instance installed from one as its present image', async () => {
    state.rootTemplate = null
    const wrapper = await show(cpuOffering, { resource: { templateid: 't-iso', templateformat: 'ISO', templatedisplaytext: 'Debian ISO' } })
    expect(presentChoice(wrapper).text()).toContain('Debian ISO')
    expect((await submit(wrapper)).templateid).toBe('t-iso')
  })

  it('is worded in Korean too', () => {
    for (const key of ['label.reinstall.vm.same.image', 'message.reinstall.vm.image.removed']) {
      expect(ko[key]).toMatch(/[가-힣]/)
    }
  })
})
