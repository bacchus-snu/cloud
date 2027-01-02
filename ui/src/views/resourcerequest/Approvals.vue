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
  <div>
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
      <a-col :md="24">
        <a-card :title="$t('label.resource.limit.approvals')">
          <template #extra>
            <a-radio-group v-model:value="filter" button-style="solid" size="small" @change="onFilter">
              <a-radio-button v-for="option in filters" :key="option" :value="option">
                {{ filterLabel(option) }}
              </a-radio-button>
            </a-radio-group>
          </template>
          <request-table
            class="approval-list"
            showAccount
            :requests="requests"
            :loading="loading"
            :actionsFor="record => actionsFor(record, false)"
            :pagination="pagination"
            @action="onAction"
            @page-change="onPage" />
        </a-card>
      </a-col>
    </a-row>
    <a-drawer
      :visible="historyOf !== null"
      :title="historyOf ? $t('label.resource.limit.request.history.of', { account: historyOf.account }) : ''"
      width="90%"
      @close="historyOf = null">
      <request-table
        class="history-list"
        :requests="history"
        :loading="historyLoading"
        :actionsFor="record => actionsFor(record, true)"
        :pagination="{ pageSize: 20, hideOnSinglePage: true }"
        @action="onAction" />
    </a-drawer>
    <approve-request-modal
      :request="approving"
      :gpuTypes="gpuTypes"
      :amends="amending"
      @done="onDecided"
      @refused="onRefused"
      @cancel="approving = null" />
    <decision-modal
      :request="deciding"
      :kind="decision"
      @done="onDecided"
      @refused="onRefused"
      @cancel="deciding = null" />
  </div>
</template>

<script>
import { getAPI } from '@/api'
import Breadcrumb from '@/components/widgets/Breadcrumb'
import eventBus from '@/config/eventBus'
import { CHANGEABLE_STATES, CHANGED_EVENT, STATES, hasMoved, quotaGpuTypes } from '@/utils/resourceLimitRequest'
import ApproveRequestModal from '@/views/resourcerequest/ApproveRequestModal'
import DecisionModal from '@/views/resourcerequest/DecisionModal'
import RequestTable from '@/views/resourcerequest/RequestTable'

