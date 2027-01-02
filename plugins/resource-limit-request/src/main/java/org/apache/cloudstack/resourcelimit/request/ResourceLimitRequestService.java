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

package org.apache.cloudstack.resourcelimit.request;

import java.util.Map;
import java.util.TreeMap;

import org.apache.cloudstack.api.response.ListResponse;
import org.apache.cloudstack.resourcelimit.ResourceLimitGrantService;
import org.apache.cloudstack.resourcelimit.request.api.command.AmendResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ListResourceLimitRequestChangesCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ListResourceLimitRequestsCmd;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestChangeResponse;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestResponse;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;

import com.cloud.exception.InvalidParameterValueException;
import com.cloud.utils.component.PluggableService;

/**
 * Requests of accounts for CPU, memory, storage and GPUs per GPU type, decided by the accounts whose role rules allow
 * approveResourceLimitRequest. Values are vCPUs and GPUs counted, memory in MiB and storage in GiB;
 * the storage is the one quota of volumes and snapshots together.
 */
public interface ResourceLimitRequestService extends ResourceLimitGrantService, PluggableService {

    String CPU = "cpu";
    String MEMORY = "memory";
    String STORAGE = "storage";
    String GPU = "gpu";
    String GPU_TYPE = "type";
    String GPU_COUNT = "count";
    String EXPIRY = "expiry";
    String REASON = "reason";
    String COMMENT = "comment";
    String REVISION = "revision";

    ResourceLimitRequestVO createRequest(CreateResourceLimitRequestCmd cmd);

    ListResponse<ResourceLimitRequestResponse> listRequests(ListResourceLimitRequestsCmd cmd);

    /** The journal of a request, oldest first, for whoever may list the request. */
    ListResponse<ResourceLimitRequestChangeResponse> listChanges(ListResourceLimitRequestChangesCmd cmd);

    ResourceLimitRequestVO cancelRequest(long id);

    ResourceLimitRequestVO approveRequest(ApproveResourceLimitRequestCmd cmd);

    ResourceLimitRequestVO rejectRequest(long id, String reason);

    /** @param revision the revision the decision is made on, or null to decide on the request as it is */
    ResourceLimitRequestVO revokeRequest(long id, Long revision, String reason);

    /** Asks for a change of a decided request of the caller's own account, in place of a change that still waits. */
    ResourceLimitRequestChangeVO createChange(CreateResourceLimitRequestChangeCmd cmd);

    /** Withdraws an Ask of the caller's own account that still waits. */
    ResourceLimitRequestChangeVO cancelChange(long id);

    ResourceLimitRequestChangeVO approveChange(ApproveResourceLimitRequestChangeCmd cmd);

    ResourceLimitRequestChangeVO rejectChange(long id, Long revision, String reason);

    /** Approves a decided request with other values or another expiry, whatever the decision was; not while an Ask waits. */
    ResourceLimitRequestVO amendRequest(AmendResourceLimitRequestCmd cmd);

    ResourceLimitRequestResponse createResponse(ResourceLimitRequestVO request);

    ResourceLimitRequestChangeResponse createChangeResponse(ResourceLimitRequestChangeVO change);

    /**
     * Reads a GPU count map parameter given as {@code gpu[i].type} and {@code gpu[i].count}.
     *
     * @return the counts per GPU type tag, or null when the parameter was not given
     */
    static Map<String, Long> gpuCounts(Map<String, Map<String, String>> parameter) {
        if (parameter == null) {
            return null;
        }
        Map<String, Long> counts = new TreeMap<>();
        for (Map<String, String> entry : parameter.values()) {
            String type = entry.get(GPU_TYPE);
            String count = entry.get(GPU_COUNT);
            if (type == null || type.trim().isEmpty() || count == null) {
                throw new InvalidParameterValueException("Each gpu entry needs a type and a count");
            }
            long value;
            try {
                value = Long.parseLong(count.trim());
            } catch (NumberFormatException e) {
                throw new InvalidParameterValueException(String.format("The GPU count %s of type %s is not a number", count, type));
            }
            if (counts.put(type.trim(), value) != null) {
                throw new InvalidParameterValueException(String.format("GPU type %s is given twice", type));
            }
        }
        return counts;
    }
}
