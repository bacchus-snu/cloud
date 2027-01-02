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


package org.apache.cloudstack.resourcelimit.request.vo;

import java.util.Date;
import java.util.Map;
import java.util.UUID;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;

import org.apache.cloudstack.api.Identity;
import org.apache.cloudstack.api.InternalIdentity;

import com.cloud.utils.db.GenericDao;

/**
 * One entry of the journal of a resource limit request: what happened to it after it was created, with the request as it
 * was before and its state and grant after. An Ask starts Pending and has neither before nor after until it ends; the
 * entry of any other kind is written finished.
 */
@Entity
@Table(name = "resource_limit_request_change")
public class ResourceLimitRequestChangeVO implements Identity, InternalIdentity {

    public enum Kind {
        /** the account asks for a change */
        Ask,
        /** an administrator changes the request */
        Direct,
        Approve, Reject, Revoke,
        /** the account gives up its grant */
        GiveBack,
        /** a Pending request is withdrawn */
        Cancel,
        Expire,
        /** the account was removed */
        Remove
    }

    /** Pending, Approved, Rejected and Cancelled are those of an Ask; a Direct is Approved, every other kind Recorded. */
    public enum State {
        Pending, Approved, Rejected, Cancelled, Recorded
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private long id;

    @Column(name = "uuid")
    private String uuid;

    @Column(name = "request_id")
    private long requestId;

