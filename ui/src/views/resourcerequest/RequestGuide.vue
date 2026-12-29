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
  <a-card class="request-guide" size="small" :title="$t('message.resource.limit.request.guide.title')">
    <ul class="request-guide-tips">
      <li v-for="tip in tips" :key="tip.title">
        <strong>{{ $t(tip.title) }}</strong> {{ $t(tip.text) }}
      </li>
    </ul>
    <div class="request-guide-example">
      <strong>{{ $t('message.resource.limit.request.guide.example.title') }}</strong>
      <dl>
        <template v-for="row in example" :key="row.label">
          <dt>{{ $t(row.label) }}</dt>
          <dd>{{ $t(row.value) }}</dd>
        </template>
      </dl>
    </div>
  </a-card>
</template>

<script>
export default {
  name: 'RequestGuide',
  data () {
    return {
      tips: [
        { title: 'message.resource.limit.request.guide.cpu.title', text: 'message.resource.limit.request.guide.cpu.text' },
        { title: 'message.resource.limit.request.guide.storage.title', text: 'message.resource.limit.request.guide.storage.text' },
        { title: 'message.resource.limit.request.guide.max.title', text: 'message.resource.limit.request.guide.max.text' },
        { title: 'message.resource.limit.request.guide.reason.title', text: 'message.resource.limit.request.guide.reason.text' }
      ],
      example: [
        { label: 'message.resource.limit.request.guide.example.cpu.label', value: 'message.resource.limit.request.guide.example.cpu' },
        { label: 'label.resource.limit.request.storage', value: 'message.resource.limit.request.guide.example.storage' },
        { label: 'label.gpu', value: 'message.resource.limit.request.guide.example.gpu' },
        { label: 'label.resource.limit.request.expiry', value: 'message.resource.limit.request.guide.example.expiry' },
        { label: 'label.reason', value: 'message.resource.limit.request.guide.example.reason' }
      ]
    }
  }
}
</script>

<style lang="less" scoped>
.request-guide {
  margin-bottom: 16px;
}

.request-guide-tips {
  margin: 0;
  padding-left: 20px;

  li + li {
    margin-top: 6px;
  }
}

.request-guide-example {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid rgba(128, 128, 128, 0.25);

  dl {
    display: grid;
    grid-template-columns: max-content 1fr;
    gap: 4px 16px;
    margin: 8px 0 0;
  }

  dt {
    font-weight: normal;
    opacity: 0.65;
  }

  dd {
    margin: 0;
  }
}
</style>