export default {
  name: 'Approvals',
  components: {
    ApproveRequestModal,
    Breadcrumb,
    DecisionModal,
    RequestTable
  },
  data () {
    return {
      filters: ['Waiting', ...STATES, 'All'],
      filter: 'Waiting',
      loading: false,
      requests: [],
      total: 0,
      page: 1,
      pageSize: this.$store.getters.defaultListViewPageSize || 20,
      approving: null,
      amending: false,
      deciding: null,
      decision: 'reject',
      // counts the dialogs asked for, so that the answer for an earlier one is told from that for the latest
      opened: 0,
      historyOf: null,
      history: [],
      historyLoading: false
    }
  },
  computed: {
    gpuTypes () {
      return quotaGpuTypes(this.$store.getters.features) || []
    },
    pagination () {
      return {
        current: this.page,
        pageSize: this.pageSize,
        total: this.total,
        showSizeChanger: true,
        pageSizeOptions: ['10', '20', '50', '100']
      }
    }
  },
  created () {
    this.fetchData()
  },
  methods: {
    filterLabel (option) {
      switch (option) {
        case 'Waiting':
          return this.$t('label.resource.limit.request.filter.waiting')
        case 'All':
          return this.$t('label.resource.limit.request.filter.all')
        default:
          return this.$t('label.resource.limit.request.state.' + option.toLowerCase())
      }
    },
    fetchData () {
      this.loading = true
      const params = { listall: true, quotaviews: true, page: this.page, pagesize: this.pageSize }
      if (this.filter === 'Waiting') {
        params.waiting = true
      } else if (this.filter !== 'All') {
        params.state = this.filter
      }
      return getAPI('listResourceLimitRequests', params).then(json => {
        const response = json.listresourcelimitrequestsresponse
        this.requests = response.resourcelimitrequest || []
        this.total = response.count || 0
      }).catch(error => {
        this.$notifyError(error)
      }).finally(() => {
        this.loading = false
      })
    },
    fetchHistory () {
      this.historyLoading = true
      const { account, domainid } = this.historyOf
      return getAPI('listResourceLimitRequests', { account, domainid, listall: true, quotaviews: true }).then(json => {
        this.history = json.listresourcelimitrequestsresponse.resourcelimitrequest || []
      }).catch(error => {
        this.$notifyError(error)
      }).finally(() => {
        this.historyLoading = false
      })
    },
    onFilter () {
      this.page = 1
      this.fetchData()
    },
    onPage ({ current, pageSize }) {
      this.page = current
      this.pageSize = pageSize
      this.fetchData()
    },
    // No account decides its own request: an owner withdraws a pending one and gives up a grant on "My requests".
    actionsFor (record, inHistory) {
      const mine = (this.$store.getters.userInfo || {}).accountid
      const decisions = mine && record.accountid === mine ? [] : this.decisionsFor(record)
      return inHistory ? decisions : [...decisions, { name: 'account.requests' }]
    },
    decisionsFor (record) {
      const apis = this.$store.getters.apis
      const approve = { name: 'approve', primary: true }
      const reject = { name: 'reject', danger: true }
      if (record.state === 'Pending') {
        return [approve, reject]
      }
      const decisions = []
      if (record.pendingchange) {
        if ('approveResourceLimitRequestChange' in apis) {
          decisions.push(approve)
        }
        if ('rejectResourceLimitRequestChange' in apis) {
          decisions.push(reject)
        }
      } else if (this.takesAmendment(record)) {
        decisions.push({ name: 'amend' })
      }
      if (record.state === 'Approved') {
        decisions.push({ name: 'revoke', danger: true })
      }
      return decisions
    },
    takesAmendment (record) {
      return 'amendResourceLimitRequest' in this.$store.getters.apis && !record.pendingchange &&
        [...CHANGEABLE_STATES, 'Cancelled'].includes(record.state)
    },
    // Asked by its ID, an entry comes as it is now, with the quota views, whatever page or filter the list shows.
    fetchEntry (id) {
      return getAPI('listResourceLimitRequests', { id, listall: true }).then(json => {
        return (json.listresourcelimitrequestsresponse.resourcelimitrequest || [])[0]
      })
    },
    // The dialog opens only on what the line showed, and the decision is made on that revision.
    openGrant (shown, amends) {
      const opened = ++this.opened
      return this.fetchEntry(shown.id).then(entry => {
        if (opened !== this.opened) {
          return
        }
        if (hasMoved(shown, entry)) {
          this.sayMoved()
          this.reload()
          return
        }
        this.amending = amends
        this.approving = { ...entry, revision: shown.revision }
      }).catch(error => {
        if (opened === this.opened) {
          this.$notifyError(error)
        }
      })
    },
    sayMoved () {
      this.$message.warning(this.$t('message.resource.limit.request.moved'))
      eventBus.emit(CHANGED_EVENT)
    },
    onAction ({ name, record }) {
      switch (name) {
        case 'approve':
        case 'amend':
          this.openGrant(record, name === 'amend')
          break
        case 'reject':
        case 'revoke':
          this.opened++
          this.decision = name
          this.deciding = record
          break
        case 'account.requests':
          this.historyOf = record
          this.history = []
          this.fetchHistory()
          break
      }
    },
    reload () {
      return Promise.all([this.fetchData(), this.historyOf ? this.fetchHistory() : null])
    },
    onDecided () {
      this.approving = null
      this.deciding = null
      this.reload()
    },
    // The request itself says what the refusal was about: one that is as the dialog shows it was refused for the input,
    // which stays to be corrected; one that moved needs another look. An expired grant leaves nothing to revoke.
    async onRefused (refusal) {
      const held = this.approving || this.deciding
      this.reload()
      let entry
      try {
        entry = await this.fetchEntry(held.id)
      } catch (error) {
        this.$notifyError(refusal)
        this.$notifyError(error)
        return
      }
      const moved = hasMoved(held, entry)
      if (moved) {
        this.sayMoved()
      } else {
        this.$notifyError(refusal)
      }
      if (held !== (this.approving || this.deciding)) {
        return
      }
      if (moved || (this.deciding && this.decision === 'revoke' && entry.state !== 'Approved')) {
        this.approving = null
        this.deciding = null
        return
      }
      const fresh = { ...entry, revision: held.revision }
      if (this.approving) {
        this.approving = fresh
      } else {
        this.deciding = fresh
      }
    }
  }
}
</script>