    @Column(name = "seq")
    private long seq;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "state")
    private State state;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "asked_cpu")
    private Long askedCpu;

    @Column(name = "asked_memory_mib")
    private Long askedMemoryMib;

    @Column(name = "asked_storage_gib")
    private Long askedStorageGib;

    @Column(name = "asked_gpus", length = 65535)
    private String askedGpus;

    @Column(name = "asked_expiry")
    @Temporal(TemporalType.TIMESTAMP)
    private Date askedExpiry;

    @Column(name = "reason", length = 1024)
    private String reason;

    @Column(name = "decider_id")
    private Long deciderId;

    @Column(name = "decided_at")
    @Temporal(TemporalType.TIMESTAMP)
    private Date decidedAt;

    @Column(name = "ended_seq")
    private Long endedSeq;

    @Column(name = "comment", length = 1024)
    private String comment;

    @Enumerated(EnumType.STRING)
    @Column(name = "before_state")
    private ResourceLimitRequestVO.State beforeState;

    @Column(name = "before_cpu")
    private Long beforeCpu;

    @Column(name = "before_memory_mib")
    private Long beforeMemoryMib;

    @Column(name = "before_storage_gib")
    private Long beforeStorageGib;

    @Column(name = "before_gpus", length = 65535)
    private String beforeGpus;

    @Column(name = "before_reason", length = 1024)
    private String beforeReason;

    @Column(name = "before_requested_expiry")
    @Temporal(TemporalType.TIMESTAMP)
    private Date beforeRequestedExpiry;

    @Column(name = "before_approved_cpu")
    private Long beforeApprovedCpu;

    @Column(name = "before_approved_memory_mib")
    private Long beforeApprovedMemoryMib;

    @Column(name = "before_approved_storage_gib")
    private Long beforeApprovedStorageGib;

    @Column(name = "before_approved_gpus", length = 65535)
    private String beforeApprovedGpus;

    @Column(name = "before_approved_expiry")
    @Temporal(TemporalType.TIMESTAMP)
    private Date beforeApprovedExpiry;

    @Column(name = "before_approver_id")
    private Long beforeApproverId;

    @Column(name = "before_decided_at")
    @Temporal(TemporalType.TIMESTAMP)
    private Date beforeDecidedAt;

    @Column(name = "before_comment", length = 1024)
    private String beforeComment;

    @Enumerated(EnumType.STRING)
    @Column(name = "after_state")
    private ResourceLimitRequestVO.State afterState;

    @Column(name = "after_approved_cpu")
    private Long afterApprovedCpu;

    @Column(name = "after_approved_memory_mib")
    private Long afterApprovedMemoryMib;

    @Column(name = "after_approved_storage_gib")
    private Long afterApprovedStorageGib;

    @Column(name = "after_approved_gpus", length = 65535)
    private String afterApprovedGpus;

    @Column(name = "after_approved_expiry")
    @Temporal(TemporalType.TIMESTAMP)
    private Date afterApprovedExpiry;

    @Column(name = GenericDao.CREATED_COLUMN)
    private Date created;

    @Column(name = GenericDao.REMOVED_COLUMN)
    @Temporal(TemporalType.TIMESTAMP)
    private Date removed;

    public ResourceLimitRequestChangeVO() {
        uuid = UUID.randomUUID().toString();
    }

    private ResourceLimitRequestChangeVO(long requestId, long seq, Kind kind, State state, Long actorId, Date created) {
        this();
        this.requestId = requestId;
        this.seq = seq;
        this.kind = kind;
        this.state = state;
        this.actorId = actorId;
        this.created = created;
    }

    /**
     * The finished entry of any kind but an Ask; {@link #after} completes it once the request is changed.
     *
     * @param before the request, not changed yet
     * @param seq the number of this event of the request
     * @param actorId the user who acts, or null for the system
     */
    public static ResourceLimitRequestChangeVO of(ResourceLimitRequestVO before, long seq, Kind kind, Long actorId, Date now) {
        if (kind == Kind.Ask) {
            throw new IllegalArgumentException("An Ask is not written finished");
        }
        ResourceLimitRequestChangeVO change = new ResourceLimitRequestChangeVO(before.getId(), seq, kind, kind == Kind.Direct ? State.Approved : State.Recorded,
                actorId, now);
        change.before(before);
        return change;
    }

    /** An Ask that waits for its decision: all of what the account wants from the request. */
    public static ResourceLimitRequestChangeVO ask(ResourceLimitRequestVO request, long seq, Long actorId, Date now, long cpu, long memoryMib, long storageGib,
            Map<String, Long> gpus, Date expiry, String reason) {
        ResourceLimitRequestChangeVO ask = new ResourceLimitRequestChangeVO(request.getId(), seq, Kind.Ask, State.Pending, actorId, now);
        ask.askedCpu = cpu;
        ask.askedMemoryMib = memoryMib;
        ask.askedStorageGib = storageGib;
        ask.askedGpus = ResourceLimitRequestVO.toJson(gpus);
        ask.askedExpiry = expiry;
        ask.reason = reason;
        return ask;
    }

    // A change reaches the database only through a setter: the DAO records the setter calls on the entities it
    // produces, so before(), after() and end() go through setters.
    public void before(ResourceLimitRequestVO request) {
        setBeforeState(request.getState());
        setBeforeCpu(request.getCpu());
        setBeforeMemoryMib(request.getMemoryMib());
        setBeforeStorageGib(request.getStorageGib());
        setBeforeGpus(request.gpusAsStored());
        setBeforeReason(request.getReason());
        setBeforeRequestedExpiry(request.getRequestedExpiry());
        setBeforeApprovedCpu(request.getApprovedCpu());
        setBeforeApprovedMemoryMib(request.getApprovedMemoryMib());
        setBeforeApprovedStorageGib(request.getApprovedStorageGib());
        setBeforeApprovedGpus(request.approvedGpusAsStored());
        setBeforeApprovedExpiry(request.getApprovedExpiry());
        setBeforeApproverId(request.getApproverId());
        setBeforeDecidedAt(request.getDecidedAt());
        setBeforeComment(request.getComment());
    }

    public void after(ResourceLimitRequestVO request) {
        setAfterState(request.getState());
        setAfterApprovedCpu(request.getApprovedCpu());
        setAfterApprovedMemoryMib(request.getApprovedMemoryMib());
        setAfterApprovedStorageGib(request.getApprovedStorageGib());
        setAfterApprovedGpus(request.approvedGpusAsStored());
        setAfterApprovedExpiry(request.getApprovedExpiry());
    }

    /**
     * Ends an Ask that waits.
     *
     * @param seq the number of this event of the request
     * @param deciderId the user who decided or withdrew it, or null for the system
     */
    public void end(long seq, State state, Long deciderId, Date decidedAt, String comment) {
        setEndedSeq(seq);
        setState(state);
        setDeciderId(deciderId);
        setDecidedAt(decidedAt);
        setComment(comment);
    }

    @Override
    public long getId() {
        return id;
    }

    @Override
    public String getUuid() {
        return uuid;
    }

    public long getRequestId() {
        return requestId;
    }

    /** @return the number of the event of the request that wrote the entry: 1 for the first, one more for each that follows */
    public long getSeq() {
        return seq;
    }

    /** @return the number of the event of the request that ended the Ask; null while it waits, and for the other kinds */
    public Long getEndedSeq() {
        return endedSeq;
    }

    protected void setEndedSeq(Long endedSeq) {
        this.endedSeq = endedSeq;
    }

    public Kind getKind() {
        return kind;
    }

    public State getState() {
        return state;
    }

    protected void setState(State state) {
        this.state = state;
    }

    public Long getActorId() {
        return actorId;
    }

    public Long getAskedCpu() {
        return askedCpu;
    }

    public Long getAskedMemoryMib() {
        return askedMemoryMib;
    }

    public Long getAskedStorageGib() {
        return askedStorageGib;
    }

    public Map<String, Long> getAskedGpus() {
        return ResourceLimitRequestVO.fromJson(askedGpus);
    }

    public Date getAskedExpiry() {
        return askedExpiry;
    }

    public String getReason() {
        return reason;
    }

    public Long getDeciderId() {
        return deciderId;
    }

    protected void setDeciderId(Long deciderId) {
        this.deciderId = deciderId;
    }

    public Date getDecidedAt() {
        return decidedAt;
    }

    protected void setDecidedAt(Date decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public ResourceLimitRequestVO.State getBeforeState() {
        return beforeState;
    }

    protected void setBeforeState(ResourceLimitRequestVO.State beforeState) {
        this.beforeState = beforeState;
    }

    public Long getBeforeCpu() {
        return beforeCpu;
    }

    protected void setBeforeCpu(Long beforeCpu) {
        this.beforeCpu = beforeCpu;
    }

    public Long getBeforeMemoryMib() {
        return beforeMemoryMib;
    }

    protected void setBeforeMemoryMib(Long beforeMemoryMib) {
        this.beforeMemoryMib = beforeMemoryMib;
    }

    public Long getBeforeStorageGib() {
        return beforeStorageGib;
    }

    protected void setBeforeStorageGib(Long beforeStorageGib) {
        this.beforeStorageGib = beforeStorageGib;
    }

    public Map<String, Long> getBeforeGpus() {
        return ResourceLimitRequestVO.fromJson(beforeGpus);
    }

    protected void setBeforeGpus(String beforeGpus) {
        this.beforeGpus = beforeGpus;
    }

    public String getBeforeReason() {
        return beforeReason;
    }

    protected void setBeforeReason(String beforeReason) {
        this.beforeReason = beforeReason;
    }

    public Date getBeforeRequestedExpiry() {
        return beforeRequestedExpiry;
    }

    protected void setBeforeRequestedExpiry(Date beforeRequestedExpiry) {
        this.beforeRequestedExpiry = beforeRequestedExpiry;
    }

    public Long getBeforeApprovedCpu() {
        return beforeApprovedCpu;
    }

    protected void setBeforeApprovedCpu(Long beforeApprovedCpu) {
        this.beforeApprovedCpu = beforeApprovedCpu;
    }

    public Long getBeforeApprovedMemoryMib() {
        return beforeApprovedMemoryMib;
    }

    protected void setBeforeApprovedMemoryMib(Long beforeApprovedMemoryMib) {
        this.beforeApprovedMemoryMib = beforeApprovedMemoryMib;
    }

    public Long getBeforeApprovedStorageGib() {
        return beforeApprovedStorageGib;
    }

    protected void setBeforeApprovedStorageGib(Long beforeApprovedStorageGib) {
        this.beforeApprovedStorageGib = beforeApprovedStorageGib;
    }

    public Map<String, Long> getBeforeApprovedGpus() {
        return ResourceLimitRequestVO.fromJson(beforeApprovedGpus);
    }

    protected void setBeforeApprovedGpus(String beforeApprovedGpus) {
        this.beforeApprovedGpus = beforeApprovedGpus;
    }

    public Date getBeforeApprovedExpiry() {
        return beforeApprovedExpiry;
    }

    protected void setBeforeApprovedExpiry(Date beforeApprovedExpiry) {
        this.beforeApprovedExpiry = beforeApprovedExpiry;
    }

    public Long getBeforeApproverId() {
        return beforeApproverId;
    }

    protected void setBeforeApproverId(Long beforeApproverId) {
        this.beforeApproverId = beforeApproverId;
    }

    public Date getBeforeDecidedAt() {
        return beforeDecidedAt;
    }

    protected void setBeforeDecidedAt(Date beforeDecidedAt) {
        this.beforeDecidedAt = beforeDecidedAt;
    }

    public String getBeforeComment() {
        return beforeComment;
    }

    protected void setBeforeComment(String beforeComment) {
        this.beforeComment = beforeComment;
    }

    public ResourceLimitRequestVO.State getAfterState() {
        return afterState;
    }

    protected void setAfterState(ResourceLimitRequestVO.State afterState) {
        this.afterState = afterState;
    }

    public Long getAfterApprovedCpu() {
        return afterApprovedCpu;
    }

    protected void setAfterApprovedCpu(Long afterApprovedCpu) {
        this.afterApprovedCpu = afterApprovedCpu;
    }

    public Long getAfterApprovedMemoryMib() {
        return afterApprovedMemoryMib;
    }

    protected void setAfterApprovedMemoryMib(Long afterApprovedMemoryMib) {
        this.afterApprovedMemoryMib = afterApprovedMemoryMib;
    }

    public Long getAfterApprovedStorageGib() {
        return afterApprovedStorageGib;
    }

    protected void setAfterApprovedStorageGib(Long afterApprovedStorageGib) {
        this.afterApprovedStorageGib = afterApprovedStorageGib;
    }

    public Map<String, Long> getAfterApprovedGpus() {
        return ResourceLimitRequestVO.fromJson(afterApprovedGpus);
    }

    protected void setAfterApprovedGpus(String afterApprovedGpus) {
        this.afterApprovedGpus = afterApprovedGpus;
    }

    public Date getAfterApprovedExpiry() {
        return afterApprovedExpiry;
    }

    protected void setAfterApprovedExpiry(Date afterApprovedExpiry) {
        this.afterApprovedExpiry = afterApprovedExpiry;
    }

    public Date getCreated() {
        return created;
    }

    public Date getRemoved() {
        return removed;
    }

    @Override
    public String toString() {
        return String.format("ResourceLimitRequestChange [uuid=%s, requestId=%d, kind=%s, state=%s]", uuid, requestId, kind, state);
    }
}
