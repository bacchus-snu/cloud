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
    v-ctrl-enter="handleSubmit"
    @finish="handleSubmit"
    layout="vertical">
    <a-alert type="warning" show-icon>
      <template #message>
        <span style="margin-bottom: 5px" v-html="$t('message.reinstall.vm')" />
        <p v-if="expungeOnDestroy" class="reinstall-now">{{ $t('message.reinstall.vm.now') }}</p>
      </template>
    </a-alert>
    <a-alert
      v-if="presentRemoved"
      class="present-image-removed"
      type="warning"
      show-icon
      :message="$t('message.reinstall.vm.image.removed')" />
    <a-form-item v-else-if="rootRead">
      <a-radio class="present-image" :checked="keepsPresent" @change="keepPresent">
        {{ $t('label.reinstall.vm.same.image') }}<span v-if="presentImageName">: {{ presentImageName }}</span>
      </a-radio>
    </a-form-item>
    <os-based-image-selection
      v-if="isModernImageSelection && rootRead"
      :key="templateKey"
      :imageTypeSelectionAllowed="false"
      :guestOsCategories="options.guestOsCategories"
      :guestOsCategoriesLoading="loading.guestOsCategories"
      :selectedGuestOsCategoryId="selectedGuestOsCategoryId"
      :imageItems="fittingTemplates"
      :imagesLoading="loading.templates"
      :filterOption="filterOption"
      :preFillContent="dataPreFill"
      @change-guest-os-category="onSelectGuestOsCategory"
      @handle-image-search-filter="($event) => fetchAllTemplates($event)"
      @update-image="updateFieldValue" />
    <a-form-item v-else-if="rootRead">
      <template-iso-selection
        input-decorator="templateid"
        :items="fittingTemplates"
        :selected="tabKey"
        :loading="loading.templates"
        :preFillContent="dataPreFill"
        :key="templateKey"
        @handle-search-filter="($event) => fetchAllTemplates($event)"
        @update-template-iso="updateFieldValue" />
    </a-form-item>
    <a-form-item>
      <template #label>
        <tooltip-label
          :title="$t('label.override.root.diskoffering')"
          :tooltip="apiParams.diskofferingid.description"
        />
      </template>
      <a-switch
        v-model:checked="overrideDiskOffering"
        @change="val => { overrideDiskOffering = val }"
      />
    </a-form-item>
    <a-form-item v-if="overrideDiskOffering">
      <disk-offering-selection
        :items="options.diskOfferings"
        :row-count="count.diskOfferings"
        :zoneId="resource.zoneId"
        :value="diskOffering ? diskOffering.id : ''"
        :loading="loading.diskOfferings"
        :preFillContent="dataPreFill"
        :isIsoSelected="false"
        :isRootDiskOffering="true"
        @on-selected-disk-size="onSelectDiskSize"
        @handle-search-filter="($event) => fetchDiskOfferings($event)"
      />
    </a-form-item>
    <a-form-item v-if="diskOffering && (diskOffering.iscustomized || diskOffering.iscustomizediops)">
      <disk-size-selection
        input-decorator="rootdisksize"
        :diskSelected="diskOffering"
        :isCustomized="diskOffering.iscustomized"
        :minDiskSize="rootDiskMin"
        :maxDiskSize="maxStorage"
        :initialDiskSize="rootDiskDefault"
        @handler-error="handlerError"
        @update-disk-size="updateFieldValue"
        @update-root-disk-iops-value="updateFieldValue"
      />
    </a-form-item>
    <a-form-item v-if="!(diskOffering && diskOffering.iscustomized)">
      <template #label>
        <tooltip-label
          :title="$t('label.os.disk.size.change')"
          :tooltip="apiParams.rootdisksize.description"
        />
      </template>
      <a-switch
        v-model:checked="overrideDiskSize"
        @change="val => { overrideDiskSize = val }"
      />
      <disk-size-selection
        v-if="overrideDiskSize"
        input-decorator="rootdisksize"
        :isCustomized="true"
        :minDiskSize="rootDiskMin"
        :maxDiskSize="maxStorage"
        :initialDiskSize="rootDiskDefault"
        @update-disk-size="(input, value) => updateFieldValue('overrideRootDiskSize', value)"
        style="margin-top: 10px;"
      />
    </a-form-item>
    <a-form-item v-if="!expungeOnDestroy">
      <template #label>
        <tooltip-label
          :title="$t('label.expunge')"
          :tooltip="apiParams.expunge.description"
        />
      </template>
      <a-switch
        v-model:checked="expungeDisk"
        @change="val => { expungeDisk = val }"
      />
    </a-form-item>
    <div
      :span="24"
      class="action-button"
    >
      <a-button @click="closeAction">{{ $t('label.cancel') }}</a-button>
      <a-button
        ref="submit"
        type="primary"
        :disabled="presentRemoved && !templateid"
        @click="handleSubmit"
      >{{ $t('label.ok') }}</a-button>
    </div>
  </a-form>
