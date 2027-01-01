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
package com.cloud.deploy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.cloudstack.acl.RoleType;
import org.apache.cloudstack.api.APICommand;
import org.apache.cloudstack.api.command.admin.host.UpdateHostMoveRateCmd;
import org.apache.cloudstack.api.command.user.vm.CheckPlacementCmd;
import org.apache.cloudstack.api.command.user.vm.ListPlacementCapacityCmd;
import org.apache.cloudstack.api.response.PlacementCapacityResponse;
import org.apache.cloudstack.api.response.PlacementResponse;
import org.apache.cloudstack.api.response.PlacementThisHostResponse;
import org.apache.cloudstack.api.response.PlacementVolumeResponse;
import org.apache.cloudstack.engine.orchestration.service.VolumeOrchestrationService;
import org.apache.cloudstack.framework.config.ConfigKey;
import org.apache.cloudstack.framework.config.impl.ConfigDepotImpl;
import org.apache.cloudstack.framework.security.keys.KeysManager;
import org.apache.cloudstack.gpu.GpuService;
import org.apache.cloudstack.engine.subsystem.api.storage.SnapshotDataFactory;
import org.apache.cloudstack.engine.subsystem.api.storage.SnapshotInfo;
import org.apache.cloudstack.snapshot.SnapshotHelper;
import org.apache.cloudstack.storage.datastore.db.PrimaryDataStoreDao;
import org.apache.cloudstack.storage.datastore.db.StoragePoolVO;
import org.apache.commons.codec.binary.Hex;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.capacity.Capacity;
import com.cloud.capacity.CapacityManager;
import com.cloud.capacity.CapacityManagerImpl;
import com.cloud.capacity.CapacityVO;
import com.cloud.capacity.HostCoreAssignmentVO;
import com.cloud.capacity.HostPoolCoreManagerImpl;
import com.cloud.capacity.HostPoolCoreVO;
import com.cloud.capacity.dao.CapacityDao;
import com.cloud.capacity.dao.HostCoreAssignmentDao;
import com.cloud.capacity.dao.HostPoolCoreDao;
import com.cloud.dc.ClusterDetailsDao;
import com.cloud.dc.DataCenter;
import com.cloud.dc.DataCenterVO;
import com.cloud.dc.dao.DataCenterDao;
import com.cloud.event.ActionEvent;
import com.cloud.event.EventTypes;
import com.cloud.exception.InsufficientCapacityException;
import com.cloud.exception.InsufficientServerCapacityException;
import com.cloud.exception.InvalidParameterValueException;
import com.cloud.exception.PermissionDeniedException;
import com.cloud.exception.ResourceAllocationException;
import com.cloud.exception.VolumeMoveRequiredException;
import com.cloud.gpu.GpuCardVO;
import com.cloud.gpu.VgpuProfileVO;
import com.cloud.gpu.dao.GpuCardDao;
import com.cloud.gpu.dao.VgpuProfileDao;
import com.cloud.host.DetailVO;
import com.cloud.host.Host;
import com.cloud.host.HostVO;
import com.cloud.host.Status;
import com.cloud.host.dao.HostDao;
import com.cloud.host.dao.HostDetailsDao;
import com.cloud.hypervisor.Hypervisor.HypervisorType;
import com.cloud.configuration.Resource.ResourceType;
import com.cloud.resource.ResourceManager;
import com.cloud.resource.ResourceState;
import com.cloud.server.StatsCollector;
import com.cloud.service.ServiceOfferingVO;
import com.cloud.service.dao.ServiceOfferingDao;
import com.cloud.storage.DiskOfferingVO;
import com.cloud.storage.ScopeType;
import com.cloud.storage.Storage;
import com.cloud.storage.StorageManager;
import com.cloud.storage.StorageManagerImpl;
import com.cloud.storage.StoragePool;
import com.cloud.storage.StoragePoolHostVO;
import com.cloud.storage.VMTemplateVO;
import com.cloud.storage.Snapshot;
import com.cloud.storage.SnapshotVO;
import com.cloud.storage.Volume;
import com.cloud.storage.VolumeStats;
import com.cloud.storage.VolumeVO;
import com.cloud.storage.dao.DiskGpuImageDao;
import com.cloud.storage.dao.DiskOfferingDao;
import com.cloud.storage.dao.StoragePoolHostDao;
import com.cloud.storage.dao.VMTemplateDao;
import com.cloud.storage.dao.SnapshotDao;
import com.cloud.storage.dao.VolumeDao;
import com.cloud.user.Account;
import com.cloud.user.AccountManager;
import com.cloud.user.ResourceLimitService;
import com.cloud.utils.Pair;
import com.cloud.utils.exception.CloudRuntimeException;
import com.cloud.vm.DiskProfile;
import com.cloud.vm.UserVmManager;
import com.cloud.vm.UserVmVO;
import com.cloud.vm.VMInstanceVO;
import com.cloud.vm.VirtualMachine;
import com.cloud.vm.VirtualMachineProfile;
import com.cloud.vm.VmDetailConstants;
import com.cloud.vm.dao.VMInstanceDao;
import com.cloud.vm.snapshot.VMSnapshotVO;
import com.cloud.vm.snapshot.dao.VMSnapshotDao;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

@RunWith(MockitoJUnitRunner.Silent.class)
public class PlacementServiceImplTest {

    private static final long ZONE = 1L;
    private static final long CLUSTER = 1L;
    private static final long POD = 1L;
    private static final long ACCOUNT = 5L;
    private static final long DOMAIN = 7L;
    private static final long VM = 100L;
    private static final long OFFERING = 20L;
    private static final long TEMPLATE = 30L;
    private static final long DISK_OFFERING = 40L;
    private static final long HOST_A = 1L;
    private static final long HOST_B = 2L;
    private static final long HOST_C = 3L;
    private static final long GIB = 1024L * 1024L * 1024L;
    private static final long NOW = 1_800_000_000L;

    @Spy
    @InjectMocks
    private PlacementServiceImpl service = new PlacementServiceImpl();

    @Mock
    private DeploymentPlanningManager deploymentPlanningManager;
    @Mock
    private CapacityManager capacityManager;
    @Mock
    private ResourceManager resourceManager;
    @Mock
    private StorageManager storageManager;
    @Mock
    private ResourceLimitService resourceLimitService;
    @Mock
    private UserVmManager userVmManager;
    @Mock
    private AccountManager accountManager;
    @Mock
    private KeysManager keysManager;
    @Mock
    private SnapshotHelper snapshotHelper;
    @Mock
    private StatsCollector statsCollector;
    @Mock
    private VMInstanceDao vmInstanceDao;
    @Mock
    private VolumeDao volumeDao;
    @Mock
    private DiskGpuImageDao diskGpuImageDao;
    @Mock
    private VMTemplateDao templateDao;
    @Mock
    private ServiceOfferingDao serviceOfferingDao;
    @Mock
    private DiskOfferingDao diskOfferingDao;
    @Mock
    private DataCenterDao dataCenterDao;
    @Mock
    private HostDao hostDao;
    @Mock
    private HostDetailsDao hostDetailsDao;
    @Mock
    private PrimaryDataStoreDao storagePoolDao;
    @Mock
    private StoragePoolHostDao storagePoolHostDao;
    @Mock
    private VMSnapshotDao vmSnapshotDao;
    @Mock
    private VgpuProfileDao vgpuProfileDao;
    @Mock
    private GpuCardDao gpuCardDao;
    @Mock
    private GpuService gpuService;
    @Mock
    private SnapshotDao snapshotDao;
    @Mock
    private SnapshotDataFactory snapshotDataFactory;

    private final ConfigDepotImpl configDepot = mock(ConfigDepotImpl.class);

    /** The host side of admission: free pool cores, free memory, free GPU groups and free local pool bytes per host. */
    private final Map<Long, HostVO> hosts = new LinkedHashMap<>();
    private final Map<Long, Integer> freeCores = new HashMap<>();
    private final Map<Long, Long> freeMemory = new HashMap<>();
    private final Map<Long, Integer> freeGroups = new HashMap<>();
    private final Map<Long, Long> freePoolBytes = new HashMap<>();
    private final Map<Long, StoragePoolVO> pools = new HashMap<>();
    private final Map<Long, VolumeVO> volumes = new LinkedHashMap<>();
    private final Set<Long> unusableHosts = new HashSet<>();
    private final Set<Long> hostsWithoutCapacityRows = new HashSet<>();
    private final Map<String, Long> physical = new HashMap<>();
    private long remainingStorageQuota = -1;
    private boolean volumeCountShort;

    private UserVmVO vm;
    private ServiceOfferingVO offering;
    private Account owner;

    @Before
    public void setUp() throws Exception {
        ConfigKey.init(configDepot);
        doReturn(NOW).when(service).nowSeconds();
        when(keysManager.getHashKey()).thenReturn("shared-secret-of-the-management-servers");

        for (long id : new long[] {HOST_A, HOST_B, HOST_C}) {
            host(id);
        }
        owner = mock(Account.class);
        when(owner.getId()).thenReturn(ACCOUNT);
        when(owner.getDomainId()).thenReturn(DOMAIN);
        when(owner.getType()).thenReturn(Account.Type.NORMAL);
        when(accountManager.getAccount(ACCOUNT)).thenReturn(owner);

        offering = mock(ServiceOfferingVO.class);
        when(offering.getId()).thenReturn(OFFERING);
        when(offering.getCpu()).thenReturn(4);
        when(offering.getSpeed()).thenReturn(2000);
        when(offering.getRamSize()).thenReturn(8192);
        when(offering.getDiskOfferingId()).thenReturn(DISK_OFFERING);
        when(serviceOfferingDao.findById(OFFERING)).thenReturn(offering);
        when(serviceOfferingDao.findById(VM, OFFERING)).thenReturn(offering);

        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getId()).thenReturn(TEMPLATE);
        when(template.getName()).thenReturn("debian-13");
        when(template.getHypervisorType()).thenReturn(HypervisorType.KVM);
        when(templateDao.findByIdIncludingRemoved(TEMPLATE)).thenReturn(template);
        when(templateDao.findById(TEMPLATE)).thenReturn(template);

        DiskOfferingVO diskOffering = mock(DiskOfferingVO.class);
        when(diskOffering.getId()).thenReturn(DISK_OFFERING);
        when(diskOffering.isUseLocalStorage()).thenReturn(true);
        when(diskOfferingDao.findById(DISK_OFFERING)).thenReturn(diskOffering);
        when(diskOfferingDao.findByIdIncludingRemoved(DISK_OFFERING)).thenReturn(diskOffering);

        vm = new UserVmVO(VM, "i-5-100-VM", "vm", TEMPLATE, HypervisorType.KVM, 1L, false, false, DOMAIN, ACCOUNT, 1L, OFFERING, null, null, null, "vm");
        vm.setDataCenterId(ZONE);
        ReflectionTestUtils.setField(vm, "state", VirtualMachine.State.Stopped);
        when(vmInstanceDao.findById(VM)).thenReturn(vm);
        when(volumeDao.findUsableVolumesForInstance(VM)).thenAnswer(i -> volumes.values().stream()
                .filter(v -> v.getInstanceId() != null && v.getInstanceId() == VM).collect(Collectors.toList()));
        when(volumeDao.findById(anyLong())).thenAnswer(i -> volumes.get((Long)i.getArgument(0)));

