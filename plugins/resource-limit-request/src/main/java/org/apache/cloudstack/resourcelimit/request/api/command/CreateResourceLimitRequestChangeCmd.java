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


package org.apache.cloudstack.resourcelimit.request.api.command;

import java.util.Map;

import javax.inject.Inject;

import org.apache.cloudstack.acl.RoleType;
import org.apache.cloudstack.api.APICommand;
import org.apache.cloudstack.api.ApiConstants;
import org.apache.cloudstack.api.BaseCmd;
import org.apache.cloudstack.api.Parameter;
import org.apache.cloudstack.resourcelimit.request.ResourceLimitRequestService;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestChangeResponse;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestResponse;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;

import com.cloud.user.Account;

@APICommand(name = "createResourceLimitRequestChange", description = "Asks for a change of a decided resource limit request of the caller's Account; the values are the whole set "
        + "wanted from the request, so a value left out is asked for as zero, and they replace a change that still waits",
        responseObject = ResourceLimitRequestChangeResponse.class, entityType = {}, requestHasSensitiveInfo = false, responseHasSensitiveInfo = false,
        authorized = {RoleType.Admin, RoleType.ResourceAdmin, RoleType.DomainAdmin, RoleType.User}, since = "4.23.0.101")
public class CreateResourceLimitRequestChangeCmd extends BaseCmd {

    @Inject
    ResourceLimitRequestService resourceLimitRequestService;

    @Parameter(name = ApiConstants.ID, type = CommandType.UUID, entityType = ResourceLimitRequestResponse.class, required = true, description = "The ID of the request")
    private Long id;

    @Parameter(name = ResourceLimitRequestService.REVISION, type = CommandType.LONG,
            description = "The revision of the request that the change is made from; when given, a request that has changed since is left as it is")
    private Long revision;

    @Parameter(name = ResourceLimitRequestService.CPU, type = CommandType.LONG,
            description = "Wanted vCPUs of Instances without a GPU; none when absent")
    private Long cpu;

    @Parameter(name = ResourceLimitRequestService.MEMORY, type = CommandType.LONG,
            description = "Wanted memory of Instances without a GPU, in MiB; none when absent")
    private Long memory;

    @Parameter(name = ResourceLimitRequestService.STORAGE, type = CommandType.LONG,
            description = "Wanted storage of volumes and snapshots together, in GiB; none when absent")
    private Long storage;

    @Parameter(name = ResourceLimitRequestService.GPU, type = CommandType.MAP,
            description = "Wanted GPUs per GPU type, as gpu[0].type=<GPU type tag>&gpu[0].count=<GPUs>; each GPU comes with its type's vCPUs and memory; "
                    + "none of a type that is absent")
    private Map<String, Map<String, String>> gpu;

    @Parameter(name = ResourceLimitRequestService.EXPIRY, type = CommandType.STRING,
            description = "The last day of the grant, as yyyy-MM-dd; it ends at 23:59:59 in the zone of resource.request.expiry.timezone")
    private String expiry;

    @Parameter(name = ResourceLimitRequestService.REASON, type = CommandType.STRING, length = 1024,
            description = "Why the Account asks")
    private String reason;

    public Long getId() {
        return id;
    }

    public Long getRevision() {
        return revision;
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

    /** @return the GPUs per GPU type tag, or null when none were given */
    public Map<String, Long> getGpu() {
        return ResourceLimitRequestService.gpuCounts(gpu);
    }

    public String getExpiry() {
        return expiry;
    }

    public String getReason() {
        return reason;
    }

    @Override
    public long getEntityOwnerId() {
        ResourceLimitRequestVO request = _entityMgr.findById(ResourceLimitRequestVO.class, id);
        return request == null ? Account.ACCOUNT_ID_SYSTEM : request.getAccountId();
    }

    @Override
    public void execute() {
        ResourceLimitRequestChangeVO change = resourceLimitRequestService.createChange(this);
        ResourceLimitRequestChangeResponse response = resourceLimitRequestService.createChangeResponse(change);
        response.setResponseName(getCommandName());
        setResponseObject(response);
    }
}
