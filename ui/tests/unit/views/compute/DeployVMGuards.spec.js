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
import DeployVM from '@/views/compute/DeployVM'
import OsBasedImageSelection from '@/views/compute/wizard/OsBasedImageSelection'
import minimalUser from '../../../mockData/MinimalUserApis.mock.json'
import deployment from '../../../mockData/DeploymentConfig.mock.json'

jest.mock('@/api', () => ({ getAPI: jest.fn(), postAPI: jest.fn(), callAPI: jest.fn() }))
jest.mock('@/store', () => ({
  getters: { features: {}, apis: {}, userInfo: { roletype: 'User', domainid: 'd-1', account: 'student' }, project: {}, zones: [] }
}))
jest.mock('@/vue-app', () => ({ vueProps: { $localStorage: { set: jest.fn(), get: jest.fn(() => null) }, $config: {} } }))

const uiRoot = path.resolve(__dirname, '../../../..')
// the fork's default config with the deployment's data, which the fixture mirrors
const deployedConfig = { ...JSON.parse(fs.readFileSync(path.join(uiRoot, 'public/config.json'), 'utf8')), ...deployment }

const zone = { id: 'z-1', name: 'zone', networktype: 'Advanced', securitygroupsenabled: true, allocationstate: 'Enabled' }
const sgNetwork = { id: 'n-1', name: 'guest', service: [{ name: 'SecurityGroup' }] }

const answers = {
  listZones: { listzonesresponse: { count: 1, zone: [zone] } },
  listNetworks: { listnetworksresponse: { count: 1, network: [sgNetwork] } },
  listAffinityGroups: { listaffinitygroupsresponse: { count: 0, affinitygroup: [] } },
  listSecurityGroups: { listsecuritygroupsresponse: { count: 0, securitygroup: [] } }
}

const apiMap = (names) => Object.fromEntries(names.map(name => [name, { params: [] }]))
const studentApis = () => apiMap(minimalUser.apis)

// the wizard's own steps and fields are under test, not the selection widgets inside them
const wizardParts = ['OwnershipSelection', 'InfoCard', 'DeployButtons', 'ResourceIcon', 'ZoneBlockRadioGroupSelect', 'BlockRadioGroupSelect',
  'SshKeyPairSelection', 'UserDataSelection', 'NetworkConfiguration', 'NetworkSelection', 'AffinityGroupSelection', 'TemplateIsoSelection',
  'OsBasedImageSelection', 'DiskSizeSelection', 'MultiDiskSelection', 'DiskOfferingSelection', 'ComputeOfferingSelection', 'ComputeSelection',
  'SecurityGroupSelection', 'InstanceNicsNetworkSelectListView', 'DetailsInput', 'DeployInstanceBackupSelection']

const mountWizard = async (apis, config = deployedConfig, realParts = []) => {
  const store = common.createMockStore({
    app: { device: 'desktop' },
    user: { apis, info: { roletype: 'User', domainid: 'd-1', account: 'student' }, features: {}, zones: [zone] }
  })
  const router = common.createMockRouter([{ name: 'deployVirtualMachine', path: '/action/deployVirtualMachine', meta: { name: 'vm' }, component: {} }])
  router.push('/action/deployVirtualMachine')
  await router.isReady()
  const wrapper = common.createFactory(DeployVM, {
    router,
    store,
    i18n: common.createMockI18n('en', {}),
    mocks: { $config: config, $notifyError: jest.fn(), $fetchCpuArchitectureTypes: () => [] },
    stubs: Object.fromEntries(wizardParts.filter(name => !realParts.includes(name)).map(name => [name, true]))
  })
  await flushPromises()
  await flushPromises()
  return wrapper
}

const calledLists = () => getAPI.mock.calls.map(call => call[0])

// a refused call the page leaves unhandled must not end the test run; the assertions name what was asked for
const unhandled = []
const keepUnhandled = (reason) => unhandled.push(reason)

jest.setTimeout(60000)

