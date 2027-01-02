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

import java.util.Date;
import java.util.Map;

import org.apache.cloudstack.api.ApiConstants;
import org.apache.cloudstack.api.BaseResponse;
import org.apache.cloudstack.api.EntityReference;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;

import com.cloud.serializer.Param;
import com.google.gson.annotations.SerializedName;

@EntityReference(value = ResourceLimitRequestChangeVO.class)
public class ResourceLimitRequestChangeResponse extends BaseResponse {

    @SerializedName(ApiConstants.ID)
    @Param(description = "The ID of the change")
    private String id;

    @SerializedName("requestid")
    @Param(description = "The ID of the request the change is of")
    private String requestId;

    @SerializedName("kind")
    @Param(description = "Ask (the Account asks for a change), Direct (an administrator changes the request), Approve, Reject, Revoke, GiveBack, Cancel, Expire or Remove (the Account was removed)")
    private String kind;

    @SerializedName(ApiConstants.STATE)
    @Param(description = "Pending, Approved, Rejected or Cancelled for an Ask; Approved for a Direct; Recorded for the other kinds")
    private String state;

    @SerializedName("actor")
    @Param(description = "The user who made the change or asked for it; absent for the system")
    private String actor;

    @SerializedName(ApiConstants.CREATED)
    @Param(description = "When the change was made or asked for")
    private Date created;

    @SerializedName("cpu")
    @Param(description = "The asked vCPUs of Instances without a GPU")
    private Long cpu;

    @SerializedName("memory")
    @Param(description = "The asked memory of Instances without a GPU, in MiB")
    private Long memory;

    @SerializedName("storage")
    @Param(description = "The asked storage of volumes and snapshots together, in GiB")
    private Long storage;

    @SerializedName("gpu")
    @Param(description = "The asked GPUs per GPU type")
    private Map<String, Long> gpu;

    @SerializedName("expiry")
    @Param(description = "The asked end of the grant; absent for none")
    private Date expiry;

    @SerializedName("reason")
    @Param(description = "Why the Account asks")
    private String reason;

    @SerializedName("decider")
    @Param(description = "The user who decided the Ask, or who withdrew it")
    private String decider;

    @SerializedName("decided")
    @Param(description = "When the Ask was decided or withdrawn")
    private Date decided;

    @SerializedName("comment")
    @Param(description = "The comment of the decision, or the reason given")
    private String comment;

    @SerializedName("beforestate")
    @Param(description = "The state of the request before the change")
    private String beforeState;

    @SerializedName("beforecpu")
    @Param(description = "The requested vCPUs before the change")
    private Long beforeCpu;

    @SerializedName("beforememory")
    @Param(description = "The requested memory before the change, in MiB")
    private Long beforeMemory;

    @SerializedName("beforestorage")
    @Param(description = "The requested storage before the change, in GiB")
    private Long beforeStorage;

    @SerializedName("beforegpu")
    @Param(description = "The requested GPUs per GPU type before the change")
    private Map<String, Long> beforeGpu;

    @SerializedName("beforereason")
    @Param(description = "The reason of the request before the change")
    private String beforeReason;

    @SerializedName("beforeexpiry")
    @Param(description = "The requested end of the grant before the change; absent for none")
    private Date beforeExpiry;

    @SerializedName("beforeapprovedcpu")
    @Param(description = "The granted vCPUs before the change; absent if nothing had been granted")
    private Long beforeApprovedCpu;

    @SerializedName("beforeapprovedmemory")
    @Param(description = "The granted memory before the change, in MiB")
    private Long beforeApprovedMemory;

    @SerializedName("beforeapprovedstorage")
    @Param(description = "The granted storage before the change, in GiB")
    private Long beforeApprovedStorage;

    @SerializedName("beforeapprovedgpu")
    @Param(description = "The granted GPUs per GPU type before the change")
    private Map<String, Long> beforeApprovedGpu;

    @SerializedName("beforeapprovedexpiry")
    @Param(description = "The end of the grant before the change; absent for none")
    private Date beforeApprovedExpiry;

    @SerializedName("beforeapprover")
    @Param(description = "The user of the last decision before the change")
    private String beforeApprover;

    @SerializedName("beforedecided")
    @Param(description = "When the last decision before the change was made")
    private Date beforeDecided;

    @SerializedName("beforecomment")
    @Param(description = "The comment of the last decision before the change")
    private String beforeComment;

    @SerializedName("afterstate")
    @Param(description = "The state of the request after the change")
    private String afterState;

    @SerializedName("afterapprovedcpu")
    @Param(description = "The granted vCPUs after the change; absent if nothing has been granted")
    private Long afterApprovedCpu;

    @SerializedName("afterapprovedmemory")
    @Param(description = "The granted memory after the change, in MiB")
    private Long afterApprovedMemory;

    @SerializedName("afterapprovedstorage")
    @Param(description = "The granted storage after the change, in GiB")
    private Long afterApprovedStorage;

    @SerializedName("afterapprovedgpu")
    @Param(description = "The granted GPUs per GPU type after the change")
    private Map<String, Long> afterApprovedGpu;

    @SerializedName("afterapprovedexpiry")
    @Param(description = "The end of the grant after the change; absent for none")
    private Date afterApprovedExpiry;

