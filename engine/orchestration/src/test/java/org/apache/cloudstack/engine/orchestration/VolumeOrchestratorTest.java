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
package org.apache.cloudstack.engine.orchestration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import com.cloud.storage.VMTemplateStoragePoolVO;
import com.cloud.storage.dao.VMTemplatePoolDao;
import com.cloud.vm.VirtualMachineProfile;
import com.cloud.storage.StoragePool;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.lang.reflect.Field;

import com.cloud.configuration.Resource;
import com.cloud.deploy.DeployDestination;
import com.cloud.deploy.DeploymentClusterPlanner;
import com.cloud.event.UsageEventUtils;
import com.cloud.exception.InvalidParameterValueException;
import com.cloud.exception.StorageAccessException;
import com.cloud.host.Host;
import com.cloud.host.HostVO;
import com.cloud.hypervisor.Hypervisor;
import com.cloud.offering.DiskOffering;
import com.cloud.storage.clvm.ClvmPoolManager;
import com.cloud.storage.ScopeType;
import com.cloud.storage.Snapshot;
import com.cloud.storage.SnapshotVO;
import com.cloud.storage.VolumeDetailVO;
import com.cloud.storage.dao.SnapshotDao;
import com.cloud.storage.dao.VolumeDetailsDao;
import com.cloud.exception.ResourceAllocationException;
import com.cloud.storage.DiskOfferingVO;
import com.cloud.storage.VMTemplateVO;
import com.cloud.storage.dao.DiskOfferingDao;
import com.cloud.storage.dao.VMTemplateDao;
import com.cloud.user.AccountManager;
import org.apache.cloudstack.engine.subsystem.api.storage.ObjectInDataStoreStateMachine;
import org.apache.cloudstack.engine.subsystem.api.storage.SnapshotDataFactory;
import org.apache.cloudstack.engine.subsystem.api.storage.SnapshotInfo;
import org.apache.cloudstack.engine.subsystem.api.storage.TemplateDataFactory;
import org.apache.cloudstack.engine.subsystem.api.storage.TemplateInfo;
import org.apache.cloudstack.resourcedetail.DiskOfferingDetailVO;
import org.apache.cloudstack.resourcedetail.dao.DiskOfferingDetailsDao;
import com.cloud.template.VirtualMachineTemplate;
import com.cloud.vm.DiskProfile;
import com.cloud.storage.DataStoreRole;
import com.cloud.storage.Storage;
import com.cloud.storage.Volume;
import com.cloud.storage.Volume.Type;
import com.cloud.storage.VolumeApiService;
import com.cloud.storage.VolumeVO;
import com.cloud.storage.dao.VolumeDao;
import com.cloud.user.Account;
import com.cloud.user.ResourceLimitService;
import com.cloud.uservm.UserVm;
import com.cloud.utils.db.EntityManager;
import com.cloud.utils.db.UUIDManager;
import com.cloud.utils.exception.CloudRuntimeException;
import com.cloud.vm.UserVmVO;
import com.cloud.vm.VMInstanceVO;
import com.cloud.vm.VirtualMachine;
import com.cloud.vm.dao.UserVmDao;
import com.cloud.utils.Pair;
import org.apache.cloudstack.engine.subsystem.api.storage.DataObject;
import org.apache.cloudstack.engine.subsystem.api.storage.DataStore;
import org.apache.cloudstack.engine.subsystem.api.storage.DataStoreManager;
import org.apache.cloudstack.framework.async.AsyncCallFuture;
import org.apache.cloudstack.engine.subsystem.api.storage.PrimaryDataStore;
import org.apache.cloudstack.engine.subsystem.api.storage.PrimaryDataStoreDriver;
import org.apache.cloudstack.engine.subsystem.api.storage.VolumeDataFactory;
import org.apache.cloudstack.engine.subsystem.api.storage.VolumeInfo;
import org.apache.cloudstack.engine.subsystem.api.storage.VolumeService;
import org.apache.cloudstack.storage.datastore.db.ImageStoreDao;
import org.apache.cloudstack.storage.datastore.db.ImageStoreVO;
import org.apache.cloudstack.storage.datastore.db.SnapshotDataStoreDao;
import org.apache.cloudstack.storage.datastore.db.SnapshotDataStoreVO;
import org.apache.cloudstack.framework.config.ConfigDepot;
import org.apache.cloudstack.framework.config.ConfigKey;
import org.apache.cloudstack.framework.config.dao.ConfigurationDao;
import org.apache.cloudstack.secret.PassphraseVO;
import org.apache.cloudstack.secret.dao.PassphraseDao;
import org.apache.cloudstack.storage.datastore.db.PrimaryDataStoreDao;
import org.apache.cloudstack.storage.datastore.db.StoragePoolVO;
import org.apache.commons.lang3.ObjectUtils;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;

import static org.apache.cloudstack.engine.orchestration.service.VolumeOrchestrationService.VolumeAllocationAlgorithm;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(MockitoJUnitRunner.class)
public class VolumeOrchestratorTest {

    @Mock
    protected ResourceLimitService resourceLimitMgr;
    @Mock
    protected VolumeService volumeService;
    @Mock
    protected VolumeDataFactory volumeDataFactory;
    @Mock
    protected VolumeDao volumeDao;
    @Mock
    protected PassphraseDao passphraseDao;
    @Mock
    protected PrimaryDataStoreDao storagePoolDao;
    @Mock
    protected EntityManager entityMgr;
    @Mock
    ConfigDepot configDepot;
    @Mock
    ConfigurationDao configurationDao;


    @Mock
    private SnapshotDataStoreDao snapshotDataStoreDaoMock;

    @Mock
    private ImageStoreDao imageStoreDaoMock;


    @Spy
    @InjectMocks
    private VolumeOrchestrator volumeOrchestrator = new VolumeOrchestrator();

    private static final Long DEFAULT_ACCOUNT_PS_RESOURCE_COUNT = 100L;
    private Long accountPSResourceCount;
    private static final long MOCK_VM_ID = 202L;
    private static final long MOCK_POOL_ID = 303L;
    private static final String MOCK_VM_NAME = "Test-VM";

    @Before
    public void setUp() throws Exception {
        accountPSResourceCount = DEFAULT_ACCOUNT_PS_RESOURCE_COUNT;
        Mockito.when(resourceLimitMgr.recalculateResourceCount(Mockito.anyLong(), Mockito.anyLong(), Mockito.anyInt())).thenReturn(new ArrayList<>());
        Mockito.doAnswer((Answer<Void>) invocation -> {
            Resource.ResourceType type = (Resource.ResourceType)invocation.getArguments()[1];
            Long increment = (Long)invocation.getArguments()[3];
            if (Resource.ResourceType.primary_storage.equals(type)) {
                accountPSResourceCount += increment;
            }
            return null;
        }).when(resourceLimitMgr).incrementResourceCount(Mockito.anyLong(), Mockito.any(Resource.ResourceType.class), Mockito.anyBoolean(), Mockito.anyLong());
        Mockito.doAnswer((Answer<Void>) invocation -> {
            Resource.ResourceType type = (Resource.ResourceType)invocation.getArguments()[1];
            Long decrement = (Long)invocation.getArguments()[3];
            if (Resource.ResourceType.primary_storage.equals(type)) {
                accountPSResourceCount -= decrement;
            }
            return null;
        }).when(resourceLimitMgr).decrementResourceCount(Mockito.anyLong(), Mockito.any(Resource.ResourceType.class), Mockito.anyBoolean(), Mockito.anyLong());
    }

    private void runCheckAndUpdateVolumeAccountResourceCountTest(Long originalSize, Long newSize) {
        VolumeVO v1 = Mockito.mock(VolumeVO.class);
        Mockito.when(v1.getSize()).thenReturn(originalSize);
        VolumeVO v2 = Mockito.mock(VolumeVO.class);
        Mockito.when(v2.getSize()).thenReturn(newSize);
        volumeOrchestrator.checkAndUpdateVolumeAccountResourceCount(v1, v2);
        Long expected = ObjectUtils.anyNull(originalSize, newSize) ?
                DEFAULT_ACCOUNT_PS_RESOURCE_COUNT : DEFAULT_ACCOUNT_PS_RESOURCE_COUNT + (newSize - originalSize);
        Assert.assertEquals(expected, accountPSResourceCount);
    }

    @Test
    public void testCheckAndUpdateVolumeAccountResourceCountSameSize() {
        runCheckAndUpdateVolumeAccountResourceCountTest(10L, 10L);
    }

    @Test
    public void testCheckAndUpdateVolumeAccountResourceCountEitherSizeNull() {
        runCheckAndUpdateVolumeAccountResourceCountTest(null, 10L);
        runCheckAndUpdateVolumeAccountResourceCountTest(10L, null);
    }

    @Test
    public void testCheckAndUpdateVolumeAccountResourceCountMoreSize() {
        runCheckAndUpdateVolumeAccountResourceCountTest(10L, 20L);
    }

    @Test
    public void testCheckAndUpdateVolumeAccountResourceCountLessSize() {
        runCheckAndUpdateVolumeAccountResourceCountTest(20L, 10L);
    }

    @Test
    public void testGrantVolumeAccessToHostIfNeededDriverNoNeed() {
        PrimaryDataStore store = Mockito.mock(PrimaryDataStore.class);
        PrimaryDataStoreDriver driver = Mockito.mock(PrimaryDataStoreDriver.class);
        Mockito.when(driver.volumesRequireGrantAccessWhenUsed()).thenReturn(false);
        Mockito.when(store.getDriver()).thenReturn(driver);
        volumeOrchestrator.grantVolumeAccessToHostIfNeeded(store, 1L,
                Mockito.mock(HostVO.class), "");
        Mockito.verify(volumeService, Mockito.never())
                .grantAccess(Mockito.any(DataObject.class), Mockito.any(Host.class), Mockito.any(DataStore.class));
    }

    @Test
    public void testGrantVolumeAccessToHostIfNeededDriverNeeds() {
        PrimaryDataStore store = Mockito.mock(PrimaryDataStore.class);
        PrimaryDataStoreDriver driver = Mockito.mock(PrimaryDataStoreDriver.class);
        Mockito.when(driver.volumesRequireGrantAccessWhenUsed()).thenReturn(true);
        Mockito.when(store.getDriver()).thenReturn(driver);
        Mockito.when(volumeDataFactory.getVolume(Mockito.anyLong())).thenReturn(Mockito.mock(VolumeInfo.class));
        Mockito.doReturn(true).when(volumeService)
                .grantAccess(Mockito.any(DataObject.class), Mockito.any(Host.class), Mockito.any(DataStore.class));
        volumeOrchestrator.grantVolumeAccessToHostIfNeeded(store, 1L,
                Mockito.mock(HostVO.class), "");
        Mockito.verify(volumeService, Mockito.times(1))
                .grantAccess(Mockito.any(DataObject.class), Mockito.any(Host.class), Mockito.any(DataStore.class));
    }

