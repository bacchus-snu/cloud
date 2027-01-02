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

import { formatGib, memoryGibOf, memoryMibOf } from '@/utils/memory'

export { formatGib, memoryGibOf, memoryMibOf }

export const APPROVE_API = 'approveResourceLimitRequest'
export const CHANGED_EVENT = 'resource-limit-request-changed'
export const STATES = ['Pending', 'Approved', 'Rejected', 'Cancelled', 'Expired', 'Revoked']
/** What can happen to a request, as its journal names it. */
export const KINDS = ['Ask', 'Direct', 'Approve', 'Reject', 'Revoke', 'GiveBack', 'Cancel', 'Expire', 'Remove']
/** The states whose owner may ask for a change; an administrator changes a cancelled request too. */
export const CHANGEABLE_STATES = ['Approved', 'Rejected', 'Expired', 'Revoked']

const DAY_MS = 24 * 60 * 60 * 1000

/** Whether the server says the caller's limits come from grants, so that the caller may request them. */
export function requestsAllowed (features) {
  return !!features && features.resourcelimitrequestallowed === true
}

/**
 * The GPU types a request can name, as the server lists them in the capabilities (the types its quota service sizes);
 * null where it lists none, so that nothing is offered and nothing is guessed from the offerings.
 */
export function quotaGpuTypes (features) {
  const types = features && features.quotagputypes
  return Array.isArray(types) ? [...new Set(types.map(String))].sort() : null
}

export function positiveGpus (gpu) {
  const counts = {}
  Object.keys(gpu || {}).sort().forEach(type => {
    if (Number(gpu[type]) > 0) {
      counts[type] = Number(gpu[type])
    }
  })
  return counts
}

/** The non-empty values of a request or a grant, in display order. */
export function valueItems ({ cpu, memory, storage, gpu }) {
  const items = []
  if (Number(cpu) > 0) {
    items.push({ key: 'cpu', n: Number(cpu) })
  }
  if (Number(memory) > 0) {
    items.push({ key: 'memory', n: formatGib(memory) })
  }
  if (Number(storage) > 0) {
    items.push({ key: 'storage', n: Number(storage) })
  }
  const counts = positiveGpus(gpu)
  Object.keys(counts).forEach(type => items.push({ key: 'gpu', type, n: counts[type] }))
  return items
}

export function requestedValues (record) {
  return { cpu: record.cpu, memory: record.memory, storage: record.storage, gpu: record.gpu }
}

export function grantedValues (record) {
  if (record.approvedcpu === undefined && record.approvedmemory === undefined && record.approvedstorage === undefined && !record.approvedgpu) {
    return null
  }
  return { cpu: record.approvedcpu, memory: record.approvedmemory, storage: record.approvedstorage, gpu: record.approvedgpu }
}

/** What the request grants now, or null: a grant past its expiry is over, also before the server has closed it. */
export function inForceOf (record) {
  const over = record.approvedexpiry && Date.parse(record.approvedexpiry) < Date.now()
  return record.state === 'Approved' && !over ? grantedValues(record) : null
}

/**
 * The GPU types that a request may name without an offering of them: those it grants. By the state that the server gives,
 * as the server judges it, and not by the clock of the browser.
 */
export function grantedGpuTypes (record) {
  return record.state === 'Approved' ? Object.keys(positiveGpus(record.approvedgpu)) : []
}

/** Whether a request waits for a decision: its first one, or that of the change that its owner asks for. */
export function isWaiting (record) {
  return record.state === 'Pending' || !!record.pendingchange
}