    public ResourceLimitRequestChangeResponse() {
        setObjectName("resourcelimitrequestchange");
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getActor() {
        return actor;
    }

    public void setActor(String actor) {
        this.actor = actor;
    }

    public Date getCreated() {
        return created;
    }

    public void setCreated(Date created) {
        this.created = created;
    }

    public Long getCpu() {
        return cpu;
    }

    public void setCpu(Long cpu) {
        this.cpu = cpu;
    }

    public Long getMemory() {
        return memory;
    }

    public void setMemory(Long memory) {
        this.memory = memory;
    }

    public Long getStorage() {
        return storage;
    }

    public void setStorage(Long storage) {
        this.storage = storage;
    }

    public Map<String, Long> getGpu() {
        return gpu;
    }

    public void setGpu(Map<String, Long> gpu) {
        this.gpu = gpu;
    }

    public Date getExpiry() {
        return expiry;
    }

    public void setExpiry(Date expiry) {
        this.expiry = expiry;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getDecider() {
        return decider;
    }

    public void setDecider(String decider) {
        this.decider = decider;
    }

    public Date getDecided() {
        return decided;
    }

    public void setDecided(Date decided) {
        this.decided = decided;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public String getBeforeState() {
        return beforeState;
    }

    public void setBeforeState(String beforeState) {
        this.beforeState = beforeState;
    }

    public Long getBeforeCpu() {
        return beforeCpu;
    }

    public void setBeforeCpu(Long beforeCpu) {
        this.beforeCpu = beforeCpu;
    }

    public Long getBeforeMemory() {
        return beforeMemory;
    }

    public void setBeforeMemory(Long beforeMemory) {
        this.beforeMemory = beforeMemory;
    }

    public Long getBeforeStorage() {
        return beforeStorage;
    }

    public void setBeforeStorage(Long beforeStorage) {
        this.beforeStorage = beforeStorage;
    }

    public Map<String, Long> getBeforeGpu() {
        return beforeGpu;
    }

    public void setBeforeGpu(Map<String, Long> beforeGpu) {
        this.beforeGpu = beforeGpu;
    }

    public String getBeforeReason() {
        return beforeReason;
    }

    public void setBeforeReason(String beforeReason) {
        this.beforeReason = beforeReason;
    }

    public Date getBeforeExpiry() {
        return beforeExpiry;
    }

    public void setBeforeExpiry(Date beforeExpiry) {
        this.beforeExpiry = beforeExpiry;
    }

    public Long getBeforeApprovedCpu() {
        return beforeApprovedCpu;
    }

    public void setBeforeApprovedCpu(Long beforeApprovedCpu) {
        this.beforeApprovedCpu = beforeApprovedCpu;
    }

    public Long getBeforeApprovedMemory() {
        return beforeApprovedMemory;
    }

    public void setBeforeApprovedMemory(Long beforeApprovedMemory) {
        this.beforeApprovedMemory = beforeApprovedMemory;
    }

    public Long getBeforeApprovedStorage() {
        return beforeApprovedStorage;
    }

    public void setBeforeApprovedStorage(Long beforeApprovedStorage) {
        this.beforeApprovedStorage = beforeApprovedStorage;
    }

    public Map<String, Long> getBeforeApprovedGpu() {
        return beforeApprovedGpu;
    }

    public void setBeforeApprovedGpu(Map<String, Long> beforeApprovedGpu) {
        this.beforeApprovedGpu = beforeApprovedGpu;
    }

    public Date getBeforeApprovedExpiry() {
        return beforeApprovedExpiry;
    }

    public void setBeforeApprovedExpiry(Date beforeApprovedExpiry) {
        this.beforeApprovedExpiry = beforeApprovedExpiry;
    }

    public String getBeforeApprover() {
        return beforeApprover;
    }

    public void setBeforeApprover(String beforeApprover) {
        this.beforeApprover = beforeApprover;
    }

    public Date getBeforeDecided() {
        return beforeDecided;
    }

    public void setBeforeDecided(Date beforeDecided) {
        this.beforeDecided = beforeDecided;
    }

    public String getBeforeComment() {
        return beforeComment;
    }

    public void setBeforeComment(String beforeComment) {
        this.beforeComment = beforeComment;
    }

    public String getAfterState() {
        return afterState;
    }

    public void setAfterState(String afterState) {
        this.afterState = afterState;
    }

    public Long getAfterApprovedCpu() {
        return afterApprovedCpu;
    }

    public void setAfterApprovedCpu(Long afterApprovedCpu) {
        this.afterApprovedCpu = afterApprovedCpu;
    }

    public Long getAfterApprovedMemory() {
        return afterApprovedMemory;
    }

    public void setAfterApprovedMemory(Long afterApprovedMemory) {
        this.afterApprovedMemory = afterApprovedMemory;
    }

    public Long getAfterApprovedStorage() {
        return afterApprovedStorage;
    }

    public void setAfterApprovedStorage(Long afterApprovedStorage) {
        this.afterApprovedStorage = afterApprovedStorage;
    }

    public Map<String, Long> getAfterApprovedGpu() {
        return afterApprovedGpu;
    }

    public void setAfterApprovedGpu(Map<String, Long> afterApprovedGpu) {
        this.afterApprovedGpu = afterApprovedGpu;
    }

    public Date getAfterApprovedExpiry() {
        return afterApprovedExpiry;
    }

    public void setAfterApprovedExpiry(Date afterApprovedExpiry) {
        this.afterApprovedExpiry = afterApprovedExpiry;
    }
}
