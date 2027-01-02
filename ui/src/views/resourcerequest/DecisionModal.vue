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
    :okText="$t('label.resource.limit.request.' + kind)"
    :okButtonProps="{ danger: true }"
    :cancelText="$t('label.cancel')"
    :confirmLoading="loading"
    :maskClosable="false"
    :zIndex="1001"
    @ok="submit"
    @cancel="$emit('cancel')">
    <p v-if="kind === 'revoke'">{{ $t('message.resource.limit.request.confirm.' + (request && request.pendingchange ? 'revoke.waiting' : 'revoke')) }}</p>
    <div>{{ $t('label.reason') }}</div>
    <!-- not lazy: a lazy textarea leaves the model behind the screen while a syllable is composed, and the re-render
         of its autoSize then writes the model back, which broke Korean syllables typed quickly on a phone -->
    <a-textarea :lazy="false" v-model:value="reason" :maxlength="1024" :autoSize="{ minRows: 2, maxRows: 6 }" />
  </a-modal>
</template>

<script>
import { postAPI } from '@/api'
import eventBus from '@/config/eventBus'
import { CHANGED_EVENT } from '@/utils/resourceLimitRequest'

const KINDS = ['reject', 'revoke']

export default {
  name: 'DecisionModal',
  props: {
    request: {
      type: Object,
      default: null
    },
    kind: {
      type: String,
      default: 'reject',
      validator: kind => KINDS.includes(kind)
    }
  },
  emits: ['done', 'cancel', 'refused'],
  data () {
    return {
      loading: false,
      reason: ''
    }
  },
  computed: {
    title () {
      if (!this.request) {
        return ''
      }
      const title = this.rejectsChange ? this.$t('label.resource.limit.request.reject.change') : this.$t('label.resource.limit.request.' + this.kind)
      return title + ' — ' + this.request.account
    },
    rejectsChange () {
      return this.kind === 'reject' && !!this.request && !!this.request.pendingchange
    },
    done () {
      if (this.rejectsChange) {
        return 'message.resource.limit.request.change.rejected'
      }
      return this.kind === 'reject' ? 'message.resource.limit.request.rejected' : 'message.resource.limit.request.revoked'
    }
  },
  watch: {
    // The same request read again keeps what was typed.
    request (request, before) {
      if (!request || !before || request.id !== before.id) {
        this.reason = ''
      }
    }
  },
  methods: {
    submit () {
      this.loading = true
      const done = this.done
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
      const reason = this.reason.trim() ? { reason: this.reason.trim() } : {}
      if (this.rejectsChange) {
        return postAPI('rejectResourceLimitRequestChange', { id: pendingchange.id, revision, ...reason })
      }
      return this.kind === 'reject'
        ? postAPI('rejectResourceLimitRequest', { id, ...reason })
        : postAPI('revokeResourceLimitRequest', { id, revision, ...reason })
    }
  }
}
</script>
