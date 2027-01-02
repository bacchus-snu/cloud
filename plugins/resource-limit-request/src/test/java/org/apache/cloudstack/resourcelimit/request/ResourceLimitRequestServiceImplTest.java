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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.persistence.Column;

import org.apache.cloudstack.acl.ControlledEntity;
import org.apache.cloudstack.acl.RoleType;
import org.apache.cloudstack.api.APICommand;
import org.apache.cloudstack.api.response.ListResponse;
import org.apache.cloudstack.framework.config.ConfigKey;
import org.apache.cloudstack.framework.config.ConfigKeyScheduledExecutionWrapper;
import org.apache.cloudstack.framework.messagebus.MessageSubscriber;
import org.apache.cloudstack.resourcelimit.ResourceLimitGrantService;
import org.apache.cloudstack.resourcelimit.request.api.command.AmendResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CancelResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CancelResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ListResourceLimitRequestChangesCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ListResourceLimitRequestsCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.RejectResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.RejectResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.RevokeResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitQuotaResponse;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestChangeResponse;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestResponse;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.alert.AlertManager;
import com.cloud.configuration.Resource;
import com.cloud.configuration.Resource.ResourceType;
import com.cloud.event.EventTypes;
import com.cloud.exception.InvalidParameterValueException;
import com.cloud.exception.PermissionDeniedException;
import com.cloud.service.ServiceOfferingVO;
import com.cloud.user.Account;
import com.cloud.user.AccountManager;
import com.cloud.user.ResourceLimitService;
import com.cloud.user.UserVO;
import com.cloud.utils.db.GlobalLock;
import com.cloud.utils.exception.CloudRuntimeException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class ResourceLimitRequestServiceImplTest extends ResourceLimitRequestTestBase {

    @Test
    public void userCanCreateAndCancelOwnRequest() {
        ResourceLimitRequestVO request = service.createRequest(ask(8L, 16384L, 100L, gpus("a100-40g", 1), ASK_EXPIRY));

        assertEquals(STUDENT, request.getAccountId());
        assertEquals(DOMAIN, request.getDomainId());
        assertEquals(ResourceLimitRequestVO.State.Pending, request.getState());
        assertEquals(8L, request.getCpu());
        assertEquals(16384L, request.getMemoryMib());
        assertEquals(100L, request.getStorageGib());
        assertEquals(gpus("a100-40g", 1), request.getGpus());
        assertEquals("the expiry date ends at 23:59:59 Asia/Seoul", at("2026-11-30T14:59:59Z"), request.getRequestedExpiry());
        assertTrue(events.get(0), events.get(0).startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CREATE + " " + STUDENT + " by 50"));
        assertTrue("a pending request writes no limit", writes.isEmpty());

        ResourceLimitRequestVO cancelled = service.cancelRequest(request.getId());

        assertEquals(ResourceLimitRequestVO.State.Cancelled, cancelled.getState());
        assertTrue(events.get(1), events.get(1).startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CANCEL));
        assertThrows("a cancelled request cannot be cancelled again", InvalidParameterValueException.class, () -> service.cancelRequest(request.getId()));

        ResourceLimitRequestVO granted = grant(8L, null, null, null, ASK_EXPIRY);
        assertEquals(8L, limit(ResourceType.cpu, "cpu"));
        service.cancelRequest(granted.getId());
        assertEquals("a user gives up a grant, and the limits follow", 2L, limit(ResourceType.cpu, "cpu"));
        assertThrows("a request asks for something", InvalidParameterValueException.class, () -> service.createRequest(ask(0L, null, null, gpus("a6000", 0),
                ASK_EXPIRY)));
        assertThrows("a GPU type is one of the one-GPU offerings", InvalidParameterValueException.class,
                () -> service.createRequest(ask(null, null, null, gpus("h100", 1), ASK_EXPIRY)));
        assertThrows(InvalidParameterValueException.class, () -> service.createRequest(ask(-1L, null, null, null, ASK_EXPIRY)));
    }

    @Test
    public void userCannotSeeOthersRequests() {
        ResourceLimitRequestVO mine = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(CLASSMATE);
        ResourceLimitRequestVO theirs = service.createRequest(ask(2L, null, null, null, ASK_EXPIRY));

        as(STUDENT);
        assertEquals(Collections.singletonList(mine.getUuid()), listedIds(listing(true, null, null)));
        assertTrue("another account's request is not found by its id", listedIds(listing(false, null, theirs.getId())).isEmpty());
        assertThrows(PermissionDeniedException.class, () -> service.cancelRequest(theirs.getId()));
        CreateResourceLimitRequestCmd forClassmate = ask(4L, null, null, null, ASK_EXPIRY);
        when(forClassmate.getAccountName()).thenReturn("classmate");
        when(forClassmate.getDomainId()).thenReturn(DOMAIN);
        assertThrows("a user cannot ask for another account", PermissionDeniedException.class, () -> service.createRequest(forClassmate));

        as(MEMBER);
        assertEquals("an approver sees every request", Arrays.asList(mine.getUuid(), theirs.getUuid()), listedIds(listing(true, null, null)));
        assertEquals("the pending queue", 2, service.listRequests(listing(true, ResourceLimitRequestVO.State.Pending, null)).getCount().intValue());
        ResourceLimitRequestResponse response = service.listRequests(listing(true, null, mine.getId())).getResponses().get(0);
        assertEquals("student", response.getAccountName());
        assertEquals("students", response.getDomainName());
        assertEquals(Long.valueOf(4L), response.getCpu());
        assertEquals("Pending", response.getState());
        assertNull(response.getApprovedCpu());
        CreateResourceLimitRequestCmd forTeacher = ask(4L, null, null, null, ASK_EXPIRY);
        when(forTeacher.getAccountName()).thenReturn("teacher");
        when(forTeacher.getDomainId()).thenReturn(DOMAIN);
        assertEquals("an admin acts for an account", TEACHER, service.createRequest(forTeacher).getAccountId());
    }

    @Test
    public void normalUserCannotApprove() {
        for (Class<?> command : Arrays.asList(ApproveResourceLimitRequestCmd.class, RejectResourceLimitRequestCmd.class, RevokeResourceLimitRequestCmd.class)) {
            assertEquals(command.getSimpleName(), Collections.singletonList(RoleType.Admin), Arrays.asList(command.getAnnotation(APICommand.class).authorized()));
        }
        for (Class<?> command : Arrays.asList(CreateResourceLimitRequestCmd.class, ListResourceLimitRequestsCmd.class, CancelResourceLimitRequestCmd.class)) {
            assertTrue(command.getSimpleName(), Arrays.asList(command.getAnnotation(APICommand.class).authorized()).contains(RoleType.User));
        }
        for (Class<?> command : Arrays.asList(ApproveResourceLimitRequestChangeCmd.class, RejectResourceLimitRequestChangeCmd.class,
                AmendResourceLimitRequestCmd.class)) {
            assertEquals(command.getSimpleName(), Collections.singletonList(RoleType.Admin), Arrays.asList(command.getAnnotation(APICommand.class).authorized()));
            assertTrue(service.getCommands().contains(command));
        }
        for (Class<?> command : Arrays.asList(CreateResourceLimitRequestChangeCmd.class, CancelResourceLimitRequestChangeCmd.class)) {
            assertTrue(command.getSimpleName(), Arrays.asList(command.getAnnotation(APICommand.class).authorized()).contains(RoleType.User));
            assertTrue(service.getCommands().contains(command));
        }
        assertEquals("approveResourceLimitRequest", ApproveResourceLimitRequestCmd.class.getAnnotation(APICommand.class).name());
        ResourceLimitRequestVO request = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));

        as(CLASSMATE);
        assertThrows("a user whose role were given the API still cannot decide for another account", PermissionDeniedException.class,
                () -> service.approveRequest(approval(request.getId())));
        as(STUDENT);
        assertThrows("no account decides its own request", PermissionDeniedException.class, () -> service.approveRequest(approval(request.getId())));
        assertThrows(PermissionDeniedException.class, () -> service.rejectRequest(request.getId(), "no"));
        assertEquals(ResourceLimitRequestVO.State.Pending, request.getState());
        assertTrue(writes.isEmpty());
    }

    @Test
    public void requestFromAdminTypeAccountRefused() {
        as(MEMBER);
        assertThrows(InvalidParameterValueException.class, () -> service.createRequest(ask(4L, null, null, null, ASK_EXPIRY)));
        as(ADMIN);
        assertThrows(InvalidParameterValueException.class, () -> service.createRequest(ask(4L, null, null, null, ASK_EXPIRY)));
        CreateResourceLimitRequestCmd forProject = ask(4L, null, null, null, ASK_EXPIRY);
        when(forProject.getAccountName()).thenReturn("PrjAcct-course");
        assertThrows("project accounts follow the project defaults", InvalidParameterValueException.class, () -> service.createRequest(forProject));
        assertTrue(requests.isEmpty());

        service.recompute(accounts.get(ADMIN));
        service.recompute(accounts.get(MEMBER));
        service.recompute(accounts.get(PROJECT));
        assertTrue("the limits of admin-type and project accounts are never written", writes.isEmpty());
    }

    @Test
    public void approveMayAdjustValuesAndExpiry() {
        ResourceLimitRequestVO request = service.createRequest(ask(16L, 32768L, 200L, gpus("a100-40g", 2), ASK_EXPIRY));
        as(MEMBER);
        ApproveResourceLimitRequestCmd adjusted = approval(request.getId());
        when(adjusted.getCpu()).thenReturn(8L);
        when(adjusted.getGpu()).thenReturn(gpus("a100-40g", 1, "a6000", 1));
        when(adjusted.getExpiry()).thenReturn("2026-11-15");
        when(adjusted.getComment()).thenReturn("one A100 is free now");

        ResourceLimitRequestVO approved = service.approveRequest(adjusted);

        assertEquals(ResourceLimitRequestVO.State.Approved, approved.getState());
        assertEquals("the request keeps what was asked", 16L, approved.getCpu());
        assertEquals(gpus("a100-40g", 2), approved.getGpus());
        assertEquals(at("2026-11-30T14:59:59Z"), approved.getRequestedExpiry());
        assertEquals("the grant records what was approved", Long.valueOf(8L), approved.getApprovedCpu());
        assertEquals("unadjusted values are the asked ones", Long.valueOf(32768L), approved.getApprovedMemoryMib());
        assertEquals(Long.valueOf(200L), approved.getApprovedStorageGib());
        assertEquals(gpus("a100-40g", 1, "a6000", 1), approved.getApprovedGpus());
        assertEquals(at("2026-11-15T14:59:59Z"), approved.getApprovedExpiry());
        assertEquals(Long.valueOf(MEMBER * 10), approved.getApproverId());
        assertEquals(now, approved.getDecidedAt());
        assertEquals("one A100 is free now", approved.getComment());
        assertEquals(1L, limit(ResourceType.gpu, "a100-40g"));
        assertEquals(1L, limit(ResourceType.gpu, "a6000"));
        assertEquals(8L, limit(ResourceType.cpu, "cpu"));
        ResourceLimitRequestResponse response = service.createResponse(approved);
        assertEquals(Long.valueOf(16L), response.getCpu());
        assertEquals(Long.valueOf(8L), response.getApprovedCpu());
        assertEquals("member", response.getApprover());
        assertEquals(gpus("a100-40g", 1, "a6000", 1), response.getApprovedGpu());
        assertThrows("a decided request is not decided again", InvalidParameterValueException.class, () -> service.approveRequest(approval(request.getId())));
        assertTrue(events.stream().anyMatch(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_APPROVE + " " + STUDENT + " by 90")));

        as(STUDENT);
        ResourceLimitRequestVO second = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        assertEquals(ResourceLimitRequestVO.State.Rejected, service.rejectRequest(second.getId(), "use the lab cluster").getState());
        assertEquals("use the lab cluster", second.getComment());
        assertThrows("only a grant is revoked", InvalidParameterValueException.class, () -> service.revokeRequest(second.getId(), null, "no"));
        as(STUDENT);
        ApproveResourceLimitRequestCmd tooLong = approval(service.createRequest(ask(4L, null, null, null, ASK_EXPIRY)).getId());
        when(tooLong.getExpiry()).thenReturn("2026-10-31");
        as(MEMBER);
        assertThrows("an expiry in the past is refused", InvalidParameterValueException.class, () -> service.approveRequest(tooLong));
    }

    @Test
    public void effectiveQuotaIsMaxOfActiveGrants() {
        grant(4L, null, null, gpus("a100-40g", 2), ASK_EXPIRY);
        grant(8L, null, null, gpus("a6000", 1), ASK_EXPIRY);

        assertEquals("the larger grant, not the sum", 8L, limit(ResourceType.cpu, "cpu"));
        assertEquals("GPU types are independent", 2L, limit(ResourceType.gpu, "a100-40g"));
        assertEquals(1L, limit(ResourceType.gpu, "a6000"));
        assertEquals(0L, limit(ResourceType.gpu, "a100-80g"));
        assertEquals(0L, limit(ResourceType.gpu, "cpu"));
    }

    @Test
    public void expiredGrantIgnored() {
        grant(16L, null, null, gpus("gtx1080", 2), "2026-11-02");
        assertEquals(16L, limit(ResourceType.cpu, "cpu"));

        now = at("2026-11-02T14:59:59Z");
        service.recompute(accounts.get(STUDENT));
        assertEquals("a grant lasts through 23:59:59 of its last day", 16L, limit(ResourceType.cpu, "cpu"));

        now = at("2026-11-02T15:00:00Z");
        service.recompute(accounts.get(STUDENT));
        assertEquals("an expired grant counts no more, even before the expiry check marks it", 2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(0L, limit(ResourceType.gpu, "gtx1080"));
    }

    @Test
    public void revokedGrantIgnored() {
        ResourceLimitRequestVO grant = grant(16L, null, null, gpus("a100-80g", 1), ASK_EXPIRY);
        as(MEMBER);

        ResourceLimitRequestVO revoked = service.revokeRequest(grant.getId(), null, "the course ended");

        assertEquals(ResourceLimitRequestVO.State.Revoked, revoked.getState());
        assertEquals("the course ended", revoked.getComment());
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(0L, limit(ResourceType.gpu, "a100-80g"));
        assertTrue(events.stream().anyMatch(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_REVOKE + " " + STUDENT)));
    }

    @Test
    public void defaultsActAsPermanentGrant() {
        service.recompute(accounts.get(STUDENT));

        assertEquals(2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(4096L, limit(ResourceType.memory, "cpu"));
        assertEquals(20 * GIB, limit(ResourceType.primary_storage, null));
        assertEquals(0L, limit(ResourceType.gpu, null));

        grant(1L, 8192L, 10L, null, ASK_EXPIRY);
        assertEquals("a grant below a default does not lower it", 2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(8192L, limit(ResourceType.memory, "cpu"));
        assertEquals(20 * GIB, limit(ResourceType.primary_storage, null));

        now = at("2026-12-01T00:00:00Z");
        service.recompute(accounts.get(STUDENT));
        assertEquals("with every grant expired the defaults remain", 4096L, limit(ResourceType.memory, "cpu"));

        settings.put("max.account.cpus", "-1");
        service.recompute(accounts.get(STUDENT));
        assertEquals("an unlimited default stays unlimited", Resource.RESOURCE_UNLIMITED, limit(ResourceType.cpu, "cpu"));
        assertEquals(Resource.RESOURCE_UNLIMITED, limit(ResourceType.cpu, null));
        assertEquals(Resource.RESOURCE_UNLIMITED, limit(ResourceType.user_vm, null));
    }

    @Test
    public void recomputeWritesEveryTagAndType() {
        service.recompute(accounts.get(STUDENT));

        assertEquals(28, writes.size());
        List<String> untagged = writes.subList(0, 8).stream().map(w -> w.substring(0, w.indexOf('='))).collect(Collectors.toList());
        assertEquals("untagged first", Arrays.asList("5:cpu", "5:memory", "5:gpu", "5:user_vm", "5:primary_storage", "5:volume", "5:secondary_storage",
                "5:snapshot"), untagged);
        for (int i = 8; i < 28; i++) {
            assertTrue(writes.get(i), writes.get(i).contains("/"));
        }
        for (String tag : TAGS) {
            for (ResourceType type : ResourceLimitService.HostTagsSupportingTypes) {
                assertTrue(type + "/" + tag, limits.containsKey(key(STUDENT, type, tag)));
            }
        }
    }

    @Test
    public void recomputeUntaggedIsSum() {
        grant(8L, 16384L, null, gpus("a100-40g", 2, "a6000", 1), ASK_EXPIRY);

        assertEquals("cpu_q + sum of g_t x unit_vcpu", 8L + 2 * 12 + 12, limit(ResourceType.cpu, null));
        assertEquals("mem_q + sum of g_t x unit_ram", 16384L + 2 * 98304 + 24576, limit(ResourceType.memory, null));
        assertEquals(3L, limit(ResourceType.gpu, null));
        assertEquals("cpu_q + sum of g_t", 8L + 3, limit(ResourceType.user_vm, null));
        assertEquals(24L, limit(ResourceType.cpu, "a100-40g"));
        assertEquals(2 * 98304L, limit(ResourceType.memory, "a100-40g"));
        assertEquals(2L, limit(ResourceType.user_vm, "a100-40g"));
        assertEquals(12L, limit(ResourceType.cpu, "a6000"));
        assertEquals(24576L, limit(ResourceType.memory, "a6000"));
    }

    @Test
    public void recomputeDerivesCountsAndCombinedStorage() {
        grant(6L, null, 150L, null, ASK_EXPIRY);

        assertEquals("user_vm tag cpu = cpu_q", 6L, limit(ResourceType.user_vm, "cpu"));
        assertEquals(6L, limit(ResourceType.cpu, "cpu"));
        assertEquals("primary_storage = the storage quota", 150 * GIB, limit(ResourceType.primary_storage, null));
        assertEquals("volume = storage_q", 150L, limit(ResourceType.volume, null));
        assertEquals("secondary_storage is not consulted while storage is one quota", Resource.RESOURCE_UNLIMITED, limit(ResourceType.secondary_storage, null));
        assertEquals("snapshot from max.account.snapshots, -1 as shipped", Resource.RESOURCE_UNLIMITED, limit(ResourceType.snapshot, null));
        assertEquals(0L, limit(ResourceType.gpu, "cpu"));
        assertEquals(0L, limit(ResourceType.user_vm, "a100-80g"));
    }

    @Test
    public void recomputeIsIdempotent() {
        grant(8L, null, null, gpus("a6000", 1), ASK_EXPIRY);
        writes.clear();

        service.recompute(accounts.get(STUDENT));
        service.recompute(accounts.get(STUDENT));

        assertTrue("a repeated run changes nothing: " + writes, writes.isEmpty());
        settings.put("max.account.memory", "8192");
        service.recompute(accounts.get(STUDENT));
        assertEquals("only what changed is written", Arrays.asList("5:memory=" + (8192 + 24576), "5:memory/cpu=8192"), writes);
    }

    @Test
    public void recomputeRunsInOneTransaction() {
        service.recompute(accounts.get(STUDENT));
        Map<String, Long> before = new HashMap<>(limits);
        writes.clear();
        transactions = 0;
        settings.put("max.account.cpus", "6");
        settings.put("max.account.memory", "8192");
        failAtWrite = 1;

        assertThrows(CloudRuntimeException.class, () -> service.recompute(accounts.get(STUDENT)));

        assertEquals("one transaction for the account", 1, transactions);
        assertEquals("a failure leaves no partial limits", before, limits);
        failAtWrite = null;
        service.recompute(accounts.get(STUDENT));
        assertEquals(6L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void memoryInMbStorageInBytes() {
        grant(null, 16384L, 100L, null, ASK_EXPIRY);

        assertTrue("memory is written in MiB: " + writes, writes.contains("5:memory/cpu=16384"));
        assertTrue("storage is given in GiB, which the limit stores in bytes: " + writes, writes.contains("5:primary_storage=100"));
        assertEquals(100 * GIB, limit(ResourceType.primary_storage, null));
        writes.clear();
        service.recompute(accounts.get(STUDENT));
        assertTrue("a limit stored in bytes equals the same GiB: " + writes, writes.isEmpty());
    }

    @Test
    public void recomputeReadsLiveDefaults() {
        service.recompute(accounts.get(STUDENT));
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(Resource.RESOURCE_UNLIMITED, limit(ResourceType.snapshot, null));

        settings.put("max.account.cpus", "4");
        settings.put("max.account.snapshots", "50");
        service.recompute(accounts.get(STUDENT));
        assertEquals(4L, limit(ResourceType.cpu, "cpu"));
        assertEquals(50L, limit(ResourceType.snapshot, null));

        settings.put("resource.limit.storage.combined", "false");
        service.recompute(accounts.get(STUDENT));
        assertEquals(400 * GIB, limit(ResourceType.secondary_storage, null));
        settings.put("max.account.secondary.storage", "500");
        service.recompute(accounts.get(STUDENT));
        assertEquals(500 * GIB, limit(ResourceType.secondary_storage, null));

        settings.put("max.account.cpus", "four");
        assertThrows("a default that is not a number grants nothing else", CloudRuntimeException.class, () -> service.recompute(accounts.get(STUDENT)));
    }

    @Test
    public void quotaGpuTypesAreTheTypesRequestsAreSizedInSorted() {
        ServiceOfferingVO twoTags = mock(ServiceOfferingVO.class);
        when(twoTags.getId()).thenReturn(42L);
        when(twoTags.getHostTag()).thenReturn("h100,cpu");
        when(twoTags.getVgpuProfileId()).thenReturn(142L);
        when(twoTags.getGpuCount()).thenReturn(1);
        oneGpuOfferings.add(twoTags);

        List<String> types = service.quotaGpuTypes();

        assertEquals(Arrays.asList("a100-40g", "a100-80g", "a6000", "gtx1080"), types);
        assertEquals("the same types a request is checked against", new ArrayList<>(service.gpuUnits().keySet()), types);
    }

    @Test
    public void aGpuOfferingCountedAgainstSeveralLimitTagsIsReported() {
        ServiceOfferingVO twoTags = mock(ServiceOfferingVO.class);
        when(twoTags.getUuid()).thenReturn("offering-uuid");
        when(twoTags.getName()).thenReturn("A100 x2 hand-made");
        when(twoTags.getHostTag()).thenReturn("a100-40g,cpu");
        offeringsOfSeveralGpus.add(twoTags);

        service.sweep();
        service.sweep();

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(alertManager, times(1)).sendAlert(eq(AlertManager.AlertType.ALERT_TYPE_RESOURCE_LIMIT_EXCEEDED), eq(0L), isNull(), subject.capture(), anyString());
        assertTrue(subject.getValue(), subject.getValue().contains("A100 x2 hand-made (a100-40g,cpu)"));
        assertTrue(settings.get(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES),
                settings.get(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES).contains("offering-uuid"));

        when(twoTags.getHostTag()).thenReturn("a100-40g,a100-40g-nvswitch");
        service.sweep();
        assertEquals("a tag that is not a limit tag counts nothing", "", settings.get(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES));
        verify(alertManager, times(1)).sendAlert(any(), anyLong(), any(), anyString(), anyString());
    }

    @Test
    public void gpuTypesAndUnitsComeFromTheOneGpuOfferings() {
        gpuOffering(40L, "a6000", 16, 32768);
        ServiceOfferingVO classTagged = mock(ServiceOfferingVO.class);
        when(classTagged.getId()).thenReturn(41L);
        when(classTagged.getHostTag()).thenReturn("a100-40g,a100-40g-nvswitch");
        when(classTagged.getVgpuProfileId()).thenReturn(141L);
        when(classTagged.getGpuCount()).thenReturn(1);
        oneGpuOfferings.add(classTagged);

        Map<String, ResourceLimitRequestServiceImpl.GpuUnit> units = service.gpuUnits();

        assertEquals(Arrays.asList("a100-40g", "a100-80g", "a6000", "gtx1080"), new ArrayList<>(units.keySet()));
        assertEquals("the newest offering of a type sizes it", 16L, units.get("a6000").vcpus);
        assertEquals(32768L, units.get("a6000").memoryMib);
        assertEquals(12L, units.get("a100-40g").vcpus);
    }

    @Test
    public void hourlyTaskExpiresGrantAndRecomputes() {
        ResourceLimitRequestVO grant = grant(16L, null, null, gpus("a100-40g", 1), "2026-11-02");
        events.clear();
        writes.clear();

        now = at("2026-11-03T00:00:00Z");
        service.sweep();

        assertEquals(ResourceLimitRequestVO.State.Expired, grant.getState());
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(0L, limit(ResourceType.gpu, "a100-40g"));
        assertEquals(1, events.stream().filter(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRE + " " + STUDENT + " by 1")).count());
        assertTrue("the other accounts' limits are written too", writes.stream().anyMatch(w -> w.startsWith(CLASSMATE + ":")));
        assertTrue("admin-type, project and system accounts are left alone",
                writes.stream().noneMatch(w -> w.startsWith(ADMIN + ":") || w.startsWith(MEMBER + ":") || w.startsWith(PROJECT + ":") || w.startsWith(SYSTEM + ":")));
        events.clear();
        service.sweep();
        assertTrue("an expiry happens once", events.isEmpty());
    }

    @Test
    public void runningVmUntouchedAtExpiry() throws Exception {
        ResourceLimitRequestVO grant = grant(16L, null, null, gpus("a100-40g", 1), "2026-11-02");

        now = at("2026-11-03T00:00:00Z");
        service.sweep();

        assertEquals(ResourceLimitRequestVO.State.Expired, grant.getState());
        for (Field field : ResourceLimitRequestServiceImpl.class.getDeclaredFields()) {
            String type = field.getType().getSimpleName();
            assertFalse("the expiry only lowers limits; it has no way to stop an Instance: " + field,
                    type.contains("VirtualMachine") || type.contains("UserVm") || type.contains("VmService"));
        }
        verify(resourceLimitService, never()).checkWithinQuota(any(), any(), any());
    }

    private List<String> warnings() {
        return events.stream().filter(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRING + " ")).collect(Collectors.toList());
    }

    @Test
    public void expiryWarningsAtSevenAndOneDays() {
        grant(8L, null, null, null, "2026-11-20");
        events.clear();

        now = at("2026-11-13T14:00:00Z");
        service.sweep();
        assertTrue("more than 7 days left: " + events, events.isEmpty());

        now = at("2026-11-13T15:00:00Z");
        service.sweep();
        now = at("2026-11-14T15:00:00Z");
        service.sweep();
        assertEquals(1, events.size());
        assertTrue(events.get(0), events.get(0).startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRING + " " + STUDENT + " by 1"));
        assertTrue(events.get(0), events.get(0).contains("within 7 day(s)"));

        now = at("2026-11-19T15:00:00Z");
        service.sweep();
        now = at("2026-11-20T10:00:00Z");
        service.sweep();
        assertEquals(2, events.size());
        assertTrue(events.get(1), events.get(1).contains("within 1 day(s)"));
        assertEquals(Integer.valueOf(1), requests.values().iterator().next().getExpiryWarningDays());
    }

    @Test
    public void warningDaysAreASetting() {
        settings.put("resource.request.expiry.warning.days", "14,3,1");
        grant(8L, null, null, null, "2026-11-30");
        events.clear();

        now = at("2026-11-16T15:00:00Z");
        service.sweep();
        now = at("2026-11-27T15:00:00Z");
        service.sweep();
        now = at("2026-11-29T15:00:00Z");
        service.sweep();

        assertEquals(3, warnings().size());
        assertTrue(warnings().get(0).contains("within 14 day(s)"));
        assertTrue(warnings().get(1).contains("within 3 day(s)"));
        assertTrue(warnings().get(2).contains("within 1 day(s)"));

        grant(4L, null, null, null, "2026-12-01");
        events.clear();
        now = at("2026-11-30T16:00:00Z");
        service.sweep();
        assertEquals("a grant found late gets only the narrowest warning it is in: " + events, 1, warnings().size());
        assertTrue(warnings().get(0).contains("within 1 day(s)"));

        settings.put("resource.request.expiry.warning.days", "");
        grant(4L, null, null, null, "2026-12-01");
        events.clear();
        now = at("2026-11-30T20:00:00Z");
        service.sweep();
        assertTrue("no warning days, no warnings", warnings().isEmpty());
        assertThrows(InvalidParameterValueException.class, () -> ResourceLimitGrantService.validateWarningDays("7,0"));
        assertThrows(InvalidParameterValueException.class, () -> ResourceLimitGrantService.validateWarningDays("seven"));
        ResourceLimitGrantService.validateWarningDays("14, 3,1");
    }

    @Test
    public void expiryNotRequiredAllowsGrantWithoutEndDate() {
        assertThrows("an expiry is required as shipped", InvalidParameterValueException.class, () -> service.createRequest(ask(8L, null, null, null, null)));

        settings.put("resource.request.expiry.required", "false");
        ResourceLimitRequestVO grant = grant(8L, null, null, null, null);

        assertNull(grant.getRequestedExpiry());
        assertNull(grant.getApprovedExpiry());
        now = at("2036-01-01T00:00:00Z");
        service.sweep();
        assertEquals("a grant without an end never expires", ResourceLimitRequestVO.State.Approved, grant.getState());
        assertEquals(8L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void defaultAndMaxExpiryDaysApply() {
        settings.put("resource.request.expiry.max.days", "30");

        assertThrows("the latest expiry is 30 days from today", InvalidParameterValueException.class,
                () -> service.createRequest(ask(8L, null, null, null, "2026-12-02")));
        ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, "2026-12-01"));

        as(MEMBER);
        ApproveResourceLimitRequestCmd longer = approval(request.getId());
        when(longer.getExpiry()).thenReturn("2026-12-15");
        InvalidParameterValueException capped = assertThrows(InvalidParameterValueException.class, () -> service.approveRequest(longer));
        assertTrue(capped.getMessage(), capped.getMessage().contains("2026-12-01"));
        settings.put("resource.request.expiry.max.days", "10");
        assertThrows("the cap applies to the requested expiry when the approver keeps it", InvalidParameterValueException.class,
                () -> service.approveRequest(approval(request.getId())));
        settings.put("resource.request.expiry.max.days", "0");
        assertEquals(at("2026-12-01T14:59:59Z"), service.approveRequest(approval(request.getId())).getApprovedExpiry());

        settings.put("resource.request.expiry.required", "false");
        settings.put("resource.request.expiry.max.days", "30");
        as(STUDENT);
        assertThrows("a bounded expiry needs an end date", InvalidParameterValueException.class, () -> service.createRequest(ask(8L, null, null, null, null)));
        assertEquals("the form's proposed expiry is a setting the UI reads", "resource.request.expiry.default.days",
                ResourceLimitGrantService.ExpiryDefaultDays.key());
        assertEquals(Integer.valueOf(0), ResourceLimitGrantService.ExpiryDefaultDays.value());
    }

    @Test
    public void expiryTimezoneIsASetting() {
        settings.put("resource.request.expiry.timezone", "UTC");

        ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, "2026-12-31"));

        assertEquals(at("2026-12-31T23:59:59Z"), request.getRequestedExpiry());
        service.cancelRequest(request.getId());
        settings.put("resource.request.expiry.timezone", "Asia/Seoul");
        assertEquals(at("2026-12-31T14:59:59Z"), service.createRequest(ask(8L, null, null, null, "2026-12-31")).getRequestedExpiry());
        assertThrows(InvalidParameterValueException.class, () -> ResourceLimitGrantService.validateTimezone("Mars/Olympus"));
        ResourceLimitGrantService.validateTimezone("UTC");
    }

    @Test
    public void checkIntervalIsASetting() {
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        Mockito.doNothing().when(service).runSweep();
        ConfigKeyScheduledExecutionWrapper runner = service.sweepRunner(executor);

        settings.put("resource.request.expiry.check.interval", "0");
        runner.run();
        verify(executor).schedule(runner, 60, TimeUnit.SECONDS);
        verify(service, never()).runSweep();

        settings.put("resource.request.expiry.check.interval", "120");
        runner.run();
        verify(service, times(1)).runSweep();
        verify(executor).schedule(eq(runner), Mockito.longThat(delay -> delay > TimeUnit.SECONDS.toNanos(119)), eq(TimeUnit.NANOSECONDS));
        assertEquals("resource.request.expiry.check.interval", ResourceLimitGrantService.ExpiryCheckInterval.key());
        assertEquals("3600", ResourceLimitGrantService.ExpiryCheckInterval.defaultValue());
    }

    @Test
    public void sweepRunsOnOneManagementServerAtATime() {
        GlobalLock held = mock(GlobalLock.class);
        when(held.lock(0)).thenReturn(false);
        try (MockedStatic<GlobalLock> locks = Mockito.mockStatic(GlobalLock.class)) {
            locks.when(() -> GlobalLock.getInternLock(anyString())).thenReturn(held);

            service.runSweep();

            verify(service, never()).sweep();
            verify(held).releaseRef();
        }
        GlobalLock free = mock(GlobalLock.class);
        when(free.lock(0)).thenReturn(true);
        try (MockedStatic<GlobalLock> locks = Mockito.mockStatic(GlobalLock.class)) {
            locks.when(() -> GlobalLock.getInternLock(anyString())).thenReturn(free);

            service.runSweep();

            verify(service).sweep();
            verify(free).unlock();
        }
    }

    @Test
    public void settingsAreDynamicGlobalKeysWithTheDecidedDefaults() {
        Map<String, String> defaults = new LinkedHashMap<>();
        for (ConfigKey<?> key : service.getConfigKeys()) {
            assertTrue(key.key(), key.isDynamic());
            assertEquals(key.key(), ConfigKey.Scope.Global, key.getScopes().get(0));
            defaults.put(key.key(), key.defaultValue());
        }
        assertEquals("true", defaults.get("resource.request.expiry.required"));
        assertEquals("0", defaults.get("resource.request.expiry.default.days"));
        assertEquals("0", defaults.get("resource.request.expiry.max.days"));
        assertEquals("Asia/Seoul", defaults.get("resource.request.expiry.timezone"));
        assertEquals("7,1", defaults.get("resource.request.expiry.warning.days"));
        assertEquals("3600", defaults.get("resource.request.expiry.check.interval"));
        assertEquals("", defaults.get("resource.request.smtp.host"));
        assertEquals("Secure", ResourceLimitGrantService.SmtpPassword.category());
        assertTrue(defaults.keySet().containsAll(Arrays.asList("resource.request.smtp.port", "resource.request.smtp.useAuth", "resource.request.smtp.username",
                "resource.request.smtp.password", "resource.request.smtp.useStartTLS", "resource.request.smtp.enabledSecurityProtocols",
                "resource.request.smtp.sender")));
    }

    @Test
    public void everyColumnOfARequestIsInTheSchemaUpgrade() throws Exception {
        assertEquals(22, assertColumnsInTheScript(ResourceLimitRequestVO.class, "META-INF/db/schema-42300to4230100.sql", "resource_limit_request").size());
    }

    @Test
    public void everyColumnOfAChangeIsInTheSchemaScript() throws Exception {
        List<String> columns = assertColumnsInTheScript(ResourceLimitRequestChangeVO.class, "META-INF/db/schema-4230100to4230101.sql",
                "resource_limit_request_change");

        assertEquals(40, columns.size());
        for (String column : columns(new ResourceLimitRequestVO()).keySet()) {
            assertTrue(column, NOT_IN_THE_JOURNAL.contains(column) || columns.contains("before_" + column));
        }
    }

    /** @return the columns of the entity, each of which the script's table has, no wider than the DAO writes it */
    private List<String> assertColumnsInTheScript(Class<?> entity, String resource, String name) throws Exception {
        String script;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in);
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        int start = script.indexOf("CREATE TABLE IF NOT EXISTS `cloud`.`" + name + "` (");
        assertTrue("the table is created only where it is missing", start >= 0);
        String table = script.substring(start, script.indexOf(") ENGINE=InnoDB", start));
        List<String> columns = new ArrayList<>();
        for (Field field : entity.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                columns.add(column.name());
                assertTrue(column.name(), table.contains("`" + column.name() + "` "));
                if (field.getType() == String.class) {
                    Matcher type = Pattern.compile("`" + Pattern.quote(column.name()) + "` (?:(?:var)?char\\((\\d+)\\)|text)").matcher(table);
                    assertTrue(column.name(), type.find());
                    int capacity = type.group(1) != null ? Integer.parseInt(type.group(1)) : 65535;
                    assertTrue(column.name() + ": the DAO cuts a string to its @Column length", column.length() >= capacity);
                }
            }
        }
        return columns;
    }

    @Test
    public void accountCreationWritesTheLimitsFromTheDefaults() {
        started();
        ArgumentCaptor<MessageSubscriber> added = ArgumentCaptor.forClass(MessageSubscriber.class);
        verify(messageBus).subscribe(eq(AccountManager.MESSAGE_ADD_ACCOUNT_EVENT), added.capture());
        Map<Long, Long> accountGroup = new HashMap<>();
        accountGroup.put(STUDENT, 1L);

        added.getValue().onPublishMessage("AccountManager", AccountManager.MESSAGE_ADD_ACCOUNT_EVENT, accountGroup);

        assertEquals("every limit of a new account is written from the defaults", 28, writes.size());
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));
        assertEquals(0L, limit(ResourceType.gpu, "a100-40g"));
        failAtWrite = writes.size();
        limits.clear();
        added.getValue().onPublishMessage("AccountManager", AccountManager.MESSAGE_ADD_ACCOUNT_EVENT, accountGroup);
        assertTrue("a failed write does not fail the account creation; the next expiry check writes them", limits.isEmpty());
        service.stop();
    }

    @Test
    public void removedAccountsOpenRequestsAreCancelled() {
        ResourceLimitRequestVO granted = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        started();
        ArgumentCaptor<MessageSubscriber> removed = ArgumentCaptor.forClass(MessageSubscriber.class);
        verify(messageBus).subscribe(eq(AccountManager.MESSAGE_REMOVE_ACCOUNT_EVENT), removed.capture());

        removed.getValue().onPublishMessage("AccountManager", AccountManager.MESSAGE_REMOVE_ACCOUNT_EVENT, STUDENT);

        assertEquals(ResourceLimitRequestVO.State.Cancelled, pending.getState());
        assertEquals(ResourceLimitRequestVO.State.Cancelled, granted.getState());
        service.stop();
    }

    @Test
    public void aSecondPendingRequestIsRefused() {
        ResourceLimitRequestVO first = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));

        InvalidParameterValueException second = assertThrows(InvalidParameterValueException.class,
                () -> service.createRequest(ask(8L, null, null, gpus("a6000", 1), ASK_EXPIRY)));

        assertTrue(second.getMessage(), second.getMessage().contains(first.getUuid()));
        assertEquals(1, requests.size());
        as(MEMBER);
        service.approveRequest(approval(first.getId()));
        as(STUDENT);
        assertEquals("a renewal is a new request beside the grant", ResourceLimitRequestVO.State.Pending,
                service.createRequest(ask(8L, null, null, null, ASK_EXPIRY)).getState());
        as(CLASSMATE);
        assertEquals("the rule is per account", ResourceLimitRequestVO.State.Pending, service.createRequest(ask(2L, null, null, null, ASK_EXPIRY)).getState());
    }

    @Test
    public void onlyTheOwnerGivesUpAGrant() {
        ResourceLimitRequestVO grant = grant(8L, null, null, null, ASK_EXPIRY);

        as(MEMBER);
        assertThrows("another account ends a grant through revoke", PermissionDeniedException.class, () -> service.cancelRequest(grant.getId()));
        as(TEACHER);
        assertThrows(PermissionDeniedException.class, () -> service.cancelRequest(grant.getId()));
        assertEquals(ResourceLimitRequestVO.State.Approved, grant.getState());
        assertEquals(8L, limit(ResourceType.cpu, "cpu"));

        as(STUDENT);
        assertEquals(ResourceLimitRequestVO.State.Cancelled, service.cancelRequest(grant.getId()).getState());
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));

        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        assertEquals("a pending request is withdrawn by whoever acts for the account", ResourceLimitRequestVO.State.Cancelled,
                service.cancelRequest(pending.getId()).getState());
    }

    @Test
    public void aDecisionForAnAccountWhoseLimitsNoLongerFollowGrants() {
        ResourceLimitRequestVO grant = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = service.createChange(askChange(grant.getId(), 12L, null, null, null, ASK_EXPIRY));
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        when(accounts.get(STUDENT).getType()).thenReturn(Account.Type.ADMIN);
        writes.clear();
        as(MEMBER);

        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.approveRequest(approval(pending.getId())));

        assertTrue(refused.getMessage(), refused.getMessage().contains("not set by grants"));
        assertThrows(InvalidParameterValueException.class, () -> service.approveChange(changeApproval(ask.getId(), revision(grant))));
        assertEquals(ResourceLimitRequestChangeVO.State.Rejected, service.rejectChange(ask.getId(), revision(grant), "the account is an admin now").getState());
        AmendResourceLimitRequestCmd change = amendment(grant);
        when(change.getCpu()).thenReturn(16L);
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(change));
        assertEquals(ResourceLimitRequestVO.State.Rejected, service.rejectRequest(pending.getId(), "the account is an admin now").getState());
        assertEquals(ResourceLimitRequestVO.State.Revoked, service.revokeRequest(grant.getId(), null, "the account is an admin now").getState());
        assertTrue("an account whose limits are unlimited is never written: " + writes, writes.isEmpty());
    }

    @Test
    public void aResourceAdminListsOnlyItsDomain() {
        service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(OUTSIDER);
        ResourceLimitRequestVO outsiders = service.createRequest(ask(2L, null, null, null, ASK_EXPIRY));

        as(RESOURCE_ADMIN);
        assertEquals(Collections.singletonList(outsiders.getUuid()), listedIds(listing(true, null, null)));
        as(MEMBER);
        assertEquals("a root admin still sees every request", 2, listedIds(listing(true, null, null)).size());
    }

    @Test
    public void oneSweepRunsShortlyAfterStart() {
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        ReflectionTestUtils.setField(service, "sweepExecutor", executor);
        ConfigKeyScheduledExecutionWrapper periodic = mock(ConfigKeyScheduledExecutionWrapper.class);
        doReturn(periodic).when(service).sweepRunner(executor);

        service.start();

        verify(periodic).start();
        verify(executor).schedule(any(Runnable.class), eq(60L), eq(TimeUnit.SECONDS));
        settings.put("resource.request.expiry.check.interval", "0");
        Mockito.clearInvocations(executor);
        service.start();
        verify(executor, never()).schedule(any(Runnable.class), anyLong(), any(TimeUnit.class));
    }

    @Test
    public void theReportedGpuTypesAreKeptInTheDatabase() {
        grant(4L, null, null, gpus("a100-40g", 1), ASK_EXPIRY);
        oneGpuOfferings.removeIf(o -> "a100-40g".equals(o.getHostTag()));
        // another management server, or this one before a restart, reported the same set
        settings.put(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES, "a100-40g");

        service.sweep();

        verify(alertManager, never()).sendAlert(any(), anyLong(), any(), anyString(), anyString());
        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> new ArrayList<>(Arrays.asList("cpu", "a6000", "a100-80g", "gtx1080", "h100")));
        service.sweep();
        verify(alertManager, times(1)).sendAlert(any(), anyLong(), any(), anyString(), anyString());
        assertEquals("the set is stored where every management server reads it", "a100-40g,h100",
                settings.get(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES));
    }

    @Test
    public void aGpuTypeWithoutItsOneGpuOfferingIsReported() {
        grant(4L, null, null, gpus("a100-40g", 1), ASK_EXPIRY);
        List<ServiceOfferingVO> a100 = oneGpuOfferings.stream().filter(o -> "a100-40g".equals(o.getHostTag())).collect(Collectors.toList());
        oneGpuOfferings.removeAll(a100);
        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> new ArrayList<>(Arrays.asList("cpu", "a6000", "a100-80g", "gtx1080", "h100")));

        service.sweep();
        service.sweep();

        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(alertManager, times(1)).sendAlert(eq(AlertManager.AlertType.ALERT_TYPE_RESOURCE_LIMIT_EXCEEDED), eq(0L), isNull(), subject.capture(), anyString());
        assertTrue(subject.getValue(), subject.getValue().contains("a100-40g") && subject.getValue().contains("h100"));
        assertFalse("a tag of an offering without a GPU is not a GPU type", subject.getValue().contains("cpu"));
        assertEquals("the grant of a type nothing sizes counts nothing", 0L, limit(ResourceType.gpu, null));
        assertEquals("a100-40g,h100", settings.get(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES));

        oneGpuOfferings.addAll(a100);
        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> new ArrayList<>(TAGS));
        service.sweep();
        verify(alertManager, times(1)).sendAlert(any(), anyLong(), any(), anyString(), anyString());
        assertEquals("a recovery clears the stored set", "", settings.get(ResourceLimitRequestServiceImpl.REPORTED_UNSIZED_GPU_TYPES));
        oneGpuOfferings.removeAll(a100);
        service.sweep();
        verify(alertManager, times(2)).sendAlert(eq(AlertManager.AlertType.ALERT_TYPE_RESOURCE_LIMIT_EXCEEDED), eq(0L), isNull(), subject.capture(), anyString());
        assertEquals("GPU types without a one-GPU offering: a100-40g", subject.getValue());
    }

    @Test
    public void smtpRelaySettingsAreAccessControlSettings() {
        Set<String> gated = Set.of(service.getAccessControlConfigKeyNames());

        assertEquals(Set.of("resource.request.smtp.host", "resource.request.smtp.port", "resource.request.smtp.useAuth", "resource.request.smtp.useStartTLS",
                "resource.request.smtp.enabledSecurityProtocols", "resource.request.smtp.username", "resource.request.smtp.password"), gated);
        Set<String> registered = Arrays.stream(service.getConfigKeys()).map(ConfigKey::key).collect(Collectors.toSet());
        assertTrue(registered.containsAll(gated));
        assertFalse(gated.contains("resource.request.smtp.sender"));
        assertFalse(gated.contains("resource.request.expiry.warning.days"));
    }

    @Test
    public void notificationFailuresKeepTheCommittedChange() throws Exception {
        try (FakeSmtpServer server = relay()) {
            when(userDao.listByAccount(anyLong())).thenThrow(new CloudRuntimeException("database connection lost"));

            ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
            assertEquals(ResourceLimitRequestVO.State.Pending, request.getState());
            as(MEMBER);
            assertEquals(ResourceLimitRequestVO.State.Approved, service.approveRequest(approval(request.getId())).getState());
            assertEquals(ResourceLimitRequestVO.State.Revoked, service.revokeRequest(request.getId(), null, "the term ended").getState());
            as(STUDENT);
            ResourceLimitRequestVO second = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
            as(MEMBER);
            doReturn((Executor)task -> {
                throw new RejectedExecutionException("shut down");
            }).when(service).mailExecutor();
            UserVO reachable = mock(UserVO.class);
            when(reachable.getState()).thenReturn(Account.State.ENABLED);
            when(reachable.getEmail()).thenReturn("student@example.org");
            doAnswer(i -> Collections.singletonList(reachable)).when(userDao).listByAccount(anyLong());
            assertEquals(ResourceLimitRequestVO.State.Rejected, service.rejectRequest(second.getId(), "no").getState());
            assertEquals(0, server.getMessages().size());

            started();
            ArgumentCaptor<MessageSubscriber> removed = ArgumentCaptor.forClass(MessageSubscriber.class);
            verify(messageBus).subscribe(eq(AccountManager.MESSAGE_REMOVE_ACCOUNT_EVENT), removed.capture());
            when(requestDao.listByAccountAndStates(eq(STUDENT), any(ResourceLimitRequestVO.State[].class))).thenThrow(new CloudRuntimeException("db"));
            removed.getValue().onPublishMessage("AccountManager", AccountManager.MESSAGE_REMOVE_ACCOUNT_EVENT, STUDENT);
        }
    }

    @Test
    public void whatAnAccountAsksIsMailedToNobody() throws Exception {
        try (FakeSmtpServer server = relay()) {
            ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, gpus("a100-40g", 1), ASK_EXPIRY));
            assertEquals("a request", 0, server.getConnections());
            settings.put("resource.request.smtp.host", "");
            as(MEMBER);
            service.approveRequest(approval(request.getId()));
            settings.put("resource.request.smtp.host", "127.0.0.1");

            asked(request, 16L, ASK_EXPIRY);
            asked(request, 20L, ASK_EXPIRY);

            assertEquals("a change, and another in its place", 0, server.getConnections());
            assertTrue("the events tell of them", events.stream().anyMatch(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CREATE + " "))
                    && events.stream().anyMatch(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_CREATE + " ")));
        }
    }

    /** Read as a mail program reads it: Korean arrives whole whatever the platform's charset is. */
    private static void assertMail(FakeSmtpServer.Message mail, String subject, String... parts) throws Exception {
        MimeMessage message = new MimeMessage(null, new ByteArrayInputStream(mail.data.getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals("[SNUCSE Cloud] " + subject, message.getSubject());
        assertEquals("SNUCSE Cloud", ((InternetAddress) message.getFrom()[0]).getPersonal());
        String body = (String) message.getContent();
        for (String part : parts) {
            assertTrue(body, body.contains(part));
        }
        assertTrue(body, body.contains("https://cloud.snucse.org") && body.contains("contact@bacchus.snucse.org"));
    }

    @Test
    public void decisionMailsRequester() throws Exception {
        try (FakeSmtpServer server = relay()) {
            ResourceLimitRequestVO approved = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
            as(MEMBER);
            ApproveResourceLimitRequestCmd adjusted = approval(approved.getId());
            when(adjusted.getCpu()).thenReturn(6L);
            when(adjusted.getComment()).thenReturn("6 is enough");

            service.approveRequest(adjusted);
            as(STUDENT);
            ResourceLimitRequestVO rejected = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
            as(MEMBER);
            service.rejectRequest(rejected.getId(), "already granted");
            service.revokeRequest(approved.getId(), null, "the term ended");

            List<FakeSmtpServer.Message> mails = server.getMessages();
            assertEquals(3, mails.size());
            for (FakeSmtpServer.Message mail : mails) {
                assertEquals(Collections.singletonList("student@example.org"), mail.recipients);
            }
            assertMail(mails.get(0), "쿼터 신청이 승인되었습니다", "승인된 쿼터: vCPU 6개, ", "운영진 의견: 6 is enough", "approved");
            assertMail(mails.get(1), "쿼터 신청이 거부되었습니다", "신청 내용: vCPU 4개, ", "운영진 의견: already granted", "rejected");
            assertMail(mails.get(2), "쿼터가 회수되었습니다", "회수된 쿼터: vCPU 6개, ", "운영진 의견: the term ended", "revoked");
        }
    }

    @Test
    public void expiryWarningMailsRequester() throws Exception {
        grant(8L, null, null, gpus("a6000", 1), "2026-11-20");
        try (FakeSmtpServer server = relay()) {
            now = at("2026-11-13T15:00:00Z");
            service.sweep();
            now = at("2026-11-13T16:00:00Z");
            service.sweep();

            assertEquals(1, server.getMessages().size());
            FakeSmtpServer.Message mail = server.getMessages().get(0);
            assertEquals(Collections.singletonList("student@example.org"), mail.recipients);
            assertMail(mail, "쿼터가 7일 안에 만료됩니다", "2026-11-20 23:59:59 KST", "만료되는 쿼터: vCPU 8개, ", "GPU a6000 1개, 2026-11-20까지");
        }
    }

    @Test
    public void noSmtpConfiguredSkipsMailLogsOnceButKeepsBadge() throws Exception {
        try (FakeSmtpServer server = new FakeSmtpServer()) {
            settings.put("resource.request.smtp.port", String.valueOf(server.getPort()));

            ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));

            verify(service, never()).smtpUnset(anyString());
            as(MEMBER);
            assertEquals("the pending request still counts for the badge", Collections.singletonList(request.getUuid()),
                    listedIds(listing(true, ResourceLimitRequestVO.State.Pending, null)));
            service.approveRequest(approval(request.getId()));
            verify(service, times(1)).smtpUnset(anyString());
            verify(service, never()).mailSender();
            assertEquals(0, server.getConnections());
        }
    }

    private ResourceLimitRequestChangeVO lastOf(ResourceLimitRequestVO request) {
        List<ResourceLimitRequestChangeVO> journal = journalOf(request.getId());
        return journal.get(journal.size() - 1);
    }

    /** Runs a transition of the request and checks the one entry it writes. */
    private void assertJournalled(ResourceLimitRequestVO request, Runnable transition, ResourceLimitRequestChangeVO.Kind kind, Long actorId, String comment) {
        Map<String, Object> before = columns(request);
        int entries = journalOf(request.getId()).size();

        transition.run();

        assertEquals(kind + " writes one entry", entries + 1, journalOf(request.getId()).size());
        ResourceLimitRequestChangeVO change = lastOf(request);
        assertEquals(kind, change.getKind());
        assertEquals(ResourceLimitRequestChangeVO.State.Recorded, change.getState());
        assertEquals(kind + " names who did it", actorId, change.getActorId());
        assertEquals(now, change.getCreated());
        assertEquals(comment, change.getComment());
        assertNull("only an Ask asks", change.getAskedCpu());
        assertNull("only an Ask is decided", change.getDecidedAt());
        assertSnapshots(change, before, columns(request));
    }

    @Test
    public void everyTransitionWritesAJournalRowWithTheWholeRowBefore() {
        ResourceLimitRequestVO revoked = service.createRequest(ask(16L, 32768L, 200L, gpus("a100-40g", 2), ASK_EXPIRY));
        assertTrue("the journal begins after the creation", journalOf(revoked.getId()).isEmpty());
        as(MEMBER);
        ApproveResourceLimitRequestCmd adjusted = approval(revoked.getId());
        when(adjusted.getCpu()).thenReturn(8L);
        when(adjusted.getComment()).thenReturn("8 is enough");
        assertJournalled(revoked, () -> service.approveRequest(adjusted), ResourceLimitRequestChangeVO.Kind.Approve, MEMBER * 10, "8 is enough");
        now = at("2026-11-02T03:00:00Z");
        as(ADMIN);
        assertJournalled(revoked, () -> service.revokeRequest(revoked.getId(), null, "the term ended"), ResourceLimitRequestChangeVO.Kind.Revoke, ADMIN * 10,
                "the term ended");
        assertEquals("who had approved is kept", Long.valueOf(MEMBER * 10), lastOf(revoked).getBeforeApproverId());
        assertEquals("8 is enough", lastOf(revoked).getBeforeComment());

        as(STUDENT);
        ResourceLimitRequestVO rejected = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        assertJournalled(rejected, () -> service.rejectRequest(rejected.getId(), "use the lab cluster"), ResourceLimitRequestChangeVO.Kind.Reject, MEMBER * 10,
                "use the lab cluster");

        ResourceLimitRequestVO givenBack = grant(8L, null, null, null, ASK_EXPIRY);
        assertJournalled(givenBack, () -> service.cancelRequest(givenBack.getId()), ResourceLimitRequestChangeVO.Kind.GiveBack, STUDENT * 10, null);

        ResourceLimitRequestVO withdrawn = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        assertJournalled(withdrawn, () -> service.cancelRequest(withdrawn.getId()), ResourceLimitRequestChangeVO.Kind.Cancel, STUDENT * 10, null);

        ResourceLimitRequestVO expired = grant(8L, null, null, gpus("a6000", 1), "2026-11-10");
        now = at("2026-11-11T00:00:00Z");
        assertJournalled(expired, () -> service.sweep(), ResourceLimitRequestChangeVO.Kind.Expire, null, null);

        ResourceLimitRequestVO granted = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        removedAccounts.add(STUDENT);
        int entries = changes.size();
        Map<String, Object> pendingBefore = columns(pending);
        assertJournalled(granted, () -> service.onAccountRemoved(STUDENT), ResourceLimitRequestChangeVO.Kind.Remove, null, null);
        assertEquals(ResourceLimitRequestChangeVO.Kind.Remove, lastOf(pending).getKind());
        assertSnapshots(lastOf(pending), pendingBefore, columns(pending));
        assertEquals("a closed request is left alone when its account is removed", entries + 2, changes.size());
    }

    @Test
    public void theRowCanBeRebuiltFromItsJournal() {
        ResourceLimitRequestVO request = service.createRequest(ask(16L, 32768L, 200L, gpus("a100-40g", 2), "2026-11-10"));
        as(MEMBER);
        ApproveResourceLimitRequestCmd approval = approval(request.getId());
        when(approval.getCpu()).thenReturn(8L);
        when(approval.getComment()).thenReturn("8 is enough");
        service.approveRequest(approval);
        assertRebuilt(request);
        service.rejectChange(asked(request, 20L, ASK_EXPIRY).getId(), revision(request), "no");
        assertRebuilt(request);
        ResourceLimitRequestChangeVO approved = asked(request, 12L, ASK_EXPIRY);
        assertRebuilt(request);
        now = at("2026-11-11T00:00:00Z");
        as(ADMIN);
        service.approveChange(changeApproval(approved.getId(), revision(request) + 1));
        assertEquals("the request had expired first", ResourceLimitRequestChangeVO.Kind.Expire, lastOf(request).getKind());
        assertRebuilt(request);
        AmendResourceLimitRequestCmd direct = amendment(request);
        when(direct.getGpu()).thenReturn(gpus("a6000", 2));
        service.amendRequest(direct);
        assertRebuilt(request);
        asked(request, 30L, ASK_EXPIRY);
        service.revokeRequest(request.getId(), null, "the term ended");
        assertRebuilt(request);
        asked(request, 4L, ASK_EXPIRY);
        service.approveChange(changeApproval(changeDao.findPendingAsk(request.getId()).getId(), revision(request)));
        as(STUDENT);
        service.cancelRequest(request.getId());
        assertRebuilt(request);
        ResourceLimitRequestVO rejected = service.createRequest(ask(16L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.rejectRequest(rejected.getId(), "no");
        assertRebuilt(rejected);
    }

    private List<ResourceLimitRequestChangeVO> listedJournal(ResourceLimitRequestVO request) {
        Map<String, ResourceLimitRequestChangeVO> byUuid = journalOf(request.getId()).stream()
                .collect(Collectors.toMap(ResourceLimitRequestChangeVO::getUuid, change -> change));
        return service.listChanges(journalCommand(request)).getResponses().stream().map(change -> byUuid.get(change.getId())).collect(Collectors.toList());
    }

    private static ListResourceLimitRequestChangesCmd journalCommand(ResourceLimitRequestVO request) {
        ListResourceLimitRequestChangesCmd cmd = mock(ListResourceLimitRequestChangesCmd.class);
        when(cmd.getId()).thenReturn(request.getId());
        when(cmd.getStartIndex()).thenReturn(null);
        when(cmd.getPageSizeVal()).thenReturn(null);
        return cmd;
    }

    /** Plays the journal as it is listed, from the row before its first entry, by what each entry says alone. */
    private void assertRebuilt(ResourceLimitRequestVO request) {
        Map<String, Object> row = null;
        for (ResourceLimitRequestChangeVO change : listedJournal(request)) {
            Map<String, Object> entry = columns(change);
            boolean ask = change.getKind() == ResourceLimitRequestChangeVO.Kind.Ask;
            if (ask && change.getState() == ResourceLimitRequestChangeVO.State.Pending) {
                continue;
            }
            if (row == null) {
                row = new HashMap<>();
                for (Map.Entry<String, Object> column : entry.entrySet()) {
                    if (column.getKey().startsWith("before_")) {
                        row.put(column.getKey().substring("before_".length()), column.getValue());
                    }
                }
            }
            for (String column : GRANT_COLUMNS) {
                row.put(column, entry.get("after_" + column));
            }
            if (ask && change.getState() == ResourceLimitRequestChangeVO.State.Approved) {
                for (String column : Arrays.asList("cpu", "memory_mib", "storage_gib", "gpus")) {
                    row.put(column, entry.get("asked_" + column));
                }
                row.put("reason", entry.get("reason"));
                row.put("requested_expiry", entry.get("asked_expiry"));
                row.put("approver_id", entry.get("decider_id"));
                row.put("decided_at", entry.get("decided_at"));
                row.put("comment", entry.get("comment"));
            } else if (Arrays.asList(ResourceLimitRequestChangeVO.Kind.Approve, ResourceLimitRequestChangeVO.Kind.Reject, ResourceLimitRequestChangeVO.Kind.Revoke,
                    ResourceLimitRequestChangeVO.Kind.Direct).contains(change.getKind())) {
                row.put("approver_id", entry.get("actor_id"));
                row.put("decided_at", entry.get("created"));
                row.put("comment", entry.get("comment"));
            }
        }
        Map<String, Object> expected = new HashMap<>(columns(request));
        expected.keySet().removeAll(NOT_IN_THE_JOURNAL);
        assertEquals(expected, row);
    }

    @Test
    public void aRequestPastItsExpiryIsExpiredBeforeAnythingElse() {
        ResourceLimitRequestVO revoked = grant(8L, null, null, null, "2026-11-02");
        ResourceLimitRequestVO givenBack = grant(16L, null, null, null, "2026-11-02");
        now = at("2026-11-03T00:00:00Z");
        events.clear();

        Map<String, Object> before = columns(givenBack);
        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.cancelRequest(givenBack.getId()));
        assertTrue(refused.getMessage(), refused.getMessage().contains("Expired"));
        assertEquals(ResourceLimitRequestVO.State.Expired, givenBack.getState());
        assertEquals(ResourceLimitRequestChangeVO.Kind.Expire, lastOf(givenBack).getKind());
        assertNull("the system expires", lastOf(givenBack).getActorId());
        assertSnapshots(lastOf(givenBack), before, columns(givenBack));
        assertEquals("the limits follow the expiry", 2L, limit(ResourceType.cpu, "cpu"));

        as(MEMBER);
        refused = assertThrows(InvalidParameterValueException.class, () -> service.revokeRequest(revoked.getId(), null, "late"));
        assertTrue(refused.getMessage(), refused.getMessage().contains("Expired"));
        assertEquals(ResourceLimitRequestVO.State.Expired, revoked.getState());
        assertEquals("the approval's comment is not overwritten", null, revoked.getComment());
        assertEquals(Arrays.asList(ResourceLimitRequestChangeVO.Kind.Approve, ResourceLimitRequestChangeVO.Kind.Expire),
                journalOf(revoked.getId()).stream().map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList()));
        assertEquals(2, events.size());
        assertTrue(events.stream().allMatch(e -> e.startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRE + " " + STUDENT + " by 1")));
        events.clear();
        service.sweep();
        assertTrue("an expiry happens once: " + events, events.isEmpty());
    }

    @Test
    public void aFailedTransitionLeavesNoJournalRow() {
        ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        failAtWrite = writes.size() + 1;

        assertThrows(CloudRuntimeException.class, () -> service.approveRequest(approval(request.getId())));

        assertEquals(ResourceLimitRequestVO.State.Pending, request.getState());
        assertTrue(changes.isEmpty());
        assertTrue(limits.isEmpty());
    }

    private ResourceLimitRequestChangeVO asked(ResourceLimitRequestVO request, Long cpu, String expiry) {
        as(STUDENT);
        ResourceLimitRequestChangeVO ask = service.createChange(askChange(request.getId(), cpu, null, null, null, expiry));
        as(MEMBER);
        return ask;
    }

    @Test
    public void askingAgainReplacesTheWaitingAsk() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        Map<String, Object> row = columns(request);
        ResourceLimitRequestChangeVO first = asked(request, 16L, ASK_EXPIRY);
        now = at("2026-11-02T03:00:00Z");

        ResourceLimitRequestChangeVO second = asked(request, 12L, ASK_EXPIRY);

        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, first.getState());
        assertEquals(Long.valueOf(STUDENT * 10), first.getDeciderId());
        assertEquals(now, first.getDecidedAt());
        assertEquals("the replaced ask ends when the new one is made", second.getCreated(), first.getDecidedAt());
        assertSnapshots(first, row, row);
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, second.getState());
        assertEquals(second, changeDao.findPendingAsk(request.getId()));
        assertEquals("an ask touches nothing but the journal", row, columns(request));
        InvalidParameterValueException refused = assertThrows("the replaced ask cannot be approved", InvalidParameterValueException.class,
                () -> service.approveChange(changeApproval(first.getId(), revision(request))));
        assertTrue(refused.getMessage(), refused.getMessage().contains("Cancelled"));
        as(STUDENT);
        assertEquals("a waiting ask does not stop a new request", ResourceLimitRequestVO.State.Pending,
                service.createRequest(ask(4L, null, null, null, ASK_EXPIRY)).getState());
        ResourceLimitRequestVO another = requests.values().stream().filter(r -> r.getState() == ResourceLimitRequestVO.State.Pending).findFirst().orElseThrow();
        as(MEMBER);
        service.rejectRequest(another.getId(), null);
        asked(another, 4L, ASK_EXPIRY);
        assertEquals("nor an ask on another request", 2, changeDao.listPendingAsksByAccount(STUDENT).size());
    }

    @Test
    public void anAskIsValidatedAsANewRequest() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        long id = request.getId();
        int before = changes.size();

        assertThrows("all zeros", InvalidParameterValueException.class, () -> service.createChange(askChange(id, 0L, null, null, gpus("a6000", 0), ASK_EXPIRY)));
        assertThrows("an unknown GPU type", InvalidParameterValueException.class,
                () -> service.createChange(askChange(id, 9L, null, null, gpus("h100", 1), ASK_EXPIRY)));
        assertThrows("a past expiry", InvalidParameterValueException.class, () -> service.createChange(askChange(id, 9L, null, null, null, "2026-10-31")));
        assertThrows("no expiry", InvalidParameterValueException.class, () -> service.createChange(askChange(id, 9L, null, null, null, null)));
        assertThrows("a negative value", InvalidParameterValueException.class, () -> service.createChange(askChange(id, -1L, null, null, null, ASK_EXPIRY)));
        settings.put("resource.request.expiry.max.days", "10");
        assertThrows("an expiry past the window", InvalidParameterValueException.class, () -> service.createChange(askChange(id, 9L, null, null, null, ASK_EXPIRY)));
        assertEquals(before, changes.size());
    }

    @Test
    public void anAskEqualToWhatIsInForceIsRefused() {
        ResourceLimitRequestVO request = grant(8L, null, null, gpus("a6000", 1), ASK_EXPIRY);
        int before = changes.size();

        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class,
                () -> service.createChange(askChange(request.getId(), 8L, 0L, null, gpus("a6000", 1, "a100-40g", 0), ASK_EXPIRY)));

        assertTrue(refused.getMessage(), refused.getMessage().contains("in force"));
        assertEquals(before, changes.size());
        as(MEMBER);
        service.revokeRequest(request.getId(), null, "no");
        as(STUDENT);
        assertEquals("nothing is in force after a revocation, so the same may be asked", ResourceLimitRequestChangeVO.State.Pending,
                service.createChange(askChange(request.getId(), 8L, null, null, gpus("a6000", 1), ASK_EXPIRY)).getState());
    }

    @Test
    public void aGpuTypeInForceWithoutAnOfferingIsAcceptedUnchanged() {
        ResourceLimitRequestVO request = grant(8L, null, null, gpus("a100-40g", 2), ASK_EXPIRY);
        oneGpuOfferings.removeIf(o -> "a100-40g".equals(o.getHostTag()));

        assertThrows("more of it is not", InvalidParameterValueException.class,
                () -> service.createChange(askChange(request.getId(), 16L, null, null, gpus("a100-40g", 3), ASK_EXPIRY)));
        ResourceLimitRequestChangeVO ask = service.createChange(askChange(request.getId(), 16L, null, null, gpus("a100-40g", 2, "a6000", 1), ASK_EXPIRY));
        as(MEMBER);
        service.approveChange(changeApproval(ask.getId(), revision(request)));

        assertEquals(gpus("a100-40g", 2, "a6000", 1), request.getApprovedGpus());
        assertEquals(1L, limit(ResourceType.gpu, null));
    }

    @Test
    public void approvingAnAskRewritesTheRowAndKeepsTheOldOneInTheJournal() {
        ResourceLimitRequestVO request = grant(8L, 16384L, 100L, gpus("a100-40g", 1), "2026-11-07");
        service.sweep();
        assertEquals("warned of the old expiry", Integer.valueOf(7), request.getExpiryWarningDays());
        Map<String, Object> before = columns(request);
        as(STUDENT);
        ResourceLimitRequestChangeVO ask = service.createChange(askChange(request.getId(), 16L, 32768L, 200L, gpus("a100-40g", 2), ASK_EXPIRY));
        assertEquals("while it waits nothing changes", before, columns(request));
        now = at("2026-11-02T03:00:00Z");
        as(ADMIN);
        ApproveResourceLimitRequestChangeCmd adjusted = changeApproval(ask.getId(), revision(request));
        when(adjusted.getCpu()).thenReturn(12L);
        when(adjusted.getComment()).thenReturn("12 is enough");
        events.clear();

        ResourceLimitRequestChangeVO approved = service.approveChange(adjusted);

        assertEquals(ResourceLimitRequestChangeVO.State.Approved, approved.getState());
        assertEquals(Long.valueOf(ADMIN * 10), approved.getDeciderId());
        assertEquals(now, approved.getDecidedAt());
        assertEquals("12 is enough", approved.getComment());
        assertSnapshots(approved, before, columns(request));
        assertEquals(ResourceLimitRequestVO.State.Approved, request.getState());
        assertEquals("what was asked and what is granted belong together", 16L, request.getCpu());
        assertEquals(32768L, request.getMemoryMib());
        assertEquals(200L, request.getStorageGib());
        assertEquals(gpus("a100-40g", 2), request.getGpus());
        assertEquals("a larger model", request.getReason());
        assertEquals(at("2026-11-30T14:59:59Z"), request.getRequestedExpiry());
        assertEquals(Long.valueOf(12L), request.getApprovedCpu());
        assertEquals(Long.valueOf(32768L), request.getApprovedMemoryMib());
        assertEquals(gpus("a100-40g", 2), request.getApprovedGpus());
        assertEquals(at("2026-11-30T14:59:59Z"), request.getApprovedExpiry());
        assertEquals(Long.valueOf(ADMIN * 10), request.getApproverId());
        assertEquals(now, request.getDecidedAt());
        assertEquals("12 is enough", request.getComment());
        assertNull("the expiry moved, so its warnings are due again", request.getExpiryWarningDays());
        assertEquals(12L, limit(ResourceType.cpu, "cpu"));
        assertEquals(2L, limit(ResourceType.gpu, "a100-40g"));
        assertEquals(1, events.size());
        assertTrue(events.get(0), events.get(0).startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_APPROVE + " " + STUDENT + " by 20"));
        ResourceLimitRequestChangeResponse response = service.createChangeResponse(approved);
        assertEquals(request.getUuid(), response.getRequestId());
        assertEquals("Ask", response.getKind());
        assertEquals("Approved", response.getState());
        assertEquals("student", response.getActor());
        assertEquals("admin", response.getDecider());
        assertEquals(Long.valueOf(16L), response.getCpu());
        assertEquals("member", response.getBeforeApprover());
        assertEquals(Long.valueOf(8L), response.getBeforeApprovedCpu());
        assertEquals(Long.valueOf(12L), response.getAfterApprovedCpu());
    }

    @Test
    public void theWarningsAreKeptWhenTheExpiryDoesNotMove() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-07");
        service.sweep();
        ResourceLimitRequestChangeVO ask = asked(request, 16L, "2026-11-07");

        service.approveChange(changeApproval(ask.getId(), revision(request)));

        assertEquals(Integer.valueOf(7), request.getExpiryWarningDays());
    }

    @Test
    public void aWarningIsNotGivenForAnExpiryThatMovedMeanwhile() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-07");
        ResourceLimitRequestVO listed = new ResourceLimitRequestVO(STUDENT, DOMAIN, 8, 0, 0, null, null, request.getRequestedExpiry());
        ReflectionTestUtils.setField(listed, "id", request.getId());
        listed.approve(8, 0, 0, null, request.getApprovedExpiry());
        service.approveChange(changeApproval(asked(request, 8L, ASK_EXPIRY).getId(), revision(request)));
        doReturn(Collections.singletonList(listed)).when(requestDao).listApprovedWithExpiry();
        events.clear();

        service.sendExpiryWarnings(now);

        assertTrue("the grant read before the change is not warned of: " + events, events.isEmpty());
        assertNull(request.getExpiryWarningDays());
    }

    @Test
    public void aLoweringAskLowersTheLimitsInTheSameTransaction() {
        ResourceLimitRequestVO request = grant(16L, null, null, gpus("a100-40g", 2), ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 4L, ASK_EXPIRY);
        assertEquals("the grant stays in force while the ask waits", 16L, limit(ResourceType.cpu, "cpu"));
        transactions = 0;
        writes.clear();

        service.approveChange(changeApproval(ask.getId(), revision(request)));

        assertEquals(1, transactions);
        assertEquals(4L, limit(ResourceType.cpu, "cpu"));
        assertEquals(0L, limit(ResourceType.gpu, "a100-40g"));
        assertEquals("each limit moves once, with no interval at the defaults", 1, writes.stream().filter(w -> w.startsWith("5:cpu/cpu=")).count());

        ResourceLimitRequestChangeVO failing = asked(request, 2L, ASK_EXPIRY);
        Map<String, Object> row = columns(request);
        failAtWrite = writes.size() + 1;
        assertThrows(CloudRuntimeException.class, () -> service.approveChange(changeApproval(failing.getId(), revision(request))));
        assertEquals("without its limits the decision is not made", row, columns(request));
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, failing.getState());
        assertEquals(4L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void anAskApprovedWithAllZerosIsRefused() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 4L, ASK_EXPIRY);
        ApproveResourceLimitRequestChangeCmd zeros = changeApproval(ask.getId(), revision(request));
        when(zeros.getCpu()).thenReturn(0L);

        assertThrows(InvalidParameterValueException.class, () -> service.approveChange(zeros));

        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
        assertEquals(16L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void anAskWhoseExpiryHasPassedNeedsAnother() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 20L, "2026-11-05");
        now = at("2026-11-06T03:00:00Z");

        assertThrows(InvalidParameterValueException.class, () -> service.approveChange(changeApproval(ask.getId(), revision(request))));
        ApproveResourceLimitRequestChangeCmd later = changeApproval(ask.getId(), revision(request));
        when(later.getExpiry()).thenReturn("2026-11-20");
        service.approveChange(later);

        assertEquals(at("2026-11-20T14:59:59Z"), request.getApprovedExpiry());
        assertEquals("what was asked is kept as asked", at("2026-11-05T14:59:59Z"), request.getRequestedExpiry());
    }

    @Test
    public void aDecisionOnAnotherRevisionIsRefused() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 20L, ASK_EXPIRY);
        long seen = revision(request);
        assertEquals("the approval and the ask", 2L, seen);

        // two administrators decide one ask
        as(ADMIN);
        service.rejectChange(ask.getId(), seen, "no");
        as(MEMBER);
        assertThrows(InvalidParameterValueException.class, () -> service.approveChange(changeApproval(ask.getId(), seen)));
        assertEquals(ResourceLimitRequestChangeVO.State.Rejected, ask.getState());
        assertEquals(16L, limit(ResourceType.cpu, "cpu"));

        // a revocation crosses an approval
        ResourceLimitRequestChangeVO second = asked(request, 20L, ASK_EXPIRY);
        long shown = revision(request);
        as(ADMIN);
        service.revokeRequest(request.getId(), shown, "the term ended");
        as(MEMBER);
        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class,
                () -> service.approveChange(changeApproval(second.getId(), shown)));
        assertTrue(refused.getMessage(), refused.getMessage().contains("look again"));
        assertThrows(InvalidParameterValueException.class, () -> service.rejectChange(second.getId(), shown, "no"));
        assertThrows("a decision names the revision it is made on", InvalidParameterValueException.class,
                () -> service.approveChange(changeApproval(second.getId(), null)));
        assertEquals(ResourceLimitRequestVO.State.Revoked, request.getState());
        assertEquals("the revocation cancelled the ask", ResourceLimitRequestChangeVO.State.Cancelled, second.getState());
        assertThrows(InvalidParameterValueException.class, () -> service.approveChange(changeApproval(second.getId(), revision(request))));
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));

        ResourceLimitRequestChangeVO third = asked(request, 20L, ASK_EXPIRY);
        service.approveChange(changeApproval(third.getId(), revision(request)));
        assertThrows("a revocation may name the revision too", InvalidParameterValueException.class,
                () -> service.revokeRequest(request.getId(), shown, "late"));
        assertEquals(ResourceLimitRequestVO.State.Approved, request.getState());
        service.revokeRequest(request.getId(), null, "the term ended");
        assertEquals(ResourceLimitRequestVO.State.Revoked, request.getState());
    }

    @Test
    public void theEndOfAnAskMovesTheRevision() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
        assertEquals("the approval", 1L, revision(request));
        ResourceLimitRequestChangeVO ask = asked(request, 20L, ASK_EXPIRY);
        long shown = revision(request);
        AmendResourceLimitRequestCmd stale = amendment(request);
        when(stale.getCpu()).thenReturn(4L);
        as(ADMIN);
        service.approveChange(changeApproval(ask.getId(), shown));
        as(MEMBER);

        assertThrows("the grant shown is no longer the one in force", InvalidParameterValueException.class,
                () -> service.revokeRequest(request.getId(), shown, "the term ended"));
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(stale));

        assertEquals(3L, revision(request));
        assertEquals(Long.valueOf(20L), request.getApprovedCpu());
        asked(request, 24L, ASK_EXPIRY);
        assertEquals(4L, revision(request));
        asked(request, 28L, ASK_EXPIRY);
        assertEquals("one ask replaced and one made", 6L, revision(request));
    }

    @Test
    public void givingBackCancelsTheWaitingAsk() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 20L, ASK_EXPIRY);
        Map<String, Object> before = columns(request);
        as(STUDENT);

        service.cancelRequest(request.getId());

        assertEquals(ResourceLimitRequestVO.State.Cancelled, request.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
        assertSnapshots(ask, before, before);
        assertEquals(ResourceLimitRequestChangeVO.Kind.GiveBack, lastOf(request).getKind());
        assertSnapshots(lastOf(request), before, columns(request));
        assertEquals(2L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void revocationCancelsTheWaitingAskAndExpiryLeavesIt() {
        ResourceLimitRequestVO revoked = grant(16L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ofRevoked = asked(revoked, 20L, ASK_EXPIRY);
        Map<String, Object> before = columns(revoked);
        transactions = 0;
        service.revokeRequest(revoked.getId(), null, "the term ended");
        assertEquals(1, transactions);
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofRevoked.getState());
        assertEquals("whoever revoked ended it", Long.valueOf(MEMBER * 10), ofRevoked.getDeciderId());
        assertSnapshots(ofRevoked, before, before);
        assertSnapshots(lastOf(revoked), before, columns(revoked));
        assertEquals("one thing happened, at one time", lastOf(revoked).getCreated(), ofRevoked.getDecidedAt());
        assertEquals("Revoke", service.createResponse(revoked).getLastChange().getKind());
        assertNull(service.createResponse(revoked).getPendingChange());
        ResourceLimitRequestChangeVO again = asked(revoked, 20L, ASK_EXPIRY);
        service.approveChange(changeApproval(again.getId(), revision(revoked)));
        assertEquals("a revoked request is approved again by an ask made after the revocation", ResourceLimitRequestVO.State.Approved, revoked.getState());
        assertEquals(20L, limit(ResourceType.cpu, "cpu"));

        ResourceLimitRequestVO expired = grant(24L, null, null, null, "2026-11-10");
        ResourceLimitRequestChangeVO ofExpired = asked(expired, 28L, ASK_EXPIRY);
        now = at("2026-11-11T00:00:00Z");
        service.sweep();
        assertEquals(ResourceLimitRequestVO.State.Expired, expired.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ofExpired.getState());
        service.rejectChange(ofExpired.getId(), revision(expired), "no");
        assertEquals("an expired request never becomes rejected", ResourceLimitRequestVO.State.Expired, expired.getState());
    }

    @Test
    public void accountRemovalCancelsEveryWaitingAsk() {
        ResourceLimitRequestVO granted = grant(16L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO revoked = grant(8L, null, null, null, ASK_EXPIRY);
        as(MEMBER);
        service.revokeRequest(revoked.getId(), null, "no");
        ResourceLimitRequestChangeVO ofGranted = asked(granted, 20L, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ofRevoked = asked(revoked, 20L, ASK_EXPIRY);
        as(CLASSMATE);
        ResourceLimitRequestVO classmates = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.rejectRequest(classmates.getId(), "no");
        as(CLASSMATE);
        ResourceLimitRequestChangeVO ofClassmate = service.createChange(askChange(classmates.getId(), 2L, null, null, null, ASK_EXPIRY));
        Map<String, Object> revokedRow = columns(revoked);

        removedAccounts.add(STUDENT);
        service.onAccountRemoved(STUDENT);

        assertEquals(ResourceLimitRequestVO.State.Cancelled, granted.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofGranted.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofRevoked.getState());
        assertNull("the system ends it", ofRevoked.getDeciderId());
        assertEquals("a closed request stays as it is", revokedRow, columns(revoked));
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ofClassmate.getState());
    }

    @Test
    public void onlyTheOwningAccountAsksAndWithdraws() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
        for (long caller : new long[] {MEMBER, TEACHER, CLASSMATE}) {
            as(caller);
            assertThrows(PermissionDeniedException.class, () -> service.createChange(askChange(request.getId(), 20L, null, null, null, ASK_EXPIRY)));
        }
        ResourceLimitRequestChangeVO ask = asked(request, 20L, ASK_EXPIRY);
        for (long caller : new long[] {MEMBER, TEACHER, CLASSMATE}) {
            as(caller);
            assertThrows(PermissionDeniedException.class, () -> service.cancelChange(ask.getId()));
        }
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
        as(STUDENT);
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, service.cancelChange(ask.getId()).getState());
        assertThrows("an ask is withdrawn once", InvalidParameterValueException.class, () -> service.cancelChange(ask.getId()));
        assertThrows("only an ask is withdrawn", InvalidParameterValueException.class, () -> service.cancelChange(journalOf(request.getId()).get(0).getId()));
        assertThrows(InvalidParameterValueException.class, () -> service.cancelChange(12345L));
        assertEquals(16L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void anAdministratorDecidesNothingOfTheirOwnAccount() {
        as(TEACHER);
        ResourceLimitRequestVO request = service.createRequest(ask(16L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.approveRequest(approval(request.getId()));
        as(TEACHER);
        ResourceLimitRequestChangeVO ask = service.createChange(askChange(request.getId(), 20L, null, null, null, ASK_EXPIRY));

        assertThrows(PermissionDeniedException.class, () -> service.approveChange(changeApproval(ask.getId(), revision(request))));
        assertThrows(PermissionDeniedException.class, () -> service.rejectChange(ask.getId(), revision(request), "no"));
        assertThrows(PermissionDeniedException.class, () -> service.revokeRequest(request.getId(), null, "no"));
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
    }

    @Test
    public void theDecisionOfAnAskMailsTheAccount() throws Exception {
        try (FakeSmtpServer server = relay()) {
            ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);

            ResourceLimitRequestChangeVO rejected = asked(request, 16L, ASK_EXPIRY);
            service.rejectChange(rejected.getId(), revision(request), "already enough");
            ResourceLimitRequestChangeVO approved = asked(request, 12L, ASK_EXPIRY);
            service.approveChange(changeApproval(approved.getId(), revision(request)));

            List<FakeSmtpServer.Message> mails = server.getMessages();
            assertEquals("the approval, and the decision of each ask", 3, mails.size());
            for (FakeSmtpServer.Message mail : mails) {
                assertEquals(Collections.singletonList("student@example.org"), mail.recipients);
            }
            assertMail(mails.get(1), "쿼터 변경 신청이 거부되었습니다", "vCPU 16개, ", "already enough");
            assertMail(mails.get(2), "쿼터 변경 신청이 승인되었습니다", "vCPU 8개, ", "vCPU 12개, ");
        }
    }

    @Test
    public void valuesLeftOutStayAsInForceOrAsAsked() {
        ResourceLimitRequestVO granted = service.createRequest(ask(16L, 32768L, 200L, gpus("a100-40g", 2), ASK_EXPIRY));
        as(MEMBER);
        ApproveResourceLimitRequestCmd adjusted = approval(granted.getId());
        when(adjusted.getCpu()).thenReturn(8L);
        service.approveRequest(adjusted);
        Map<String, Object> before = columns(granted);
        now = at("2026-11-02T03:00:00Z");
        as(ADMIN);
        AmendResourceLimitRequestCmd storage = amendment(granted);
        when(storage.getStorage()).thenReturn(300L);
        events.clear();

        assertEquals(granted, service.amendRequest(storage));

        assertEquals("as granted, not as asked", Long.valueOf(8L), granted.getApprovedCpu());
        assertEquals(Long.valueOf(32768L), granted.getApprovedMemoryMib());
        assertEquals(Long.valueOf(300L), granted.getApprovedStorageGib());
        assertEquals(gpus("a100-40g", 2), granted.getApprovedGpus());
        assertEquals(at("2026-11-30T14:59:59Z"), granted.getApprovedExpiry());
        assertEquals("what was asked stays", 200L, granted.getStorageGib());
        assertEquals("agreed by mail", granted.getComment());
        assertEquals(Long.valueOf(ADMIN * 10), granted.getApproverId());
        assertEquals(now, granted.getDecidedAt());
        assertEquals(300 * GIB, limit(ResourceType.primary_storage, null));
        ResourceLimitRequestChangeVO change = lastOf(granted);
        assertEquals(ResourceLimitRequestChangeVO.Kind.Direct, change.getKind());
        assertEquals(ResourceLimitRequestChangeVO.State.Approved, change.getState());
        assertEquals("agreed by mail", change.getComment());
        assertSnapshots(change, before, columns(granted));
        assertEquals(1, events.size());
        assertTrue(events.get(0), events.get(0).startsWith(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_AMEND + " " + STUDENT + " by 20"));

        as(STUDENT);
        ResourceLimitRequestVO rejected = service.createRequest(ask(20L, 8192L, null, gpus("a6000", 1), "2026-11-20"));
        as(MEMBER);
        service.rejectRequest(rejected.getId(), "no");
        service.amendRequest(amendment(rejected));
        assertEquals("a request that never had a grant is approved as asked", Long.valueOf(20L), rejected.getApprovedCpu());
        assertEquals(gpus("a6000", 1), rejected.getApprovedGpus());
        assertEquals(at("2026-11-20T14:59:59Z"), rejected.getApprovedExpiry());

        service.revokeRequest(granted.getId(), null, "the term ended");
        service.amendRequest(amendment(granted));
        assertEquals("a revoked request is approved as it was granted last", Long.valueOf(300L), granted.getApprovedStorageGib());
        assertEquals(Long.valueOf(8L), granted.getApprovedCpu());
    }

    @Test
    public void anUnchangedExpiryIsKeptUnlessPast() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-20");
        as(MEMBER);
        settings.put("resource.request.expiry.max.days", "5");
        AmendResourceLimitRequestCmd more = amendment(request);
        when(more.getCpu()).thenReturn(12L);
        service.amendRequest(more);
        assertEquals("the window does not apply to an expiry that is not changed", at("2026-11-20T14:59:59Z"), request.getApprovedExpiry());
        AmendResourceLimitRequestCmd named = amendment(request);
        when(named.getCpu()).thenReturn(14L);
        when(named.getExpiry()).thenReturn("2026-11-20");
        service.amendRequest(named);
        assertEquals("nor when it is named", Long.valueOf(14L), request.getApprovedCpu());

        now = at("2026-11-21T00:00:00Z");
        service.sweep();
        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(amendment(request)));
        assertTrue(refused.getMessage(), refused.getMessage().contains("past"));
        AmendResourceLimitRequestCmd past = amendment(request);
        when(past.getExpiry()).thenReturn("2026-11-20");
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(past));
        assertEquals(ResourceLimitRequestVO.State.Expired, request.getState());
        AmendResourceLimitRequestCmd later = amendment(request);
        when(later.getExpiry()).thenReturn("2026-11-25");
        service.amendRequest(later);
        assertEquals(ResourceLimitRequestVO.State.Approved, request.getState());
        assertEquals(at("2026-11-25T14:59:59Z"), request.getApprovedExpiry());
    }

    @Test
    public void aGrantWithoutAnEndKeepsNone() {
        settings.put("resource.request.expiry.required", "false");
        ResourceLimitRequestVO request = grant(8L, null, null, null, null);
        settings.put("resource.request.expiry.required", "true");
        as(MEMBER);
        AmendResourceLimitRequestCmd more = amendment(request);
        when(more.getCpu()).thenReturn(12L);

        service.amendRequest(more);

        assertEquals(Long.valueOf(12L), request.getApprovedCpu());
        assertNull(request.getApprovedExpiry());
    }

    @Test
    public void aChangedExpiryIsValidatedFromToday() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-07");
        service.sweep();
        assertEquals(Integer.valueOf(7), request.getExpiryWarningDays());
        as(MEMBER);
        settings.put("resource.request.expiry.max.days", "10");
        for (String day : Arrays.asList("2026-10-31", "2026-11-12", "soon", "")) {
            AmendResourceLimitRequestCmd wrong = amendment(request);
            when(wrong.getExpiry()).thenReturn(day);
            assertThrows(day, InvalidParameterValueException.class, () -> service.amendRequest(wrong));
        }
        AmendResourceLimitRequestCmd more = amendment(request);
        when(more.getCpu()).thenReturn(12L);
        service.amendRequest(more);
        assertEquals("the expiry did not move, nor do its warnings", Integer.valueOf(7), request.getExpiryWarningDays());

        AmendResourceLimitRequestCmd moved = amendment(request);
        when(moved.getExpiry()).thenReturn("2026-11-11");
        service.amendRequest(moved);

        assertEquals(at("2026-11-11T14:59:59Z"), request.getApprovedExpiry());
        assertNull(request.getExpiryWarningDays());
    }

    @Test
    public void aCommentIsRequired() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        as(MEMBER);
        for (String comment : Arrays.asList(null, " ")) {
            AmendResourceLimitRequestCmd cmd = amendment(request);
            when(cmd.getCpu()).thenReturn(12L);
            when(cmd.getComment()).thenReturn(comment);
            assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(cmd));
        }
        assertEquals(Long.valueOf(8L), request.getApprovedCpu());
    }

    @Test
    public void nothingDiffersOrAllZerosIsRefused() {
        ResourceLimitRequestVO request = grant(8L, null, null, gpus("a6000", 1), ASK_EXPIRY);
        as(MEMBER);
        AmendResourceLimitRequestCmd same = amendment(request);
        when(same.getCpu()).thenReturn(8L);
        when(same.getExpiry()).thenReturn(ASK_EXPIRY);
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(same));
        AmendResourceLimitRequestCmd zeros = amendment(request);
        when(zeros.getCpu()).thenReturn(0L);
        when(zeros.getGpu()).thenReturn(gpus("a6000", 0));
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(zeros));
        assertEquals(1, journalOf(request.getId()).size());
        service.revokeRequest(request.getId(), null, "no");
        long revoked = revision(request);
        when(zeros.getRevision()).thenReturn(revoked);
        assertThrows("nor from a closed request", InvalidParameterValueException.class, () -> service.amendRequest(zeros));
        assertEquals(ResourceLimitRequestVO.State.Revoked, request.getState());
    }

    @Test
    public void notWhileAnAskWaits() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        AmendResourceLimitRequestCmd cmd = amendment(request);
        when(cmd.getCpu()).thenReturn(12L);
        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(cmd));
        assertTrue(refused.getMessage(), refused.getMessage().contains(ask.getUuid()));

        service.rejectChange(ask.getId(), revision(request), "no");
        assertThrows("the rejection moved the request", InvalidParameterValueException.class, () -> service.amendRequest(cmd));
        AmendResourceLimitRequestCmd again = amendment(request);
        when(again.getCpu()).thenReturn(12L);
        service.amendRequest(again);
        assertEquals(12L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void aDirectChangeOnAnotherRevisionIsRefused() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        as(MEMBER);
        AmendResourceLimitRequestCmd first = amendment(request);
        when(first.getCpu()).thenReturn(12L);
        AmendResourceLimitRequestCmd second = amendment(request);
        when(second.getCpu()).thenReturn(4L);
        service.amendRequest(first);

        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(second));

        assertEquals(Long.valueOf(12L), request.getApprovedCpu());
    }

    @Test
    public void aDirectChangeLowersTheLimitsAndIsNoRevocation() throws Exception {
        try (FakeSmtpServer server = relay()) {
            ResourceLimitRequestVO request = grant(16L, null, null, gpus("a100-40g", 2), ASK_EXPIRY);
            as(MEMBER);
            AmendResourceLimitRequestCmd lower = amendment(request);
            when(lower.getCpu()).thenReturn(4L);
            transactions = 0;
            writes.clear();

            service.amendRequest(lower);

            assertEquals(1, transactions);
            assertEquals(4L, limit(ResourceType.cpu, "cpu"));
            assertEquals("the GPUs left out stay", 2L, limit(ResourceType.gpu, "a100-40g"));
            assertEquals("no interval at the defaults", 1, writes.stream().filter(w -> w.startsWith("5:cpu/cpu=")).count());
            assertEquals(2, server.getMessages().size());
            assertMail(server.getMessages().get(1), "쿼터가 변경되었습니다", "vCPU 16개, ", "vCPU 4개, ", "agreed by mail");
        }
    }

    @Test
    public void fromCancelledExpiredRevokedAndRejectedStraightToApproved() {
        for (ResourceLimitRequestVO.State closed : Arrays.asList(ResourceLimitRequestVO.State.Cancelled, ResourceLimitRequestVO.State.Expired,
                ResourceLimitRequestVO.State.Revoked, ResourceLimitRequestVO.State.Rejected)) {
            clear();
            now = at("2026-11-01T03:00:00Z");
            ResourceLimitRequestVO request;
            if (closed == ResourceLimitRequestVO.State.Rejected) {
                as(STUDENT);
                request = service.createRequest(ask(8L, null, null, null, "2026-11-10"));
                as(MEMBER);
                service.rejectRequest(request.getId(), "no");
            } else {
                request = grant(8L, null, null, null, "2026-11-10");
                if (closed == ResourceLimitRequestVO.State.Cancelled) {
                    service.cancelRequest(request.getId());
                } else if (closed == ResourceLimitRequestVO.State.Revoked) {
                    as(MEMBER);
                    service.revokeRequest(request.getId(), null, "no");
                } else {
                    now = at("2026-11-11T00:00:00Z");
                    service.sweep();
                }
            }
            assertEquals(closed, request.getState());
            as(MEMBER);
            AmendResourceLimitRequestCmd cmd = amendment(request);
            when(cmd.getCpu()).thenReturn(6L);
            when(cmd.getExpiry()).thenReturn(ASK_EXPIRY);

            service.amendRequest(cmd);

            assertEquals(closed.toString(), ResourceLimitRequestVO.State.Approved, request.getState());
            assertEquals(closed, lastOf(request).getBeforeState());
            assertEquals(closed.toString(), 6L, limit(ResourceType.cpu, "cpu"));
        }
    }

    private ResourceLimitRequestResponse listed(ResourceLimitRequestVO request) {
        return service.listRequests(listing(false, null, request.getId())).getResponses().get(0);
    }

    private ListResourceLimitRequestsCmd waiting(ResourceLimitRequestVO.State state, Long start, Long size) {
        ListResourceLimitRequestsCmd cmd = listing(true, state, null);
        when(cmd.isWaiting()).thenReturn(true);
        when(cmd.getStartIndex()).thenReturn(start);
        when(cmd.getPageSizeVal()).thenReturn(size);
        return cmd;
    }

    @Test
    public void waitingListsPendingRequestsAndRequestsWithAnAskOldestAskFirst() {
        ResourceLimitRequestVO oldest = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO quiet = grant(4L, null, null, null, ASK_EXPIRY);
        now = at("2026-11-02T03:00:00Z");
        ResourceLimitRequestVO pending = service.createRequest(ask(6L, null, null, null, ASK_EXPIRY));
        now = at("2026-11-03T03:00:00Z");
        as(CLASSMATE);
        ResourceLimitRequestVO rejected = service.createRequest(ask(2L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.rejectRequest(rejected.getId(), "no");
        as(CLASSMATE);
        service.createChange(askChange(rejected.getId(), 3L, null, null, null, ASK_EXPIRY));
        now = at("2026-11-04T03:00:00Z");
        asked(oldest, 16L, ASK_EXPIRY);

        as(MEMBER);
        assertEquals("by when the request or its ask was made", Arrays.asList(pending.getUuid(), rejected.getUuid(), oldest.getUuid()),
                listedIds(waiting(null, null, null)));
        assertFalse(listedIds(waiting(null, null, null)).contains(quiet.getUuid()));
        assertEquals("with a state, both hold", Collections.singletonList(oldest.getUuid()), listedIds(waiting(ResourceLimitRequestVO.State.Approved, null, null)));
        assertTrue(listedIds(waiting(ResourceLimitRequestVO.State.Revoked, null, null)).isEmpty());
        ListResponse<ResourceLimitRequestResponse> page = service.listRequests(waiting(null, 2L, 2L));
        assertEquals("the count is of all that wait", 3, page.getCount().intValue());
        assertEquals(1, page.getResponses().size());
        assertEquals(oldest.getUuid(), page.getResponses().get(0).getId());
        assertTrue("a page past the end is empty", listedIds(waiting(null, 4L, 2L)).isEmpty());
        as(STUDENT);
        assertEquals("an account sees its own", Arrays.asList(pending.getUuid(), oldest.getUuid()), listedIds(waiting(null, null, null)));
    }

    @Test
    public void anEntryCarriesRevisionPendingChangeAndLastChange() {
        ResourceLimitRequestVO fresh = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
        assertEquals(Long.valueOf(0L), listed(fresh).getRevision());
        assertNull(listed(fresh).getPendingChange());
        assertNull(listed(fresh).getLastChange());
        as(MEMBER);
        service.approveRequest(approval(fresh.getId()));
        now = at("2026-11-02T03:00:00Z");
        ResourceLimitRequestChangeVO failed = asked(fresh, 16L, ASK_EXPIRY);
        now = at("2026-11-03T03:00:00Z");
        service.rejectChange(failed.getId(), revision(fresh), "already enough");
        now = at("2026-11-04T03:00:00Z");
        ResourceLimitRequestChangeVO ask = asked(fresh, 12L, ASK_EXPIRY);

        ResourceLimitRequestResponse entry = listed(fresh);

        assertEquals("the approval, an ask made and ended, and an ask made", Long.valueOf(4L), entry.getRevision());
        assertEquals("the number a decision sends", Long.valueOf(revision(fresh)), entry.getRevision());
        assertEquals(ask.getUuid(), entry.getPendingChange().getId());
        assertEquals("Pending", entry.getPendingChange().getState());
        assertEquals(Long.valueOf(12L), entry.getPendingChange().getCpu());
        assertEquals("a larger model", entry.getPendingChange().getReason());
        assertEquals(failed.getUuid(), entry.getLastChange().getId());
        assertEquals("Ask", entry.getLastChange().getKind());
        assertEquals("Rejected", entry.getLastChange().getState());
        assertEquals("already enough", entry.getLastChange().getComment());
        assertEquals("student", entry.getLastChange().getActor());
        assertEquals("member", entry.getLastChange().getDecider());
        assertEquals(at("2026-11-03T03:00:00Z"), entry.getLastChange().getDecided());

        as(STUDENT);
        service.cancelRequest(fresh.getId());
        assertEquals("the ask ended with the grant; the giving back is what happened last", "GiveBack", listed(fresh).getLastChange().getKind());
        assertNull(listed(fresh).getPendingChange());
    }

    @Test
    public void theLastChangeIsTheOneThatEndedLast() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-10");
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        now = at("2026-11-11T03:00:00Z");
        as(STUDENT);
        service.cancelChange(ask.getId());

        assertEquals("the expiry came first, then the withdrawal", "Ask", listed(request).getLastChange().getKind());
    }

    @Test
    public void aListReadsWhatItShowsOfTheJournalsOnce() {
        for (int i = 0; i < 3; i++) {
            asked(grant(8L + i, null, null, null, ASK_EXPIRY), 20L, ASK_EXPIRY);
        }
        Mockito.clearInvocations(changeDao, userDao);

        assertEquals(3, service.listRequests(listing(true, null, null)).getResponses().size());

        verify(changeDao, times(1)).revisionsOf(any());
        verify(changeDao, times(1)).listPendingAsks(any());
        verify(changeDao, times(1)).listLastFinished(any());
        verify(changeDao, never()).revisionOf(anyLong());
        verify(changeDao, never()).findPendingAsk(anyLong());
        verify(userDao, times(1)).findByIdIncludingRemoved(MEMBER * 10);
    }

    @Test
    public void theQuotaViewsAreComputedOncePerAccountAndOnlyForLinesThatWait() {
        ResourceLimitRequestVO first = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO second = grant(4L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO quiet = grant(6L, null, null, null, ASK_EXPIRY);
        asked(first, 16L, ASK_EXPIRY);
        asked(second, 16L, ASK_EXPIRY);
        Mockito.clearInvocations(requestDao, resourceLimitService, service);
        for (ResourceLimitRequestResponse entry : service.listRequests(waiting(null, null, null)).getResponses()) {
            assertNull("not asked for", entry.getEffective());
            assertNull(entry.getBaseline());
        }
        verify(resourceLimitService, never()).findCorrectResourceLimitForAccount(any(Account.class), any(), any());
        verify(requestDao, never()).listByAccountAndStates(anyLong(), any());
        ListResourceLimitRequestsCmd withViews = listing(true, null, null);
        when(withViews.isQuotaViews()).thenReturn(true);

        List<ResourceLimitRequestResponse> entries = service.listRequests(withViews).getResponses();

        Map<String, ResourceLimitRequestResponse> byId = entries.stream().collect(Collectors.toMap(ResourceLimitRequestResponse::getId, e -> e));
        assertEquals(Long.valueOf(8L), byId.get(first.getUuid()).getEffective().getCpu());
        assertEquals("the next larger grant", Long.valueOf(6L), byId.get(first.getUuid()).getBaseline().getCpu());
        assertEquals(Long.valueOf(8L), byId.get(second.getUuid()).getBaseline().getCpu());
        assertNull("nothing waits", byId.get(quiet.getUuid()).getEffective());
        assertNull(byId.get(quiet.getUuid()).getBaseline());
        verify(requestDao, times(1)).listByAccountAndStates(STUDENT, ResourceLimitRequestVO.State.Approved);
        verify(resourceLimitService, times(1)).findCorrectResourceLimitForAccount(any(Account.class), eq(ResourceType.primary_storage), isNull());
        verify(service, times(1)).defaults();
        assertEquals("one request by its ID has them", Long.valueOf(8L), listed(quiet).getBaseline().getCpu());
        as(STUDENT);
        assertEquals("for its account too", Long.valueOf(8L), listed(quiet).getEffective().getCpu());
    }

    @Test
    public void effectiveIsTheStoredLimit() {
        ResourceLimitRequestVO request = grant(8L, 16384L, 100L, gpus("a100-40g", 2), ASK_EXPIRY);
        // an administrator set other limits by hand since; the next expiry check writes them back
        limits.put(key(STUDENT, ResourceType.cpu, "cpu"), 5L);
        limits.put(key(STUDENT, ResourceType.memory, "cpu"), -1L);
        limits.put(key(STUDENT, ResourceType.gpu, "a100-40g"), 1L);

        assertEquals("what is enforced, not what the grants give", Long.valueOf(5L), listed(request).getEffective().getCpu());
        assertEquals("unlimited", Long.valueOf(-1L), listed(request).getEffective().getMemory());
        assertEquals("GiB, stored in bytes", Long.valueOf(100L), listed(request).getEffective().getStorage());
        assertEquals(gpus("a100-40g", 1, "a100-80g", 0, "a6000", 0, "gtx1080", 0), listed(request).getEffective().getGpu());
        assertEquals("the baseline does not come from the stored limits", Long.valueOf(2L), listed(request).getBaseline().getCpu());

        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> Arrays.asList("cpu", "other", "a6000", "a100-40g", "a100-80g"));
        limits.put(key(STUDENT, ResourceType.cpu, "other"), 9L);
        limits.put(key(STUDENT, ResourceType.memory, "other"), -1L);
        assertNull("two tags without a GPU that differ have no one value", listed(request).getEffective().getCpu());
        assertEquals(Long.valueOf(-1L), listed(request).getEffective().getMemory());
        assertFalse("a GPU type without a limit of its own has no value", listed(request).getEffective().getGpu().containsKey("gtx1080"));
    }

    @Test
    public void baselineLeavesOutThisRequestsOwnGrant() {
        ResourceLimitRequestVO request = grant(8L, 16384L, 100L, gpus("a100-40g", 2, "a6000", 1), ASK_EXPIRY);
        ResourceLimitRequestVO larger = grant(16L, null, null, gpus("a6000", 3), "2026-11-10");

        ResourceLimitQuotaResponse baseline = listed(request).getBaseline();
        assertEquals("another larger grant", Long.valueOf(16L), baseline.getCpu());
        assertEquals("the defaults", Long.valueOf(4096L), baseline.getMemory());
        assertEquals(Long.valueOf(20L), baseline.getStorage());
        assertEquals(gpus("a100-40g", 0, "a100-80g", 0, "a6000", 3, "gtx1080", 0), baseline.getGpu());

        ResourceLimitRequestVO pending = service.createRequest(ask(30L, null, null, null, ASK_EXPIRY));
        assertEquals("a request that grants nothing leaves nothing out", gpus("a100-40g", 2, "a100-80g", 0, "a6000", 3, "gtx1080", 0),
                listed(pending).getBaseline().getGpu());

        oneGpuOfferings.removeIf(o -> "a6000".equals(o.getHostTag()));
        assertFalse("a GPU type without an offering counts nothing", listed(request).getBaseline().getGpu().containsKey("a6000"));

        now = at("2026-11-11T03:00:00Z");
        assertEquals(ResourceLimitRequestVO.State.Approved, larger.getState());
        assertEquals("a grant past its expiry counts nothing before the expiry check too", Long.valueOf(2L), listed(request).getBaseline().getCpu());

        settings.put("max.account.cpus", "-1");
        assertEquals("unlimited stays unlimited", Long.valueOf(-1L), listed(request).getBaseline().getCpu());
    }

    @Test
    public void anAccountWithoutGrantsHasNoQuotaViews() {
        ResourceLimitRequestVO pending = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
        when(accounts.get(STUDENT).getType()).thenReturn(Account.Type.ADMIN);
        as(MEMBER);

        assertNull(listed(pending).getEffective());
        assertNull(listed(pending).getBaseline());
    }

    private static ResourceLimitRequestServiceImpl.Quota quotaOf(JsonObject values) {
        ResourceLimitRequestServiceImpl.Quota quota = new ResourceLimitRequestServiceImpl.Quota();
        quota.cpu = values.get("cpu").getAsLong();
        quota.memoryMib = values.get("memory").getAsLong();
        quota.storageGib = values.get("storage").getAsLong();
        values.getAsJsonObject("gpu").entrySet().forEach(gpu -> quota.gpus.put(gpu.getKey(), gpu.getValue().getAsLong()));
        return quota;
    }

    @Test
    public void theVectorsHold() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("quota-vectors.json")) {
            JsonArray vectors = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
            assertTrue(vectors.size() >= 10);
            for (JsonElement vector : vectors) {
                String name = vector.getAsJsonObject().get("case").getAsString();
                ResourceLimitRequestServiceImpl.Quota quota = quotaOf(vector.getAsJsonObject().getAsJsonObject("baseline"));
                ResourceLimitRequestServiceImpl.Quota values = quotaOf(vector.getAsJsonObject().getAsJsonObject("values"));
                ResourceLimitRequestServiceImpl.Quota expected = quotaOf(vector.getAsJsonObject().getAsJsonObject("ifapproved"));

                quota.raiseTo(new ResourceLimitRequestServiceImpl.Values(values.cpu, values.memoryMib, values.storageGib, values.gpus, null));

                assertEquals(name, expected.cpu, quota.cpu);
                assertEquals(name, expected.memoryMib, quota.memoryMib);
                assertEquals(name, expected.storageGib, quota.storageGib);
                assertEquals(name, expected.gpus, quota.gpus);
            }
        }
    }

    @Test
    public void theJournalIsVisibleToWhoeverMayListTheRequest() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        service.rejectChange(ask.getId(), revision(request), "no");
        service.revokeRequest(request.getId(), null, "the term ended");
        ListResourceLimitRequestChangesCmd cmd = journalCommand(request);

        for (long caller : new long[] {MEMBER, STUDENT, TEACHER}) {
            as(caller);
            ListResponse<ResourceLimitRequestChangeResponse> journal = service.listChanges(cmd);
            assertEquals(3, journal.getCount().intValue());
            assertEquals("oldest first", Arrays.asList("Approve", "Ask", "Revoke"),
                    journal.getResponses().stream().map(ResourceLimitRequestChangeResponse::getKind).collect(Collectors.toList()));
            assertEquals("member", journal.getResponses().get(2).getActor());
            assertEquals(Long.valueOf(8L), journal.getResponses().get(2).getBeforeApprovedCpu());
            assertEquals(request.getUuid(), journal.getResponses().get(2).getRequestId());
        }
        when(cmd.getStartIndex()).thenReturn(1L);
        when(cmd.getPageSizeVal()).thenReturn(1L);
        assertEquals("Ask", service.listChanges(cmd).getResponses().get(0).getKind());
        assertEquals(3, service.listChanges(cmd).getCount().intValue());
        for (long caller : new long[] {CLASSMATE, OUTSIDER}) {
            as(caller);
            assertThrows(InvalidParameterValueException.class, () -> service.listChanges(cmd));
        }
        as(RESOURCE_ADMIN);
        assertThrows("outside the domain", InvalidParameterValueException.class, () -> service.listChanges(cmd));
        assertTrue(Arrays.asList(ListResourceLimitRequestChangesCmd.class.getAnnotation(APICommand.class).authorized()).contains(RoleType.User));
        assertTrue(service.getCommands().contains(ListResourceLimitRequestChangesCmd.class));
    }

    private interface MailedScene {
        void play() throws Exception;
    }

    /** @return the mails that the scene sends to the account's users, each subject with its body */
    private List<String> accountMails(MailedScene scene) throws Exception {
        try (FakeSmtpServer server = relay()) {
            scene.play();
            List<String> mails = new ArrayList<>();
            for (FakeSmtpServer.Message mail : server.getMessages()) {
                assertEquals(Collections.singletonList("student@example.org"), mail.recipients);
                MimeMessage message = new MimeMessage(null, new ByteArrayInputStream(mail.data.getBytes(StandardCharsets.ISO_8859_1)));
                String body = ((String)message.getContent()).replace("\r\n", "\n");
                assertTrue(body, body.startsWith("안녕하세요, SNUCSE Cloud입니다.\n\n"));
                assertTrue(body, body.endsWith("\n\nhttps://cloud.snucse.org\n문의: contact@bacchus.snucse.org\n"));
                mails.add(message.getSubject() + "\n" + body);
            }
            return mails;
        }
    }

    private static final String OVER_PRESENT = "지금 쿼터를 넘는 인스턴스는 정지된 뒤 다시 시작할 수 없습니다.";
    private static final String OVER_PRESENT_ENGLISH = "Instances above the present quota cannot start again once they stop.";
    private static final String IN_USE = "남은 쿼터를 넘는 인스턴스는 정지된 뒤 다시 시작할 수 없습니다.";

    private static void assertSays(String mail, String subject, String... parts) {
        assertTrue(mail, mail.startsWith("[SNUCSE Cloud] " + subject + "\n"));
        for (String part : parts) {
            assertTrue("\"" + part + "\" in: " + mail, mail.contains(part));
        }
    }

    @Test
    public void anApprovedAskSaysWhatItWasAndWhatItIs() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-20");
            ApproveResourceLimitRequestChangeCmd approval = changeApproval(asked(request, 16L, ASK_EXPIRY).getId(), 2L);
            when(approval.getComment()).thenReturn("until the end of the term");
            service.approveChange(approval);
        });

        assertSays(mails.get(1), "쿼터 변경 신청이 승인되었습니다", "신청하신 쿼터 변경이 승인되었습니다.\n\n- 변경 전: vCPU 8개, 2026-11-20까지\n- 변경 후: vCPU 16개, 2026-11-30까지\n"
                + "- 운영진 의견: until the end of the term\n\n이제 변경된 쿼터 안에서 인스턴스를 만들 수 있습니다.\n\nYour quota change was approved.");
        assertFalse("nothing is lowered", mails.get(1).contains(OVER_PRESENT));
    }

    @Test
    public void aRejectedAskSaysWhatWasAskedAndWhatStays() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-20");
            service.rejectChange(asked(request, 16L, ASK_EXPIRY).getId(), revision(request), "8 is enough");
            service.revokeRequest(request.getId(), null, "the term ended");
            service.rejectChange(asked(request, 16L, ASK_EXPIRY).getId(), revision(request), null);
        });

        assertSays(mails.get(1), "쿼터 변경 신청이 거부되었습니다", "신청하신 쿼터 변경이 거부되었습니다.\n\n- 신청 내용: vCPU 16개, 2026-11-30까지\n- 운영진 의견: 8 is enough\n",
                "쿼터 신청은 승인 상태 그대로이며, 지금 쿼터(vCPU 8개, 2026-11-20까지)를 계속 사용할 수 있습니다.", "내용을 고쳐 변경 신청을 새로 낼 수 있습니다.",
                "Your quota change request was rejected. Your quota request stays approved.");
        assertSays(mails.get(3), "쿼터 변경 신청이 거부되었습니다", "쿼터 신청은 회수 상태 그대로입니다.", "Your quota request stays revoked.");
        assertFalse(mails.get(3).contains("운영진 의견"));
    }

    @Test
    public void aDirectChangeSaysWhatItWasAndWhatItIs() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-20");
            as(MEMBER);
            AmendResourceLimitRequestCmd cmd = amendment(request);
            when(cmd.getGpu()).thenReturn(gpus("a6000", 1));
            service.amendRequest(cmd);
        });

        assertSays(mails.get(1), "쿼터가 변경되었습니다", "운영진이 쿼터를 변경했습니다.\n\n- 변경 전: vCPU 8개, 2026-11-20까지\n- 변경 후: vCPU 8개, GPU a6000 1개, 2026-11-20까지\n"
                + "- 운영진 의견: agreed by mail\n\n이제 변경된 쿼터 안에서", "An administrator changed your quota.");
        assertFalse(mails.get(1).contains(OVER_PRESENT));
        assertFalse("a change is not a revocation", mails.get(1).contains("회수"));
    }

    @Test
    public void aLoweringSaysWhatHappensToWhatIsInUse() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(16L, null, null, gpus("a100-40g", 2), ASK_EXPIRY);
            as(STUDENT);
            ResourceLimitRequestChangeVO ask = service.createChange(askChange(request.getId(), 32L, null, null, gpus("a100-40g", 1), ASK_EXPIRY));
            as(MEMBER);
            service.approveChange(changeApproval(ask.getId(), revision(request)));
            AmendResourceLimitRequestCmd fewer = amendment(request);
            when(fewer.getCpu()).thenReturn(4L);
            service.amendRequest(fewer);
            AmendResourceLimitRequestCmd sooner = amendment(request);
            when(sooner.getExpiry()).thenReturn("2026-11-20");
            service.amendRequest(sooner);
            service.revokeRequest(request.getId(), null, "the term ended");
        });

        assertSays(mails.get(1), "쿼터 변경 신청이 승인되었습니다", OVER_PRESENT, OVER_PRESENT_ENGLISH);
        assertSays(mails.get(2), "쿼터가 변경되었습니다", OVER_PRESENT, OVER_PRESENT_ENGLISH);
        assertFalse("an earlier end lowers nothing now", mails.get(3).contains(OVER_PRESENT));
        assertSays(mails.get(4), "쿼터가 회수되었습니다", IN_USE);
        assertTrue("what remains is said of a revocation only", mails.subList(1, 3).stream().noneMatch(mail -> mail.contains("남은 쿼터") || mail.contains("remaining quota")));
    }

    @Test
    public void nothingWasInForceIsSaidWhenItWas() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(16L, null, null, null, ASK_EXPIRY);
            as(MEMBER);
            service.revokeRequest(request.getId(), null, "no");
            service.approveChange(changeApproval(asked(request, 8L, ASK_EXPIRY).getId(), 3L));
            service.revokeRequest(request.getId(), null, "no");
            AmendResourceLimitRequestCmd cmd = amendment(request);
            when(cmd.getCpu()).thenReturn(4L);
            service.amendRequest(cmd);
        });

        assertSays(mails.get(2), "쿼터 변경 신청이 승인되었습니다", "- 변경 전: 이 신청으로 적용 중인 쿼터 없음\n- 변경 후: vCPU 8개, ",
                "There was nothing in force from this request before.");
        assertFalse("what had ended is not lowered", mails.get(2).contains(OVER_PRESENT));
        assertSays(mails.get(4), "쿼터가 변경되었습니다", "- 변경 전: 이 신청으로 적용 중인 쿼터 없음\n- 변경 후: vCPU 4개, ",
                "There was nothing in force from this request before.");
        assertFalse(mails.get(4).contains(OVER_PRESENT));
    }

    @Test
    public void theWarningSaysThatAnAskWaits() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-20");
            now = at("2026-11-13T15:00:00Z");
            service.sweep();
            asked(request, 8L, ASK_EXPIRY);
            now = at("2026-11-19T15:00:00Z");
            service.sweep();
        });

        assertSays(mails.get(1), "쿼터가 7일 안에 만료됩니다", "계속 사용하려면 그 전에 변경 신청을 하세요.", "to keep it, ask for a change of your request before then.");
        assertSays(mails.get(2), "쿼터가 1일 안에 만료됩니다", "이 쿼터에 낸 변경 신청이 결정을 기다리고 있습니다.", "Your change request is waiting for a decision.");
        assertFalse("there is nothing to ask for again", mails.get(2).contains("변경 신청을 하세요"));
    }

    @Test
    public void noMailSaysApplyAgainWhereAChangeIsTheWay() throws Exception {
        List<String> mails = accountMails(() -> {
            as(STUDENT);
            ResourceLimitRequestVO rejected = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
            as(MEMBER);
            service.rejectRequest(rejected.getId(), "no");
            ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-20");
            now = at("2026-11-13T15:00:00Z");
            service.sweep();
            service.rejectChange(asked(request, 16L, ASK_EXPIRY).getId(), revision(request), "no");
            service.revokeRequest(request.getId(), null, "no");
        });

        assertEquals(5, mails.size());
        for (String mail : mails) {
            for (String word : Arrays.asList("다시 신청", "갱신", "apply again", "request it again")) {
                assertFalse(mail, mail.contains(word));
            }
        }
        assertSays(mails.get(0), "쿼터 신청이 거부되었습니다", "내용을 고쳐 변경 신청을 할 수 있습니다.");
        assertSays(mails.get(4), "쿼터가 회수되었습니다", "계속 필요하면 변경 신청을 하세요.");
    }

    @Test
    public void theRejectionMailsSay거부() throws Exception {
        List<String> mails = accountMails(() -> {
            as(STUDENT);
            ResourceLimitRequestVO rejected = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
            as(MEMBER);
            service.rejectRequest(rejected.getId(), "no");
            service.rejectChange(asked(rejected, 4L, ASK_EXPIRY).getId(), revision(rejected), "no");
        });

        assertSays(mails.get(0), "쿼터 신청이 거부되었습니다", "신청하신 쿼터가 거부되었습니다.");
        assertSays(mails.get(1), "쿼터 변경 신청이 거부되었습니다", "쿼터 신청은 거부 상태 그대로입니다.");
        assertTrue(mails.stream().noneMatch(mail -> mail.contains("거절")));
    }

    @Test
    public void everyNoticeHasATextOfItsOwn() {
        Map<ResourceLimitRequestServiceImpl.Notice, String> subjects = new EnumMap<>(ResourceLimitRequestServiceImpl.Notice.class);
        for (ResourceLimitRequestServiceImpl.Notice notice : ResourceLimitRequestServiceImpl.Notice.values()) {
            ResourceLimitRequestServiceImpl.NoticeText text = ResourceLimitRequestServiceImpl.textOf(notice);
            subjects.put(notice, text.subject);
            for (String part : Arrays.asList(text.subject, text.opening, text.english)) {
                assertFalse(notice.toString(), part == null || part.isBlank());
            }
            assertEquals("only a revocation says so: " + notice, notice == ResourceLimitRequestServiceImpl.Notice.REVOKED, text.subject.contains("회수")
                    || text.opening.contains("회수") || text.english.contains("revoked"));
        }
        assertEquals(Map.of(ResourceLimitRequestServiceImpl.Notice.APPROVED, "쿼터 신청이 승인되었습니다",
                ResourceLimitRequestServiceImpl.Notice.REJECTED, "쿼터 신청이 거부되었습니다",
                ResourceLimitRequestServiceImpl.Notice.REVOKED, "쿼터가 회수되었습니다",
                ResourceLimitRequestServiceImpl.Notice.CHANGE_APPROVED, "쿼터 변경 신청이 승인되었습니다",
                ResourceLimitRequestServiceImpl.Notice.CHANGE_REJECTED, "쿼터 변경 신청이 거부되었습니다",
                ResourceLimitRequestServiceImpl.Notice.AMENDED, "쿼터가 변경되었습니다"), subjects);
        for (ResourceLimitRequestVO.State state : ResourceLimitRequestVO.State.values()) {
            assertFalse(ResourceLimitRequestServiceImpl.nameForMail(state).isBlank());
        }
    }

    @Test
    public void theTimeIsReadUnderTheLock() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-10");
        doAnswer(i -> {
            // the lock was held by another until the grant was past its expiry
            now = at("2026-11-11T00:00:00Z");
            return lock(STUDENT);
        }).when(accountDao).lockRow(eq(STUDENT), anyBoolean());
        as(MEMBER);

        assertThrows("expired while it waited for the lock", InvalidParameterValueException.class, () -> service.revokeRequest(request.getId(), null, "no"));

        assertEquals(ResourceLimitRequestVO.State.Expired, request.getState());
        assertEquals(now, lastOf(request).getCreated());
    }

    @Test
    public void anOperationComesAfterTheExpiryItFound() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-10");
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        now = at("2026-11-11T00:00:00Z");

        service.approveChange(changeApproval(ask.getId(), revision(request) + 1));

        assertEquals("an ask made before the expiry ended after it", Arrays.asList(ResourceLimitRequestChangeVO.Kind.Approve, ResourceLimitRequestChangeVO.Kind.Expire,
                ResourceLimitRequestChangeVO.Kind.Ask), listedJournal(request).stream().map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList()));
        assertInOrder(request);
        assertEquals("Ask", listed(request).getLastChange().getKind());
        assertEquals("Approved", listed(request).getLastChange().getState());
    }

    @Test
    public void theJournalIsListedInTheOrderInWhichThingsEnded() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-10");
        ResourceLimitRequestChangeVO early = asked(request, 16L, ASK_EXPIRY);
        now = at("2026-11-11T00:00:00Z");
        service.sweep();
        now = at("2026-11-12T00:00:00Z");
        as(STUDENT);
        ResourceLimitRequestChangeVO late = service.createChange(askChange(request.getId(), 20L, null, null, null, ASK_EXPIRY));

        List<ResourceLimitRequestChangeVO> journal = listedJournal(request);
        assertEquals(Arrays.asList(ResourceLimitRequestChangeVO.Kind.Approve, ResourceLimitRequestChangeVO.Kind.Expire), journal.subList(0, 2).stream()
                .map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList()));
        assertEquals("the replaced ask ended, the one that waits has not", Arrays.asList(early, late), journal.subList(2, 4));
        ListResourceLimitRequestChangesCmd page = journalCommand(request);
        when(page.getStartIndex()).thenReturn(2L);
        when(page.getPageSizeVal()).thenReturn(1L);
        assertEquals("pages are of that order", early.getUuid(), service.listChanges(page).getResponses().get(0).getId());

        service.cancelChange(late.getId());
        ResourceLimitRequestVO other = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO given = asked(other, 16L, ASK_EXPIRY);
        as(STUDENT);
        service.cancelRequest(other.getId());
        assertEquals("the ask ended with the grant, and the giving back is the last thing", Arrays.asList(given, lastOf(other)), listedJournal(other).subList(1, 3));
        assertEquals("GiveBack", listed(other).getLastChange().getKind());
    }

    @Test
    public void theRevocationMailSaysThatTheAskWasCancelledWithIt() throws Exception {
        List<String> mails = accountMails(() -> {
            ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
            asked(request, 16L, ASK_EXPIRY);
            service.revokeRequest(request.getId(), null, "the term ended");
            ResourceLimitRequestVO quiet = grant(4L, null, null, null, ASK_EXPIRY);
            as(MEMBER);
            service.revokeRequest(quiet.getId(), null, "the term ended");
        });

        assertSays(mails.get(1), "쿼터가 회수되었습니다", "\n\n" + IN_USE + " 이 쿼터에 낸 변경 신청도 함께 취소되었습니다. 계속 필요하면 변경 신청을 하세요.\n\n",
                "cannot start again once they stop. The change you asked for was cancelled with it. If you still need the quota, ask for a change of your request.\n");
        assertSays(mails.get(3), "쿼터가 회수되었습니다", "\n\n" + IN_USE + " 계속 필요하면 변경 신청을 하세요.\n\nYour quota was revoked. "
                + "Instances over the remaining quota cannot start again once they stop. If you still need the quota, ask for a change of your request.\n");
    }

    @Test
    public void anAskLeftOnAPendingOrCancelledRequestEndsInsteadOfBeingDecided() {
        for (boolean approve : new boolean[] {true, false}) {
            clear();
            ResourceLimitRequestVO cancelled = grant(8L, null, null, null, ASK_EXPIRY);
            service.cancelRequest(cancelled.getId());
            ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
            as(MEMBER);
            for (ResourceLimitRequestVO request : Arrays.asList(pending, cancelled)) {
                ResourceLimitRequestChangeVO ask = leftAsk(request);
                Map<String, Object> row = columns(request);
                long shown = revision(request);

                InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> {
                    if (approve) {
                        service.approveChange(changeApproval(ask.getId(), shown));
                    } else {
                        service.rejectChange(ask.getId(), shown, "no");
                    }
                });

                assertTrue(refused.getMessage(), refused.getMessage().contains("Cancelled, not pending"));
                assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
                assertNull(ask.getDeciderId());
                assertEquals(row, columns(request));
            }
        }
    }

    @Test
    public void theExpiryCheckEndsAsksThatCannotBeDecided() {
        ResourceLimitRequestVO cancelled = grant(8L, null, null, null, ASK_EXPIRY);
        service.cancelRequest(cancelled.getId());
        ResourceLimitRequestVO granted = grant(6L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO live = asked(granted, 12L, ASK_EXPIRY);
        as(STUDENT);
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        ResourceLimitRequestChangeVO ofCancelled = leftAsk(cancelled);
        ResourceLimitRequestChangeVO ofPending = leftAsk(pending);
        Map<String, Object> cancelledRow = columns(cancelled);

        service.sweep();

        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofCancelled.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofPending.getState());
        assertNull("the system ends it", ofPending.getDeciderId());
        assertSnapshots(ofCancelled, cancelledRow, cancelledRow);
        assertEquals("the requests stay", cancelledRow, columns(cancelled));
        assertEquals(ResourceLimitRequestVO.State.Pending, pending.getState());
        assertEquals("an ask that can be decided waits on", ResourceLimitRequestChangeVO.State.Pending, live.getState());
        int before = stores;
        events.clear();
        service.sweep();
        assertEquals("a second run changes nothing", before, stores);
        assertTrue(events.isEmpty());
    }

    @Test
    public void anAskOlderThanTheRevocationIsNotDecidedAndEnds() {
        for (boolean swept : new boolean[] {true, false}) {
            for (long later : new long[] {1000, 60_000}) {
                ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
                ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
                closedElsewhere(request, ResourceLimitRequestVO.State.Revoked, new Date(ask.getCreated().getTime() + later));
                Map<String, Object> row = columns(request);
                long shown = revision(request);
                if (swept) {
                    service.sweep();
                } else {
                    InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class,
                            () -> service.approveChange(changeApproval(ask.getId(), shown)));
                    assertTrue(refused.getMessage(), refused.getMessage().contains("Cancelled, not pending"));
                }

                assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
                assertNull("the system ends it", ask.getDeciderId());
                assertSnapshots(ask, row, row);
                assertEquals("the request stays", row, columns(request));
                int before = stores;
                service.sweep();
                assertEquals("a second run changes nothing", before, stores);
            }
        }
    }

    @Test
    public void anAskMadeAfterTheRevocationWaitsAndIsDecided() {
        ResourceLimitRequestVO here = grant(8L, null, null, null, ASK_EXPIRY);
        as(MEMBER);
        service.revokeRequest(here.getId(), null, "the term ended");
        ResourceLimitRequestVO elsewhere = grant(8L, null, null, null, ASK_EXPIRY);
        closedElsewhere(elsewhere, ResourceLimitRequestVO.State.Revoked, now);
        for (ResourceLimitRequestVO request : Arrays.asList(here, elsewhere)) {
            ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
            assertEquals("within the same second", request.getDecidedAt(), ask.getCreated());

            service.sweep();
            assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
            as(MEMBER);
            service.approveChange(changeApproval(ask.getId(), revision(request)));

            assertEquals(ResourceLimitRequestVO.State.Approved, request.getState());
        }
    }

    @Test
    public void anAskMadeOfARevokedRequestIsNeverLeftWhateverTheClocksSay() {
        for (boolean again : new boolean[] {false, true}) {
            now = at("2026-11-01T03:00:05Z");
            ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
            as(MEMBER);
            service.revokeRequest(request.getId(), null, "the term ended");
            // the other management server is behind
            now = at("2026-11-01T03:00:02Z");
            ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
            if (again) {
                service.rejectChange(ask.getId(), revision(request), "no");
                asked(request, 18L, ASK_EXPIRY);
                ask = asked(request, 20L, ASK_EXPIRY);
            }
            assertTrue(request.getDecidedAt().after(ask.getCreated()));

            service.sweep();

            assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
            assertEquals(ask.getUuid(), listed(request).getPendingChange().getId());
            assertTrue(listedIds(waiting(null, null, null)).contains(request.getUuid()));
            service.approveChange(changeApproval(ask.getId(), revision(request)));
            assertEquals(ResourceLimitRequestVO.State.Approved, request.getState());
        }
    }

    @Test
    public void anEarlierRevocationDoesNotProtectAnAskOfALaterGrant() {
        for (boolean swept : new boolean[] {false, true}) {
            ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
            as(MEMBER);
            service.revokeRequest(request.getId(), null, "the term ended");
            service.amendRequest(amendment(request));
            ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
            now = new Date(now.getTime() + 5000);
            closedElsewhere(request, ResourceLimitRequestVO.State.Revoked, now);

            assertNull("asked of the grant, not of the revoked request", listed(request).getPendingChange());
            long shown = revision(request);
            if (swept) {
                service.sweep();
            } else {
                assertThrows(InvalidParameterValueException.class, () -> service.approveChange(changeApproval(ask.getId(), shown)));
            }

            assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
            assertNull(ask.getDeciderId());
            assertEquals(ResourceLimitRequestVO.State.Revoked, request.getState());
        }
    }

    @Test
    public void theExpiryCheckMakesUpForARemovalThatFailed() {
        ResourceLimitRequestVO granted = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestVO past = grant(6L, null, null, null, "2026-11-10");
        ResourceLimitRequestVO revoked = grant(4L, null, null, null, ASK_EXPIRY);
        as(MEMBER);
        service.revokeRequest(revoked.getId(), null, "no");
        ResourceLimitRequestChangeVO ofGranted = asked(granted, 12L, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ofRevoked = asked(revoked, 12L, ASK_EXPIRY);
        as(STUDENT);
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        now = at("2026-11-11T00:00:00Z");
        removedAccounts.add(STUDENT);
        int entries = changes.size();
        doThrow(new CloudRuntimeException("database connection lost")).doCallRealMethod().when(service).recordEvent(anyLong(), any(Account.class),
                eq(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRE), anyString());

        service.onAccountRemoved(STUDENT);

        assertEquals("the failure left everything as it was", entries, changes.size());
        assertEquals(ResourceLimitRequestVO.State.Approved, granted.getState());
        assertEquals(ResourceLimitRequestVO.State.Pending, pending.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ofRevoked.getState());

        doAnswer(i -> events.add(i.getArgument(2))).when(service).recordEvent(anyLong(), any(Account.class), anyString(), anyString());
        service.sweep();

        assertEquals(ResourceLimitRequestVO.State.Cancelled, granted.getState());
        assertEquals(ResourceLimitRequestChangeVO.Kind.Remove, lastOf(granted).getKind());
        assertEquals(ResourceLimitRequestVO.State.Cancelled, pending.getState());
        assertEquals("a grant past its expiry expires", ResourceLimitRequestVO.State.Expired, past.getState());
        assertEquals(ResourceLimitRequestVO.State.Revoked, revoked.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofGranted.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ofRevoked.getState());
        int before = stores;
        service.sweep();
        assertEquals("a second run changes nothing", before, stores);
    }

    @Test
    public void theRemovalOfAnAccountExpiresWhatWasPastItsExpiry() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-10");
        ResourceLimitRequestChangeVO ask = asked(request, 12L, ASK_EXPIRY);
        now = at("2026-11-11T00:00:00Z");
        removedAccounts.add(STUDENT);

        service.onAccountRemoved(STUDENT);

        assertEquals(ResourceLimitRequestVO.State.Expired, request.getState());
        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
        assertEquals("the ask was made of an expired request by then", ResourceLimitRequestVO.State.Expired, ask.getBeforeState());
        assertEquals(Arrays.asList(ResourceLimitRequestChangeVO.Kind.Approve, ResourceLimitRequestChangeVO.Kind.Expire, ResourceLimitRequestChangeVO.Kind.Ask),
                listedJournal(request).stream().map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList()));
        assertInOrder(request);
    }

    @Test
    public void aFailureAfterAnExpiryUndoesTheExpiryToo() {
        ResourceLimitRequestVO request = grant(16L, null, null, null, "2026-11-10");
        ResourceLimitRequestChangeVO ask = asked(request, 12L, ASK_EXPIRY);
        Map<String, Object> row = columns(request);
        now = at("2026-11-11T00:00:00Z");
        long next = revision(request) + 1;
        failAtWrite = writes.size() + 1;

        assertThrows(CloudRuntimeException.class, () -> service.approveChange(changeApproval(ask.getId(), next)));

        assertEquals(row, columns(request));
        assertEquals(2, journalOf(request.getId()).size());
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
        assertEquals(16L, limit(ResourceType.cpu, "cpu"));
    }

    @Test
    public void theExpiryOfARequestThatNeverHadAGrantIsValidatedAsAFirstApproval() {
        settings.put("resource.request.expiry.required", "false");
        ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, null));
        as(MEMBER);
        service.rejectRequest(request.getId(), "no");
        settings.put("resource.request.expiry.required", "true");

        assertThrows("an expiry is required by now", InvalidParameterValueException.class, () -> service.amendRequest(amendment(request)));
        AmendResourceLimitRequestCmd dated = amendment(request);
        when(dated.getExpiry()).thenReturn(ASK_EXPIRY);
        service.amendRequest(dated);
        assertEquals(at("2026-11-30T14:59:59Z"), request.getApprovedExpiry());

        as(STUDENT);
        ResourceLimitRequestVO far = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.rejectRequest(far.getId(), "no");
        settings.put("resource.request.expiry.max.days", "10");
        assertThrows("the window applies to the day asked for", InvalidParameterValueException.class, () -> service.amendRequest(amendment(far)));
        AmendResourceLimitRequestCmd named = amendment(far);
        when(named.getExpiry()).thenReturn(ASK_EXPIRY);
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(named));
    }

    @Test
    public void anAccountThatBecameARootAdministratorMeanwhileIsGrantedNothing() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 12L, ASK_EXPIRY);
        as(STUDENT);
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.rejectChange(ask.getId(), revision(request), "no");
        ResourceLimitRequestChangeVO second = asked(request, 14L, ASK_EXPIRY);
        doAnswer(i -> {
            when(accounts.get(STUDENT).getType()).thenReturn(Account.Type.ADMIN);
            return lock(STUDENT);
        }).when(accountDao).lockRow(eq(STUDENT), anyBoolean());
        writes.clear();
        int before = stores;

        for (Runnable granting : Arrays.<Runnable>asList(() -> service.approveRequest(approval(pending.getId())),
                () -> service.approveChange(changeApproval(second.getId(), 4L)))) {
            when(accounts.get(STUDENT).getType()).thenReturn(Account.Type.NORMAL);
            InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, granting::run);
            assertTrue(refused.getMessage(), refused.getMessage().contains("not set by grants"));
        }
        when(accounts.get(STUDENT).getType()).thenReturn(Account.Type.NORMAL);
        service.rejectChange(second.getId(), 4L, "no");
        before += 1;
        when(accounts.get(STUDENT).getType()).thenReturn(Account.Type.NORMAL);
        AmendResourceLimitRequestCmd change = amendment(request);
        when(change.getCpu()).thenReturn(20L);
        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(change));

        assertEquals(before, stores);
        assertTrue(writes.isEmpty());
        assertEquals(ResourceLimitRequestVO.State.Pending, pending.getState());
    }

    @Test
    public void anAskApprovedWithWhatIsInForceIsRefused() {
        ResourceLimitRequestVO request = grant(8L, null, null, gpus("a6000", 1), ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        ApproveResourceLimitRequestChangeCmd same = changeApproval(ask.getId(), revision(request));
        when(same.getCpu()).thenReturn(8L);
        when(same.getGpu()).thenReturn(gpus("a6000", 1));

        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.approveChange(same));

        assertTrue(refused.getMessage(), refused.getMessage().contains("nothing would change") && refused.getMessage().contains("reject"));
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
        when(same.getExpiry()).thenReturn("2026-11-20");
        service.approveChange(same);
        assertEquals("another end is a change", at("2026-11-20T14:59:59Z"), request.getApprovedExpiry());
    }

    @Test
    public void anAskMayNameTheRevisionItsFormWasOpenedOn() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        long opened = revision(request);
        as(MEMBER);
        AmendResourceLimitRequestCmd change = amendment(request);
        when(change.getCpu()).thenReturn(12L);
        service.amendRequest(change);
        as(STUDENT);
        CreateResourceLimitRequestChangeCmd stale = askChange(request.getId(), 16L, null, null, null, ASK_EXPIRY);
        when(stale.getRevision()).thenReturn(opened);

        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.createChange(stale));

        assertTrue(refused.getMessage(), refused.getMessage().contains("look again"));
        when(stale.getRevision()).thenReturn(opened + 1);
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, service.createChange(stale).getState());
    }

    @Test
    public void aDirectChangeIsNotMadeByTheAccountItself() {
        as(TEACHER);
        ResourceLimitRequestVO request = service.createRequest(ask(16L, null, null, null, ASK_EXPIRY));
        as(MEMBER);
        service.approveRequest(approval(request.getId()));
        AmendResourceLimitRequestCmd change = amendment(request);
        when(change.getCpu()).thenReturn(32L);
        as(TEACHER);

        assertThrows(PermissionDeniedException.class, () -> service.amendRequest(change));
        assertEquals(Long.valueOf(16L), request.getApprovedCpu());
        ResourceLimitRequestVO students = grant(8L, null, null, null, ASK_EXPIRY);
        AmendResourceLimitRequestCmd own = amendment(students);
        when(own.getCpu()).thenReturn(32L);
        assertThrows(PermissionDeniedException.class, () -> service.amendRequest(own));
    }

    @Test
    public void whoReachesTheAccountDecidesItsChangesAsItsRequests() {
        // the role rules decide who may call the APIs, for changes as for requests; beyond them access to the account is enough
        as(STUDENT);
        ResourceLimitRequestVO request = service.createRequest(ask(8L, null, null, null, ASK_EXPIRY));
        as(TEACHER);
        assertEquals(ResourceLimitRequestVO.State.Approved, service.approveRequest(approval(request.getId())).getState());
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        as(TEACHER);
        assertEquals(ResourceLimitRequestChangeVO.State.Approved, service.approveChange(changeApproval(ask.getId(), revision(request))).getState());
        AmendResourceLimitRequestCmd change = amendment(request);
        when(change.getCpu()).thenReturn(4L);
        assertEquals(Long.valueOf(4L), service.amendRequest(change).getApprovedCpu());
        doThrow(new PermissionDeniedException("other domain")).when(accountManager).checkAccess(eq(accounts.get(TEACHER)), isNull(), eq(true),
                any(ControlledEntity[].class));
        AmendResourceLimitRequestCmd outside = amendment(request);
        when(outside.getCpu()).thenReturn(6L);
        assertThrows(PermissionDeniedException.class, () -> service.amendRequest(outside));
    }

    @Test
    public void effectiveWithoutTagsOfInstancesWithoutAGpu() {
        ResourceLimitRequestVO request = grant(8L, 16384L, null, gpus("a6000", 1), ASK_EXPIRY);
        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> Arrays.asList("a6000", "a100-40g"));
        assertNull("the untagged limits count the vCPUs of GPUs too", listed(request).getEffective().getCpu());
        assertNull(listed(request).getEffective().getMemory());
        assertEquals(gpus("a6000", 1, "a100-40g", 0), listed(request).getEffective().getGpu());

        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> new ArrayList<>());
        assertEquals("without any tag the untagged limit is the one enforced", Long.valueOf(8L + 12), listed(request).getEffective().getCpu());
        assertEquals(gpus(), listed(request).getEffective().getGpu());
    }

    /** A grant with an ask that waits, as of a day before the grant's expiry; the caller is the member. */
    private ResourceLimitRequestVO askedOfAnEndingGrant() {
        now = at("2026-11-01T03:00:00Z");
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-10");
        asked(request, 16L, ASK_EXPIRY);
        return request;
    }

    private void assertLast(ResourceLimitRequestVO request, ResourceLimitRequestChangeVO.Kind... last) {
        List<ResourceLimitRequestChangeVO.Kind> kinds = listedJournal(request).stream().map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList());
        assertEquals(Arrays.asList(last), kinds.subList(kinds.size() - last.length, kinds.size()));
        assertInOrder(request);
    }

    @Test
    public void thePassingOfAnExpiryIsNotAMove() {
        for (boolean swept : new boolean[] {false, true}) {
            Runnable expiry = () -> {
                now = at("2026-11-11T00:00:00Z");
                if (swept) {
                    service.sweep();
                }
                as(MEMBER);
            };
            ResourceLimitRequestVO approved = askedOfAnEndingGrant();
            long shown = revision(approved);
            expiry.run();
            service.approveChange(changeApproval(changeDao.findPendingAsk(approved.getId()).getId(), shown));
            assertEquals(ResourceLimitRequestVO.State.Approved, approved.getState());
            assertLast(approved, ResourceLimitRequestChangeVO.Kind.Expire, ResourceLimitRequestChangeVO.Kind.Ask);
            assertEquals("Approved", service.createResponse(approved).getLastChange().getState());

            ResourceLimitRequestVO rejected = askedOfAnEndingGrant();
            expiry.run();
            service.rejectChange(changeDao.findPendingAsk(rejected.getId()).getId(), shown, "no");
            assertEquals(ResourceLimitRequestVO.State.Expired, rejected.getState());
            assertLast(rejected, ResourceLimitRequestChangeVO.Kind.Expire, ResourceLimitRequestChangeVO.Kind.Ask);

            now = at("2026-11-01T03:00:00Z");
            ResourceLimitRequestVO amended = grant(8L, null, null, null, "2026-11-10");
            AmendResourceLimitRequestCmd change = amendment(amended);
            when(change.getExpiry()).thenReturn(ASK_EXPIRY);
            expiry.run();
            service.amendRequest(change);
            assertEquals(ResourceLimitRequestVO.State.Approved, amended.getState());
            assertLast(amended, ResourceLimitRequestChangeVO.Kind.Expire, ResourceLimitRequestChangeVO.Kind.Direct);
            assertEquals("Direct", service.createResponse(amended).getLastChange().getKind());

            now = at("2026-11-01T03:00:00Z");
            ResourceLimitRequestVO asking = grant(8L, null, null, null, "2026-11-10");
            CreateResourceLimitRequestChangeCmd ask = askChange(asking.getId(), 16L, null, null, null, ASK_EXPIRY);
            when(ask.getRevision()).thenReturn(1L);
            expiry.run();
            as(STUDENT);
            assertEquals(ResourceLimitRequestChangeVO.State.Pending, service.createChange(ask).getState());
            assertLast(asking, ResourceLimitRequestChangeVO.Kind.Expire, ResourceLimitRequestChangeVO.Kind.Ask);

            now = at("2026-11-01T03:00:00Z");
            ResourceLimitRequestVO revoked = grant(8L, null, null, null, "2026-11-10");
            expiry.run();
            InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, () -> service.revokeRequest(revoked.getId(), 1L, "no"));
            assertTrue("for its state, not for its revision: " + refused.getMessage(), refused.getMessage().contains("only a grant can be revoked"));
            assertEquals("the expiry stays", ResourceLimitRequestVO.State.Expired, revoked.getState());
        }
    }

    @Test
    public void whateverElseHappenedBesideAnExpiryIsAMove() {
        for (boolean swept : new boolean[] {false, true}) {
            // the expiry, then a rejected ask
            ResourceLimitRequestVO request = askedOfAnEndingGrant();
            long shown = revision(request);
            now = at("2026-11-11T00:00:00Z");
            if (swept) {
                service.sweep();
            }
            service.rejectChange(changeDao.findPendingAsk(request.getId()).getId(), shown, "no");
            AmendResourceLimitRequestCmd stale = amendment(request);
            when(stale.getExpiry()).thenReturn(ASK_EXPIRY);
            for (long seen : new long[] {shown, shown + 1}) {
                when(stale.getRevision()).thenReturn(seen);
                assertMoved(() -> service.amendRequest(stale));
            }

            // the expiry, then an ask: the one who saw the expired request did not see the ask
            long expired = revision(request);
            asked(request, 20L, ASK_EXPIRY);
            assertMoved(() -> service.rejectChange(changeDao.findPendingAsk(request.getId()).getId(), expired, "no"));

            // an ask replaced, then the expiry
            ResourceLimitRequestVO replaced = askedOfAnEndingGrant();
            long before = revision(replaced);
            ResourceLimitRequestChangeVO newer = asked(replaced, 20L, ASK_EXPIRY);
            now = at("2026-11-11T00:00:00Z");
            if (swept) {
                service.sweep();
            }
            assertMoved(() -> service.approveChange(changeApproval(newer.getId(), before)));
            assertMoved(() -> service.approveChange(changeApproval(newer.getId(), before + 1)));
            assertEquals(ResourceLimitRequestChangeVO.State.Pending, newer.getState());
            assertMoved(() -> service.approveChange(changeApproval(newer.getId(), before + 4)));
            service.approveChange(changeApproval(newer.getId(), before + 2));
        }
    }

    private static void assertMoved(ThrowingRunnable decision) {
        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, decision);
        assertTrue(refused.getMessage(), refused.getMessage().contains("look again"));
    }

    /** The numbers at which the entries stand, in the order listed: each later than the one before. */
    private void assertInOrder(ResourceLimitRequestVO request) {
        List<Long> numbers = listedJournal(request).stream().map(ResourceLimitRequestTestBase::lastNumberOf).collect(Collectors.toList());
        for (int i = 1; i < numbers.size(); i++) {
            assertTrue("in the order of the events: " + numbers, numbers.get(i) > numbers.get(i - 1));
        }
    }

    @Test
    public void twoThingsInOneSecondAreOrderedByTheirNumbers() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO rejected = asked(request, 16L, ASK_EXPIRY);
        service.rejectChange(rejected.getId(), revision(request), "no");
        ResourceLimitRequestChangeVO approved = asked(request, 12L, ASK_EXPIRY);
        service.approveChange(changeApproval(approved.getId(), revision(request)));
        service.revokeRequest(request.getId(), null, "no");

        assertInOrder(request);
        assertEquals(Arrays.asList(1L, 3L, 5L, 6L), listedJournal(request).stream().map(ResourceLimitRequestTestBase::lastNumberOf).collect(Collectors.toList()));
        for (ResourceLimitRequestChangeVO change : listedJournal(request)) {
            assertEquals("the time is the clock's", now, change.getCreated());
        }
        assertEquals(now, approved.getDecidedAt());
        assertEquals("Revoke", service.createResponse(request).getLastChange().getKind());
        assertEquals("the revision is the last number", 6L, revision(request));
    }

    @Test
    public void aClockThatIsBehindDoesNotTurnTheOrder() {
        now = at("2026-11-01T03:00:05Z");
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        // the other management server took the lock later and its clock is behind
        now = at("2026-11-01T03:00:02Z");
        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        service.approveChange(changeApproval(ask.getId(), revision(request)));

        assertInOrder(request);
        assertEquals("the stamp is that server's time", now, ask.getDecidedAt());
        assertEquals("Ask", service.createResponse(request).getLastChange().getKind());
    }

    @Test
    public void askingAgainAndAgainDoesNotMoveTheClock() {
        now = at("2026-11-01T14:59:30Z");
        ResourceLimitRequestVO other = grant(12L, null, null, null, "2026-11-01");
        ResourceLimitRequestVO request = grant(8L, null, null, null, "2026-11-01");
        as(STUDENT);
        for (long i = 0; i < 100; i++) {
            service.createChange(askChange(request.getId(), 20 + i, null, null, null, ASK_EXPIRY));
        }

        assertEquals("an expiry today is not past", ResourceLimitRequestChangeVO.State.Pending,
                service.createChange(askChange(request.getId(), 10L, null, null, null, "2026-11-01")).getState());
        as(MEMBER);
        service.approveChange(changeApproval(changeDao.findPendingAsk(request.getId()).getId(), revision(request)));
        assertEquals("another grant that ends tonight still counts", 12L, limit(ResourceType.cpu, "cpu"));
        assertEquals(ResourceLimitRequestVO.State.Approved, other.getState());
        AmendResourceLimitRequestCmd kept = amendment(request);
        when(kept.getCpu()).thenReturn(14L);
        service.amendRequest(kept);
        assertEquals("nor is a kept expiry of tonight", at("2026-11-01T14:59:59Z"), request.getApprovedExpiry());
        assertEquals(14L, limit(ResourceType.cpu, "cpu"));
        for (ResourceLimitRequestChangeVO change : journalOf(request.getId())) {
            assertEquals(now, change.getCreated());
            assertTrue(change.getDecidedAt() == null || change.getDecidedAt().equals(now));
        }
        assertEquals(now, request.getDecidedAt());
        assertInOrder(request);
    }

    @Test
    public void aConsequenceIsNumberedBeforeWhatWasDone() {
        ResourceLimitRequestVO givenBack = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(givenBack, 16L, ASK_EXPIRY);
        as(STUDENT);
        service.cancelRequest(givenBack.getId());
        assertEquals("the ask ends", Long.valueOf(3), ask.getEndedSeq());
        assertEquals("then the grant is given back", 4, lastOf(givenBack).getSeq());

        ResourceLimitRequestVO revoked = grant(8L, null, null, null, ASK_EXPIRY);
        ask = asked(revoked, 16L, ASK_EXPIRY);
        service.revokeRequest(revoked.getId(), null, "no");
        assertEquals(Long.valueOf(3), ask.getEndedSeq());
        assertEquals(4, lastOf(revoked).getSeq());

        ResourceLimitRequestVO replaced = grant(8L, null, null, null, ASK_EXPIRY);
        ask = asked(replaced, 16L, ASK_EXPIRY);
        ResourceLimitRequestChangeVO newer = asked(replaced, 20L, ASK_EXPIRY);
        assertEquals("the replaced ask ends", Long.valueOf(3), ask.getEndedSeq());
        assertEquals("then the new one is made", 4, newer.getSeq());
        assertEquals(ask.getUuid(), service.createResponse(replaced).getLastChange().getId());

        ResourceLimitRequestVO expired = grant(8L, null, null, null, "2026-11-10");
        ask = asked(expired, 16L, ASK_EXPIRY);
        ResourceLimitRequestVO removed = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ofRemoved = asked(removed, 16L, ASK_EXPIRY);
        now = at("2026-11-11T00:00:00Z");
        ResourceLimitRequestChangeVO afterExpiry = asked(expired, 20L, ASK_EXPIRY);
        assertEquals("the expiry first", ResourceLimitRequestChangeVO.Kind.Expire, changeDao.findByEvent(expired.getId(), 3).getKind());
        assertEquals("then the consequence", Long.valueOf(4), ask.getEndedSeq());
        assertEquals("then what was done", 5, afterExpiry.getSeq());
        assertEquals("all at one time", changeDao.findByEvent(expired.getId(), 3).getCreated(), afterExpiry.getCreated());

        removedAccounts.add(STUDENT);
        service.onAccountRemoved(STUDENT);
        assertEquals(Long.valueOf(3), ofRemoved.getEndedSeq());
        assertEquals(ResourceLimitRequestChangeVO.Kind.Remove, changeDao.findByEvent(removed.getId(), 4).getKind());
    }

    @Test
    public void theEndOfAnAskThatWasLeftIsNotAMove() {
        for (ResourceLimitRequestVO.State closed : Arrays.asList(ResourceLimitRequestVO.State.Cancelled, ResourceLimitRequestVO.State.Revoked)) {
            for (boolean swept : new boolean[] {false, true}) {
                ResourceLimitRequestVO request = leftOn(closed);
                ResourceLimitRequestChangeVO ask = changeDao.findPendingAsk(request.getId());
                Map<String, Object> row = columns(request);
                as(MEMBER);
                long shown = service.listRequests(listing(false, null, request.getId())).getResponses().get(0).getRevision();
                AmendResourceLimitRequestCmd change = amendment(request);
                when(change.getRevision()).thenReturn(shown);
                when(change.getCpu()).thenReturn(12L);
                if (swept) {
                    service.sweep();
                }
                events.clear();

                service.amendRequest(change);

                assertEquals(ResourceLimitRequestVO.State.Approved, request.getState());
                assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
                assertNull("the system ended it", ask.getDeciderId());
                assertSnapshots(ask, row, row);
                assertEquals("the end of what was left, then the change", Arrays.asList(ResourceLimitRequestChangeVO.Kind.Approve, ResourceLimitRequestChangeVO.Kind.Ask,
                        ResourceLimitRequestChangeVO.Kind.Direct), listedJournal(request).stream().map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList()));
                assertInOrder(request);
                assertEquals("Direct", service.createResponse(request).getLastChange().getKind());
                assertEquals("only the change is an event", 1, events.size());
            }
        }
        for (boolean swept : new boolean[] {false, true}) {
            ResourceLimitRequestVO request = leftOn(ResourceLimitRequestVO.State.Revoked);
            CreateResourceLimitRequestChangeCmd again = askChange(request.getId(), 20L, null, null, null, ASK_EXPIRY);
            long shown = revision(request);
            when(again.getRevision()).thenReturn(shown);
            if (swept) {
                service.sweep();
            }
            as(STUDENT);
            ResourceLimitRequestChangeVO made = service.createChange(again);
            assertEquals(ResourceLimitRequestChangeVO.State.Pending, made.getState());
            assertEquals("after the end of what was left", 4, made.getSeq());
            service.sweep();
            assertEquals("and it is none of that", ResourceLimitRequestChangeVO.State.Pending, made.getState());
        }
    }

    /** A request that a server without the journal closed while an ask waited. */
    private ResourceLimitRequestVO leftOn(ResourceLimitRequestVO.State closed) {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        asked(request, 16L, ASK_EXPIRY);
        now = new Date(now.getTime() + 5000);
        closedElsewhere(request, closed, now);
        return request;
    }

    @Test
    public void whateverElseHappenedBesideTheEndOfAnAskIsAMove() {
        ResourceLimitRequestVO revoked = leftOn(ResourceLimitRequestVO.State.Revoked);
        long shown = revision(revoked);
        service.sweep();
        asked(revoked, 20L, ASK_EXPIRY);
        for (long seen : new long[] {shown, shown + 1}) {
            assertMoved(() -> service.rejectChange(changeDao.findPendingAsk(revoked.getId()).getId(), seen, "no"));
        }

        ResourceLimitRequestVO withdrawn = grant(8L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO ask = asked(withdrawn, 16L, ASK_EXPIRY);
        AmendResourceLimitRequestCmd change = amendment(withdrawn);
        when(change.getCpu()).thenReturn(12L);
        as(STUDENT);
        service.cancelChange(ask.getId());
        as(MEMBER);
        assertMoved(() -> service.amendRequest(change));

        ResourceLimitRequestVO twice = leftOn(ResourceLimitRequestVO.State.Cancelled);
        AmendResourceLimitRequestCmd late = amendment(twice);
        when(late.getCpu()).thenReturn(12L);
        long twoBehind = revision(twice) - 1;
        when(late.getRevision()).thenReturn(twoBehind);
        as(MEMBER);
        assertMoved(() -> service.amendRequest(late));
        assertEquals("the ask that was left has ended all the same", ResourceLimitRequestChangeVO.State.Cancelled, lastOf(twice).getState());
    }

    @Test
    public void whatIsLeftEndsAlsoWhenTheOperationIsRefused() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        service.cancelRequest(request.getId());
        ResourceLimitRequestChangeVO ask = leftAsk(request);
        Map<String, Object> row = columns(request);
        as(MEMBER);
        AmendResourceLimitRequestCmd zeros = amendment(request);
        when(zeros.getCpu()).thenReturn(0L);
        writes.clear();
        events.clear();

        assertThrows(InvalidParameterValueException.class, () -> service.amendRequest(zeros));

        assertEquals(ResourceLimitRequestChangeVO.State.Cancelled, ask.getState());
        assertEquals(row, columns(request));
        assertTrue(writes.isEmpty() && events.isEmpty());
        int before = stores;
        service.sweep();
        assertEquals("nothing is left for the expiry check", before, stores);
    }

    @Test
    public void anAskThatCannotBeDecidedIsNotListedAsWaiting() {
        ResourceLimitRequestVO cancelled = grant(8L, null, null, null, ASK_EXPIRY);
        service.cancelRequest(cancelled.getId());
        ResourceLimitRequestVO revoked = grant(8L, null, null, null, ASK_EXPIRY);
        asked(revoked, 16L, ASK_EXPIRY);
        closedElsewhere(revoked, ResourceLimitRequestVO.State.Revoked, new Date(now.getTime() + 1000));
        ResourceLimitRequestVO live = grant(6L, null, null, null, ASK_EXPIRY);
        ResourceLimitRequestChangeVO waits = asked(live, 12L, ASK_EXPIRY);
        now = at("2026-11-02T03:00:00Z");
        as(STUDENT);
        ResourceLimitRequestVO pending = service.createRequest(ask(4L, null, null, null, ASK_EXPIRY));
        now = at("2026-11-03T03:00:00Z");
        leftAsk(cancelled);
        leftAsk(pending);
        as(MEMBER);

        assertEquals(Arrays.asList(live.getUuid(), pending.getUuid()), listedIds(waiting(null, null, null)));
        for (ResourceLimitRequestVO request : Arrays.asList(cancelled, revoked, pending)) {
            assertNull(listed(request).getPendingChange());
        }
        assertEquals(waits.getUuid(), listed(live).getPendingChange().getId());
        now = at("2026-11-05T03:00:00Z");
        service.sweep();
        assertEquals("the expiry check changes nothing of it", Arrays.asList(live.getUuid(), pending.getUuid()), listedIds(waiting(null, null, null)));
    }

    @Test
    public void aGpuTypeThatCannotBeSizedIsGrantedOnlyWhenTheCallSaysWhatToDo() {
        as(STUDENT);
        ResourceLimitRequestVO first = service.createRequest(ask(8L, null, null, gpus("a100-40g", 2, "a6000", 1), ASK_EXPIRY));
        oneGpuOfferings.removeIf(o -> "a100-40g".equals(o.getHostTag()));
        as(MEMBER);
        assertNamesTheType(() -> service.approveRequest(approval(first.getId())));
        ApproveResourceLimitRequestCmd without = approval(first.getId());
        when(without.getGpu()).thenReturn(gpus("a100-40g", 0, "a6000", 1));
        service.approveRequest(without);
        assertEquals(gpus("a6000", 1), first.getApprovedGpus());
        gpuOffering(32L, "a100-40g", 12, 96 * 1024);

        ResourceLimitRequestVO second = grant(8L, null, null, gpus("a100-40g", 2, "a6000", 1), ASK_EXPIRY);
        for (boolean inForce : new boolean[] {true, false}) {
            if (!inForce) {
                as(MEMBER);
                service.revokeRequest(second.getId(), null, "no");
            }
            as(STUDENT);
            ResourceLimitRequestChangeVO ask = service.createChange(askChange(second.getId(), 8L, null, null, gpus("a100-40g", inForce ? 1 : 3, "a6000", 2), ASK_EXPIRY));
            oneGpuOfferings.removeIf(o -> "a100-40g".equals(o.getHostTag()));
            as(MEMBER);
            assertNamesTheType(() -> service.approveChange(changeApproval(ask.getId(), revision(second))));
            assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
            ApproveResourceLimitRequestChangeCmd set = changeApproval(ask.getId(), revision(second));
            when(set.getGpu()).thenReturn(gpus("a6000", 2));
            service.approveChange(set);
            assertEquals("the set that is given is all of it", gpus("a6000", 2), second.getApprovedGpus());
            gpuOffering(32L, "a100-40g", 12, 96 * 1024);
        }

        ResourceLimitRequestVO third = grant(8L, null, null, gpus("a100-40g", 2, "a6000", 1), ASK_EXPIRY);
        oneGpuOfferings.removeIf(o -> "a100-40g".equals(o.getHostTag()));
        as(MEMBER);
        AmendResourceLimitRequestCmd more = amendment(third);
        when(more.getCpu()).thenReturn(12L);
        service.amendRequest(more);
        assertEquals("what is in force stays as it is", gpus("a100-40g", 2, "a6000", 1), third.getApprovedGpus());
        service.revokeRequest(third.getId(), null, "no");
        assertNamesTheType(() -> service.amendRequest(amendment(third)));
        AmendResourceLimitRequestCmd named = amendment(third);
        when(named.getGpu()).thenReturn(gpus("a100-40g", 2));
        assertThrows("nor is it granted by name", InvalidParameterValueException.class, () -> service.amendRequest(named));
        AmendResourceLimitRequestCmd zero = amendment(third);
        when(zero.getGpu()).thenReturn(gpus("a100-40g", 0, "never-heard-of", 0));
        service.amendRequest(zero);
        assertEquals("a count of zero is none of it, whatever the type", gpus(), third.getApprovedGpus());
    }

    private static void assertNamesTheType(ThrowingRunnable grant) {
        InvalidParameterValueException refused = assertThrows(InvalidParameterValueException.class, grant);
        assertTrue(refused.getMessage(), refused.getMessage().contains("a100-40g") && refused.getMessage().contains("send gpu"));
    }

    @Test
    public void neitherAListNorATransitionReadsAWholeJournal() {
        ResourceLimitRequestVO request = grant(8L, null, null, null, ASK_EXPIRY);
        Mockito.clearInvocations(changeDao);

        ResourceLimitRequestChangeVO ask = asked(request, 16L, ASK_EXPIRY);
        service.approveChange(changeApproval(ask.getId(), revision(request)));
        asked(request, 20L, ASK_EXPIRY);
        service.listRequests(listing(true, null, null));
        service.revokeRequest(request.getId(), revision(request), "no");
        service.sweep();

        verify(changeDao, never()).listJournal(anyLong(), any(), any());
    }
}
