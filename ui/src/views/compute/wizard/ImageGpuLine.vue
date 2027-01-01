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
  <div class="image-gpu-line">
    <a-typography-text type="secondary">{{ line }}</a-typography-text>
  </div>
</template>

<script>
import { imageDriver, imageGpuTypes } from '@/utils/gpuType'

export default {
  name: 'ImageGpuLine',
  props: {
    image: {
      type: Object,
      required: true
    }
  },
  computed: {
    line () {
      const types = imageGpuTypes(this.image)
      if (types.length === 0) {
        return this.$t('message.image.gpu.none')
      }
      return `${['NVIDIA', imageDriver(this.image)].filter(part => part).join(' ')} · ${types.join(', ')}`
    }
  }
}
</script>

<style lang="less" scoped>
  .image-gpu-line {
    font-size: 12px;
  }
</style>
