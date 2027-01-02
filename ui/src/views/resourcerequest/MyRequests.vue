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
  <a-row :gutter="12">
    <a-col :md="24">
      <a-card class="breadcrumb-card">
        <a-col :md="24" style="display: flex">
          <breadcrumb style="padding-top: 6px; padding-left: 8px" />
          <a-button
            style="margin-left: 12px; margin-top: 4px"
            :loading="loading"
            size="small"
            shape="round"
            @click="fetchData">
            <template #icon><reload-outlined /></template>
            {{ $t('label.refresh') }}
          </a-button>
        </a-col>
      </a-card>
    </a-col>
    <a-col v-if="!allowed" :md="24">
      <a-alert type="info" showIcon :message="$t('message.resource.limit.request.not.allowed')" />
    </a-col>
    <a-col v-else :md="24">
      <a-alert
        v-if="gpuTypesUnavailable"
        type="warning"
        showIcon
        :message="$t('message.resource.limit.request.gpu.types.unavailable')"
        style="margin-bottom: 12px" />
      <effective-quota :limits="limits" :gpuTypes="gpuTypes" style="margin-bottom: 12px" />
      <a-card :title="$t('label.resource.limit.request.mine')">
        <template #extra>
          <a-button
            type="primary"
            :disabled="hasPending || (showForm && changing === null)"
            :title="hasPending ? $t('message.resource.limit.request.pending.exists') : ''"
            @click="openForm(null, null)">
            <template #icon><plus-outlined /></template>
            {{ $t('label.resource.limit.request.new') }}
          </a-button>
        </template>
        <request-form
          v-if="showForm"
          :key="formKey"
          :gpuTypes="gpuTypes || []"
          :prefill="prefill"
          :request="changing"
          :quota="quota"
          style="margin-bottom: 16px"
          @done="onFormDone"
          @refused="onFormRefused"
          @cancel="showForm = false" />
        <request-table
          class="request-list"
          :requests="requests"
          :loading="loading"
          :actionsFor="actionsFor"
          :pagination="pagination"
          @action="onAction" />
      </a-card>
    </a-col>
  </a-row>
</template>

<script>
import { getAPI, postAPI } from '@/api'
import Breadcrumb from '@/components/widgets/Breadcrumb'
import eventBus from '@/config/eventBus'
import {
  CHANGEABLE_STATES, CHANGED_EVENT, changeOf, effectiveQuota, expiryPolicy, hasMoved, quotaGpuTypes, quotaOfLimits, requestsAllowed
} from '@/utils/resourceLimitRequest'
import EffectiveQuota from '@/views/resourcerequest/EffectiveQuota'
import RequestForm from '@/views/resourcerequest/RequestForm'
import RequestTable from '@/views/resourcerequest/RequestTable'

