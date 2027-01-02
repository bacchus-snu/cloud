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

<template>
  <a-modal
    :visible="request !== null"
    :title="title"
    :okText="$t('label.resource.limit.request.' + (amends ? 'amend' : 'approve'))"
    :cancelText="$t('label.cancel')"
    :okButtonProps="{ disabled: unsendable !== null }"
    :confirmLoading="loading"
    :maskClosable="false"
    :zIndex="1001"
    width="680px"
    @ok="submit"
    @cancel="$emit('cancel')">
    <template v-if="request">
      <p>
        <a-tag>{{ $t('label.resource.limit.request.state.' + request.state.toLowerCase()) }}</a-tag>
        <a-tag v-if="request.pendingchange" color="orange">{{ $t('label.resource.limit.request.change.waiting') }}</a-tag>
      </p>
      <p v-if="asked.reason" class="approve-reason">{{ asked.reason }}</p>
      <table class="approve-grid">
        <thead>
          <tr>
            <th></th>
            <th>{{ $t('label.resource.limit.request.requested') }}</th>
            <th>{{ $t('label.resource.limit.request.to.approve') }}</th>
          </tr>
        </thead>
        <tbody>
          <tr data-field="cpu">
            <td>{{ $t('label.resource.limit.request.cpu') }}</td>
            <td>{{ asked.cpu }}</td>
            <td><a-input-number v-model:value="form.cpu" :min="0" :precision="0" /></td>
          </tr>
          <tr data-field="memory">
            <td>{{ $t('label.resource.limit.request.memory.gib') }}</td>
            <td>{{ requestedMemory }}</td>
            <td><a-input-number v-model:value="form.memoryGib" :min="0" /></td>
          </tr>
          <tr data-field="storage">
            <td>{{ $t('label.resource.limit.request.storage.gib') }}</td>
            <td>{{ asked.storage }}</td>
            <td><a-input-number v-model:value="form.storage" :min="0" :precision="0" /></td>
          </tr>
          <tr v-for="type in gpuKeys" :key="type" :data-field="'gpu:' + type">
            <td>{{ $t('label.resource.limit.request.gpu.type', { type }) }}</td>
            <td>{{ (asked.gpu || {})[type] || 0 }}</td>
            <td><a-input-number v-model:value="form.gpu[type]" :min="0" :precision="0" /></td>
          </tr>
          <tr v-for="type in notOffered" :key="type" :data-not-offered="type">
            <td>{{ $t('label.resource.limit.request.gpu.type', { type }) }}</td>
            <td>{{ (asked.gpu || {})[type] || 0 }}</td>
            <td class="approve-hint">{{ $t('message.resource.limit.request.gpu.not.offered') }}</td>
          </tr>
          <tr data-field="expiry">
            <td>{{ $t('label.resource.limit.request.expiry') }}</td>
            <td>{{ requestedExpiry }}</td>
            <td>
              <a-date-picker
                v-model:value="form.expiry"
                valueFormat="YYYY-MM-DD"
                :disabledDate="disabledDate"
                :allowClear="!policy.required && !startingEnd" />
            </td>
          </tr>
        </tbody>
      </table>
      <div class="approve-hint">{{ $t('message.resource.limit.request.expiry.help', { timezone: policy.timezone }) }}</div>
      <quota-difference class="approve-difference" :request="request" :values="values" :expiry="form.expiry" :expiryRequired="expiryRequired" />
      <div class="approve-comment"><span v-if="amends" class="approve-required">* </span>{{ $t('label.resource.limit.request.comment') }}</div>
      <!-- not lazy: a lazy textarea leaves the model behind the screen while a syllable is composed, and the re-render
           of its autoSize then writes the model back, which broke Korean syllables typed quickly on a phone -->
      <a-textarea :lazy="false" v-model:value="form.comment" :maxlength="1024" :autoSize="{ minRows: 2, maxRows: 6 }" />
      <div v-if="unsendable" class="approve-unsendable">{{ $t('message.resource.limit.request.' + unsendable) }}</div>
    </template>
  </a-modal>
</template>

<script>
import { postAPI } from '@/api'
import eventBus from '@/config/eventBus'
import {
  CHANGED_EVENT, approvalParams, dayInZone, expiryPolicy, formatGib, formValuesOf, grantedGpuTypes, grantedValues, memoryMibOf, openDay, outsideExpiryWindow,
  positiveGpus, quotaGpuTypes, requestedValues, unsendableOf
} from '@/utils/resourceLimitRequest'
import QuotaDifference from '@/views/resourcerequest/QuotaDifference'

// What the dialog grants: a first request, the change that the owner of a request asks for, or a change that the
// administrator makes without being asked.
const DONE = {
  approve: 'message.resource.limit.request.approved',
  approveChange: 'message.resource.limit.request.change.approved',
  amend: 'message.resource.limit.request.amended'
}