    @Test(expected = StorageAccessException.class)
    public void testGrantVolumeAccessToHostIfNeededDriverNeedsButException() {
        PrimaryDataStore store = Mockito.mock(PrimaryDataStore.class);
        PrimaryDataStoreDriver driver = Mockito.mock(PrimaryDataStoreDriver.class);
        Mockito.when(driver.volumesRequireGrantAccessWhenUsed()).thenReturn(true);
        Mockito.when(store.getDriver()).thenReturn(driver);
        Mockito.when(volumeDataFactory.getVolume(Mockito.anyLong())).thenReturn(Mockito.mock(VolumeInfo.class));
        Mockito.doThrow(CloudRuntimeException.class).when(volumeService)
                .grantAccess(Mockito.any(DataObject.class), Mockito.any(Host.class), Mockito.any(DataStore.class));
        volumeOrchestrator.grantVolumeAccessToHostIfNeeded(store, 1L,
                Mockito.mock(HostVO.class), "");
    }

    @Test
    public void testImportVolume() {
        Type volumeType = Type.DATADISK;
        String name = "new-volume";
        Long sizeInBytes = 1000000L;
        Long zoneId = 1L;
        Long domainId = 2L;
        Long accountId = 3L;
        Long diskOfferingId = 4L;
        DiskOffering diskOffering = Mockito.mock(DiskOffering.class);
        Hypervisor.HypervisorType hypervisorType = Hypervisor.HypervisorType.KVM;
        Account owner = Mockito.mock(Account.class);
        Mockito.when(owner.getDomainId()).thenReturn(domainId);
        Mockito.when(owner.getId()).thenReturn(accountId);
        Mockito.when(diskOffering.getId()).thenReturn(diskOfferingId);
        Long deviceId = 2L;
        Long poolId = 3L;
        String path = "volume path";
        String chainInfo = "chain info";

        try (MockedConstruction<VolumeVO> volumeVOMockedConstructionConstruction = Mockito.mockConstruction(VolumeVO.class, (mock, context) -> {
        })) {
            VolumeVO volumeVO = Mockito.mock(VolumeVO.class);
            Mockito.when(volumeDao.persist(Mockito.any(VolumeVO.class))).thenReturn(volumeVO);

            volumeOrchestrator.importVolume(volumeType, name, diskOffering, sizeInBytes, null, null,
                    zoneId, hypervisorType, null, null, owner,
                    deviceId, poolId, Storage.StoragePoolType.NetworkFilesystem, path, chainInfo);

            VolumeVO volume = volumeVOMockedConstructionConstruction.constructed().get(0);
            Mockito.verify(volume, Mockito.never()).setInstanceId(Mockito.anyLong());
            Mockito.verify(volume, Mockito.never()).setAttached(Mockito.any(Date.class));
            Mockito.verify(volume, Mockito.times(1)).setDeviceId(deviceId);
            Mockito.verify(volume, Mockito.never()).setDisplayVolume(Mockito.any(Boolean.class));
            Mockito.verify(volume, Mockito.times(1)).setFormat(Storage.ImageFormat.QCOW2);
            Mockito.verify(volume, Mockito.times(1)).setPoolId(poolId);
            Mockito.verify(volume, Mockito.times(1)).setPath(path);
            Mockito.verify(volume, Mockito.times(1)).setChainInfo(chainInfo);
            Mockito.verify(volume, Mockito.times(1)).setState(Volume.State.Ready);
        }
    }

    @Test
    public void testAllocateDuplicateVolumeVOBasic() {
        Volume oldVol = Mockito.mock(Volume.class);
        Mockito.when(oldVol.getVolumeType()).thenReturn(Volume.Type.ROOT);
        Mockito.when(oldVol.getName()).thenReturn("testVol");
        Mockito.when(oldVol.getDataCenterId()).thenReturn(1L);
        Mockito.when(oldVol.getDomainId()).thenReturn(2L);
        Mockito.when(oldVol.getAccountId()).thenReturn(3L);
        Mockito.when(oldVol.getDiskOfferingId()).thenReturn(4L);
        Mockito.when(oldVol.getProvisioningType()).thenReturn(Storage.ProvisioningType.THIN);
        Mockito.when(oldVol.getSize()).thenReturn(10L);
        Mockito.when(oldVol.getMinIops()).thenReturn(100L);
        Mockito.when(oldVol.getMaxIops()).thenReturn(200L);
        Mockito.when(oldVol.get_iScsiName()).thenReturn("iqn.test");
        Mockito.when(oldVol.getTemplateId()).thenReturn(5L);
        Mockito.when(oldVol.getDeviceId()).thenReturn(1L);
        Mockito.when(oldVol.getInstanceId()).thenReturn(6L);
        Mockito.when(oldVol.isRecreatable()).thenReturn(false);
        Mockito.when(oldVol.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        Mockito.when(oldVol.getPassphraseId()).thenReturn(null); // no encryption
        Mockito.when(oldVol.getKmsKeyId()).thenReturn(null); // no encryption

        VolumeVO persistedVol = Mockito.mock(VolumeVO.class);
        Mockito.when(volumeDao.persist(Mockito.any(VolumeVO.class))).thenReturn(persistedVol);

        VolumeVO result = volumeOrchestrator.allocateDuplicateVolumeVO(oldVol, null, null);
        assertNotNull(result);
        Mockito.verify(volumeDao, Mockito.times(1)).persist(Mockito.any(VolumeVO.class));
    }

    @Test
    public void testAllocateDuplicateVolumeVOWithEncryption() {
        Volume oldVol = Mockito.mock(Volume.class);
        Mockito.when(oldVol.getVolumeType()).thenReturn(Volume.Type.ROOT);
        Mockito.when(oldVol.getName()).thenReturn("secureVol");
        Mockito.when(oldVol.getDataCenterId()).thenReturn(1L);
        Mockito.when(oldVol.getDomainId()).thenReturn(2L);
        Mockito.when(oldVol.getAccountId()).thenReturn(3L);
        Mockito.when(oldVol.getDiskOfferingId()).thenReturn(4L);
        Mockito.when(oldVol.getProvisioningType()).thenReturn(Storage.ProvisioningType.THIN);
        Mockito.when(oldVol.getSize()).thenReturn(10L);
        Mockito.when(oldVol.getMinIops()).thenReturn(100L);
        Mockito.when(oldVol.getMaxIops()).thenReturn(200L);
        Mockito.when(oldVol.get_iScsiName()).thenReturn("iqn.secure");
        Mockito.when(oldVol.getTemplateId()).thenReturn(5L);
        Mockito.when(oldVol.getDeviceId()).thenReturn(2L);
        Mockito.when(oldVol.getInstanceId()).thenReturn(7L);
        Mockito.when(oldVol.isRecreatable()).thenReturn(true);
        Mockito.when(oldVol.getFormat()).thenReturn(Storage.ImageFormat.RAW);
        Mockito.when(oldVol.getKmsKeyId()).thenReturn(null);
        Mockito.when(oldVol.getPassphraseId()).thenReturn(42L);

        PassphraseVO passphrase = Mockito.mock(PassphraseVO.class);
        Mockito.when(passphrase.getId()).thenReturn(999L);
        Mockito.when(passphraseDao.persist(Mockito.any())).thenReturn(passphrase);

        VolumeVO persistedVol = Mockito.mock(VolumeVO.class);
        Mockito.when(volumeDao.persist(Mockito.any())).thenReturn(persistedVol);

        VolumeVO result = volumeOrchestrator.allocateDuplicateVolumeVO(oldVol, null, null);
        assertNotNull(result);
        Mockito.verify(passphraseDao).persist(Mockito.any(PassphraseVO.class));
        Mockito.verify(volumeDao).persist(Mockito.any());
    }

    @Test
    public void testAllocateDuplicateVolumeVOWithTemplateOverride() {
        Volume oldVol = Mockito.mock(Volume.class);
        Mockito.when(oldVol.getVolumeType()).thenReturn(Volume.Type.ROOT);
        Mockito.when(oldVol.getName()).thenReturn("tmplVol");
        Mockito.when(oldVol.getDataCenterId()).thenReturn(1L);
        Mockito.when(oldVol.getDomainId()).thenReturn(2L);
        Mockito.when(oldVol.getAccountId()).thenReturn(3L);
        Mockito.when(oldVol.getDiskOfferingId()).thenReturn(4L);
        Mockito.when(oldVol.getProvisioningType()).thenReturn(Storage.ProvisioningType.THIN);
        Mockito.when(oldVol.getSize()).thenReturn(20L);
        Mockito.when(oldVol.getMinIops()).thenReturn(50L);
        Mockito.when(oldVol.getMaxIops()).thenReturn(250L);
        Mockito.when(oldVol.get_iScsiName()).thenReturn("iqn.tmpl");

        VolumeVO persistedVol = Mockito.mock(VolumeVO.class);
        Mockito.when(volumeDao.persist(Mockito.any())).thenReturn(persistedVol);

        VolumeVO result = volumeOrchestrator.allocateDuplicateVolumeVO(oldVol, null, 222L);
        assertNotNull(result);
    }

    @Test
    public void testAllocateDuplicateVolumeVOEncryptionFromOldVolumeOnly() {
        Volume oldVol = Mockito.mock(Volume.class);
        Mockito.when(oldVol.getVolumeType()).thenReturn(Volume.Type.ROOT);
        Mockito.when(oldVol.getName()).thenReturn("vol-old");
        Mockito.when(oldVol.getDataCenterId()).thenReturn(1L);
        Mockito.when(oldVol.getDomainId()).thenReturn(2L);
        Mockito.when(oldVol.getAccountId()).thenReturn(3L);
        Mockito.when(oldVol.getDiskOfferingId()).thenReturn(4L);
        Mockito.when(oldVol.getProvisioningType()).thenReturn(Storage.ProvisioningType.SPARSE);
        Mockito.when(oldVol.getSize()).thenReturn(30L);
        Mockito.when(oldVol.getMinIops()).thenReturn(10L);
        Mockito.when(oldVol.getMaxIops()).thenReturn(500L);
        Mockito.when(oldVol.get_iScsiName()).thenReturn("iqn.old");
        Mockito.when(oldVol.getTemplateId()).thenReturn(123L);
        Mockito.when(oldVol.getDeviceId()).thenReturn(1L);
        Mockito.when(oldVol.getInstanceId()).thenReturn(100L);
        Mockito.when(oldVol.isRecreatable()).thenReturn(false);
        Mockito.when(oldVol.getFormat()).thenReturn(Storage.ImageFormat.RAW);

        DiskOffering diskOffering = Mockito.mock(DiskOffering.class);
        Mockito.when(diskOffering.getEncrypt()).thenReturn(false); // explicitly disables encryption

        VolumeVO persistedVol = Mockito.mock(VolumeVO.class);
        Mockito.when(volumeDao.persist(Mockito.any())).thenReturn(persistedVol);

        VolumeVO result = volumeOrchestrator.allocateDuplicateVolumeVO(oldVol, diskOffering, null);
        assertNotNull(result);
        Mockito.verify(volumeDao).persist(Mockito.any());
    }

    @Test
    public void testVolumeOnSharedStoragePoolTrue() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getPoolId()).thenReturn(MOCK_POOL_ID);