/** The calendar day (yyyy-MM-dd) of an instant in the given zone; an unknown zone falls back to UTC. */
export function dayInZone (instant, timeZone) {
  const date = instant instanceof Date ? instant : new Date(instant)
  if (isNaN(date.getTime())) {
    return null
  }
  const format = (zone) => {
    const parts = {}
    new Intl.DateTimeFormat('en-US', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' })
      .formatToParts(date).forEach(part => { parts[part.type] = part.value })
    return `${parts.year}-${parts.month}-${parts.day}`
  }
  try {
    return format(timeZone || 'UTC')
  } catch (e) {
    return format('UTC')
  }
}

const dayNumber = (day) => Date.UTC(...day.split('-').map((part, i) => i === 1 ? Number(part) - 1 : Number(part))) / DAY_MS

export function addDays (day, days) {
  return new Date((dayNumber(day) + days) * DAY_MS).toISOString().substring(0, 10)
}

export function daysBetween (fromDay, toDay) {
  return Math.round(dayNumber(toDay) - dayNumber(fromDay))
}

/** How the request form treats the expiry date, from the server's capabilities. */
export function expiryPolicy (features) {
  const capabilities = features || {}
  const timezone = capabilities.resourcerequestexpirytimezone || 'UTC'
  const maxDays = Math.max(0, Number(capabilities.resourcerequestexpirymaxdays) || 0)
  const defaultDays = Math.max(0, Number(capabilities.resourcerequestexpirydefaultdays) || 0)
  const today = dayInZone(new Date(Date.now()), timezone)
  return {
    timezone,
    // A cap on the expiry makes an end date necessary, whatever the required switch says.
    required: capabilities.resourcerequestexpiryrequired !== false || maxDays > 0,
    minDay: today,
    maxDay: maxDays > 0 ? addDays(today, maxDays) : null,
    defaultDay: defaultDays > 0 ? addDays(today, maxDays > 0 ? Math.min(defaultDays, maxDays) : defaultDays) : null
  }
}

/** The day of an instant if a grant may end on it, or null. */
export function openDay (policy, instant) {
  const day = instant ? dayInZone(instant, policy.timezone) : null
  return day !== null && day >= policy.minDay && (policy.maxDay === null || day <= policy.maxDay) ? day : null
}

/** Whether a day of the date picker (a dayjs value) lies outside the days a grant may end on. */
export function outsideExpiryWindow (policy, current) {
  const day = current.format('YYYY-MM-DD')
  return day < policy.minDay || (policy.maxDay !== null && day > policy.maxDay)
}

export function gpuParams (counts, keepZero = false) {
  const params = {}
  Object.keys(counts || {}).sort().filter(type => keepZero || Number(counts[type]) > 0).forEach((type, i) => {
    params[`gpu[${i}].type`] = type
    params[`gpu[${i}].count`] = Math.round(Number(counts[type]) || 0)
  })
  return params
}

const count = (value) => Math.round(Number(value) || 0)

/** The parameters of createResourceLimitRequest for the values of the request form. */
export function requestParams (form) {
  const params = {
    cpu: count(form.cpu),
    memory: memoryMibOf(form.memoryGib),
    storage: count(form.storage),
    ...gpuParams(form.gpu)
  }
  if (form.expiry) {
    params.expiry = form.expiry
  }
  const reason = String(form.reason || '').trim()
  if (reason) {
    params.reason = reason
  }
  return params
}

/** The parameters of createResourceLimitRequestChange: the whole of what is wanted from the request as it was shown. */
export function changeParams (id, form, revision) {
  return { id, revision, ...requestParams(form) }
}

/**
 * The parameters of a decision that grants; every value is explicit, so the grant never depends on defaults.
 * The revision is that of the request as it was shown, for the commands that take one.
 */
export function approvalParams (id, form, revision) {
  const params = {
    id,
    ...(revision === undefined ? {} : { revision }),
    cpu: count(form.cpu),
    memory: memoryMibOf(form.memoryGib),
    storage: count(form.storage),
    ...gpuParams(form.gpu, true)
  }
  if (form.expiry) {
    params.expiry = form.expiry
  }
  const comment = String(form.comment || '').trim()
  if (comment) {
    params.comment = comment
  }
  return params
}

/** The form values of a request: what was asked, or what the grant gave. */
export function formValuesOf (values) {
  const gpu = {}
  Object.keys(values.gpu || {}).forEach(type => { gpu[type] = Number(values.gpu[type]) || 0 })
  return {
    cpu: Number(values.cpu) || 0,
    memoryGib: memoryGibOf(values.memory),
    storage: Number(values.storage) || 0,
    gpu
  }
}

/**
 * What the form of a change starts from: the change that waits, which it replaces, else the last grant, else what was
 * asked. A GPU type that is no longer offered is left out unless it is in force. A new change needs a reason of its own.
 */
export function changeOf (record, gpuTypes, policy) {
  const ask = record.pendingchange
  const given = grantedValues(record)
  const values = ask ? requestedValues(ask) : (given || requestedValues(record))
  const end = ask ? ask.expiry : (given ? record.approvedexpiry : record.expiry)
  const granted = grantedGpuTypes(record)
  const gpu = {}
  Object.keys(values.gpu || {})
    .filter(type => !Array.isArray(gpuTypes) || gpuTypes.includes(type) || granted.includes(type))
    .forEach(type => { gpu[type] = values.gpu[type] })
  return {
    ...values,
    gpu,
    reason: (ask && ask.reason) || '',
    expiry: !end && !policy.required ? null : (openDay(policy, end) || policy.defaultDay)
  }
}

const UNLIMITED = -1

const known = (value) => value !== undefined && value !== null

const largerOf = (a, b) => a < 0 || b < 0 ? UNLIMITED : Math.max(a, b)

/**
 * The account's quota if the request grants the values: per item the larger of them and of the quota without the request,
 * where unlimited is larger than any number. An item that the baseline does not have stays out: the server counts
 * nothing for a GPU type without an offering.
 */
export function quotaIfApproved (baseline, values) {
  const quota = {}
  for (const item of ['cpu', 'memory', 'storage']) {
    if (known(baseline[item])) {
      quota[item] = largerOf(Number(baseline[item]), Number(values[item]) || 0)
    }
  }
  quota.gpu = {}
  Object.keys(baseline.gpu || {}).forEach(type => {
    quota.gpu[type] = largerOf(Number(baseline.gpu[type]), Number((values.gpu || {})[type]) || 0)
  })
  return quota
}

const step = (from, to) => {
  const limited = known(from) && from >= 0 && to >= 0
  return { from, to, difference: limited ? to - from : null, moves: from !== to }
}

/**
 * Per item, what the values change: of the request, from what is in force by it, and of the account's quota, from the
 * enforced limits; from a quota that is not known every value is a move. `account` is null where the server gives no quota for the item; `held` says that the quota
 * stays as it is although the request moves, because something else gives more than the request would.
 */
export function quotaDifference ({ inForce, values, effective, baseline }) {
  const now = effective || {}
  const next = effective && baseline ? quotaIfApproved(baseline, values) : {}
  const row = (key, pick, type) => {
    const request = step(Number(pick(inForce || {})) || 0, Number(pick(values)) || 0)
    const to = pick(next)
    const account = known(to) ? step(pick(now), to) : null
    const held = account !== null && known(account.from) && !account.moves && request.moves && (to < 0 || to > request.to)
    return { key, ...(type ? { type } : {}), request, account, held }
  }
  const types = new Set([inForce, values, baseline].flatMap(quota => Object.keys((quota || {}).gpu || {})))
  return [
    ...['cpu', 'memory', 'storage'].map(item => row(item, quota => quota[item])),
    ...[...types].sort().map(type => row('gpu', quota => (quota.gpu || {})[type], type))
  ].filter(({ request, account }) => request.from || request.to || (account && (account.from || account.to)))
}

/** Whether the values or the day of expiry give less than what the request has in force. */
export function lowers (record, values, expiry, timezone) {
  const inForce = inForceOf(record)
  if (!inForce) {
    return false
  }
  const end = record.approvedexpiry ? dayInZone(record.approvedexpiry, timezone) : null
  return quotaDifference({ inForce, values }).some(({ request }) => request.to < request.from) ||
    (!!expiry && (end === null || expiry < end))
}

/** The quota as the limits of the account give it, in the form of the server's quota views, without what is unknown. */
export function quotaOfLimits ({ cpu, memory, storage, gpu }) {
  const quota = { gpu: {} }
  Object.entries({ cpu, memory, storage }).filter(([, max]) => known(max)).forEach(([item, max]) => { quota[item] = max })
  gpu.filter(({ max }) => known(max)).forEach(({ type, max }) => { quota.gpu[type] = max })
  return quota
}

/**
 * Why the server would refuse a change to the values and the day: `all.zero`, `nothing.differs` from what is in force, or
 * null. The request is null for a new one.
 */
export function unsendableOf ({ request, values, expiry, expiryRequired, timezone }) {
  const inForce = request && inForceOf(request)
  const items = quotaDifference({ inForce, values }).map(item => item.request)
  if (items.every(({ to }) => to === 0)) {
    return 'all.zero'
  }
  if (!inForce || items.some(({ moves }) => moves) || (expiryRequired && !expiry)) {
    return null
  }
  const end = request.approvedexpiry ? dayInZone(request.approvedexpiry, timezone) : null
  return end === (expiry || null) ? 'nothing.differs' : null
}

/**
 * Whether a request is no longer as it was shown. The passing of its expiry is no move: the day was on what was shown, and
 * the server takes the revision before it.
 */
export function hasMoved (shown, entry) {
  if (!entry) {
    return true
  }
  const onlyExpired = entry.revision === shown.revision + 1 && entry.state === 'Expired' && (entry.lastchange || {}).kind === 'Expire'
  return entry.revision !== shown.revision && !onlyExpired
}

/**
 * The effective limits of the account, from listResourceLimits rows; null where no row says.
 * The vCPUs and memory of Instances without a GPU are the rows of the host tags that are no GPU type;
 * with the GPU types unknown (null), or those tags disagreeing, they cannot be told apart from a GPU type's own rows.
 */
export function effectiveQuota (limits, gpuTypes) {
  const rows = limits || []
  const typesKnown = Array.isArray(gpuTypes)
  const types = typesKnown ? gpuTypes : []
  const row = (name, tag) => rows.find(limit => limit.resourcetypename === name && (tag ? limit.tag === tag : !limit.tag))
  const valueOf = (limit) => limit ? (limit.max === undefined || limit.max === null ? -1 : Number(limit.max)) : null
  const taggedCpu = rows.filter(limit => limit.resourcetypename === 'cpu' && limit.tag)
  const plainTags = [...new Set(taggedCpu.map(limit => limit.tag).filter(tag => !types.includes(tag)))]
  const withoutGpu = (name) => {
    if (!typesKnown) {
      return null
    }
    if (plainTags.length === 0) {
      return taggedCpu.length === 0 ? valueOf(row(name)) : null
    }
    const values = plainTags.map(tag => valueOf(row(name, tag)))
    return values.every(value => value === values[0]) ? values[0] : null
  }
  return {
    cpu: withoutGpu('cpu'),
    memory: withoutGpu('memory'),
    storage: valueOf(row('primary_storage')),
    gpu: types.map(type => ({ type, max: valueOf(row('gpu', type)) }))
  }
}

/** How far off the end of a grant is, in calendar days of the expiry zone. */
export function daysLeft (expiry, timezone) {
  const end = dayInZone(expiry, timezone)
  const today = dayInZone(new Date(Date.now()), timezone)
  return end && today ? daysBetween(today, end) : null
}

/**
 * Whether the account's effective quota keeps every value of a grant after the grant ends: per category, the other
 * approved grants that end later (or never) give at least as much, the quota being the largest value, not the sum.
 */
export function isCoveredByLaterGrants (grant, grants) {
  if (!grant.approvedexpiry) {
    return true
  }
  const end = Date.parse(grant.approvedexpiry)
  const later = (grants || [])
    .filter(other => other.id !== grant.id && other.state === 'Approved' && (!other.approvedexpiry || Date.parse(other.approvedexpiry) > end))
    .map(other => grantedValues(other) || {})
  const largest = (value) => Math.max(0, ...later.map(value).map(Number).filter(n => !isNaN(n)))
  const given = grantedValues(grant) || {}
  const covered = (value, amount) => !(Number(amount) > 0) || largest(value) >= Number(amount)
  return covered(values => values.cpu, given.cpu) &&
    covered(values => values.memory, given.memory) &&
    covered(values => values.storage, given.storage) &&
    Object.keys(given.gpu || {}).every(type => covered(values => (values.gpu || {})[type], given.gpu[type]))
}