export default {
  name: 'ApproveRequestModal',
  components: {
    QuotaDifference
  },
  props: {
    request: {
      type: Object,
      default: null
    },
    gpuTypes: {
      type: Array,
      default: () => []
    },
    // Whether the administrator changes a decided request, instead of deciding what waits.
    amends: {
      type: Boolean,
      default: false
    }
  },
  emits: ['done', 'cancel', 'refused'],
  data () {
    return {
      loading: false,
      policy: expiryPolicy(this.$store.getters.features),
      form: { cpu: 0, memoryGib: 0, storage: 0, gpu: {}, expiry: null, comment: '' }
    }
  },
  computed: {
    title () {
      if (!this.request) {
        return ''
      }
      const titles = {
        approve: this.$t('label.resource.limit.request.approve'),
        approveChange: this.$t('label.resource.limit.request.approve.change'),
        amend: this.$t('label.resource.limit.request.amend')
      }
      return titles[this.kind] + ' — ' + this.request.account
    },
    kind () {
      return this.amends ? 'amend' : (this.request.pendingchange ? 'approveChange' : 'approve')
    },
    // What was asked: by the change that waits, or by the request.
    asked () {
      return this.request.pendingchange || this.request
    },
    // The end that the server keeps when the decision names none.
    startingEnd () {
      return this.amends && grantedValues(this.request) ? this.request.approvedexpiry : this.asked.expiry
    },
    // A change may leave a grant without an end as it is, also where a new one needs a day.
    expiryRequired () {
      return this.policy.required && !(this.amends && !this.startingEnd)
    },
    // The first approval of a request may grant nothing; a change may not.
    unsendable () {
      return this.request && this.kind !== 'approve'
        ? unsendableOf({
          request: this.request, values: this.values, expiry: this.form.expiry, expiryRequired: this.expiryRequired, timezone: this.policy.timezone
        })
        : null
    },
    values () {
      return { cpu: this.form.cpu, memory: memoryMibOf(this.form.memoryGib), storage: this.form.storage, gpu: this.form.gpu }
    },
    gpuKeys () {
      return Object.keys(this.form.gpu).sort()
    },
    // What the dialog starts from: what was asked, or for a change without being asked the last grant.
    starting () {
      return (this.amends && grantedValues(this.request)) || requestedValues(this.asked)
    },
    // The GPU types that the grant will lack although they were asked for or granted before.
    notOffered () {
      const wanted = { ...positiveGpus(this.asked.gpu), ...positiveGpus(this.starting.gpu) }
      return Object.keys(wanted).filter(type => !(type in this.form.gpu)).sort()
    },
    requestedMemory () {
      return formatGib(this.asked.memory)
    },
    requestedExpiry () {
      return this.asked.expiry ? dayInZone(this.asked.expiry, this.policy.timezone) : this.$t('label.resource.limit.request.no.expiry')
    }
  },
  watch: {
    request: {
      immediate: true,
      handler (request, before) {
        if (request && before && request.id === before.id) {
          this.keepGrantable()
        } else if (request) {
          this.start()
        }
      }
    }
  },
  methods: {
    start () {
      const policy = expiryPolicy(this.$store.getters.features)
      const values = this.starting
      const gpu = {}
      this.grantableTypes().forEach(type => { gpu[type] = Number((values.gpu || {})[type]) || 0 })
      this.policy = policy
      this.form = {
        ...formValuesOf({ ...values, gpu }),
        expiry: this.amends ? this.keptDay(policy) : (openDay(policy, this.asked.expiry) || policy.defaultDay),
        comment: ''
      }
    },
    // The same request read again keeps what was typed, but for a GPU type that it can no longer grant.
    keepGrantable () {
      const types = this.grantableTypes()
      this.form.gpu = Object.fromEntries(Object.entries(this.form.gpu).filter(([type]) => types.includes(type)))
    },
    // The server takes the GPU types that are offered and those in force; where it lists none, those of the values stay.
    grantableTypes () {
      const offered = quotaGpuTypes(this.$store.getters.features) ? this.gpuTypes : Object.keys(this.starting.gpu || {})
      return [...new Set([...offered, ...grantedGpuTypes(this.request)])].sort()
    },
    // A change leaves the end as it is, also one beyond the window of new ones; an end that is past needs another.
    keptDay (policy) {
      if (!this.startingEnd) {
        return null
      }
      const day = dayInZone(this.startingEnd, policy.timezone)
      return day >= policy.minDay ? day : policy.defaultDay
    },
    disabledDate (current) {
      return outsideExpiryWindow(this.policy, current)
    },
    submit () {
      if (this.unsendable) {
        return Promise.resolve()
      }
      if (this.expiryRequired && !this.form.expiry) {
        this.$message.error(this.$t('message.resource.limit.request.expiry.required'))
        return Promise.resolve()
      }
      if (this.amends && !this.form.comment.trim()) {
        this.$message.error(this.$t('message.resource.limit.request.amend.comment.required'))
        return Promise.resolve()
      }
      this.loading = true
      const done = DONE[this.kind]
      return this.decide().then(() => {
        this.$message.success(this.$t(done))
        eventBus.emit(CHANGED_EVENT)
        this.$emit('done')
      }).catch(error => {
        this.$emit('refused', error)
      }).finally(() => {
        this.loading = false
      })
    },
    decide () {
      const { id, revision, pendingchange } = this.request
      switch (this.kind) {
        case 'amend':
          return postAPI('amendResourceLimitRequest', approvalParams(id, this.form, revision))
        case 'approveChange':
          return postAPI('approveResourceLimitRequestChange', approvalParams(pendingchange.id, this.form, revision))
        default:
          return postAPI('approveResourceLimitRequest', approvalParams(id, this.form))
      }
    }
  }
}
</script>

<style lang="less" scoped>
.approve-grid {
  width: 100%;

  th, td {
    padding: 4px 8px;
    text-align: left;
  }
}

.approve-reason,
.approve-hint {
  opacity: 0.65;
}

.approve-required {
  color: #ff4d4f;
}

.approve-unsendable {
  margin-top: 16px;
  text-align: right;
}

.approve-difference,
.approve-comment {
  margin-top: 16px;
}
</style>