        // admission of compute: the allocators admit a host when the capacity manager says the offering fits it and,
        // for a vGPU offering, the resource manager finds a usable GPU group on it
        when(capacityManager.checkIfHostHasCpuCapabilityAndCapacity(any(Host.class), any(), anyBoolean())).thenAnswer(i -> {
            Host host = i.getArgument(0);
            com.cloud.offering.ServiceOffering requested = i.getArgument(1);
            if (CapacityManager.isHostCapacityExempt(requested)) {
                return new Pair<>(true, true);
            }
            return new Pair<>(true, coresFit(host.getId(), requested.getCpu()) && freeMemory.get(host.getId()) >= requested.getRamSize() * 1024L * 1024L);
        });
        when(capacityManager.checkIfHostHasPoolCores(any(Host.class), anyInt())).thenAnswer(i -> coresFit(((Host)i.getArgument(0)).getId(), i.getArgument(1)));
        when(capacityManager.getFreeCapacity(any(Host.class))).thenAnswer(i -> {
            long id = ((Host)i.getArgument(0)).getId();
            return hostsWithoutCapacityRows.contains(id) ? null : new CapacityManager.HostFreeCapacity(1_000_000L, freeMemory.get(id), 64, 2000, freeCores.get(id));
        });
        // the hosts planning starts from for an Instance without a vGPU profile
        when(deploymentPlanningManager.listHostsUsableByAccount(any(Account.class), anyLong(), any())).thenAnswer(i -> hosts.values().stream()
                .filter(host -> !unusableHosts.contains(host.getId())).collect(Collectors.toList()));
        when(storagePoolDao.findLocalStoragePoolsByHostAndTags(anyLong(), any())).thenAnswer(i -> {
            StoragePoolVO pool = pools.get((Long)i.getArgument(0));
            return pool == null ? Collections.emptyList() : Collections.singletonList(pool);
        });
        when(storageManager.getAllocatableBytes(any(StoragePool.class))).thenAnswer(i -> freePoolBytes.get(((StoragePool)i.getArgument(0)).getId()));
        DataCenterVO zone = mock(DataCenterVO.class);
        when(zone.getId()).thenReturn(ZONE);
        when(dataCenterDao.findById(ZONE)).thenReturn(zone);
        when(resourceManager.isGPUDeviceAvailable(any(), any(Host.class), anyLong())).thenAnswer(i -> freeGroups.getOrDefault(((Host)i.getArgument(1)).getId(), 0) > 0);
        when(resourceManager.listAllUpAndEnabledHosts(Host.Type.Routing, null, null, ZONE)).thenAnswer(i -> new ArrayList<>(hosts.values()));
        when(deploymentPlanningManager.listHostsAdmittingVm(any(VirtualMachineProfile.class), any(DataCenterDeployment.class))).thenAnswer(i -> {
            VirtualMachineProfile profile = i.getArgument(0);
            List<Host> admitted = new ArrayList<>();
            for (HostVO host : hosts.values()) {
                boolean gpu = !CapacityManager.isHostCapacityExempt(profile.getServiceOffering())
                        || resourceManager.isGPUDeviceAvailable(profile.getServiceOffering(), host, profile.getId());
                if (gpu && capacityManager.checkIfHostHasCpuCapabilityAndCapacity(host, profile.getServiceOffering(), true).second()) {
                    admitted.add(host);
                }
            }
            return admitted;
        });
        // admission of storage: the storage allocators take a pool for one disk, and the pool space check takes all
        // the disks a pool receives together
        when(deploymentPlanningManager.listPoolsForDisk(any(DiskProfile.class), any(VirtualMachineProfile.class), any(DeploymentPlan.class))).thenAnswer(i -> {
            DiskProfile disk = i.getArgument(0);
            long hostId = ((DeploymentPlan)i.getArgument(2)).getHostId();
            StoragePoolVO pool = pools.get(hostId);
            return freePoolBytes.get(pool.getId()) >= disk.getSize() ? Collections.singletonList(pool) : Collections.emptyList();
        });
        when(storageManager.storagePoolHasEnoughSpace(anyList(), any(StoragePool.class), any())).thenAnswer(i -> {
            List<Pair<Volume, DiskProfile>> disks = i.getArgument(0);
            StoragePool pool = i.getArgument(1);
            long asked = 0;
            for (Pair<Volume, DiskProfile> disk : disks) {
                Volume volume = disk.first();
                if (volume == null || volume.getState() != Volume.State.Ready || volume.getPoolId() != pool.getId()) {
                    asked += disk.second().getSize();
                }
            }
            return asked <= freePoolBytes.get(pool.getId());
        });
        when(storagePoolHostDao.listByPoolId(anyLong())).thenAnswer(i -> {
            long poolId = i.getArgument(0);
            return Collections.singletonList(new StoragePoolHostVO(poolId, poolId - 10, "/var/lib/libvirt/images"));
        });
        when(storagePoolDao.findById(anyLong())).thenAnswer(i -> pools.values().stream().filter(p -> p.getId() == (Long)i.getArgument(0)).findFirst().orElse(null));

