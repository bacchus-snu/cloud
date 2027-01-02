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

import en from '@public/locales/en.json'
import ko from '@public/locales/ko_KR.json'
import { KINDS, STATES } from '@/utils/resourceLimitRequest'

const root = path.resolve(__dirname, '../../..')
const sources = [
  'src/components/header/PendingRequestBadge.vue',
  'src/components/header/ResourceLimitExpiryBanner.vue',
  'src/config/section/resourcerequest.js',
  'src/views/resourcerequest/Approvals.vue',
  'src/views/resourcerequest/ApproveRequestModal.vue',
  'src/views/resourcerequest/DecisionModal.vue',
  'src/views/resourcerequest/EffectiveQuota.vue',
  'src/views/resourcerequest/MyRequests.vue',
  'src/views/resourcerequest/QuotaDifference.vue',
  'src/views/resourcerequest/RequestForm.vue',
  'src/views/resourcerequest/RequestGuide.vue',
  'src/views/resourcerequest/RequestJournal.vue',
  'src/views/resourcerequest/RequestTable.vue',
  'src/views/resourcerequest/RequestValues.vue'
]

const literalKeys = () => {
  const keys = new Set()
  sources.forEach(source => {
    const text = fs.readFileSync(path.join(root, source), 'utf8')
    for (const match of text.matchAll(/['"]((?:label|message)\.resource\.limit\.[a-z.]*[a-z])['"]/g)) {
      keys.add(match[1])
    }
  })
  return [...keys]
}

// Keys the pages assemble at run time.
const computedKeys = () => [
  ...STATES.map(state => 'label.resource.limit.request.state.' + state.toLowerCase()),
  ...['change', 'withdraw', 'cancel', 'giveup', 'approve', 'reject', 'amend', 'revoke', 'journal', 'account.requests'].map(action => 'label.resource.limit.request.' + action),
  ...['cancel', 'giveup', 'giveup.waiting', 'withdraw', 'revoke', 'revoke.waiting'].map(action => 'message.resource.limit.request.confirm.' + action),
  ...['all.zero', 'nothing.differs'].map(reason => 'message.resource.limit.request.' + reason),
  ...KINDS.map(kind => 'label.resource.limit.request.kind.' + kind.toLowerCase()),
  ...['cpu', 'memory', 'storage', 'gpu'].map(kind => 'label.resource.limit.request.value.' + kind)
]

const placeholders = (text) => (text.match(/\{[a-z]+\}/g) || []).sort()

describe('Resource limit request strings', () => {
  const keys = [...new Set([...literalKeys(), ...computedKeys()])]

  it('are found in the pages', () => {
    expect(keys.length).toBeGreaterThan(40)
  })

  it('exist in the English and Korean locale files', () => {
    expect(keys.filter(key => !en[key])).toEqual([])
    expect(keys.filter(key => !ko[key])).toEqual([])
  })

  it('take the same values in every language', () => {
    expect(keys.filter(key => en[key] && ko[key] && placeholders(en[key]).join() !== placeholders(ko[key]).join())).toEqual([])
  })

  it('name no product', () => {
    expect(keys.filter(key => /cloudstack|snucse|bacchus/i.test(en[key] + ko[key]))).toEqual([])
  })

  it('give the Korean names of the states, the actions and the views', () => {
    const names = {
      'change.waiting': '변경 대기',
      change: '변경 신청',
      withdraw: '변경 취소',
      cancel: '신청 취소',
      giveup: '반납',
      new: '새 신청',
      approve: '승인',
      reject: '거부',
      amend: '변경',
      revoke: '회수',
      journal: '이력',
      'account.requests': '계정의 신청',
      'filter.waiting': '결정 대기'
    }
    for (const [name, label] of Object.entries(names)) {
      expect(ko['label.resource.limit.request.' + name]).toBe(label)
    }
  })

  it('know no renewal beside a change', () => {
    const own = (strings) => Object.keys(strings).filter(key => /^(label|message)\.resource\.limit\./.test(key))
    expect(own(ko).filter(key => ko[key].includes('갱신'))).toEqual([])
    expect(own(en).filter(key => /renew/i.test(en[key]))).toEqual([])
    expect([...own(ko), ...own(en)].filter(key => /renew/.test(key))).toEqual([])
  })
})
