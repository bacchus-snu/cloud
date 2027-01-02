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

import mockData from '../../mockData/ResourceLimitRequest.mock.json'
import vectors from '../../mockData/QuotaVectors.mock.json'
import {
  approvalParams,
  changeOf,
  changeParams,
  dayInZone,
  daysLeft,
  effectiveQuota,
  expiryPolicy,
  inForceOf,
  hasMoved,
  isCoveredByLaterGrants,
  lowers,
  outsideExpiryWindow,
  quotaDifference,
  quotaGpuTypes,
  quotaIfApproved,
  quotaOfLimits,
  requestParams,
  requestsAllowed,
  unsendableOf,
  valueItems
} from '@/utils/resourceLimitRequest'

describe('utils/resourceLimitRequest', () => {
  beforeEach(() => {
    jest.spyOn(Date, 'now').mockReturnValue(Date.parse(mockData.now))
  })

  afterEach(() => {
    jest.restoreAllMocks()
  })

  describe('GPU types', () => {
    it('are the sorted names the server lists in the capabilities, once each', () => {
      expect(quotaGpuTypes(mockData.features)).toEqual(['a100-40g', 'a6000'])
      expect(quotaGpuTypes({ quotagputypes: ['h100', 'a6000', 'h100'] })).toEqual(['a6000', 'h100'])
      expect(quotaGpuTypes({ quotagputypes: [] })).toEqual([])
    })

    it('are unknown where the server does not say, and are never derived from offerings', () => {
      expect(quotaGpuTypes({})).toBeNull()
      expect(quotaGpuTypes(undefined)).toBeNull()
      expect(quotaGpuTypes({ quotagputypes: 'a100-40g' })).toBeNull()
      expect(quotaGpuTypes({ quotagputypes: null })).toBeNull()
    })
  })

  describe('request parameters', () => {
    it('send memory in MiB, GPUs as gpu[i].type and gpu[i].count, and leave out what is empty', () => {
      expect(requestParams({
        cpu: 4,
        memoryGib: 1.5,
        storage: 100,
        gpu: { a6000: 0, 'a100-40g': 2 },
        expiry: '2026-12-31',
        reason: '  lab work  '
      })).toEqual({
        cpu: 4,
        memory: 1536,
        storage: 100,
        'gpu[0].type': 'a100-40g',
        'gpu[0].count': 2,
        expiry: '2026-12-31',
        reason: 'lab work'
      })
      expect(requestParams({ cpu: null, memoryGib: 0, storage: undefined, gpu: {}, expiry: null, reason: '' }))
        .toEqual({ cpu: 0, memory: 0, storage: 0 })
    })

    it('of an approval name every value, including the GPU types the approver zeroed', () => {
      expect(approvalParams('r1', {
        cpu: 8,
        memoryGib: 32,
        storage: 500,
        gpu: { 'a100-40g': 0, a6000: 1 },
        expiry: '2026-11-30',
        comment: ' fine '
      })).toEqual({
        id: 'r1',
        cpu: 8,
        memory: 32768,
        storage: 500,
        'gpu[0].type': 'a100-40g',
        'gpu[0].count': 0,
        'gpu[1].type': 'a6000',
        'gpu[1].count': 1,
        expiry: '2026-11-30',
        comment: 'fine'
      })
    })

    it('of a decision carry the revision it is made on, also when that is zero', () => {
      const form = { cpu: 8, memoryGib: 32, storage: 0, gpu: {}, expiry: '2026-11-30', comment: '' }
      expect(approvalParams('c1', form, 3)).toEqual({ id: 'c1', revision: 3, cpu: 8, memory: 32768, storage: 0, expiry: '2026-11-30' })
      expect(approvalParams('c1', form, 0).revision).toBe(0)
      expect(approvalParams('r1', form)).not.toHaveProperty('revision')
    })

    it('of a change are those of a request with the ID and the revision of the request it changes', () => {
      expect(changeParams('r1', { cpu: 8, memoryGib: 32, storage: 0, gpu: { a6000: 0 }, expiry: '2026-11-30', reason: ' more ' }, 0))
        .toEqual({ id: 'r1', revision: 0, cpu: 8, memory: 32768, storage: 0, expiry: '2026-11-30', reason: 'more' })
    })
  })

  describe('values', () => {
    it('list only what is asked for', () => {
      expect(valueItems({ cpu: 8, memory: 1536, storage: 0, gpu: { a6000: 0, 'a100-40g': 2 } })).toEqual([
        { key: 'cpu', n: 8 },
        { key: 'memory', n: '1.5' },
        { key: 'gpu', type: 'a100-40g', n: 2 }
      ])
    })

    it('in force are the grant of an approved request, and nothing in any other state', () => {
      expect(inForceOf(mockData.approved)).toEqual({ cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } })
      expect(inForceOf({ ...mockData.approved, state: 'Expired' })).toBeNull()
      expect(inForceOf(mockData.pending)).toBeNull()
    })

    it('in force are nothing once the grant is past its expiry, also before the server has closed it', () => {
      expect(inForceOf({ ...mockData.approved, approvedexpiry: '2026-10-19T14:59:59+0000' })).toBeNull()
      expect(inForceOf({ ...mockData.approved, approvedexpiry: '2026-10-20T14:59:59+0000' })).not.toBeNull()
      expect(inForceOf({ ...mockData.approved, approvedexpiry: undefined })).not.toBeNull()
    })
  })

  describe('a change starts', () => {
    const policy = () => expiryPolicy(mockData.features)
    const types = ['a100-40g', 'a6000']

    it('from the grant, with its expiry while that is ahead', () => {
      expect(changeOf(mockData.approved, types, policy())).toEqual({
        cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 }, reason: '', expiry: '2026-11-30'
      })
    })

    it('with the default expiry when that of the grant is past or beyond the window', () => {
      const ended = (approvedexpiry) => changeOf({ ...mockData.approved, state: 'Expired', approvedexpiry }, types, policy())
      expect(ended('2026-10-19T14:59:59+0000')).toMatchObject({ cpu: 8, expiry: '2026-11-19' })
      expect(ended('2027-12-31T14:59:59+0000').expiry).toBe('2026-11-19')
      expect(ended('2026-10-20T14:59:59+0000').expiry).toBe('2026-10-20')
    })

    it('from what was asked when nothing was ever granted', () => {
      expect(changeOf(mockData.rejected, types, policy())).toEqual({
        cpu: 64, memory: 262144, storage: 0, gpu: {}, reason: '', expiry: '2026-11-19'
      })
    })

    it('from the change that waits, which it replaces', () => {
      expect(changeOf({ ...mockData.approved, pendingchange: mockData.ask }, types, policy())).toEqual({
        cpu: 32, memory: 32768, storage: 200, gpu: { 'a100-40g': 1 }, reason: 'one GPU is enough', expiry: '2026-12-31'
      })
    })

    it('without an end when it has none and none is required', () => {
      const open = { ...mockData.approved, approvedexpiry: undefined }
      const free = expiryPolicy({ ...mockData.features, resourcerequestexpiryrequired: false, resourcerequestexpirymaxdays: 0 })
      expect(changeOf(open, types, free).expiry).toBeNull()
      expect(changeOf(open, types, policy()).expiry).toBe('2026-11-19')
    })

    it('without the GPU types that are no longer offered, unless they are in force', () => {
      const withOld = { ...mockData.approved, approvedgpu: { 'a100-40g': 2, k80: 1 } }
      expect(changeOf(withOld, types, policy()).gpu).toEqual({ 'a100-40g': 2, k80: 1 })
      expect(changeOf({ ...withOld, approvedexpiry: '2026-10-19T14:59:59+0000' }, types, policy()).gpu).toEqual({ 'a100-40g': 2, k80: 1 })
      expect(changeOf({ ...withOld, state: 'Expired' }, types, policy()).gpu).toEqual({ 'a100-40g': 2 })
      expect(changeOf({ ...withOld, state: 'Expired' }, null, policy()).gpu).toEqual({ 'a100-40g': 2, k80: 1 })
    })
  })

  describe('the quota if approved', () => {
    it.each(vectors.map(vector => [vector.case, vector]))('%s', (name, { baseline, values, ifapproved }) => {
      expect(quotaIfApproved(baseline, values)).toEqual(ifapproved)
    })

    it('has no figure for an item the baseline does not know', () => {
      expect(quotaIfApproved({ storage: 20, gpu: {} }, { cpu: 4, memory: 0, storage: 50, gpu: {} })).toEqual({ storage: 50, gpu: {} })
    })

    // The package tests of the UI run without the server's sources; a checkout has both.
    const original = path.resolve(__dirname, '../../../../plugins/resource-limit-request/src/test/resources/quota-vectors.json')
    const withServer = fs.existsSync(original) ? it : it.skip
    withServer('is checked with the vectors the server is checked with', () => {
      expect(vectors).toEqual(JSON.parse(fs.readFileSync(original, 'utf8')))
    })
  })

  describe('the difference', () => {
    const inForce = { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } }
    const row = (rows, key) => rows.find(item => (item.type ? 'gpu:' + item.type : item.key) === key)

    it('is per item, for the request and for the quota of the account', () => {
      const rows = quotaDifference({ inForce, values: mockData.ask, effective: mockData.effective, baseline: mockData.baseline })

      expect(rows.map(item => item.type || item.key)).toEqual(['cpu', 'memory', 'storage', 'a100-40g'])
      expect(row(rows, 'cpu')).toMatchObject({
        request: { from: 8, to: 32, difference: 24, moves: true }, account: { from: 8, to: 32, difference: 24, moves: true }, held: false
      })
      expect(row(rows, 'memory')).toMatchObject({ request: { difference: 0, moves: false }, account: { moves: false }, held: false })
      expect(row(rows, 'storage')).toMatchObject({ request: { difference: -300 }, account: { from: 500, to: 200, difference: -300 } })
      expect(row(rows, 'gpu:a100-40g')).toMatchObject({
        request: { from: 2, to: 1, difference: -1, moves: true }, account: { from: 2, to: 2, difference: 0, moves: false }, held: true
      })
    })

    it('starts from nothing where nothing is in force', () => {
      const rows = quotaDifference({ inForce: null, values: mockData.pending, effective: mockData.effective, baseline: mockData.baseline })
      expect(row(rows, 'cpu').request).toEqual({ from: 0, to: 16, difference: 16, moves: true })
    })

    it('has no number where a side is unlimited', () => {
      const rows = quotaDifference({
        inForce: null,
        values: { cpu: 4, memory: 4096, storage: 10, gpu: {} },
        effective: { cpu: -1, memory: 2048, storage: -1, gpu: {} },
        baseline: { cpu: -1, memory: -1, storage: 20, gpu: {} }
      })
      expect(row(rows, 'cpu')).toMatchObject({ account: { from: -1, to: -1, difference: null, moves: false }, held: true })
      expect(row(rows, 'memory').account).toEqual({ from: 2048, to: -1, difference: null, moves: true })
      expect(row(rows, 'storage').account).toEqual({ from: -1, to: 20, difference: null, moves: true })
    })

    it('shows a GPU type without an offering for the request and never for the account', () => {
      const values = { cpu: 0, memory: 0, storage: 0, gpu: { k80: 1 } }
      const rows = quotaDifference({ inForce: { gpu: { k80: 2 } }, values, effective: mockData.effective, baseline: mockData.baseline })
      expect(row(rows, 'gpu:k80')).toMatchObject({ request: { from: 2, to: 1 }, account: null, held: false })
    })

    it('has no figures for the account where the server gives none', () => {
      const rows = quotaDifference({ inForce, values: mockData.ask })
      expect(rows.every(item => item.account === null && !item.held)).toBe(true)
    })

    it('moves where the quota now is not known, and holds nothing there', () => {
      const rows = quotaDifference({
        inForce: null,
        values: { cpu: 4, memory: 0, storage: 0, gpu: {} },
        effective: { memory: 2048, storage: 20, gpu: {} },
        baseline: { cpu: 8, memory: 2048, storage: 20, gpu: { a6000: 1 } }
      })
      expect(row(rows, 'cpu')).toMatchObject({ account: { from: undefined, to: 8, difference: null, moves: true }, held: false })
      expect(row(rows, 'gpu:a6000')).toMatchObject({ account: { from: undefined, to: 1, difference: null, moves: true }, held: false })
    })

    it('leaves out the items that are zero everywhere', () => {
      const none = { cpu: 0, memory: 0, storage: 0, gpu: { a6000: 0 } }
      const rows = quotaDifference({ inForce: null, values: { ...none, cpu: 2 }, effective: none, baseline: none })
      expect(rows.map(item => item.key)).toEqual(['cpu'])
    })

    it('takes the quota now of a new request from the limits that the quota card shows', () => {
      expect(quotaOfLimits(effectiveQuota(mockData.limits, ['a100-40g', 'a6000']))).toEqual(mockData.effective)
      expect(quotaOfLimits(effectiveQuota(mockData.limits, null))).toEqual({ storage: 500, gpu: {} })
    })
  })

  describe('a change lowers', () => {
    const grant = { ...mockData.approved }
    const same = { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } }
    const lowered = (values, expiry = '2026-11-30') => lowers(grant, { ...same, ...values }, expiry, 'Asia/Seoul')

    it('with a lower value or an earlier expiry than what is in force', () => {
      expect(lowered({})).toBe(false)
      expect(lowered({ cpu: 16 }, '2026-12-31')).toBe(false)
      expect(lowered({ storage: 499 })).toBe(true)
      expect(lowered({ gpu: {} })).toBe(true)
      expect(lowered({ cpu: 16 }, '2026-11-29')).toBe(true)
    })

    it('with an end where there was none, and never without one where there was', () => {
      expect(lowers({ ...grant, approvedexpiry: undefined }, same, '2026-12-31', 'UTC')).toBe(true)
      expect(lowered({}, null)).toBe(false)
    })

    it('nothing when nothing is in force', () => {
      expect(lowers({ ...grant, state: 'Expired' }, { cpu: 1 }, '2026-10-21', 'UTC')).toBe(false)
      expect(lowers({ ...grant, approvedexpiry: '2026-10-19T14:59:59+0000' }, { cpu: 1 }, '2026-10-21', 'UTC')).toBe(false)
    })
  })

  describe('what the server would refuse', () => {
    const same = { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2, a6000: 0 } }
    const reason = (values, expiry = '2026-11-30', request = mockData.approved, expiryRequired = true) =>
      unsendableOf({ request, values, expiry, expiryRequired, timezone: 'Asia/Seoul' })

    it('is what is in force, to the value and the day', () => {
      expect(reason(same)).toBe('nothing.differs')
      expect(reason({ ...same, cpu: 9 })).toBeNull()
      expect(reason(same, '2026-12-01')).toBeNull()
      expect(reason(same, null)).toBeNull()
      expect(reason(same, null, { ...mockData.approved, approvedexpiry: undefined }, false)).toBe('nothing.differs')
    })

    it('is nothing at all', () => {
      expect(reason({ cpu: 0, memory: 0, storage: null, gpu: { a6000: 0 } })).toBe('all.zero')
      expect(reason({ cpu: 0, memory: 0, storage: 0, gpu: {} }, null, null)).toBe('all.zero')
    })

    it('is not the values of a grant that has ended', () => {
      expect(reason(same, '2026-11-30', { ...mockData.approved, state: 'Expired' })).toBeNull()
      expect(reason(same, '2026-11-30', null)).toBeNull()
    })
  })

  describe('a request has moved', () => {
    const shown = { id: 'r1', revision: 3, state: 'Approved' }
    const expired = { id: 'r1', revision: 4, state: 'Expired', lastchange: { kind: 'Expire' } }

    it('when it is gone or at another revision', () => {
      expect(hasMoved(shown, undefined)).toBe(true)
      expect(hasMoved(shown, { ...shown, revision: 4 })).toBe(true)
      expect(hasMoved(shown, { ...shown, state: 'Revoked', revision: 4, lastchange: { kind: 'Revoke' } })).toBe(true)
    })

    it('not while it is at the revision that was shown, also when that is zero', () => {
      expect(hasMoved(shown, { ...shown })).toBe(false)
      expect(hasMoved({ id: 'r1', revision: 0 }, { id: 'r1', revision: 0 })).toBe(false)
    })

    it('not when nothing but its expiry has passed', () => {
      expect(hasMoved(shown, expired)).toBe(false)
    })

    it('when more than the expiry has happened', () => {
      expect(hasMoved(shown, { ...expired, revision: 5 })).toBe(true)
      expect(hasMoved(shown, { ...expired, lastchange: { kind: 'Ask' } })).toBe(true)
      expect(hasMoved(shown, { ...expired, state: 'Approved' })).toBe(true)
      expect(hasMoved(shown, { ...expired, lastchange: undefined })).toBe(true)
    })
  })

  describe('expiry', () => {
    it('is a calendar day of the expiry zone', () => {
      expect(dayInZone('2026-12-31T14:59:59+0000', 'Asia/Seoul')).toBe('2026-12-31')
      expect(dayInZone('2026-12-31T15:00:01+0000', 'Asia/Seoul')).toBe('2027-01-01')
      expect(dayInZone('2026-12-31T15:00:01+0000', 'UTC')).toBe('2026-12-31')
      expect(dayInZone('2026-12-31T15:00:01+0000', 'Not/AZone')).toBe('2026-12-31')
      expect(dayInZone('not a date', 'UTC')).toBeNull()
    })

    it('counts the days left in that zone', () => {
      expect(daysLeft('2026-10-27T14:59:59+0000', 'Asia/Seoul')).toBe(7)
      expect(daysLeft('2026-10-20T14:59:59+0000', 'Asia/Seoul')).toBe(0)
      expect(daysLeft('2026-10-19T14:59:59+0000', 'Asia/Seoul')).toBe(-1)
    })

    it('policy follows the capabilities: default and cap in days, and the cap makes an end date necessary', () => {
      expect(expiryPolicy(mockData.features)).toEqual({
        timezone: 'Asia/Seoul', required: true, minDay: '2026-10-20', maxDay: '2027-01-18', defaultDay: '2026-11-19'
      })
      expect(expiryPolicy({
        resourcerequestexpiryrequired: false,
        resourcerequestexpirydefaultdays: 0,
        resourcerequestexpirymaxdays: 0,
        resourcerequestexpirytimezone: 'UTC'
      })).toEqual({ timezone: 'UTC', required: false, minDay: '2026-10-20', maxDay: null, defaultDay: null })
      expect(expiryPolicy({ resourcerequestexpiryrequired: false, resourcerequestexpirymaxdays: 30 }).required).toBe(true)
      expect(expiryPolicy({ resourcerequestexpirydefaultdays: 365, resourcerequestexpirymaxdays: 30, resourcerequestexpirytimezone: 'UTC' }).defaultDay)
        .toBe('2026-11-19')
    })

    it('window excludes the days before today and after the cap, and no later day when there is no cap', () => {
      const day = (value) => ({ format: () => value })
      const policy = { minDay: '2026-10-20', maxDay: '2027-01-18' }
      expect(outsideExpiryWindow(policy, day('2026-10-19'))).toBe(true)
      expect(outsideExpiryWindow(policy, day('2026-10-20'))).toBe(false)
      expect(outsideExpiryWindow(policy, day('2027-01-18'))).toBe(false)
      expect(outsideExpiryWindow(policy, day('2027-01-19'))).toBe(true)
      expect(outsideExpiryWindow({ minDay: '2026-10-20', maxDay: null }, day('2099-01-01'))).toBe(false)
    })

    it('policy starts the day in the expiry zone, not the browser\'s', () => {
      Date.now.mockReturnValue(Date.parse('2026-10-19T16:00:00Z'))
      expect(expiryPolicy({ resourcerequestexpirytimezone: 'Asia/Seoul' }).minDay).toBe('2026-10-20')
      expect(expiryPolicy({ resourcerequestexpirytimezone: 'UTC' }).minDay).toBe('2026-10-19')
    })
  })

  describe('effective quota', () => {
    it('reads the rows of the host tag that is no GPU type for Instances without a GPU', () => {
      expect(effectiveQuota(mockData.limits, ['a100-40g', 'a6000'])).toEqual({
        cpu: 8,
        memory: 32768,
        storage: 500,
        gpu: [{ type: 'a100-40g', max: 2 }, { type: 'a6000', max: 0 }]
      })
    })

    it('shows no figure for Instances without a GPU when the host tags that are no known GPU type disagree', () => {
      const rows = [
        { resourcetypename: 'cpu', tag: 'cpu', max: 8 },
        { resourcetypename: 'cpu', tag: 'h100', max: 32 },
        { resourcetypename: 'memory', tag: 'cpu', max: 32768 },
        { resourcetypename: 'memory', tag: 'h100', max: 32768 },
        { resourcetypename: 'primary_storage', max: 500 }
      ]
      expect(effectiveQuota(rows, ['a100-40g'])).toMatchObject({ cpu: null, memory: 32768, storage: 500 })
      expect(effectiveQuota(rows, ['a100-40g', 'h100'])).toMatchObject({ cpu: 8, memory: 32768 })
    })

    it('does not guess the tags while the GPU types are unknown', () => {
      expect(effectiveQuota(mockData.limits, null)).toEqual({ cpu: null, memory: null, storage: 500, gpu: [] })
    })

    it('reads the untagged rows when no tag is configured, and shows unlimited as -1', () => {
      expect(effectiveQuota([
        { resourcetypename: 'cpu', max: -1 },
        { resourcetypename: 'memory' },
        { resourcetypename: 'primary_storage', max: 20 }
      ], [])).toEqual({ cpu: -1, memory: -1, storage: 20, gpu: [] })
    })
  })

  describe('requests allowed', () => {
    it('are what the server says: only a true capability allows them', () => {
      expect(requestsAllowed({ resourcelimitrequestallowed: true })).toBe(true)
      expect(requestsAllowed({ resourcelimitrequestallowed: false })).toBe(false)
      expect(requestsAllowed({})).toBe(false)
      expect(requestsAllowed(undefined)).toBe(false)
    })
  })

  describe('a grant covered by later grants', () => {
    const grant = (id, values, expiry) => ({
      id,
      state: 'Approved',
      approvedcpu: values.cpu || 0,
      approvedmemory: values.memory || 0,
      approvedstorage: values.storage || 0,
      approvedgpu: values.gpu || {},
      approvedexpiry: expiry
    })
    const ending = '2026-10-27T14:59:59+0000'
    const later = '2026-12-31T14:59:59+0000'
    const asked = grant('g', { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } }, ending)

    it('loses nothing when one later grant gives at least as much in every category', () => {
      const same = grant('h', { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } }, later)
      expect(isCoveredByLaterGrants(asked, [asked, same])).toBe(true)
      expect(isCoveredByLaterGrants(asked, [asked, grant('h', { cpu: 16, memory: 65536, storage: 1000, gpu: { 'a100-40g': 4, a6000: 1 } }, later)])).toBe(true)
    })

    it('loses a category when no later grant gives as much of it', () => {
      expect(isCoveredByLaterGrants(asked, [asked, grant('h', { cpu: 8, memory: 32768, storage: 400, gpu: { 'a100-40g': 2 } }, later)])).toBe(false)
      expect(isCoveredByLaterGrants(asked, [asked, grant('h', { cpu: 8, memory: 32768, storage: 500 }, later)])).toBe(false)
    })

    it('counts the largest value per category over the later grants, not their sum', () => {
      const cpuAndMemory = grant('h1', { cpu: 8, memory: 32768 }, later)
      const rest = grant('h2', { storage: 500, gpu: { 'a100-40g': 2 } }, later)
      expect(isCoveredByLaterGrants(asked, [asked, cpuAndMemory, rest])).toBe(true)
      const half = grant('h3', { cpu: 4, memory: 16384, storage: 250, gpu: { 'a100-40g': 1 } }, later)
      expect(isCoveredByLaterGrants(asked, [asked, half, { ...half, id: 'h4' }])).toBe(false)
    })

    it('ignores grants that end earlier or the same day, are not approved, or are the grant itself', () => {
      const big = { cpu: 64, memory: 262144, storage: 5000, gpu: { 'a100-40g': 8 } }
      expect(isCoveredByLaterGrants(asked, [asked, grant('h', big, '2026-10-20T14:59:59+0000')])).toBe(false)
      expect(isCoveredByLaterGrants(asked, [asked, grant('h', big, ending)])).toBe(false)
      expect(isCoveredByLaterGrants(asked, [asked, { ...grant('h', big, later), state: 'Revoked' }])).toBe(false)
      expect(isCoveredByLaterGrants(asked, [asked])).toBe(false)
    })

    it('takes a grant without an end as ending later than any', () => {
      const forever = grant('h', { cpu: 8, memory: 32768, storage: 500, gpu: { 'a100-40g': 2 } })
      delete forever.approvedexpiry
      expect(isCoveredByLaterGrants(asked, [asked, forever])).toBe(true)
    })

    it('asks nothing of a category the grant does not give', () => {
      const cpuOnly = grant('g2', { cpu: 4 }, ending)
      expect(isCoveredByLaterGrants(cpuOnly, [cpuOnly, grant('h', { cpu: 4 }, later)])).toBe(true)
      expect(isCoveredByLaterGrants(cpuOnly, [cpuOnly, grant('h', { storage: 1000 }, later)])).toBe(false)
    })
  })
})
