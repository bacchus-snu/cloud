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
  <table class="quota-difference">
    <thead>
      <tr>
        <th>{{ $t('label.resource.limit.request.difference.item') }}</th>
        <th v-for="level in levels" :key="level">{{ $t('label.resource.limit.request.difference.' + level) }}</th>
      </tr>
    </thead>
    <tbody>
      <tr v-for="row in rows" :key="row.id" :data-item="row.id">
        <td>{{ row.label }}</td>
        <td v-for="level in levels" :key="level" :class="'difference-' + level">
          <template v-if="row[level]">
            <span v-if="!row[level].moves" class="difference-quiet">{{ row[level].to }}</span>
            <template v-else>
              {{ row[level].from }} → <strong>{{ row[level].to }}</strong>
              <span v-if="row[level].difference" :class="row[level].up ? 'difference-up' : 'difference-down'"> ({{ row[level].difference }})</span>
            </template>
            <div v-if="level === 'account' && row.held" class="difference-held difference-quiet">
              {{ $t('message.resource.limit.request.difference.held') }}
            </div>
          </template>
        </td>
      </tr>
    </tbody>
  </table>
</template>

<script>
import { dayInZone, formatGib, inForceOf, quotaDifference } from '@/utils/resourceLimitRequest'

export default {
  name: 'QuotaDifference',
  props: {
    // An entry of the list of requests, or only the quota views for a request that is not made yet.
    request: {
      type: Object,
      required: true
    },
    values: {
      type: Object,
      required: true
    },
    // The last day (yyyy-MM-dd) that goes with the values; null for no end, or for a day still to be chosen.
    expiry: {
      type: String,
      default: null
    },
    expiryRequired: {
      type: Boolean,
      default: false
    }
  },
  computed: {
    levels () {
      return this.request.effective && this.request.baseline ? ['request', 'account'] : ['request']
    },
    rows () {
      const { effective, baseline } = this.request
      const rows = quotaDifference({ inForce: inForceOf(this.request), values: this.values, effective, baseline }).map(item => {
        const format = item.key === 'memory' ? formatGib : String
        return {
          id: item.type ? 'gpu:' + item.type : item.key,
          label: this.labelOf(item),
          request: this.show(item.request, format),
          account: item.account && this.show(item.account, format),
          held: item.held
        }
      })
      return [...rows, {
        id: 'expiry',
        label: this.$t('label.resource.limit.request.expiry'),
        request: this.expiryStep
      }]
    },
    expiryStep () {
      const none = this.$t('label.resource.limit.request.no.expiry')
      const timezone = (this.$store.getters.features || {}).resourcerequestexpirytimezone
      const to = this.expiry || (this.expiryRequired ? this.$t('label.resource.limit.request.expiry.choose') : none)
      if (!inForceOf(this.request)) {
        return { from: '—', to, moves: true }
      }
      const end = this.request.approvedexpiry
      const from = end ? dayInZone(end, timezone) : none
      return { from, to, moves: from !== to }
    }
  },
  methods: {
    labelOf ({ key, type }) {
      switch (key) {
        case 'gpu':
          return this.$t('label.resource.limit.request.gpu.type', { type })
        case 'cpu':
          return this.$t('label.resource.limit.request.cpu')
        default:
          return this.$t('label.resource.limit.request.' + key + '.gib')
      }
    },
    show ({ from, to, difference, moves }, format) {
      const text = (value) => value < 0 ? this.$t('label.unlimited') : format(value)
      return {
        from: from === undefined || from === null ? '—' : text(from),
        to: text(to),
        moves,
        up: difference > 0,
        difference: difference ? (difference > 0 ? '+' : '−') + format(Math.abs(difference)) : ''
      }
    }
  }
}
</script>

<style lang="less" scoped>
.quota-difference {
  th, td {
    padding: 2px 24px 2px 0;
    text-align: left;
    vertical-align: top;
  }

  th {
    font-weight: normal;
    opacity: 0.65;
  }
}

.difference-quiet {
  opacity: 0.65;
}

.difference-up {
  color: #389e0d;
}

.difference-down {
  color: #d4380d;
}

.dark-mode .difference-up {
  color: #73d13d;
}

.dark-mode .difference-down {
  color: #ff7a45;
}
</style>