export default {
  name: 'MyRequests',
  components: {
    Breadcrumb,
    EffectiveQuota,
    RequestForm,
    RequestTable
  },
  data () {
    return {
      loading: false,
      requests: [],
      limits: [],
      showForm: false,
      formKey: 0,
      prefill: null,
      changing: null,
      // counts the forms asked for, so that the answer for an earlier one is told from that for the latest
      opened: 0
    }
  },
  computed: {
    allowed () {
      return requestsAllowed(this.$store.getters.features)
    },
    gpuTypes () {
      return quotaGpuTypes(this.$store.getters.features)
    },
    gpuTypesUnavailable () {
      return this.gpuTypes === null
    },
    quota () {
      return quotaOfLimits(effectiveQuota(this.limits, this.gpuTypes))
    },
    changeAllowed () {
      return 'createResourceLimitRequestChange' in this.$store.getters.apis
    },
    withdrawAllowed () {
      return 'cancelResourceLimitRequestChange' in this.$store.getters.apis
    },
    hasPending () {
      return this.requests.some(request => request.state === 'Pending')
    },
    pagination () {
      return { pageSize: this.$store.getters.defaultListViewPageSize || 20, hideOnSinglePage: true }
    }
  },
  created () {
    if (this.allowed) {
      this.fetchData()
    }
  },
  watch: {
    '$route.query.change' (id) {
      if (id && !this.loading) {
        this.openChangeFromRoute()
      }
    }
  },
  methods: {
    async fetchData () {
      if (!this.allowed) {
        return
      }
      this.loading = true
      const [requests, limits] = await Promise.all([this.listRequests(), this.listLimits()])
      this.requests = requests
      this.limits = limits
      this.loading = false
      this.openChangeFromRoute()
    },
    listRequests () {
      return getAPI('listResourceLimitRequests', { quotaviews: true }).then(json => {
        return json.listresourcelimitrequestsresponse.resourcelimitrequest || []
      }).catch(error => {
        this.$notifyError(error)
        return this.requests
      })
    },
    listLimits () {
      if (!('listResourceLimits' in this.$store.getters.apis)) {
        return Promise.resolve([])
      }
      return getAPI('listResourceLimits', {}).then(json => {
        return json.listresourcelimitsresponse.resourcelimit || []
      }).catch(error => {
        this.$notifyError(error)
        return []
      })
    },
    actionsFor (record) {
      const actions = []
      if (this.takesChange(record)) {
        actions.push({ name: 'change', primary: true })
      }
      if (record.pendingchange && this.withdrawAllowed) {
        actions.push({ name: 'withdraw' })
      }
      if (record.state === 'Pending') {
        actions.push({ name: 'cancel', danger: true })
      } else if (record.state === 'Approved') {
        actions.push({ name: 'giveup', danger: true })
      }
      return actions
    },
    takesChange (record) {
      return this.changeAllowed && CHANGEABLE_STATES.includes(record.state)
    },
    onAction ({ name, record }) {
      if (name === 'change') {
        this.openChange(record.id)
        return
      }
      const title = name === 'giveup' && record.pendingchange ? 'giveup.waiting' : name
      this.$confirm({
        title: this.$t('message.resource.limit.request.confirm.' + title),
        okText: this.$t('label.ok'),
        cancelText: this.$t('label.cancel'),
        onOk: () => name === 'withdraw' ? this.withdrawChange(record) : this.cancelRequest(record)
      })
    },
    cancelRequest (record) {
      return this.settle(record, postAPI('cancelResourceLimitRequest', { id: record.id }), 'message.resource.limit.request.cancelled')
    },
    withdrawChange (record) {
      return this.settle(record, postAPI('cancelResourceLimitRequestChange', { id: record.pendingchange.id }), 'message.resource.limit.request.change.cancelled')
    },
    // A refusal may mean that the request was decided meanwhile, which the request itself then says.
    settle (record, call, done) {
      return call.then(() => {
        this.$message.success(this.$t(done))
        eventBus.emit(CHANGED_EVENT)
        return this.fetchData()
      }, async error => {
        await Promise.all([this.judge(record, error), this.fetchData()])
      })
    },
    // Says why the server refused: our own message when the request has moved, which makes what was refused pointless,
    // and that of the server otherwise. The entry is null when it cannot be read.
    async judge (shown, refusal) {
      let entry
      try {
        entry = await this.fetchEntry(shown.id)
      } catch (error) {
        this.$notifyError(refusal)
        this.$notifyError(error)
        return { entry: null, moved: false }
      }
      const moved = hasMoved(shown, entry)
      if (moved) {
        this.sayMoved()
      } else {
        this.$notifyError(refusal)
      }
      return { entry, moved }
    },
    sayMoved () {
      this.$message.warning(this.$t('message.resource.limit.request.moved'))
      eventBus.emit(CHANGED_EVENT)
    },
    // Asked by its ID, an entry comes as it is now, with the quota views.
    fetchEntry (id) {
      return getAPI('listResourceLimitRequests', { id }).then(json => {
        return (json.listresourcelimitrequestsresponse.resourcelimitrequest || [])[0]
      })
    },
    openChange (id) {
      const opened = ++this.opened
      return this.fetchEntry(id).then(entry => {
        if (opened !== this.opened) {
          return
        }
        if (!entry || !this.takesChange(entry)) {
          this.sayMoved()
          return this.fetchData()
        }
        this.openForm(changeOf(entry, this.gpuTypes, expiryPolicy(this.$store.getters.features)), entry)
      }).catch(error => {
        if (opened === this.opened) {
          this.$notifyError(error)
        }
      })
    },
    openForm (prefill, changing) {
      this.opened++
      this.prefill = prefill
      this.changing = changing
      this.formKey++
      this.showForm = true
    },
    onFormDone () {
      this.showForm = false
      this.fetchData()
    },
    // A change that is refused for its input keeps the form; one of a request that moved needs another look.
    async onFormRefused (refusal) {
      const shown = this.changing
      if (shown === null) {
        this.$notifyError(refusal)
        return
      }
      this.fetchData()
      const { entry, moved } = await this.judge(shown, refusal)
      if (entry === null || !this.showForm || this.changing !== shown) {
        return
      }
      if (moved) {
        this.showForm = false
      } else {
        this.changing = { ...entry, revision: shown.revision }
      }
    },
    openChangeFromRoute () {
      const id = this.$route.query.change
      if (!id) {
        return
      }
      this.$router.replace({ path: this.$route.path })
      const request = this.requests.find(request => request.id === id)
      if (request && this.takesChange(request)) {
        this.openChange(id)
      }
    }
  }
}
</script>
