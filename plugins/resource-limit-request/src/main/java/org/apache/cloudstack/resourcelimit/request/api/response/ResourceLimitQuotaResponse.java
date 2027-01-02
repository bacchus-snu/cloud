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


package org.apache.cloudstack.resourcelimit.request.api.response;

import java.util.Map;

import org.apache.cloudstack.api.BaseResponse;

import com.cloud.serializer.Param;
import com.google.gson.annotations.SerializedName;

/** A quota of an account, per item; -1 is unlimited, and an item that has no one value is absent. */
public class ResourceLimitQuotaResponse extends BaseResponse {

    @SerializedName("cpu")
    @Param(description = "vCPUs of Instances without a GPU; -1 for unlimited")
    private Long cpu;

    @SerializedName("memory")
    @Param(description = "Memory of Instances without a GPU, in MiB; -1 for unlimited")
    private Long memory;

    @SerializedName("storage")
    @Param(description = "Storage of volumes and snapshots together, in GiB; -1 for unlimited")
    private Long storage;

    @SerializedName("gpu")
    @Param(description = "GPUs per GPU type that has a one-GPU offering; -1 for unlimited")
    private Map<String, Long> gpu;

    public ResourceLimitQuotaResponse(Long cpu, Long memory, Long storage, Map<String, Long> gpu) {
        this.cpu = cpu;
        this.memory = memory;
        this.storage = storage;
        this.gpu = gpu;
        setObjectName("quota");
    }

    public Long getCpu() {
        return cpu;
    }

    public Long getMemory() {
        return memory;
    }

    public Long getStorage() {
        return storage;
    }

    public Map<String, Long> getGpu() {
        return gpu;
    }
}
