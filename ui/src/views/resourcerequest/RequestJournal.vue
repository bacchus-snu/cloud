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
  <div class="request-journal">
    <a-spin v-if="loading" size="small" />
    <a-timeline v-else-if="loaded">
      <a-timeline-item class="journal-entry">
        <div>
          <strong class="journal-kind">{{ $t('label.resource.limit.request.kind.request') }}</strong>
          <span class="journal-quiet" style="margin-left: 8px">{{ $toLocaleDate(request.created) }}</span>
        </div>
        <div class="journal-asked">
          {{ $t('label.resource.limit.request.requested') }}: <request-values :values="original" />{{ expiryOf(original.expiry) }}
        </div>
        <div v-if="original.reason">{{ $t('label.reason') }}: {{ original.reason }}</div>
      </a-timeline-item>
      <a-timeline-item v-for="entry in entries" :key="entry.id" class="journal-entry">
        <div>
          <strong class="journal-kind">{{ $t('label.resource.limit.request.kind.' + entry.kind.toLowerCase()) }}</strong>
          <a-tag v-if="entry.kind === 'Ask'" style="margin-left: 8px">{{ outcomeOf(entry) }}</a-tag>
          <span class="journal-quiet" style="margin-left: 8px">{{ byWhom(entry.actor) }}, {{ $toLocaleDate(entry.created) }}</span>
        </div>
        <template v-if="entry.kind === 'Ask'">
          <div class="journal-asked">
            {{ $t('label.resource.limit.request.requested') }}: <request-values :values="requestedValues(entry)" />{{ expiryOf(entry.expiry) }}
          </div>
          <div v-if="entry.reason">{{ $t('label.reason') }}: {{ entry.reason }}</div>
          <div v-if="entry.decided" class="journal-decision">
            {{ outcomeOf(entry) }}: {{ byWhom(entry.decider) }}, {{ $toLocaleDate(entry.decided) }}<span v-if="entry.comment">: {{ entry.comment }}</span>
          </div>
        </template>
        <div v-else-if="entry.comment">{{ $t('label.resource.limit.request.comment') }}: {{ entry.comment }}</div>
        <div v-if="entry.beforestate && entry.beforestate !== entry.afterstate" class="journal-states">
          {{ stateLabel(entry.beforestate) }} → {{ stateLabel(entry.afterstate) }}
        </div>
        <div v-if="tookEffect(entry)">
          <span class="journal-before">
            <template v-if="side(entry, 'before')">
              <request-values :values="side(entry, 'before')" />{{ expiryOf(entry.beforeapprovedexpiry) }}
            </template>
            <template v-else>{{ $t('label.resource.limit.request.in.force.none') }}</template>
          </span>
          →
          <span class="journal-after">
            <template v-if="side(entry, 'after')">
              <request-values :values="side(entry, 'after')" />{{ expiryOf(entry.afterapprovedexpiry) }}
            </template>
            <template v-else>{{ $t('label.resource.limit.request.in.force.none') }}</template>
          </span>
        </div>
      </a-timeline-item>
    </a-timeline>
  </div>
</template>

<script>
import { getAPI } from '@/api'
import { dayInZone, requestedValues } from '@/utils/resourceLimitRequest'
import RequestValues from '@/views/resourcerequest/RequestValues'

export default {
  name: 'RequestJournal',
  components: {
    RequestValues
  },
  props: {
    request: {
      type: Object,
      required: true
    }
  },
  data () {
    return {
      loading: false,
      loaded: false,
      entries: []
    }
  },
  computed: {
    // The request as it was made: an approved change replaces what was asked, and what it replaced stays in the journal.
    original () {
      const first = this.entries.find(entry => entry.beforestate)
      if (!first) {
        return this.request
      }
      return {
        cpu: first.beforecpu,
        memory: first.beforememory,
        storage: first.beforestorage,
        gpu: first.beforegpu,
        expiry: first.beforeexpiry,
        reason: first.beforereason
      }
    }
  },
  watch: {
    'request.revision' () {
      this.fetchData()
    }
  },
  created () {
    this.fetchData()
  },
  methods: {
    requestedValues,
    fetchData () {
      this.loading = true
      return getAPI('listResourceLimitRequestChanges', { id: this.request.id }).then(json => {
        this.entries = json.listresourcelimitrequestchangesresponse.resourcelimitrequestchange || []
        this.loaded = true
      }).catch(error => {
        this.$notifyError(error)
      }).finally(() => {
        this.loading = false
      })
    },
    stateLabel (state) {
      return this.$t('label.resource.limit.request.state.' + String(state).toLowerCase())
    },
    // Asking again ends the change that waits and begins the new one in one step: same user, same time.
    outcomeOf (ask) {
      const replaced = ask.state === 'Cancelled' && this.entries.some(other =>
        other.kind === 'Ask' && other.id !== ask.id && other.created === ask.decided && other.actor === ask.decider)
      return replaced ? this.$t('label.resource.limit.request.change.replaced') : this.stateLabel(ask.state)
    },
    byWhom (user) {
      return user || this.$t('label.resource.limit.request.system')
    },
    expiryOf (end) {
      const day = end
        ? dayInZone(end, (this.$store.getters.features || {}).resourcerequestexpirytimezone)
        : this.$t('label.resource.limit.request.no.expiry')
      return this.$t('label.resource.limit.request.expiry') + ': ' + day
    },
    // What the request granted on that side of the entry; its last grant stays on the row after it has ended.
    side (entry, when) {
      if (entry[when + 'state'] !== 'Approved') {
        return null
      }
      return {
        cpu: entry[when + 'approvedcpu'],
        memory: entry[when + 'approvedmemory'],
        storage: entry[when + 'approvedstorage'],
        gpu: entry[when + 'approvedgpu']
      }
    },
    tookEffect (entry) {
      if (!entry.beforestate || (entry.kind === 'Ask' && entry.state !== 'Approved')) {
        return false
      }
      return entry.beforestate === 'Approved' || entry.afterstate === 'Approved'
    }
  }
}
</script>

<style lang="less" scoped>
.request-journal {
  padding-top: 12px;
}

.journal-quiet {
  opacity: 0.65;
}
</style>