        StoragePoolVO pool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(pool.getScope()).thenReturn(ScopeType.CLUSTER); // Shared scope
        Mockito.when(storagePoolDao.findById(MOCK_POOL_ID)).thenReturn(pool);

        assertTrue(volumeOrchestrator.volumeOnSharedStoragePool(volume));
    }

    @Test
    public void testVolumeOnSharedStoragePoolFalseHostScope() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getPoolId()).thenReturn(MOCK_POOL_ID);

        StoragePoolVO pool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(pool.getScope()).thenReturn(ScopeType.HOST); // Local scope
        Mockito.when(storagePoolDao.findById(MOCK_POOL_ID)).thenReturn(pool);

        Assert.assertFalse(volumeOrchestrator.volumeOnSharedStoragePool(volume));
    }

    @Test
    public void testVolumeOnSharedStoragePoolFalseNoPool() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getPoolId()).thenReturn(null); // No pool associated

        Assert.assertFalse(volumeOrchestrator.volumeOnSharedStoragePool(volume));
        Mockito.verify(storagePoolDao, Mockito.never()).findById(Mockito.anyLong());
    }

    @Test
    public void testVolumeOnSharedStoragePoolFalsePoolNotFound() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getPoolId()).thenReturn(MOCK_POOL_ID);

        Mockito.when(storagePoolDao.findById(MOCK_POOL_ID)).thenReturn(null); // Pool not found in DB

        Assert.assertFalse(volumeOrchestrator.volumeOnSharedStoragePool(volume));
    }


    @Test
    public void testVolumeInactiveNoVmId() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(null);
        assertTrue(volumeOrchestrator.volumeInactive(volume));
        Mockito.verify(entityMgr, Mockito.never()).findById(Mockito.eq(UserVm.class), Mockito.anyLong());
    }

    @Test
    public void testVolumeInactiveVmNotFound() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(MOCK_VM_ID);
        Mockito.when(entityMgr.findById(UserVm.class, MOCK_VM_ID)).thenReturn(null);
        assertTrue(volumeOrchestrator.volumeInactive(volume));
    }

    @Test
    public void testVolumeInactiveVmStopped() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(MOCK_VM_ID);
        UserVm vm = Mockito.mock(UserVm.class);
        Mockito.when(vm.getState()).thenReturn(VirtualMachine.State.Stopped);
        Mockito.when(entityMgr.findById(UserVm.class, MOCK_VM_ID)).thenReturn(vm);
        assertTrue(volumeOrchestrator.volumeInactive(volume));
    }

    @Test
    public void testVolumeInactiveVmDestroyed() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(MOCK_VM_ID);
        UserVm vm = Mockito.mock(UserVm.class);
        Mockito.when(vm.getState()).thenReturn(VirtualMachine.State.Destroyed);
        Mockito.when(entityMgr.findById(UserVm.class, MOCK_VM_ID)).thenReturn(vm);
        assertTrue(volumeOrchestrator.volumeInactive(volume));
    }

    @Test
    public void testVolumeInactiveVmRunning() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(MOCK_VM_ID);
        UserVm vm = Mockito.mock(UserVm.class);
        Mockito.when(vm.getState()).thenReturn(VirtualMachine.State.Running); // Active state
        Mockito.when(entityMgr.findById(UserVm.class, MOCK_VM_ID)).thenReturn(vm);
        Assert.assertFalse(volumeOrchestrator.volumeInactive(volume));
    }

    @Test
    public void testGetVmNameOnVolumeNoVmId() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(null);
        Assert.assertNull(volumeOrchestrator.getVmNameOnVolume(volume));
        Mockito.verify(entityMgr, Mockito.never()).findById(Mockito.eq(VirtualMachine.class), Mockito.anyLong());
    }

    @Test
    public void testGetVmNameOnVolumeVmNotFound() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(MOCK_VM_ID);
        Mockito.when(entityMgr.findById(VirtualMachine.class, MOCK_VM_ID)).thenReturn(null);
        Assert.assertNull(volumeOrchestrator.getVmNameOnVolume(volume));
    }

    @Test
    public void testGetVmNameOnVolumeSuccess() {
        VolumeVO volume = Mockito.mock(VolumeVO.class);
        Mockito.when(volume.getInstanceId()).thenReturn(MOCK_VM_ID);
        VirtualMachine vm = Mockito.mock(VirtualMachine.class);
        Mockito.when(vm.getInstanceName()).thenReturn(MOCK_VM_NAME);
        Mockito.when(entityMgr.findById(VirtualMachine.class, MOCK_VM_ID)).thenReturn(vm);
        Assert.assertEquals(MOCK_VM_NAME, volumeOrchestrator.getVmNameOnVolume(volume));
    }

    @Test
    public void testValidateVolumeSizeRangeValid() throws Exception {
        overrideDefaultConfigValue(VolumeOrchestrator.MaxVolumeSize, "2000");
        assertTrue(volumeOrchestrator.validateVolumeSizeRange(1024 * 1024 * 1024)); // 1 GiB
        assertTrue(volumeOrchestrator.validateVolumeSizeRange(2000 * 1024 * 1024 * 1024)); // 2 TiB
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateVolumeSizeRangeTooSmall() {
        volumeOrchestrator.validateVolumeSizeRange(1024L); // Less than 1GiB
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateVolumeSizeRangeNegative() {
        volumeOrchestrator.validateVolumeSizeRange(-10); // Negative size
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateVolumeSizeRangeTooLarge() throws Exception {
        overrideDefaultConfigValue(VolumeOrchestrator.MaxVolumeSize, "100L");
        volumeOrchestrator.validateVolumeSizeRange(101);
    }

    @Test
    public void testCanVmRestartOnAnotherServerAllShared() {
        VolumeVO vol1 = Mockito.mock(VolumeVO.class);
        VolumeVO vol2 = Mockito.mock(VolumeVO.class);
        Mockito.when(vol1.getPoolId()).thenReturn(10L);
        Mockito.when(vol2.getPoolId()).thenReturn(20L);
        Mockito.when(vol1.isRecreatable()).thenReturn(false);
        Mockito.when(vol2.isRecreatable()).thenReturn(false);


        StoragePoolVO pool1 = Mockito.mock(StoragePoolVO.class);
        StoragePoolVO pool2 = Mockito.mock(StoragePoolVO.class);
        Mockito.when(pool1.getPoolType()).thenReturn(Storage.StoragePoolType.NetworkFilesystem); // Shared
        Mockito.when(pool2.getPoolType()).thenReturn(Storage.StoragePoolType.RBD); // Shared

        Mockito.when(volumeDao.findCreatedByInstance(MOCK_VM_ID)).thenReturn(List.of(vol1, vol2));
        Mockito.when(storagePoolDao.findById(10L)).thenReturn(pool1);
        Mockito.when(storagePoolDao.findById(20L)).thenReturn(pool2);


        assertTrue(volumeOrchestrator.canVmRestartOnAnotherServer(MOCK_VM_ID));
    }

    @Test
    public void testCanVmRestartOnAnotherServerOneLocalNotRecreatable() {
        VolumeVO vol1 = Mockito.mock(VolumeVO.class);
        VolumeVO vol2 = Mockito.mock(VolumeVO.class); // Local, not recreatable
        Mockito.when(vol1.getPoolId()).thenReturn(10L);
        Mockito.when(vol2.getPoolId()).thenReturn(30L);
        Mockito.when(vol1.isRecreatable()).thenReturn(false);
        Mockito.when(vol2.isRecreatable()).thenReturn(false); // Not recreatable

        StoragePoolVO pool1 = Mockito.mock(StoragePoolVO.class);
        StoragePoolVO pool2 = Mockito.mock(StoragePoolVO.class);
        Mockito.when(pool1.getPoolType()).thenReturn(Storage.StoragePoolType.NetworkFilesystem); // Shared
        Mockito.when(pool2.getPoolType()).thenReturn(Storage.StoragePoolType.LVM); // Local

        Mockito.when(volumeDao.findCreatedByInstance(MOCK_VM_ID)).thenReturn(List.of(vol1, vol2));
        Mockito.when(storagePoolDao.findById(10L)).thenReturn(pool1);
        Mockito.when(storagePoolDao.findById(30L)).thenReturn(pool2);

        Assert.assertFalse("VM restart should be false if a non-recreatable local disk exists",
                volumeOrchestrator.canVmRestartOnAnotherServer(MOCK_VM_ID));
    }

    @Test
    public void testCanVmRestartOnAnotherServerOneLocalRecreatable() {
        VolumeVO vol1 = Mockito.mock(VolumeVO.class);
        VolumeVO vol2 = Mockito.mock(VolumeVO.class); // Local, but recreatable
        Mockito.when(vol1.getPoolId()).thenReturn(10L);
        Mockito.when(vol2.getPoolId()).thenReturn(30L);
        Mockito.when(vol1.isRecreatable()).thenReturn(false);
        Mockito.when(vol2.isRecreatable()).thenReturn(true); // Recreatable

        StoragePoolVO pool1 = Mockito.mock(StoragePoolVO.class);
        StoragePoolVO pool2 = Mockito.mock(StoragePoolVO.class);
        Mockito.when(pool1.getPoolType()).thenReturn(Storage.StoragePoolType.NetworkFilesystem); // Shared

        Mockito.when(volumeDao.findCreatedByInstance(MOCK_VM_ID)).thenReturn(List.of(vol1, vol2));
        Mockito.when(storagePoolDao.findById(10L)).thenReturn(pool1);
        Mockito.when(storagePoolDao.findById(30L)).thenReturn(pool2);

        assertTrue("VM restart should be true if local disk is recreatable",
                volumeOrchestrator.canVmRestartOnAnotherServer(MOCK_VM_ID));
    }

    private void overrideDefaultConfigValue(final ConfigKey configKey, final String value) throws IllegalAccessException, NoSuchFieldException {
        final Field f = ConfigKey.class.getDeclaredField("_defaultValue");
        f.setAccessible(true);
        f.set(configKey, value);
    }

    @Test
    public void testStart() throws Exception {
        Mockito.when(configDepot.isNewConfig(VolumeAllocationAlgorithm)).thenReturn(true);
        overrideDefaultConfigValue(DeploymentClusterPlanner.VmAllocationAlgorithm, "firstfit");
        Mockito.when(configurationDao.update(Mockito.anyString(), Mockito.anyString())).thenReturn(true);
        volumeOrchestrator.start();
    }

    @Test
    public void startCopiesOnlyAVmAllocationAlgorithmThatVolumesAccept() throws Exception {
        Mockito.when(configDepot.isNewConfig(VolumeAllocationAlgorithm)).thenReturn(true);
        String original = DeploymentClusterPlanner.VmAllocationAlgorithm.defaultValue();
        try {
            overrideDefaultConfigValue(DeploymentClusterPlanner.VmAllocationAlgorithm, "firstfitmostconsumed");
            volumeOrchestrator.start();
            Mockito.verify(configurationDao, Mockito.never()).update(Mockito.eq(VolumeAllocationAlgorithm.key()), Mockito.anyString());

            overrideDefaultConfigValue(DeploymentClusterPlanner.VmAllocationAlgorithm, "firstfitleastconsumed");
            volumeOrchestrator.start();
            Mockito.verify(configurationDao).update(VolumeAllocationAlgorithm.key(), "firstfitleastconsumed");
        } finally {
            overrideDefaultConfigValue(DeploymentClusterPlanner.VmAllocationAlgorithm, original);
        }
    }

    @Test
    public void testConfigKeys() {
        assertTrue(volumeOrchestrator.getConfigKeys().length > 0);
    }

    @Test
    public void getVolumeCheckpointPathsAndImageStoreUrlsTestReturnEmptyListsIfNotKVM() {
        Pair<List<String>, Set<String>> result = volumeOrchestrator.getVolumeCheckpointPathsAndImageStoreUrls(0, Hypervisor.HypervisorType.VMware);

        Assert.assertTrue(result.first().isEmpty());
        Assert.assertTrue(result.second().isEmpty());
    }

    @Test
    public void getVolumeCheckpointPathsAndImageStoreUrlsTestReturnCheckpointIfKVM() {
        SnapshotDataStoreVO snapshotDataStoreVO = new SnapshotDataStoreVO();
        snapshotDataStoreVO.setKvmCheckpointPath("Test");
        snapshotDataStoreVO.setRole(DataStoreRole.Primary);

        Mockito.doReturn(List.of(snapshotDataStoreVO)).when(snapshotDataStoreDaoMock).listReadyByVolumeIdAndCheckpointPathNotNull(Mockito.anyLong());

        Pair<List<String>, Set<String>> result = volumeOrchestrator.getVolumeCheckpointPathsAndImageStoreUrls(0, Hypervisor.HypervisorType.KVM);

        Assert.assertEquals("Test", result.first().get(0));
        Assert.assertTrue(result.second().isEmpty());
    }

    @Test
    public void getVolumeCheckpointPathsAndImageStoreUrlsTestReturnCheckpointIfKVMAndImageStore() {
        SnapshotDataStoreVO snapshotDataStoreVO = new SnapshotDataStoreVO();
        snapshotDataStoreVO.setKvmCheckpointPath("Test");
        snapshotDataStoreVO.setRole(DataStoreRole.Image);
        snapshotDataStoreVO.setDataStoreId(13);

        Mockito.doReturn(List.of(snapshotDataStoreVO)).when(snapshotDataStoreDaoMock).listReadyByVolumeIdAndCheckpointPathNotNull(Mockito.anyLong());

        ImageStoreVO imageStoreVO = new ImageStoreVO();
        imageStoreVO.setUrl("URL");
        Mockito.doReturn(imageStoreVO).when(imageStoreDaoMock).findById(Mockito.anyLong());

        Pair<List<String>, Set<String>> result = volumeOrchestrator.getVolumeCheckpointPathsAndImageStoreUrls(0, Hypervisor.HypervisorType.KVM);

        Assert.assertEquals("Test", result.first().get(0));
        Assert.assertTrue(result.second().contains("URL"));
        Assert.assertEquals(1, result.second().size());
    }

    @Test
    public void testTransferClvmLocksForVmStart_WithClvmVolumes() throws Exception {
        Long destHostId = 2L;
        Long currentHostId = 1L;
        Long poolId = 10L;

        VolumeVO clvmVolume1 = Mockito.mock(VolumeVO.class);
        VolumeVO clvmVolume2 = Mockito.mock(VolumeVO.class);

        Mockito.when(clvmVolume1.getId()).thenReturn(101L);
        Mockito.when(clvmVolume1.getPoolId()).thenReturn(poolId);
        Mockito.when(clvmVolume1.getUuid()).thenReturn("vol-uuid-1");
        Mockito.when(clvmVolume1.getPath()).thenReturn("vol-path-1");

        Mockito.when(clvmVolume2.getId()).thenReturn(102L);
        Mockito.when(clvmVolume2.getPoolId()).thenReturn(poolId);
        Mockito.when(clvmVolume2.getUuid()).thenReturn("vol-uuid-2");
        Mockito.when(clvmVolume2.getPath()).thenReturn("vol-path-2");

        StoragePoolVO clvmPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(clvmPool.getPoolType()).thenReturn(Storage.StoragePoolType.CLVM);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);
        Mockito.when(vmInstance.getInstanceName()).thenReturn(MOCK_VM_NAME);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        Mockito.when(clvmPoolManager.getClvmLockHostId(Mockito.eq(101L), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.eq(true))).thenReturn(currentHostId);
        Mockito.when(clvmPoolManager.getClvmLockHostId(Mockito.eq(102L), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.eq(true))).thenReturn(currentHostId);
        Mockito.when(clvmPoolManager.transferClvmVolumeLock(Mockito.anyString(), Mockito.anyLong(),
            Mockito.anyString(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong())).thenReturn(true);

        Mockito.when(storagePoolDao.findById(poolId)).thenReturn(clvmPool);

        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, List.of(clvmVolume1, clvmVolume2), destHostId, vmInstance);

        Mockito.verify(clvmPoolManager, Mockito.times(1)).transferClvmVolumeLock(
            Mockito.eq("vol-uuid-1"), Mockito.eq(101L), Mockito.eq("vol-path-1"),
            Mockito.eq(clvmPool), Mockito.eq(currentHostId), Mockito.eq(destHostId));
        Mockito.verify(clvmPoolManager, Mockito.times(1)).transferClvmVolumeLock(
            Mockito.eq("vol-uuid-2"), Mockito.eq(102L), Mockito.eq("vol-path-2"),
            Mockito.eq(clvmPool), Mockito.eq(currentHostId), Mockito.eq(destHostId));
    }

    @Test
    public void testTransferClvmLocksForVmStart_WithNonClvmVolumes() throws Exception {
        Long destHostId = 2L;
        Long poolId = 10L;

        VolumeVO nfsVolume = Mockito.mock(VolumeVO.class);
        Mockito.when(nfsVolume.getPoolId()).thenReturn(poolId);

        StoragePoolVO nfsPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(nfsPool.getPoolType()).thenReturn(Storage.StoragePoolType.NetworkFilesystem);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);

        Mockito.when(storagePoolDao.findById(poolId)).thenReturn(nfsPool);

        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, List.of(nfsVolume), destHostId, vmInstance);

        Mockito.verify(clvmPoolManager, Mockito.never()).transferClvmVolumeLock(
            Mockito.anyString(), Mockito.anyLong(), Mockito.anyString(),
            Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
    }

    @Test
    public void testTransferClvmLocksForVmStart_NoLockTransferNeeded() throws Exception {
        Long destHostId = 2L;
        Long poolId = 10L;

        VolumeVO clvmVolume = Mockito.mock(VolumeVO.class);
        Mockito.when(clvmVolume.getId()).thenReturn(101L);
        Mockito.when(clvmVolume.getPoolId()).thenReturn(poolId);

        StoragePoolVO clvmPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(clvmPool.getPoolType()).thenReturn(Storage.StoragePoolType.CLVM);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        Mockito.when(clvmPoolManager.getClvmLockHostId(Mockito.eq(101L), ArgumentMatchers.nullable(String.class),
                ArgumentMatchers.nullable(String.class), Mockito.any(), Mockito.eq(true))).thenReturn(destHostId);

        Mockito.when(storagePoolDao.findById(poolId)).thenReturn(clvmPool);

        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        java.lang.reflect.Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, List.of(clvmVolume), destHostId, vmInstance);

        Mockito.verify(clvmPoolManager, Mockito.never()).transferClvmVolumeLock(
            Mockito.anyString(), Mockito.anyLong(), Mockito.anyString(),
            Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
    }

    @Test
    public void testTransferClvmLocksForVmStart_EmptyVolumeList() throws Exception {
        Long destHostId = 2L;
        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, new ArrayList<VolumeVO>(), destHostId, vmInstance);

        Mockito.verify(clvmPoolManager, Mockito.never()).getClvmLockHostId(Mockito.anyLong(), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.anyBoolean());
    }

    @Test
    public void testTransferClvmLocksForVmStart_NullPoolId() throws Exception {
        Long destHostId = 2L;

        VolumeVO volumeWithoutPool = Mockito.mock(VolumeVO.class);
        Mockito.when(volumeWithoutPool.getPoolId()).thenReturn(null);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, List.of(volumeWithoutPool), destHostId, vmInstance);

        Mockito.verify(storagePoolDao, Mockito.never()).findById(Mockito.anyLong());
    }

    @Test
    public void testTransferClvmLocksForVmStart_SetInitialLockHost() throws Exception {
        Long destHostId = 2L;
        Long poolId = 10L;

        VolumeVO clvmVolume = Mockito.mock(VolumeVO.class);
        Mockito.when(clvmVolume.getId()).thenReturn(101L);
        Mockito.when(clvmVolume.getPoolId()).thenReturn(poolId);

        StoragePoolVO clvmPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(clvmPool.getPoolType()).thenReturn(Storage.StoragePoolType.CLVM);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        Mockito.when(clvmPoolManager.getClvmLockHostId(Mockito.eq(101L), ArgumentMatchers.nullable(String.class),
                ArgumentMatchers.nullable(String.class), Mockito.any(), Mockito.eq(true))).thenReturn(null);

        Mockito.when(storagePoolDao.findById(poolId)).thenReturn(clvmPool);

        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, List.of(clvmVolume), destHostId, vmInstance);

        Mockito.verify(clvmPoolManager, Mockito.times(1)).setClvmLockHostId(101L, destHostId);
        Mockito.verify(clvmPoolManager, Mockito.never()).transferClvmVolumeLock(
            Mockito.anyString(), Mockito.anyLong(), Mockito.anyString(),
            Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
    }

    @Test
    public void testTransferClvmLocksForVmStart_MixedVolumes() throws Exception {
        Long destHostId = 2L;
        Long currentHostId = 1L;
        Long clvmPoolId = 10L;
        Long nfsPoolId = 20L;

        VolumeVO clvmVolume = Mockito.mock(VolumeVO.class);
        Mockito.when(clvmVolume.getId()).thenReturn(101L);
        Mockito.when(clvmVolume.getPoolId()).thenReturn(clvmPoolId);
        Mockito.when(clvmVolume.getUuid()).thenReturn("clvm-vol-uuid");
        Mockito.when(clvmVolume.getPath()).thenReturn("clvm-vol-path");

        VolumeVO nfsVolume = Mockito.mock(VolumeVO.class);
        Mockito.when(nfsVolume.getPoolId()).thenReturn(nfsPoolId);

        StoragePoolVO clvmPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(clvmPool.getPoolType()).thenReturn(Storage.StoragePoolType.CLVM);

        StoragePoolVO nfsPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(nfsPool.getPoolType()).thenReturn(Storage.StoragePoolType.NetworkFilesystem);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);
        Mockito.when(vmInstance.getInstanceName()).thenReturn(MOCK_VM_NAME);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        Mockito.when(clvmPoolManager.getClvmLockHostId(Mockito.eq(101L), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.eq(true))).thenReturn(currentHostId);
        Mockito.when(clvmPoolManager.transferClvmVolumeLock(Mockito.anyString(), Mockito.anyLong(),
            Mockito.anyString(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong())).thenReturn(true);

        Mockito.when(storagePoolDao.findById(clvmPoolId)).thenReturn(clvmPool);
        Mockito.when(storagePoolDao.findById(nfsPoolId)).thenReturn(nfsPool);

        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        method.invoke(volumeOrchestrator, List.of(clvmVolume, nfsVolume), destHostId, vmInstance);

        Mockito.verify(clvmPoolManager, Mockito.times(1)).transferClvmVolumeLock(
            Mockito.eq("clvm-vol-uuid"), Mockito.eq(101L), Mockito.eq("clvm-vol-path"),
            Mockito.eq(clvmPool), Mockito.eq(currentHostId), Mockito.eq(destHostId));
    }

    @Test(expected = CloudRuntimeException.class)
    public void testTransferClvmLocksForVmStart_TransferFails() throws Throwable {
        Long destHostId = 2L;
        Long currentHostId = 1L;
        Long poolId = 10L;

        VolumeVO clvmVolume = Mockito.mock(VolumeVO.class);
        Mockito.when(clvmVolume.getId()).thenReturn(101L);
        Mockito.when(clvmVolume.getPoolId()).thenReturn(poolId);
        Mockito.when(clvmVolume.getUuid()).thenReturn("vol-uuid");
        Mockito.when(clvmVolume.getPath()).thenReturn("vol-path");

        StoragePoolVO clvmPool = Mockito.mock(StoragePoolVO.class);
        Mockito.when(clvmPool.getPoolType()).thenReturn(Storage.StoragePoolType.CLVM);

        VMInstanceVO vmInstance = Mockito.mock(VMInstanceVO.class);
        Mockito.when(vmInstance.getInstanceName()).thenReturn(MOCK_VM_NAME);

        ClvmPoolManager clvmPoolManager = Mockito.mock(ClvmPoolManager.class);
        Mockito.when(clvmPoolManager.getClvmLockHostId(Mockito.eq(101L), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.eq(true))).thenReturn(currentHostId);
        Mockito.when(clvmPoolManager.transferClvmVolumeLock(Mockito.anyString(), Mockito.anyLong(),
            Mockito.anyString(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong())).thenReturn(false);

        Mockito.when(storagePoolDao.findById(poolId)).thenReturn(clvmPool);

        setField(volumeOrchestrator, "clvmPoolManager", clvmPoolManager);
        setField(volumeOrchestrator, "_storagePoolDao", storagePoolDao);

        Method method = VolumeOrchestrator.class.getDeclaredMethod(
            "transferClvmLocksForVmStart", List.class, Long.class, VMInstanceVO.class);
        method.setAccessible(true);

        try {
            method.invoke(volumeOrchestrator, List.of(clvmVolume), destHostId, vmInstance);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    @Test
    public void getTasksThrowsForLocalWithoutFlag() throws Exception {
        VolumeVO volume = new VolumeVO(Volume.Type.DATADISK, "DATA-1", 1L, 1L, 1L, 4L, Storage.ProvisioningType.THIN, 10L << 30, null, null, null);
        setField(volume, "id", 31L);
        volume.setState(Volume.State.Ready);
        volume.setPoolId(11L);
        StoragePoolVO assigned = Mockito.mock(StoragePoolVO.class);
        Mockito.when(assigned.getId()).thenReturn(12L);
        Mockito.when(storagePoolDao.findById(12L)).thenReturn(assigned);
        StoragePool destination = Mockito.mock(StoragePool.class);
        Mockito.when(destination.getId()).thenReturn(12L);
        DiskOffering local = Mockito.mock(DiskOffering.class);
        Mockito.when(local.isUseLocalStorage()).thenReturn(true);
        Mockito.when(entityMgr.findById(Mockito.eq(DiskOffering.class), Mockito.any())).thenReturn(local);
        Map<Volume, StoragePool> destinations = new HashMap<>();
        destinations.put(volume, destination);
        VirtualMachineProfile profile = Mockito.mock(VirtualMachineProfile.class);
        Method getTasks = VolumeOrchestrator.class.getDeclaredMethod("getTasks", List.class, Map.class, VirtualMachineProfile.class);
        getTasks.setAccessible(true);

        // a start never moves a local volume, even when planning was allowed to name a host without it
        for (Object allowVolumeMove : new Object[] {null, Boolean.TRUE}) {
            Mockito.lenient().when(profile.getParameter(VirtualMachineProfile.Param.AllowVolumeMove)).thenReturn(allowVolumeMove);
            InvocationTargetException e = Assert.assertThrows(InvocationTargetException.class,
                    () -> getTasks.invoke(volumeOrchestrator, Collections.singletonList(volume), destinations, profile));
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof CloudRuntimeException);
            assertTrue(e.getCause().getMessage(), e.getCause().getMessage().contains("cannot be recreated"));
        }
    }

    @Test
    public void aVolumeDeployedAsRootTakesTheRootDiskOfferingOnlyWhenItCan() throws Exception {
        VolumeApiService volumeApiService = Mockito.mock(VolumeApiService.class);
        setField(volumeOrchestrator, "_volumeApiService", volumeApiService);
        setField(volumeOrchestrator, "_volumeDao", volumeDao);
        VolumeVO kept = new VolumeVO(Type.DATADISK, "ROOT-5151", 1L, 1L, 5L, 43L, Storage.ProvisioningType.THIN, 20L << 30, null, null, null);
        setField(kept, "id", 5152L);
        Mockito.when(volumeDao.findById(5152L)).thenReturn(kept);
        VMInstanceVO vm = Mockito.mock(VMInstanceVO.class);
        Mockito.when(vm.getId()).thenReturn(MOCK_VM_ID);
        DiskOffering rootDiskOffering = Mockito.mock(DiskOffering.class);
        Mockito.when(volumeApiService.takesRootDiskOffering(kept, rootDiskOffering)).thenReturn(true);
        Mockito.when(volumeApiService.assignDiskOfferingKeepingSize(kept, rootDiskOffering)).thenReturn(kept);

        Volume root = volumeOrchestrator.attachExistingVolumeToVm(vm, 0L, kept, Type.ROOT, rootDiskOffering);

        Assert.assertEquals(Type.ROOT, root.getVolumeType());
        Assert.assertEquals(Long.valueOf(MOCK_VM_ID), root.getInstanceId());
        InOrder order = Mockito.inOrder(volumeDao, volumeApiService);
        order.verify(volumeDao).update(5152L, kept);
        order.verify(volumeApiService).assignDiskOfferingKeepingSize(kept, rootDiskOffering);
        order.verify(volumeApiService).informStorageOfDiskOfferingChange(kept, rootDiskOffering);

        Mockito.when(volumeApiService.takesRootDiskOffering(kept, rootDiskOffering)).thenReturn(false);
        volumeOrchestrator.attachExistingVolumeToVm(vm, 0L, kept, Type.ROOT, rootDiskOffering);

        Mockito.verify(volumeApiService, Mockito.times(1)).assignDiskOfferingKeepingSize(Mockito.any(), Mockito.any());
        Mockito.verify(volumeApiService, Mockito.times(1)).informStorageOfDiskOfferingChange(Mockito.any(), Mockito.any());
    }

    @Test
    public void theVolumeOfAFailedDeploymentOutlivesItsInstance() throws Exception {
        VolumeApiService volumeApiService = Mockito.mock(VolumeApiService.class);
        setField(volumeOrchestrator, "_volumeApiService", volumeApiService);
        setField(volumeOrchestrator, "_volsDao", volumeDao);
        setField(volumeOrchestrator, "_volumeDao", volumeDao);
        UserVmDao userVmDao = Mockito.mock(UserVmDao.class);
        setField(volumeOrchestrator, "_userVmDao", userVmDao);
        setField(volumeOrchestrator, "_uuidMgr", Mockito.mock(UUIDManager.class));
        UserVmVO vm = Mockito.mock(UserVmVO.class);
        Mockito.when(vm.getId()).thenReturn(MOCK_VM_ID);
        Mockito.lenient().when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        Mockito.lenient().when(userVmDao.findById(MOCK_VM_ID)).thenReturn(vm);
        VolumeVO given = new VolumeVO(Type.DATADISK, "ROOT-5151", 1L, 1L, 5L, 43L, Storage.ProvisioningType.THIN, 20L << 30, null, null, null);
        setField(given, "id", 5152L);
        given.setState(Volume.State.Ready);
        given.setPoolId(MOCK_POOL_ID);
        Mockito.when(volumeDao.findById(5152L)).thenReturn(given);
        Mockito.lenient().doAnswer(invocation -> {
            given.setInstanceId(null);
            given.setDeviceId(null);
            given.setVolumeType(Type.DATADISK);
            return null;
        }).when(volumeDao).detachVolume(5152L);
        Mockito.lenient().when(volumeDao.findByInstance(Mockito.anyLong())).thenAnswer(invocation -> Stream.of(given)
                .filter(volume -> Long.valueOf((long) invocation.getArgument(0)).equals(volume.getInstanceId())).collect(Collectors.toList()));
        volumeOrchestrator.attachExistingVolumeToVm(vm, 0L, given, Type.ROOT, Mockito.mock(DiskOffering.class));

        volumeOrchestrator.detachVolumeOfFailedDeployment(MOCK_VM_ID, 5152L);

        Mockito.verify(volumeDao).detachVolume(5152L);
        volumeOrchestrator.detachVolumeOfFailedDeployment(MOCK_VM_ID, 5152L);
        volumeOrchestrator.detachVolumeOfFailedDeployment(MOCK_VM_ID + 1, 5152L);
        Mockito.verify(volumeDao, Mockito.times(1)).detachVolume(Mockito.anyLong());
        Assert.assertEquals(Type.DATADISK, given.getVolumeType());
        Assert.assertNull(given.getInstanceId());

        volumeOrchestrator.cleanupVolumes(MOCK_VM_ID);

        Mockito.verify(volumeApiService, Mockito.never()).destroyVolume(Mockito.anyLong());
        Mockito.verify(volumeService, Mockito.never()).expungeVolumeAsync(Mockito.any());
        Mockito.verify(resourceLimitMgr, Mockito.never()).decrementVolumeResourceCount(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any());
        Assert.assertEquals(Volume.State.Ready, given.getState());
        Assert.assertEquals(Long.valueOf(43L), given.getDiskOfferingId());
    }

    @Test
    public void aDetachedFormerRootIsUntouchedWhenItsInstanceIsExpunged() throws Exception {
        VolumeApiService volumeApiService = Mockito.mock(VolumeApiService.class);
        setField(volumeOrchestrator, "_volumeApiService", volumeApiService);
        setField(volumeOrchestrator, "_volsDao", volumeDao);
        UserVmDao userVmDao = Mockito.mock(UserVmDao.class);
        setField(volumeOrchestrator, "_userVmDao", userVmDao);
        setField(volumeOrchestrator, "_uuidMgr", Mockito.mock(UUIDManager.class));
        UserVmVO vm = Mockito.mock(UserVmVO.class);
        Mockito.when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        Mockito.when(userVmDao.findById(MOCK_VM_ID)).thenReturn(vm);
        VolumeVO keptRoot = new VolumeVO(Type.DATADISK, "ROOT-" + MOCK_VM_ID, 1L, 1L, 5L, 43L, Storage.ProvisioningType.THIN, 20L << 30, null, null, null);
        setField(keptRoot, "id", 5152L);
        keptRoot.setState(Volume.State.Ready);
        keptRoot.setPoolId(MOCK_POOL_ID);
        VolumeVO attachedData = new VolumeVO(Type.DATADISK, "DATA-" + MOCK_VM_ID, 1L, 1L, 5L, 44L, Storage.ProvisioningType.THIN, 10L << 30, null, null, null);
        setField(attachedData, "id", 5153L);
        attachedData.setState(Volume.State.Ready);
        attachedData.setInstanceId(MOCK_VM_ID);
        List<VolumeVO> volumes = List.of(keptRoot, attachedData);
        Mockito.when(volumeDao.findByInstance(Mockito.anyLong())).thenAnswer(invocation -> volumes.stream()
                .filter(volume -> Long.valueOf((long) invocation.getArgument(0)).equals(volume.getInstanceId())).collect(Collectors.toList()));

        volumeOrchestrator.cleanupVolumes(MOCK_VM_ID);

        Mockito.verify(volumeDao).detachVolume(5153L);
        Mockito.verify(volumeDao, Mockito.never()).detachVolume(5152L);
        Mockito.verify(volumeApiService, Mockito.never()).destroyVolume(Mockito.anyLong());
        Mockito.verify(volumeService, Mockito.never()).expungeVolumeAsync(Mockito.any());
        Mockito.verify(resourceLimitMgr, Mockito.never()).decrementVolumeResourceCount(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any());
        Assert.assertEquals(Volume.State.Ready, keptRoot.getState());
        Assert.assertNull(keptRoot.getInstanceId());
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = findField(target.getClass(), fieldName);
        if (field == null) {
            throw new NoSuchFieldException("Field " + fieldName + " not found in " + target.getClass());
        }
        field.setAccessible(true);
        field.set(target, value);
    }

    private Field findField(Class<?> clazz, String fieldName) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        return null;
    }


    private static final long SOURCE_SNAPSHOT_ID = 61L;
    private static final long SOURCE_SIZE = 8L << 30;
    private static final long ROOT_ID = 80L;

    /** Makes a first-fit search for a pool answer a pool local to a host that the offering of the Instance cannot use. */
    private void aFirstFitPoolOfAHostTheOfferingCannotUse() {
        StoragePool eggnogLocal = Mockito.mock(StoragePool.class);
        Mockito.lenient().when(eggnogLocal.getId()).thenReturn(66L);
        Mockito.lenient().doReturn(eggnogLocal).when(volumeOrchestrator).findStoragePool(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any());
    }

    private void verifyNoPoolWasChosenOutsideTheDeployment() throws Exception {
        Mockito.verify(volumeOrchestrator, Mockito.never()).findStoragePool(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any());
        Mockito.verify(volumeOrchestrator, Mockito.never()).createVolumeFromSnapshot(Mockito.any(), Mockito.any(), Mockito.any());
    }

    /** The details of {@link #ROOT_ID}: the snapshot it is created from, when given, as the hidden detail of exactly that name. */
    private VolumeDetailsDao detailsOfTheRoot(Long snapshotId) {
        VolumeDetailsDao details = Mockito.mock(VolumeDetailsDao.class);
        List<VolumeDetailVO> rows = new ArrayList<>(List.of(new VolumeDetailVO(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM, "62", true),
                new VolumeDetailVO(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM.toUpperCase(), "63", false)));
        if (snapshotId != null) {
            rows.add(new VolumeDetailVO(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM, String.valueOf(snapshotId), false));
        }
        Mockito.lenient().when(details.findDetails(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM)).thenReturn(rows);
        ReflectionTestUtils.setField(volumeOrchestrator, "_volDetailDao", details);
        return details;
    }

    private SnapshotVO theSourceSnapshot(Snapshot.State state) {
        SnapshotVO snapshot = Mockito.mock(SnapshotVO.class);
        Mockito.lenient().when(snapshot.getId()).thenReturn(SOURCE_SNAPSHOT_ID);
        Mockito.lenient().when(snapshot.getState()).thenReturn(state);
        SnapshotDao snapshots = Mockito.mock(SnapshotDao.class);
        Mockito.lenient().when(snapshots.findById(SOURCE_SNAPSHOT_ID)).thenReturn(snapshot);
        ReflectionTestUtils.setField(volumeOrchestrator, "_snapshotDao", snapshots);
        Mockito.lenient().when(snapshot.getSize()).thenReturn(SOURCE_SIZE);
        SnapshotDataFactory snapshotsInZones = Mockito.mock(SnapshotDataFactory.class);
        Mockito.lenient().when(snapshotsInZones.getSnapshots(SOURCE_SNAPSHOT_ID, 1L)).thenReturn(List.of(Mockito.mock(SnapshotInfo.class)));
        ReflectionTestUtils.setField(volumeOrchestrator, "snapshotFactory", snapshotsInZones);
        return snapshot;
    }

    private VolumeVO aRootNotCreatedYet() {
        VolumeVO root = new VolumeVO(Volume.Type.ROOT, "web-ROOT", 1L, 2L, 3L, 4L, Storage.ProvisioningType.THIN, SOURCE_SIZE, null, null, null);
        ReflectionTestUtils.setField(root, "id", ROOT_ID);
        root.setTemplateId(30L);
        return root;
    }

    @Test
    public void aRootFromASnapshotIsAllocatedOnNoPoolAndRecordsTheSnapshotToCreateItFrom() throws Exception {
        aFirstFitPoolOfAHostTheOfferingCannotUse();
        VolumeDetailsDao details = detailsOfTheRoot(null);
        ReflectionTestUtils.setField(volumeOrchestrator, "_volsDao", volumeDao);
        Mockito.doNothing().when(volumeOrchestrator).saveVolumeDetails(Mockito.anyLong(), Mockito.anyLong());
        VolumeVO source = Mockito.mock(VolumeVO.class);
        Mockito.when(source.getSize()).thenReturn(SOURCE_SIZE);
        Mockito.when(volumeDao.findByIdIncludingRemoved(70L)).thenReturn(source);
        Mockito.when(volumeDao.persist(Mockito.any(VolumeVO.class))).thenAnswer(i -> {
            VolumeVO persisted = i.getArgument(0);
            ReflectionTestUtils.setField(persisted, "id", ROOT_ID);
            return persisted;
        });
        Snapshot snapshot = Mockito.mock(Snapshot.class);
        Mockito.when(snapshot.getId()).thenReturn(SOURCE_SNAPSHOT_ID);
        Mockito.when(snapshot.getVolumeId()).thenReturn(70L);
        DiskOffering offering = Mockito.mock(DiskOffering.class);
        VirtualMachineTemplate template = Mockito.mock(VirtualMachineTemplate.class);
        Mockito.when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        Mockito.when(template.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        Mockito.when(template.getId()).thenReturn(30L);
        VirtualMachine vm = Mockito.mock(VirtualMachine.class);
        Mockito.when(vm.getId()).thenReturn(MOCK_VM_ID);
        Mockito.when(vm.getType()).thenReturn(VirtualMachine.Type.User);
        UserVmDao userVmDao = Mockito.mock(UserVmDao.class);
        Mockito.when(userVmDao.findById(MOCK_VM_ID)).thenReturn(Mockito.mock(UserVmVO.class));
        ReflectionTestUtils.setField(volumeOrchestrator, "_userVmDao", userVmDao);

        List<DiskProfile> disks;
        try (MockedStatic<UsageEventUtils> ignored = Mockito.mockStatic(UsageEventUtils.class)) {
            disks = volumeOrchestrator.allocateTemplatedVolumes(Volume.Type.ROOT, "web-ROOT", offering, null, null, null, template, vm,
                    Mockito.mock(Account.class), null, null, snapshot);
        }

        ArgumentCaptor<VolumeVO> persisted = ArgumentCaptor.forClass(VolumeVO.class);
        Mockito.verify(volumeDao).persist(persisted.capture());
        Assert.assertEquals(Volume.State.Allocated, persisted.getValue().getState());
        Assert.assertNull(persisted.getValue().getPoolId());
        Assert.assertEquals(SOURCE_SIZE, disks.get(0).getSize());
        Mockito.verify(details).addDetail(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM, String.valueOf(SOURCE_SNAPSHOT_ID), false);
        verifyNoPoolWasChosenOutsideTheDeployment();
        Mockito.verifyNoInteractions(volumeService);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void aRootFromASnapshotIsCreatedOnThePoolTheDeploymentChoseAndNotOnAFirstFitPool() throws Exception {
        aFirstFitPoolOfAHostTheOfferingCannotUse();
        VolumeDetailsDao details = detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        SnapshotVO snapshot = theSourceSnapshot(Snapshot.State.BackedUp);
        ReflectionTestUtils.setField(volumeOrchestrator, "_volsDao", volumeDao);
        VolumeVO root = aRootNotCreatedYet();
        Mockito.when(volumeDao.findById(ROOT_ID)).thenReturn(root);
        DiskOffering offering = Mockito.mock(DiskOffering.class);
        Mockito.when(entityMgr.findById(DiskOffering.class, 4L)).thenReturn(offering);
        StoragePool localPoolOfTheChosenHost = Mockito.mock(StoragePool.class);
        Mockito.when(localPoolOfTheChosenHost.getId()).thenReturn(55L);
        PrimaryDataStore chosenStore = Mockito.mock(PrimaryDataStore.class);
        DataStoreManager dataStores = Mockito.mock(DataStoreManager.class);
        Mockito.when(dataStores.getDataStore(55L, DataStoreRole.Primary)).thenReturn(chosenStore);
        ReflectionTestUtils.setField(volumeOrchestrator, "dataStoreMgr", dataStores);
        DeployDestination dest = Mockito.mock(DeployDestination.class);
        Map<Volume, StoragePool> storageForDisks = new HashMap<>();
        storageForDisks.put(root, localPoolOfTheChosenHost);
        Mockito.when(dest.getStorageForDisks()).thenReturn(storageForDisks);
        Mockito.doReturn(Mockito.mock(VolumeInfo.class)).when(volumeOrchestrator).createVolumeFromSnapshotOn(root, snapshot, chosenStore);
        Method recreate = VolumeOrchestrator.class.getDeclaredMethod("recreateVolume", VolumeVO.class, VirtualMachineProfile.class, DeployDestination.class);
        recreate.setAccessible(true);

        Pair<VolumeVO, DataStore> created = (Pair<VolumeVO, DataStore>) recreate.invoke(volumeOrchestrator, root, Mockito.mock(VirtualMachineProfile.class), dest);

        Assert.assertSame(chosenStore, created.second());
        Mockito.verify(volumeOrchestrator).createVolumeFromSnapshotOn(root, snapshot, chosenStore);
        Mockito.verify(details).removeDetail(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM);
        verifyNoPoolWasChosenOutsideTheDeployment();
        Mockito.verify(volumeService, Mockito.never()).createVolumeFromTemplateAsync(Mockito.any(), Mockito.anyLong(), Mockito.any());
    }

    @Test
    public void theSnapshotAVolumeIsCreatedFromIsItsHiddenDetailOfExactlyThatNameAndMustStillExist() {
        VolumeVO root = aRootNotCreatedYet();
        detailsOfTheRoot(null);
        Assert.assertNull("a detail a caller could have set is not the snapshot to create the volume from", volumeOrchestrator.snapshotToCreateFrom(root));

        detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        SnapshotVO snapshot = theSourceSnapshot(Snapshot.State.BackedUp);
        Assert.assertSame(snapshot, volumeOrchestrator.snapshotToCreateFrom(root));

        theSourceSnapshot(Snapshot.State.Destroyed);
        CloudRuntimeException destroyed = Assert.assertThrows(CloudRuntimeException.class, () -> volumeOrchestrator.snapshotToCreateFrom(root));
        Assert.assertTrue(destroyed.getMessage(), destroyed.getMessage().contains("web-ROOT") && destroyed.getMessage().contains("no longer exists"));

        ReflectionTestUtils.setField(volumeOrchestrator, "_snapshotDao", Mockito.mock(SnapshotDao.class));
        CloudRuntimeException removed = Assert.assertThrows(CloudRuntimeException.class, () -> volumeOrchestrator.snapshotToCreateFrom(root));
        Assert.assertTrue(removed.getMessage(), removed.getMessage().contains("no longer exists"));
    }

    @Test
    public void theVolumesOfAFailedDeploymentAreExpungedRatherThanLeftDestroyed() throws Exception {
        ReflectionTestUtils.setField(volumeOrchestrator, "_volsDao", volumeDao);
        Mockito.doNothing().when(volumeOrchestrator).destroyVolume(Mockito.any());
        VolumeVO notCreated = Mockito.mock(VolumeVO.class);
        Mockito.when(notCreated.getId()).thenReturn(81L);
        Mockito.when(notCreated.getState()).thenReturn(Volume.State.Allocated);
        VolumeVO created = Mockito.mock(VolumeVO.class);
        Mockito.when(created.getId()).thenReturn(82L);
        Mockito.when(created.getState()).thenReturn(Volume.State.Ready);
        VolumeVO destroyed = Mockito.mock(VolumeVO.class);
        Mockito.when(destroyed.getId()).thenReturn(83L);
        Mockito.when(destroyed.getState()).thenReturn(Volume.State.Destroy);
        Mockito.when(volumeDao.findById(81L)).thenReturn(null);
        Mockito.when(volumeDao.findById(82L)).thenReturn(created);
        Mockito.when(volumeDao.findById(83L)).thenReturn(destroyed);
        VolumeInfo createdInfo = Mockito.mock(VolumeInfo.class);
        VolumeInfo destroyedInfo = Mockito.mock(VolumeInfo.class);
        Mockito.when(volumeDataFactory.getVolume(82L)).thenReturn(createdInfo);
        Mockito.when(volumeDataFactory.getVolume(83L)).thenReturn(destroyedInfo);
        for (VolumeInfo info : List.of(createdInfo, destroyedInfo)) {
            AsyncCallFuture<VolumeService.VolumeApiResult> expunged = new AsyncCallFuture<>();
            expunged.complete(new VolumeService.VolumeApiResult(info));
            Mockito.when(volumeService.expungeVolumeAsync(info)).thenReturn(expunged);
        }

        for (VolumeVO volume : List.of(notCreated, created, destroyed)) {
            volumeOrchestrator.expungeVolumeOfFailedDeployment(volume);
        }

        Mockito.verify(volumeOrchestrator).destroyVolume(notCreated);
        Mockito.verify(volumeOrchestrator).destroyVolume(created);
        Mockito.verify(volumeOrchestrator, Mockito.never()).destroyVolume(destroyed);
        Mockito.verify(volumeService).expungeVolumeAsync(createdInfo);
        Mockito.verify(volumeService).expungeVolumeAsync(destroyedInfo);
        Mockito.verify(volumeService, Mockito.times(2)).expungeVolumeAsync(Mockito.any());
    }

    @Test
    public void theSnapshotAVolumeIsCreatedFromMustBeAvailableInTheZoneOfTheVolume() {
        VolumeVO root = aRootNotCreatedYet();
        detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        theSourceSnapshot(Snapshot.State.BackedUp);
        ReflectionTestUtils.setField(volumeOrchestrator, "snapshotFactory", Mockito.mock(SnapshotDataFactory.class));

        CloudRuntimeException e = Assert.assertThrows(CloudRuntimeException.class, () -> volumeOrchestrator.snapshotToCreateFrom(root));

        Assert.assertTrue(e.getMessage(), e.getMessage().contains("web-ROOT") && e.getMessage().contains("not available in the zone"));
    }

    private void theTemplateOfTheRootIs(long size) {
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        Mockito.lenient().when(template.getSize()).thenReturn(size);
        Mockito.lenient().when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        VMTemplateDao templates = Mockito.mock(VMTemplateDao.class);
        Mockito.lenient().when(templates.findByIdIncludingRemoved(30L)).thenReturn(template);
        Mockito.lenient().when(templates.findById(30L)).thenReturn(template);
        ReflectionTestUtils.setField(volumeOrchestrator, "_templateDao", templates);
    }

    @Test
    public void aVolumeNotCreatedYetIsCreatedAtLeastAtTheSizeOfItsSnapshotOrOfItsTemplate() {
        VolumeVO root = aRootNotCreatedYet();
        detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        SnapshotVO snapshot = theSourceSnapshot(Snapshot.State.BackedUp);
        Mockito.when(snapshot.getSize()).thenReturn(10L << 30);
        Assert.assertEquals(10L << 30, volumeOrchestrator.leastSizeAtCreation(root));

        detailsOfTheRoot(null);
        theTemplateOfTheRootIs(5L << 30);
        Assert.assertEquals(5L << 30, volumeOrchestrator.leastSizeAtCreation(root));

        VolumeVO data = new VolumeVO(Volume.Type.DATADISK, "data", 1L, 2L, 3L, 4L, Storage.ProvisioningType.THIN, 1L << 30, null, null, null);
        Assert.assertEquals("a data volume", 0, volumeOrchestrator.leastSizeAtCreation(data));
        VolumeVO created = aRootNotCreatedYet();
        created.setState(Volume.State.Ready);
        Assert.assertEquals("a volume created already", 0, volumeOrchestrator.leastSizeAtCreation(created));
    }

    private StoragePool theChosenPool() {
        Mockito.lenient().when(entityMgr.findById(DiskOffering.class, 4L)).thenReturn(Mockito.mock(DiskOffering.class));
        StoragePool pool = Mockito.mock(StoragePool.class);
        Mockito.lenient().when(pool.getId()).thenReturn(55L);
        DataStoreManager dataStores = Mockito.mock(DataStoreManager.class);
        Mockito.lenient().when(dataStores.getDataStore(55L, DataStoreRole.Primary)).thenReturn(Mockito.mock(PrimaryDataStore.class));
        ReflectionTestUtils.setField(volumeOrchestrator, "dataStoreMgr", dataStores);
        return pool;
    }

    private void theLimitsOfTheAccount() {
        AccountManager accounts = Mockito.mock(AccountManager.class);
        Mockito.lenient().when(accounts.getActiveAccountById(3L)).thenReturn(Mockito.mock(Account.class));
        ReflectionTestUtils.setField(volumeOrchestrator, "_accountMgr", accounts);
        DiskOfferingDao offerings = Mockito.mock(DiskOfferingDao.class);
        Mockito.lenient().when(offerings.findByIdIncludingRemoved(4L)).thenReturn(Mockito.mock(DiskOfferingVO.class));
        ReflectionTestUtils.setField(volumeOrchestrator, "diskOfferingDao", offerings);
        ReflectionTestUtils.setField(volumeOrchestrator, "_volsDao", volumeDao);
    }

    @SuppressWarnings("unchecked")
    private Pair<VolumeVO, DataStore> recreate(VolumeVO root, StoragePool pool) throws Throwable {
        DeployDestination dest = Mockito.mock(DeployDestination.class);
        Map<Volume, StoragePool> storageForDisks = new HashMap<>();
        storageForDisks.put(root, pool);
        Mockito.lenient().when(dest.getStorageForDisks()).thenReturn(storageForDisks);
        Method recreate = VolumeOrchestrator.class.getDeclaredMethod("recreateVolume", VolumeVO.class, VirtualMachineProfile.class, DeployDestination.class);
        recreate.setAccessible(true);
        try {
            return (Pair<VolumeVO, DataStore>) recreate.invoke(volumeOrchestrator, root, Mockito.mock(VirtualMachineProfile.class), dest);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    @Test
    public void aRootFromASnapshotGrowingAtCreationPastTheAccountsLimitIsRefusedBeforeItIsCreated() throws Exception {
        VolumeVO root = aRootNotCreatedYet();
        detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        SnapshotVO snapshot = theSourceSnapshot(Snapshot.State.BackedUp);
        Mockito.when(snapshot.getSize()).thenReturn(10L << 30);
        theLimitsOfTheAccount();
        Mockito.doThrow(new ResourceAllocationException("over the primary storage limit", Resource.ResourceType.primary_storage)).when(resourceLimitMgr)
                .checkPrimaryStorageResourceLimit(Mockito.any(), Mockito.any(), Mockito.eq(2L << 30), Mockito.any(), Mockito.anyList());
        Mockito.lenient().doReturn(Mockito.mock(VolumeInfo.class)).when(volumeOrchestrator).createVolumeFromSnapshotOn(Mockito.any(), Mockito.any(), Mockito.any());
        StoragePool pool = theChosenPool();

        Assert.assertThrows(ResourceAllocationException.class, () -> recreate(root, pool));

        Mockito.verify(volumeOrchestrator, Mockito.never()).createVolumeFromSnapshotOn(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(resourceLimitMgr, Mockito.never()).incrementVolumePrimaryStorageResourceCount(Mockito.anyLong(), Mockito.any(), Mockito.anyLong(),
                Mockito.any());
    }

    @Test
    public void aRootFromATemplateGrowingAtCreationPastTheAccountsLimitIsRefusedBeforeItIsCreated() throws Exception {
        VolumeVO root = aRootNotCreatedYet();
        root.setSize(1L << 30);
        detailsOfTheRoot(null);
        theTemplateOfTheRootIs(5L << 30);
        theLimitsOfTheAccount();
        Mockito.doThrow(new ResourceAllocationException("over the primary storage limit", Resource.ResourceType.primary_storage)).when(resourceLimitMgr)
                .checkPrimaryStorageResourceLimit(Mockito.any(), Mockito.any(), Mockito.eq(4L << 30), Mockito.any(), Mockito.anyList());
        StoragePool pool = theChosenPool();

        Assert.assertThrows(ResourceAllocationException.class, () -> recreate(root, pool));

        Mockito.verify(volumeService, Mockito.never()).createVolumeFromTemplateAsync(Mockito.any(), Mockito.anyLong(), Mockito.any());
        Mockito.verify(volumeService, Mockito.never()).createVolumeAsync(Mockito.any(), Mockito.any());
    }

    @Test
    public void aRootGrowingAtCreationWithinTheAccountsLimitIsCountedBeforeItIsCreated() throws Throwable {
        VolumeVO root = aRootNotCreatedYet();
        detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        SnapshotVO snapshot = theSourceSnapshot(Snapshot.State.BackedUp);
        Mockito.when(snapshot.getSize()).thenReturn(10L << 30);
        theLimitsOfTheAccount();
        Mockito.lenient().when(volumeDao.findById(ROOT_ID)).thenReturn(root);
        Mockito.doReturn(Mockito.mock(VolumeInfo.class)).when(volumeOrchestrator).createVolumeFromSnapshotOn(Mockito.eq(root), Mockito.eq(snapshot), Mockito.any());
        StoragePool pool = theChosenPool();

        recreate(root, pool);

        Assert.assertEquals(Long.valueOf(10L << 30), root.getSize());
        InOrder order = Mockito.inOrder(resourceLimitMgr, volumeOrchestrator);
        order.verify(resourceLimitMgr).checkPrimaryStorageResourceLimit(Mockito.any(), Mockito.any(), Mockito.eq(2L << 30), Mockito.any(), Mockito.anyList());
        order.verify(resourceLimitMgr).incrementVolumePrimaryStorageResourceCount(Mockito.anyLong(), Mockito.any(), Mockito.eq(2L << 30), Mockito.any());
        order.verify(volumeOrchestrator).createVolumeFromSnapshotOn(Mockito.eq(root), Mockito.eq(snapshot), Mockito.any());
    }

    @Test
    public void anOfferingChangeOfARootPendingCreationFromASnapshotKeepsTheSnapshotToCreateItFrom() {
        VolumeDetailsDao details = detailsOfTheRoot(SOURCE_SNAPSHOT_ID);
        DiskOfferingDetailsDao offeringDetails = Mockito.mock(DiskOfferingDetailsDao.class);
        Mockito.when(offeringDetails.findDetail(9L, Volume.BANDWIDTH_LIMIT_IN_MBPS)).thenReturn(new DiskOfferingDetailVO(9L, Volume.BANDWIDTH_LIMIT_IN_MBPS, "100",
                false));
        ReflectionTestUtils.setField(volumeOrchestrator, "_diskOfferingDetailDao", offeringDetails);

        volumeOrchestrator.saveVolumeDetails(9L, ROOT_ID);

        Mockito.verify(details).addDetail(ROOT_ID, Volume.BANDWIDTH_LIMIT_IN_MBPS, "100", false);
        Mockito.verify(details, Mockito.never()).saveDetails(Mockito.anyList());
        Mockito.verify(details, Mockito.never()).removeDetails(Mockito.anyLong());
        Mockito.verify(details, Mockito.never()).removeDetail(ROOT_ID, Volume.SNAPSHOT_TO_CREATE_FROM);
    }

    private static final long VOLUME_TEMPLATE = 31L;
    private static final long INSTANCE_TEMPLATE = 32L;

    /** Attaches a volume that is on no primary storage yet to an Instance of another template. */
    private VolumeInfo createdForAnInstanceOfAnotherTemplate(Long templateId, Volume.State state) throws Exception {
        VolumeInfo volume = Mockito.mock(VolumeInfo.class);
        Mockito.lenient().when(volume.getId()).thenReturn(ROOT_ID);
        Mockito.lenient().when(volume.getTemplateId()).thenReturn(templateId);
        Mockito.lenient().when(volume.getState()).thenReturn(state);
        Mockito.lenient().when(volume.getVolumeType()).thenReturn(Volume.Type.DATADISK);
        Mockito.lenient().when(volume.getDiskOfferingId()).thenReturn(4L);
        Mockito.lenient().when(volume.getSize()).thenReturn(SOURCE_SIZE);
        Mockito.lenient().when(volume.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        VirtualMachine vm = Mockito.mock(VirtualMachine.class);
        Mockito.lenient().when(vm.getTemplateId()).thenReturn(INSTANCE_TEMPLATE);
        Mockito.lenient().when(vm.getHostId()).thenReturn(8L);
        VirtualMachineTemplate ofInstance = Mockito.mock(VirtualMachineTemplate.class);
        Mockito.lenient().when(ofInstance.getId()).thenReturn(INSTANCE_TEMPLATE);
        Mockito.lenient().when(ofInstance.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        Mockito.lenient().when(entityMgr.findById(VirtualMachineTemplate.class, INSTANCE_TEMPLATE)).thenReturn(ofInstance);
        VMTemplateVO ofVolume = Mockito.mock(VMTemplateVO.class);
        Mockito.lenient().when(ofVolume.getId()).thenReturn(VOLUME_TEMPLATE);
        Mockito.lenient().when(ofVolume.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        VMTemplateDao templates = Mockito.mock(VMTemplateDao.class);
        Mockito.lenient().when(templates.findByIdIncludingRemoved(VOLUME_TEMPLATE)).thenReturn(ofVolume);
        ReflectionTestUtils.setField(volumeOrchestrator, "_templateDao", templates);
        DiskOffering offering = Mockito.mock(DiskOffering.class);
        Mockito.lenient().when(entityMgr.findById(DiskOffering.class, 4L)).thenReturn(offering);
        StoragePool pool = Mockito.mock(StoragePool.class);
        Mockito.lenient().when(pool.getId()).thenReturn(55L);
        Mockito.lenient().when(pool.getPoolType()).thenReturn(Storage.StoragePoolType.Filesystem);
        Mockito.lenient().doReturn(pool).when(volumeOrchestrator).findStoragePool(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        DataStore store = Mockito.mock(DataStore.class);
        Mockito.lenient().when(store.getId()).thenReturn(55L);
        DataStoreManager stores = Mockito.mock(DataStoreManager.class);
        Mockito.lenient().when(stores.getDataStore(55L, DataStoreRole.Primary)).thenReturn(store);
        ReflectionTestUtils.setField(volumeOrchestrator, "dataStoreMgr", stores);
        ReflectionTestUtils.setField(volumeOrchestrator, "storageMgr", Mockito.mock(com.cloud.storage.StorageManager.class));
        ReflectionTestUtils.setField(volumeOrchestrator, "tmplFactory", templatesOnStores);
        ReflectionTestUtils.setField(volumeOrchestrator, "templatePoolDao", templatesOnPools);
        ReflectionTestUtils.setField(volumeOrchestrator, "_volsDao", volumeDao);
        TemplateInfo imageOfVolume = Mockito.mock(TemplateInfo.class, "the image of the volume's template");
        TemplateInfo imageOfInstance = Mockito.mock(TemplateInfo.class, "the image of the Instance's template");
        Mockito.lenient().when(templatesOnStores.getTemplate(VOLUME_TEMPLATE, DataStoreRole.Image)).thenReturn(templateOnImageStore ? imageOfVolume : null);
        Mockito.lenient().when(templatesOnStores.getTemplate(VOLUME_TEMPLATE, store)).thenReturn(baseOnPool);
        Mockito.lenient().when(templatesOnStores.getTemplate(INSTANCE_TEMPLATE, DataStoreRole.Image)).thenReturn(imageOfInstance);
        Mockito.lenient().when(volumeService.updateHypervisorSnapshotReserveForVolume(Mockito.any(), Mockito.anyLong(), Mockito.any())).thenReturn(volume);
        AsyncCallFuture<VolumeService.VolumeApiResult> created = new AsyncCallFuture<>();
        created.complete(new VolumeService.VolumeApiResult(volume));
        Mockito.lenient().when(volumeService.createVolumeFromTemplateAsync(Mockito.any(), Mockito.anyLong(), Mockito.any())).thenReturn(created);
        Mockito.lenient().when(volumeService.createVolumeAsync(Mockito.any(), Mockito.any())).thenReturn(created);
        Mockito.lenient().when(volumeDao.findById(ROOT_ID)).thenReturn(Mockito.mock(VolumeVO.class));
        volumeOrchestrator.createVolumeOnPrimaryStorage(vm, volume, Hypervisor.HypervisorType.KVM, null, 2L, 3L);
        return volume;
    }

    private final TemplateDataFactory templatesOnStores = Mockito.mock(TemplateDataFactory.class);
    private final VMTemplatePoolDao templatesOnPools = Mockito.mock(VMTemplatePoolDao.class);
    private final TemplateInfo baseOnPool = Mockito.mock(TemplateInfo.class, "the base on the pool");
    private boolean templateOnImageStore = true;

    @Test
    public void aVolumeOfATemplateIsCreatedFromItWhateverInstanceItIsAttachedTo() throws Exception {
        VolumeInfo volume = createdForAnInstanceOfAnotherTemplate(VOLUME_TEMPLATE, Volume.State.Allocated);

        ArgumentCaptor<TemplateInfo> image = ArgumentCaptor.forClass(TemplateInfo.class);
        Mockito.verify(volumeService).createVolumeFromTemplateAsync(Mockito.eq(volume), Mockito.eq(55L), image.capture());
        Assert.assertEquals("the image of the volume's template", image.getValue().toString());
        Mockito.verify(templatesOnStores, Mockito.never()).getTemplate(INSTANCE_TEMPLATE, DataStoreRole.Image);
    }

    @Test
    public void aVolumeOfARemovedTemplateIsCreatedFromTheBaseThePoolKeepsOfIt() throws Exception {
        templateOnImageStore = false;
        VMTemplateStoragePoolVO ref = Mockito.mock(VMTemplateStoragePoolVO.class);
        Mockito.when(ref.getState()).thenReturn(ObjectInDataStoreStateMachine.State.Ready);
        Mockito.when(templatesOnPools.findByPoolTemplate(55L, VOLUME_TEMPLATE, null)).thenReturn(ref);

        VolumeInfo volume = createdForAnInstanceOfAnotherTemplate(VOLUME_TEMPLATE, Volume.State.Allocated);

        Mockito.verify(volumeService).createVolumeFromTemplateAsync(volume, 55L, baseOnPool);
    }

    @Test
    public void aVolumeOfARemovedTemplateWithoutABaseOnThePoolIsNotCreated() {
        templateOnImageStore = false;
        CloudRuntimeException e = Assert.assertThrows(CloudRuntimeException.class, () -> createdForAnInstanceOfAnotherTemplate(VOLUME_TEMPLATE, Volume.State.Allocated));
        Assert.assertTrue(e.getMessage(), e.getMessage().contains("has been removed"));
        Mockito.verify(volumeService, Mockito.never()).createVolumeFromTemplateAsync(Mockito.any(), Mockito.anyLong(), Mockito.any());
    }

    @Test
    public void aVolumeWithoutATemplateIsCreatedEmpty() throws Exception {
        createdForAnInstanceOfAnotherTemplate(null, Volume.State.Allocated);

        Mockito.verify(volumeService).createVolumeAsync(Mockito.any(), Mockito.any());
        Mockito.verify(volumeService, Mockito.never()).createVolumeFromTemplateAsync(Mockito.any(), Mockito.anyLong(), Mockito.any());
    }
}