        when(resourceLimitService.getResourceLimitStorageTagsForResourceCountOperation(anyBoolean(), any(), isNull())).thenReturn(Arrays.asList((String)null));
        when(resourceLimitService.getRemainingStorageQuota(owner)).thenAnswer(i -> remainingStorageQuota);
        doAnswer(i -> {
            if (volumeCountShort) {
                throw new ResourceAllocationException("volume limit", ResourceType.volume);
            }
            return null;
        }).when(resourceLimitService).checkResourceLimit(any(Account.class), eq(ResourceType.volume), anyLong());
        when(statsCollector.getVolumeStats(any())).thenAnswer(i -> {
            Long used = physical.get((String)i.getArgument(0));
            if (used == null) {
                return null;
            }
            VolumeStats stats = mock(VolumeStats.class);
            when(stats.getPhysicalSize()).thenReturn(used);
            return stats;
        });
    }

    @After
    public void tearDown() {
        ConfigKey.init(null);
    }

    private boolean coresFit(long hostId, int vcpus) {
        return freeCores.get(hostId) >= (vcpus + 1) / 2;
    }

    private HostVO host(long id) {
        HostVO host = mock(HostVO.class);
        when(host.getId()).thenReturn(id);
        when(host.getName()).thenReturn("host" + (char)('A' + id - 1));
        when(host.getDataCenterId()).thenReturn(ZONE);
        when(host.getPodId()).thenReturn(POD);
        when(host.getClusterId()).thenReturn(CLUSTER);
        when(host.getHypervisorType()).thenReturn(HypervisorType.KVM);
        when(host.getType()).thenReturn(Host.Type.Routing);
        when(host.getStatus()).thenReturn(Status.Up);
        when(host.getResourceState()).thenReturn(ResourceState.Enabled);
        when(host.checkHostServiceOfferingTags(any())).thenReturn(true);
        when(hostDao.findById(id)).thenReturn(host);
        hosts.put(id, host);
        freeCores.put(id, 16);
        freeMemory.put(id, 256 * GIB);
        StoragePoolVO pool = mock(StoragePoolVO.class);
        long poolId = id + 10;
        when(pool.getId()).thenReturn(poolId);
        when(pool.getName()).thenReturn("host" + (char)('A' + id - 1) + " local storage");
        when(pool.getScope()).thenReturn(ScopeType.HOST);
        when(pool.getPoolType()).thenReturn(Storage.StoragePoolType.Filesystem);
        when(pool.getClusterId()).thenReturn(CLUSTER);
        pools.put(id, pool);
        freePoolBytes.put(poolId, 1000 * GIB);
        return host;
    }

    private VolumeVO volume(long id, Volume.Type type, long hostId, long sizeGiB) {
        VolumeVO volume = new VolumeVO(type, type == Volume.Type.ROOT ? "ROOT-100" : "DATA-" + id, ZONE, DOMAIN, ACCOUNT, DISK_OFFERING,
                Storage.ProvisioningType.THIN, sizeGiB * GIB, null, null, null);
        ReflectionTestUtils.setField(volume, "id", id);
        volume.setState(Volume.State.Ready);
        volume.setPoolId(pools.get(hostId).getId());
        volume.setInstanceId(VM);
        volume.setPath("path-" + id);
        if (type == Volume.Type.ROOT) {
            volume.setTemplateId(TEMPLATE);
        }
        volumes.put(id, volume);
        return volume;
    }

    private void full(long hostId) {
        freeCores.put(hostId, 0);
    }

    private PlacementVerdict start() {
        return service.check(PlacementRequest.start(VM, null, ACCOUNT));
    }

    private void setting(ConfigKey<?> key, ConfigKey.Scope scope, Long id, String value) {
        when(configDepot.getConfigStringValue(key.key(), scope, id)).thenReturn(value);
    }

    @Test
    public void verdictHereWhenCurrentHostFits() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.here, verdict.getVerdict());
        assertTrue(verdict.getVolumes().isEmpty());
        assertNull(verdict.getToken());
        assertNull(verdict.getReason());
    }

    @Test
    public void verdictMoveListsSizesAndEstimate() {
        volume(201, Volume.Type.ROOT, HOST_A, 20);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        physical.put("path-201", 10 * GIB);
        physical.put("path-202", 10 * GIB);
        full(HOST_A);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.move, verdict.getVerdict());
        assertEquals(Arrays.asList(201L, 202L), verdict.getVolumeIds());
        assertEquals(20 * GIB, verdict.getVolumes().get(0).getSize());
        assertEquals(10 * GIB, verdict.getVolumes().get(0).getPhysicalSize());
        assertEquals(20 * GIB, verdict.getBytesToMove());
        // ceil(2 x 10 GiB x 8 bits / (800 x 10^6 bit/s)) = ceil(214.75)
        assertEquals(215, verdict.getEstimatedSeconds());
        assertTrue(verdict.isPreviousCopyKept());
        assertNotNull(verdict.getToken());
        PlacementResponse response = new PlacementResponse(verdict);
        assertEquals("move", response.getVerdict());
        assertEquals(Long.valueOf(20 * GIB), response.getBytesToMove());
        assertEquals(Long.valueOf(215), response.getEstimatedSeconds());
        assertEquals(Boolean.TRUE, response.getPreviousCopyKept());
        PlacementVolumeResponse first = response.getVolumes().get(0);
        assertEquals(volumes.get(201L).getUuid(), first.getId());
        assertEquals("ROOT-100", first.getName());
        assertEquals(Long.valueOf(10 * GIB), first.getPhysicalSize());
    }

    @Test
    public void estimateUsesSlowerHostMoveRate() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        physical.put("path-201", 10 * GIB);
        full(HOST_A);
        hosts.remove(HOST_C);
        when(hostDetailsDao.findDetail(HOST_A, PlacementService.HOST_MOVE_RATE_DETAIL)).thenReturn(new DetailVO(HOST_A, "move.mbps", "400"));
        when(hostDetailsDao.findDetail(HOST_B, PlacementService.HOST_MOVE_RATE_DETAIL)).thenReturn(new DetailVO(HOST_B, "move.mbps", "900"));

        PlacementVerdict verdict = start();

        // ceil(10 GiB x 8 / (400 x 10^6)) = ceil(214.75); at 900 it would be 96
        assertEquals(215, verdict.getEstimatedSeconds());
        setting(PlacementService.VolumeMoveEstimateMbps, ConfigKey.Scope.Global, null, "1600");
        when(hostDetailsDao.findDetail(HOST_A, PlacementService.HOST_MOVE_RATE_DETAIL)).thenReturn(null);
        assertEquals("a host without a rate counts at volume.move.estimate.mbps", 96, start().getEstimatedSeconds());
    }

    @Test
    public void verdictNoneNamesGpuReason() {
        when(offering.getVgpuProfileId()).thenReturn(9L);
        when(offering.getGpuCount()).thenReturn(2);
        VgpuProfileVO profile = mock(VgpuProfileVO.class);
        when(profile.getCardId()).thenReturn(3L);
        when(vgpuProfileDao.findById(9L)).thenReturn(profile);
        GpuCardVO card = mock(GpuCardVO.class);
        when(card.getName()).thenReturn("A100-SXM4-80GB");
        when(gpuCardDao.findById(3L)).thenReturn(card);
        volume(201, Volume.Type.ROOT, HOST_A, 10);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals("gpu group A100-SXM4-80GB x2", verdict.getReason());
        freeGroups.put(HOST_A, 1);
        assertEquals(PlacementVerdict.Verdict.here, start().getVerdict());
    }

    @Test
    public void placementVerdictNamesQuota() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        when(userVmManager.configureCustomRootDiskSize(any(), any(), any(), any(), eq(true), anyLong())).thenReturn(20 * GIB);
        doThrow(new ResourceAllocationException("quota expired or insufficient", ResourceType.gpu)).when(resourceLimitService)
                .checkWithinQuota(eq(owner), eq(offering), any());

        PlacementVerdict start = start();
        PlacementVerdict deploy = service.check(PlacementRequest.deploy(TEMPLATE, OFFERING, ZONE, ACCOUNT));

        assertEquals(PlacementVerdict.Verdict.none, start.getVerdict());
        assertEquals("quota", start.getReason());
        assertEquals(PlacementVerdict.Verdict.none, deploy.getVerdict());
        assertEquals("quota", deploy.getReason());
        InsufficientServerCapacityException refused = assertThrows(InsufficientServerCapacityException.class,
                () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), false, null));
        assertTrue(refused.getMessage(), refused.getMessage().endsWith(": quota"));

        doNothing().when(resourceLimitService).checkWithinQuota(any(), any(), any());
        assertEquals("within the quota the verdict is the host's again", PlacementVerdict.Verdict.here, start().getVerdict());
    }

    @Test
    public void verdictAnyHostForNewVm() {
        when(userVmManager.configureCustomRootDiskSize(any(), any(), any(), any(), eq(true), anyLong())).thenReturn(20 * GIB);

        PlacementVerdict verdict = service.check(PlacementRequest.deploy(TEMPLATE, OFFERING, ZONE, ACCOUNT).withDataDiskSizesGiB(Arrays.asList(100L)));

        assertEquals(PlacementVerdict.Verdict.anyhost, verdict.getVerdict());
        assertNull(verdict.getToken());
        for (long id : new long[] {HOST_A, HOST_B, HOST_C}) {
            freePoolBytes.put(id + 10, 110 * GIB);
        }
        assertEquals("root and data disk together do not fit any local pool", PlacementVerdict.Verdict.none,
                service.check(PlacementRequest.deploy(TEMPLATE, OFFERING, ZONE, ACCOUNT).withDataDiskSizesGiB(Arrays.asList(100L))).getVerdict());
    }

    @Test
    public void verdictNeverContainsHostNames() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        List<PlacementVerdict> verdicts = new ArrayList<>();
        verdicts.add(start());
        full(HOST_A);
        verdicts.add(start());
        PlacementVerdict move = verdicts.get(1);
        full(HOST_B);
        full(HOST_C);
        verdicts.add(start());
        List<String> texts = new ArrayList<>();
        for (PlacementVerdict verdict : verdicts) {
            texts.add(verdict.describe());
            texts.add(String.valueOf(verdict.getReason()));
            texts.add(String.valueOf(verdict.getToken()));
            PlacementResponse response = new PlacementResponse(verdict);
            texts.add(String.valueOf(response.getVerdict()) + response.getReason() + response.getPlacementToken());
            for (PlacementVolumeResponse volume : response.getVolumes()) {
                texts.add(volume.getId() + volume.getName());
            }
        }
        freeCores.put(HOST_B, 16);
        texts.add(assertThrows(VolumeMoveRequiredException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), false, null)).getMessage());
        texts.add(assertThrows(VolumeMoveRequiredException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, "1-00")).getMessage());
        freeCores.put(HOST_B, 0);
        texts.add(assertThrows(InsufficientServerCapacityException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, move.getToken()))
                .getMessage());
        for (String text : texts) {
            for (HostVO host : hosts.values()) {
                assertFalse(text, text.contains(host.getName()));
            }
            for (StoragePoolVO pool : pools.values()) {
                assertFalse(text, text.contains(pool.getName()));
            }
        }
        assertEquals(PlacementVerdict.Verdict.move, move.getVerdict());
        assertTrue("the approval reveals its expiry and an opaque code only", move.getToken().matches(NOW + 900 + "-[0-9a-f]{64}"));
    }

    @Test
    public void checkAndAdmissionAgreeAtBoundary() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        hosts.remove(HOST_B);
        hosts.remove(HOST_C);
        // CPU cores: 4 vCPUs take 2 whole cores
        freeCores.put(HOST_A, 2);
        assertAgrees(PlacementVerdict.Verdict.here, null);
        freeCores.put(HOST_A, 1);
        assertAgrees(PlacementVerdict.Verdict.none, PlacementServiceImpl.REASON_CPU_POOL);
        freeCores.put(HOST_A, 2);
        // memory: 8 GiB
        freeMemory.put(HOST_A, 8 * GIB);
        assertAgrees(PlacementVerdict.Verdict.here, null);
        freeMemory.put(HOST_A, 8 * GIB - 1);
        assertAgrees(PlacementVerdict.Verdict.none, PlacementServiceImpl.REASON_MEMORY);
        freeMemory.put(HOST_A, 8 * GIB);
        // storage: a data disk not created yet asks its 30 GiB of the local pool
        VolumeVO data = volume(202, Volume.Type.DATADISK, HOST_A, 30);
        data.setState(Volume.State.Allocated);
        data.setPoolId(null);
        freePoolBytes.put(11L, 30 * GIB);
        assertAgrees(PlacementVerdict.Verdict.here, null);
        freePoolBytes.put(11L, 30 * GIB - 1);
        assertAgrees(PlacementVerdict.Verdict.none, PlacementServiceImpl.REASON_LOCAL_STORAGE);
        freePoolBytes.put(11L, 30 * GIB);
        // a GPU group
        when(offering.getVgpuProfileId()).thenReturn(9L);
        when(offering.getGpuCount()).thenReturn(1);
        freeGroups.put(HOST_A, 1);
        assertAgrees(PlacementVerdict.Verdict.here, null);
        freeGroups.put(HOST_A, 0);
        assertAgrees(PlacementVerdict.Verdict.none, "gpu group unknown x1");
    }

    /** The verdict for the Instance's host is here exactly when the predicates that admit it at its start admit it. */
    private void assertAgrees(PlacementVerdict.Verdict expected, String reason) {
        HostVO host = hosts.get(HOST_A);
        boolean compute = capacityManager.checkIfHostHasCpuCapabilityAndCapacity(host, offering, true).second()
                && (!CapacityManager.isHostCapacityExempt(offering) || resourceManager.isGPUDeviceAvailable(offering, host, VM));
        List<Pair<Volume, DiskProfile>> disks = new ArrayList<>();
        for (VolumeVO volume : volumes.values()) {
            disks.add(new Pair<>(volume, new DiskProfile(volume, mock(DiskOfferingVO.class), HypervisorType.KVM)));
        }
        boolean storage = storageManager.storagePoolHasEnoughSpace(disks, pools.get(HOST_A), CLUSTER);
        PlacementVerdict verdict = start();
        assertEquals(expected, verdict.getVerdict());
        assertEquals(expected == PlacementVerdict.Verdict.here, compute && storage);
        assertEquals(reason, verdict.getReason());
    }

    @Test
    public void hostRankingPrefersMostLocalBytes() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_B, 30);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.move, verdict.getVerdict());
        assertEquals("the host holding the 30 GiB disk takes the 10 GiB one", Long.valueOf(HOST_B), verdict.getDestinationHostId());
        assertEquals(Collections.singletonList(201L), verdict.getVolumeIds());
        assertEquals(Long.valueOf(12L), verdict.getDestinationPoolId());
        volumes.get(201L).setSize(40 * GIB);
        assertEquals(Long.valueOf(HOST_A), start().getDestinationHostId());
    }

    @Test
    public void hostRankingTiesGoToTheAllocatorOrder() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        LinkedHashMap<Long, HostVO> reordered = new LinkedHashMap<>();
        reordered.put(HOST_C, hosts.get(HOST_C));
        reordered.put(HOST_B, hosts.get(HOST_B));
        reordered.put(HOST_A, hosts.get(HOST_A));
        hosts.clear();
        hosts.putAll(reordered);

        assertEquals("ties go to the allocator's order", Long.valueOf(HOST_C), start().getDestinationHostId());
    }

    @Test
    public void startWithFlagMigratesRootAndDataToChosenHost() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        full(HOST_A);
        PlacementVerdict checked = start();

        PlacementVerdict approved = service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, checked.getToken());

        assertEquals(Arrays.asList(201L, 202L), approved.getVolumeIds());
        assertEquals(checked.getDestinationHostId(), approved.getDestinationHostId());
        assertEquals(checked.getDestinationPoolId(), approved.getDestinationPoolId());
    }

    @Test
    public void startWithoutFlagThrowsMoveRequiredWhenOnlyOtherHostFits() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        assertNull("no move is needed while the Instance's host fits", service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), false, null));
        full(HOST_A);

        VolumeMoveRequiredException e = assertThrows(VolumeMoveRequiredException.class,
                () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), false, null));

        assertEquals(PlacementVerdict.Verdict.move, e.getVerdict().getVerdict());
        assertEquals(Collections.singletonList(201L), e.getVerdict().getVolumeIds());
        assertTrue(e.getMessage(), e.getMessage().contains("ROOT-100"));
    }

    @Test
    public void cliStartWithFlagWithoutTokenRefused() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);

        VolumeMoveRequiredException e = assertThrows(VolumeMoveRequiredException.class,
                () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, null));

        assertEquals(PlacementVerdict.Verdict.move, e.getVerdict().getVerdict());
        assertNotNull("the exception carries the new verdict to approve", e.getVerdict().getToken());
    }

    @Test
    public void startWithFlagButStaleTokenRefused() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        full(HOST_A);
        String token = start().getToken();
        volumes.get(202L).setPoolId(13L);

        VolumeMoveRequiredException e = assertThrows(VolumeMoveRequiredException.class,
                () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, token));

        assertEquals(PlacementVerdict.Verdict.move, e.getVerdict().getVerdict());
        assertNotEquals(token, e.getVerdict().getToken());
    }

    @Test
    public void startWithFlagWhenDestinationFillsLeavesVolumesOnOnePool() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        full(HOST_A);
        hosts.remove(HOST_C);
        PlacementVerdict checked = start();
        assertEquals(Long.valueOf(HOST_B), checked.getDestinationHostId());
        // B's pool still takes either disk, but not both
        freePoolBytes.put(12L, 55 * GIB);

        assertThrows(InsufficientServerCapacityException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, checked.getToken()));

        assertEquals(PlacementVerdict.Verdict.none, start().getVerdict());
        assertEquals(PlacementServiceImpl.REASON_LOCAL_STORAGE, start().getReason());
        assertTrue(volumes.values().stream().allMatch(v -> v.getPoolId() == 11L));
    }

    @Test
    public void tokenBindsDestinationVolumesVmIdAndExpiry() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        hosts.remove(HOST_C);
        PlacementVerdict checked = start();
        String token = checked.getToken();
        PlacementServiceImpl.Candidate onB = candidate(HOST_B, 201L);
        long expiry = PlacementServiceImpl.expiryOf(token);

        assertEquals(NOW + 900, expiry);
        assertTrue(service.tokenMatches(token, onB, VM, expiry));
        assertFalse("another destination", service.tokenMatches(token, candidate(HOST_C, 201L), VM, expiry));
        assertFalse("another Instance", service.tokenMatches(token, onB, 101L, expiry));
        assertFalse("no Instance", service.tokenMatches(token, onB, null, expiry));
        assertFalse("another expiry", service.tokenMatches(token, onB, VM, expiry + 1));
        volumes.get(201L).setSize(11 * GIB);
        assertFalse("another size", service.tokenMatches(token, candidate(HOST_B, 201L), VM, expiry));
        volumes.get(201L).setSize(10 * GIB);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        assertFalse("other volumes", service.tokenMatches(token, candidate(HOST_B, 201L, 202L), VM, expiry));
        String forged = expiry + "-" + Hex.encodeHexString(MessageDigest.getInstance("SHA-256")
                .digest(("host=2\ninstance=100\nvolumes=201:11:" + 10 * GIB + "\nexpires=" + expiry).getBytes(StandardCharsets.UTF_8)));
        assertFalse("a hash anyone can compute is no approval", service.tokenMatches(forged, onB, VM, expiry));
        when(keysManager.getHashKey()).thenReturn("another-secret");
        assertFalse("the approval is keyed by the servers' secret", service.tokenMatches(token, onB, VM, expiry));
    }

    private PlacementServiceImpl.Candidate candidate(long hostId, Long... volumeIds) {
        List<VolumeVO> moved = Arrays.stream(volumeIds).map(volumes::get).collect(Collectors.toList());
        return new PlacementServiceImpl.Candidate(hosts.getOrDefault(hostId, host(hostId)), pools.get(hostId), moved, 0);
    }

    @Test
    public void expiredTokenRefused() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        String token = start().getToken();
        doReturn(NOW + 900).when(service).nowSeconds();
        assertNotNull(service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, token));

        doReturn(NOW + 901).when(service).nowSeconds();

        assertThrows(VolumeMoveRequiredException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, token));
    }

    @Test
    public void tokenLifetimeIsASetting() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        assertEquals("placement.token.expiry.seconds", PlacementService.PlacementTokenExpirySeconds.key());
        assertEquals("900", PlacementService.PlacementTokenExpirySeconds.defaultValue());
        assertTrue(PlacementService.PlacementTokenExpirySeconds.isDynamic());
        assertEquals(ConfigKey.Scope.Global, PlacementService.PlacementTokenExpirySeconds.getScopes().get(0));
        assertTrue(Arrays.asList(service.getConfigKeys()).contains(PlacementService.PlacementTokenExpirySeconds));
        String issuedBefore = start().getToken();

        setting(PlacementService.PlacementTokenExpirySeconds, ConfigKey.Scope.Global, null, "60");
        String issuedAfter = start().getToken();

        assertEquals(Long.valueOf(NOW + 900), PlacementServiceImpl.expiryOf(issuedBefore));
        assertEquals(Long.valueOf(NOW + 60), PlacementServiceImpl.expiryOf(issuedAfter));
        doReturn(NOW + 61).when(service).nowSeconds();
        assertThrows(VolumeMoveRequiredException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, issuedAfter));
        assertNotNull("a change applies to the next approval only", service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, issuedBefore));
    }

    @Test
    public void moveRejectsPrimaryOnlySnapshots() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        doThrow(new CloudRuntimeException("snapshots on primary only")).when(snapshotHelper).checkKvmVolumeSnapshotsOnlyInPrimaryStorage(volumes.get(201L),
                HypervisorType.KVM);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_PRIMARY_SNAPSHOTS, verdict.getReason());
    }

    @Test
    public void moveRejectsVmSnapshots() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        when(vmSnapshotDao.findByVm(VM)).thenReturn(Collections.singletonList(mock(VMSnapshotVO.class)));

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_INSTANCE_SNAPSHOTS, verdict.getReason());
    }

    @Test
    public void moveRejectsEncryptedVolume() {
        volume(201, Volume.Type.ROOT, HOST_A, 10).setPassphraseId(3L);
        full(HOST_A);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_ENCRYPTED_VOLUME, verdict.getReason());
    }

    @Test
    public void moveVerdictNoneWhenStorageQuotaShort() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        full(HOST_A);
        remainingStorageQuota = 60 * GIB;
        assertEquals(PlacementVerdict.Verdict.move, start().getVerdict());

        remainingStorageQuota = 60 * GIB - 1;
        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_STORAGE_QUOTA, verdict.getReason());
    }

    @Test
    public void moveVerdictNoneWhenVolumeCountShort() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        volume(202, Volume.Type.DATADISK, HOST_A, 50);
        full(HOST_A);
        volumeCountShort = true;

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_STORAGE_QUOTA, verdict.getReason());
        verify(resourceLimitService, atLeastOnce()).checkResourceLimit(owner, ResourceType.volume, 2L);
    }

    @Test
    public void moveVerdictNeedsNoPreviousCopyQuotaWhenKeepSourceFalse() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        remainingStorageQuota = 0;
        volumeCountShort = true;
        assertEquals(PlacementVerdict.Verdict.none, start().getVerdict());

        setting(VolumeOrchestrationService.VolumeMoveKeepSource, ConfigKey.Scope.Domain, DOMAIN, "false");
        clearInvocations(resourceLimitService);
        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.move, verdict.getVerdict());
        assertFalse(verdict.isPreviousCopyKept());
        verify(resourceLimitService, never()).checkResourceLimit(any(Account.class), eq(ResourceType.volume), anyLong());
        verify(resourceLimitService, never()).getRemainingStorageQuota(any(Account.class));
    }

    @Test
    public void deployFromVolumeNeedsApprovalToMove() throws Exception {
        VolumeVO kept = volume(201, Volume.Type.DATADISK, HOST_A, 10);
        kept.setInstanceId(null);
        kept.setTemplateId(TEMPLATE);
        full(HOST_A);

        PlacementVerdict checked = service.check(PlacementRequest.deployFromVolume(201L, OFFERING, ACCOUNT));

        assertEquals(PlacementVerdict.Verdict.move, checked.getVerdict());
        assertEquals(Collections.singletonList(201L), checked.getVolumeIds());
        assertThrows(VolumeMoveRequiredException.class, () -> service.approvedMove(PlacementRequest.deployFromVolume(201L, OFFERING, ACCOUNT), false, null));
        assertNotNull(service.approvedMove(PlacementRequest.deployFromVolume(201L, OFFERING, ACCOUNT), true, checked.getToken()));
        // the Instance created from the volume starts with the approval, which binds no Instance
        kept.setInstanceId(VM);
        assertNotNull(service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT).approvedBeforeTheInstanceExisted(), true, checked.getToken()));
        assertThrows(VolumeMoveRequiredException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, checked.getToken()));
    }

    @Test
    public void checkPlacementAcceptsOnlyTheFourCombinations() {
        Account caller = owner;
        VolumeVO detached = volume(201, Volume.Type.DATADISK, HOST_A, 10);
        detached.setInstanceId(null);
        detached.setTemplateId(TEMPLATE);
        DataCenterVO zone = mock(DataCenterVO.class);
        when(zone.getId()).thenReturn(ZONE);
        when(dataCenterDao.findById(ZONE)).thenReturn(zone);

        assertEquals(PlacementRequest.Kind.START, service.requestOf(cmd(VM, null, null, null, null), caller).getKind());
        assertEquals(PlacementRequest.Kind.START, service.requestOf(cmd(VM, null, null, OFFERING, null), caller).getKind());
        assertEquals(PlacementRequest.Kind.ATTACH, service.requestOf(cmd(VM, 201L, null, null, null), caller).getKind());
        assertEquals(PlacementRequest.Kind.DEPLOY_FROM_VOLUME, service.requestOf(cmd(null, 201L, null, OFFERING, null), caller).getKind());
        assertEquals(PlacementRequest.Kind.DEPLOY, service.requestOf(cmd(null, null, TEMPLATE, OFFERING, ZONE), caller).getKind());

        Object[][] refused = {
            {null, null, null, null, null},
            {null, 201L, null, null, null},
            {null, null, TEMPLATE, null, ZONE},
            {null, null, null, OFFERING, ZONE},
            {VM, 201L, null, OFFERING, null},
            {VM, null, TEMPLATE, OFFERING, null},
            {null, 201L, TEMPLATE, OFFERING, null},
            {VM, 201L, TEMPLATE, null, null},
        };
        for (Object[] combination : refused) {
            assertThrows(Arrays.toString(combination), InvalidParameterValueException.class,
                    () -> service.requestOf(cmd((Long)combination[0], (Long)combination[1], (Long)combination[2], (Long)combination[3], (Long)combination[4]), caller));
        }
        assertThrows("a new Instance needs its zone", InvalidParameterValueException.class, () -> service.requestOf(cmd(null, null, TEMPLATE, OFFERING, null), caller));
        ReflectionTestUtils.setField(vm, "state", VirtualMachine.State.Running);
        assertThrows("a running Instance's placement is not a start", InvalidParameterValueException.class,
                () -> service.requestOf(cmd(VM, null, null, null, null), caller));
        assertEquals(PlacementRequest.Kind.ATTACH, service.requestOf(cmd(VM, 201L, null, null, null), caller).getKind());
        detached.setInstanceId(VM);
        assertThrows("an attached volume", InvalidParameterValueException.class, () -> service.requestOf(cmd(VM, 201L, null, null, null), caller));
    }

    private CheckPlacementCmd cmd(Long vmId, Long volumeId, Long templateId, Long offeringId, Long zoneId, Long snapshotId) {
        CheckPlacementCmd cmd = cmd(vmId, volumeId, templateId, offeringId, zoneId);
        ReflectionTestUtils.setField(cmd, "snapshotId", snapshotId);
        return cmd;
    }

    private CheckPlacementCmd cmd(Long vmId, Long volumeId, Long templateId, Long offeringId, Long zoneId) {
        CheckPlacementCmd cmd = new CheckPlacementCmd();
        ReflectionTestUtils.setField(cmd, "virtualMachineId", vmId);
        ReflectionTestUtils.setField(cmd, "volumeId", volumeId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "serviceOfferingId", offeringId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);
        return cmd;
    }

    private static final long SNAPSHOT = 70L;
    private static final long SOURCE = 301L;

    /** A snapshot of the ROOT volume of an Instance created from the template, the volume being of the size. */
    private SnapshotVO snapshotOfARoot(Snapshot.State state, long sizeGiB) {
        VolumeVO source = new VolumeVO(Volume.Type.ROOT, "Web-1-ROOT", ZONE, DOMAIN, ACCOUNT, DISK_OFFERING, Storage.ProvisioningType.THIN, sizeGiB * GIB,
                null, null, null);
        ReflectionTestUtils.setField(source, "id", SOURCE);
        source.setTemplateId(TEMPLATE);
        when(volumeDao.findByIdIncludingRemoved(SOURCE)).thenReturn(source);
        SnapshotVO snapshot = new SnapshotVO(ZONE, ACCOUNT, DOMAIN, SOURCE, DISK_OFFERING, "Web-1-ROOT-snapshot-0", (short) 0, "MANUAL", sizeGiB * GIB,
                null, null, HypervisorType.KVM, null);
        ReflectionTestUtils.setField(snapshot, "id", SNAPSHOT);
        snapshot.setState(state);
        when(snapshotDao.findById(SNAPSHOT)).thenReturn(snapshot);
        when(snapshotDataFactory.getSnapshots(SNAPSHOT, ZONE)).thenReturn(Collections.singletonList(mock(SnapshotInfo.class)));
        return snapshot;
    }

    @Test
    public void checkPlacementTakesASnapshotWithAServiceOffering() {
        SnapshotVO snapshot = snapshotOfARoot(Snapshot.State.BackedUp, 20);

        PlacementRequest request = service.requestOf(cmd(null, null, null, OFFERING, null, SNAPSHOT), owner);

        assertEquals(PlacementRequest.Kind.DEPLOY_FROM_SNAPSHOT, request.getKind());
        assertEquals(Long.valueOf(SNAPSHOT), request.getSnapshotId());
        assertEquals(Long.valueOf(OFFERING), request.getServiceOfferingId());
        assertEquals("the snapshot's zone by default", Long.valueOf(ZONE), request.getZoneId());
        assertEquals("the caller's new Instance", ACCOUNT, request.getOwnerId());
        verify(accountManager).checkAccess(owner, null, true, snapshot);

        CheckPlacementCmd withDataDisks = cmd(null, null, null, OFFERING, ZONE, SNAPSHOT);
        ReflectionTestUtils.setField(withDataDisks, "dataDiskSizes", Arrays.asList(10L, 20L));
        assertEquals(Arrays.asList(10L, 20L), service.requestOf(withDataDisks, owner).getDataDiskSizesGiB());

        DataCenterVO other = mock(DataCenterVO.class);
        when(other.getId()).thenReturn(2L);
        when(dataCenterDao.findById(2L)).thenReturn(other);
        assertThrows("a zone that does not hold the snapshot", InvalidParameterValueException.class,
                () -> service.requestOf(cmd(null, null, null, OFFERING, 2L, SNAPSHOT), owner));
        when(snapshotDataFactory.getSnapshots(SNAPSHOT, 2L)).thenReturn(Collections.singletonList(mock(SnapshotInfo.class)));
        assertEquals("a zone the snapshot was copied to", Long.valueOf(2L), service.requestOf(cmd(null, null, null, OFFERING, 2L, SNAPSHOT), owner).getZoneId());
    }

    @Test
    public void aSnapshotTakesNoOtherResourceAndNoRootDiskSize() {
        snapshotOfARoot(Snapshot.State.BackedUp, 20);
        VolumeVO detached = volume(201, Volume.Type.DATADISK, HOST_A, 10);
        detached.setInstanceId(null);
        detached.setTemplateId(TEMPLATE);

        Object[][] refused = {
            {null, null, null, null, null},
            {VM, null, null, null, null},
            {VM, null, null, OFFERING, null},
            {null, 201L, null, OFFERING, null},
            {null, null, TEMPLATE, OFFERING, ZONE},
            {VM, 201L, null, null, null},
        };
        for (Object[] combination : refused) {
            InvalidParameterValueException e = assertThrows(Arrays.toString(combination), InvalidParameterValueException.class, () -> service.requestOf(
                    cmd((Long) combination[0], (Long) combination[1], (Long) combination[2], (Long) combination[3], (Long) combination[4], SNAPSHOT), owner));
            assertTrue(e.getMessage(), e.getMessage().contains("snapshotid and serviceofferingid"));
        }
        CheckPlacementCmd withRootDiskSize = cmd(null, null, null, OFFERING, null, SNAPSHOT);
        ReflectionTestUtils.setField(withRootDiskSize, "rootDiskSize", 50L);
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> service.requestOf(withRootDiskSize, owner));
        assertTrue(e.getMessage(), e.getMessage().contains("rootdisksize"));
    }

    @Test
    public void aSnapshotThatCannotBootAnInstanceIsRefused() {
        SnapshotVO snapshot = snapshotOfARoot(Snapshot.State.BackingUp, 20);
        CheckPlacementCmd check = cmd(null, null, null, OFFERING, null, SNAPSHOT);
        String notFromATemplate = String.format("Snapshot %s is not of a disk made from a template and cannot boot an Instance", snapshot.getUuid());

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> service.requestOf(check, owner));
        assertTrue(e.getMessage(), e.getMessage().contains(snapshot.getUuid()) && e.getMessage().contains("BackingUp"));

        snapshot.setState(Snapshot.State.BackedUp);
        VolumeVO source = volumeDao.findByIdIncludingRemoved(SOURCE);
        source.setTemplateId(null);
        assertEquals("a data disk not made from a template", notFromATemplate,
                assertThrows(InvalidParameterValueException.class, () -> service.requestOf(check, owner)).getMessage());
        assertEquals(notFromATemplate, assertThrows(InvalidParameterValueException.class,
                () -> service.check(PlacementRequest.deployFromSnapshot(SNAPSHOT, OFFERING, ZONE, ACCOUNT))).getMessage());
        when(volumeDao.findByIdIncludingRemoved(SOURCE)).thenReturn(null);
        assertEquals("a volume whose row is gone tells no template", notFromATemplate,
                assertThrows(InvalidParameterValueException.class, () -> service.requestOf(check, owner)).getMessage());

        source.setTemplateId(TEMPLATE);
        ReflectionTestUtils.setField(source, "removed", new Date());
        when(volumeDao.findByIdIncludingRemoved(SOURCE)).thenReturn(source);
        assertEquals("the volume of the snapshot may be removed", PlacementRequest.Kind.DEPLOY_FROM_SNAPSHOT, service.requestOf(check, owner).getKind());

        when(snapshotDao.findById(SNAPSHOT)).thenReturn(null);
        assertThrows("no such snapshot", InvalidParameterValueException.class, () -> service.requestOf(check, owner));

        when(snapshotDao.findById(SNAPSHOT)).thenReturn(snapshot);
        doThrow(new PermissionDeniedException("another account's snapshot")).when(accountManager).checkAccess(owner, null, true, snapshot);
        assertThrows(PermissionDeniedException.class, () -> service.requestOf(check, owner));
    }

    @Test
    public void anInstanceFromASnapshotIsPlacedLikeOneFromATemplateWithTheRootOfTheSnapshotsVolume() throws Exception {
        snapshotOfARoot(Snapshot.State.BackedUp, 300);
        PlacementRequest request = PlacementRequest.deployFromSnapshot(SNAPSHOT, OFFERING, ZONE, ACCOUNT);

        PlacementVerdict verdict = service.check(request);

        assertEquals(PlacementVerdict.Verdict.anyhost, verdict.getVerdict());
        assertNull(verdict.getToken());
        assertTrue(verdict.getVolumeIds().isEmpty());
        verify(resourceLimitService).checkWithinQuota(eq(owner), eq(offering), any());

        for (long id : new long[] {HOST_A, HOST_B, HOST_C}) {
            freePoolBytes.put(id + 10, 299 * GIB);
        }
        assertEquals("no local pool takes the root of the snapshot's volume", PlacementVerdict.Verdict.none, service.check(request).getVerdict());

        for (long id : new long[] {HOST_A, HOST_B, HOST_C}) {
            freePoolBytes.put(id + 10, 1000 * GIB);
        }
        remainingStorageQuota = 299 * GIB;
        PlacementVerdict shortOfQuota = service.check(request);
        assertEquals(PlacementVerdict.Verdict.none, shortOfQuota.getVerdict());
        assertEquals("the root counts against the storage quota", "storage quota", shortOfQuota.getReason());
        remainingStorageQuota = 300 * GIB;
        assertEquals(PlacementVerdict.Verdict.anyhost, service.check(request).getVerdict());
        assertEquals("data disks count too", "storage quota", service.check(PlacementRequest.deployFromSnapshot(SNAPSHOT, OFFERING, ZONE, ACCOUNT)
                .withDataDiskSizesGiB(Arrays.asList(1L))).getReason());
    }

    @Test
    public void quotaRefusesAnInstanceFromASnapshotAsItRefusesOneFromATemplate() throws Exception {
        snapshotOfARoot(Snapshot.State.BackedUp, 20);
        doThrow(new ResourceAllocationException("quota expired or insufficient", ResourceType.gpu)).when(resourceLimitService)
                .checkWithinQuota(eq(owner), eq(offering), any());

        PlacementVerdict verdict = service.check(PlacementRequest.deployFromSnapshot(SNAPSHOT, OFFERING, ZONE, ACCOUNT));

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals("quota", verdict.getReason());
    }

    @Test
    public void updateHostMoveRateStoresHostDetail() {
        UpdateHostMoveRateCmd cmd = new UpdateHostMoveRateCmd();
        ReflectionTestUtils.setField(cmd, "hostId", HOST_B);
        ReflectionTestUtils.setField(cmd, "mbps", 400L);

        service.updateHostMoveRate(cmd);

        Map<String, String> stored = new HashMap<>();
        stored.put("move.mbps", "400");
        verify(hostDetailsDao).persist(HOST_B, stored);
        DetailVO detail = new DetailVO(HOST_B, "move.mbps", "400");
        ReflectionTestUtils.setField(detail, "id", 77L);
        when(hostDetailsDao.findDetail(HOST_B, "move.mbps")).thenReturn(detail);
        ReflectionTestUtils.setField(cmd, "mbps", 0L);
        service.updateHostMoveRate(cmd);
        verify(hostDetailsDao).remove(77L);
        ReflectionTestUtils.setField(cmd, "mbps", -1L);
        assertThrows(InvalidParameterValueException.class, () -> service.updateHostMoveRate(cmd));
        assertTrue(Arrays.asList(service.getConfigKeys()).contains(PlacementService.VolumeMoveEstimateMbps));
        assertEquals("800", PlacementService.VolumeMoveEstimateMbps.defaultValue());
        assertTrue(PlacementService.VolumeMoveEstimateMbps.isDynamic());
        assertTrue(service.getCommands().contains(UpdateHostMoveRateCmd.class));
        assertTrue(service.getCommands().contains(CheckPlacementCmd.class));
    }

    @Test
    public void verdictHereOnAnyHostTheLocalPoolIsAttachedTo() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        when(storagePoolHostDao.listByPoolId(11L)).thenReturn(Arrays.asList(new StoragePoolHostVO(11L, HOST_A, "/var/lib/libvirt/images"),
                new StoragePoolHostVO(11L, HOST_B, "/var/lib/libvirt/images")));
        full(HOST_A);

        PlacementVerdict verdict = start();

        assertEquals("a start on any host the pool is attached to moves nothing", PlacementVerdict.Verdict.here, verdict.getVerdict());
        assertNull(service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), false, null));
        full(HOST_B);
        assertEquals("a volume is moved only from a pool on exactly one host", PlacementServiceImpl.REASON_LOCAL_STORAGE, start().getReason());
    }

    @Test
    public void moveRefusedWhileTheVolumesHostIsNotUp() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        when(hosts.get(HOST_A).getStatus()).thenReturn(Status.Disconnected);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_VOLUMES_UNAVAILABLE, verdict.getReason());
        assertNull(verdict.getToken());
        assertThrows(InsufficientServerCapacityException.class, () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, "1-00"));
    }

    @Test
    public void moveRefusedWhileTheVolumesHostIsInAnyMaintenanceState() throws Exception {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        full(HOST_A);
        PlacementVerdict approvable = start();
        assertEquals(PlacementVerdict.Verdict.move, approvable.getVerdict());

        for (ResourceState state : Arrays.asList(ResourceState.PrepareForMaintenance, ResourceState.ErrorInPrepareForMaintenance, ResourceState.Maintenance,
                ResourceState.ErrorInMaintenance)) {
            when(hosts.get(HOST_A).getResourceState()).thenReturn(state);

            PlacementVerdict verdict = start();

            assertEquals(state.toString(), PlacementVerdict.Verdict.none, verdict.getVerdict());
            assertEquals(state.toString(), PlacementServiceImpl.REASON_VOLUMES_UNAVAILABLE, verdict.getReason());
            assertNull(verdict.getToken());
            InsufficientServerCapacityException refused = assertThrows(InsufficientServerCapacityException.class,
                    () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, approvable.getToken()));
            assertTrue(refused.getMessage(), refused.getMessage().contains(PlacementServiceImpl.REASON_VOLUMES_UNAVAILABLE));
        }

        when(hosts.get(HOST_A).getResourceState()).thenReturn(ResourceState.Disabled);
        assertEquals("a disabled host still serves its volumes", PlacementVerdict.Verdict.move, start().getVerdict());
    }

    @Test
    public void sharedDisksOfANewInstanceTakeAPoolTogether() {
        when(diskOfferingDao.findById(DISK_OFFERING).isUseLocalStorage()).thenReturn(false);
        StoragePoolVO shared = mock(StoragePoolVO.class);
        when(shared.getId()).thenReturn(50L);
        when(shared.getScope()).thenReturn(ScopeType.ZONE);
        freePoolBytes.put(50L, 30 * GIB);
        when(deploymentPlanningManager.listPoolsForDisk(any(DiskProfile.class), any(VirtualMachineProfile.class), any(DeploymentPlan.class))).thenAnswer(i ->
                freePoolBytes.get(50L) >= ((DiskProfile)i.getArgument(0)).getSize() ? Collections.singletonList(shared) : Collections.emptyList());
        PlacementRequest request = PlacementRequest.deploy(TEMPLATE, OFFERING, ZONE, ACCOUNT).withDataDiskSizesGiB(Arrays.asList(20L, 20L));

        assertEquals("each disk fits the pool alone, not both", PlacementVerdict.Verdict.none, service.check(request).getVerdict());
        freePoolBytes.put(50L, 40 * GIB);
        assertEquals(PlacementVerdict.Verdict.anyhost, service.check(request).getVerdict());
    }

    @Test
    public void deployFromAVolumeWithoutTemplateIsRefused() {
        VolumeVO kept = volume(201, Volume.Type.DATADISK, HOST_A, 10);
        kept.setInstanceId(null);

        assertThrows(InvalidParameterValueException.class, () -> service.check(PlacementRequest.deployFromVolume(201L, OFFERING, ACCOUNT)));
        assertThrows(InvalidParameterValueException.class, () -> service.check(PlacementRequest.deployFromVolume(299L, OFFERING, ACCOUNT)));
    }

    @Test
    public void attachChecksTheCallerMayUseTheVolumeWithTheInstance() {
        VolumeVO detached = volume(201, Volume.Type.DATADISK, HOST_A, 10);
        detached.setInstanceId(null);
        doThrow(new PermissionDeniedException("the volume and the Instance belong to different owners")).when(accountManager)
                .checkAccess(owner, null, true, detached, vm);

        assertThrows(PermissionDeniedException.class, () -> service.requestOf(cmd(VM, 201L, null, null, null), owner));
    }

    @Test
    public void updateHostMoveRateIsAnEventOnTheHost() throws Exception {
        ActionEvent event = PlacementServiceImpl.class.getMethod("updateHostMoveRate", UpdateHostMoveRateCmd.class).getAnnotation(ActionEvent.class);

        assertNotNull(event);
        assertEquals(EventTypes.EVENT_HOST_MOVE_RATE_UPDATE, event.eventType());
        assertEquals(Host.class, EventTypes.getEntityClassForEvent(EventTypes.EVENT_HOST_MOVE_RATE_UPDATE));
    }

    @Test
    public void verdictWhenAVolumesPoolIsGone() {
        volume(201, Volume.Type.ROOT, HOST_A, 10).setPoolId(99L);

        PlacementVerdict verdict = start();

        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals(PlacementServiceImpl.REASON_LOCAL_STORAGE, verdict.getReason());
    }

    @Test
    public void approvalDoesNotApplyWhenNoHostHasRoom() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        for (long id : new long[] {HOST_A, HOST_B, HOST_C}) {
            full(id);
        }

        InsufficientCapacityException e = assertThrows(InsufficientServerCapacityException.class,
                () -> service.approvedMove(PlacementRequest.start(VM, null, ACCOUNT), true, null));

        assertTrue(e.getMessage(), e.getMessage().endsWith("not possible now: " + PlacementServiceImpl.REASON_CPU_POOL));
    }

    private PlacementCapacityResponse capacity() {
        return service.capacityOf(ZONE, null, null, owner);
    }

    private PlacementCapacityResponse capacityOfVm() {
        return service.capacityOf(ZONE, VM, null, owner);
    }

    @Test
    public void maximaAreSingleHostMaxNotSums() {
        freeCores.put(HOST_A, 4);
        freeCores.put(HOST_B, 3);
        freeMemory.put(HOST_A, 100 * GIB);
        freeMemory.put(HOST_B, 60 * GIB);
        freePoolBytes.put(HOST_A + 10, 300 * GIB);
        freePoolBytes.put(HOST_B + 10, 200 * GIB);
        unusableHosts.add(HOST_C);

        PlacementCapacityResponse capacity = capacity();

        assertEquals("the larger host's 4 cores, not the 7 of both", 8, (long)capacity.getMaxVcpu());
        assertEquals(100 * 1024, (long)capacity.getMaxMemory());
        assertEquals(300, (long)capacity.getMaxDisk());
        assertNull("without an Instance there is no host of its own", capacity.getThisHost());
    }

    @Test
    public void maxvcpuIsTwiceLargestFreeCores() {
        freeCores.put(HOST_A, 5);
        freeCores.put(HOST_B, 9);
        freeCores.put(HOST_C, 20);
        unusableHosts.add(HOST_C);

        assertEquals("a host planning does not offer does not count", 18, (long)capacity().getMaxVcpu());

        unusableHosts.add(HOST_B);
        assertEquals(10, (long)capacity().getMaxVcpu());
        freeCores.put(HOST_A, 1);
        assertEquals("one core is two vCPUs", 2, (long)capacity().getMaxVcpu());
    }

    @Test
    public void maxvcpuIsASizeTheVcpuStepAllows() {
        unusableHosts.addAll(Arrays.asList(HOST_B, HOST_C));
        freeCores.put(HOST_A, 3);

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "4");
        assertEquals("3 cores are 6 vCPUs, and the largest multiple of 4 is 4", 4, (long)capacity().getMaxVcpu());

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "3");
        freeCores.put(HOST_A, 5);
        assertEquals("5 cores are 10 vCPUs, and the largest multiple of 3 is 9", 9, (long)capacity().getMaxVcpu());

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "1");
        assertEquals(10, (long)capacity().getMaxVcpu());

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "2");
        freeCores.put(HOST_A, 0);
        assertEquals(0, (long)capacity().getMaxVcpu());
    }

    @Test
    public void thisHostVcpuIsASizeTheVcpuStepAllows() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        freeCores.put(HOST_A, 3);

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "4");
        assertEquals("3 cores are 6 vCPUs, and the largest multiple of 4 is 4", 4, (long)capacityOfVm().getThisHost().getFreeVcpu());

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "2");
        assertEquals(6, (long)capacityOfVm().getThisHost().getFreeVcpu());
        freeCores.put(HOST_A, 1);
        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "4");
        assertEquals("less than a step is 0", 0, (long)capacityOfVm().getThisHost().getFreeVcpu());
    }

    @Test
    public void theVcpuStepIsTheInstanceOwnersNotTheCallers() {
        Account admin = mock(Account.class);
        when(admin.getId()).thenReturn(6L);
        when(admin.getDomainId()).thenReturn(DOMAIN + 2);
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        unusableHosts.addAll(Arrays.asList(HOST_B, HOST_C));
        freeCores.put(HOST_A, 3);
        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "4");

        PlacementCapacityResponse forTheInstance = service.capacityOf(ZONE, VM, null, admin);
        PlacementCapacityResponse forTheAdmin = service.capacityOf(ZONE, null, null, admin);

        assertEquals("the owner's domain has a step of 4", 4, (long)forTheInstance.getMaxVcpu());
        assertEquals(4, (long)forTheInstance.getThisHost().getFreeVcpu());
        assertEquals("the admin's own domain has the default step of 2", 6, (long)forTheAdmin.getMaxVcpu());
    }

    @Test
    public void maxMemoryIsLargestFreeMemoryOnOneUsableHost() {
        freeMemory.put(HOST_A, 48 * GIB);
        freeMemory.put(HOST_B, 64 * GIB);
        freeMemory.put(HOST_C, 512 * GIB);
        unusableHosts.add(HOST_C);

        assertEquals("MiB of the larger host, not the 112 GiB of both", 64 * 1024, (long)capacity().getMaxMemory());

        freeMemory.put(HOST_B, 64 * GIB + 1023);
        assertEquals("a part of a MiB is not offered", 64 * 1024, (long)capacity().getMaxMemory());
    }

    @Test
    public void hostsThatCannotTakeAnInstanceOfferNothing() {
        hostsWithoutCapacityRows.add(HOST_A);
        freeCores.put(HOST_B, 0);
        freeMemory.put(HOST_B, 400 * GIB);
        freePoolBytes.put(HOST_B + 10, 900 * GIB);
        freeCores.put(HOST_C, 30);
        freeMemory.put(HOST_C, -5 * GIB);
        freePoolBytes.put(HOST_C + 10, 800 * GIB);
        host(4L);
        freeCores.put(4L, 30);
        freeMemory.put(4L, 0L);
        freePoolBytes.put(14L, 700 * GIB);
        host(5L);
        freeCores.put(5L, 2);
        freeMemory.put(5L, 3 * GIB);
        freePoolBytes.put(15L, 10 * GIB);

        PlacementCapacityResponse capacity = capacity();

        assertEquals("only host 5 takes an Instance: A reports no capacity, B has no free core, C is over-allocated, host 4 has no free memory",
                4, (long)capacity.getMaxVcpu());
        assertEquals(3 * 1024, (long)capacity.getMaxMemory());
        assertEquals(10, (long)capacity.getMaxDisk());
    }

    @Test
    public void maximaMayComeFromDifferentHosts() {
        freeCores.put(HOST_A, 16);
        freeMemory.put(HOST_A, 64 * GIB);
        freePoolBytes.put(HOST_A + 10, 100 * GIB);
        freeCores.put(HOST_B, 4);
        freeMemory.put(HOST_B, 256 * GIB);
        freePoolBytes.put(HOST_B + 10, 200 * GIB);
        freeCores.put(HOST_C, 8);
        freeMemory.put(HOST_C, 128 * GIB);
        freePoolBytes.put(HOST_C + 10, 900 * GIB);

        PlacementCapacityResponse capacity = capacity();

        assertEquals("host A has the most cores", 32, (long)capacity.getMaxVcpu());
        assertEquals("host B has the most memory", 256 * 1024, (long)capacity.getMaxMemory());
        assertEquals("host C has the most local disk", 900, (long)capacity.getMaxDisk());
    }

    @Test
    public void aHostMustTakeTheSmallestInstanceThatTheVcpuStepAllows() {
        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "4");
        freeCores.put(HOST_A, 1);
        freeMemory.put(HOST_A, 400 * GIB);
        freePoolBytes.put(HOST_A + 10, 900 * GIB);
        freeCores.put(HOST_B, 2);
        freeMemory.put(HOST_B, 8 * GIB);
        freePoolBytes.put(HOST_B + 10, 50 * GIB);
        unusableHosts.add(HOST_C);

        PlacementCapacityResponse capacity = capacity();

        assertEquals("a step of 4 vCPUs needs 2 cores, which only host B has", 4, (long)capacity.getMaxVcpu());
        assertEquals(8 * 1024, (long)capacity.getMaxMemory());
        assertEquals(50, (long)capacity.getMaxDisk());

        setting(UserVmManager.VmPoolVcpuStep, ConfigKey.Scope.Domain, DOMAIN, "2");
        capacity = capacity();

        assertEquals("a step of 2 needs one core, which host A has", 4, (long)capacity.getMaxVcpu());
        assertEquals(400 * 1024, (long)capacity.getMaxMemory());
        assertEquals(900, (long)capacity.getMaxDisk());
    }

    @Test
    public void onlyHostsRunningInstancesOnPoolCoresCount() {
        when(hosts.get(HOST_A).getHypervisorType()).thenReturn(HypervisorType.VMware);
        when(hosts.get(HOST_B).getHypervisorType()).thenReturn(HypervisorType.VMware);
        freeCores.put(HOST_C, 3);

        assertEquals(6, (long)capacity().getMaxVcpu());
    }

    @Test
    public void nothingIsOfferedWhenNoHostIsUsable() {
        unusableHosts.addAll(Arrays.asList(HOST_A, HOST_B, HOST_C));

        PlacementCapacityResponse capacity = capacity();

        assertEquals(0, (long)capacity.getMaxVcpu());
        assertEquals(0, (long)capacity.getMaxMemory());
        assertEquals(0, (long)capacity.getMaxDisk());
    }

    @Test
    public void poolExcludesUnits() {
        // host A registers 16 pool cores and an Instance without a vGPU profile holds 4 of them; a vGPU Instance
        // runs on the host's units and is outside the pool's accounting
        long cpuOnlyVm = 900L;
        CapacityDao capacityDao = mock(CapacityDao.class);
        ClusterDetailsDao clusterDetailsDao = mock(ClusterDetailsDao.class);
        Map<String, String> ratios = new HashMap<>();
        ratios.put(VmDetailConstants.CPU_OVER_COMMIT_RATIO, "1.0");
        ratios.put(VmDetailConstants.MEMORY_OVER_COMMIT_RATIO, "1.0");
        when(clusterDetailsDao.findDetails(eq(CLUSTER), anyList())).thenReturn(ratios);
        HostPoolCoreDao hostPoolCoreDao = mock(HostPoolCoreDao.class);
        HostCoreAssignmentDao assignmentDao = mock(HostCoreAssignmentDao.class);
        // host, registered cores, memory GiB in use, memory GiB in total
        long[][] registered = {{HOST_A, 16, 16, 256}, {HOST_B, 8, 0, 128}};
        for (long[] host : registered) {
            long id = host[0];
            CapacityVO cpu = new CapacityVO(id, ZONE, POD, CLUSTER, 0L, 64_000L, Capacity.CAPACITY_TYPE_CPU);
            CapacityVO memory = new CapacityVO(id, ZONE, POD, CLUSTER, host[2] * GIB, host[3] * GIB, Capacity.CAPACITY_TYPE_MEMORY);
            when(capacityDao.findByHostIdType(id, Capacity.CAPACITY_TYPE_CPU)).thenReturn(cpu);
            when(capacityDao.findByHostIdType(id, Capacity.CAPACITY_TYPE_MEMORY)).thenReturn(memory);
            List<HostPoolCoreVO> cores = new ArrayList<>();
            for (int core = 0; core < host[1]; core++) {
                cores.add(new HostPoolCoreVO(id, core, core + 64, 0));
            }
            when(hostPoolCoreDao.listByHostId(id)).thenReturn(cores);
        }
        List<HostCoreAssignmentVO> held = new ArrayList<>();
        for (int core = 0; core < 4; core++) {
            held.add(new HostCoreAssignmentVO(HOST_A, core, cpuOnlyVm));
        }
        when(assignmentDao.listByHostId(HOST_A)).thenReturn(held);
        when(assignmentDao.listByHostId(HOST_B)).thenReturn(new ArrayList<>());
        HostPoolCoreManagerImpl poolCores = new HostPoolCoreManagerImpl();
        ReflectionTestUtils.setField(poolCores, "hostPoolCoreDao", hostPoolCoreDao);
        ReflectionTestUtils.setField(poolCores, "hostCoreAssignmentDao", assignmentDao);
        CapacityManagerImpl real = new CapacityManagerImpl();
        ReflectionTestUtils.setField(real, "_capacityDao", capacityDao);
        ReflectionTestUtils.setField(real, "_clusterDetailsDao", clusterDetailsDao);
        ReflectionTestUtils.setField(real, "_hostDao", hostDao);
        ReflectionTestUtils.setField(real, "_offeringsDao", serviceOfferingDao);
        ReflectionTestUtils.setField(real, "hostPoolCoreManager", poolCores);
        service.capacityManager = real;
        unusableHosts.add(HOST_C);

        PlacementCapacityResponse before = capacity();

        assertEquals("16 registered cores less the 4 held are 12 cores", 24, (long)before.getMaxVcpu());
        assertEquals("host A's 256 GiB less the 16 GiB in use", 240 * 1024, (long)before.getMaxMemory());

        ServiceOfferingVO gpuOffering = mock(ServiceOfferingVO.class);
        when(gpuOffering.getId()).thenReturn(21L);
        when(gpuOffering.getVgpuProfileId()).thenReturn(9L);
        when(gpuOffering.getCpu()).thenReturn(12);
        when(gpuOffering.getRamSize()).thenReturn(98304);
        when(serviceOfferingDao.findById(901L, 21L)).thenReturn(gpuOffering);
        VMInstanceVO gpuVm = mock(VMInstanceVO.class);
        when(gpuVm.getId()).thenReturn(901L);
        when(gpuVm.getHostId()).thenReturn(HOST_A);
        when(gpuVm.getServiceOfferingId()).thenReturn(21L);
        real.allocateVmCapacity(gpuVm, false);

        PlacementCapacityResponse after = capacity();

        verify(capacityDao, never()).lockRow(anyLong(), anyBoolean());
        assertEquals("a vGPU Instance running on host A does not lower the pool", 24, (long)after.getMaxVcpu());
        assertEquals(240 * 1024, (long)after.getMaxMemory());
    }

    private StorageManagerImpl realStorageManager(CapacityManager allocated) {
        StorageManagerImpl real = spy(new StorageManagerImpl());
        ReflectionTestUtils.setField(real, "_storagePoolDao", storagePoolDao);
        ReflectionTestUtils.setField(real, "_capacityMgr", allocated);
        service.storageManager = real;
        return real;
    }

    private void poolSpace(StorageManagerImpl real, CapacityManager allocated, long hostId, long capacityGiB, long usedGiB, long allocatedGiB, String factor) {
        StoragePoolVO pool = pools.get(hostId);
        long poolId = pool.getId();
        when(pool.getStorageProviderName()).thenReturn("DefaultPrimary");
        when(pool.getCapacityBytes()).thenReturn(capacityGiB * GIB);
        when(pool.getUsedBytes()).thenReturn(usedGiB * GIB);
        when(allocated.getAllocatedPoolCapacity(pool, null)).thenReturn(allocatedGiB * GIB);
        doReturn(new BigDecimal(factor)).when(real).getStorageOverProvisioningFactor(poolId);
    }

    @Test
    public void maxDiskAppliesFactorAndAllocatedThreshold() {
        CapacityManager allocated = mock(CapacityManager.class);
        StorageManagerImpl real = realStorageManager(allocated);
        poolSpace(real, allocated, HOST_A, 1000, 100, 600, "2.0");
        poolSpace(real, allocated, HOST_B, 500, 50, 100, "1.0");
        poolSpace(real, allocated, HOST_C, 3000, 100, 2000, "1.0");
        unusableHosts.add(HOST_C);

        assertEquals("host A: 0.85 of 1000 GiB twice over is 1700 GiB, less 600 allocated; host B has 325", 1100, (long)capacity().getMaxDisk());

        unusableHosts.clear();
        unusableHosts.add(HOST_A);
        assertEquals("host C: 0.85 of 3000 GiB, less 2000 allocated; host B has 325", 550, (long)capacity().getMaxDisk());

        unusableHosts.clear();
        assertEquals("all three: host A's 1100 is the largest", 1100, (long)capacity().getMaxDisk());
        setting(CapacityManager.StorageAllocatedCapacityDisableThreshold, ConfigKey.Scope.StoragePool, pools.get(HOST_A).getId(), "0.5");
        assertEquals("host A now has half of 2000 GiB less 600 = 400, so host C's 550 is the largest", 550, (long)capacity().getMaxDisk());
    }

    @Test
    public void maxDiskZeroWhenUsedGateCrossed() {
        CapacityManager allocated = mock(CapacityManager.class);
        StorageManagerImpl real = realStorageManager(allocated);
        poolSpace(real, allocated, HOST_A, 1000, 850, 10, "1.0");
        unusableHosts.addAll(Arrays.asList(HOST_B, HOST_C));

        assertEquals("the used share has reached 0.85, whatever is unallocated", 0, (long)capacity().getMaxDisk());

        poolSpace(real, allocated, HOST_A, 1000, 849, 10, "1.0");
        assertEquals("0.85 of 1000 GiB less 10", 840, (long)capacity().getMaxDisk());
    }

    @Test
    public void thisHostForRunningVmIsItsHost() {
        volume(201, Volume.Type.ROOT, HOST_B, 10);
        ReflectionTestUtils.setField(vm, "state", VirtualMachine.State.Running);
        vm.setHostId(HOST_A);
        freeCores.put(HOST_A, 6);
        freeMemory.put(HOST_A, 50 * GIB);
        freePoolBytes.put(HOST_A + 10, 300 * GIB);
        freeCores.put(HOST_B, 16);

        PlacementThisHostResponse thisHost = capacityOfVm().getThisHost();

        assertNotNull(thisHost);
        assertEquals(12, (long)thisHost.getFreeVcpu());
        assertEquals(50 * 1024, (long)thisHost.getFreeMemory());
        assertEquals(300, (long)thisHost.getFreeDisk());
        assertNull("an Instance without a vGPU profile has no slots", thisHost.getGpuSlotsAvailable());
    }

    @Test
    public void thisHostForStoppedVmUsesRootPoolHost() {
        volume(201, Volume.Type.ROOT, HOST_B, 10);
        volume(202, Volume.Type.DATADISK, HOST_B, 20);
        freeCores.put(HOST_A, 16);
        freeCores.put(HOST_B, 6);
        freeMemory.put(HOST_B, 50 * GIB);
        freePoolBytes.put(HOST_B + 10, 300 * GIB);

        PlacementCapacityResponse capacity = capacityOfVm();

        assertNull("a stopped Instance has no host", vm.getHostId());
        assertNotNull(capacity.getThisHost());
        assertEquals("the host that holds the root volume's local pool", 12, (long)capacity.getThisHost().getFreeVcpu());
        assertEquals(50 * 1024, (long)capacity.getThisHost().getFreeMemory());
        assertEquals(300, (long)capacity.getThisHost().getFreeDisk());
        assertEquals("the maxima are the zone's, not the host's", 32, (long)capacity.getMaxVcpu());
    }

    @Test
    public void thisHostIsAbsentWhenNoSingleHostIsTheInstancesOwn() {
        VolumeVO root = volume(201, Volume.Type.ROOT, HOST_A, 10);
        StoragePoolVO shared = mock(StoragePoolVO.class);
        when(shared.getId()).thenReturn(50L);
        when(shared.getScope()).thenReturn(ScopeType.ZONE);
        root.setPoolId(50L);
        when(storagePoolDao.findById(50L)).thenReturn(shared);

        assertNull("a root on shared storage starts on any host", capacityOfVm().getThisHost());

        root.setPoolId(HOST_A + 10);
        when(storagePoolHostDao.listByPoolId(HOST_A + 10)).thenReturn(Arrays.asList(new StoragePoolHostVO(HOST_A + 10, HOST_A, "/a"),
                new StoragePoolHostVO(HOST_A + 10, HOST_B, "/a")));
        assertNull("a pool of two hosts does not say which one", capacityOfVm().getThisHost());

        when(storagePoolHostDao.listByPoolId(HOST_A + 10)).thenReturn(Collections.singletonList(new StoragePoolHostVO(HOST_A + 10, HOST_A, "/a")));
        assertNotNull(capacityOfVm().getThisHost());
    }

    @Test
    public void thisHostWithoutCapacityRowsIsFullNotUnknown() {
        volume(201, Volume.Type.ROOT, HOST_A, 10);
        hostsWithoutCapacityRows.add(HOST_A);

        PlacementThisHostResponse thisHost = capacityOfVm().getThisHost();

        assertEquals("a host that reports no capacity admits nothing", 0, (long)thisHost.getFreeVcpu());
        assertEquals(0, (long)thisHost.getFreeMemory());
    }

    @Test
    public void thisHostGpuSlotsCountOnlyThatHost() {
        when(offering.getVgpuProfileId()).thenReturn(9L);
        when(offering.getGpuCount()).thenReturn(2);
        when(gpuService.slotCount(offering, HOST_A)).thenReturn(new GpuService.SlotCount(2, 8));
        when(gpuService.slotCount(offering, HOST_B)).thenReturn(new GpuService.SlotCount(5, 8));
        when(gpuService.slotCount(offering, null)).thenReturn(new GpuService.SlotCount(7, 16));
        volume(201, Volume.Type.ROOT, HOST_A, 10);

        assertEquals("the slots of host A alone, not the 7 of every host", Integer.valueOf(2), capacityOfVm().getThisHost().getGpuSlotsAvailable());

        ReflectionTestUtils.setField(vm, "state", VirtualMachine.State.Running);
        vm.setHostId(HOST_B);
        assertEquals(Integer.valueOf(5), capacityOfVm().getThisHost().getGpuSlotsAvailable());
        verify(gpuService, never()).slotCount(any(), isNull());
    }

    @Test
    public void responseHasNoHostIdentifiers() {
        volume(201, Volume.Type.ROOT, HOST_B, 10);
        when(offering.getVgpuProfileId()).thenReturn(9L);
        when(gpuService.slotCount(offering, HOST_B)).thenReturn(new GpuService.SlotCount(1, 4));
        for (HostVO host : hosts.values()) {
            String uuid = "uuid-of-" + host.getName();
            when(host.getUuid()).thenReturn(uuid);
        }

        PlacementCapacityResponse response = capacityOfVm();
        Gson gson = new Gson();

        JsonObject json = gson.toJsonTree(response).getAsJsonObject();
        assertEquals(new HashSet<>(Arrays.asList("maxvcpu", "maxmemory", "maxdisk", "thishost")), json.keySet());
        assertEquals(new HashSet<>(Arrays.asList("freevcpu", "freememory", "freedisk", "gpuslotsavailable")), json.getAsJsonObject("thishost").keySet());
        String text = gson.toJson(response);
        for (HostVO host : hosts.values()) {
            assertFalse(text, text.contains(host.getName()));
            assertFalse(text, text.contains(host.getUuid()));
        }
        for (StoragePoolVO pool : pools.values()) {
            assertFalse(text, text.contains(pool.getName()));
        }
        for (java.lang.reflect.Field field : PlacementCapacityResponse.class.getDeclaredFields()) {
            assertTrue(field.getName(), field.isSynthetic() || Number.class.isAssignableFrom(field.getType()) || field.getType() == PlacementThisHostResponse.class);
        }
        for (java.lang.reflect.Field field : PlacementThisHostResponse.class.getDeclaredFields()) {
            assertTrue(field.getName(), field.isSynthetic() || Number.class.isAssignableFrom(field.getType()));
        }
    }

    @Test
    public void capacityIsComputedForTheOwnerOfTheInstance() {
        Account caller = mock(Account.class);
        when(caller.getId()).thenReturn(6L);
        volume(201, Volume.Type.ROOT, HOST_A, 10);

        service.capacityOf(ZONE, VM, null, caller);
        verify(deploymentPlanningManager).listHostsUsableByAccount(owner, ZONE, null);

        clearInvocations(deploymentPlanningManager);
        service.capacityOf(ZONE, null, null, caller);
        verify(deploymentPlanningManager).listHostsUsableByAccount(caller, ZONE, null);

        clearInvocations(deploymentPlanningManager);
        service.capacityOf(ZONE, VM, OFFERING, caller);
        verify(accountManager).checkAccess(eq(owner), eq(offering), any(DataCenter.class));
        verify(deploymentPlanningManager).listHostsUsableByAccount(owner, ZONE, offering);
    }

    @Test
    public void capacityNeedsAZoneAndAnInstanceTheCallerMayUse() {
        Account caller = mock(Account.class);
        assertThrows(InvalidParameterValueException.class, () -> service.capacityOf(99L, null, null, caller));

        DataCenterVO other = mock(DataCenterVO.class);
        when(other.getId()).thenReturn(2L);
        when(dataCenterDao.findById(2L)).thenReturn(other);
        assertThrows("the Instance is in another zone", InvalidParameterValueException.class, () -> service.capacityOf(2L, VM, null, caller));
        assertThrows(InvalidParameterValueException.class, () -> service.capacityOf(ZONE, 999L, null, caller));

        doThrow(new PermissionDeniedException("not the caller's Instance")).when(accountManager).checkAccess(caller, null, true, vm);
        assertThrows(PermissionDeniedException.class, () -> service.capacityOf(ZONE, VM, null, caller));
        verify(capacityManager, never()).getFreeCapacity(any(Host.class));
    }

    @Test
    public void placementCapacityIsAUserApiTheRolesAllow() {
        APICommand command = ListPlacementCapacityCmd.class.getAnnotation(APICommand.class);

        assertEquals("listPlacementCapacity", command.name());
        assertTrue(Arrays.asList(command.authorized()).contains(RoleType.User));
        assertTrue(command.description(), command.description().contains("never bounds an input"));
        assertTrue(command.description(), command.description().contains("quota"));
        assertTrue(command.description(), command.description().contains("need not fit one host together"));
        assertTrue(command.description(), command.description().contains("ignores offering host tags"));
        assertTrue(service.getCommands().contains(ListPlacementCapacityCmd.class));
        assertEquals(PlacementCapacityResponse.class, command.responseObject());
    }

    @Test
    public void theOfferingsHostTagsSelectTheHosts() {
        when(offering.getHostTag()).thenReturn("cpu");
        Set<Long> tagged = new HashSet<>(Arrays.asList(HOST_A, HOST_C));
        when(deploymentPlanningManager.listHostsUsableByAccount(any(Account.class), eq(ZONE), eq(offering))).thenAnswer(i -> hosts.values().stream()
                .filter(host -> tagged.contains(host.getId())).collect(Collectors.toList()));
        freeCores.put(HOST_A, 4);
        freeCores.put(HOST_B, 16);
        freeCores.put(HOST_C, 3);

        assertEquals("without an offering every usable host counts", 32, (long)capacity().getMaxVcpu());
        PlacementCapacityResponse capacity = service.capacityOf(ZONE, null, OFFERING, owner);

        assertEquals("host B has not the offering's host tag", 8, (long)capacity.getMaxVcpu());
        verify(accountManager).checkAccess(eq(owner), eq(offering), any(DataCenter.class));
    }

    @Test
    public void theOfferingMustBeUsableAndHaveNoGpuProfile() {
        assertThrows("no such offering", InvalidParameterValueException.class, () -> service.capacityOf(ZONE, null, 99L, owner));

        ServiceOfferingVO gone = mock(ServiceOfferingVO.class);
        when(gone.getRemoved()).thenReturn(new java.util.Date());
        when(serviceOfferingDao.findById(98L)).thenReturn(gone);
        assertThrows("a removed offering", InvalidParameterValueException.class, () -> service.capacityOf(ZONE, null, 98L, owner));

        doThrow(new PermissionDeniedException("not offered to the owner")).when(accountManager).checkAccess(eq(owner), eq(offering), any(DataCenter.class));
        assertThrows(PermissionDeniedException.class, () -> service.capacityOf(ZONE, null, OFFERING, owner));
        verify(capacityManager, never()).getFreeCapacity(any(Host.class));

        when(offering.getVgpuProfileId()).thenReturn(9L);
        assertThrows("the maxima are those of Instances without a vGPU profile", InvalidParameterValueException.class,
                () -> service.capacityOf(ZONE, null, OFFERING, owner));
    }

    /** The image rule refuses the offering a disk of this image. */
    private void offeringRefuses(String image) {
        doThrow(new InvalidParameterValueException("the offering cannot run the image")).when(userVmManager).checkGpuImage(eq(image), any(), eq(offering));
    }

    private void assertRefusedForItsImage(PlacementRequest request) {
        PlacementVerdict verdict = service.check(request);
        assertEquals(PlacementVerdict.Verdict.none, verdict.getVerdict());
        assertEquals("image", verdict.getReason());
        assertNull(verdict.getToken());
    }

    @Test
    public void anOfferingThatCannotRunTheImageOfANewInstanceIsRefused() {
        VolumeVO detached = volume(201, Volume.Type.ROOT, HOST_A, 10);
        detached.setInstanceId(null);
        snapshotOfARoot(Snapshot.State.BackedUp, 20);
        when(diskGpuImageDao.ofTemplate(TEMPLATE)).thenReturn("of-the-template");
        when(diskGpuImageDao.ofVolume(201L)).thenReturn("of-the-volume");
        when(diskGpuImageDao.ofSnapshot(SNAPSHOT)).thenReturn("of-the-snapshot");

        offeringRefuses("of-the-template");
        assertRefusedForItsImage(PlacementRequest.deploy(TEMPLATE, OFFERING, ZONE, ACCOUNT));
        assertEquals(PlacementVerdict.Verdict.here, service.check(PlacementRequest.deployFromVolume(201L, OFFERING, ACCOUNT)).getVerdict());
        offeringRefuses("of-the-volume");
        assertRefusedForItsImage(PlacementRequest.deployFromVolume(201L, OFFERING, ACCOUNT));
        assertEquals(PlacementVerdict.Verdict.anyhost, service.check(PlacementRequest.deployFromSnapshot(SNAPSHOT, OFFERING, ZONE, ACCOUNT)).getVerdict());
        offeringRefuses("of-the-snapshot");
        assertRefusedForItsImage(PlacementRequest.deployFromSnapshot(SNAPSHOT, OFFERING, ZONE, ACCOUNT));
    }

    @Test
    public void anOfferingChangeIsJudgedByTheImageOfTheRootVolume() {
        VolumeVO root = volume(101, Volume.Type.ROOT, HOST_A, 10);
        when(volumeDao.findByInstanceAndType(VM, Volume.Type.ROOT)).thenReturn(Collections.singletonList(root));
        offeringRefuses("image-2");
        PlacementRequest change = PlacementRequest.start(VM, OFFERING, ACCOUNT);
        assertEquals(PlacementVerdict.Verdict.here, service.check(change).getVerdict());

        when(diskGpuImageDao.ofVolume(101L)).thenReturn("image-2");
        assertRefusedForItsImage(change);
        assertEquals("a start with the offering it has checks no image", PlacementVerdict.Verdict.here, start().getVerdict());
    }

    @Test
    public void aVolumeToAttachIsADataDiskAndIsNotJudgedByItsImage() {
        VolumeVO detached = volume(201, Volume.Type.DATADISK, HOST_A, 10);
        detached.setInstanceId(null);
        assertEquals("the Instance has no root volume", PlacementVerdict.Verdict.here, service.check(PlacementRequest.attach(VM, 201L, ACCOUNT)).getVerdict());
        verify(userVmManager, never()).checkGpuImage(any(), any(), any());
    }

    @Test
    public void anInstanceWithoutARootVolumeChangesOnlyToAnOfferingThatRunsADiskWithoutAnImage() {
        when(diskGpuImageDao.ofTemplate(TEMPLATE)).thenReturn("image-1");
        PlacementRequest change = PlacementRequest.start(VM, OFFERING, ACCOUNT);
        service.check(change);
        verify(userVmManager).checkGpuImage(isNull(), any(), eq(offering));

        doThrow(new InvalidParameterValueException("no image")).when(userVmManager).checkGpuImage(isNull(), any(), eq(offering));
        assertRefusedForItsImage(change);
    }

    @Test
    public void aStartWithTheOfferingOfTheInstanceDoesNotLookForItsImage() {
        volume(101, Volume.Type.ROOT, HOST_A, 10);
        assertEquals(PlacementVerdict.Verdict.here, start().getVerdict());
        verify(volumeDao, never()).findByInstanceAndType(anyLong(), any());
    }

    @Test
    public void anOfferingChangeIsRefusedForAnyRootVolumeItCannotRun() {
        VolumeVO root = volume(101, Volume.Type.ROOT, HOST_A, 10);
        VolumeVO other = mock(VolumeVO.class);
        when(other.getId()).thenReturn(102L);
        when(diskGpuImageDao.ofVolume(101L)).thenReturn("image-1");
        when(diskGpuImageDao.ofVolume(102L)).thenReturn("image-2");
        when(volumeDao.findByInstanceAndType(VM, Volume.Type.ROOT)).thenReturn(List.of(root, other));
        offeringRefuses("image-2");
        assertRefusedForItsImage(PlacementRequest.start(VM, OFFERING, ACCOUNT));
    }

    @Test
    public void aCheckRefusesTheDetailNamesADeploymentRefuses() {
        CheckPlacementCmd cmd = org.mockito.Mockito.mock(CheckPlacementCmd.class);
        org.mockito.Mockito.when(cmd.getDetails()).thenReturn(java.util.Map.of("cpuNumb\u00e9r", "64"));
        org.junit.Assert.assertThrows(com.cloud.exception.InvalidParameterValueException.class, () -> service.requestOf(cmd, null));
    }
}
