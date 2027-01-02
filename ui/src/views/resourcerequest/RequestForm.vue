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
  <a-form
    class="request-form"
    layout="vertical"
    :model="form"
    :rules="rules"
    @finish="submit">
    <template v-if="request">
      <h3>{{ $t('label.resource.limit.request.change') }}</h3>
      <p>{{ $t('message.resource.limit.request.change.help') }}</p>
      <p v-if="request.pendingchange" class="request-form-replaces">{{ $t('message.resource.limit.request.change.replaces') }}</p>
    </template>
    <request-guide />
    <a-row :gutter="16">
      <a-col :xs="24" :md="8">
        <a-form-item name="cpu" :label="$t('label.resource.limit.request.cpu')">
          <a-input-number ref="first" v-model:value="form.cpu" :min="0" :precision="0" style="width: 100%" />
          <div class="request-form-hint">{{ $t('message.resource.limit.request.cpu.help') }}</div>
        </a-form-item>
      </a-col>
      <a-col :xs="24" :md="8">
        <a-form-item name="memoryGib" :label="$t('label.resource.limit.request.memory.gib')">
          <a-input-number v-model:value="form.memoryGib" :min="0" style="width: 100%" />
          <div class="request-form-hint">{{ $t('message.resource.limit.request.cpu.help') }}</div>
        </a-form-item>
      </a-col>
      <a-col :xs="24" :md="8">
        <a-form-item name="storage" :label="$t('label.resource.limit.request.storage.gib')">
          <a-input-number v-model:value="form.storage" :min="0" :precision="0" style="width: 100%" />
        </a-form-item>
      </a-col>
    </a-row>
    <a-form-item v-if="gpuKeys.length > 0" :label="$t('label.resource.limit.request.gpus')">
      <a-row :gutter="16">
        <a-col v-for="type in gpuKeys" :key="type" :xs="12" :md="6">
          <div class="request-form-gpu-type">{{ type }}</div>
          <a-input-number v-model:value="form.gpu[type]" :min="0" :precision="0" style="width: 100%" />
        </a-col>
      </a-row>
      <div class="request-form-hint">{{ $t('message.resource.limit.request.gpu.help') }}</div>
    </a-form-item>
    <a-form-item name="expiry" :label="$t('label.resource.limit.request.expiry')">
      <a-date-picker
        v-model:value="form.expiry"
        valueFormat="YYYY-MM-DD"
        :disabledDate="disabledDate"
        :allowClear="!policy.required"
        style="width: 100%" />
      <div class="request-form-hint">{{ $t('message.resource.limit.request.expiry.help', { timezone: policy.timezone }) }}</div>
    </a-form-item>
    <a-form-item name="reason" :label="$t(request ? 'label.resource.limit.request.change.reason' : 'label.reason')">
      <!-- not lazy: a lazy textarea leaves the model behind the screen while a syllable is composed, and the re-render
           of its autoSize then writes the model back, which broke Korean syllables typed quickly on a phone -->
      <a-textarea :lazy="false" v-model:value="form.reason" :maxlength="1024" :autoSize="{ minRows: 2, maxRows: 6 }" />
    </a-form-item>
    <quota-difference
      :request="request || { effective: quota, baseline: quota }"
      :values="values"
      :expiry="form.expiry"
      :expiryRequired="policy.required"
      style="margin-bottom: 16px" />
    <a-alert
      v-if="lowering"
      class="request-form-lowers"
      type="info"
      showIcon
      :message="$t('message.resource.limit.request.change.lowers')"
      style="margin-bottom: 16px" />
    <a-space>
      <a-button type="primary" html-type="submit" :loading="loading" :disabled="unsendable !== null">{{ $t('label.submit') }}</a-button>
      <a-button @click="$emit('cancel')">{{ $t('label.cancel') }}</a-button>
      <span v-if="unsendable" class="request-form-unsendable">{{ $t('message.resource.limit.request.' + unsendable) }}</span>
    </a-space>
  </a-form>
</template>

<script>
import { postAPI } from '@/api'
import eventBus from '@/config/eventBus'
import {
  CHANGED_EVENT, changeParams, expiryPolicy, formValuesOf, lowers, memoryMibOf, outsideExpiryWindow, requestParams, unsendableOf
} from '@/utils/resourceLimitRequest'
import QuotaDifference from '@/views/resourcerequest/QuotaDifference'
import RequestGuide from '@/views/resourcerequest/RequestGuide'

export default {
  name: 'RequestForm',
  components: {
    QuotaDifference,
    RequestGuide
  },
  props: {
    gpuTypes: {
      type: Array,
      default: () => []
    },
    prefill: {
      type: Object,
      default: null
    },
    // The request to change, as listed by its ID; null for a new one.
    request: {
      type: Object,
      default: null
    },
    // The quota now, from which a new request starts.
    quota: {
      type: Object,
      default: () => ({})
    }
  },
  emits: ['done', 'cancel', 'refused'],
  data () {
    const policy = expiryPolicy(this.$store.getters.features)
    const values = this.prefill ? formValuesOf(this.prefill) : { cpu: 0, memoryGib: 0, storage: 0, gpu: {} }
    return {
      policy,
      loading: false,
      form: {
        ...values,
        expiry: this.prefill ? this.prefill.expiry : policy.defaultDay,
        reason: this.prefill ? (this.prefill.reason || '') : ''
      }
    }
  },
  computed: {
    gpuKeys () {
      return [...new Set([...this.gpuTypes, ...Object.keys(this.form.gpu)])].sort()
    },
    values () {
      return { cpu: this.form.cpu, memory: memoryMibOf(this.form.memoryGib), storage: this.form.storage, gpu: this.form.gpu }
    },
    unsendable () {
      return unsendableOf({
        request: this.request, values: this.values, expiry: this.form.expiry, expiryRequired: this.policy.required, timezone: this.policy.timezone
      })
    },
    lowering () {
      return this.request !== null && lowers(this.request, this.values, this.form.expiry, this.policy.timezone)
    },
    rules () {
      return {
        expiry: [{ required: this.policy.required, message: this.$t('message.resource.limit.request.expiry.required') }]
      }
    }
  },
  watch: {
    gpuTypes: {
      immediate: true,
      handler (types) {
        types.forEach(type => {
          if (this.form.gpu[type] === undefined) {
            this.form.gpu[type] = 0
          }
        })
      }
    }
  },
  // The form stands above the list, whose lines may be far below it.
  mounted () {
    this.$refs.first.focus()
    this.$el.scrollIntoView({ block: 'start' })
  },
  methods: {
    disabledDate (current) {
      return outsideExpiryWindow(this.policy, current)
    },
    submit () {
      if (this.unsendable) {
        return
      }
      this.loading = true
      const sent = this.request
        ? postAPI('createResourceLimitRequestChange', changeParams(this.request.id, this.form, this.request.revision))
        : postAPI('createResourceLimitRequest', requestParams(this.form))
      sent.then(() => {
        this.$message.success(this.$t(this.request ? 'message.resource.limit.request.change.created' : 'message.resource.limit.request.created'))
        eventBus.emit(CHANGED_EVENT)
        this.$emit('done')
      }).catch(error => {
        this.$emit('refused', error)
      }).finally(() => {
        this.loading = false
      })
    }
  }
}
</script>

<style lang="less" scoped>
// below the fixed header of the page
.request-form {
  scroll-margin-top: 72px;
}

.request-form-gpu-type {
  opacity: 0.65;
}

.request-form-hint {
  margin-top: 4px;
  opacity: 0.65;
}
</style>