describe('deploy wizard API guards', () => {
  beforeAll(() => {
    process.on('unhandledRejection', keepUnhandled)
  })

  afterAll(() => {
    process.off('unhandledRejection', keepUnhandled)
  })

  beforeEach(() => {
    jest.clearAllMocks()
    jest.spyOn(console, 'log').mockImplementation(() => {})
    jest.spyOn(console, 'warn').mockImplementation(() => {})
    getAPI.mockImplementation((command) => {
      if (answers[command]) {
        return Promise.resolve(answers[command])
      }
      if (!(command in (global.allowedApis || {}))) {
        return Promise.reject(Object.assign(new Error(command + ' is not available'), { response: { status: 432, headers: {} } }))
      }
      return Promise.resolve({})
    })
    postAPI.mockImplementation(() => Promise.resolve({}))
  })

  afterEach(() => {
    jest.restoreAllMocks()
    global.allowedApis = undefined
  })

  it('wizard hides network and SG steps when the network APIs are denied', async () => {
    global.allowedApis = studentApis()
    const wrapper = await mountWizard(global.allowedApis)
    expect(wrapper.vm.zoneSelected).toBe(true)
    expect(wrapper.vm.showNetworkSection).toBe(false)
    expect(wrapper.vm.showSecurityGroupSection).toBe(false)
    expect(wrapper.html()).not.toContain('label.networks')
    expect(wrapper.html()).not.toContain('label.security.groups')
    expect(calledLists()).not.toContain('listNetworks')
    expect(calledLists()).not.toContain('listSecurityGroups')

    // the deployment asks for no network: the server takes the zone's network with security groups
    expect(wrapper.vm.networkDeployParams({})).toEqual({})

    global.allowedApis = { ...studentApis(), listNetworks: { params: [] }, listSecurityGroups: { params: [] } }
    const full = await mountWizard(global.allowedApis)
    expect(full.vm.showNetworkSection).toBe(true)
    expect(full.html()).toContain('label.networks')
    expect(calledLists()).toContain('listNetworks')
    // with the step shown, a deployment without a network is still refused on the client
    expect(full.vm.networkDeployParams({ networkids: [] })).toBeNull()
    expect(full.vm.networkDeployParams({ networkids: ['n-1'] })).toEqual({ 'iptonetworklist[0].networkid': 'n-1' })
  })

  describe('the offerings of the chosen template', () => {
    const offerings = (...names) => ({ listserviceofferingsresponse: { count: names.length, serviceoffering: names.map(id => ({ id, name: id })) } })
    const offeringCalls = () => getAPI.mock.calls.filter(call => call[0] === 'listServiceOfferings').map(call => call[1])
    // the server's answer: a stock template runs only without a GPU; without a template every offering is listed
    const answerFor = (params) => params.templateid ? offerings('cpu') : offerings('cpu', 'gtx1080-1')
    const names = (wrapper) => wrapper.vm.options.serviceOfferings.map(offering => offering.id)

    const mountWith = (answer, realParts) => {
      global.allowedApis = studentApis()
      const others = getAPI.getMockImplementation()
      getAPI.mockImplementation((command, params) => command === 'listServiceOfferings' ? answer({ ...params }) : others(command, params))
      return mountWizard(global.allowedApis, deployedConfig, realParts)
    }

    it('are listed on the first load for the template the page preselects, whichever answer comes last', async () => {
      const template = { id: 't-stock', name: 'Ubuntu 26.04 LTS', details: {} }
      const category = { id: 'c-1', name: 'Ubuntu' }
      const everything = []
      const others = getAPI.getMockImplementation()
      getAPI.mockImplementation((command, params) => {
        if (command === 'listTemplates') {
          return Promise.resolve({ listtemplatesresponse: { count: 1, template: [template] } })
        }
        return command === 'listOsCategories' ? Promise.resolve({ listoscategoriesresponse: { count: 1, oscategory: [category] } }) : others(command, params)
      })
      const wrapper = await mountWith(params => params.templateid
        ? Promise.resolve(answerFor(params))
        : new Promise(resolve => everything.push(() => resolve(answerFor(params)))), ['OsBasedImageSelection'])
      await flushPromises()
      expect(wrapper.vm.form.templateid).toBe('t-stock')
      expect(everything.length).toBeGreaterThan(0)
      everything.forEach(answer => answer())
      await flushPromises()
      expect(names(wrapper)).toEqual(['cpu'])
      expect(wrapper.vm.loading.serviceOfferings).toBe(false)
    })

    it('are not replaced by the slower answer to the first request, which had no template', async () => {
      const waiting = []
      const wrapper = await mountWith(params => new Promise(resolve => waiting.push(() => resolve(answerFor(params)))))
      expect(waiting).toHaveLength(1)
      wrapper.vm.updateFieldValue('templateid', 't-stock')
      await flushPromises()
      expect(waiting).toHaveLength(2)
      waiting[1]()
      await flushPromises()
      expect(names(wrapper)).toEqual(['cpu'])
      expect(wrapper.vm.loading.serviceOfferings).toBe(false)
      waiting[0]()
      await flushPromises()
      expect(names(wrapper)).toEqual(['cpu'])
    })

    it('are still loading while only the first request has been answered', async () => {
      const waiting = []
      const wrapper = await mountWith(params => new Promise(resolve => waiting.push(() => resolve(answerFor(params)))))
      wrapper.vm.updateFieldValue('templateid', 't-stock')
      await flushPromises()
      waiting[0]()
      await flushPromises()
      expect(wrapper.vm.loading.serviceOfferings).toBe(true)
      waiting[1]()
      await flushPromises()
      expect(names(wrapper)).toEqual(['cpu'])
      expect(wrapper.vm.loading.serviceOfferings).toBe(false)
    })

    it('must have loaded before the instance is created', async () => {
      const waiting = []
      const wrapper = await mountWith(params => new Promise(resolve => waiting.push(() => resolve(answerFor(params)))))
      waiting[0]()
      await flushPromises()
      wrapper.vm.updateFieldValue('computeofferingid', 'gtx1080-1')
      wrapper.vm.updateFieldValue('templateid', 't-stock')
      await flushPromises()
      const validate = jest.spyOn(wrapper.vm.formRef.value, 'validate').mockReturnValue(new Promise(() => {}))
      wrapper.vm.handleSubmit()
      expect(validate).not.toHaveBeenCalled()
      waiting[1]()
      await flushPromises()
      wrapper.vm.handleSubmit()
      expect(validate).toHaveBeenCalledTimes(1)
    })

    it('stay those of the template when another owner lists them again and when they are searched', async () => {
      const wrapper = await mountWith(params => Promise.resolve(answerFor(params)))
      wrapper.vm.updateFieldValue('templateid', 't-stock')
      await flushPromises()
      wrapper.vm.fetchOwnerOptions({ selectedAccountType: 'Account', selectedAccount: 'student', selectedDomain: 'd-1' })
      await flushPromises()
      expect(offeringCalls().pop().templateid).toBe('t-stock')
      wrapper.vm.handleSearchFilter('serviceOfferings', { page: 1, pageSize: 10, keyword: 'gtx' })
      await flushPromises()
      expect(offeringCalls().pop()).toMatchObject({ templateid: 't-stock', keyword: 'gtx' })
      expect(names(wrapper)).toEqual(['cpu'])

      // another image source names its own image, and only that one
      wrapper.vm.updateFieldValue('volumeid', 'v-1')
      await flushPromises()
      const last = offeringCalls().pop()
      expect(last.volumeid).toBe('v-1')
      expect(last.templateid).toBeUndefined()
    })
  })

  it('affinity field hidden without listAffinityGroups', async () => {
    global.allowedApis = studentApis()
    const wrapper = await mountWizard(global.allowedApis)
    wrapper.vm.showDetails = true
    await flushPromises()
    expect(wrapper.html()).not.toContain('label.affinity.groups')
    expect(calledLists()).not.toContain('listAffinityGroups')
    // nor any other list the role cannot call
    for (const denied of ['listSSHKeyPairs', 'listUserData', 'listHypervisors', 'listConfigurations', 'listInstanceGroups', 'listKMSKeys']) {
      expect(calledLists()).not.toContain(denied)
    }

    global.allowedApis = { ...studentApis(), listAffinityGroups: { params: [] } }
    const withAffinity = await mountWizard(global.allowedApis)
    withAffinity.vm.showDetails = true
    await flushPromises()
    expect(withAffinity.html()).toContain('label.affinity.groups')
  })

  it('wizard offers Template, Volume and Snapshot images, and Snapshot only while the deployment does not hide it', async () => {
    const typesFor = (apis, config) => {
      const store = common.createMockStore({ user: { apis: apiMap(apis), info: { roletype: 'User' }, features: {} } })
      const wrapper = common.createFactory(OsBasedImageSelection, {
        store,
        i18n: common.createMockI18n('en', {}),
        mocks: { $config: config },
        props: {
          imageTypeSelectionAllowed: true,
          selectedImageType: 'templateid',
          guestOsCategoriesSelectionDisallowed: true,
          imageItems: {},
          filterOption: () => true
        },
        stubs: { OsBasedImageSelectionSearchView: true, OsBasedImageRadioGroup: true, DiskSizeSelection: true, BlockRadioGroupSelect: true }
      })
      return wrapper.findAll('.ant-radio-button-wrapper input').map(input => input.element.value)
    }

    expect(typesFor(minimalUser.apis, deployedConfig)).toEqual(['templateid', 'volumeid', 'snapshotid'])
    // a list the role cannot call removes its type; the snapshot type is the config's to hide
    expect(typesFor([...minimalUser.apis, 'listIsos'], { ...deployedConfig, hidden: {} })).toEqual(['templateid', 'isoid', 'volumeid', 'snapshotid'])
    const hiding = { ...deployedConfig, hidden: { User: { deploy: ['imagetype.snapshotid'] } } }
    expect(typesFor(minimalUser.apis, hiding)).toEqual(['templateid', 'volumeid'])
    expect(typesFor(minimalUser.apis.filter(api => api !== 'listSnapshots'), deployedConfig)).toEqual(['templateid', 'volumeid'])
    expect(typesFor(minimalUser.apis.filter(api => api !== 'listVolumes'), deployedConfig)).toEqual(['templateid', 'snapshotid'])
  })
})