</template>

<script>
import { getAPI, postAPI } from '@/api'
import DiskOfferingSelection from '@views/compute/wizard/DiskOfferingSelection'
import DiskSizeSelection from '@views/compute/wizard/DiskSizeSelection'
import OsBasedImageSelection from '@views/compute/wizard/OsBasedImageSelection'
import TemplateIsoSelection from '@views/compute/wizard/TemplateIsoSelection'
import TooltipLabel from '@/components/widgets/TooltipLabel'
import _ from 'lodash'
import { fetchCapabilities } from '@/utils/placement'
import { instanceName } from '@/utils/instanceName'
import { loadQuota, remainingStorage } from '@/utils/limits'
import { imageFitsOffering } from '@/utils/gpuType'

export default {
  name: 'ReinstallVM',
  components: {
    DiskOfferingSelection,
    DiskSizeSelection,
    TemplateIsoSelection,
    OsBasedImageSelection,
    TooltipLabel
  },
  props: {
    resource: {
      type: Object,
      required: true
    }
  },
  inject: ['parentFetchData'],
  data () {
    return {
      overrideDiskOffering: false,
      overrideDiskSize: false,
      expungeDisk: false,
      selectedGuestOsCategoryId: null,
      options: {
        templates: {},
        diskOfferings: [],
        guestOsCategories: []
      },
      loading: {
        templates: false,
        diskOfferings: false,
        guestOsCategories: false
      },
      count: {
        diskOfferings: 0
      },
      rootDiskSizeKey: 'details[0].rootdisksize',
      minIopsKey: 'details[0].minIops',
      maxIopsKey: 'details[0].maxIops',
      rootdisksize: 0,
      minIops: 0,
      maxIops: 0,
      diskOffering: {},
      imageSearchFilters: null,
      templateid: null,
      templateKey: 0,
      capabilities: {},
      quota: null,
      rootSizeGiB: null,
      // the present image is the ROOT volume's template (the instance's own templateid may be stale), or for an instance
      // installed from an ISO, whose root names no template, that ISO
      rootRead: false,
      rootTemplateId: null,
      isoImageId: null,
      presentImageName: '',
      presentRemoved: false,
      currentTemplate: null,
      currentOffering: null,
      dataPreFill: {
        templateid: null,
        // no row of the list is chosen for the user: the present image is a choice of its own above it
        keepsImage: true,
        diskofferingid: this.resource.diskofferingid
      }
    }
  },
  beforeCreate () {
    this.apiParams = this.$getApiParams('restoreVirtualMachine')
  },
  created () {
    this.fetchDiskOfferings({})
    this.fetchLimits()
    // the image selection is shown once the present image is known, after its lists have been laid out
    this.fetchRoot().then(() => {
      this.fetchData()
      this.rootRead = true
    })
  },
  computed: {
    presentImageId () {
      return this.rootTemplateId || this.isoImageId
    },
    keepsPresent () {
      return !this.templateid || this.templateid === this.presentImageId
    },
    // The templates a new root for the instance's offering can be made from (a GPU offering takes only a template made
    // for its GPU, any other offering every template), and always the one the instance has, which reinstalls as it is.
    // Until the offering is known every template is listed; the server refuses a choice that does not fit.
    fittingTemplates () {
      if (!this.currentOffering) {
        return this.options.templates
      }
      const fitting = {}
      for (const [filter, entry] of Object.entries(this.options.templates)) {
        const all = (entry && entry.template) || []
        const kept = all.filter(t => t.id === this.presentImageId || imageFitsOffering(t, this.currentOffering))
        fitting[filter] = { ...entry, template: kept, count: Math.max((entry.count || 0) - (all.length - kept.length), kept.length) }
      }
      return fitting
    },
    // The new root is bounded as the root of a new instance is: the operator's floor, raised to the size of the template
    // it is made from (the chosen one, else the one it has), and the remaining storage quota above, to which the root it
    // replaces is added back, since the server counts only the change.
    templateSizeGiB () {
      let template = this.currentTemplate
      if (this.templateid) {
        for (const entry of Object.values(this.options.templates)) {
          template = (entry.template || []).find(option => option.id === this.templateid) || template
        }
      }
      return Math.ceil((template && template.size ? template.size : 0) / (1024 * 1024 * 1024))
    },
    rootDiskMin () {
      return Math.max(this.templateSizeGiB, Number(this.capabilities.rootdisksizemin) || 0)
    },
    rootDiskDefault () {
      return Math.max(this.rootDiskMin, Number(this.capabilities.rootdisksizedefault) || 0)
    },
    maxStorage () {
      const remaining = remainingStorage(this.quota)
      return remaining === null || this.rootSizeGiB === null ? null : remaining + this.rootSizeGiB
    },
    isNormalAndDomainUser () {
      return ['DomainAdmin', 'User'].includes(this.$store.getters.userInfo.roletype)
    },
    isModernImageSelection () {
      return this.$config.imageSelectionInterface === undefined || this.$config.imageSelectionInterface === 'modern'
    },
    imageSelection () {
      return this.isModernImageSelection ? 'modern' : 'legacy'
    },
    showUserCategoryForModernImageSelection () {
      return this.$config.showUserCategoryForModernImageSelection === undefined || this.$config.showUserCategoryForModernImageSelection
    },
    showAllCategoryForModernImageSelection () {
      return this.$config.showAllCategoryForModernImageSelection
    },
    expungeOnDestroy () {
      return typeof this.capabilities.expungeondestroy === 'boolean'
        ? this.capabilities.expungeondestroy
        : this.$store.getters.features?.expungeondestroy === true
    }
  },
  methods: {
    fetchLimits () {
      fetchCapabilities(this.resource.domainid).then(capabilities => {
        this.capabilities = capabilities
      }).catch(() => {})
      loadQuota(this.resource, this.$store.getters.userInfo, this.$store.getters.apis).then(quota => {
        this.quota = quota
      })
      if (this.resource.serviceofferingid) {
        getAPI('listServiceOfferings', { id: this.resource.serviceofferingid, state: 'all' }).then(response => {
          this.currentOffering = response?.listserviceofferingsresponse?.serviceoffering?.[0] || null
        }).catch(() => {})
      }
    },
    fetchRoot () {
      if (!('listVolumes' in this.$store.getters.apis)) {
        return Promise.resolve()
      }
      return getAPI('listVolumes', { virtualmachineid: this.resource.id, type: 'ROOT', listall: true }).then(response => {
        const root = response?.listvolumesresponse?.volume?.[0]
        this.rootSizeGiB = root && root.size ? Math.floor(Number(root.size) / (1024 * 1024 * 1024)) : null
        this.rootTemplateId = root?.templateid || null
        const fromIso = root && !root.templateid && this.resource.templateformat === 'ISO'
        this.isoImageId = fromIso ? this.resource.templateid : null
        // the answers name the template also when it is hidden from the user or removed
        const named = fromIso ? this.resource : root
        this.presentImageName = named?.templatedisplaytext || named?.templatename || ''
        this.fetchPresentImage()
      }).catch(() => {})
    },
    // A removed image answers with an empty list and cannot be reinstalled. One hidden from the user is refused with an
    // error, as a removed one that was hidden is too: the server then says so when asked to reinstall it.
    fetchPresentImage () {
      const kind = this.isoImageId ? 'iso' : 'template'
      const command = kind === 'iso' ? 'listIsos' : 'listTemplates'
      if (!this.presentImageId || !(command in this.$store.getters.apis)) {
        return
      }
      const filter = this.isNormalAndDomainUser ? 'executable' : 'all'
      getAPI(command, { id: this.presentImageId, [kind + 'filter']: filter }).then(response => {
        const answer = response?.[command.toLowerCase() + 'response']
        this.currentTemplate = answer?.[kind]?.[0] || null
        this.presentRemoved = !!answer && !this.currentTemplate
      }).catch(() => {})
    },
    keepPresent () {
      if (this.templateid) {
        this.templateid = null
        this.dataPreFill.templateid = null
        // the list forgets its choice only by being built anew
        this.templateKey++
      }
    },
    fetchData () {
      if (this.isModernImageSelection) {
        this.fetchGuestOsCategories()
      } else {
        this.fetchAllTemplates()
      }
    },
    getImageFilters (params, forReset) {
      if (this.isModernImageSelection) {
        if (this.selectedGuestOsCategoryId === '0') {
          return ['self']
        }
        if (this.isModernImageSelection && params && !forReset) {
          if (params.featured) {
            return ['featured']
          } else if (params.public) {
            return ['community']
          }
        }
        return this.isNormalAndDomainUser ? ['executable'] : ['all']
      }
      return [
        'featured',
        'community',
        'selfexecutable',
        'sharedexecutable'
      ]
    },
    closeAction () {
      this.$emit('close-action')
    },
    handlerError (error) {
      this.error = error
    },
    handleSubmit () {
      if (this.presentRemoved && !this.templateid) {
        return
      }
      const params = {
        virtualmachineid: this.resource.id
      }
      // Without a templateid the server reinstalls the root's template, even one the user may no longer deploy. It finds
      // the ISO of an instance only while that is attached, so an ISO's ID is sent.
      const chosen = this.templateid || this.isoImageId
      if (chosen && chosen !== this.rootTemplateId) {
        params.templateid = chosen
      }
      if (this.overrideDiskOffering) {
        params.diskofferingid = this.diskOffering.id
        if (this.diskOffering.iscustomized) {
          params[this.rootDiskSizeKey] = this.rootdisksize
        }
        if (this.diskOffering.iscustomizediops) {
          params[this.minIopsKey] = this.minIops
          params[this.maxIopsKey] = this.maxIops
        }
      }
      if (this.overrideDiskSize && this.overrideRootDiskSize) {
        params.rootdisksize = this.overrideRootDiskSize
      }
      if (!this.expungeOnDestroy) {
        params.expunge = this.expungeDisk
      }
      postAPI('restoreVirtualMachine', params).then(response => {
        this.$pollJob({
          jobId: response.restorevmresponse.jobid,
          successMessage: this.$t('label.reinstall.vm') + ' ' + this.$t('label.success'),
          successMethod: (result) => {
            const vm = result.jobresult.virtualmachine || {}
            const name = vm.displayname || vm.name || vm.id
            if (result.jobstatus === 1 && vm.password) {
              this.$notification.success({
                message: `${this.$t('label.reinstall.vm')}: ` + name,
                description: `${this.$t('label.password.reset.confirm')}: ` + vm.password,
                duration: 0
              })
            }
          },
          errorMessage: this.$t('label.reinstall.vm') + ' ' + this.$t('label.failed'),
          errorMethod: (result) => {
            this.closeAction()
          },
          loadingMessage: this.$t('label.reinstall.vm') + ': ' + instanceName(this.resource),
          catchMessage: this.$t('error.fetching.async.job.result')
        })
      }).catch(error => {
        this.$notifyError(error)
        this.closeAction()
      }).finally(() => {
        this.closeAction()
      })
    },
    fetchGuestOsCategories () {
      this.loading.guestOsCategories = true
      const params = {
        zoneid: this.resource.zoneid,
        arch: this.resource.arch,
        isiso: false,
        featured: true,
        showicon: true
      }
      getAPI('listOsCategories', params).then((response) => {
        this.options.guestOsCategories = response?.listoscategoriesresponse?.oscategory || []
        if (this.showUserCategoryForModernImageSelection) {
          const userCategory = {
            id: '0',
            name: this.$t('label.user')
          }
          if (this.$store.getters.avatar) {
            userCategory.icon = {
              base64image: this.$store.getters.avatar
            }
          }
          this.options.guestOsCategories.push(userCategory)
        }
        if (this.showAllCategoryForModernImageSelection) {
          this.options.guestOsCategories.push({
            id: '-1',
            name: this.$t('label.all')
          })
        }
        this.selectedGuestOsCategoryId = this.options.guestOsCategories[0].id
      }).finally(() => {
        this.loading.guestOsCategories = false
        this.fetchAllTemplates()
      })
    },
    fetchAllTemplates (params) {
      const promises = []
      const templates = {}
      this.loading.templates = true
      this.imageSearchFilters = params
      const templateFilters = this.getImageFilters(params)
      templateFilters.forEach((filter) => {
        templates[filter] = { count: 0, template: [] }
        promises.push(this.fetchTemplates(filter, params))
      })
      this.options.templates = templates
      Promise.all(promises).then((response) => {
        response.forEach((resItem, idx) => {
          templates[templateFilters[idx]] = _.isEmpty(resItem.listtemplatesresponse) ? { count: 0, template: [] } : resItem.listtemplatesresponse
          this.options.templates = { ...templates }
        })
      }).catch((reason) => {
        console.log(reason)
      }).finally(() => {
        this.loading.templates = false
      })
    },
    fetchTemplates (templateFilter, params) {
      const args = Object.assign({}, params)
      if (this.isModernImageSelection && this.selectedGuestOsCategoryId && !['-1', '0'].includes(this.selectedGuestOsCategoryId)) {
        args.oscategoryid = this.selectedGuestOsCategoryId
      }
      if (!args.page || args.keyword || (args.category && args.category !== templateFilter)) {
        args.page = 1
      }
      args.pageSize = args.pageSize || 10
      args.zoneid = this.resource.zoneid
      args.templatefilter = templateFilter
      args.isready = true
      if (this.resource.arch) {
        args.arch = this.resource.arch
      }
      args.details = 'all'
      args.showicon = 'true'

      return new Promise((resolve, reject) => {
        getAPI('listTemplates', args).then((response) => {
          resolve(response)
        }).catch((reason) => {
          reject(reason)
        })
      })
    },
    fetchDiskOfferings (params) {
      getAPI('listDiskOfferings', { zoneid: this.resource.zoneid, listall: true, ...params }).then((response) => {
        this.options.diskOfferings = response?.listdiskofferingsresponse?.diskoffering || []
        this.count.diskOfferings = response?.listdiskofferingsresponse?.count || 0
      })
    },
    onSelectGuestOsCategory (value) {
      this.selectedGuestOsCategoryId = value
      this.fetchAllTemplates(this.imageSearchFilters)
    },
    onSelectDiskSize (rowSelected) {
      this.diskOffering = rowSelected
      this.dataPreFill.diskofferingid = rowSelected.id
    },
    updateFieldValue (input, value) {
      this[input] = value
      this.dataPreFill[input] = value
    },
    filterOption (input, option) {
      return option.label.toUpperCase().indexOf(input.toUpperCase()) >= 0
    }
  }
}
</script>

<style
  scoped
  lang="scss"
>
.ant-form {
  width: 90vw;

  @media (min-width: 700px) {
    width: 50vw;
  }
}
</style>
