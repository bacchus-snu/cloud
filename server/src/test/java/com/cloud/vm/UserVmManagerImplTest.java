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
package com.cloud.vm;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;

import org.apache.cloudstack.acl.ControlledEntity;
import org.apache.cloudstack.acl.SecurityChecker;
import org.apache.cloudstack.api.ApiCommandResourceType;
import org.apache.cloudstack.api.ApiConstants;
import org.apache.cloudstack.api.BaseCmd.HTTPMethod;
import org.apache.cloudstack.api.ResponseGenerator;
import org.apache.cloudstack.api.command.admin.systemvm.MigrateSystemVMCmd;
import org.apache.cloudstack.api.command.admin.vm.AssignVMCmd;
import org.apache.cloudstack.api.command.admin.vm.DeployVMCmdByAdmin;
import org.apache.cloudstack.api.command.admin.vm.MigrateVMCmd;
import org.apache.cloudstack.api.command.admin.vm.MigrateVirtualMachineWithVolumeCmd;
import org.apache.cloudstack.api.command.admin.vm.RecoverVMCmd;
import org.apache.cloudstack.api.command.user.vm.CreateVMFromBackupCmd;
import org.apache.cloudstack.api.command.user.vm.BaseDeployVMCmd;
import org.apache.cloudstack.api.command.user.vm.DeployVMCmd;
import org.apache.cloudstack.api.command.user.vm.DeployVnfApplianceCmd;
import org.apache.cloudstack.api.command.user.vm.DestroyVMCmd;
import org.apache.cloudstack.api.command.user.vm.ResetVMSSHKeyCmd;
import org.apache.cloudstack.api.command.user.vm.ResetVMUserDataCmd;
import org.apache.cloudstack.api.command.user.vm.RestoreVMCmd;
import org.apache.cloudstack.api.command.user.vm.ScaleVMCmd;
import org.apache.cloudstack.api.command.user.vm.StartVMCmd;
import org.apache.cloudstack.api.command.user.vm.UpdateVMCmd;
import org.apache.cloudstack.api.command.user.vm.UpdateVmNicCmd;
import org.apache.cloudstack.api.command.user.vm.UpgradeVMCmd;
import org.apache.cloudstack.api.command.user.volume.ResizeVolumeCmd;
import org.apache.cloudstack.api.response.SystemVmResponse;
import org.apache.cloudstack.api.response.UserVmResponse;
import org.apache.cloudstack.auth.SignInProviderLinks;
import org.apache.cloudstack.backup.BackupManager;
import org.apache.cloudstack.backup.BackupProvider;
import org.apache.cloudstack.backup.Backup;
import org.apache.cloudstack.backup.BackupVO;
import org.apache.cloudstack.backup.dao.BackupDao;
import org.apache.cloudstack.backup.dao.BackupScheduleDao;
import org.apache.cloudstack.context.CallContext;
import org.apache.cloudstack.engine.orchestration.service.NetworkOrchestrationService;
import org.apache.cloudstack.engine.orchestration.service.VolumeOrchestrationService;
import org.apache.cloudstack.engine.subsystem.api.storage.SnapshotInfo;
import org.apache.cloudstack.engine.subsystem.api.storage.SnapshotDataFactory;
import org.apache.cloudstack.engine.subsystem.api.storage.PrimaryDataStore;
import org.apache.cloudstack.engine.subsystem.api.storage.Scope;
import org.apache.cloudstack.engine.subsystem.api.storage.VolumeDataFactory;
import org.apache.cloudstack.engine.subsystem.api.storage.VolumeInfo;
import org.apache.cloudstack.engine.subsystem.api.storage.VolumeService;
import org.apache.cloudstack.framework.config.ConfigKey;
import org.apache.cloudstack.framework.config.ValidatedConfigKey;
import org.apache.cloudstack.framework.config.impl.ConfigDepotImpl;
import org.apache.cloudstack.framework.jobs.impl.AsyncJobVO;
import org.apache.cloudstack.resourcelimit.Reserver;
import org.apache.cloudstack.snapshot.SnapshotHelper;
import org.apache.cloudstack.storage.datastore.db.PrimaryDataStoreDao;
import org.apache.cloudstack.storage.datastore.db.StoragePoolVO;
import org.apache.cloudstack.storage.template.VnfTemplateManager;
import org.apache.cloudstack.userdata.UserDataManager;
import org.apache.cloudstack.vm.UnmanagedVMsManager;
import org.apache.cloudstack.storage.datastore.db.TemplateDataStoreDao;
import org.apache.cloudstack.storage.datastore.db.TemplateDataStoreVO;
import org.apache.cloudstack.vm.lease.VMLeaseManager;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.acl.DomainChecker;
import com.cloud.alert.AlertManager;
import com.cloud.api.ApiDBUtils;
import com.cloud.api.query.dao.ServiceOfferingJoinDao;
import com.cloud.api.query.vo.ServiceOfferingJoinVO;
import com.cloud.capacity.CapacityManager;
import com.cloud.configuration.Resource;
import com.cloud.dc.DataCenter;
import com.cloud.dc.DataCenterVO;
import com.cloud.dc.dao.DataCenterDao;
import com.cloud.dc.dao.DedicatedResourceDao;
import com.cloud.deploy.DataCenterDeployment;
import com.cloud.deploy.DeployDestination;
import com.cloud.deploy.DeploymentPlanner;
import com.cloud.deploy.DeploymentPlanningManager;
import com.cloud.deploy.PlacementRequest;
import com.cloud.deploy.PlacementService;
import com.cloud.deploy.PlacementVerdict;
import com.cloud.domain.Domain;
import com.cloud.domain.DomainVO;
import com.cloud.domain.dao.DomainDao;
import com.cloud.event.ActionEventUtils;
import com.cloud.event.UsageEventUtils;
import com.cloud.event.dao.UsageEventDao;
import com.cloud.exception.InsufficientAddressCapacityException;
import com.cloud.exception.InsufficientCapacityException;
import com.cloud.exception.InsufficientServerCapacityException;
import com.cloud.exception.InvalidParameterValueException;
import com.cloud.exception.PermissionDeniedException;
import com.cloud.exception.ResourceAllocationException;
import com.cloud.exception.ResourceUnavailableException;
import com.cloud.exception.VolumeMoveRequiredException;
import com.cloud.host.Host;
import com.cloud.host.HostVO;
import com.cloud.host.dao.HostDao;
import com.cloud.hypervisor.Hypervisor;
import com.cloud.network.Network;
import com.cloud.network.NetworkModel;
import com.cloud.network.as.AutoScaleManager;
import com.cloud.network.dao.FirewallRulesDao;
import com.cloud.network.dao.IPAddressDao;
import com.cloud.network.dao.IPAddressVO;
import com.cloud.network.dao.LoadBalancerVMMapDao;
import com.cloud.network.dao.LoadBalancerVMMapVO;
import com.cloud.network.dao.NetworkDao;
import com.cloud.network.dao.NetworkVO;
import com.cloud.network.dao.PhysicalNetworkDao;
import com.cloud.network.dao.PhysicalNetworkVO;
import com.cloud.network.element.UserDataServiceProvider;
import com.cloud.network.guru.NetworkGuru;
import com.cloud.network.router.VpcVirtualNetworkApplianceManager;
import com.cloud.network.rules.FirewallRuleVO;
import com.cloud.network.rules.PortForwardingRule;
import com.cloud.network.rules.dao.PortForwardingRulesDao;
import com.cloud.network.security.SecurityGroupManager;
import com.cloud.network.security.SecurityGroupVO;
import com.cloud.offering.DiskOffering;
import com.cloud.offering.NetworkOffering;
import com.cloud.offering.ServiceOffering;
import com.cloud.offerings.NetworkOfferingVO;
import com.cloud.offerings.dao.NetworkOfferingDao;
import com.cloud.org.Grouping;
import com.cloud.projects.ProjectVO;
import com.cloud.projects.dao.ProjectDao;
import com.cloud.resource.ResourceManager;
import com.cloud.resource.ResourceService;
import com.cloud.resourcelimit.CheckedReservation;
import com.cloud.server.ManagementService;
import com.cloud.service.ServiceOfferingVO;
import com.cloud.service.dao.ServiceOfferingDao;
import com.cloud.service.dao.ServiceOfferingDetailsDao;
import com.cloud.storage.DiskOfferingVO;
import com.cloud.storage.GuestOSVO;
import com.cloud.storage.ScopeType;
import com.cloud.storage.SnapshotVO;
import com.cloud.storage.Storage;
import com.cloud.storage.StorageManager;
import com.cloud.storage.StoragePool;
import com.cloud.storage.StorageService;
import com.cloud.storage.Snapshot;
import com.cloud.storage.VMTemplateVO;
import com.cloud.storage.VMTemplateZoneVO;
import com.cloud.storage.Volume;
import com.cloud.storage.VolumeApiService;
import com.cloud.storage.VolumeApiServiceImpl;
import com.cloud.storage.VolumeVO;
import com.cloud.storage.dao.DiskGpuImageDao;
import com.cloud.storage.dao.DiskOfferingDao;
import com.cloud.storage.dao.GuestOSDao;
import com.cloud.storage.dao.SnapshotDao;
import com.cloud.storage.dao.SnapshotPolicyDao;
import com.cloud.storage.dao.VMTemplateDao;
import com.cloud.storage.dao.VMTemplateZoneDao;
import com.cloud.storage.dao.VolumeDao;
import com.cloud.tags.dao.ResourceTagDao;
import com.cloud.template.VirtualMachineTemplate;
import com.cloud.user.Account;
import com.cloud.user.AccountDetailVO;
import com.cloud.user.AccountDetailsDao;
import com.cloud.user.AccountManager;
import com.cloud.user.AccountService;
import com.cloud.user.AccountVO;
import com.cloud.user.ResourceLimitService;
import com.cloud.user.SSHKeyPairVO;
import com.cloud.user.User;
import com.cloud.user.UserData;
import com.cloud.user.UserDataVO;
import com.cloud.user.UserVO;
import com.cloud.user.dao.AccountDao;
import com.cloud.user.dao.SSHKeyPairDao;
import com.cloud.user.dao.UserDao;
import com.cloud.user.dao.UserDataDao;
import com.cloud.uservm.UserVm;
import com.cloud.utils.Pair;
import com.cloud.utils.db.EntityManager;
import com.cloud.utils.db.GlobalLock;
import com.cloud.utils.db.Transaction;
import com.cloud.utils.db.TransactionCallback;
import com.cloud.utils.db.TransactionCallbackWithException;
import com.cloud.utils.db.TransactionCallbackWithExceptionNoReturn;
import com.cloud.utils.db.UUIDManager;
import com.cloud.utils.exception.CloudRuntimeException;
import com.cloud.utils.exception.ExceptionProxyObject;
import com.cloud.utils.fsm.NoTransitionException;
import com.cloud.vm.dao.NicDao;
import com.cloud.vm.dao.UserVmDao;
import com.cloud.vm.dao.VMInstanceDao;
import com.cloud.vm.dao.VMInstanceDetailsDao;
import com.cloud.vm.snapshot.VMSnapshotVO;
import com.cloud.vm.snapshot.dao.VMSnapshotDao;

@RunWith(MockitoJUnitRunner.class)
public class UserVmManagerImplTest {

    @Spy
    @InjectMocks
    private UserVmManagerImpl userVmManagerImpl = new UserVmManagerImpl();

    @Mock
    private PlacementService placementService;

    @Mock
    private VolumeOrchestrationService volumeOrchestrationService;

    @Mock
    private AlertManager alertManager;

    @Mock
    private ServiceOfferingDao _serviceOfferingDao;

    @Mock
    private DiskOfferingDao diskOfferingDao;

    @Mock
    private DataCenterDao _dcDao;

    @Mock
    private DataCenterVO _dcMock;

    @Mock
    protected NicDao nicDao;

    @Mock
    private NetworkDao _networkDao;

    @Mock
    private NetworkOrchestrationService _networkMgr;

    @Mock
    private NetworkVO networkMock;

    @Mock
    private GuestOSDao guestOSDao;

    @Mock
    private UserVmDao userVmDao;

    @Mock
    private UpdateVMCmd updateVmCommand;

    @Mock
    private UpdateVmNicCmd updateVmNicCmd;

    @Mock
    private AccountManager accountManager;

    @Mock
    private ResourceTagDao resourceTagDao;
    @Mock
    private DiskGpuImageDao diskGpuImageDao;

    @Mock
    private AccountService accountService;

    @Mock
    private EntityManager entityManager;

    @Mock
    private VMInstanceDetailsDao vmInstanceDetailsDao;

    @Mock
    private UserVmVO userVmVoMock;

    @Mock
    private NetworkModel networkModel;

    @Mock
    private VpcVirtualNetworkApplianceManager virtualNetworkApplianceMock;

    @Mock
    private Account accountMock;

    @Mock
    private AccountVO callerAccount;

    @Mock
    private UserVO callerUser;

    @Mock
    private NicVO nicMock;

    @Mock
    private VMTemplateDao templateDao;

    @Mock
    private AccountDao accountDao;

    @Mock
    private UserDao userDao;

    @Mock
    private AccountDetailsDao accountDetailsDao;

    @Mock
    ResourceLimitService resourceLimitMgr;

    @Mock
    VolumeApiService volumeApiService;

    @Mock
    UserDataDao userDataDao;

    @Mock
    PrimaryDataStoreDao primaryDataStoreDao;

    @Mock
    BackupDao backupDao;

    @Mock
    BackupManager backupManager;

    @Mock
    VirtualMachineManager virtualMachineManager;

    @Mock
    DeploymentPlanningManager planningManager;

    @Mock
    HostDao hostDao;

    @Mock
    private VolumeVO volumeVOMock;

    @Mock
    private VolumeDao volumeDaoMock;

    @Mock
    private SnapshotDao snapshotDaoMock;

    @Mock
    private VMSnapshotDao vmSnapshotDaoMock;

    @Mock
    private VMLeaseManager vmLeaseManager;

    @Mock
    private TemplateDataStoreDao templateDataStoreDao;

    @Mock
    AccountVO account;

    @Mock
    VMTemplateVO vmTemplateVoMock;

    @Mock
    ManagementService managementServiceMock;

    @Mock
    AssignVMCmd assignVmCmdMock;

    @Mock
    PortForwardingRulesDao portForwardingRulesDaoMock;

    @Mock
    List<PortForwardingRule> portForwardingRulesListMock;

    @Mock
    FirewallRulesDao firewallRulesDaoMock;

    @Mock
    List<FirewallRuleVO> firewallRuleVoListMock;

    @Mock
    LoadBalancerVMMapDao loadBalancerVmMapDaoMock;

    @Mock
    List<LoadBalancerVMMapVO> loadBalancerVmMapVoListMock;

    @Mock
    IPAddressDao ipAddressDaoMock;

    @Mock
    IPAddressVO ipAddressVoMock;

    @Mock
    VirtualMachineTemplate virtualMachineTemplateMock;

    @Mock
    VirtualMachineProfileImpl virtualMachineProfileMock;

    @Mock
    List<NetworkVO> networkVoListMock;

    @Mock
    SecurityGroupManager securityGroupManagerMock;

    @Mock
    NetworkOfferingDao networkOfferingDaoMock;

    @Mock
    NetworkOfferingVO networkOfferingVoMock;

    @Mock
    List<NetworkOfferingVO> networkOfferingVoListMock;

    @Mock
    PhysicalNetworkDao physicalNetworkDaoMock;

    @Mock
    SecurityGroupVO securityGroupVoMock;

    @Mock
    DomainDao domainDaoMock;

    @Mock
    DomainVO domainVoMock;

    @Mock
    SnapshotVO snapshotVoMock;

    @Mock
    ServiceOfferingVO serviceOfferingVoMock;

    @Mock
    private ServiceOfferingVO serviceOffering;

    @Mock
    UserDataManager userDataManager;

    @Mock
    VirtualMachineProfile virtualMachineProfile;

    @Mock
    VirtualMachineTemplate templateMock;

    @Mock
    VnfTemplateManager vnfTemplateManager;

    @Mock
    ServiceOfferingJoinDao serviceOfferingJoinDao;

    @Mock
    SSHKeyPairDao sshKeyPairDao;

    @Mock
    private BackupProvider backupProviderMock;

    @Mock
    private VMInstanceVO vmInstanceMock;

    @Mock
    StorageManager storageManager;

    @Mock
    private VolumeDataFactory volumeDataFactory;

    @Mock
    private VolumeInfo volumeInfo;

    @Mock
    private SnapshotVO snapshotMock;

    @Mock
    private PrimaryDataStore primaryDataStore;

    @Mock
    private Scope scopeMock;

    @Mock
    private AutoScaleManager autoScaleManager;

    @Mock
    private UUIDManager uuidMgr;


    @Mock
    private SnapshotPolicyDao snapshotPolicyDao;

    @Mock
    private BackupScheduleDao backupScheduleDao;

    MockedStatic<UnmanagedVMsManager> unmanagedVMsManagerMockedStatic;

    @Mock
    ServiceOfferingDetailsDao serviceOfferingDetailsDao;

    @Mock
    ProjectDao projectDao;

    @Mock
    VMInstanceDao vmInstanceDaoMock;

    private static final long vmId = 1L;
    private static final long zoneId = 2L;
    private static final long accountId = 3L;
    private static final long nicId = 4L;
    private static final long networkId = 5L;
    private static final long serviceOfferingId = 10L;
    private static final long templateId = 11L;
    private static final long volumeId = 1L;
    private static final long snashotId = 1L;
    private static final String vmUuid = UUID.randomUUID().toString();

    private static final long GiB_TO_BYTES = 1024 * 1024 * 1024;

    private Map<String, String> customParameters = new HashMap<>();

    String[] detailsConstants = {VmDetailConstants.MEMORY, VmDetailConstants.CPU_NUMBER, VmDetailConstants.CPU_SPEED};

    private DiskOfferingVO smallerDisdkOffering = prepareDiskOffering(5L * GiB_TO_BYTES, 1L, 1L, 2L);
    private DiskOfferingVO largerDisdkOffering = prepareDiskOffering(10L * GiB_TO_BYTES, 2L, 10L, 20L);
    Class<InvalidParameterValueException> expectedInvalidParameterValueException = InvalidParameterValueException.class;
    Class<CloudRuntimeException> expectedCloudRuntimeException = CloudRuntimeException.class;

    private Map<ConfigKey, Object> originalConfigValues = new HashMap<>();


    private void updateDefaultConfigValue(final ConfigKey configKey, final Object o, boolean revert) {
        try {
            final String name = "_defaultValue";
            Field f = ConfigKey.class.getDeclaredField(name);
            f.setAccessible(true);
            String stringVal = String.valueOf(o);
            if (!revert) {
                originalConfigValues.putIfAbsent(configKey, f.get(configKey));
            }
            f.set(configKey, stringVal);
        } catch (IllegalAccessException | NoSuchFieldException  e) {
            Assert.fail("Failed to mock config " + configKey.key() + " value due to " + e.getMessage());
        }
    }

    @Before
    public void beforeTest() {
        userVmManagerImpl.resourceLimitService = resourceLimitMgr;

        Mockito.when(updateVmCommand.getId()).thenReturn(vmId);

        when(_dcDao.findById(anyLong())).thenReturn(_dcMock);

        Mockito.when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);

        Mockito.when(callerAccount.getType()).thenReturn(Account.Type.ADMIN);
        CallContext.register(callerUser, callerAccount);
        // offering mocks have a vGPU profile (0L); the tests of GPU images call the check itself
        lenient().doNothing().when(userVmManagerImpl).checkGpuImage(any(), any(), any());

        customParameters.put(VmDetailConstants.ROOT_DISK_SIZE, "123");
        customParameters.put(VmDetailConstants.MEMORY, "2048");
        customParameters.put(VmDetailConstants.CPU_NUMBER, "4");
        customParameters.put(VmDetailConstants.CPU_SPEED, "1000");

        lenient().doNothing().when(resourceLimitMgr).incrementResourceCount(anyLong(), any(Resource.ResourceType.class));
        lenient().doNothing().when(resourceLimitMgr).decrementResourceCount(anyLong(), any(Resource.ResourceType.class), anyLong());

        Mockito.when(virtualMachineProfile.getId()).thenReturn(vmId);
        unmanagedVMsManagerMockedStatic = mockStatic(UnmanagedVMsManager.class);
    }

    @After
    public void afterTest() {
        CallContext.unregister();
        unmanagedVMsManagerMockedStatic.close();
        for (Map.Entry<ConfigKey, Object> entry : originalConfigValues.entrySet()) {
            updateDefaultConfigValue(entry.getKey(), entry.getValue(), true);
        }
    }

    @Test
    public void validateGuestOsIdForUpdateVirtualMachineCommandTestOsTypeNull() {
        Mockito.when(updateVmCommand.getOsTypeId()).thenReturn(null);
        userVmManagerImpl.validateGuestOsIdForUpdateVirtualMachineCommand(updateVmCommand);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void validateGuestOsIdForUpdateVirtualMachineCommandTestOsTypeNotFound() {
        Mockito.when(updateVmCommand.getOsTypeId()).thenReturn(1L);

        userVmManagerImpl.validateGuestOsIdForUpdateVirtualMachineCommand(updateVmCommand);
    }

    @Test
    public void validateGuestOsIdForUpdateVirtualMachineCommandTestOsTypeFound() {
        Mockito.when(updateVmCommand.getOsTypeId()).thenReturn(1L);
        Mockito.when(guestOSDao.findById(1L)).thenReturn(Mockito.mock(GuestOSVO.class));

        userVmManagerImpl.validateGuestOsIdForUpdateVirtualMachineCommand(updateVmCommand);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void validateInputsAndPermissionForUpdateVirtualMachineCommandTestVmNotFound() {
        Mockito.when(userVmDao.findById(vmId)).thenReturn(null);

        userVmManagerImpl.validateInputsAndPermissionForUpdateVirtualMachineCommand(updateVmCommand);
    }

    private ServiceOfferingVO getSvcoffering(int ramSize) {
        String name = "name";
        String displayText = "displayText";
        int cpu = 1;
        int speed = 128;

        boolean ha = false;

        ServiceOfferingVO serviceOffering = new ServiceOfferingVO(name, cpu, ramSize, speed, null, null, ha, displayText, false, null,
                false);
        serviceOffering.setDiskOfferingId(1L);
        return serviceOffering;
    }

    @Test
    public void validateInputsAndPermissionForUpdateVirtualMachineCommandTest() {
        Mockito.doNothing().when(userVmManagerImpl).validateGuestOsIdForUpdateVirtualMachineCommand(updateVmCommand);

        CallContext callContextMock = Mockito.mock(CallContext.class);

        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();

        ServiceOffering offering = getSvcoffering(512);
        Mockito.lenient().when(_serviceOfferingDao.findById(Mockito.anyLong(), Mockito.anyLong())).thenReturn((ServiceOfferingVO) offering);
        Mockito.lenient().doNothing().when(accountManager).checkAccess(accountMock, null, true, userVmVoMock);
        userVmManagerImpl.validateInputsAndPermissionForUpdateVirtualMachineCommand(updateVmCommand);

        Mockito.verify(userVmManagerImpl).validateGuestOsIdForUpdateVirtualMachineCommand(updateVmCommand);
        Mockito.verify(accountManager).checkAccess(callerAccount, null, true, userVmVoMock);
    }

    @Test
    public void updateVirtualMachineTestDisplayChanged() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        ServiceOffering offering = getSvcoffering(512);
        Mockito.when(_serviceOfferingDao.findById(Mockito.anyLong(), Mockito.anyLong())).thenReturn((ServiceOfferingVO) offering);
        Mockito.when(userVmVoMock.isDisplay()).thenReturn(true);
        Mockito.doNothing().when(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);
        Mockito.when(updateVmCommand.getUserdataId()).thenReturn(null);
        userVmManagerImpl.updateVirtualMachine(updateVmCommand);
        verifyMethodsThatAreAlwaysExecuted();

        Mockito.verify(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);
        Mockito.verify(vmInstanceDetailsDao, times(0)).removeDetail(anyLong(), anyString());
    }

    @Test
    public void updateVirtualMachineTestCleanUpTrue() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        ServiceOffering offering = getSvcoffering(512);
        Mockito.when(_serviceOfferingDao.findById(Mockito.anyLong(), Mockito.anyLong())).thenReturn((ServiceOfferingVO) offering);
        Mockito.when(updateVmCommand.isCleanupDetails()).thenReturn(true);
        Mockito.lenient().doNothing().when(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);

        Mockito.when(updateVmCommand.getUserdataId()).thenReturn(null);

        prepareExistingDetails(vmId, "userdetail");

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);
        verifyMethodsThatAreAlwaysExecuted();
        Mockito.verify(vmInstanceDetailsDao).removeDetail(vmId, "userdetail");
        Mockito.verify(vmInstanceDetailsDao, times(0)).removeDetail(vmId, "systemdetail");
        Mockito.verify(userVmManagerImpl, times(0)).updateDisplayVmFlag(false, vmId, userVmVoMock);
    }

    @Test
    public void updateVirtualMachineTestCleanUpTrueAndDetailEmpty() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        prepareAndExecuteMethodDealingWithDetails(true, true);
    }

    @Test
    public void updateVirtualMachineTestCleanUpTrueAndDetailsNotEmpty() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        prepareAndExecuteMethodDealingWithDetails(true, false);
    }

    @Test
    public void updateVirtualMachineTestCleanUpFalseAndDetailsNotEmpty() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        prepareAndExecuteMethodDealingWithDetails(false, true);
    }

    @Test
    public void updateVirtualMachineTestCleanUpFalseAndDetailsEmpty() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        Mockito.doNothing().when(userVmManagerImpl).verifyVmLimits(Mockito.any(), Mockito.anyMap());
        prepareAndExecuteMethodDealingWithDetails(false, false);
    }

    private List<VMInstanceDetailVO> prepareExistingDetails(Long vmId, String... existingDetailKeys) {
        List<VMInstanceDetailVO> existingDetails = new ArrayList<>();
        for (String detail : existingDetailKeys) {
            existingDetails.add(new VMInstanceDetailVO(vmId, detail, "foo", true));
        }
        existingDetails.add(new VMInstanceDetailVO(vmId, "systemdetail", "bar", false));
        Mockito.when(vmInstanceDetailsDao.listDetails(vmId)).thenReturn(existingDetails);
        return existingDetails;
    }

    private void prepareAndExecuteMethodDealingWithDetails(boolean cleanUpDetails, boolean isDetailsEmpty) throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        configureDoNothingForMethodsThatWeDoNotWantToTest();

        ServiceOffering offering = getSvcoffering(512);
        Mockito.when(_serviceOfferingDao.findById(Mockito.anyLong(), Mockito.anyLong())).thenReturn((ServiceOfferingVO) offering);
        ServiceOfferingVO currentServiceOffering = Mockito.mock(ServiceOfferingVO.class);
        Mockito.lenient().when(currentServiceOffering.getCpu()).thenReturn(1);
        Mockito.lenient().when(currentServiceOffering.getRamSize()).thenReturn(512);

        List<NicVO> nics = new ArrayList<>();
        NicVO nic1 = mock(NicVO.class);
        NicVO nic2 = mock(NicVO.class);
        nics.add(nic1);
        nics.add(nic2);
        when(this.nicDao.listByVmId(Mockito.anyLong())).thenReturn(nics);
        when(_networkDao.findById(anyLong())).thenReturn(networkMock);
        lenient().doNothing().when(_networkMgr).saveExtraDhcpOptions(anyString(), anyLong(), anyMap());
        HashMap<String, String> details = new HashMap<>();
        if(!isDetailsEmpty) {
            details.put("newdetail", "foo");
        }
        prepareExistingDetails(vmId, "existingdetail");
        Mockito.when(updateVmCommand.getUserdataId()).thenReturn(null);
        Mockito.when(updateVmCommand.getDetails()).thenReturn(details);
        Mockito.when(updateVmCommand.isCleanupDetails()).thenReturn(cleanUpDetails);
        configureDoNothingForDetailsMethod();

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);
        verifyMethodsThatAreAlwaysExecuted();

        Mockito.verify(userVmVoMock, times(cleanUpDetails || isDetailsEmpty ? 0 : 1)).setDetails(details);
        Mockito.verify(vmInstanceDetailsDao, times(cleanUpDetails ? 1 : 0)).removeDetail(vmId, "existingdetail");
        Mockito.verify(vmInstanceDetailsDao, times(0)).removeDetail(vmId, "systemdetail");
        Mockito.verify(userVmDao, times(cleanUpDetails || isDetailsEmpty ? 0 : 1)).saveDetails(userVmVoMock);
        Mockito.verify(userVmManagerImpl, times(0)).updateDisplayVmFlag(false, vmId, userVmVoMock);
    }

    private void configureDoNothingForDetailsMethod() {
        Mockito.lenient().doNothing().when(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);
        Mockito.doNothing().when(vmInstanceDetailsDao).removeDetail(anyLong(), anyString());
        Mockito.doNothing().when(userVmDao).saveDetails(userVmVoMock);
    }

    @SuppressWarnings("unchecked")
    private void verifyMethodsThatAreAlwaysExecuted() throws ResourceUnavailableException, InsufficientCapacityException {
        Mockito.verify(userVmManagerImpl).validateInputsAndPermissionForUpdateVirtualMachineCommand(updateVmCommand);
        Mockito.verify(userVmManagerImpl).getSecurityGroupIdList(updateVmCommand);

        Mockito.verify(userVmManagerImpl).updateVirtualMachine(nullable(Long.class), nullable(String.class), nullable(String.class), nullable(Boolean.class),
                nullable(Boolean.class), nullable(Boolean.class), nullable(Long.class),
                nullable(String.class), nullable(Long.class), nullable(String.class), nullable(Boolean.class), nullable(HTTPMethod.class), nullable(String.class), nullable(String.class), nullable(String.class), nullable(List.class),
                nullable(Map.class));

    }

    private void configureDoNothingForMethodsThatWeDoNotWantToTest() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        Mockito.doNothing().when(userVmManagerImpl).validateInputsAndPermissionForUpdateVirtualMachineCommand(updateVmCommand);
        Mockito.doReturn(new ArrayList<Long>()).when(userVmManagerImpl).getSecurityGroupIdList(updateVmCommand);

        Mockito.lenient().doReturn(Mockito.mock(UserVm.class)).when(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), Mockito.anyString(), Mockito.anyString(), Mockito.anyBoolean(),
                Mockito.anyBoolean(), Mockito.anyBoolean(), Mockito.anyLong(), Mockito.anyString(), Mockito.anyLong(), Mockito.anyString(), Mockito.anyBoolean(), Mockito.any(HTTPMethod.class), Mockito.anyString(), Mockito.anyString(),
                Mockito.anyString(), anyList(), Mockito.any());

        Mockito.doNothing().when(userVmManagerImpl).validateIfVmSupportsMigration(Mockito.any(), Mockito.anyLong());
        Mockito.doNothing().when(userVmManagerImpl).validateOldAndNewAccounts(Mockito.nullable(Account.class), Mockito.nullable(Account.class), Mockito.anyLong(), Mockito.nullable(String.class), Mockito.nullable(Long.class));
        Mockito.doNothing().when(userVmManagerImpl).validateIfVmHasNoRules(Mockito.any(), Mockito.anyLong());
        Mockito.doNothing().when(userVmManagerImpl).removeInstanceFromInstanceGroup(Mockito.anyLong());
        Mockito.doNothing().when(userVmManagerImpl).validateIfNewOwnerHasAccessToTemplate(Mockito.any(), Mockito.any(), Mockito.any());

        Mockito.doNothing().when(userVmManagerImpl).updateVmOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doNothing().when(userVmManagerImpl).updateVolumesOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doNothing().when(userVmManagerImpl).updateVmNetwork(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());

        Mockito.doNothing().when(userVmManagerImpl).resourceCountIncrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressValid() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(0, "01:23:45:67:89:ab", "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressNull() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, null, "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressBlank() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, " ", "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressEmpty() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, "", "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressNotValidOption1() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, "abcdef:gh:ij:kl", "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressNotValidOption2() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, "01:23:45:67:89:", "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressNotValidOption3() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, "01:23:45:67:89:az", "01:23:45:67:89:ab");
    }

    @Test
    public void validateOrReplaceMacAddressTestMacAddressNotValidOption4() throws InsufficientAddressCapacityException {
        configureValidateOrReplaceMacAddressTest(1, "@1:23:45:67:89:ab", "01:23:45:67:89:ab");
    }

    private void configureValidateOrReplaceMacAddressTest(int times, String macAddress, String expectedMacAddress) throws InsufficientAddressCapacityException {
        Mockito.when(networkModel.getNextAvailableMacAddressInNetwork(Mockito.anyLong())).thenReturn(expectedMacAddress);

        String returnedMacAddress = userVmManagerImpl.validateOrReplaceMacAddress(macAddress, networkMock);

        Mockito.verify(networkModel, times(times)).getNextAvailableMacAddressInNetwork(Mockito.anyLong());
        assertEquals(expectedMacAddress, returnedMacAddress);
    }

    @Test
    public void testValidatekeyValuePair() {
        assertTrue(userVmManagerImpl.isValidKeyValuePair("is-a-template=true\nHVM-boot-policy=\nPV-bootloader=pygrub\nPV-args=hvc0"));
        assertTrue(userVmManagerImpl.isValidKeyValuePair("is-a-template=true HVM-boot-policy= PV-bootloader=pygrub PV-args=hvc0"));
        assertTrue(userVmManagerImpl.isValidKeyValuePair("nvp.vm-uuid=34b3d5ea-1c25-4bb0-9250-8dc3388bfa9b"));
        assertFalse(userVmManagerImpl.isValidKeyValuePair("key"));
        //key-1=value1, param:key-2=value2, my.config.v0=False"
        assertTrue(userVmManagerImpl.isValidKeyValuePair("key-1=value1"));
        assertTrue(userVmManagerImpl.isValidKeyValuePair("param:key-2=value2"));
        assertTrue(userVmManagerImpl.isValidKeyValuePair("my.config.v0=False"));
    }

    @Test
    public void configureCustomRootDiskSizeTest() {
        String vmDetailsRootDiskSize = "123";
        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.ROOT_DISK_SIZE, vmDetailsRootDiskSize);
        long expectedRootDiskSize = 123L * GiB_TO_BYTES;
        long offeringRootDiskSize = 0L;
        prepareAndRunConfigureCustomRootDiskSizeTest(customParameters, expectedRootDiskSize, 1, offeringRootDiskSize);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void configureCustomRootDiskSizeTestExpectExceptionZero() {
        String vmDetailsRootDiskSize = "0";
        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.ROOT_DISK_SIZE, vmDetailsRootDiskSize);
        long expectedRootDiskSize = 0L;
        long offeringRootDiskSize = 0L;
        prepareAndRunConfigureCustomRootDiskSizeTest(customParameters, expectedRootDiskSize, 1, offeringRootDiskSize);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void configureCustomRootDiskSizeTestExpectExceptionNegativeNum() {
        String vmDetailsRootDiskSize = "-123";
        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.ROOT_DISK_SIZE, vmDetailsRootDiskSize);
        long expectedRootDiskSize = -123L * GiB_TO_BYTES;
        long offeringRootDiskSize = 0L;
        prepareAndRunConfigureCustomRootDiskSizeTest(customParameters, expectedRootDiskSize, 1, offeringRootDiskSize);
    }

    @Test
    public void configureCustomRootDiskSizeTestEmptyParameters() {
        Map<String, String> customParameters = new HashMap<>();
        long expectedRootDiskSize = 99L * GiB_TO_BYTES;
        long offeringRootDiskSize = 0L;
        prepareAndRunConfigureCustomRootDiskSizeTest(customParameters, expectedRootDiskSize, 1, offeringRootDiskSize);
    }

    @Test
    public void configureCustomRootDiskSizeTestEmptyParametersAndOfferingRootSize() {
        Map<String, String> customParameters = new HashMap<>();
        long expectedRootDiskSize = 10L * GiB_TO_BYTES;
        long offeringRootDiskSize = 10L * GiB_TO_BYTES;

        prepareAndRunConfigureCustomRootDiskSizeTest(customParameters, expectedRootDiskSize, 1, offeringRootDiskSize);
    }

    private void prepareAndRunConfigureCustomRootDiskSizeTest(Map<String, String> customParameters, long expectedRootDiskSize, int timesVerifyIfHypervisorSupports, Long offeringRootDiskSize) {
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        Mockito.when(template.getSize()).thenReturn(99L * GiB_TO_BYTES);

        DiskOfferingVO diskfferingVo = Mockito.mock(DiskOfferingVO.class);

        Mockito.when(diskfferingVo.getDiskSize()).thenReturn(offeringRootDiskSize);

        Mockito.when(volumeApiService.validateVolumeSizeInBytes(Mockito.anyLong())).thenReturn(true);
        long rootDiskSize = userVmManagerImpl.configureCustomRootDiskSize(customParameters, template, Hypervisor.HypervisorType.KVM, diskfferingVo, true, 1L);

        Assert.assertEquals(expectedRootDiskSize, rootDiskSize);
        Mockito.verify(userVmManagerImpl, times(timesVerifyIfHypervisorSupports)).verifyIfHypervisorSupportsRootdiskSizeOverride(Mockito.any());
    }

    @Test
    public void verifyIfHypervisorSupportRootdiskSizeOverrideTest() {
        Hypervisor.HypervisorType[] hypervisorTypeArray = Hypervisor.HypervisorType.values();
        int exceptionCounter = 0;
        int expectedExceptionCounter = hypervisorTypeArray.length - 6;

        for(int i = 0; i < hypervisorTypeArray.length; i++) {
            if (hypervisorTypeArray[i].isFunctionalitySupported(Hypervisor.HypervisorType.Functionality.RootDiskSizeOverride)) {
                userVmManagerImpl.verifyIfHypervisorSupportsRootdiskSizeOverride(hypervisorTypeArray[i]);
            } else {
                try {
                    userVmManagerImpl.verifyIfHypervisorSupportsRootdiskSizeOverride(hypervisorTypeArray[i]);
                } catch (InvalidParameterValueException e) {
                    exceptionCounter ++;
                }
            }
        }

        Assert.assertEquals(expectedExceptionCounter, exceptionCounter);
    }

    @Test (expected = InvalidParameterValueException.class)
    public void prepareResizeVolumeCmdTestRootVolumeNull() {
        DiskOfferingVO newRootDiskOffering = Mockito.mock(DiskOfferingVO.class);
        DiskOfferingVO currentRootDiskOffering = Mockito.mock(DiskOfferingVO.class);
        userVmManagerImpl.prepareResizeVolumeCmd(null, currentRootDiskOffering, newRootDiskOffering);
    }

    @Test (expected = InvalidParameterValueException.class)
    public void prepareResizeVolumeCmdTestCurrentRootDiskOffering() {
        DiskOfferingVO newRootDiskOffering = Mockito.mock(DiskOfferingVO.class);
        VolumeVO rootVolumeOfVm = Mockito.mock(VolumeVO.class);
        userVmManagerImpl.prepareResizeVolumeCmd(rootVolumeOfVm, null, newRootDiskOffering);
    }

    @Test (expected = InvalidParameterValueException.class)
    public void prepareResizeVolumeCmdTestNewRootDiskOffering() {
        VolumeVO rootVolumeOfVm = Mockito.mock(VolumeVO.class);
        DiskOfferingVO currentRootDiskOffering = Mockito.mock(DiskOfferingVO.class);
        userVmManagerImpl.prepareResizeVolumeCmd(rootVolumeOfVm, currentRootDiskOffering, null);
    }

    @Test
    public void prepareResizeVolumeCmdTestNewOfferingLarger() {
        prepareAndRunResizeVolumeTest(2L, 10L, 20L, smallerDisdkOffering, largerDisdkOffering);
    }

    @Test
    public void prepareResizeVolumeCmdTestSameOfferingSize() {
        prepareAndRunResizeVolumeTest(null, 1L, 2L, smallerDisdkOffering, smallerDisdkOffering);
    }

    @Test
    public void prepareResizeVolumeCmdTestOfferingRootSizeZero() {
        DiskOfferingVO rootSizeZero = prepareDiskOffering(0L, 3L, 100L, 200L);
        prepareAndRunResizeVolumeTest(null, 100L, 200L, smallerDisdkOffering, rootSizeZero);
    }

    @Test (expected = InvalidParameterValueException.class)
    public void prepareResizeVolumeCmdTestNewOfferingSmaller() {
        prepareAndRunResizeVolumeTest(2L, 10L, 20L, largerDisdkOffering, smallerDisdkOffering);
    }

    private void prepareAndRunResizeVolumeTest(Long expectedOfferingId, long expectedMinIops, long expectedMaxIops, DiskOfferingVO currentRootDiskOffering, DiskOfferingVO newRootDiskOffering) {
        long rootVolumeId = 1L;
        VolumeVO rootVolumeOfVm = Mockito.mock(VolumeVO.class);
        Mockito.when(rootVolumeOfVm.getId()).thenReturn(rootVolumeId);

        ResizeVolumeCmd resizeVolumeCmd = userVmManagerImpl.prepareResizeVolumeCmd(rootVolumeOfVm, currentRootDiskOffering, newRootDiskOffering);

        Assert.assertEquals(rootVolumeId, resizeVolumeCmd.getId().longValue());
        Assert.assertEquals(expectedOfferingId, resizeVolumeCmd.getNewDiskOfferingId());
        Assert.assertEquals(expectedMinIops, resizeVolumeCmd.getMinIops().longValue());
        Assert.assertEquals(expectedMaxIops, resizeVolumeCmd.getMaxIops().longValue());
    }

    private DiskOfferingVO prepareDiskOffering(long rootSize, long diskOfferingId, long offeringMinIops, long offeringMaxIops) {
        DiskOfferingVO newRootDiskOffering = Mockito.mock(DiskOfferingVO.class);
        Mockito.when(newRootDiskOffering.getDiskSize()).thenReturn(rootSize);
        Mockito.when(newRootDiskOffering.getId()).thenReturn(diskOfferingId);
        Mockito.when(newRootDiskOffering.getMinIops()).thenReturn(offeringMinIops);
        Mockito.when(newRootDiskOffering.getMaxIops()).thenReturn(offeringMaxIops);
        return newRootDiskOffering;
    }

    @Test (expected = CloudRuntimeException.class)
    public void testUserDataDenyOverride() {
        Long userDataId = 1L;

        VirtualMachineTemplate template = Mockito.mock(VirtualMachineTemplate.class);
        when(template.getUserDataId()).thenReturn(2L);
        when(template.getUserDataOverridePolicy()).thenReturn(UserData.UserDataOverridePolicy.DENYOVERRIDE);
        when(templateDao.findById(0L)).thenReturn(mock(VMTemplateVO.class));

        userVmManagerImpl.finalizeUserData(null, userDataId, template);
    }

    @Test
    public void testUserDataAllowOverride() {
        String templateUserData = "testTemplateUserdata";
        Long userDataId = 1L;

        VirtualMachineTemplate template = Mockito.mock(VirtualMachineTemplate.class);
        when(template.getUserDataId()).thenReturn(2L);
        when(template.getUserDataOverridePolicy()).thenReturn(UserData.UserDataOverridePolicy.ALLOWOVERRIDE);
        when(templateDao.findById(0L)).thenReturn(mock(VMTemplateVO.class));

        UserDataVO apiUserDataVO = Mockito.mock(UserDataVO.class);
        doReturn(apiUserDataVO).when(userDataDao).findById(userDataId);
        when(apiUserDataVO.getUserData()).thenReturn(templateUserData);

        String finalUserdata = userVmManagerImpl.finalizeUserData(null, userDataId, template);

        Assert.assertEquals(templateUserData, finalUserdata);
    }

    @Test
    public void testUserDataWithoutTemplate() {
        String userData = "testUserdata";
        Long userDataId = 1L;

        UserDataVO apiUserDataVO = Mockito.mock(UserDataVO.class);
        doReturn(apiUserDataVO).when(userDataDao).findById(userDataId);
        when(apiUserDataVO.getUserData()).thenReturn(userData);

        VirtualMachineTemplate template = Mockito.mock(VirtualMachineTemplate.class);
        when(template.getUserDataId()).thenReturn(null);

        String finalUserdata = userVmManagerImpl.finalizeUserData(null, userDataId, template);

        Assert.assertEquals(userData, finalUserdata);
    }

    @Test
    public void testUserDataAllowOverrideWithoutAPIuserdata() {
        String templateUserData = "testTemplateUserdata";

        VirtualMachineTemplate template = Mockito.mock(VirtualMachineTemplate.class);
        when(template.getUserDataId()).thenReturn(2L);
        when(template.getUserDataOverridePolicy()).thenReturn(UserData.UserDataOverridePolicy.ALLOWOVERRIDE);
        UserDataVO templateUserDataVO = Mockito.mock(UserDataVO.class);
        doReturn(templateUserDataVO).when(userDataDao).findById(2L);
        when(templateUserDataVO.getUserData()).thenReturn(templateUserData);

        String finalUserdata = userVmManagerImpl.finalizeUserData(null, null, template);

        Assert.assertEquals(templateUserData, finalUserdata);
    }

    @Test
    public void testUserDataAllowOverrideWithUserdataText() {
        String userData = "testUserdata";
        VirtualMachineTemplate template = Mockito.mock(VirtualMachineTemplate.class);
        when(template.getUserDataId()).thenReturn(null);

        String finalUserdata = userVmManagerImpl.finalizeUserData(userData, null, template);

        Assert.assertEquals(userData, finalUserdata);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testResetVMUserDataVMStateNotStopped() {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();

        ResetVMUserDataCmd cmd = Mockito.mock(ResetVMUserDataCmd.class);
        when(cmd.getId()).thenReturn(1L);
        when(userVmDao.findById(1L)).thenReturn(userVmVoMock);

        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        when(userVmVoMock.getTemplateId()).thenReturn(2L);
        when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);


        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);

        try {
            userVmManagerImpl.resetVMUserData(cmd);
        } catch (ResourceUnavailableException | InsufficientCapacityException e) {
            throw new RuntimeException(e);
        }
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testResetVMUserDataDontAcceptBothUserdataAndUserdataId() {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();

        ResetVMUserDataCmd cmd = Mockito.mock(ResetVMUserDataCmd.class);
        when(cmd.getId()).thenReturn(1L);
        when(userVmDao.findById(1L)).thenReturn(userVmVoMock);

        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        when(userVmVoMock.getTemplateId()).thenReturn(2L);
        when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);


        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);

        when(cmd.getUserdataId()).thenReturn(1L);

        try {
            userVmManagerImpl.resetVMUserData(cmd);
        } catch (ResourceUnavailableException | InsufficientCapacityException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    public void testResetVMUserDataSuccessResetWithUserdata() {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();

        UserVmVO userVmVO = new UserVmVO();
        userVmVO.setTemplateId(2L);
        userVmVO.setState(VirtualMachine.State.Stopped);
        userVmVO.setUserDataId(100L);
        userVmVO.setUserData("RandomUserdata");

        ResetVMUserDataCmd cmd = Mockito.mock(ResetVMUserDataCmd.class);
        when(cmd.getId()).thenReturn(1L);
        when(userVmDao.findById(1L)).thenReturn(userVmVO);

        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);
        when(template.getUserDataId()).thenReturn(null);

        String testUserData = "testUserdata";
        when(cmd.getUserData()).thenReturn(testUserData);
        when(cmd.getUserdataId()).thenReturn(null);
        when(cmd.getHttpMethod()).thenReturn(HTTPMethod.GET);

        when(userDataManager.validateUserData(testUserData, HTTPMethod.GET)).thenReturn(testUserData);
        when(userDataManager.validateFinalizedUserData(testUserData)).thenReturn(testUserData);

        try {
            doNothing().when(userVmManagerImpl).updateUserData(userVmVO);
            userVmManagerImpl.resetVMUserData(cmd);
        } catch (ResourceUnavailableException | InsufficientCapacityException e) {
            throw new RuntimeException(e);
        }

        Assert.assertEquals("testUserdata", userVmVO.getUserData());
        Assert.assertNull(userVmVO.getUserDataId());
    }

    @Test
    public void testResetVMUserDataSuccessResetWithUserdataId() {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();

        UserVmVO userVmVO = new UserVmVO();
        userVmVO.setTemplateId(2L);
        userVmVO.setState(VirtualMachine.State.Stopped);
        userVmVO.setUserDataId(100L);
        userVmVO.setUserData("RandomUserdata");

        ResetVMUserDataCmd cmd = Mockito.mock(ResetVMUserDataCmd.class);
        when(cmd.getId()).thenReturn(1L);
        when(userVmDao.findById(1L)).thenReturn(userVmVO);

        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);
        when(template.getUserDataId()).thenReturn(null);

        String testUserData = "testUserdata";
        when(cmd.getUserdataId()).thenReturn(1L);
        UserDataVO apiUserDataVO = Mockito.mock(UserDataVO.class);
        when(userDataDao.findById(1L)).thenReturn(apiUserDataVO);
        when(apiUserDataVO.getUserData()).thenReturn(testUserData);
        when(cmd.getHttpMethod()).thenReturn(HTTPMethod.GET);

        when(userDataManager.validateFinalizedUserData(testUserData)).thenReturn(testUserData);

        try {
            doNothing().when(userVmManagerImpl).updateUserData(userVmVO);
            userVmManagerImpl.resetVMUserData(cmd);
        } catch (ResourceUnavailableException | InsufficientCapacityException e) {
            throw new RuntimeException(e);
        }

        Assert.assertEquals("testUserdata", userVmVO.getUserData());
        Assert.assertEquals(1L, (long)userVmVO.getUserDataId());
    }

    @Test
    public void resetUserDataAppliesTheRequestSizeLimitToTheRequestPartOnly() throws ResourceUnavailableException, InsufficientCapacityException {
        UserVmVO userVmVO = new UserVmVO();
        userVmVO.setTemplateId(2L);
        userVmVO.setState(VirtualMachine.State.Stopped);
        ResetVMUserDataCmd cmd = Mockito.mock(ResetVMUserDataCmd.class);
        when(cmd.getId()).thenReturn(1L);
        when(userVmDao.findById(1L)).thenReturn(userVmVO);
        VMTemplateVO template = templateWithAppendedUserData();
        when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);
        when(cmd.getUserData()).thenReturn("requestPart");
        when(cmd.getUserdataId()).thenReturn(null);
        when(cmd.getHttpMethod()).thenReturn(HTTPMethod.GET);
        stubUserDataTooLongForGetOnceMerged();

        doNothing().when(userVmManagerImpl).updateUserData(userVmVO);
        userVmManagerImpl.resetVMUserData(cmd);

        Assert.assertEquals("merged", userVmVO.getUserData());
        Mockito.verify(userDataManager, Mockito.never()).validateUserData(eq("merged"), any());
    }

    @Test
    public void deployAppliesTheRequestSizeLimitToTheRequestPartOnly() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = new DeployVMCmd();
        ReflectionTestUtils.setField(deployVMCmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(deployVMCmd, "templateId", templateId);
        ReflectionTestUtils.setField(deployVMCmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(deployVMCmd, "userData", "requestPart");
        deployVMCmd.setHttpMethod(HTTPMethod.GET.name());
        deployVMCmd._accountService = accountService;

        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(serviceOffering.getState()).thenReturn(ServiceOffering.State.Active);
        VMTemplateVO template = templateWithAppendedUserData();
        when(entityManager.findById(VirtualMachineTemplate.class, templateId)).thenReturn(template);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(serviceOfferingJoinDao.findById(anyLong())).thenReturn(Mockito.mock(ServiceOfferingJoinVO.class));
        when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        stubUserDataTooLongForGetOnceMerged();
        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        userVmManagerImpl.createVirtualMachine(deployVMCmd);

        Mockito.verify(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), eq("merged"), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());
        Mockito.verify(userDataManager, Mockito.never()).validateUserData(eq("merged"), any());
    }

    @Test
    public void updateAppliesTheRequestSizeLimitToTheRequestPartOnly() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        VMTemplateVO template = templateWithAppendedUserData();
        Mockito.when(template.getExtensionId()).thenReturn(null);
        Mockito.when(templateDao.findById(Mockito.anyLong())).thenReturn(template);
        Mockito.when(updateVmCommand.getUserData()).thenReturn("requestPart");
        Mockito.when(updateVmCommand.getUserdataId()).thenReturn(null);
        Mockito.when(updateVmCommand.getHttpMethod()).thenReturn(HTTPMethod.GET);
        lenient().when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);
        stubUserDataTooLongForGetOnceMerged();
        Mockito.doReturn(Mockito.mock(UserVm.class)).when(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(), any(), any(),
                eq("merged"), any(), any(), any(), any(), any(), any(), any(), any(), any());

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);

        Mockito.verify(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(), any(), any(),
                eq("merged"), any(), any(), any(), any(), any(), any(), any(), any(), any());
        Mockito.verify(userDataManager, Mockito.never()).validateUserData(eq("merged"), any());
    }

    private static final String CURRENT_USER_DATA = "Y3VycmVudA==";
    private static final String NEW_USER_DATA = "bmV3";

    /** An Instance in the state with the user data, edited through the API with the user data given, none when null. */
    private void anInstanceEditedWithUserData(VirtualMachine.State state, String givenUserData) throws Exception {
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        lenient().when(_serviceOfferingDao.findById(Mockito.anyLong(), Mockito.anyLong())).thenReturn((ServiceOfferingVO) getSvcoffering(512));
        lenient().when(userVmVoMock.getState()).thenReturn(state);
        lenient().when(userVmVoMock.getUserData()).thenReturn(CURRENT_USER_DATA);
        lenient().when(userVmVoMock.getUserDataId()).thenReturn(null);
        lenient().when(updateVmCommand.getUserData()).thenReturn(givenUserData);
        lenient().when(updateVmCommand.getUserdataId()).thenReturn(null);
        lenient().when(updateVmCommand.getHttpMethod()).thenReturn(HTTPMethod.POST);
        lenient().when(userDataManager.validateUserData(givenUserData, HTTPMethod.POST)).thenReturn(givenUserData);
        lenient().when(userDataManager.validateFinalizedUserData(givenUserData)).thenReturn(givenUserData);
        Mockito.doReturn(Mockito.mock(UserVm.class)).when(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    public void theUserDataOfARunningInstanceSentUnchangedIsNoChangeAndARenameAndDeleteProtectionGoThrough() throws Exception {
        anInstanceEditedWithUserData(VirtualMachine.State.Running, CURRENT_USER_DATA);
        when(updateVmCommand.getDisplayName()).thenReturn("web2");
        when(updateVmCommand.getDisplayNameParameter()).thenReturn("web2");
        when(updateVmCommand.getDeleteProtection()).thenReturn(true);

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);

        Mockito.verify(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), eq("web2"), any(), any(), any(), eq(true), any(), isNull(), isNull(),
                isNull(), any(), any(), any(), any(), any(), any(), any());
        verify(userVmManagerImpl, never()).updateUserData(any());
    }

    @Test
    public void theUserDataOfAnInstanceThatIsNotStoppedIsNotChanged() throws Exception {
        for (VirtualMachine.State state : new VirtualMachine.State[] {VirtualMachine.State.Running, VirtualMachine.State.Starting}) {
            anInstanceEditedWithUserData(state, NEW_USER_DATA);

            InvalidParameterValueException e = assertThrows(state.name(), InvalidParameterValueException.class,
                    () -> userVmManagerImpl.updateVirtualMachine(updateVmCommand));

            assertEquals("The user data of an Instance can be changed only while it is stopped", e.getMessage());
        }
        when(updateVmCommand.getUserData()).thenReturn(null);
        when(updateVmCommand.getUserdataId()).thenReturn(5L);
        UserDataVO registered = Mockito.mock(UserDataVO.class);
        lenient().when(registered.getUserData()).thenReturn(CURRENT_USER_DATA);
        when(userDataDao.findById(5L)).thenReturn(registered);
        lenient().when(userDataManager.validateFinalizedUserData(CURRENT_USER_DATA)).thenReturn(CURRENT_USER_DATA);
        assertThrows("another registered user data is a change", InvalidParameterValueException.class,
                () -> userVmManagerImpl.updateVirtualMachine(updateVmCommand));

        verify(userVmManagerImpl, never()).updateVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any());
        verify(userVmManagerImpl, never()).updateDisplayVmFlag(any(), any(), any());
    }

    @Test
    public void theUserDataOfAStoppedInstanceIsChanged() throws Exception {
        anInstanceEditedWithUserData(VirtualMachine.State.Stopped, NEW_USER_DATA);

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);

        Mockito.verify(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(), any(), any(), eq(NEW_USER_DATA), any(), any(),
                any(), any(), any(), any(), any(), any(), any());
    }

    /** @return whether the detail name is one of the details naming an Instance, regardless of case */
    private static boolean namesAnInstance(String name) {
        return VmDetailConstants.SSH_NAME_PREFIX.equalsIgnoreCase(name) || VmDetailConstants.GUEST_HOSTNAME.equalsIgnoreCase(name);
    }

    @Test
    public void theGuestOfANewInstanceTakesTheNameTheInstanceIsCreatedWithLowerCased() {
        AccountVO owner = accountNamed("admin");
        when(accountDao.findAccountsByName("admin")).thenReturn(List.of(owner));
        lockOfInstanceNames();
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        Map<String, String> named = new HashMap<>();
        Map<String, String> unnamed = new HashMap<>();

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, null, "Web", named)) {
            assertEquals("admin-vm-0", names.getHostName());
        }
        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, null, null, unnamed)) {
            assertEquals("VM-0", names.getName());
        }

        assertEquals("web", named.get(VmDetailConstants.GUEST_HOSTNAME));
        assertEquals("vm-0", unnamed.get(VmDetailConstants.GUEST_HOSTNAME));
    }

    @Test
    public void aGuestHostnameARootAdminPassesIsTheGuestsWhenItIsAHostname() {
        AccountVO owner = accountNamed("admin");
        lenient().when(accountDao.findAccountsByName("admin")).thenReturn(List.of(owner));
        lockOfInstanceNames();
        lenient().when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        Map<String, String> details = new HashMap<>(Map.of(VmDetailConstants.GUEST_HOSTNAME, "Front-1"));

        userVmManagerImpl.nameNewInstance(owner, "web", null, details).close();

        assertEquals("front-1", details.get(VmDetailConstants.GUEST_HOSTNAME));
        for (String given : List.of("front_1", "-front", "f".repeat(64))) {
            Map<String, String> invalid = new HashMap<>(Map.of(VmDetailConstants.GUEST_HOSTNAME, given));
            InvalidParameterValueException e = assertThrows(given, InvalidParameterValueException.class,
                    () -> userVmManagerImpl.nameNewInstance(owner, "web", null, invalid));
            assertTrue(e.getMessage(), e.getMessage().contains(given));
        }
    }

    @Test
    public void theGuestHostnameIsStoredAsADetailThatIsNotDisplayed() {
        assertEquals(new HashSet<>(List.of(VmDetailConstants.SSH_NAME_PREFIX, VmDetailConstants.GUEST_HOSTNAME)),
                new HashSet<>(userVmManagerImpl.hiddenDeployDetails(new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "admin",
                        VmDetailConstants.GUEST_HOSTNAME, "web", "keyboard", "us")))));
    }

    @Test
    public void onlyARootAdminPassesTheGuestHostnameOfAnInstanceNamedAfterItsAccountAndNoneInAnotherCase() throws Exception {
        java.lang.reflect.Method create = Arrays.stream(UserVmManagerImpl.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("createVirtualMachine") && m.getParameterCount() == 35).findFirst().orElseThrow();
        create.setAccessible(true);
        for (boolean namedAfterAccount : List.of(true, false)) {
            for (boolean rootAdmin : List.of(false, true)) {
                for (String key : List.of(VmDetailConstants.GUEST_HOSTNAME, "GUEST.HOSTNAME", "Guest.Hostname")) {
                    if (namedAfterAccount && rootAdmin && VmDetailConstants.GUEST_HOSTNAME.equals(key)) {
                        continue;
                    }
                    Object[] args = new Object[35];
                    args[5] = accountNamed("admin");
                    args[18] = callerAccount;
                    args[24] = new HashMap<>(Map.of(key, "victim"));
                    args[29] = false;
                    lenient().when(accountManager.isRootAdmin(callerAccount.getId())).thenReturn(rootAdmin);
                    if (namedAfterAccount) {
                        CallContext.current().putContextParameter(UserVmManagerImpl.NAMES_AFTER_ACCOUNT, Boolean.TRUE);
                    }
                    java.lang.reflect.InvocationTargetException refused;
                    try {
                        refused = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> create.invoke(userVmManagerImpl, args));
                    } finally {
                        CallContext.current().removeContextParameter(UserVmManagerImpl.NAMES_AFTER_ACCOUNT);
                    }
                    String what = key + (rootAdmin ? " from a root admin" : "") + (namedAfterAccount ? "" : " to a creator") + ": " + refused.getCause();
                    assertTrue(what, refused.getCause() instanceof InvalidParameterValueException);
                    assertTrue(refused.getCause().getMessage(), refused.getCause().getMessage().contains(VmDetailConstants.GUEST_HOSTNAME));
                }
            }
        }
    }

    @Test
    public void aUserCannotGiveOrChangeTheGuestHostnameOfAnInstanceInAnyCase() {
        for (String key : List.of(VmDetailConstants.GUEST_HOSTNAME, "GUEST.HOSTNAME", "Guest.Hostname")) {
            InstanceDetailTable legacy = new InstanceDetailTable();
            legacy.put(vmId, "keyboard", "de", true);
            InvalidParameterValueException e = assertThrows(key, InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, legacy,
                    new HashMap<>(Map.of(key, "victim")), false));
            assertTrue(e.getMessage(), e.getMessage().contains(key));
            assertNull(legacy.get(vmId, key));

            InstanceDetailTable named = new InstanceDetailTable();
            named.put(vmId, VmDetailConstants.GUEST_HOSTNAME, "web", false);
            assertThrows(key, InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, named,
                    new HashMap<>(Map.of(key, "victim")), false));
            assertEquals("web", named.get(vmId, VmDetailConstants.GUEST_HOSTNAME));
        }
    }

    @Test
    public void theDetailsAUserOrARootAdminSavesOrCleansUpKeepTheGuestHostname() throws Exception {
        for (Account.Type type : List.of(Account.Type.NORMAL, Account.Type.ADMIN)) {
            InstanceDetailTable table = new InstanceDetailTable();
            table.put(vmId, "keyboard", "de", true);
            table.put(vmId, VmDetailConstants.GUEST_HOSTNAME, "web", false);
            updateDetailsAs(type, table, new HashMap<>(Map.of("keyboard", "us")), false);
            assertEquals(type.name(), "us", table.get(vmId, "keyboard"));
            assertEquals(type.name(), "web", table.get(vmId, VmDetailConstants.GUEST_HOSTNAME));
            assertFalse(type.name(), detailOf(table, VmDetailConstants.GUEST_HOSTNAME).isDisplay());
        }

        for (Account.Type type : List.of(Account.Type.NORMAL, Account.Type.ADMIN)) {
            InstanceDetailTable table = new InstanceDetailTable();
            table.put(vmId, "keyboard", "de", true);
            table.put(vmId, VmDetailConstants.GUEST_HOSTNAME, "web", false);
            table.put(vmId, "GUEST.HOSTNAME", "shown", true);
            updateDetailsAs(type, table, null, true);
            assertNull(type.name(), table.get(vmId, "keyboard"));
            assertEquals(type.name(), "web", table.get(vmId, VmDetailConstants.GUEST_HOSTNAME));
            assertEquals(type.name(), "shown", table.get(vmId, "GUEST.HOSTNAME"));
        }
    }

    @Test
    public void anInstanceTakesNoGuestHostnameFromItsTemplateInAnyCase() {
        assertEquals(Map.of("rootDiskController", "virtio"), UserVmManagerImpl.detailsTakenFromTemplate(Map.of("rootDiskController", "virtio",
                VmDetailConstants.GUEST_HOSTNAME, "victim", "GUEST.HOSTNAME", "victim")));
    }

    @Test
    public void aRenameLeavesTheGuestHostnameOfTheInstance() throws Exception {
        instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        lockOfInstanceNames();

        rename("Api", null);

        verifyStored("Api", null);
        verify(vmInstanceDetailsDao, never()).addDetail(anyLong(), anyString(), any(), anyBoolean());
        verify(vmInstanceDetailsDao, never()).removeDetail(anyLong(), anyString());
        verify(userVmDao, never()).saveDetails(any(UserVmVO.class));
    }

    /** The Instance's template, linked to user data "templatePart" that it appends to the user data of each deployment. */
    private VMTemplateVO aTemplateAppendingItsUserData() {
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        lenient().when(template.getUserDataId()).thenReturn(10L);
        lenient().when(template.getUserDataOverridePolicy()).thenReturn(UserData.UserDataOverridePolicy.APPEND);
        lenient().when(template.getExtensionId()).thenReturn(null);
        UserDataVO templateUserData = Mockito.mock(UserDataVO.class);
        lenient().when(templateUserData.getUserData()).thenReturn("templatePart");
        lenient().when(userDataDao.findById(10L)).thenReturn(templateUserData);
        lenient().when(userDataManager.validateFinalizedUserData("templatePart")).thenReturn("templatePart");
        lenient().when(templateDao.findById(Mockito.anyLong())).thenReturn(template);
        return template;
    }

    @Test
    public void aRunningInstanceWithItsOwnUserDataIsRenamedWithoutUserDataFromATemplateAppendingItsOwn() throws Exception {
        anInstanceEditedWithUserData(VirtualMachine.State.Running, null);
        aTemplateAppendingItsUserData();
        when(updateVmCommand.getDisplayName()).thenReturn("web2");
        when(updateVmCommand.getDisplayNameParameter()).thenReturn("web2");

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);

        Mockito.verify(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), eq("web2"), any(), any(), any(), any(), any(), isNull(), isNull(),
                isNull(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    public void anEditOfAStoppedInstanceWithoutUserDataKeepsItsUserDataFromATemplateAppendingItsOwn() throws Exception {
        anInstanceEditedWithUserData(VirtualMachine.State.Stopped, null);
        aTemplateAppendingItsUserData();

        userVmManagerImpl.updateVirtualMachine(updateVmCommand);

        Mockito.verify(userVmManagerImpl).updateVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(), any(), any(), isNull(), isNull(),
                isNull(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    public void aRootDiskSizeIsRefusedForADeploymentFromASnapshotOrAVolume() {
        for (DeployVMCmd deployVMCmd : List.of(getDeployVMCmdFromSnapshot(), getDeployVMCmdFromVolume())) {
            lenient().when(deployVMCmd.getDetails()).thenReturn(new HashMap<>(Map.of("rootDiskSize", "50")));

            InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));

            assertEquals("rootdisksize applies to a new Instance from a template only", e.getMessage());
        }
        verify(snapshotDaoMock, never()).findById(anyLong());
        verify(volumeDataFactory, never()).getVolume(anyLong());
    }

    private VMTemplateVO templateWithAppendedUserData() {
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        when(template.getUserDataId()).thenReturn(10L);
        when(template.getUserDataOverridePolicy()).thenReturn(UserData.UserDataOverridePolicy.APPEND);
        UserDataVO templateUserData = Mockito.mock(UserDataVO.class);
        when(templateUserData.getUserData()).thenReturn("templatePart");
        when(userDataDao.findById(10L)).thenReturn(templateUserData);
        return template;
    }

    /**
     * The GET size limit refuses the merged user data, as it would a template part of more than 4 KB.
     */
    private void stubUserDataTooLongForGetOnceMerged() {
        lenient().when(userDataManager.validateUserData("requestPart", HTTPMethod.GET)).thenReturn("requestPart");
        when(userDataManager.concatenateUserData("templatePart", "requestPart", null)).thenReturn("merged");
        lenient().when(userDataManager.validateUserData("merged", HTTPMethod.GET)).thenThrow(new InvalidParameterValueException("User data is too long for http GET request"));
        lenient().when(userDataManager.validateFinalizedUserData("merged")).thenReturn("merged");
    }

    @Test
    public void recoverRootVolumeTestDestroyState() {
        Mockito.doReturn(Volume.State.Destroy).when(volumeVOMock).getState();

        try (MockedStatic<UsageEventUtils> ignored = Mockito.mockStatic(UsageEventUtils.class)) {
            userVmManagerImpl.recoverRootVolume(volumeVOMock, vmId);

            Mockito.verify(volumeApiService).recoverVolume(volumeVOMock.getId());
            Mockito.verify(volumeDaoMock).attachVolume(volumeVOMock.getId(), vmId, UserVmManagerImpl.ROOT_DEVICE_ID);
        }
    }

    @Test(expected = InvalidParameterValueException.class)
    public void createVirtualMachineWithInactiveServiceOffering() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = new DeployVMCmd();
        ReflectionTestUtils.setField(deployVMCmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(deployVMCmd, "serviceOfferingId", serviceOfferingId);
        deployVMCmd._accountService = accountService;

        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(serviceOffering.getState()).thenReturn(ServiceOffering.State.Inactive);

        userVmManagerImpl.createVirtualMachine(deployVMCmd);
    }

    @Test
    public void createVirtualMachine() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = new DeployVMCmd();
        ReflectionTestUtils.setField(deployVMCmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(deployVMCmd, "templateId", templateId);
        ReflectionTestUtils.setField(deployVMCmd, "serviceOfferingId", serviceOfferingId);
        deployVMCmd._accountService = accountService;

        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(serviceOffering.getState()).thenReturn(ServiceOffering.State.Active);

        when(entityManager.findById(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), nullable(Map.class));

        ServiceOfferingJoinVO svcOfferingMock = Mockito.mock(ServiceOfferingJoinVO.class);
        when(serviceOfferingJoinDao.findById(anyLong())).thenReturn(svcOfferingMock);
        when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        UserVm result = userVmManagerImpl.createVirtualMachine(deployVMCmd);
        assertEquals(userVmVoMock, result);
        Mockito.verify(vnfTemplateManager).validateVnfApplianceNics(templateMock, null, Collections.emptyMap());
        Mockito.verify(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());
    }

    private List<VolumeVO> mockVolumesForIsAnyVmVolumeUsingLocalStorageTest(int localVolumes, int nonLocalVolumes) {
        List<VolumeVO> volumes = new ArrayList<>();
        for (int i=0; i< localVolumes + nonLocalVolumes; ++i) {
            VolumeVO vol = Mockito.mock(VolumeVO.class);
            long index = i + 1;
            Mockito.when(vol.getDiskOfferingId()).thenReturn(index);
            Mockito.when(vol.getPoolId()).thenReturn(index);
            DiskOfferingVO diskOffering = Mockito.mock(DiskOfferingVO.class);
            Mockito.when(diskOfferingDao.findById(index)).thenReturn(diskOffering);
            StoragePoolVO storagePool = Mockito.mock(StoragePoolVO.class);
            Mockito.when(primaryDataStoreDao.findById(index)).thenReturn(storagePool);
            if (i < localVolumes) {
                if ((localVolumes + nonLocalVolumes) % 2 == 0) {
                    Mockito.when(diskOffering.isUseLocalStorage()).thenReturn(true);
                } else {

                    Mockito.when(diskOffering.isUseLocalStorage()).thenReturn(false);
                    Mockito.when(storagePool.isLocal()).thenReturn(true);
                }
            } else {
                Mockito.when(diskOffering.isUseLocalStorage()).thenReturn(false);
                Mockito.when(storagePool.isLocal()).thenReturn(false);
            }
            volumes.add(vol);
        }
        return volumes;
    }

    @Test
    public void testIsAnyVmVolumeUsingLocalStorage() {
        try {
            Assert.assertTrue(userVmManagerImpl.isAnyVmVolumeUsingLocalStorage(mockVolumesForIsAnyVmVolumeUsingLocalStorageTest(1, 0)));
            Assert.assertTrue(userVmManagerImpl.isAnyVmVolumeUsingLocalStorage(mockVolumesForIsAnyVmVolumeUsingLocalStorageTest(2, 0)));
            Assert.assertTrue(userVmManagerImpl.isAnyVmVolumeUsingLocalStorage(mockVolumesForIsAnyVmVolumeUsingLocalStorageTest(1, 1)));
            Assert.assertFalse(userVmManagerImpl.isAnyVmVolumeUsingLocalStorage(mockVolumesForIsAnyVmVolumeUsingLocalStorageTest(0, 2)));
            Assert.assertFalse(userVmManagerImpl.isAnyVmVolumeUsingLocalStorage(mockVolumesForIsAnyVmVolumeUsingLocalStorageTest(0, 0)));
        }catch (NullPointerException npe) {
            npe.printStackTrace();
        }
    }

    private List<VolumeVO> mockVolumesForIsAllVmVolumesOnZoneWideStore(int nullPoolIdVolumes, int nullPoolVolumes, int zoneVolumes, int nonZoneVolumes) {
        List<VolumeVO> volumes = new ArrayList<>();
        for (int i=0; i< nullPoolIdVolumes + nullPoolVolumes + zoneVolumes + nonZoneVolumes; ++i) {
            VolumeVO vol = Mockito.mock(VolumeVO.class);
            volumes.add(vol);
            if (i < nullPoolIdVolumes) {
                Mockito.when(vol.getPoolId()).thenReturn(null);
                continue;
            }
            long index = i + 1;
            Mockito.when(vol.getPoolId()).thenReturn(index);
            if (i < nullPoolVolumes) {
                Mockito.when(primaryDataStoreDao.findById(index)).thenReturn(null);
                continue;
            }
            StoragePoolVO storagePool = Mockito.mock(StoragePoolVO.class);
            Mockito.when(primaryDataStoreDao.findById(index)).thenReturn(storagePool);
            if (i < zoneVolumes) {
                Mockito.when(storagePool.getScope()).thenReturn(ScopeType.ZONE);
            } else {
                Mockito.when(storagePool.getScope()).thenReturn(ScopeType.CLUSTER);
            }
        }
        return volumes;
    }

    @Test
    public void testIsAllVmVolumesOnZoneWideStoreCombinations() {
        Assert.assertTrue(userVmManagerImpl.isAllVmVolumesOnZoneWideStore(mockVolumesForIsAllVmVolumesOnZoneWideStore(0, 0, 1, 0)));
        Assert.assertTrue(userVmManagerImpl.isAllVmVolumesOnZoneWideStore(mockVolumesForIsAllVmVolumesOnZoneWideStore(0, 0, 2, 0)));
        Assert.assertFalse(userVmManagerImpl.isAllVmVolumesOnZoneWideStore(mockVolumesForIsAllVmVolumesOnZoneWideStore(0, 0, 1, 1)));
        Assert.assertFalse(userVmManagerImpl.isAllVmVolumesOnZoneWideStore(mockVolumesForIsAllVmVolumesOnZoneWideStore(0, 0, 0, 0)));
        Assert.assertFalse(userVmManagerImpl.isAllVmVolumesOnZoneWideStore(mockVolumesForIsAllVmVolumesOnZoneWideStore(1, 0, 1, 1)));
        Assert.assertFalse(userVmManagerImpl.isAllVmVolumesOnZoneWideStore(mockVolumesForIsAllVmVolumesOnZoneWideStore(0, 1, 1, 1)));
    }

    private Pair<VMInstanceVO, Host> mockObjectsForChooseVmMigrationDestinationUsingVolumePoolMapTest(boolean nullPlan, Host destinationHost) {
        VMInstanceVO vm = Mockito.mock(VMInstanceVO.class);
        Mockito.when(vm.getId()).thenReturn(1L);
        Mockito.when(vm.getServiceOfferingId()).thenReturn(1L);
        Host host = Mockito.mock(Host.class);
        Mockito.when(host.getId()).thenReturn(1L);
        Mockito.when(hostDao.findById(1L)).thenReturn(Mockito.mock(HostVO.class));
        Mockito.when(virtualMachineManager.getMigrationDeployment(Mockito.any(VirtualMachine.class),
                        Mockito.any(Host.class), Mockito.nullable(Long.class),
                        Mockito.any(DeploymentPlanner.ExcludeList.class)))
                .thenReturn(Mockito.mock(DataCenterDeployment.class));
        if (!nullPlan) {
            try {
                DeployDestination destination = Mockito.mock(DeployDestination.class);
                Mockito.when(destination.getHost()).thenReturn(destinationHost);
                Mockito.when(planningManager.planDeployment(Mockito.any(VirtualMachineProfile.class),
                                Mockito.any(DataCenterDeployment.class), Mockito.any(DeploymentPlanner.ExcludeList.class),
                                Mockito.nullable(DeploymentPlanner.class)))
                        .thenReturn(destination);
            } catch (InsufficientServerCapacityException e) {
                fail("Failed to mock DeployDestination");
            }
        }
        return new Pair<>(vm, host);
    }

    @Test(expected = CloudRuntimeException.class)
    public void testChooseVmMigrationDestinationUsingVolumePoolMapNullDestination() {
        Pair<VMInstanceVO, Host> pair = mockObjectsForChooseVmMigrationDestinationUsingVolumePoolMapTest(true, null);
        userVmManagerImpl.chooseVmMigrationDestinationUsingVolumePoolMap(pair.first(), pair.second(), null);
    }

    @Test(expected = CloudRuntimeException.class)
    public void testChooseVmMigrationDestinationUsingVolumePoolMapNullHost() {
        Pair<VMInstanceVO, Host> pair = mockObjectsForChooseVmMigrationDestinationUsingVolumePoolMapTest(false, null);
        userVmManagerImpl.chooseVmMigrationDestinationUsingVolumePoolMap(pair.first(), pair.second(), null);
    }

    @Test
    public void testChooseVmMigrationDestinationUsingVolumePoolMapValid() {
        Host destinationHost = Mockito.mock(Host.class);
        Pair<VMInstanceVO, Host> pair = mockObjectsForChooseVmMigrationDestinationUsingVolumePoolMapTest(false, destinationHost);
        Assert.assertEquals(destinationHost, userVmManagerImpl.chooseVmMigrationDestinationUsingVolumePoolMap(pair.first(), pair.second(), null));
    }

    @Test
    public void testUpdateVncPasswordIfItHasChanged() {
        String vncPassword = "12345678";
        userVmManagerImpl.updateVncPasswordIfItHasChanged(vncPassword, vncPassword, virtualMachineProfile);
        Mockito.verify(userVmDao, Mockito.never()).update(vmId, userVmVoMock);
    }

    @Test
    public void testUpdateVncPasswordIfItHasChangedNewPassword() {
        String vncPassword = "12345678";
        String newPassword = "87654321";
        Mockito.when(userVmVoMock.getId()).thenReturn(vmId);
        userVmManagerImpl.updateVncPasswordIfItHasChanged(vncPassword, newPassword, virtualMachineProfile);
        Mockito.verify(userVmDao).findById(vmId);
        Mockito.verify(userVmDao).update(vmId, userVmVoMock);
    }

    @Test
    public void testGetSecurityGroupIdList() {
        DeployVnfApplianceCmd cmd = Mockito.mock(DeployVnfApplianceCmd.class);
        Mockito.doReturn(new ArrayList<Long>()).when(userVmManagerImpl).getSecurityGroupIdList(cmd);
        SecurityGroupVO securityGroupVO = Mockito.mock(SecurityGroupVO.class);
        long securityGroupId = 100L;
        when(securityGroupVO.getId()).thenReturn(securityGroupId);
        Mockito.doReturn(securityGroupVO).when(vnfTemplateManager).createSecurityGroupForVnfAppliance(any(), any(), any(), any(DeployVnfApplianceCmd.class));

        List<Long> securityGroupIds = userVmManagerImpl.getSecurityGroupIdList(cmd, null, null, null);

        Assert.assertEquals(1, securityGroupIds.size());
        Assert.assertEquals(securityGroupId, securityGroupIds.get(0).longValue());

        Mockito.verify(userVmManagerImpl).getSecurityGroupIdList(cmd);
        Mockito.verify(vnfTemplateManager).createSecurityGroupForVnfAppliance(any(), any(), any(), any(DeployVnfApplianceCmd.class));
    }

    @Test
    public void getCurrentVmPasswordOrDefineNewPasswordTestTemplateIsNotPasswordEnabledReturnPreDefinedString() {
        String expected = "saved_password";

        Mockito.doReturn(false).when(vmTemplateVoMock).isEnablePassword();

        String result = userVmManagerImpl.getCurrentVmPasswordOrDefineNewPassword("", userVmVoMock, vmTemplateVoMock);

        Assert.assertEquals(expected, result);
    }

    @Test
    public void getCurrentVmPasswordOrDefineNewPasswordTestVmHasPasswordReturnCurrentPassword() {
        String expected = "current_password";

        Mockito.doReturn(true).when(vmTemplateVoMock).isEnablePassword();
        Mockito.doReturn(expected).when(userVmVoMock).getDetail("password");

        String result = userVmManagerImpl.getCurrentVmPasswordOrDefineNewPassword("", userVmVoMock, vmTemplateVoMock);

        Assert.assertEquals(expected, result);
    }

    @Test
    public void getCurrentVmPasswordOrDefineNewPasswordTestUserDefinedPasswordReturnNewPasswordAndSetVmPassword() {
        String expected = "new_password";

        Mockito.doReturn(true).when(vmTemplateVoMock).isEnablePassword();
        Mockito.doReturn(null).when(userVmVoMock).getDetail("password");
        Mockito.doCallRealMethod().when(userVmVoMock).setPassword(Mockito.any());
        Mockito.doCallRealMethod().when(userVmVoMock).getPassword();

        String result = userVmManagerImpl.getCurrentVmPasswordOrDefineNewPassword(expected, userVmVoMock, vmTemplateVoMock);

        Assert.assertEquals(expected, result);
        Assert.assertEquals(expected, userVmVoMock.getPassword());
    }

    @Test
    public void getCurrentVmPasswordOrDefineNewPasswordTestUserDefinedPasswordReturnRandomPasswordAndSetVmPassword() {
        String expected = "random_password";

        Mockito.doReturn(true).when(vmTemplateVoMock).isEnablePassword();
        Mockito.doReturn(null).when(userVmVoMock).getDetail("password");
        Mockito.doReturn(expected).when(managementServiceMock).generateRandomPassword();
        Mockito.doCallRealMethod().when(userVmVoMock).setPassword(Mockito.any());
        Mockito.doCallRealMethod().when(userVmVoMock).getPassword();

        String result = userVmManagerImpl.getCurrentVmPasswordOrDefineNewPassword("", userVmVoMock, vmTemplateVoMock);

        Assert.assertEquals(expected, result);
        Assert.assertEquals(expected, userVmVoMock.getPassword());
    }

    @Test
    public void testSetVmRequiredFieldsForImportNotImport() {
        userVmManagerImpl.setVmRequiredFieldsForImport(false, userVmVoMock, _dcMock,
                Hypervisor.HypervisorType.VMware, Mockito.mock(HostVO.class), Mockito.mock(HostVO.class), VirtualMachine.PowerState.PowerOn);
        Mockito.verify(userVmVoMock, never()).setDataCenterId(anyLong());
    }


    @Test
    public void createVirtualMachineWithCloudRuntimeException() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = new DeployVMCmd();
        ReflectionTestUtils.setField(deployVMCmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(deployVMCmd, "templateId", templateId);
        ReflectionTestUtils.setField(deployVMCmd, "serviceOfferingId", serviceOfferingId);
        deployVMCmd._accountService = accountService;

        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(serviceOffering.getState()).thenReturn(ServiceOffering.State.Active);

        when(entityManager.findById(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), nullable(Map.class));

        ServiceOfferingJoinVO svcOfferingMock = Mockito.mock(ServiceOfferingJoinVO.class);
        when(serviceOfferingJoinDao.findById(anyLong())).thenReturn(svcOfferingMock);
        when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        String vmId = "testId";
        CloudRuntimeException cre = new CloudRuntimeException("Error and CloudRuntimeException is thrown");
        cre.addProxyObject(vmId, "vmId");

        doThrow(cre).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        CloudRuntimeException creThrown = assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));
        ArrayList<ExceptionProxyObject> proxyIdList = creThrown.getIdProxyList();
        assertNotNull(proxyIdList != null );
        assertTrue(proxyIdList.stream().anyMatch( p -> p.getUuid().equals(vmId)));
    }

    @Test
    public void testSetVmRequiredFieldsForImportFromLastHost() {
        HostVO lastHost = Mockito.mock(HostVO.class);
        HostVO host = Mockito.mock(HostVO.class);
        Mockito.when(_dcMock.getId()).thenReturn(1L);
        Mockito.when(host.getId()).thenReturn(1L);
        Mockito.when(lastHost.getId()).thenReturn(2L);
        userVmManagerImpl.setVmRequiredFieldsForImport(true, userVmVoMock, _dcMock,
                Hypervisor.HypervisorType.VMware, host, lastHost, VirtualMachine.PowerState.PowerOn);
        Mockito.verify(userVmVoMock).setLastHostId(2L);
        Mockito.verify(userVmVoMock).setState(VirtualMachine.State.Running);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testRestoreVMNoVM() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();

        RestoreVMCmd cmd = Mockito.mock(RestoreVMCmd.class);
        when(cmd.getVmId()).thenReturn(vmId);
        when(cmd.getTemplateId()).thenReturn(2L);
        when(userVmDao.findById(vmId)).thenReturn(null);

        userVmManagerImpl.restoreVM(cmd);
    }

    @Test(expected = CloudRuntimeException.class)
    public void testRestoreVMWithVolumeSnapshots() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        Mockito.lenient().doReturn(accountMock).when(callContextMock).getCallingAccount();
        Mockito.lenient().doNothing().when(accountManager).checkAccess(accountMock, null, true, userVmVoMock);

        RestoreVMCmd cmd = Mockito.mock(RestoreVMCmd.class);
        when(cmd.getVmId()).thenReturn(vmId);
        when(cmd.getTemplateId()).thenReturn(2L);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        Mockito.doReturn(false).when(userVmManagerImpl).isVMPartOfAnyCKSCluster(userVmVoMock);

        userVmManagerImpl.restoreVM(cmd);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testRestoreVirtualMachineNoOwner() throws ResourceUnavailableException, InsufficientCapacityException {
        long userId = 1L;
        long accountId = 2L;
        long newTemplateId = 2L;
        when(accountMock.getId()).thenReturn(userId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getAccountId()).thenReturn(accountId);
        when(accountDao.findById(accountId)).thenReturn(null);

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, newTemplateId, null, false, null);
    }

    @Test(expected = PermissionDeniedException.class)
    public void testRestoreVirtualMachineOwnerDisabled() throws ResourceUnavailableException, InsufficientCapacityException {
        long userId = 1L;
        long accountId = 2L;
        long newTemplateId = 2L;
        when(accountMock.getId()).thenReturn(userId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getAccountId()).thenReturn(accountId);
        when(accountDao.findById(accountId)).thenReturn(callerAccount);
        when(callerAccount.getState()).thenReturn(Account.State.DISABLED);

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, newTemplateId, null, false, null);
    }

    @Test(expected = CloudRuntimeException.class)
    public void testRestoreVirtualMachineNotInRightState() throws ResourceUnavailableException, InsufficientCapacityException {
        long userId = 1L;
        long accountId = 2L;
        long newTemplateId = 2L;
        when(accountMock.getId()).thenReturn(userId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getAccountId()).thenReturn(accountId);
        when(userVmVoMock.getUuid()).thenReturn("a967643d-7633-4ab4-ac26-9c0b63f50cc1");
        when(accountDao.findById(accountId)).thenReturn(callerAccount);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Starting);

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, newTemplateId, null, false, null);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testRestoreVirtualMachineNoRootVolume() throws ResourceUnavailableException, InsufficientCapacityException {
        long userId = 1L;
        long accountId = 2L;
        long currentTemplateId = 1L;
        long newTemplateId = 2L;
        when(accountMock.getId()).thenReturn(userId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getAccountId()).thenReturn(accountId);
        when(userVmVoMock.getUuid()).thenReturn("a967643d-7633-4ab4-ac26-9c0b63f50cc1");
        when(accountDao.findById(accountId)).thenReturn(callerAccount);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);
        when(userVmVoMock.getTemplateId()).thenReturn(currentTemplateId);

        VMTemplateVO currentTemplate = Mockito.mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(currentTemplateId)).thenReturn(currentTemplate);
        when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(new ArrayList<>());

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, newTemplateId, null, false, null);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testRestoreVirtualMachineMoreThanOneRootVolume() throws ResourceUnavailableException, InsufficientCapacityException {
        long userId = 1L;
        long accountId = 2L;
        long currentTemplateId = 1L;
        long newTemplateId = 2L;
        when(accountMock.getId()).thenReturn(userId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getAccountId()).thenReturn(accountId);
        when(userVmVoMock.getUuid()).thenReturn("a967643d-7633-4ab4-ac26-9c0b63f50cc1");
        when(accountDao.findById(accountId)).thenReturn(callerAccount);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);
        when(userVmVoMock.getTemplateId()).thenReturn(currentTemplateId);

        VMTemplateVO currentTemplate = Mockito.mock(VMTemplateVO.class);
        when(currentTemplate.isDeployAsIs()).thenReturn(false);
        when(templateDao.findByIdIncludingRemoved(currentTemplateId)).thenReturn(currentTemplate);
        List<VolumeVO> volumes = new ArrayList<>();
        VolumeVO rootVolume1 = Mockito.mock(VolumeVO.class);
        volumes.add(rootVolume1);
        VolumeVO rootVolume2 = Mockito.mock(VolumeVO.class);
        volumes.add(rootVolume2);
        when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(volumes);

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, newTemplateId, null, false, null);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testRestoreVirtualMachineWithVMSnapshots() throws ResourceUnavailableException, InsufficientCapacityException {
        long userId = 1L;
        long accountId = 2L;
        long currentTemplateId = 1L;
        long newTemplateId = 2L;
        when(accountMock.getId()).thenReturn(userId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getAccountId()).thenReturn(accountId);
        when(accountDao.findById(accountId)).thenReturn(callerAccount);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);
        when(userVmVoMock.getTemplateId()).thenReturn(currentTemplateId);

        VMTemplateVO currentTemplate = Mockito.mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(currentTemplateId)).thenReturn(currentTemplate);
        List<VolumeVO> volumes = new ArrayList<>();
        VolumeVO rootVolumeOfVm = Mockito.mock(VolumeVO.class);
        volumes.add(rootVolumeOfVm);
        when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(volumes);
        List<VMSnapshotVO> vmSnapshots = new ArrayList<>();
        VMSnapshotVO vmSnapshot = Mockito.mock(VMSnapshotVO.class);
        vmSnapshots.add(vmSnapshot);
        when(vmSnapshotDaoMock.findByVm(vmId)).thenReturn(vmSnapshots);

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, newTemplateId, null, false, null);
    }

    @Test
    public void addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecifiedTestDetailsConstantIsNotNullDoNothing() {
        int currentValue = 123;

        for (String detailsConstant : detailsConstants) {
            userVmManagerImpl.addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(null, customParameters, detailsConstant, currentValue);
        }

        Assert.assertEquals("2048", customParameters.get(VmDetailConstants.MEMORY));
        Assert.assertEquals("4", customParameters.get(VmDetailConstants.CPU_NUMBER));
        Assert.assertEquals("1000", customParameters.get(VmDetailConstants.CPU_SPEED));
    }

    @Test
    public void addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecifiedTestNewValueIsNotNullDoNothing() {
        Map<String, String> details = new HashMap<>();
        int currentValue = 123;

        for (String detailsConstant : detailsConstants) {
            userVmManagerImpl.addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(321, details, detailsConstant, currentValue);
        }

        Assert.assertNull(details.get(VmDetailConstants.MEMORY));
        Assert.assertNull(details.get(VmDetailConstants.CPU_NUMBER));
        Assert.assertNull(details.get(VmDetailConstants.CPU_SPEED));
    }

    @Test
    public void addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecifiedTestBothValuesAreNullKeepCurrentValue() {
        Map<String, String> details = new HashMap<>();
        int currentValue = 123;

        for (String detailsConstant : detailsConstants) {
            userVmManagerImpl.addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(null, details, detailsConstant, currentValue);
        }

        Assert.assertEquals(details.get(VmDetailConstants.MEMORY), String.valueOf(currentValue));
        Assert.assertEquals(details.get(VmDetailConstants.CPU_NUMBER), String.valueOf(currentValue));
        Assert.assertEquals(details.get(VmDetailConstants.CPU_SPEED),String.valueOf(currentValue));
    }

    @Test
    public void addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecifiedTestNeitherValueIsNullDoNothing() {
        int currentValue = 123;

        for (String detailsConstant : detailsConstants) {
            userVmManagerImpl.addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(321, customParameters, detailsConstant, currentValue);
        }

        Assert.assertEquals("2048", customParameters.get(VmDetailConstants.MEMORY));
        Assert.assertEquals("4", customParameters.get(VmDetailConstants.CPU_NUMBER));
        Assert.assertEquals("1000", customParameters.get(VmDetailConstants.CPU_SPEED));
    }

    @Test
    public void updateInstanceDetailsMapWithCurrentValuesForAbsentDetailsTestAllConstantsAreUpdated() {
        Mockito.doReturn(serviceOffering).when(_serviceOfferingDao).findById(Mockito.anyLong());
        Mockito.doReturn(1L).when(vmInstanceMock).getId();
        Mockito.doReturn(1L).when(vmInstanceMock).getServiceOfferingId();
        Mockito.doReturn(serviceOffering).when(_serviceOfferingDao).findByIdIncludingRemoved(Mockito.anyLong(), Mockito.anyLong());
        userVmManagerImpl.updateInstanceDetailsMapWithCurrentValuesForAbsentDetails(null, vmInstanceMock, 0L);

        Mockito.verify(userVmManagerImpl).addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(Mockito.any(), Mockito.any(), Mockito.eq(VmDetailConstants.CPU_SPEED), Mockito.any());
        Mockito.verify(userVmManagerImpl).addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(Mockito.any(), Mockito.any(), Mockito.eq(VmDetailConstants.MEMORY), Mockito.any());
        Mockito.verify(userVmManagerImpl).addCurrentDetailValueToInstanceDetailsMapIfNewValueWasNotSpecified(Mockito.any(), Mockito.any(), Mockito.eq(VmDetailConstants.CPU_NUMBER), Mockito.any());
    }

    @Test
    public void testCheckVolumesLimits() {
        long diskOffId1 = 1L;
        DiskOfferingVO diskOfferingVO1 = Mockito.mock(DiskOfferingVO.class);
        Mockito.when(diskOfferingDao.findById(diskOffId1)).thenReturn(diskOfferingVO1);
        Mockito.when(resourceLimitMgr.getResourceLimitStorageTags(diskOfferingVO1)).thenReturn(List.of("tag1", "tag2"));
        long diskOffId2 = 2L;
        DiskOfferingVO diskOfferingVO2 = Mockito.mock(DiskOfferingVO.class);
        Mockito.when(diskOfferingDao.findById(diskOffId2)).thenReturn(diskOfferingVO2);
        Mockito.when(resourceLimitMgr.getResourceLimitStorageTags(diskOfferingVO2)).thenReturn(List.of("tag2"));
        long diskOffId3 = 3L;
        DiskOfferingVO diskOfferingVO3 = Mockito.mock(DiskOfferingVO.class);
        Mockito.when(diskOfferingDao.findById(diskOffId3)).thenReturn(diskOfferingVO3);
        Mockito.when(resourceLimitMgr.getResourceLimitStorageTags(diskOfferingVO3)).thenReturn(new ArrayList<>());

        VolumeVO vol1 = Mockito.mock(VolumeVO.class);
        Mockito.when(vol1.getDiskOfferingId()).thenReturn(diskOffId1);
        Mockito.when(vol1.getSize()).thenReturn(10L);
        Mockito.when(vol1.isDisplay()).thenReturn(true);
        VolumeVO undisplayedVolume = Mockito.mock(VolumeVO.class); // shouldn't be considered for limits
        Mockito.when(undisplayedVolume.isDisplay()).thenReturn(false);
        VolumeVO vol3 = Mockito.mock(VolumeVO.class);
        Mockito.when(vol3.getDiskOfferingId()).thenReturn(diskOffId2);
        Mockito.when(vol3.getSize()).thenReturn(30L);
        Mockito.when(vol3.isDisplay()).thenReturn(true);
        VolumeVO vol4 = Mockito.mock(VolumeVO.class);
        Mockito.when(vol4.getDiskOfferingId()).thenReturn(diskOffId3);
        Mockito.when(vol4.getSize()).thenReturn(40L);
        Mockito.when(vol4.isDisplay()).thenReturn(true);
        VolumeVO vol5 = Mockito.mock(VolumeVO.class);
        Mockito.when(vol5.getDiskOfferingId()).thenReturn(diskOffId1);
        Mockito.when(vol5.getSize()).thenReturn(50L);
        Mockito.when(vol5.isDisplay()).thenReturn(true);

        List<VolumeVO> volumes = List.of(vol1, undisplayedVolume, vol3, vol4, vol5);
        List<Reserver> reservations = new ArrayList<>();

        try (MockedConstruction<CheckedReservation> mockCheckedReservation = Mockito.mockConstruction(CheckedReservation.class)) {
            userVmManagerImpl.checkVolumesLimits(account, volumes, reservations);
            Assert.assertEquals(8, reservations.size());
        } catch (ResourceAllocationException e) {
            Assert.fail(e.getMessage());
        }
    }

    @Test
    public void testValidateStrictHostTagCheckPass() {
        ServiceOfferingVO serviceOffering = Mockito.mock(ServiceOfferingVO.class);
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);

        VMInstanceVO vm = Mockito.mock(VMInstanceVO.class);
        HostVO destinationHostVO = Mockito.mock(HostVO.class);

        Mockito.when(_serviceOfferingDao.findByIdIncludingRemoved(1L)).thenReturn(serviceOffering);
        Mockito.when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);

        Mockito.when(vm.getServiceOfferingId()).thenReturn(1L);
        Mockito.when(vm.getTemplateId()).thenReturn(2L);

        Mockito.when(destinationHostVO.checkHostServiceOfferingAndTemplateTags(Mockito.any(ServiceOffering.class), Mockito.any(VirtualMachineTemplate.class), Mockito.anySet())).thenReturn(true);

        userVmManagerImpl.validateStrictHostTagCheck(vm, destinationHostVO);

        Mockito.verify(
                destinationHostVO, times(1)
        ).checkHostServiceOfferingAndTemplateTags(Mockito.any(ServiceOffering.class), Mockito.any(VirtualMachineTemplate.class), Mockito.anySet());
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateStrictHostTagCheckFail() {
        ServiceOfferingVO serviceOffering = Mockito.mock(ServiceOfferingVO.class);
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);

        VMInstanceVO vm = Mockito.mock(VMInstanceVO.class);
        HostVO destinationHostVO = Mockito.mock(HostVO.class);

        Mockito.when(_serviceOfferingDao.findByIdIncludingRemoved(1L)).thenReturn(serviceOffering);
        Mockito.when(templateDao.findByIdIncludingRemoved(2L)).thenReturn(template);

        Mockito.when(vm.getServiceOfferingId()).thenReturn(1L);
        Mockito.when(vm.getTemplateId()).thenReturn(2L);

        Mockito.when(destinationHostVO.checkHostServiceOfferingAndTemplateTags(Mockito.any(ServiceOffering.class), Mockito.any(VirtualMachineTemplate.class), Mockito.anySet())).thenReturn(false);
        userVmManagerImpl.validateStrictHostTagCheck(vm, destinationHostVO);
    }

    public void testGetRootVolumeSizeForVmRestore() {
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        Mockito.when(template.getSize()).thenReturn(10L * GiB_TO_BYTES);
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        Mockito.when(userVm.getId()).thenReturn(1L);
        DiskOffering diskOffering = Mockito.mock(DiskOffering.class);
        Mockito.when(diskOffering.isCustomized()).thenReturn(false);
        Mockito.when(diskOffering.getDiskSize()).thenReturn(8L * GiB_TO_BYTES);
        Map<String, String> details = new HashMap<>();
        details.put(VmDetailConstants.ROOT_DISK_SIZE, "16");
        VMInstanceDetailVO vmRootDiskSizeDetail = Mockito.mock(VMInstanceDetailVO.class);
        Mockito.when(vmRootDiskSizeDetail.getValue()).thenReturn("20");
        Mockito.when(vmInstanceDetailsDao.findDetail(1L, VmDetailConstants.ROOT_DISK_SIZE)).thenReturn(vmRootDiskSizeDetail);
        Long actualSize = userVmManagerImpl.getRootVolumeSizeForVmRestore(null, template, userVm, diskOffering, details, false);
        Assert.assertEquals(16 * GiB_TO_BYTES, actualSize.longValue());
    }

    @Test
    public void testGetRootVolumeSizeForVmRestoreNullDiskOfferingAndEmptyDetails() {
        VMTemplateVO template = Mockito.mock(VMTemplateVO.class);
        Mockito.when(template.getSize()).thenReturn(10L * GiB_TO_BYTES);
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        Mockito.when(userVm.getId()).thenReturn(1L);
        DiskOffering diskOffering = null;
        Map<String, String> details = new HashMap<>();
        VMInstanceDetailVO vmRootDiskSizeDetail = Mockito.mock(VMInstanceDetailVO.class);
        Mockito.when(vmRootDiskSizeDetail.getValue()).thenReturn("20");
        Mockito.when(vmInstanceDetailsDao.findDetail(1L, VmDetailConstants.ROOT_DISK_SIZE)).thenReturn(vmRootDiskSizeDetail);
        Long actualSize = userVmManagerImpl.getRootVolumeSizeForVmRestore(null, template, userVm, diskOffering, details, false);
        Assert.assertEquals(20 * GiB_TO_BYTES, actualSize.longValue());
    }

    @Test
    public void checkExpungeVMPermissionTestAccountIsNotAdminConfigFalseThrowsPermissionDeniedException () {
        Mockito.doReturn(false).when(accountManager).isAdmin(Mockito.anyLong());
        Mockito.doReturn(false).when(userVmManagerImpl).getConfigAllowUserExpungeRecoverVm(Mockito.anyLong());

        Assert.assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.checkExpungeVmPermission(accountMock, null));
    }
    @Test
    public void checkExpungeVmPermissionTestAccountIsNotAdminConfigTrueNoApiAccessThrowsPermissionDeniedException () {
        Mockito.doReturn(false).when(accountManager).isAdmin(Mockito.anyLong());
        Mockito.doReturn(true).when(userVmManagerImpl).getConfigAllowUserExpungeRecoverVm(Mockito.anyLong());
        doThrow(PermissionDeniedException.class).when(accountManager).checkApiAccess(accountMock, "expungeVirtualMachine", null);

        Assert.assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.checkExpungeVmPermission(accountMock, null));
    }
    @Test
    public void checkExpungeVmPermissionTestAccountIsNotAdminConfigTrueHasApiAccessReturnNothing () {
        Mockito.doReturn(false).when(accountManager).isAdmin(Mockito.anyLong());
        Mockito.doReturn(true).when(userVmManagerImpl).getConfigAllowUserExpungeRecoverVm(Mockito.anyLong());

        userVmManagerImpl.checkExpungeVmPermission(accountMock, null);
    }
    @Test
    public void checkExpungeVmPermissionTestAccountIsAdminNoApiAccessThrowsPermissionDeniedException () {
        Mockito.doReturn(true).when(accountManager).isAdmin(Mockito.anyLong());
        doThrow(PermissionDeniedException.class).when(accountManager).checkApiAccess(accountMock, "expungeVirtualMachine", null);

        Assert.assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.checkExpungeVmPermission(accountMock, null));
    }
    @Test
    public void checkExpungeVmPermissionTestAccountIsAdminHasApiAccessReturnNothing () {
        Mockito.doReturn(true).when(accountManager).isAdmin(Mockito.anyLong());

        userVmManagerImpl.checkExpungeVmPermission(accountMock, null);
    }

    @Test
    public void validateIfVmSupportsMigrationTestVmIsNullThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("There is no VM by ID [%s].", 1L);

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmSupportsMigration(null, 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVmSupportsMigrationTestVmIsRunningThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Unable to move VM [%s] in [%s] state.", userVmVoMock, VirtualMachine.State.Running);
        Mockito.doReturn(VirtualMachine.State.Running).when(userVmVoMock).getState();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmSupportsMigration(userVmVoMock, 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVmSupportsMigrationTestVmIsSharedFileSystemInstanceThrowsInvalidParameterValueException() {
        Mockito.doReturn(UserVmManager.SHAREDFSVM).when(userVmVoMock).getUserVmType();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmSupportsMigration(userVmVoMock, 1L);
        });

        Assert.assertEquals("Migration is not supported for Shared FileSystem Instances.", assertThrows.getMessage());
    }

    @Test
    public void validateIfVmSupportsMigrationTestVmIsNotRunningDoesNotThrowInvalidParameterValueException() {
        userVmManagerImpl.validateIfVmSupportsMigration(userVmVoMock, 1L);
    }

    @Test
    public void validateOldAndNewAccountsTestBothAreValidDoNothing() {
        Account newAccount = Mockito.mock(Account.class);
        Mockito.doReturn(1L).when(newAccount).getAccountId();

        userVmManagerImpl.validateOldAndNewAccounts(accountMock, newAccount, 1L, "", 1L);
    }

    @Test
    public void validateOldAndNewAccountsTestOldAccountIsNullThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Invalid old account [%s] for VM in domain [%s].", userVmVoMock.getAccountId(), assignVmCmdMock.getDomainId());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateOldAndNewAccounts(null, accountMock, userVmVoMock.getAccountId(), "", assignVmCmdMock.getDomainId());
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateOldAndNewAccountsTestNewAccountIsNullThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Invalid new account [%s] for VM in domain [%s].", assignVmCmdMock.getAccountName(), assignVmCmdMock.getDomainId());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateOldAndNewAccounts(accountMock, null, 1L, assignVmCmdMock.getAccountName(), assignVmCmdMock.getDomainId());
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateOldAndNewAccountsTestNewAccountStateIsDisabledThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("The new account owner [%s] is disabled.", accountMock);

        Mockito.doReturn(Account.State.DISABLED).when(accountMock).getState();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateOldAndNewAccounts(accountMock, accountMock, 1L, "", 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateOldAndNewAccountsTestOldAccountIsTheSameAsNewAccountThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("The new account [%s] is the same as the old account.", accountMock);

        Mockito.doReturn(Account.State.ENABLED).when(accountMock).getState();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateOldAndNewAccounts(accountMock, accountMock, 1L, "", 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateOldAndNewAccountsTestOldAccountIsNotTheSameAsNewAccountDoesNotThrowInvalidParameterValueException() {
        AccountVO oldAccount = new AccountVO();
        Mockito.doReturn(1L).when(accountMock).getAccountId();

        userVmManagerImpl.validateOldAndNewAccounts(oldAccount, accountMock, 1L, "", 1L);
    }

    @Test
    public void checkCallerAccessToAccountsTestCallsCheckAccessToOldAccountAndNewAccount() {
        AccountVO oldAccount = new AccountVO();

        userVmManagerImpl.checkCallerAccessToAccounts(callerAccount, oldAccount, accountMock);

        Mockito.verify(accountManager).checkAccess(callerAccount, null, true, oldAccount);
        Mockito.verify(accountManager).checkAccess(callerAccount, null, true, accountMock);
    }

    @Test
    public void validateIfVmHasNoRulesTestPortForwardingRulesExistThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Remove any Port Forwarding rules for VM [%s] before assigning it to another user.", userVmVoMock);

        Mockito.doReturn(portForwardingRulesListMock).when(portForwardingRulesDaoMock).listByVm(Mockito.anyLong());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmHasNoRules(userVmVoMock, 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVmHasNoRulesTestStaticNatRulesExistThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Remove the StaticNat rules for VM [%s] before assigning it to another user.", userVmVoMock);

        Mockito.doReturn(firewallRuleVoListMock).when(firewallRulesDaoMock).listStaticNatByVmId(Mockito.anyLong());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmHasNoRules(userVmVoMock, 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVmHasNoRulesTestLoadBalancingRulesExistThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Remove the Load Balancing rules for VM [%s] before assigning it to another user.", userVmVoMock);

        Mockito.doReturn(loadBalancerVmMapVoListMock).when(loadBalancerVmMapDaoMock).listByInstanceId(Mockito.anyLong());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmHasNoRules(userVmVoMock, 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVmHasNoRulesTestOneToOneNatRulesExistThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Remove the One to One Nat rule for VM [%s] for IP [%s].", userVmVoMock, ipAddressVoMock.toString());

        LinkedList<IPAddressVO> ipAddressVoList = new LinkedList<>();

        Mockito.doReturn(ipAddressVoList).when(ipAddressDaoMock).findAllByAssociatedVmId(Mockito.anyLong());
        ipAddressVoList.add(ipAddressVoMock);
        Mockito.doReturn(true).when(ipAddressVoMock).isOneToOneNat();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVmHasNoRules(userVmVoMock, 1L);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVmHasNoRulesTestOneToOneNatRulesDoNotExistDoesNotThrowInvalidParameterValueException() {
        userVmManagerImpl.validateIfVmHasNoRules(userVmVoMock, 1L);
    }

    @Test
    public void verifyResourceLimitsForAccountAndStorageTestCountOnlyRunningVmsInResourceLimitationIsTrueDoesNotCallVmResourceLimitCheck() throws ResourceAllocationException {
        List<Reserver> reservations = new ArrayList<>();
        LinkedList<VolumeVO> volumeVoList = new LinkedList<>();
        Mockito.doReturn(true).when(userVmManagerImpl).countOnlyRunningVmsInResourceLimitation();

        userVmManagerImpl.verifyResourceLimitsForAccountAndStorage(accountMock, userVmVoMock, serviceOfferingVoMock, volumeVoList, virtualMachineTemplateMock, reservations);

        Mockito.verify(resourceLimitMgr, Mockito.never()).checkVmResourceLimit(Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(resourceLimitMgr, Mockito.never()).checkVolumeResourceLimit(Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    public void verifyResourceLimitsForAccountAndStorageTestCountOnlyRunningVmsInResourceLimitationIsFalseCallsVmResourceLimitCheck() throws ResourceAllocationException {
        List<Reserver> reservations = new ArrayList<>();
        LinkedList<VolumeVO> volumeVoList = new LinkedList<>();
        Mockito.doReturn(false).when(userVmManagerImpl).countOnlyRunningVmsInResourceLimitation();

        userVmManagerImpl.verifyResourceLimitsForAccountAndStorage(accountMock, userVmVoMock, serviceOfferingVoMock, volumeVoList, virtualMachineTemplateMock, reservations);

        Mockito.verify(resourceLimitMgr).checkVmResourceLimit(Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(userVmManagerImpl).checkVolumesLimits(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    public void validateIfNewOwnerHasAccessToTemplateTestTemplateIsNullThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Template for VM [%s] cannot be found.", userVmVoMock.getUuid());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfNewOwnerHasAccessToTemplate(userVmVoMock, accountMock, null);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfNewOwnerHasAccessToTemplateTestCallCheckAccessWhenTemplateIsNotPublic() {
        userVmManagerImpl.validateIfNewOwnerHasAccessToTemplate(userVmVoMock, accountMock, virtualMachineTemplateMock);

        Mockito.verify(accountManager).checkAccess(accountMock, SecurityChecker.AccessType.UseEntry, true, virtualMachineTemplateMock);
    }

    @Test
    public void updateVmOwnerTestCallsSetAccountIdSetDomainIdAndPersist() {
        userVmManagerImpl.updateVmOwner(accountMock, userVmVoMock, 1L, 1L);

        Mockito.verify(userVmVoMock).setAccountId(Mockito.anyLong());
        Mockito.verify(userVmVoMock).setDomainId(Mockito.anyLong());
        Mockito.verify(userVmDao).persist(userVmVoMock);
    }

    @Test
    public void updateVmNetworkTestCallsUpdateBasicTypeNetworkForVmIfBasicTypeZone() throws InsufficientCapacityException, ResourceAllocationException {
        Mockito.doReturn(_dcMock).when(_dcDao).findById(Mockito.anyLong());
        Mockito.doReturn(DataCenter.NetworkType.Basic).when(_dcMock).getNetworkType();
        Mockito.doNothing().when(userVmManagerImpl).updateBasicTypeNetworkForVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any());

        userVmManagerImpl.updateVmNetwork(assignVmCmdMock, callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock);

        Mockito.verify(userVmManagerImpl).updateBasicTypeNetworkForVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any());
    }

    @Test
    public void updateVmNetworkTestCallsUpdateAdvancedTypeNetworkForVmIfNotBasicTypeZone() throws InsufficientCapacityException, ResourceAllocationException {
        Mockito.doReturn(_dcMock).when(_dcDao).findById(Mockito.anyLong());
        Mockito.doReturn(DataCenter.NetworkType.Advanced).when(_dcMock).getNetworkType();
        Mockito.doNothing().when(userVmManagerImpl).updateAdvancedTypeNetworkForVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any());

        userVmManagerImpl.updateVmNetwork(assignVmCmdMock, callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock);

        Mockito.verify(userVmManagerImpl).updateAdvancedTypeNetworkForVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    public void updateVmNetworkKeepingTheNicsLeavesTheRoutersUntilTheOwnerChangeIsCommitted() throws Exception {
        Mockito.doReturn(true).when(assignVmCmdMock).isSkipNetwork();

        userVmManagerImpl.updateVmNetwork(assignVmCmdMock, callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock);

        Mockito.verify(userVmManagerImpl, Mockito.never()).updateDhcpEntriesOwner(Mockito.any());
        Mockito.verifyNoInteractions(virtualNetworkApplianceMock);
    }

    @Test
    public void updateDhcpEntriesOwnerGivesTheRoutersEveryNicsEntry() {
        Mockito.doReturn(5L).when(userVmVoMock).getId();
        NicVO first = Mockito.mock(NicVO.class);
        NicVO second = Mockito.mock(NicVO.class);
        Mockito.doReturn(List.of(first, second)).when(nicDao).listByVmId(5L);

        userVmManagerImpl.updateDhcpEntriesOwner(userVmVoMock);

        Mockito.verify(virtualNetworkApplianceMock).refreshDhcpEntry(userVmVoMock, first);
        Mockito.verify(virtualNetworkApplianceMock).refreshDhcpEntry(userVmVoMock, second);
    }

    @Test
    public void aRefreshThatFailsNeverFailsTheCommittedOwnerChange() {
        Mockito.doReturn(5L).when(userVmVoMock).getId();
        NicVO first = Mockito.mock(NicVO.class);
        NicVO second = Mockito.mock(NicVO.class);
        Mockito.doReturn(List.of(first, second)).when(nicDao).listByVmId(5L);
        Mockito.doThrow(new CloudRuntimeException("no router to ask")).when(virtualNetworkApplianceMock).refreshDhcpEntry(userVmVoMock, first);

        userVmManagerImpl.updateDhcpEntriesOwner(userVmVoMock);

        Mockito.verify(virtualNetworkApplianceMock).refreshDhcpEntry(userVmVoMock, second);
    }

    @Test
    public void moveVmToUserKeepingTheNicsGivesTheRoutersTheNewOwnerAfterTheChangeIsCommitted() throws Exception {
        LinkedList<VolumeVO> volumes = new LinkedList<>();
        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(true).when(assignVmCmdMock).isSkipNetwork();
        Mockito.doReturn(volumes).when(volumeDaoMock).findByInstance(Mockito.anyLong());
        Mockito.doReturn(accountMock).when(accountManager).finalizeOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doReturn(domainVoMock).when(domainDaoMock).findById(Mockito.anyLong());
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        Mockito.doNothing().when(userVmManagerImpl).verifyResourceLimitsForAccountAndStorage(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any());
        GlobalLock namesLock = Mockito.mock(GlobalLock.class);
        Mockito.doReturn(namesLock).when(userVmManagerImpl).lockInstanceNames(Mockito.anyLong());
        Mockito.doNothing().when(userVmManagerImpl).unlockInstanceNames(namesLock);
        boolean[] inTransaction = {false};
        List<String> calls = new ArrayList<>();
        Mockito.doAnswer(invocation -> calls.add("owner changed, in transaction: " + inTransaction[0])).when(userVmManagerImpl)
                .executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                        Mockito.any());
        Mockito.doAnswer(invocation -> calls.add("routers told, in transaction: " + inTransaction[0])).when(userVmManagerImpl).updateDhcpEntriesOwner(userVmVoMock);

        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDaoMock);
        when(vmInstanceDaoMock.lockRow(anyLong(), eq(true))).thenReturn(userVmVoMock);
        when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenReturn(serviceOfferingVoMock);
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallback.class))).thenAnswer(invocation -> {
                inTransaction[0] = true;
                try {
                    return ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null);
                } finally {
                    inTransaction[0] = false;
                }
            });
            userVmManagerImpl.moveVmToUser(assignVmCmdMock);
        }

        Assert.assertEquals(List.of("owner changed, in transaction: true", "routers told, in transaction: false"), calls);
    }

    @Test
    public void cleanupOfOldOwnerNicsForNetworkTestCallsCleanupNicsAndRemoveNics() {
        userVmManagerImpl.cleanupOfOldOwnerNicsForNetwork(virtualMachineProfileMock);

        Mockito.verify(_networkMgr).cleanupNics(virtualMachineProfileMock);
        Mockito.verify(_networkMgr).removeNics(virtualMachineProfileMock);
    }

    @Test
    public void addDefaultNetworkToNetworkListTestDefaultNetworkIsNullThrowsInvalidParameterValueException() {
        String expectedMessage = "Unable to find a default network to start a VM.";

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.addDefaultNetworkToNetworkList(networkVoListMock, null);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void addDefaultNetworkToNetworkListTestDefaultNetworkIsNotNullAddNetworkToNetworkList() {
        userVmManagerImpl.addDefaultNetworkToNetworkList(networkVoListMock, networkMock);

        Mockito.verify(networkVoListMock).add(Mockito.any());
    }

    @Test
    public void allocateNetworksForVmTestCallsNetworkManagerAllocate() throws InsufficientCapacityException {
        LinkedHashMap<Network, List<? extends NicProfile>> networks = new LinkedHashMap<>();

        Mockito.doReturn(userVmVoMock).when(virtualMachineManager).findById(Mockito.anyLong());

        userVmManagerImpl.allocateNetworksForVm(userVmVoMock, networks);

        Mockito.verify(_networkMgr).allocate(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    public void addSecurityGroupsToVmTestIsVmWareAndSecurityGroupIdListIsNotNullThrowsInvalidParameterValueException() {
        String expectedMessage = "Security group feature is not supported for VMWare hypervisor.";
        LinkedList<Long> securityGroupIdList = new LinkedList<>();

        Mockito.doReturn(Hypervisor.HypervisorType.VMware).when(virtualMachineTemplateMock).getHypervisorType();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.addSecurityGroupsToVm(accountMock, userVmVoMock, virtualMachineTemplateMock, securityGroupIdList, networkMock);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void addSecurityGroupsToVmTestIsNotVmWareDefaultNetworkIsNullAndNetworkModelCanAddDefaultSecurityGroupCallsAddDefaultSecurityGroupToSecurityGroupIdList() {
        LinkedList<Long> securityGroupIdList = new LinkedList<>();

        Mockito.doReturn(Hypervisor.HypervisorType.KVM).when(virtualMachineTemplateMock).getHypervisorType();
        Mockito.doReturn(true).when(networkModel).canAddDefaultSecurityGroup();
        Mockito.doReturn(securityGroupVoMock).when(securityGroupManagerMock).getDefaultSecurityGroup(Mockito.anyLong());

        userVmManagerImpl.addSecurityGroupsToVm(accountMock, userVmVoMock, virtualMachineTemplateMock, securityGroupIdList, null);

        Mockito.verify(userVmManagerImpl).addDefaultSecurityGroupToSecurityGroupIdList(accountMock, securityGroupIdList);
        Mockito.verify(securityGroupManagerMock).addInstanceToGroups(Mockito.any(), Mockito.any());
    }

    @Test
    public void addNetworksToNetworkIdListTestCallsKeepOldSharedNetworkForVmAndAddAdditionalNetworksToVm() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        userVmManagerImpl.addNetworksToNetworkIdList(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics,
                requestedIPv6ForNics);

        Mockito.verify(userVmManagerImpl).keepOldSharedNetworkForVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);
        Mockito.verify(userVmManagerImpl).addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);
    }

    @Test
    public void getOfferingWithRequiredAvailabilityForNetworkCreationTestRequiredOfferingsListHasNoOfferingsThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Unable to find network offering with availability [%s] to automatically create the network as a part of VM creation.",
                NetworkOffering.Availability.Required);
        LinkedList<NetworkOfferingVO> requiredOfferings = new LinkedList<>();

        Mockito.doReturn(requiredOfferings).when(networkOfferingDaoMock).listByAvailability(NetworkOffering.Availability.Required, false);

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.getOfferingWithRequiredAvailabilityForNetworkCreation();
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void getOfferingWithRequiredAvailabilityForNetworkCreationTestFirstOfferingIsNotEnabledThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Required network offering ID [%s] is not in [%s] state.", 1L, NetworkOffering.State.Enabled);

        Mockito.doReturn(networkOfferingVoListMock).when(networkOfferingDaoMock).listByAvailability(NetworkOffering.Availability.Required, false);
        Mockito.doReturn(networkOfferingVoMock).when(networkOfferingVoListMock).get(0);

        Mockito.doReturn(NetworkOffering.State.Disabled).when(networkOfferingVoMock).getState();

        Mockito.doReturn(1L).when(networkOfferingVoMock).getId();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.getOfferingWithRequiredAvailabilityForNetworkCreation();
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test(expected = CloudRuntimeException.class)
    public void selectApplicableNetworkToCreateVmTestVirtualNetworkIsEmptyThrowsException() throws InsufficientCapacityException,
            ResourceAllocationException {

        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        LinkedList<? extends Network> virtualNetworks = new LinkedList<>();

        Mockito.doReturn(virtualNetworks).when(networkModel).listNetworksForAccount(Mockito.anyLong(), Mockito.anyLong(), Mockito.any());

        userVmManagerImpl.selectApplicableNetworkToCreateVm(accountMock, _dcMock, applicableNetworks);
    }

    @Test
    public void selectApplicableNetworkToCreateVmTestVirtualNetworkHasMultipleNetworksThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("More than one default isolated network has been found for account [%s]; please specify networkIDs.", accountMock);
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        LinkedList<NetworkVO> virtualNetworks = new LinkedList<>();

        Mockito.doReturn(virtualNetworks).when(networkModel).listNetworksForAccount(Mockito.anyLong(), Mockito.anyLong(), Mockito.any());

        virtualNetworks.add(networkMock);
        virtualNetworks.add(networkMock);

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.selectApplicableNetworkToCreateVm(accountMock, _dcMock, applicableNetworks);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void selectApplicableNetworkToCreateVmTestVirtualNetworkHasOneNetworkCallsNetworkDaoFindById() throws InsufficientCapacityException, ResourceAllocationException {
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();

        Mockito.doReturn(networkVoListMock).when(networkModel).listNetworksForAccount(Mockito.anyLong(), Mockito.anyLong(), Mockito.any());

        Mockito.doReturn(false).when(networkVoListMock).isEmpty();
        Mockito.doReturn(1).when(networkVoListMock).size();
        Mockito.doReturn(networkMock).when(networkVoListMock).get(0);

        userVmManagerImpl.selectApplicableNetworkToCreateVm(accountMock, _dcMock, applicableNetworks);

        Mockito.verify(_networkDao).findById(Mockito.anyLong());
    }

    @Test
    public void addDefaultSecurityGroupToSecurityGroupIdListTestDefaultGroupIsNullCallsCreateSecurityGroup() {
        String expected = "";
        LinkedList<Long> securityGroupIdList = Mockito.spy(new LinkedList<>());

        Mockito.doReturn(null).when(securityGroupManagerMock).getDefaultSecurityGroup(Mockito.anyLong());
        Mockito.doReturn(securityGroupVoMock).when(securityGroupManagerMock).createSecurityGroup(SecurityGroupManager.DEFAULT_GROUP_NAME,
                SecurityGroupManager.DEFAULT_GROUP_DESCRIPTION, 1L, 1L, expected);

        Mockito.doReturn(1L).when(accountMock).getDomainId();
        Mockito.doReturn(1L).when(accountMock).getId();
        Mockito.doReturn(expected).when(accountMock).getAccountName();
        Mockito.doReturn(1L).when(securityGroupVoMock).getId();

        userVmManagerImpl.addDefaultSecurityGroupToSecurityGroupIdList(accountMock, securityGroupIdList);

        Mockito.verify(securityGroupManagerMock).createSecurityGroup(SecurityGroupManager.DEFAULT_GROUP_NAME, SecurityGroupManager.DEFAULT_GROUP_DESCRIPTION, 1L, 1L, expected);
        Mockito.verify(securityGroupIdList).add(1L);
    }

    @Test
    public void addDefaultSecurityGroupToSecurityGroupIdListTestDefaultGroupIsPresentDoesNotCallAddIdToSecurityGroupIdList() {
        LinkedList<Long> securityGroupIdList = Mockito.spy(new LinkedList<>());

        securityGroupIdList.addFirst(1L);
        Mockito.doReturn(securityGroupVoMock).when(securityGroupManagerMock).getDefaultSecurityGroup(Mockito.anyLong());
        Mockito.doReturn(1L).when(securityGroupVoMock).getId();

        userVmManagerImpl.addDefaultSecurityGroupToSecurityGroupIdList(accountMock, securityGroupIdList);

        Mockito.verify(securityGroupIdList, Mockito.never()).add(Mockito.anyLong());
    }

    @Test
    public void addDefaultSecurityGroupToSecurityGroupIdListTestDefaultGroupIsNotPresentCallsAddIdToSecurityGroupIdList() {
        LinkedList<Long> securityGroupIdList = Mockito.spy(new LinkedList<>());

        Mockito.doReturn(securityGroupVoMock).when(securityGroupManagerMock).getDefaultSecurityGroup(Mockito.anyLong());
        Mockito.doReturn(1L).when(securityGroupVoMock).getId();

        userVmManagerImpl.addDefaultSecurityGroupToSecurityGroupIdList(accountMock, securityGroupIdList);

        Mockito.verify(securityGroupIdList).add(1L);
    }

    @Test
    public void keepOldSharedNetworkForVmTestNetworkIdListIsNotNullOrEmptyDoesNotCallFindDefaultNicForVm() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao, Mockito.never()).findDefaultNicForVM(Mockito.anyLong());
    }

    @Test
    public void keepOldSharedNetworkForVmTestNetworkIdListIsNullCallsFindDefaultNicForVm() {
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, null, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao).findDefaultNicForVM(Mockito.anyLong());
    }

    @Test
    public void keepOldSharedNetworkForVmTestNetworkIdListIsEmptyCallsFindDefaultNicForVm() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao).findDefaultNicForVM(Mockito.anyLong());
    }

    @Test
    public void keepOldSharedNetworkForVmTestDefaultNicOldIsNullDoesNotCallNetworkDaoFindById() {
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        Mockito.doReturn(null).when(nicDao).findDefaultNicForVM(Mockito.anyLong());

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, null, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(_networkDao, Mockito.never()).findById(Mockito.anyLong());
    }

    @Test
    public void keepOldSharedNetworkForVmTestDefaultNicOldIsNotNullCallsNetworkDaoFindById() {
        HashSet<NetworkVO> applicableNetworks = new HashSet<>();
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        Mockito.doReturn(new NicVO()).when(nicDao).findDefaultNicForVM(Mockito.anyLong());

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, null, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(_networkDao).findById(Mockito.anyLong());
    }

    @Test
    public void keepOldSharedNetworkForVmTestAccountCanNotUseNetworkDoesNotAddNetworkToApplicableNetworks() {
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        Mockito.doReturn(new NicVO()).when(nicDao).findDefaultNicForVM(Mockito.anyLong());
        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(false).when(userVmManagerImpl).canAccountUseNetwork(accountMock, networkMock);

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, null, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(applicableNetworks, Mockito.never()).add(Mockito.any());
    }

    @Test
    public void keepOldSharedNetworkForVmTestAccountCanUseNetworkAddsNetworkToApplicableNetworks() {
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        Mockito.doReturn(new NicVO()).when(nicDao).findDefaultNicForVM(Mockito.anyLong());
        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(true).when(userVmManagerImpl).canAccountUseNetwork(accountMock, networkMock);

        userVmManagerImpl.keepOldSharedNetworkForVm(userVmVoMock, accountMock, null, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(applicableNetworks).add(Mockito.any());
    }

    @Test
    public void addAdditionalNetworksToVmTestNetworkIdListIsNullDoesNotCallCheckNetworkPermissions() {
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, null, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(networkModel, Mockito.never()).checkNetworkPermissions(Mockito.any(), Mockito.any());
    }

    @Test
    public void addAdditionalNetworksToVmTestNetworkIdListIsEmptyDoesNotCallCheckNetworkPermissions() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(networkModel, Mockito.never()).checkNetworkPermissions(Mockito.any(), Mockito.any());
    }

    @Test
    public void addAdditionalNetworksToVmTestNetworkIsNullThrowsInvalidParameterValueException() {
        String expectedMessage = "Unable to find specified Network ID.";
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void addAdditionalNetworksToVmTestNetworkOfferingIsSystemOnlyThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Specified network [%s] is system only and cannot be used for VM deployment.", networkMock);
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(networkOfferingVoMock).when(entityManager).findById(Mockito.any(), Mockito.anyLong());
        Mockito.doReturn(true).when(networkOfferingVoMock).isSystemOnly();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void addAdditionalNetworksToVmTestNetworkIsNotSharedGuestTypeDoesNotCallNicDaoFindByNtwkIdAndInstanceId() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(networkOfferingVoMock).when(entityManager).findById(Mockito.any(), Mockito.anyLong());
        Mockito.doReturn(false).when(networkOfferingVoMock).isSystemOnly();
        Mockito.doReturn(Network.GuestType.L2).when(networkMock).getGuestType();

        userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao, Mockito.never()).findByNtwkIdAndInstanceId(Mockito.anyLong(), Mockito.anyLong());
    }

    @Test
    public void addAdditionalNetworksToVmTestNetworkIsNotDomainAclTypeDoesNotCallNicDaoFindByNtwkIdAndInstanceId() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(networkOfferingVoMock).when(entityManager).findById(Mockito.any(), Mockito.anyLong());
        Mockito.doReturn(false).when(networkOfferingVoMock).isSystemOnly();
        Mockito.doReturn(Network.GuestType.Shared).when(networkMock).getGuestType();
        Mockito.doReturn(ControlledEntity.ACLType.Account).when(networkMock).getAclType();

        userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao, Mockito.never()).findByNtwkIdAndInstanceId(Mockito.anyLong(), Mockito.anyLong());
    }

    @Test
    public void addAdditionalNetworksToVmTestOldNicIsNullDoesNotPutIpv4InRequestIpv4ForNics() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = Mockito.spy(new HashMap<>());
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(networkOfferingVoMock).when(entityManager).findById(Mockito.any(), Mockito.anyLong());
        Mockito.doReturn(false).when(networkOfferingVoMock).isSystemOnly();
        Mockito.doReturn(Network.GuestType.Shared).when(networkMock).getGuestType();
        Mockito.doReturn(ControlledEntity.ACLType.Domain).when(networkMock).getAclType();
        Mockito.doReturn(null).when(nicDao).findByNtwkIdAndInstanceId(Mockito.anyLong(), Mockito.anyLong());

        userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao).findByNtwkIdAndInstanceId(Mockito.anyLong(), Mockito.anyLong());
        Mockito.verify(requestedIPv4ForNics, Mockito.never()).put(Mockito.anyLong(), Mockito.any());
    }

    @Test
    public void addAdditionalNetworksToVmTestOldNicIsNotNullPutsIpv4InRequestIpv4ForNics() {
        LinkedList<Long> networkIdList = new LinkedList<>();
        HashSet<NetworkVO> applicableNetworks = Mockito.spy(new HashSet<>());
        HashMap<Long, String> requestedIPv4ForNics = Mockito.spy(new HashMap<>());
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();

        networkIdList.add(1L);

        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(networkOfferingVoMock).when(entityManager).findById(Mockito.any(), Mockito.anyLong());
        Mockito.doReturn(false).when(networkOfferingVoMock).isSystemOnly();
        Mockito.doReturn(Network.GuestType.Shared).when(networkMock).getGuestType();
        Mockito.doReturn(ControlledEntity.ACLType.Domain).when(networkMock).getAclType();
        Mockito.doReturn(new NicVO()).when(nicDao).findByNtwkIdAndInstanceId(Mockito.anyLong(), Mockito.anyLong());

        userVmManagerImpl.addAdditionalNetworksToVm(userVmVoMock, accountMock, networkIdList, applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics);

        Mockito.verify(nicDao).findByNtwkIdAndInstanceId(Mockito.anyLong(), Mockito.anyLong());
        Mockito.verify(requestedIPv4ForNics).put(Mockito.anyLong(), Mockito.any());
    }

    @Test
    public void createApplicableNetworkToCreateVmTestPhysicalNetworkIsNullThrowsInvalidParameterValueException() {
        Mockito.doReturn(networkOfferingVoMock).when(userVmManagerImpl).getOfferingWithRequiredAvailabilityForNetworkCreation();

        String expectedMessage = String.format("Unable to find physical network with ID [%s] and tag [%s].", 0L, null);
        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.createApplicableNetworkToCreateVm(accountMock, _dcMock);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void createApplicableNetworkToCreateVmTestFirstNetworkOfferingIsPersistentCallsImplementNetwork() throws InsufficientCapacityException, ResourceAllocationException {
        PhysicalNetworkVO physicalNetworkVo = new PhysicalNetworkVO();

        Mockito.doReturn(physicalNetworkVo).when(physicalNetworkDaoMock).findById(Mockito.anyLong());
        Mockito.doReturn(true).when(networkOfferingVoMock).isPersistent();
        Mockito.doReturn(networkOfferingVoMock).when(userVmManagerImpl).getOfferingWithRequiredAvailabilityForNetworkCreation();
        Mockito.doReturn(networkMock).when(userVmManagerImpl).implementNetwork(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doReturn(networkMock).when(_networkMgr).createGuestNetwork(Mockito.anyLong(), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());

        userVmManagerImpl.createApplicableNetworkToCreateVm(accountMock, _dcMock);

        Mockito.verify(userVmManagerImpl).implementNetwork(callerAccount, _dcMock, networkMock);
    }

    @Test
    public void createApplicableNetworkToCreateVmTestFirstNetworkOfferingIsNotPersistentDoesNotCallImplementNetwork() throws InsufficientCapacityException,
            ResourceAllocationException {

        PhysicalNetworkVO physicalNetworkVo = new PhysicalNetworkVO();

        Mockito.doReturn(physicalNetworkVo).when(physicalNetworkDaoMock).findById(Mockito.anyLong());
        Mockito.doReturn(networkMock).when(_networkMgr).createGuestNetwork(Mockito.anyLong(), Mockito.anyString(),
                Mockito.anyString(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyBoolean(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.anyBoolean(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doReturn(networkOfferingVoMock).when(userVmManagerImpl).getOfferingWithRequiredAvailabilityForNetworkCreation();
        Mockito.doReturn(1L).when(networkMock).getId();
        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());

        userVmManagerImpl.createApplicableNetworkToCreateVm(accountMock, _dcMock);

        Mockito.verify(userVmManagerImpl, Mockito.never()).implementNetwork(Mockito.any(), Mockito.any(), Mockito.any());
    }

    @Test
    public void canAccountUseNetworkTestNetworkIsNullReturnFalse() {
        boolean canAccountUseNetwork = userVmManagerImpl.canAccountUseNetwork(accountMock, null);

        Assert.assertFalse(canAccountUseNetwork);
    }

    @Test
    public void canAccountUseNetworkTestNetworkAclTypeIsNotDomainReturnFalse() {
        Mockito.doReturn(ControlledEntity.ACLType.Account).when(networkMock).getAclType();

        boolean canAccountUseNetwork = userVmManagerImpl.canAccountUseNetwork(accountMock, networkMock);

        Assert.assertFalse(canAccountUseNetwork);
    }

    @Test
    public void canAccountUseNetworkTestNetworkGuestTypeIsNotSharedOrL2ReturnFalse() {
        Mockito.doReturn(ControlledEntity.ACLType.Domain).when(networkMock).getAclType();
        Mockito.doReturn(Network.GuestType.Isolated).when(networkMock).getGuestType();

        boolean canAccountUseNetwork = userVmManagerImpl.canAccountUseNetwork(accountMock, networkMock);

        Assert.assertFalse(canAccountUseNetwork);
    }

    @Test
    public void canAccountUseNetworkTestNetworkGuestTypeIsSharedReturnTrue() {
        Mockito.doReturn(ControlledEntity.ACLType.Domain).when(networkMock).getAclType();
        Mockito.doReturn(Network.GuestType.Shared).when(networkMock).getGuestType();

        boolean canAccountUseNetwork = userVmManagerImpl.canAccountUseNetwork(accountMock, networkMock);

        Mockito.verify(networkModel).checkNetworkPermissions(accountMock, networkMock);
        Assert.assertTrue(canAccountUseNetwork);
    }

    @Test
    public void canAccountUseNetworkTestNetworkGuestTypeIsL2ReturnTrue() {
        Mockito.doReturn(ControlledEntity.ACLType.Domain).when(networkMock).getAclType();
        Mockito.doReturn(Network.GuestType.L2).when(networkMock).getGuestType();

        boolean canAccountUseNetwork = userVmManagerImpl.canAccountUseNetwork(accountMock, networkMock);

        Mockito.verify(networkModel).checkNetworkPermissions(accountMock, networkMock);
        Assert.assertTrue(canAccountUseNetwork);
    }

    @Test
    public void canAccountUseNetworkTestPermissionDeniedExceptionThrownReturnFalse() {
        Mockito.doReturn(ControlledEntity.ACLType.Domain).when(networkMock).getAclType();
        Mockito.doReturn(Network.GuestType.L2).when(networkMock).getGuestType();

        doThrow(PermissionDeniedException.class).when(networkModel).checkNetworkPermissions(accountMock, networkMock);

        boolean canAccountUseNetwork = userVmManagerImpl.canAccountUseNetwork(accountMock, networkMock);

        Assert.assertFalse(canAccountUseNetwork);
    }

    @Test
    public void implementNetworkTestImplementedNetworkIsNullReturnCurrentNewNetwork() throws ResourceUnavailableException, InsufficientCapacityException {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        NetworkVO currentNetwork = Mockito.mock(NetworkVO.class);

        try (MockedStatic<CallContext> ignored = mockStatic(CallContext.class)) {
            Mockito.when(CallContext.current()).thenReturn(callContextMock);

            Mockito.doReturn(1L).when(callContextMock).getCallingUserId();

            Mockito.doReturn(callerUser).when(userDao).findById(Mockito.anyLong());
            Mockito.doReturn(null).when(_networkMgr).implementNetwork(Mockito.anyLong(), Mockito.any(), Mockito.any());

            Network newNetwork = userVmManagerImpl.implementNetwork(accountMock, _dcMock, currentNetwork);

            Assert.assertEquals(newNetwork, currentNetwork);
        }
    }

    @Test
    public void implementNetworkTestImplementedNetworkFirstIsNullReturnCurrentNewNetwork() throws ResourceUnavailableException, InsufficientCapacityException {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        NetworkVO currentNetwork = Mockito.mock(NetworkVO.class);

        try (MockedStatic<CallContext> ignored = mockStatic(CallContext.class)) {
            Mockito.when(CallContext.current()).thenReturn(callContextMock);

            Mockito.doReturn(1L).when(callContextMock).getCallingUserId();

            Pair<? extends NetworkGuru, ? extends Network> implementedNetwork = Mockito.mock(Pair.class);

            Mockito.doReturn(callerUser).when(userDao).findById(Mockito.anyLong());
            Mockito.doReturn(null).when(implementedNetwork).first();
            Mockito.doReturn(implementedNetwork).when(_networkMgr).implementNetwork(Mockito.anyLong(), Mockito.any(), Mockito.any());

            Network newNetwork = userVmManagerImpl.implementNetwork(accountMock, _dcMock, currentNetwork);

            Assert.assertEquals(newNetwork, currentNetwork);
        }
    }

    @Test
    public void implementNetworkTestImplementedNetworkSecondIsNullReturnCurrentNewNetwork() throws ResourceUnavailableException, InsufficientCapacityException {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        NetworkVO currentNetwork = Mockito.mock(NetworkVO.class);

        try (MockedStatic<CallContext> ignored = mockStatic(CallContext.class)) {
            Mockito.when(CallContext.current()).thenReturn(callContextMock);

            Mockito.doReturn(1L).when(callContextMock).getCallingUserId();

            Pair<? extends NetworkGuru, ? extends Network> implementedNetwork = Mockito.mock(Pair.class);

            Mockito.doReturn(callerUser).when(userDao).findById(Mockito.anyLong());
            Mockito.doReturn(networkMock).when(implementedNetwork).first();
            Mockito.doReturn(null).when(implementedNetwork).second();
            Mockito.doReturn(implementedNetwork).when(_networkMgr).implementNetwork(Mockito.anyLong(), Mockito.any(), Mockito.any());

            Network newNetwork = userVmManagerImpl.implementNetwork(accountMock, _dcMock, currentNetwork);

            Assert.assertEquals(newNetwork, currentNetwork);
        }
    }

    @Test
    public void implementNetworkTestImplementedNetworkSecondIsNotNullReturnImplementedNetworkSecond() throws ResourceUnavailableException, InsufficientCapacityException {
        CallContext callContextMock = Mockito.mock(CallContext.class);
        NetworkVO currentNetwork = Mockito.mock(NetworkVO.class);

        try (MockedStatic<CallContext> ignored = mockStatic(CallContext.class)) {
            Mockito.when(CallContext.current()).thenReturn(callContextMock);

            Mockito.doReturn(1L).when(callContextMock).getCallingUserId();

            Pair<? extends NetworkGuru, ? extends Network> implementedNetwork = Mockito.mock(Pair.class);

            Mockito.doReturn(callerUser).when(userDao).findById(Mockito.anyLong());
            Mockito.doReturn(networkMock).when(implementedNetwork).first();
            Mockito.doReturn(networkMock).when(implementedNetwork).second();
            Mockito.doReturn(implementedNetwork).when(_networkMgr).implementNetwork(Mockito.anyLong(), Mockito.any(), Mockito.any());

            Network newNetwork = userVmManagerImpl.implementNetwork(accountMock, _dcMock, currentNetwork);

            Assert.assertEquals(newNetwork, networkMock);
        }
    }

    @Test
    public void implementNetworkTestImplementedNetworkCatchException() throws ResourceUnavailableException, InsufficientCapacityException {
        String expectedMessage = String.format("Failed to implement network [%s] elements and resources as a part of network provision.", networkMock);

        CallContext callContextMock = Mockito.mock(CallContext.class);

        try (MockedStatic<CallContext> ignored = mockStatic(CallContext.class)) {
            Mockito.when(CallContext.current()).thenReturn(callContextMock);

            Mockito.doReturn(1L).when(callContextMock).getCallingUserId();

            Pair<? extends NetworkGuru, ? extends Network> implementedNetwork = Mockito.mock(Pair.class);

            Mockito.doReturn(callerUser).when(userDao).findById(Mockito.anyLong());
            doThrow(InvalidParameterValueException.class).when(_networkMgr).implementNetwork(Mockito.anyLong(), Mockito.any(), Mockito.any());

            CloudRuntimeException assertThrows = Assert.assertThrows(expectedCloudRuntimeException, () -> {
                userVmManagerImpl.implementNetwork(accountMock, _dcMock, networkMock);
            });

            Assert.assertEquals(expectedMessage, assertThrows.getMessage());
        }
    }

    @Test
    public void updateBasicTypeNetworkForVmTestNetworkIdListIsNotEmptyThrowsInvalidParameterValueException() {
        String expectedMessage = "Cannot move VM with Network IDs; this is a basic zone VM.";
        LinkedList<Long> networkIdList = new LinkedList<>();
        LinkedList<Long> securityGroupIdList = new LinkedList<>();

        networkIdList.add(1L);

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.updateBasicTypeNetworkForVm(userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock, _dcMock, networkIdList,
                    securityGroupIdList);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void updateBasicTypeNetworkForVmTestNetworkIdListIsNullCallsCleanupOfOldOwnerNicsForNetworkAddDefaultNetworkToNetworkListAllocateNetworksForVmAndAddSecurityGroupsToVm()
            throws InsufficientCapacityException {

        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);

        Mockito.doReturn(networkMock).when(networkModel).getExclusiveGuestNetwork(Mockito.anyLong());

        userVmManagerImpl.updateBasicTypeNetworkForVm(userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock, _dcMock, null,
                securityGroupIdList);

        Mockito.verify(userVmManagerImpl).cleanupOfOldOwnerNicsForNetwork(virtualMachineProfileMock);
        Mockito.verify(userVmManagerImpl).addDefaultNetworkToNetworkList(anyList(), Mockito.any());
        Mockito.verify(userVmManagerImpl).allocateNetworksForVm(Mockito.any(), Mockito.any());
        Mockito.verify(userVmManagerImpl).addSecurityGroupsToVm(accountMock, userVmVoMock,virtualMachineTemplateMock, securityGroupIdList, networkMock);
    }

    @Test
    public void updateBasicTypeNetworkForVmTestNetworkIdListIsEmptyCallsCleanupOfOldOwnerNicsForNetworkAddDefaultNetworkToNetworkListAllocateNetworksForVmAndAddSecurityGroupsToVm()
            throws InsufficientCapacityException {

        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);
        LinkedList<Long> networkIdList = new LinkedList<>();

        Mockito.doReturn(networkMock).when(networkModel).getExclusiveGuestNetwork(Mockito.anyLong());

        userVmManagerImpl.updateBasicTypeNetworkForVm(userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock, _dcMock, networkIdList,
                securityGroupIdList);

        Mockito.verify(userVmManagerImpl).cleanupOfOldOwnerNicsForNetwork(virtualMachineProfileMock);
        Mockito.verify(userVmManagerImpl).addDefaultNetworkToNetworkList(anyList(), Mockito.any());
        Mockito.verify(userVmManagerImpl).allocateNetworksForVm(Mockito.any(), Mockito.any());
        Mockito.verify(userVmManagerImpl).addSecurityGroupsToVm(accountMock, userVmVoMock,virtualMachineTemplateMock, securityGroupIdList, networkMock);
    }

    @Test
    public void updateAdvancedTypeNetworkForVmTestSecurityGroupIsEnabledApplicableNetworksIsEmptyThrowsInvalidParameterValueException() {
        String expectedMessage = "No network is specified, please specify one when you move the VM. For now, please add a network to VM on NICs tab.";
        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);
        LinkedList<Long> networkIdList = new LinkedList<>();

        Mockito.doReturn(true).when(networkModel).checkSecurityGroupSupportForNetwork(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.updateAdvancedTypeNetworkForVm(callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock,
                    _dcMock, networkIdList, securityGroupIdList);
        });

        Mockito.verify(securityGroupManagerMock).removeInstanceFromGroups(Mockito.any());
        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void updateAdvancedTypeNetworkForVmTestSecurityGroupIsEnabledApplicableNetworksIsNotEmptyCallsAllocateNetworksForVm() throws InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);
        LinkedList<Long> networkIdList = new LinkedList<>();

        Mockito.doReturn(new NicVO()).when(nicDao).findDefaultNicForVM(Mockito.anyLong());
        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(true).when(userVmManagerImpl).canAccountUseNetwork(accountMock, networkMock);

        Mockito.doReturn(true).when(networkModel).checkSecurityGroupSupportForNetwork(accountMock, _dcMock, networkIdList, securityGroupIdList);

        userVmManagerImpl.updateAdvancedTypeNetworkForVm(callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock, _dcMock,
                networkIdList, securityGroupIdList);

        Mockito.verify(securityGroupManagerMock).removeInstanceFromGroups(Mockito.any());
        Mockito.verify(userVmManagerImpl).allocateNetworksForVm(Mockito.any(), Mockito.any());
        Mockito.verify(userVmManagerImpl).addSecurityGroupsToVm(accountMock, userVmVoMock, virtualMachineTemplateMock, securityGroupIdList, networkMock);
    }

    @Test
    public void updateAdvancedTypeNetworkForVmTestSecurityGroupIsNotEnabledSecurityGroupIdListIsNotEmptyThrowsInvalidParameterValueException() {
        String expectedMessage = "Cannot move VM with security groups; security group feature is not enabled in this zone.";
        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);
        LinkedList<Long> networkIdList = new LinkedList<>();

        securityGroupIdList.add(1L);

        Mockito.doReturn(false).when(networkModel).checkSecurityGroupSupportForNetwork(accountMock, _dcMock, networkIdList, securityGroupIdList);

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.updateAdvancedTypeNetworkForVm(callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock,
                    _dcMock, networkIdList, securityGroupIdList);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void updateAdvancedTypeNetworkForVmTestSecurityGroupIsNotEnabledApplicableNetworksIsEmptyCallsSelectApplicableNetworkToCreateVm() throws InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);
        LinkedList<Long> networkIdList = new LinkedList<>();

        Mockito.doReturn(networkMock).when(userVmManagerImpl).addNicsToApplicableNetworksAndReturnDefaultNetwork(Mockito.any(), Mockito.anyMap(), Mockito.anyMap(), Mockito.any());
        Mockito.doNothing().when(userVmManagerImpl).selectApplicableNetworkToCreateVm(Mockito.any(), Mockito.any(), Mockito.any());

        Mockito.doReturn(false).when(networkModel).checkSecurityGroupSupportForNetwork(accountMock, _dcMock, networkIdList, securityGroupIdList);
        Mockito.doReturn(true).when(securityGroupIdList).isEmpty();

        userVmManagerImpl.updateAdvancedTypeNetworkForVm(callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock, _dcMock,
                networkIdList, securityGroupIdList);

        Mockito.verify(userVmManagerImpl).addNetworksToNetworkIdList(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyMap(), Mockito.anyMap());
        Mockito.verify(userVmManagerImpl).cleanupOfOldOwnerNicsForNetwork(Mockito.any());
        Mockito.verify(userVmManagerImpl).selectApplicableNetworkToCreateVm(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(userVmManagerImpl).addNicsToApplicableNetworksAndReturnDefaultNetwork(Mockito.any(), Mockito.anyMap(), Mockito.anyMap(), Mockito.any());
        Mockito.verify(userVmManagerImpl).allocateNetworksForVm(Mockito.any(), Mockito.any());
    }

    @Test
    public void updateAdvancedTypeNetworkForVmTestSecurityGroupIsNotEnabledApplicableNetworksIsNotEmptyDoesNotCallSelectApplicableNetworkToCreateVm()
            throws InsufficientCapacityException, ResourceAllocationException {

        LinkedList<Long> securityGroupIdList = Mockito.mock(LinkedList.class);
        LinkedList<Long> networkIdList = new LinkedList<>();

        Mockito.doReturn(false).when(networkModel).checkSecurityGroupSupportForNetwork(accountMock, _dcMock, networkIdList, securityGroupIdList);
        Mockito.doReturn(true).when(securityGroupIdList).isEmpty();

        Mockito.doReturn(new NicVO()).when(nicDao).findDefaultNicForVM(Mockito.anyLong());
        Mockito.doReturn(networkMock).when(_networkDao).findById(Mockito.anyLong());
        Mockito.doReturn(true).when(userVmManagerImpl).canAccountUseNetwork(accountMock, networkMock);

        userVmManagerImpl.updateAdvancedTypeNetworkForVm(callerAccount, userVmVoMock, accountMock, virtualMachineTemplateMock, virtualMachineProfileMock, _dcMock,
                networkIdList, securityGroupIdList);

        Mockito.verify(userVmManagerImpl).addNetworksToNetworkIdList(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyMap(), Mockito.anyMap());
        Mockito.verify(userVmManagerImpl).cleanupOfOldOwnerNicsForNetwork(Mockito.any());
        Mockito.verify(userVmManagerImpl, Mockito.never()).selectApplicableNetworkToCreateVm(Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.verify(userVmManagerImpl).addNicsToApplicableNetworksAndReturnDefaultNetwork(Mockito.any(), Mockito.anyMap(), Mockito.anyMap(), Mockito.any());
        Mockito.verify(userVmManagerImpl).allocateNetworksForVm(Mockito.any(), Mockito.any());
    }

    @Test
    public void addNicsToApplicableNetworksAndReturnDefaultNetworkTestApplicableNetworkIsEmptyReturnNull() {
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();
        LinkedHashSet<NetworkVO> applicableNetworks = new LinkedHashSet<>();
        LinkedHashMap<Network, List<? extends NicProfile>> networks = new LinkedHashMap<>();

        NetworkVO defaultNetwork = userVmManagerImpl.addNicsToApplicableNetworksAndReturnDefaultNetwork(applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics, networks);

        Assert.assertNull(defaultNetwork);
    }

    @Test
    public void addNicsToApplicableNetworksAndReturnDefaultNetworkTestApplicableNetworkIsNotEmptyReturnFirstElement() {
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();
        LinkedHashSet<NetworkVO> applicableNetworks = new LinkedHashSet<>();
        LinkedHashMap<Network, List<? extends NicProfile>> networks = Mockito.spy(LinkedHashMap.class);

        applicableNetworks.add(networkMock);

        NetworkVO defaultNetwork = userVmManagerImpl.addNicsToApplicableNetworksAndReturnDefaultNetwork(applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics, networks);

        Mockito.verify(networks).put(Mockito.any(), Mockito.any());
        Assert.assertEquals(defaultNetwork, networkMock);
    }

    @Test
    public void addNicsToApplicableNetworksAndReturnDefaultNetworkTestApplicableNetworkIsNotEmptyPutTwoNetworksInNetworksMapAndReturnFirst() {
        HashMap<Long, String> requestedIPv4ForNics = new HashMap<>();
        HashMap<Long, String> requestedIPv6ForNics = new HashMap<>();
        LinkedHashSet<NetworkVO> applicableNetworks = new LinkedHashSet<>();
        LinkedHashMap<Network, List<? extends NicProfile>> networks = Mockito.spy(LinkedHashMap.class);

        NetworkVO networkVoMock2 = Mockito.mock(NetworkVO.class);
        applicableNetworks.add(networkMock);
        applicableNetworks.add(networkVoMock2);

        NetworkVO defaultNetwork = userVmManagerImpl.addNicsToApplicableNetworksAndReturnDefaultNetwork(applicableNetworks, requestedIPv4ForNics, requestedIPv6ForNics, networks);

        Mockito.verify(networks, times(2)).put(Mockito.any(), Mockito.any());
        Assert.assertEquals(defaultNetwork, networkMock);
    }

    @Test
    public void validateIfVolumesHaveNoSnapshotsTestVolumeHasSnapshotsThrowsInvalidParameterException() {
        String expectedMessage = String.format("Snapshots exist for volume [%s]. Detach volume or remove snapshots for the volume before assigning VM to another user.",
                volumeVOMock.getName());

        LinkedList<VolumeVO> volumes = new LinkedList<>();
        volumes.add(volumeVOMock);
        LinkedList<SnapshotVO> snapshots = new LinkedList<>();
        snapshots.add(snapshotVoMock);

        Mockito.doReturn(snapshots).when(snapshotDaoMock).listByStatusNotIn(Mockito.anyLong(), Mockito.any(), Mockito.any());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.validateIfVolumesHaveNoSnapshots(volumes);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void validateIfVolumesHaveNoSnapshotsTestVolumeHasNoSnapshotsDoesNotThrowInvalidParameterException() {
        LinkedList<VolumeVO> volumes = new LinkedList<>();
        volumes.add(volumeVOMock);
        LinkedList<SnapshotVO> snapshots = new LinkedList<>();

        Mockito.doReturn(snapshots).when(snapshotDaoMock).listByStatusNotIn(Mockito.anyLong(), Mockito.any(), Mockito.any());

        userVmManagerImpl.validateIfVolumesHaveNoSnapshots(volumes);
    }

    @Test
    public void moveVmToUserTestCallerIsNotRootAdminAndDomainAdminThrowsInvalidParameterValueException() {
        String expectedMessage = String.format("Only root or domain admins are allowed to assign VMs. Caller [%s] is of type [%s].", callerAccount, callerAccount.getType());

        Mockito.doReturn(false).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(false).when(accountManager).isDomainAdmin(Mockito.anyLong());

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.moveVmToUser(assignVmCmdMock);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void moveVmToUserTestValidateVmExistsAndIsNotRunningThrowsInvalidParameterValueException() {
        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());

        doThrow(InvalidParameterValueException.class).when(userVmManagerImpl).validateIfVmSupportsMigration(Mockito.any(), Mockito.anyLong());

        Assert.assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void moveVmToUserTestValidateAccountsAndCallerAccessToThemThrowsInvalidParameterValueException() {
        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());

        Assert.assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void moveVmToUserTestProjectIdProvidedAndDomainIdIsNullThrowsInvalidParameterValueException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        String expectedMessage = "Please provide a valid domain ID; cannot assign VM to a project if domain ID is NULL.";

        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(1L).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(null).when(assignVmCmdMock).getDomainId();

        configureDoNothingForMethodsThatWeDoNotWantToTest();

        InvalidParameterValueException assertThrows = Assert.assertThrows(expectedInvalidParameterValueException, () -> {
            userVmManagerImpl.moveVmToUser(assignVmCmdMock);
        });

        Assert.assertEquals(expectedMessage, assertThrows.getMessage());
    }

    @Test
    public void moveVmToUserTestValidateIfVmHasNoRulesThrowsInvalidParameterValueException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();

        configureDoNothingForMethodsThatWeDoNotWantToTest();

        doThrow(InvalidParameterValueException.class).when(userVmManagerImpl).validateIfVmHasNoRules(Mockito.any(), Mockito.anyLong());

        Assert.assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void moveVmToUserTestSnapshotsForVolumeExistThrowsInvalidParameterValueException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();
        volumes.add(volumeVOMock);

        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(volumes).when(volumeDaoMock).findByInstance(Mockito.anyLong());

        configureDoNothingForMethodsThatWeDoNotWantToTest();

        doThrow(InvalidParameterValueException.class).when(userVmManagerImpl).validateIfVolumesHaveNoSnapshots(Mockito.any());

        Assert.assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void moveVmToUserTestVerifyResourceLimitsForAccountAndStorageThrowsResourceAllocationException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();

        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(volumes).when(volumeDaoMock).findByInstance(Mockito.anyLong());

        configureDoNothingForMethodsThatWeDoNotWantToTest();

        doThrow(ResourceAllocationException.class).when(userVmManagerImpl).verifyResourceLimitsForAccountAndStorage(Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());

        Assert.assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void moveVmToUserTestVerifyValidateIfNewOwnerHasAccessToTemplateThrowsInvalidParameterValueException() throws ResourceUnavailableException,
            InsufficientCapacityException, ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();

        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(volumes).when(volumeDaoMock).findByInstance(Mockito.anyLong());

        configureDoNothingForMethodsThatWeDoNotWantToTest();

        doThrow(InvalidParameterValueException.class).when(userVmManagerImpl).validateIfNewOwnerHasAccessToTemplate(Mockito.any(), Mockito.any(), Mockito.any());

        Assert.assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void moveVmToUserTestAccountManagerCheckAccessThrowsPermissionDeniedException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();

        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(volumes).when(volumeDaoMock).findByInstance(Mockito.anyLong());
        Mockito.doReturn(accountMock).when(accountManager).finalizeOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doReturn(domainVoMock).when(domainDaoMock).findById(Mockito.anyLong());

        configureDoNothingForMethodsThatWeDoNotWantToTest();

        doThrow(PermissionDeniedException.class).when(accountManager).checkAccess(Mockito.any(Account.class), Mockito.any(Domain.class));

        Assert.assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.moveVmToUser(assignVmCmdMock));
    }

    @Test
    public void executeStepsToChangeOwnershipOfVmTestUpdateVmNetworkThrowsInsufficientCapacityException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();

        try (MockedStatic<UsageEventUtils> ignored = mockStatic(UsageEventUtils.class)) {
            Mockito.doReturn(Hypervisor.HypervisorType.KVM).when(userVmVoMock).getHypervisorType();

            configureDoNothingForMethodsThatWeDoNotWantToTest();

            doThrow(InsufficientAddressCapacityException.class).when(userVmManagerImpl).updateVmNetwork(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                    Mockito.any());

            Assert.assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.executeStepsToChangeOwnershipOfVm(assignVmCmdMock, callerAccount, accountMock, accountMock,
                    userVmVoMock, serviceOfferingVoMock, volumes, virtualMachineTemplateMock, 1L));

            Mockito.verify(userVmManagerImpl).resourceCountDecrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
            Mockito.verify(userVmManagerImpl).updateVmOwner(Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
            Mockito.verify(userVmManagerImpl).updateVolumesOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong());
        }
    }

    @Test
    public void executeStepsToChangeOwnershipOfVmTestUpdateVmNetworkThrowsResourceAllocationException() throws ResourceUnavailableException, InsufficientCapacityException,
            ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();

        try (MockedStatic<UsageEventUtils> ignored = mockStatic(UsageEventUtils.class)) {
            Mockito.doReturn(Hypervisor.HypervisorType.KVM).when(userVmVoMock).getHypervisorType();

            configureDoNothingForMethodsThatWeDoNotWantToTest();

            doThrow(ResourceAllocationException.class).when(userVmManagerImpl).updateVmNetwork(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                    Mockito.any());

            Assert.assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.executeStepsToChangeOwnershipOfVm(assignVmCmdMock, callerAccount, accountMock, accountMock,
                    userVmVoMock, serviceOfferingVoMock, volumes, virtualMachineTemplateMock, 1L));

            Mockito.verify(userVmManagerImpl).resourceCountDecrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
            Mockito.verify(userVmManagerImpl).updateVmOwner(Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
            Mockito.verify(userVmManagerImpl).updateVolumesOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong());
        }
    }

    @Test
    public void executeStepsToChangeOwnershipOfVmTestResourceCountRunningVmsOnlyEnabledIsFalseCallsResourceCountIncrement() throws ResourceUnavailableException,
            InsufficientCapacityException, ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();


        try (MockedStatic<UsageEventUtils> ignored = mockStatic(UsageEventUtils.class)) {
            Mockito.doReturn(Hypervisor.HypervisorType.KVM).when(userVmVoMock).getHypervisorType();
            Mockito.doReturn(false).when(userVmManagerImpl).isResourceCountRunningVmsOnlyEnabled();

            configureDoNothingForMethodsThatWeDoNotWantToTest();

            userVmManagerImpl.executeStepsToChangeOwnershipOfVm(assignVmCmdMock, callerAccount, accountMock, accountMock, userVmVoMock, serviceOfferingVoMock, volumes,
                    virtualMachineTemplateMock, 1L);

            Mockito.verify(userVmManagerImpl).resourceCountDecrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
            Mockito.verify(userVmManagerImpl).updateVmOwner(Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
            Mockito.verify(userVmManagerImpl).updateVolumesOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong());
            Mockito.verify(userVmManagerImpl).updateVmNetwork(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
            Mockito.verify(userVmManagerImpl).resourceCountIncrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        }
    }

    @Test
    public void executeStepsToChangeOwnershipOfVmTestResourceCountRunningVmsOnlyEnabledIsTrueDoesNotCallResourceCountIncrement() throws ResourceUnavailableException,
            InsufficientCapacityException, ResourceAllocationException {

        LinkedList<VolumeVO> volumes = new LinkedList<>();

        try (MockedStatic<UsageEventUtils> ignored = mockStatic(UsageEventUtils.class)) {
            Mockito.doReturn(Hypervisor.HypervisorType.KVM).when(userVmVoMock).getHypervisorType();
            Mockito.doReturn(true).when(userVmManagerImpl).isResourceCountRunningVmsOnlyEnabled();

            configureDoNothingForMethodsThatWeDoNotWantToTest();

            userVmManagerImpl.executeStepsToChangeOwnershipOfVm(assignVmCmdMock, callerAccount, accountMock, accountMock, userVmVoMock, serviceOfferingVoMock, volumes,
                    virtualMachineTemplateMock, 1L);

            Mockito.verify(userVmManagerImpl).resourceCountDecrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
            Mockito.verify(userVmManagerImpl).updateVmOwner(Mockito.any(), Mockito.any(), Mockito.anyLong(), Mockito.anyLong());
            Mockito.verify(userVmManagerImpl).updateVolumesOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.anyLong());
            Mockito.verify(userVmManagerImpl).updateVmNetwork(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
            Mockito.verify(userVmManagerImpl, Mockito.never()).resourceCountIncrement(Mockito.anyLong(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        }
    }

    @Test
    public void validateStorageAccessGroupsOnHostsMatchingSAGsNoException() {
        Host srcHost = Mockito.mock(Host.class);
        Host destHost = Mockito.mock(Host.class);

        Mockito.when(srcHost.getId()).thenReturn(1L);
        Mockito.when(destHost.getId()).thenReturn(2L);
        when(storageManager.getStorageAccessGroups(null, null, null, srcHost.getId())).thenReturn(new String[]{"sag1", "sag2"});
        when(storageManager.getStorageAccessGroups(null, null, null, destHost.getId())).thenReturn(new String[]{"sag1", "sag2", "sag3"});

        userVmManagerImpl.validateStorageAccessGroupsOnHosts(srcHost, destHost);

        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, srcHost.getId());
        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, destHost.getId());
    }

    @Test(expected = CloudRuntimeException.class)
    public void validateSAGsOnHostsNonMatchingSAGsThrowsException() {
        Host srcHost = Mockito.mock(Host.class);
        Host destHost = Mockito.mock(Host.class);

        Mockito.when(srcHost.getId()).thenReturn(1L);
        Mockito.when(destHost.getId()).thenReturn(2L);
        when(storageManager.getStorageAccessGroups(null, null, null, srcHost.getId())).thenReturn(new String[]{"sag1", "sag2"});
        when(storageManager.getStorageAccessGroups(null, null, null, destHost.getId())).thenReturn(new String[]{"sag1", "sag3"});

        userVmManagerImpl.validateStorageAccessGroupsOnHosts(srcHost, destHost);
    }

    @Test
    public void validateEmptyStorageAccessGroupOnHosts() {
        Host srcHost = Mockito.mock(Host.class);
        Host destHost = Mockito.mock(Host.class);

        Mockito.when(srcHost.getId()).thenReturn(1L);
        Mockito.when(destHost.getId()).thenReturn(2L);
        when(storageManager.getStorageAccessGroups(null, null, null, srcHost.getId())).thenReturn(new String[]{});
        when(storageManager.getStorageAccessGroups(null, null, null, destHost.getId())).thenReturn(new String[]{});

        userVmManagerImpl.validateStorageAccessGroupsOnHosts(srcHost, destHost);

        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, srcHost.getId());
        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, destHost.getId());
    }

    @Test
    public void validateSAGsOnHostsNullStorageAccessGroups() {
        Host srcHost = Mockito.mock(Host.class);
        Host destHost = Mockito.mock(Host.class);

        Mockito.when(srcHost.getId()).thenReturn(1L);
        Mockito.when(destHost.getId()).thenReturn(2L);
        when(storageManager.getStorageAccessGroups(null, null, null, srcHost.getId())).thenReturn(null);
        when(storageManager.getStorageAccessGroups(null, null, null, destHost.getId())).thenReturn(null);

        userVmManagerImpl.validateStorageAccessGroupsOnHosts(srcHost, destHost);

        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, srcHost.getId());
        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, destHost.getId());
    }

    @Test(expected = CloudRuntimeException.class)
    public void validateSAGsOnDestHostNullStorageAccessGroups() {
        Host srcHost = Mockito.mock(Host.class);
        Host destHost = Mockito.mock(Host.class);

        Mockito.when(srcHost.getId()).thenReturn(1L);
        Mockito.when(destHost.getId()).thenReturn(2L);
        when(storageManager.getStorageAccessGroups(null, null, null, srcHost.getId())).thenReturn(new String[]{"sag1", "sag2"});
        when(storageManager.getStorageAccessGroups(null, null, null, destHost.getId())).thenReturn(null);

        userVmManagerImpl.validateStorageAccessGroupsOnHosts(srcHost, destHost);
    }

    @Test
    public void validateNullStorageAccessGroupsOnSrcHost() {

        Host srcHost = Mockito.mock(Host.class);
        Host destHost = Mockito.mock(Host.class);

        Mockito.when(srcHost.getId()).thenReturn(1L);
        Mockito.when(destHost.getId()).thenReturn(2L);
        when(storageManager.getStorageAccessGroups(null, null, null, srcHost.getId())).thenReturn(null);
        when(storageManager.getStorageAccessGroups(null, null, null, destHost.getId())).thenReturn(new String[]{"sag1", "sag2"});

        userVmManagerImpl.validateStorageAccessGroupsOnHosts(srcHost, destHost);

        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, srcHost.getId());
        Mockito.verify(storageManager, times(1)).getStorageAccessGroups(null, null, null, destHost.getId());
    }
    @Test
    public void testAllocateVMFromBackupUsingCmdValues() throws InsufficientCapacityException, ResourceAllocationException, ResourceUnavailableException {
        Long backupId = 4L;

        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);

        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "backupId", backupId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);

        ServiceOfferingVO serviceOffering = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(serviceOffering);

        Map<String, String> diskDetails = new HashMap<>();
        diskDetails.put(ApiConstants.DISK_OFFERING_ID, "disk-offering-uuid");
        diskDetails.put(ApiConstants.DEVICE_ID, "1");
        diskDetails.put(ApiConstants.SIZE, "5");
        diskDetails.put(ApiConstants.MIN_IOPS, "1000");
        diskDetails.put(ApiConstants.MAX_IOPS, "5000");
        Map<Integer, Map<String, String>> disksDetails = new HashMap<>();
        disksDetails.put(0, diskDetails);
        ReflectionTestUtils.setField(cmd, "dataDisksDetails", disksDetails);
        DiskOffering diskOffering = mock(DiskOffering.class);
        when(diskOffering.isCustomized()).thenReturn(true);
        when(diskOffering.isCustomizedIops()).thenReturn(true);
        when(entityManager.findByUuid(DiskOffering.class, "disk-offering-uuid")).thenReturn(diskOffering);

        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backupDao.findById(backupId)).thenReturn(backup);

        UserVmVO userVmVO = new UserVmVO();
        userVmVO.setTemplateId(templateId);
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(userVmVO);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateDao.findById(templateId)).thenReturn(template);
        VmDiskInfo rootVmDiskInfo = new VmDiskInfo(diskOffering, 10L, 1000L, 2000L);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(rootVmDiskInfo);
        Mockito.when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);

        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());

        UserVm result = userVmManagerImpl.allocateVMFromBackup(cmd);

        assertNotNull(result);
        Mockito.verify(backupDao).findById(backupId);
        Mockito.verify(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());
    }

    @Test
    public void testAllocateVMFromBackupUsingBackupValues() throws InsufficientCapacityException, ResourceAllocationException, ResourceUnavailableException {
        Long backupId = 5L;

        CreateVMFromBackupCmd cmd = mock(CreateVMFromBackupCmd.class);
        when(cmd.getZoneId()).thenReturn(zoneId);
        when(cmd.getBackupId()).thenReturn(backupId);
        when(cmd.getEntityOwnerId()).thenReturn(accountId);
        when(cmd.getServiceOfferingId()).thenReturn(null);
        when(cmd.getHostId()).thenReturn(null);
        when(cmd.getDiskOfferingId()).thenReturn(null);
        when(cmd.getTemplateId()).thenReturn(null);
        when(cmd.getNetworkIds()).thenReturn(null);
        when(cmd.getIpToNetworkMap()).thenReturn(null);
        when(cmd.getDataDiskInfoList()).thenReturn(null);
        when(cmd.getOverrideDiskOfferingId()).thenReturn(null);

        Account owner = mock(Account.class);
        when(accountService.getActiveAccountById(accountId)).thenReturn(owner);

        DataCenterVO zone = mock(DataCenterVO.class);
        when(_dcDao.findById(zoneId)).thenReturn(zone);

        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backupDao.findById(backupId)).thenReturn(backup);

        UserVmVO userVmVO = new UserVmVO();
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(userVmVO);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(backup.getDetail(ApiConstants.TEMPLATE_ID)).thenReturn("template-uuid");
        when(templateDao.findByUuid("template-uuid")).thenReturn(template);

        DiskOfferingVO diskOffering = mock(DiskOfferingVO.class);
        when(backup.getDetail(ApiConstants.SERVICE_OFFERING_ID)).thenReturn("service-offering-uuid");
        when(_serviceOfferingDao.findByUuid("service-offering-uuid")).thenReturn(serviceOffering);
        VmDiskInfo rootVmDiskInfo = new VmDiskInfo(diskOffering, 10L, 1000L, 2000L);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(rootVmDiskInfo);

        NetworkVO network1 = mock(NetworkVO.class);
        NetworkVO network2 = mock(NetworkVO.class);
        when(backupManager.getDataDiskInfoListFromBackup(backup)).thenReturn(List.of(new VmDiskInfo(diskOffering, 10L, 1000L, 2000L)));
        Mockito.when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);

        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), eq(false), any(), any(), any(),
                any(), any(), any(), any(), eq(false), any(), any(), any(), any(), any());

        UserVm result = userVmManagerImpl.allocateVMFromBackup(cmd);

        assertNotNull(result);
        Mockito.verify(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), eq(false), any(), any(), any(),
                any(), any(), any(), any(), eq(false), any(), any(), any(), any(), any());
    }

    @Test
    public void testResetVMSSHKey() throws ResourceUnavailableException, InsufficientCapacityException {
        Long domainId = 4L;
        Long projectId = 5L;
        Long networkId = 6L;

        List<String> names = List.of("keypair1", "keypair2");
        ResetVMSSHKeyCmd cmd = mock(ResetVMSSHKeyCmd.class);
        when(cmd.getId()).thenReturn(vmId);
        when(cmd.getAccountName()).thenReturn("testAccount");
        when(cmd.getDomainId()).thenReturn(domainId);
        when(cmd.getProjectId()).thenReturn(projectId);
        when(cmd.getNames()).thenReturn(names);

        Account owner = mock(Account.class);
        when(owner.getAccountId()).thenReturn(accountId);
        when(owner.getDomainId()).thenReturn(domainId);
        when(accountManager.finalizeOwner(callerAccount, "testAccount", domainId, projectId)).thenReturn(owner);

        UserVmVO userVm = new UserVmVO(vmId, null, null, templateId, Hypervisor.HypervisorType.KVM, 0,
                true, false, domainId, accountId, 0L, 0L, null, null, null, null);
        ReflectionTestUtils.setField(userVm, "state", VirtualMachine.State.Stopped);
        userVm.setUserVmType("User");
        when(userVmDao.findById(vmId)).thenReturn(userVm);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(templateId)).thenReturn(template);

        Nic nic = mock(Nic.class);
        when(nic.getNetworkId()).thenReturn(networkId);
        when(networkModel.getDefaultNic(vmId)).thenReturn(nic);
        NetworkVO network = mock(NetworkVO.class);
        when(_networkDao.findById(networkId)).thenReturn(network);
        UserDataServiceProvider element = mock(UserDataServiceProvider.class);
        when(element.saveSSHKey(any(), any(), any(), any())).thenReturn(true);
        when(_networkMgr.getSSHKeyResetProvider(network)).thenReturn(element);

        SSHKeyPairVO keyPair1 = mock(SSHKeyPairVO.class);
        SSHKeyPairVO keyPair2 = mock(SSHKeyPairVO.class);
        when(keyPair1.getPublicKey()).thenReturn("ssh-rsa AAAAB3NzaC1yc2EAAAABIwAAAQEAr...");
        when(keyPair2.getPublicKey()).thenReturn("ssh-rsa AAAAB3NzaC1yc2EAAAABIwAAAQEAr...");
        when(sshKeyPairDao.findByNames(accountId, domainId, names)).thenReturn(Arrays.asList(keyPair1, keyPair2));

        UserVm result = userVmManagerImpl.resetVMSSHKey(cmd);

        assertNotNull(result);
        Map<String, String> details = result.getDetails();
        Assert.assertEquals("ssh-rsa AAAAB3NzaC1yc2EAAAABIwAAAQEAr...\n" +
                "ssh-rsa AAAAB3NzaC1yc2EAAAABIwAAAQEAr...", details.get(VmDetailConstants.SSH_PUBLIC_KEY));
        Assert.assertEquals("keypair1,keypair2", details.get(VmDetailConstants.SSH_KEY_PAIR_NAMES));
    }

    @Test
    public void testAllocateVMFromBackupUsingCmdValuesWithISO() throws InsufficientCapacityException, ResourceAllocationException, ResourceUnavailableException {
        Long backupId = 4L;
        Long rootDiskOfferingId = 5L;
        Long isoId = 7L;

        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);

        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", isoId);
        ReflectionTestUtils.setField(cmd, "backupId", backupId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(cmd, "diskOfferingId", rootDiskOfferingId);
        ReflectionTestUtils.setField(cmd, "overrideDiskOfferingId", null);

        ServiceOfferingVO serviceOffering = mock(ServiceOfferingVO.class);
        DiskOfferingVO rootDiskOffering = mock(DiskOfferingVO.class);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(serviceOffering);
        when(rootDiskOffering.getDiskSize()).thenReturn(10 * 1024 * 1024 * 1024L);
        when(diskOfferingDao.findById(rootDiskOfferingId)).thenReturn(rootDiskOffering);

        Map<String, String> diskDetails = new HashMap<>();
        diskDetails.put(ApiConstants.DISK_OFFERING_ID, "disk-offering-uuid");
        diskDetails.put(ApiConstants.DEVICE_ID, "1");
        diskDetails.put(ApiConstants.SIZE, "5");
        diskDetails.put(ApiConstants.MIN_IOPS, "1000");
        diskDetails.put(ApiConstants.MAX_IOPS, "5000");
        Map<Integer, Map<String, String>> disksDetails = new HashMap<>();
        disksDetails.put(0, diskDetails);
        ReflectionTestUtils.setField(cmd, "dataDisksDetails", disksDetails);
        DiskOffering diskOffering = mock(DiskOffering.class);
        when(diskOffering.isCustomized()).thenReturn(true);
        when(diskOffering.isCustomizedIops()).thenReturn(true);
        when(entityManager.findByUuid(DiskOffering.class, "disk-offering-uuid")).thenReturn(diskOffering);

        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backupDao.findById(backupId)).thenReturn(backup);

        UserVmVO userVmVO = new UserVmVO();
        userVmVO.setTemplateId(isoId);
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(userVmVO);
        VMTemplateVO iso = mock(VMTemplateVO.class);
        when(iso.getFormat()).thenReturn(Storage.ImageFormat.ISO);
        when(templateDao.findById(isoId)).thenReturn(iso);
        VmDiskInfo rootVmDiskInfo = new VmDiskInfo(diskOffering, 10L, 1000L, 2000L);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(rootVmDiskInfo);
        Mockito.when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);

        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());

        UserVm result = userVmManagerImpl.allocateVMFromBackup(cmd);

        assertNotNull(result);
        Mockito.verify(backupDao).findById(backupId);
        Mockito.verify(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());
    }

    @Test
    public void testAllocateVMFromBackupUsingBackupValuesWithISO() throws InsufficientCapacityException, ResourceAllocationException, ResourceUnavailableException {
        Long backupId = 5L;
        Long isoId = 9L;

        CreateVMFromBackupCmd cmd = mock(CreateVMFromBackupCmd.class);
        when(cmd.getZoneId()).thenReturn(zoneId);
        when(cmd.getBackupId()).thenReturn(backupId);
        when(cmd.getEntityOwnerId()).thenReturn(accountId);
        when(cmd.getServiceOfferingId()).thenReturn(null);
        when(cmd.getDiskOfferingId()).thenReturn(null);
        when(cmd.getTemplateId()).thenReturn(null);
        when(cmd.getHostId()).thenReturn(null);
        when(cmd.getNetworkIds()).thenReturn(null);
        when(cmd.getIpToNetworkMap()).thenReturn(null);
        when(cmd.getDataDiskInfoList()).thenReturn(null);

        Account owner = mock(Account.class);
        when(accountService.getActiveAccountById(accountId)).thenReturn(owner);

        DataCenterVO zone = mock(DataCenterVO.class);
        when(_dcDao.findById(zoneId)).thenReturn(zone);

        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backup.getDetail(ApiConstants.SERVICE_OFFERING_ID)).thenReturn("service-offering-uuid");
        when(backupDao.findById(backupId)).thenReturn(backup);

        UserVmVO userVmVO = new UserVmVO();
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(userVmVO);
        VMTemplateVO iso = mock(VMTemplateVO.class);
        when(iso.getFormat()).thenReturn(Storage.ImageFormat.ISO);
        when(backup.getDetail(ApiConstants.TEMPLATE_ID)).thenReturn("iso-uuid");
        when(templateDao.findByUuid("iso-uuid")).thenReturn(iso);

        ServiceOfferingVO serviceOffering = mock(ServiceOfferingVO.class);
        DiskOfferingVO diskOffering = mock(DiskOfferingVO.class);
        when(backup.getDetail(ApiConstants.SERVICE_OFFERING_ID)).thenReturn("service-offering-uuid");
        when(_serviceOfferingDao.findByUuid("service-offering-uuid")).thenReturn(serviceOffering);

        VmDiskInfo rootVmDiskInfo = new VmDiskInfo(diskOffering, 10L, 1000L, 2000L);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(rootVmDiskInfo);

        NetworkVO network1 = mock(NetworkVO.class);
        NetworkVO network2 = mock(NetworkVO.class);
        when(backupManager.getDataDiskInfoListFromBackup(backup)).thenReturn(List.of(new VmDiskInfo(diskOffering, 10L, 1000L, 2000L)));
        Mockito.when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);

        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), eq(false), any(), any(), any(),
                any(), any(), any(), any(), eq(false), any(), any(), any(), any(), any());

        UserVm result = userVmManagerImpl.allocateVMFromBackup(cmd);

        assertNotNull(result);
        Mockito.verify(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(),  eq(false), any(), any(), any(),
                any(), any(), any(), any(), eq(false), any(), any(), any(), any(), any());
    }

    @Test
    public void testRestoreVMFromBackup() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        Long backupId = 5L;
        Long templateId = 6L;

        CreateVMFromBackupCmd cmd = mock(CreateVMFromBackupCmd.class);
        when(cmd.getBackupId()).thenReturn(backupId);
        when(cmd.getStartVm()).thenReturn(true);
        when(cmd.getEntityId()).thenReturn(vmId);

        UserVmVO vm = mock(UserVmVO.class);
        when(vm.getId()).thenReturn(vmId);
        when(vm.getState()).thenReturn(VirtualMachine.State.Running);
        when(vm.getTemplateId()).thenReturn(templateId);

        when(backupManager.restoreBackupToVM(backupId, vmId, false)).thenReturn(true);

        Map<VirtualMachineProfile.Param, Object> params = new HashMap<>();
        Pair<UserVmVO, Map<VirtualMachineProfile.Param, Object>> vmPair = new Pair<>(vm, params);
        doReturn(vmPair).when(userVmManagerImpl).startVirtualMachine(anyLong(), isNull(), isNull(), isNull(), anyMap(), isNull(), anyBoolean());
        doReturn(vmPair).when(userVmManagerImpl).startVirtualMachine(anyLong(), isNull(), isNull(), anyLong(), anyMap(), isNull(), anyBoolean());
        when(userVmDao.findById(vmId)).thenReturn(vm);
        when(templateDao.findByIdIncludingRemoved(templateId)).thenReturn(mock(VMTemplateVO.class));

        UserVm result = userVmManagerImpl.restoreVMFromBackup(cmd);

        assertNotNull(result);
        assertEquals(vm, result);
        Mockito.verify(backupManager).restoreBackupToVM(backupId, vmId, false);
    }

    @Test
    public void testDestroyVm() throws ResourceUnavailableException {
        Long volumeId = 4L;
        Long accountId = 5L;
        Long userId = 6L;
        boolean expunge = true;

        ReflectionTestUtils.setField(userVmManagerImpl, "_uuidMgr", uuidMgr);
        CallContext callContext = mock(CallContext.class);
        Account callingAccount = mock(Account.class);
        when(callContext.getCallingAccount()).thenReturn(callingAccount);
        try (MockedStatic<CallContext> mockedCallContext = mockStatic(CallContext.class)) {
            mockedCallContext.when(CallContext::current).thenReturn(callContext);
            mockedCallContext.when(() -> CallContext.register(callContext, ApiCommandResourceType.Volume)).thenReturn(callContext);

            DestroyVMCmd cmd = mock(DestroyVMCmd.class);
            when(cmd.getId()).thenReturn(vmId);
            when(cmd.getExpunge()).thenReturn(expunge);
            List<Long> volumeIds = List.of(volumeId);
            when(cmd.getVolumeIds()).thenReturn(volumeIds);
            AsyncJobVO asyncJobMock = mock(AsyncJobVO.class);

            UserVmVO vm = mock(UserVmVO.class);
            when(vm.getId()).thenReturn(vmId);
            when(vm.getState()).thenReturn(VirtualMachine.State.Running);
            when(vm.getUuid()).thenReturn("vm-uuid");
            when(vm.getUserVmType()).thenReturn("User");
            when(userVmDao.findById(vmId)).thenReturn(vm);

            VolumeVO vol = Mockito.mock(VolumeVO.class);
            when(vol.getInstanceId()).thenReturn(vmId);
            when(vol.getId()).thenReturn(volumeId);
            when(vol.getVolumeType()).thenReturn(Volume.Type.DATADISK);
            when(volumeDaoMock.findById(volumeId)).thenReturn(vol);

            List<VolumeVO> dataVolumes = new ArrayList<>();
            when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.DATADISK)).thenReturn(dataVolumes);

            doReturn(vm).when(userVmManagerImpl).stopVirtualMachine(anyLong(), anyBoolean());
            doReturn(vm).when(userVmManagerImpl).destroyVm(vmId, expunge);
            doReturn(true).when(userVmManagerImpl).expunge(vm);

            try (MockedStatic<UsageEventUtils> mockedUsageEventUtils = mockStatic(UsageEventUtils.class)) {

                UserVm result = userVmManagerImpl.destroyVm(cmd, false);

                assertNotNull(result);
                assertEquals(vm, result);
                Mockito.verify(userVmManagerImpl).stopVirtualMachine(vmId, false);
                Mockito.verify(backupManager).checkAndRemoveBackupOfferingBeforeExpunge(vm);
            }
        }
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateLeasePropertiesInvalidDuration() {
        userVmManagerImpl.validateLeaseProperties(-2, VMLeaseManager.ExpiryAction.STOP);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateLeasePropertiesNullActionValue() {
        userVmManagerImpl.validateLeaseProperties(20, null);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateLeasePropertiesNullDurationValue() {
        userVmManagerImpl.validateLeaseProperties(null, VMLeaseManager.ExpiryAction.STOP);
    }

    @Test
    public void testValidateLeasePropertiesMinusOneDuration() {
        userVmManagerImpl.validateLeaseProperties(-1, null);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void testValidateLeasePropertiesZeroDayDuration() {
        userVmManagerImpl.validateLeaseProperties(0, VMLeaseManager.ExpiryAction.STOP);
    }

    @Test
    public void testValidateLeasePropertiesValidValues() {
        userVmManagerImpl.validateLeaseProperties(20, VMLeaseManager.ExpiryAction.STOP);
    }

    @Test
    public void testValidateLeasePropertiesBothNUll() {
        userVmManagerImpl.validateLeaseProperties(null, null);
    }

    @Test
    public void testAddLeaseDetailsForInstance() {
        UserVm userVm = mock(UserVm.class);
        when(userVm.getId()).thenReturn(vmId);
        when(userVm.getUuid()).thenReturn(UUID.randomUUID().toString());
        userVmManagerImpl.addLeaseDetailsForInstance(userVm, 10, VMLeaseManager.ExpiryAction.STOP);
        verify(vmInstanceDetailsDao).addDetail(eq(vmId), eq(VmDetailConstants.INSTANCE_LEASE_EXPIRY_ACTION), eq(VMLeaseManager.ExpiryAction.STOP.name()), anyBoolean());
        verify(vmInstanceDetailsDao).addDetail(eq(vmId), eq(VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE), eq(getLeaseExpiryDate(10L)), anyBoolean());
        verify(vmInstanceDetailsDao).removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_WARNING);
    }

    @Test
    public void testAddNullDurationLeaseDetailsForInstance() {
        UserVm userVm = mock(UserVm.class);
        userVmManagerImpl.addLeaseDetailsForInstance(userVm, null, VMLeaseManager.ExpiryAction.STOP);
        Mockito.verify(vmInstanceDetailsDao, Mockito.times(0)).removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_ACTION);
        Mockito.verify(vmInstanceDetailsDao, Mockito.times(0)).removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE);
    }

    @Test
    public void testApplyLeaseOnCreateInstanceFeatureEnabled() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        ServiceOfferingJoinVO svcOfferingMock = Mockito.mock(ServiceOfferingJoinVO.class);
        userVmManagerImpl.applyLeaseOnCreateInstance(userVm, 10, VMLeaseManager.ExpiryAction.DESTROY, svcOfferingMock);
        Mockito.verify(userVmManagerImpl, Mockito.times(1)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test
    public void testApplyLeaseOnCreateInstanceNegativeLease() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        userVmManagerImpl.applyLeaseOnCreateInstance(userVm, -1, VMLeaseManager.ExpiryAction.DESTROY, null);
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test
    public void testApplyLeaseOnCreateInstanceFromSvcOfferingWithoutLease() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        ServiceOfferingJoinVO svcOfferingMock = Mockito.mock(ServiceOfferingJoinVO.class);
        userVmManagerImpl.applyLeaseOnCreateInstance(userVm, null, VMLeaseManager.ExpiryAction.DESTROY, svcOfferingMock);
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test
    public void testApplyLeaseOnCreateInstanceFromSvcOfferingWithLease() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        ServiceOfferingJoinVO svcOfferingMock = Mockito.mock(ServiceOfferingJoinVO.class);
        when(svcOfferingMock.getLeaseDuration()).thenReturn(10);
        userVmManagerImpl.applyLeaseOnCreateInstance(userVm, null, VMLeaseManager.ExpiryAction.DESTROY, svcOfferingMock);
        Mockito.verify(userVmManagerImpl, Mockito.times(1)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test
    public void testApplyLeaseOnCreateInstanceNullExpiryAction() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        ServiceOfferingJoinVO svcOfferingMock = Mockito.mock(ServiceOfferingJoinVO.class);
        userVmManagerImpl.applyLeaseOnCreateInstance(userVm, 10, null, svcOfferingMock);
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test(expected = CloudRuntimeException.class)
    public void testApplyLeaseOnUpdateInstanceForNoLease() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        when(userVm.getId()).thenReturn(vmId);
        when(vmInstanceDetailsDao.listDetailsKeyPairs(anyLong(), anyList())).thenReturn(getLeaseDetails(5, VMLeaseManager.LeaseActionExecution.DISABLED.name()));
        userVmManagerImpl.applyLeaseOnUpdateInstance(userVm, 10, VMLeaseManager.ExpiryAction.STOP);
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test
    public void testApplyLeaseOnUpdateInstanceForLease() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        when(userVm.getId()).thenReturn(vmId);
        when(vmInstanceDetailsDao.listDetailsKeyPairs(anyLong(), anyList())).thenReturn(getLeaseDetails(5, VMLeaseManager.LeaseActionExecution.PENDING.name()));
        userVmManagerImpl.applyLeaseOnUpdateInstance(userVm, 10, VMLeaseManager.ExpiryAction.STOP);
        Mockito.verify(userVmManagerImpl, Mockito.times(1)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test(expected = CloudRuntimeException.class)
    public void testApplyLeaseOnUpdateInstanceForDisabledLeaseInstance() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        when(userVm.getId()).thenReturn(vmId);
        when(vmInstanceDetailsDao.listDetailsKeyPairs(anyLong(), anyList())).thenReturn(getLeaseDetails(5, VMLeaseManager.LeaseActionExecution.DISABLED.name()));
        userVmManagerImpl.applyLeaseOnUpdateInstance(userVm, 10, VMLeaseManager.ExpiryAction.STOP);
        Mockito.verify(userVmManagerImpl, Mockito.times(1)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test(expected = CloudRuntimeException.class)
    public void testApplyLeaseOnUpdateInstanceForLeaseExpired() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        when(vmInstanceDetailsDao.listDetailsKeyPairs(anyLong(), anyList())).thenReturn(getLeaseDetails(-2, VMLeaseManager.LeaseActionExecution.PENDING.name()));
        userVmManagerImpl.applyLeaseOnUpdateInstance(userVm, 10, VMLeaseManager.ExpiryAction.STOP);
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
    }

    @Test
    public void testApplyLeaseOnUpdateInstanceToRemoveLease() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        when(userVm.getId()).thenReturn(vmId);;
        when(vmInstanceDetailsDao.listDetailsKeyPairs(anyLong(), anyList())).thenReturn(getLeaseDetails(2, VMLeaseManager.LeaseActionExecution.PENDING.name()));
        try (MockedStatic<ActionEventUtils> ignored = mockStatic(ActionEventUtils.class)) {
            Mockito.when(ActionEventUtils.onActionEvent(Mockito.anyLong(), Mockito.anyLong(),
                    Mockito.anyLong(),
                    Mockito.anyString(), Mockito.anyString(),
                    Mockito.anyLong(), Mockito.anyString())).thenReturn(1L);
            userVmManagerImpl.applyLeaseOnUpdateInstance(userVm, -1, VMLeaseManager.ExpiryAction.STOP);
        }
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
        Mockito.verify(vmInstanceDetailsDao, Mockito.times(1)).
                addDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXECUTION, VMLeaseManager.LeaseActionExecution.DISABLED.name(), false);
    }

    @Test(expected = CloudRuntimeException.class)
    public void testApplyLeaseOnUpdateInstanceToRemoveLeaseForExpired() {
        UserVmVO userVm = Mockito.mock(UserVmVO.class);
        when(userVm.getId()).thenReturn(vmId);
        when(vmInstanceDetailsDao.listDetailsKeyPairs(anyLong(), anyList())).thenReturn(getLeaseDetails(-2, VMLeaseManager.LeaseActionExecution.PENDING.name()));
        userVmManagerImpl.applyLeaseOnUpdateInstance(userVm, -1, VMLeaseManager.ExpiryAction.STOP);
        Mockito.verify(userVmManagerImpl, Mockito.times(0)).addLeaseDetailsForInstance(any(), any(), any());
        Mockito.verify(vmInstanceDetailsDao, Mockito.times(0)).removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_ACTION);
        Mockito.verify(vmInstanceDetailsDao, Mockito.times(0)).removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE);
    }

    String getLeaseExpiryDate(long leaseDuration) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime leaseExpiryDateTime = now.plusDays(leaseDuration);
        Date leaseExpiryDate = Date.from(leaseExpiryDateTime.atZone(ZoneOffset.UTC).toInstant());
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(leaseExpiryDate);
    }

    Map<String, String> getLeaseDetails(int leaseDuration, String leaseExecution) {

        Map<String, String> leaseDetails = new HashMap<>();
        leaseDetails.put(VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE, getLeaseExpiryDate(leaseDuration));
        leaseDetails.put(VmDetailConstants.INSTANCE_LEASE_EXECUTION, leaseExecution);
        return leaseDetails;
    }

    private static DeployVMCmd buildDeployVMCmd(Long volumeId, Long snapshotId) {
        DeployVMCmd deployVMCmd = mock(DeployVMCmd.class);
        when(deployVMCmd.getEntityOwnerId()).thenReturn(accountId);
        when(deployVMCmd.getZoneId()).thenReturn(zoneId);
        when(deployVMCmd.getServiceOfferingId()).thenReturn(serviceOfferingId);
        when(deployVMCmd.getVolumeId()).thenReturn(volumeId);
        when(deployVMCmd.getSnapshotId()).thenReturn(snapshotId);
        when(deployVMCmd.getTemplateId()).thenReturn(null);
        when(deployVMCmd.isVolumeOrSnapshotProvided()).thenReturn(true);
        when(deployVMCmd.getNetworkIds()).thenReturn(null);
        when(deployVMCmd.getSecurityGroupNameList()).thenReturn(null);
        // Long methods default to 0L in Mockito; null is required to match real DeployVMCmd field-unset behaviour
        when(deployVMCmd.getDiskOfferingId()).thenReturn(null);
        when(deployVMCmd.getUserdataId()).thenReturn(null);
        when(deployVMCmd.getHostId()).thenReturn(null);
        // boolean method defaults to false; real DeployVMCmd returns true when field is null
        when(deployVMCmd.isDynamicScalingEnabled()).thenReturn(true);
        return deployVMCmd;
    }

    private static DeployVMCmd getDeployVMCmdFromSnapshot() {
        return buildDeployVMCmd(null, snashotId);
    }

    private static DeployVMCmd getDeployVMCmdFromVolume() {
        return buildDeployVMCmd(volumeId, null);
    }

    @Test
    public void createVirtualMachineWithExistingVolume() throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromVolume();

        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(entityManager.findById(DiskOffering.class, serviceOffering.getId())).thenReturn(smallerDisdkOffering);
        when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        when(volumeInfo.getTemplateId()).thenReturn(templateId);
        when(volumeInfo.getInstanceId()).thenReturn(null);
        when(volumeInfo.getDataStore()).thenReturn(primaryDataStore);
        when(primaryDataStore.getScope()).thenReturn(scopeMock);
        when(primaryDataStore.getScope().getScopeType()).thenReturn(ScopeType.ZONE);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), any());
        when(_dcMock.isLocalStorageEnabled()).thenReturn(false);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());


        userVmManagerImpl.createVirtualMachine(deployVMCmd);
    }

    @Test
    public void createVirtualMachineWithExistingSnapshot()
            throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromSnapshot();                                    // mock, no field hacks

        when(accountService.getActiveAccountById(accountId)).thenReturn(account);      // keep
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(entityManager.findById(DiskOffering.class, serviceOffering.getId())).thenReturn(smallerDisdkOffering);
        when(snapshotDaoMock.findById(snashotId)).thenReturn(snapshotMock);
        when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        when(snapshotMock.getVolumeId()).thenReturn(volumeId);
        lenient().when(snapshotMock.getState()).thenReturn(Snapshot.State.BackedUp);
        when(volumeInfo.getTemplateId()).thenReturn(templateId);
        lenient().when(volumeInfo.getInstanceId()).thenReturn(null);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), any());
        when(_dcMock.isLocalStorageEnabled()).thenReturn(false);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        userVmManagerImpl.createVirtualMachine(deployVMCmd);
    }

    @Test
    public void createVirtualMachineWithSnapshotFromExpungedLocalStorageVolumeSucceeds()
            throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromSnapshot();                                    // mock, no field hacks

        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(snapshotDaoMock.findById(snashotId)).thenReturn(snapshotMock);
        when(snapshotMock.getVolumeId()).thenReturn(volumeId);
        lenient().when(snapshotMock.getState()).thenReturn(Snapshot.State.BackedUp);
        when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        when(volumeInfo.getTemplateId()).thenReturn(templateId);
        lenient().when(volumeInfo.getInstanceId()).thenReturn(null);
        when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), any());
        when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        // Must NOT throw "Deployment of virtual machine is supported only for Zone-wide storage pools"
        userVmManagerImpl.createVirtualMachine(deployVMCmd);
    }

    @Test
    public void createVirtualMachineWithSnapshotFromVolumeWithNullDataStoreSucceeds()
            throws ResourceUnavailableException, InsufficientCapacityException, ResourceAllocationException {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromSnapshot();                                    // mock, no field hacks

        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(snapshotDaoMock.findById(snashotId)).thenReturn(snapshotMock);
        when(snapshotMock.getVolumeId()).thenReturn(volumeId);
        lenient().when(snapshotMock.getState()).thenReturn(Snapshot.State.BackedUp);
        when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        when(volumeInfo.getTemplateId()).thenReturn(templateId);
        lenient().when(volumeInfo.getInstanceId()).thenReturn(null);
        when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), any());
        when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        Mockito.doReturn(userVmVoMock).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        // Must NOT throw "Deployment of virtual machine is supported only for Zone-wide storage pools"
        userVmManagerImpl.createVirtualMachine(deployVMCmd);
    }

    @Test
    public void createVirtualMachineWithVolumeFromNonZoneScopedStorageFails() {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromVolume();

        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        // Volume lives on cluster-scoped storage
        when(volumeInfo.getDataStore()).thenReturn(primaryDataStore);
        when(primaryDataStore.getScope()).thenReturn(scopeMock);
        when(scopeMock.getScopeType()).thenReturn(ScopeType.CLUSTER);

        InvalidParameterValueException ex = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));
        assertEquals("Deployment of virtual machine is supported only for Zone-wide and host-local storage pools", ex.getMessage());
    }

    @Test
    public void createVirtualMachineWithVolumeWithNullDataStoreFails() {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromVolume();

        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        // Volume's data store is null (pool was deleted)
        when(volumeInfo.getDataStore()).thenReturn(null);

        InvalidParameterValueException ex = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));
        assertEquals("Deployment of virtual machine is supported only for Zone-wide and host-local storage pools", ex.getMessage());
    }

    @Test
    public void testAllocateVMFromBackupWithVmSettingsRestoration() throws InsufficientCapacityException, ResourceAllocationException, ResourceUnavailableException {
        Long backupId = 10L;
        Long vmId = 1L;

        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);

        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "backupId", backupId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);

        ServiceOfferingVO serviceOffering = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(serviceOffering);

        DataCenterVO zone = mock(DataCenterVO.class);
        when(_dcDao.findById(zoneId)).thenReturn(zone);

        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backupDao.findById(backupId)).thenReturn(backup);

        String vmSettingsJson = "{\"key1\":\"value1\",\"key2\":\"value2\",\"existingKey\":\"backupValue\"}";
        when(backup.getDetail(ApiConstants.VM_SETTINGS)).thenReturn(vmSettingsJson);

        UserVmVO userVmVO = new UserVmVO();
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(userVmVO);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateDao.findById(templateId)).thenReturn(template);

        DiskOfferingVO diskOffering = mock(DiskOfferingVO.class);
        VmDiskInfo rootVmDiskInfo = new VmDiskInfo(diskOffering, 10L, 1000L, 2000L);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(rootVmDiskInfo);
        when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);

        UserVmVO createdVm = mock(UserVmVO.class);
        when(createdVm.getId()).thenReturn(2L);
        Mockito.doReturn(createdVm).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());

        Map<String, String> existingDetails = new HashMap<>();
        existingDetails.put("existingKey", "existingValue");
        when(vmInstanceDetailsDao.listDetailsKeyPairs(2L)).thenReturn(existingDetails);

        UserVmVO vmVO = mock(UserVmVO.class);
        when(userVmDao.findById(2L)).thenReturn(vmVO);

        UserVm result = userVmManagerImpl.allocateVMFromBackup(cmd);

        assertNotNull(result);
        assertEquals(2L, result.getId());

        verify(backup).getDetail(ApiConstants.VM_SETTINGS);
        verify(vmInstanceDetailsDao).listDetailsKeyPairs(2L);
        verify(userVmDao).findById(2L);
        verify(userVmDao).saveDetails(any(UserVmVO.class));
    }

    @Test
    public void testAllocateVMFromBackupWithOverrideDiskOfferingComputeOnly() throws InsufficientCapacityException, ResourceAllocationException, ResourceUnavailableException {
        Long backupId = 11L;
        Long vmId = 1L;
        Long overrideDiskOfferingId = 5L;

        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);

        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "backupId", backupId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(cmd, "overrideDiskOfferingId", overrideDiskOfferingId);

        ServiceOfferingVO serviceOffering = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(serviceOffering);

        DataCenterVO zone = mock(DataCenterVO.class);
        when(_dcDao.findById(zoneId)).thenReturn(zone);

        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backupDao.findById(backupId)).thenReturn(backup);

        UserVmVO userVmVO = new UserVmVO();
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(userVmVO);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateDao.findById(templateId)).thenReturn(template);

        DiskOfferingVO overrideDiskOffering = mock(DiskOfferingVO.class);
        when(overrideDiskOffering.isComputeOnly()).thenReturn(true);
        when(diskOfferingDao.findById(overrideDiskOfferingId)).thenReturn(overrideDiskOffering);

        DiskOfferingVO diskOffering = mock(DiskOfferingVO.class);
        VmDiskInfo rootVmDiskInfo = new VmDiskInfo(diskOffering, 10L, 1000L, 2000L);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(rootVmDiskInfo);
        when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);

        UserVmVO createdVm = mock(UserVmVO.class);
        when(createdVm.getId()).thenReturn(2L);
        Mockito.doReturn(createdVm).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());

        UserVm result = userVmManagerImpl.allocateVMFromBackup(cmd);

        assertNotNull(result);
        assertEquals(2L, result.getId());

        verify(diskOfferingDao).findById(overrideDiskOfferingId);
        verify(overrideDiskOffering).isComputeOnly();
    }


    @Test
    public void testUnmanageUserVMVmNotFound() {
        when(userVmDao.findById(vmId)).thenReturn(null);
        InvalidParameterValueException exception = assertThrows(InvalidParameterValueException.class, () -> {
            userVmManagerImpl.unmanageUserVM(vmId, null);
        });
        assertEquals("Unable to find a VM with ID = " + vmId, exception.getMessage());
        verify(userVmDao, never()).acquireInLockTable(anyLong());
        verify(userVmDao, never()).releaseFromLockTable(anyLong());
    }

    @Test
    public void testUnmanageUserVMAlreadyRemoved() {
        when(userVmVoMock.getRemoved()).thenReturn(new Date());
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        assertThrows(InvalidParameterValueException.class, () -> {
            userVmManagerImpl.unmanageUserVM(vmId, null);
        });
    }

    @Test
    public void testUnmanageUserVMInvalidState() {
        when(userVmVoMock.getId()).thenReturn(vmId);
        when(userVmVoMock.getName()).thenReturn("test-vm");
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmDao.acquireInLockTable(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Starting);
        CloudRuntimeException exception = assertThrows(CloudRuntimeException.class, () -> {
            userVmManagerImpl.unmanageUserVM(vmId, null);
        });
        assertEquals("Instance: test-vm is not running or stopped, cannot be unmanaged", exception.getMessage());
        verify(userVmDao, times(1)).releaseFromLockTable(vmId);
    }

    @Test
    public void testUnmanageUserVMUnsupportedHypervisor() {
        when(userVmVoMock.getId()).thenReturn(vmId);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmDao.acquireInLockTable(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);
        when(userVmVoMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.Hyperv);
        unmanagedVMsManagerMockedStatic.when(() -> UnmanagedVMsManager.isSupported(Hypervisor.HypervisorType.Hyperv)).thenReturn(false);

        CloudRuntimeException exception = assertThrows(CloudRuntimeException.class, () -> {
            userVmManagerImpl.unmanageUserVM(vmId, null);
        });

        assertEquals("Unmanaging a VM is currently not supported on hypervisor Hyperv", exception.getMessage());
        verify(userVmDao, times(1)).releaseFromLockTable(vmId);
    }

    @Test
    public void testUnmanageUserVMItManagerReturnsFalse() {
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getId()).thenReturn(vmId);
        when(userVmVoMock.getUuid()).thenReturn(vmUuid);
        when(userVmDao.acquireInLockTable(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);
        when(userVmVoMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        unmanagedVMsManagerMockedStatic.when(() -> UnmanagedVMsManager.isSupported(Hypervisor.HypervisorType.KVM)).thenReturn(true);
        when(volumeDaoMock.findByInstance(vmId)).thenReturn(Collections.emptyList());
        when(virtualMachineManager.unmanage(vmUuid, null)).thenReturn(new Pair<>(false, "Backend failure"));

        doNothing().when(userVmManagerImpl).checkUnmanagingVMOngoingVolumeSnapshots(any(UserVmVO.class));
        doNothing().when(userVmManagerImpl).checkUnmanagingVMVolumes(any(UserVmVO.class), any(List.class));

        CloudRuntimeException exception = assertThrows(CloudRuntimeException.class, () -> {
            userVmManagerImpl.unmanageUserVM(vmId, null);
        });

        assertEquals("Error while unmanaging VM: " + vmUuid, exception.getMessage());
        verify(userVmManagerImpl, never()).cleanupUnmanageVMResources(any(UserVmVO.class));
        verify(userVmManagerImpl, never()).unmanageVMFromDB(anyLong());
        verify(userVmDao, times(1)).releaseFromLockTable(vmId);
    }

    @Test
    public void testUnmanageUserVMGenericException() {
        RuntimeException testException = new RuntimeException("Something went wrong");
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getId()).thenReturn(vmId);
        when(userVmDao.acquireInLockTable(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);
        when(userVmVoMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        unmanagedVMsManagerMockedStatic.when(() -> UnmanagedVMsManager.isSupported(Hypervisor.HypervisorType.KVM)).thenReturn(true);
        doThrow(testException).when(userVmManagerImpl).checkUnmanagingVMOngoingVolumeSnapshots(any(UserVmVO.class));

        CloudRuntimeException exception = assertThrows(CloudRuntimeException.class, () -> {
            userVmManagerImpl.unmanageUserVM(vmId, null);
        });

        assertNotNull(exception.getCause());
        assertEquals(testException, exception.getCause());
        verify(userVmDao, times(1)).releaseFromLockTable(vmId);
    }

    @Test
    public void testUnmanageUserVMSuccess() {
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getId()).thenReturn(vmId);
        when(userVmVoMock.getUuid()).thenReturn(vmUuid);
        when(userVmDao.acquireInLockTable(vmId)).thenReturn(userVmVoMock);
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Running);
        when(userVmVoMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        unmanagedVMsManagerMockedStatic.when(() -> UnmanagedVMsManager.isSupported(Hypervisor.HypervisorType.KVM)).thenReturn(true);
        when(volumeDaoMock.findByInstance(vmId)).thenReturn(Collections.emptyList());
        when(virtualMachineManager.unmanage(vmUuid, null)).thenReturn(new Pair<>(true, "Unmanaged successfully"));
        doNothing().when(userVmManagerImpl).checkUnmanagingVMOngoingVolumeSnapshots(any(UserVmVO.class));
        doNothing().when(userVmManagerImpl).checkUnmanagingVMVolumes(any(UserVmVO.class), any(List.class));
        doNothing().when(userVmManagerImpl).cleanupUnmanageVMResources(any(UserVmVO.class));
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        doReturn(offering).when(userVmManagerImpl).unmanageVMFromDB(anyLong());
        doNothing().when(userVmManagerImpl).publishUnmanageVMUsageEvents(any(UserVmVO.class), any(ServiceOfferingVO.class), any(List.class));
        Pair<Boolean, String> result = userVmManagerImpl.unmanageUserVM(vmId, null);
        assertTrue(result.first());
        assertEquals("Unmanaged successfully", result.second());
        verify(userVmDao, times(1)).acquireInLockTable(vmId);
        verify(userVmManagerImpl, times(1)).checkUnmanagingVMOngoingVolumeSnapshots(userVmVoMock);
        verify(userVmManagerImpl, times(1)).checkUnmanagingVMVolumes(userVmVoMock, Collections.emptyList());
        verify(userVmManagerImpl, times(1)).cleanupUnmanageVMResources(userVmVoMock);
        verify(userVmManagerImpl, times(1)).unmanageVMFromDB(vmId);
        verify(userVmManagerImpl, times(1)).publishUnmanageVMUsageEvents(userVmVoMock, offering, Collections.emptyList());
        verify(userVmDao, times(1)).releaseFromLockTable(vmId);
    }

    @Test
    public void updateVmExtraConfigCleansUpWhenCleanupFlagIsTrue() {
        UserVmVO userVm = mock(UserVmVO.class);
        when(userVm.getUuid()).thenReturn("test-uuid");
        when(userVm.getId()).thenReturn(1L);

        userVmManagerImpl.updateVmExtraConfig(userVm, "someConfig", true);

        verify(vmInstanceDetailsDao, times(1)).removeDetailsWithPrefix(1L, ApiConstants.EXTRA_CONFIG);
        verifyNoMoreInteractions(vmInstanceDetailsDao);
    }

    @Test
    public void updateVmExtraConfigAddsConfigWhenValidAndEnabled() {
        UserVmVO userVm = mock(UserVmVO.class);
        when(userVm.getUuid()).thenReturn("test-uuid");
        when(userVm.getAccountId()).thenReturn(1L);
        when(userVm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        doNothing().when(userVmManagerImpl).persistExtraConfigKvm(anyString(), eq(userVm));
        updateDefaultConfigValue(UserVmManagerImpl.EnableAdditionalVmConfig, true, false);

        userVmManagerImpl.updateVmExtraConfig(userVm, "validConfig", false);

        verify(vmInstanceDetailsDao, never()).removeDetailsWithPrefix(anyLong(), anyString());
        verify(userVmManagerImpl, times(1)).addExtraConfig(userVm, "validConfig");
    }

    @Test(expected = InvalidParameterValueException.class)
    public void updateVmExtraConfigThrowsExceptionWhenConfigDisabled() {
        UserVmVO userVm = mock(UserVmVO.class);
        when(userVm.getAccountId()).thenReturn(1L);
        updateDefaultConfigValue(UserVmManagerImpl.EnableAdditionalVmConfig, false, false);

        userVmManagerImpl.updateVmExtraConfig(userVm, "validConfig", false);
    }

    @Test
    public void updateVmExtraConfigDoesNothingWhenExtraConfigIsBlank() {
        UserVmVO userVm = mock(UserVmVO.class);

        userVmManagerImpl.updateVmExtraConfig(userVm, "", false);

        verify(vmInstanceDetailsDao, never()).removeDetailsWithPrefix(anyLong(), anyString());
        verify(userVmManagerImpl, never()).addExtraConfig(any(UserVmVO.class), anyString());
    }

    @Test(expected = InvalidParameterValueException.class)
    public void updateVirtualMachineNicTestInvalidNicThrowInvalidParameterValueException() {
        Long invalidId = -1L;
        Mockito.doReturn(invalidId).when(updateVmNicCmd).getNicId();

        userVmManagerImpl.updateVirtualMachineNic(updateVmNicCmd);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void updateVirtualMachineNicTestInvalidNicUserVmThrowInvalidParameterValueException() {
        Mockito.doReturn(nicId).when(updateVmNicCmd).getNicId();
        Mockito.doReturn(nicMock).when(nicDao).findById(nicId);

        userVmManagerImpl.updateVirtualMachineNic(updateVmNicCmd);
    }

    @Test(expected = InvalidParameterValueException.class)
    public void updateVirtualMachineNicTestInvalidNicNetworkThrowInvalidParameterValueException() {
        Mockito.doReturn(nicId).when(updateVmNicCmd).getNicId();
        Mockito.doReturn(true).when(updateVmNicCmd).isEnabled();
        Mockito.doReturn(nicMock).when(nicDao).findById(nicId);
        Mockito.doReturn(vmId).when(nicMock).getInstanceId();
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(vmId);

        userVmManagerImpl.updateVirtualMachineNic(updateVmNicCmd);
    }

    @Test(expected = CloudRuntimeException.class)
    public void updateVirtualMachineNicTestInvalidNicNetworkThrowCloudRuntimeException() {
        Mockito.doReturn(nicId).when(updateVmNicCmd).getNicId();
        Mockito.doReturn(true).when(updateVmNicCmd).isEnabled();
        Mockito.doReturn(nicMock).when(nicDao).findById(nicId);
        Mockito.doReturn(vmId).when(nicMock).getInstanceId();
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(vmId);

        userVmManagerImpl.updateVirtualMachineNic(updateVmNicCmd);
    }

    @Test
    public void updateVirtualMachineNicTestValidInputReturnNicUserVm() throws ResourceUnavailableException {
        Mockito.doReturn(nicId).when(updateVmNicCmd).getNicId();
        Mockito.doReturn(true).when(updateVmNicCmd).isEnabled();
        Mockito.doReturn(nicMock).when(nicDao).findById(nicId);
        Mockito.doReturn(vmId).when(nicMock).getInstanceId();
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(vmId);
        Mockito.doReturn(Hypervisor.HypervisorType.KVM).when(userVmVoMock).getHypervisorType();
        Mockito.doReturn(networkId).when(nicMock).getNetworkId();
        Mockito.doReturn(networkMock).when(_networkDao).findById(networkId);
        Mockito.doReturn(true).when(virtualMachineManager).updateVmNic(Mockito.any(), Mockito.any(), Mockito.any());

        UserVm result = userVmManagerImpl.updateVirtualMachineNic(updateVmNicCmd);

        Assert.assertNotNull(result);
    }

    @Test
    public void testTransitionExpungingToErrorVmInExpungingState() throws Exception {
        UserVmVO vm = mock(UserVmVO.class);
        when(vm.getState()).thenReturn(VirtualMachine.State.Expunging);
        when(vm.getUuid()).thenReturn("test-uuid");
        when(userVmDao.findById(vmId)).thenReturn(vm);
        when(virtualMachineManager.stateTransitTo(eq(vm), eq(VirtualMachine.Event.OperationFailedToError), eq(null))).thenReturn(true);

        java.lang.reflect.Method method = UserVmManagerImpl.class.getDeclaredMethod("transitionExpungingToError", long.class);
        method.setAccessible(true);
        method.invoke(userVmManagerImpl, vmId);

        Mockito.verify(virtualMachineManager).stateTransitTo(vm, VirtualMachine.Event.OperationFailedToError, null);
    }

    @Test
    public void testTransitionExpungingToErrorVmNotInExpungingState() throws Exception {
        UserVmVO vm = mock(UserVmVO.class);
        when(vm.getState()).thenReturn(VirtualMachine.State.Stopped);
        when(userVmDao.findById(vmId)).thenReturn(vm);

        java.lang.reflect.Method method = UserVmManagerImpl.class.getDeclaredMethod("transitionExpungingToError", long.class);
        method.setAccessible(true);
        method.invoke(userVmManagerImpl, vmId);

        Mockito.verify(virtualMachineManager, Mockito.never()).stateTransitTo(any(VirtualMachine.class), any(VirtualMachine.Event.class), any());
    }

    @Test
    public void testTransitionExpungingToErrorVmNotFound() throws Exception {
        when(userVmDao.findById(vmId)).thenReturn(null);

        java.lang.reflect.Method method = UserVmManagerImpl.class.getDeclaredMethod("transitionExpungingToError", long.class);
        method.setAccessible(true);
        method.invoke(userVmManagerImpl, vmId);

        Mockito.verify(virtualMachineManager, Mockito.never()).stateTransitTo(any(VirtualMachine.class), any(VirtualMachine.Event.class), any());
    }

    @Test
    public void testTransitionExpungingToErrorHandlesNoTransitionException() throws Exception {
        UserVmVO vm = mock(UserVmVO.class);
        when(vm.getState()).thenReturn(VirtualMachine.State.Expunging);
        when(userVmDao.findById(vmId)).thenReturn(vm);
        when(virtualMachineManager.stateTransitTo(eq(vm), eq(VirtualMachine.Event.OperationFailedToError), eq(null)))
                .thenThrow(new NoTransitionException("no transition"));

        java.lang.reflect.Method method = UserVmManagerImpl.class.getDeclaredMethod("transitionExpungingToError", long.class);
        method.setAccessible(true);
        method.invoke(userVmManagerImpl, vmId);
    }

    private ServiceOfferingVO getMockedServiceOffering(boolean custom, boolean customSpeed) {
        ServiceOfferingVO serviceOffering = mock(ServiceOfferingVO.class);
        when(serviceOffering.getUuid()).thenReturn("offering-uuid");
        when(serviceOffering.isDynamic()).thenReturn(custom);
        when(serviceOffering.isCustomCpuSpeedSupported()).thenReturn(customSpeed);
        if (custom) {
            when(serviceOffering.getCpu()).thenReturn(null);
            when(serviceOffering.getRamSize()).thenReturn(null);
        }
        if (customSpeed) {
            when(serviceOffering.getSpeed()).thenReturn(null);
        } else {
            when(serviceOffering.isCustomCpuSpeedSupported()).thenReturn(false);
            when(serviceOffering.getSpeed()).thenReturn(1000);
        }
        return serviceOffering;
    }

    @Test
    public void customOfferingNeedsCustomizationThrowsException() {
        ServiceOfferingVO serviceOffering = getMockedServiceOffering(true, true);
        InvalidParameterValueException ex = Assert.assertThrows(InvalidParameterValueException.class, () ->
                userVmManagerImpl.validateCustomParameters(serviceOffering, Collections.emptyMap()));
        assertEquals("Need to specify custom parameter values cpu, cpu speed and memory when using custom offering", ex.getMessage());
    }

    @Test
    public void cpuSpeedCustomizationNotAllowedThrowsException() {
        ServiceOfferingVO serviceOffering = getMockedServiceOffering(true, false);

        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.CPU_NUMBER, "1");
        customParameters.put(VmDetailConstants.CPU_SPEED, "2500");

        InvalidParameterValueException ex = Assert.assertThrows(InvalidParameterValueException.class, () ->
                userVmManagerImpl.validateCustomParameters(serviceOffering, customParameters));
        Assert.assertTrue(ex.getMessage().startsWith("The CPU speed of this offering"));
    }

    @Test
    public void cpuSpeedCustomizationAllowedDoesNotThrowException() {
        ServiceOfferingVO serviceOffering = getMockedServiceOffering(true, true);

        when(serviceOfferingDetailsDao.listDetailsKeyPairs(anyLong())).thenReturn(
                Map.of(ApiConstants.MIN_CPU_NUMBER, "1",
                        ApiConstants.MAX_CPU_NUMBER, "4",
                        ApiConstants.MIN_MEMORY, "256",
                        ApiConstants.MAX_MEMORY, "8192"));

        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.CPU_NUMBER, "1");
        customParameters.put(VmDetailConstants.CPU_SPEED, "2500");
        customParameters.put(VmDetailConstants.MEMORY, "256");

        userVmManagerImpl.validateCustomParameters(serviceOffering, customParameters);
    }

    @Test
    public void verifyVmLimits_fixedOffering_throwsException() {
        when(userVmVoMock.getId()).thenReturn(1L);
        when(userVmVoMock.getServiceOfferingId()).thenReturn(1L);
        when(accountDao.findById(anyLong())).thenReturn(callerAccount);
        ServiceOfferingVO serviceOffering = getMockedServiceOffering(false, false);
        when(_serviceOfferingDao.findById(anyLong())).thenReturn(serviceOffering);
        when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenReturn(serviceOffering);

        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.CPU_SPEED, "2500");

        InvalidParameterValueException ex = Assert.assertThrows(InvalidParameterValueException.class, () ->
                userVmManagerImpl.verifyVmLimits(userVmVoMock, customParameters));
        assertEquals("CPU number, Memory and CPU speed cannot be updated for a non-dynamic offering", ex.getMessage());
    }

    @Test
    public void verifyVmLimits_constrainedOffering_throwsException() {
        when(userVmVoMock.getId()).thenReturn(1L);
        when(userVmVoMock.getServiceOfferingId()).thenReturn(1L);
        when(accountDao.findById(anyLong())).thenReturn(callerAccount);
        ServiceOfferingVO serviceOffering = getMockedServiceOffering(true, false);
        when(_serviceOfferingDao.findById(anyLong())).thenReturn(serviceOffering);
        when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenReturn(serviceOffering);

        Map<String, String> customParameters = new HashMap<>();
        customParameters.put(VmDetailConstants.CPU_NUMBER, "1");
        customParameters.put(VmDetailConstants.CPU_SPEED, "2500");

        InvalidParameterValueException ex = Assert.assertThrows(InvalidParameterValueException.class, () ->
                userVmManagerImpl.verifyVmLimits(userVmVoMock, customParameters));
        Assert.assertTrue(ex.getMessage().startsWith("The CPU speed of this offering"));
    }

    private ServiceOfferingVO poolOffering(Integer cpu, Long vgpuProfileId) {
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(offering.getId()).thenReturn(serviceOfferingId);
        lenient().when(offering.getCpu()).thenReturn(cpu);
        lenient().when(offering.getRamSize()).thenReturn(cpu == null ? null : 1024);
        lenient().when(offering.getSpeed()).thenReturn(2000);
        lenient().when(offering.getVgpuProfileId()).thenReturn(vgpuProfileId);
        lenient().when(offering.getState()).thenReturn(ServiceOffering.State.Active);
        lenient().when(offering.isDynamic()).thenReturn(cpu == null);
        return offering;
    }

    private void deployInBasicZone(ServiceOfferingVO offering) throws Exception {
        DataCenter zone = mock(DataCenter.class);
        when(zone.getId()).thenReturn(zoneId);
        when(zone.getAllocationState()).thenReturn(Grouping.AllocationState.Enabled);
        NetworkVO defaultNetwork = mock(NetworkVO.class);
        when(networkModel.getExclusiveGuestNetwork(zoneId)).thenReturn(defaultNetwork);
        when(_networkDao.findById(anyLong())).thenReturn(defaultNetwork);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getId()).thenReturn(templateId);
        when(template.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(templateDao.findByIdIncludingRemoved(templateId)).thenReturn(template);
        ReflectionTestUtils.setField(userVmManagerImpl, "_dedicatedDao", mock(DedicatedResourceDao.class));
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(offering);
        userVmManagerImpl.createBasicSecurityGroupVirtualMachine(zone, offering, template, null, accountMock, "vm", "vm", null, null, null, null,
                null, HTTPMethod.GET, null, null, null, null, null, null, true, null, null, new HashMap<>(), null, null, null, null, false, null,
                null, null, null);
    }

    private static void assertVcpuStepRefused(org.junit.function.ThrowingRunnable operation) {
        InvalidParameterValueException ex = assertThrows(InvalidParameterValueException.class, operation);
        assertEquals("The number of vCPUs of an Instance without a vGPU profile must be a multiple of 2; 3 is not", ex.getMessage());
    }

    @Test
    public void oddVcpuRejectedForCpuOnly() {
        assertVcpuStepRefused(() -> userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(3, null), 3, 1L));
        userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(4, null), 4, 1L);
        userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(3, 5L), 3, 1L);

        assertVcpuStepRefused(() -> deployInBasicZone(poolOffering(3, null)));

        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        VMInstanceVO stopped = mock(VMInstanceVO.class);
        when(stopped.getState()).thenReturn(VirtualMachine.State.Stopped);
        when(stopped.getType()).thenReturn(VirtualMachine.Type.User);
        when(stopped.getDomainId()).thenReturn(1L);
        when(vmInstanceDao.findById(vmId)).thenReturn(stopped);
        ServiceOfferingVO threeVcpus = poolOffering(3, null);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(threeVcpus);
        assertVcpuStepRefused(() -> userVmManagerImpl.upgradeVirtualMachine(vmId, serviceOfferingId, new HashMap<>()));

        ServiceOfferingVO custom = poolOffering(null, null);
        when(userVmVoMock.getType()).thenReturn(VirtualMachine.Type.User);
        when(userVmVoMock.getDomainId()).thenReturn(1L);
        when(accountDao.findById(anyLong())).thenReturn(callerAccount);
        when(_serviceOfferingDao.findById(anyLong())).thenReturn(custom);
        when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenReturn(custom);
        when(serviceOfferingDetailsDao.listDetailsKeyPairs(anyLong())).thenReturn(Map.of(ApiConstants.MIN_CPU_NUMBER, "1",
                ApiConstants.MAX_CPU_NUMBER, "8", ApiConstants.MIN_MEMORY, "256", ApiConstants.MAX_MEMORY, "8192"));
        Map<String, String> details = new HashMap<>();
        details.put(VmDetailConstants.CPU_NUMBER, "3");
        details.put(VmDetailConstants.MEMORY, "1024");
        assertVcpuStepRefused(() -> userVmManagerImpl.verifyVmLimits(userVmVoMock, details));
    }

    @Test
    public void oddVcpuRejectedOnRunningScale() {
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        VMInstanceVO running = mock(VMInstanceVO.class);
        when(running.getState()).thenReturn(VirtualMachine.State.Running);
        when(running.getType()).thenReturn(VirtualMachine.Type.User);
        when(running.getDomainId()).thenReturn(1L);
        when(running.getHostId()).thenReturn(7L);
        when(running.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(vmInstanceDao.findById(vmId)).thenReturn(running);
        HostVO host = mock(HostVO.class);
        when(hostDao.findById(7L)).thenReturn(host);
        when(host.checkHostServiceOfferingAndTemplateTags(any(), any(), any())).thenReturn(true);
        ServiceOfferingVO threeVcpus = poolOffering(3, null);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(threeVcpus);

        assertVcpuStepRefused(() -> userVmManagerImpl.upgradeVirtualMachine(vmId, serviceOfferingId, new HashMap<>()));
    }

    @Test
    public void vcpuStepIsASetting() {
        ConfigDepotImpl depot = mock(ConfigDepotImpl.class);
        lenient().when(depot.getConfigStringValue(UserVmManager.VmPoolVcpuStep.key(), ConfigKey.Scope.Domain, 7L)).thenReturn("1");
        lenient().when(depot.getConfigStringValue(UserVmManager.VmPoolVcpuStep.key(), ConfigKey.Scope.Domain, 8L)).thenReturn("4");
        lenient().when(depot.getConfigStringValue(UserVmManager.VmPoolVcpuStep.key(), ConfigKey.Scope.Domain, 10L)).thenReturn("0");
        ConfigKey.init(depot);
        try {
            assertEquals(1, UserVmManager.poolVcpuStep(7L));
            assertEquals(4, UserVmManager.poolVcpuStep(8L));
            assertEquals(2, UserVmManager.poolVcpuStep(9L));
            assertEquals(1, UserVmManager.poolVcpuStep(10L));

            userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(3, null), 3, 7L);
            for (int vcpus : new int[] {2, 6}) {
                assertThrows(InvalidParameterValueException.class,
                        () -> userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(vcpus, null), vcpus, 8L));
            }
            userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(8, null), 8, 8L);
            assertThrows(InvalidParameterValueException.class,
                    () -> userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(3, null), 3, 9L));
            userVmManagerImpl.validatePoolVcpuStep(VirtualMachine.Type.User, poolOffering(3, null), 3, 10L);

            for (VirtualMachine.Type systemType : new VirtualMachine.Type[] {VirtualMachine.Type.ConsoleProxy,
                    VirtualMachine.Type.SecondaryStorageVm, VirtualMachine.Type.DomainRouter}) {
                userVmManagerImpl.validatePoolVcpuStep(systemType, poolOffering(1, null), 1, 8L);
            }
        } finally {
            ConfigKey.init(null);
        }
    }

    private static final long MOVING_VM_ID = 4242L;

    private UserVmVO stoppedKvmVm(VirtualMachine.State state) {
        UserVmVO vm = mock(UserVmVO.class);
        lenient().when(vm.getId()).thenReturn(MOVING_VM_ID);
        lenient().when(vm.getUuid()).thenReturn("moving-vm");
        lenient().when(vm.getAccountId()).thenReturn(5L);
        lenient().when(vm.getDataCenterId()).thenReturn(1L);
        lenient().when(vm.getServiceOfferingId()).thenReturn(20L);
        lenient().when(vm.getTemplateId()).thenReturn(30L);
        lenient().when(vm.getState()).thenReturn(state);
        lenient().when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        AccountVO vmOwner = mock(AccountVO.class);
        lenient().when(vmOwner.getState()).thenReturn(Account.State.ENABLED);
        lenient().when(accountDao.findById(5L)).thenReturn(vmOwner);
        return vm;
    }

    private PlacementVerdict approvedMoveToHostB() {
        List<PlacementVerdict.MovedVolume> volumes = Arrays.asList(new PlacementVerdict.MovedVolume(201L, "root-uuid", "ROOT-4242", 10L << 30, 4L << 30),
                new PlacementVerdict.MovedVolume(202L, "data-uuid", "DATA-202", 50L << 30, 20L << 30));
        HostVO hostB = mock(HostVO.class);
        lenient().when(hostB.getId()).thenReturn(2L);
        lenient().when(hostB.getDataCenterId()).thenReturn(1L);
        lenient().when(hostB.getPodId()).thenReturn(3L);
        lenient().when(hostB.getClusterId()).thenReturn(4L);
        lenient().when(hostB.getName()).thenReturn("hostB");
        lenient().when(hostDao.findById(2L)).thenReturn(hostB);
        return PlacementVerdict.move(volumes, 300, true, "approval", 2L, 12L);
    }

    private StartVMCmd startCmd(boolean migrateVolumes, String token) {
        StartVMCmd cmd = mock(StartVMCmd.class);
        lenient().when(cmd.getId()).thenReturn(MOVING_VM_ID);
        lenient().when(cmd.isMigrateVolumes()).thenReturn(migrateVolumes);
        lenient().when(cmd.getPlacementToken()).thenReturn(token);
        lenient().when(cmd.getPodId()).thenReturn(null);
        lenient().when(cmd.getClusterId()).thenReturn(null);
        lenient().when(cmd.getHostId()).thenReturn(null);
        lenient().when(cmd.getBootIntoSetup()).thenReturn(null);
        return cmd;
    }

    @Test
    public void approvedStartRelocatesAsOwnQueueStepThenStartsPinned() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict move = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(move);
        doReturn(new Pair<>(vm, new HashMap<>())).when(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), isNull(),
                any(DataCenterDeployment.class), anyMap(), nullable(String.class), eq(false), eq(false));

        userVmManagerImpl.startVirtualMachine(startCmd(true, "approval"));

        ArgumentCaptor<PlacementRequest> request = ArgumentCaptor.forClass(PlacementRequest.class);
        ArgumentCaptor<DataCenterDeployment> plan = ArgumentCaptor.forClass(DataCenterDeployment.class);
        InOrder order = Mockito.inOrder(placementService, virtualMachineManager, userVmManagerImpl);
        order.verify(placementService).approvedMove(request.capture(), eq(true), eq("approval"));
        order.verify(virtualMachineManager).relocateStoppedVm("moving-vm", Arrays.asList(201L, 202L), 12L);
        order.verify(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), isNull(), plan.capture(), anyMap(), nullable(String.class),
                eq(false), eq(false));
        assertEquals(PlacementRequest.Kind.START, request.getValue().getKind());
        assertEquals(Long.valueOf(MOVING_VM_ID), request.getValue().getApprovalInstanceId());
        assertEquals("the start is pinned to the host the volumes moved to", Long.valueOf(2L), plan.getValue().getHostId());
        assertEquals(Long.valueOf(4L), plan.getValue().getClusterId());
    }

    @Test
    public void startWithoutMoveStartsAsBefore() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        when(placementService.approvedMove(any(PlacementRequest.class), eq(false), isNull())).thenReturn(null);
        doReturn(new Pair<>(vm, new HashMap<>())).when(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), isNull(), anyMap(),
                nullable(String.class), eq(false));

        userVmManagerImpl.startVirtualMachine(startCmd(false, null));

        verify(virtualMachineManager, never()).relocateStoppedVm(anyString(), anyList(), anyLong());
    }

    @Test
    public void relocateFailureLeavesVmStoppedVolumesUnchanged() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict approved = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);
        doThrow(new CloudRuntimeException("Host hostB does not have the capacity to start Instance moving-vm.")).when(virtualMachineManager)
                .relocateStoppedVm("moving-vm", Arrays.asList(201L, 202L), 12L);

        CloudRuntimeException e = assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.startVirtualMachine(startCmd(true, "approval")));

        assertTrue(e.getMessage(), e.getMessage().contains("failed, and nothing was moved"));
        assertFalse("a user is not told the hosts", e.getMessage().contains("hostB"));
        verify(userVmManagerImpl, never()).startVirtualMachine(Mockito.anyLong(), any(), any(), any(), any(DataCenterDeployment.class), anyMap(), any(),
                Mockito.anyBoolean(), Mockito.anyBoolean());
    }

    @Test
    public void startFailureAfterRelocateLeavesVmStoppedOnDestination() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict approved = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);
        doThrow(new InsufficientServerCapacityException("Unable to create a deployment for VM instance", DataCenter.class, 1L)).when(userVmManagerImpl)
                .startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), isNull(), any(DataCenterDeployment.class), anyMap(), nullable(String.class), eq(false),
                        eq(false));

        InsufficientServerCapacityException e = assertThrows(InsufficientServerCapacityException.class,
                () -> userVmManagerImpl.startVirtualMachine(startCmd(true, "approval")));

        assertTrue(e.getMessage(), e.getMessage().contains("were moved to another host and are kept there, but the Instance did not start"));
        assertTrue(e.getMessage(), e.getMessage().contains("Unable to create a deployment"));
        verify(virtualMachineManager, times(1)).relocateStoppedVm("moving-vm", Arrays.asList(201L, 202L), 12L);
        verifyNoMoreInteractions(virtualMachineManager);
    }

    private DeployVMCmd deployFromVolumeCmd() {
        DeployVMCmd cmd = mock(DeployVMCmd.class);
        lenient().when(cmd.getEntityId()).thenReturn(MOVING_VM_ID);
        lenient().when(cmd.getStartVm()).thenReturn(true);
        lenient().when(cmd.getVolumeId()).thenReturn(201L);
        lenient().when(cmd.isMigrateVolumes()).thenReturn(true);
        lenient().when(cmd.getPlacementToken()).thenReturn("approval");
        lenient().when(cmd.getDataDiskTemplateToDiskOfferingMap()).thenReturn(new HashMap<>());
        lenient().when(cmd.getHostId()).thenReturn(null);
        lenient().when(cmd.getBootIntoSetup()).thenReturn(null);
        return cmd;
    }

    @Test
    public void deployFromVolumeWithTokenRelocatesThenDeploys() throws Exception {
        UserVmVO stopped = stoppedKvmVm(VirtualMachine.State.Stopped);
        UserVmVO running = stoppedKvmVm(VirtualMachine.State.Running);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(stopped, running);
        PlacementVerdict approved = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);
        doReturn(new Pair<>(running, new HashMap<>())).when(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), isNull(),
                any(DataCenterDeployment.class), anyMap(), nullable(String.class), eq(false), eq(false));
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(30L)).thenReturn(template);

        userVmManagerImpl.startVirtualMachine(deployFromVolumeCmd());

        ArgumentCaptor<PlacementRequest> request = ArgumentCaptor.forClass(PlacementRequest.class);
        InOrder order = Mockito.inOrder(placementService, virtualMachineManager, userVmManagerImpl);
        order.verify(placementService).approvedMove(request.capture(), eq(true), eq("approval"));
        order.verify(virtualMachineManager).relocateStoppedVm("moving-vm", Arrays.asList(201L, 202L), 12L);
        order.verify(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), isNull(), any(DataCenterDeployment.class), anyMap(),
                nullable(String.class), eq(false), eq(false));
        assertNull("the move was approved before the Instance existed", request.getValue().getApprovalInstanceId());
        verify(volumeDaoMock, never()).detachVolume(Mockito.anyLong());
        verify(volumeOrchestrationService, never()).detachVolumeOfFailedDeployment(anyLong(), anyLong());
    }

    @Test
    public void failedDeployFromVolumeKeepsTheVolumeAndExpungesTheOthers() throws Exception {
        UserVmVO stopped = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(stopped);
        PlacementVerdict verdict = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval")))
                .thenThrow(new VolumeMoveRequiredException("The approved move has expired", 1L, verdict));
        VolumeVO kept = mock(VolumeVO.class);
        lenient().when(kept.getId()).thenReturn(201L);
        lenient().when(kept.getState()).thenReturn(Volume.State.Ready);
        VolumeVO data = mock(VolumeVO.class);
        lenient().when(data.getId()).thenReturn(203L);
        lenient().when(data.getState()).thenReturn(Volume.State.Allocated);
        when(volumeDaoMock.findUsableVolumesForInstance(MOVING_VM_ID)).thenReturn(Arrays.asList(kept, data));

        assertThrows(VolumeMoveRequiredException.class, () -> userVmManagerImpl.startVirtualMachine(deployFromVolumeCmd()));

        InOrder order = Mockito.inOrder(volumeOrchestrationService, virtualMachineManager);
        order.verify(volumeOrchestrationService).detachVolumeOfFailedDeployment(MOVING_VM_ID, 201L);
        order.verify(virtualMachineManager).stateTransitTo(stopped, VirtualMachine.Event.OperationFailedToError, null);
        verify(volumeOrchestrationService, never()).expungeVolumeOfFailedDeployment(kept);
        verify(volumeOrchestrationService).expungeVolumeOfFailedDeployment(data);
        verify(volumeOrchestrationService, never()).destroyVolume(any());
        verify(virtualMachineManager, never()).relocateStoppedVm(anyString(), anyList(), anyLong());
    }

    @Test
    public void aVolumeOfAFailedDeploymentThatCannotBeExpungedNeitherHidesTheDeployErrorNorStopsTheCleanup() throws Exception {
        UserVmVO stopped = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(stopped);
        PlacementVerdict verdict = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval")))
                .thenThrow(new VolumeMoveRequiredException("The approved move has expired", 1L, verdict));
        VolumeVO kept = mock(VolumeVO.class);
        lenient().when(kept.getId()).thenReturn(201L);
        VolumeVO stuck = mock(VolumeVO.class);
        lenient().when(stuck.getId()).thenReturn(203L);
        VolumeVO data = mock(VolumeVO.class);
        lenient().when(data.getId()).thenReturn(204L);
        when(volumeDaoMock.findUsableVolumesForInstance(MOVING_VM_ID)).thenReturn(Arrays.asList(kept, stuck, data));
        doThrow(new CloudRuntimeException("the storage is unavailable")).when(volumeOrchestrationService).expungeVolumeOfFailedDeployment(stuck);

        VolumeMoveRequiredException e = assertThrows(VolumeMoveRequiredException.class, () -> userVmManagerImpl.startVirtualMachine(deployFromVolumeCmd()));

        assertTrue(e.getMessage(), e.getMessage().contains("expired"));
        verify(volumeOrchestrationService).expungeVolumeOfFailedDeployment(data);
        verify(volumeOrchestrationService, never()).expungeVolumeOfFailedDeployment(kept);
        verify(alertManager).sendAlert(eq(AlertManager.AlertType.ALERT_TYPE_USERVM), anyLong(), any(), eq("Failed to deploy Instance [ID: moving-vm]"),
                anyString());
    }

    @Test
    public void aFailedDeploymentWhoseVolumeCouldNotBeDetachedLeavesTheInstanceOutOfError() throws Exception {
        UserVmVO stopped = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(stopped);
        PlacementVerdict verdict = approvedMoveToHostB();
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval")))
                .thenThrow(new VolumeMoveRequiredException("The approved move has expired", 1L, verdict));
        doThrow(new CloudRuntimeException("the database is unavailable")).when(volumeOrchestrationService).detachVolumeOfFailedDeployment(MOVING_VM_ID, 201L);

        VolumeMoveRequiredException e = assertThrows(VolumeMoveRequiredException.class, () -> userVmManagerImpl.startVirtualMachine(deployFromVolumeCmd()));

        assertTrue(e.getMessage(), e.getMessage().contains("expired"));
        verify(virtualMachineManager, never()).stateTransitTo(any(), eq(VirtualMachine.Event.OperationFailedToError), any());
        verify(volumeOrchestrationService, never()).destroyVolume(any());
        verify(volumeOrchestrationService, never()).expungeVolumeOfFailedDeployment(any());
        verify(alertManager).sendAlert(eq(AlertManager.AlertType.ALERT_TYPE_USERVM), eq(1L), any(), eq("Failed to deploy Instance [ID: moving-vm]"),
                Mockito.argThat(body -> body.contains("volume [201]") && !body.contains("host")));
    }

    @Test
    public void startRefusesItsOwnParametersBeforeAnyVolumeMoves() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict approved = approvedMoveToHostB();
        lenient().when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);
        StartVMCmd cmd = startCmd(true, "approval");
        when(cmd.getBootIntoSetup()).thenReturn(true);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.startVirtualMachine(cmd));

        assertTrue(e.getMessage(), e.getMessage().contains(ApiConstants.BOOT_INTO_SETUP));
        verify(placementService, never()).approvedMove(any(), Mockito.anyBoolean(), any());
        verify(virtualMachineManager, never()).relocateStoppedVm(anyString(), anyList(), anyLong());
    }

    @Test
    public void startRefusesTheOwnersRunningLimitsBeforeAnyVolumeMoves() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict approved = approvedMoveToHostB();
        lenient().when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        when(offering.getCpu()).thenReturn(4);
        lenient().when(offering.getRamSize()).thenReturn(8192);
        when(_serviceOfferingDao.findById(MOVING_VM_ID, 20L)).thenReturn(offering);
        AccountVO owner = accountDao.findById(5L);
        doThrow(new ResourceAllocationException("Maximum number of resources of type 'cpu' for account has been exceeded.", Resource.ResourceType.cpu))
                .when(resourceLimitMgr).checkResourceLimitWithTag(owner, Resource.ResourceType.cpu, null, 4L);
        updateDefaultConfigValue(VirtualMachineManager.ResourceCountRunningVMsonly, true, false);

        assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.startVirtualMachine(startCmd(true, "approval")));

        verify(placementService, never()).approvedMove(any(), Mockito.anyBoolean(), any());
        verify(virtualMachineManager, never()).relocateStoppedVm(anyString(), anyList(), anyLong());
    }

    @Test
    public void startRefusedWhenOverGpuQuotaAfterExpiry() throws Exception {
        assertEquals("an admin starts another account's Instance", Account.Type.ADMIN, CallContext.current().getCallingAccount().getType());
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict approved = approvedMoveToHostB();
        lenient().when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findById(MOVING_VM_ID, 20L)).thenReturn(offering);
        AccountVO owner = accountDao.findById(5L);
        doThrow(new ResourceAllocationException("quota expired or insufficient: the gpu count for tag a100-40g of account student is 1, above its limit of 0",
                Resource.ResourceType.gpu)).when(resourceLimitMgr).checkWithinQuota(eq(owner), eq(offering), nullable(VirtualMachineTemplate.class));

        ResourceAllocationException e = assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.startVirtualMachine(startCmd(true, "approval")));

        assertTrue(e.getMessage(), e.getMessage().startsWith("quota expired or insufficient"));
        verify(placementService, never()).approvedMove(any(), Mockito.anyBoolean(), any());
        verify(virtualMachineManager, never()).relocateStoppedVm(anyString(), anyList(), anyLong());
    }

    @Test
    public void ownerStartOfAStoppedInstanceIsRefusedWhileOverQuota() throws Exception {
        Account ownerCaller = mock(Account.class);
        lenient().when(ownerCaller.getId()).thenReturn(5L);
        lenient().when(ownerCaller.getType()).thenReturn(Account.Type.NORMAL);
        CallContext.register(callerUser, ownerCaller);
        try {
            UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
            when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
            doThrow(new ResourceAllocationException("quota expired or insufficient", Resource.ResourceType.cpu)).when(resourceLimitMgr)
                    .checkWithinQuota(any(), any(), any());

            assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.startVirtualMachine(startCmd(false, null)));

            verify(placementService, never()).approvedMove(any(), Mockito.anyBoolean(), any());
        } finally {
            CallContext.unregister();
        }
    }

    @Test
    public void forcedRebootOfARunningInstanceOverQuotaRestartsIt() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Running);
        doReturn(vm).when(userVmManagerImpl).stopVirtualMachine(MOVING_VM_ID, false);
        lenient().doThrow(new ResourceAllocationException("quota expired or insufficient", Resource.ResourceType.gpu)).when(resourceLimitMgr)
                .checkWithinQuota(any(), any(), any());
        doReturn(new Pair<>(vm, new HashMap<>())).when(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), eq(7L), isNull(), anyMap(),
                isNull(), eq(false), eq(false), eq(false));

        assertEquals("a reboot releases nothing: the Instance runs again", vm, userVmManagerImpl.forceRebootVirtualMachine(vm, 7L, false));

        verify(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), eq(7L), isNull(), anyMap(), isNull(), eq(false), eq(false), eq(false));
    }

    @Test
    public void onlyTheRestartOfAForcedRebootSkipsTheQuotaCheck() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        doThrow(new ResourceAllocationException("quota expired or insufficient", Resource.ResourceType.cpu)).when(resourceLimitMgr)
                .checkWithinQuota(any(), any(), any());

        try {
            userVmManagerImpl.startVirtualMachine(MOVING_VM_ID, null, null, 7L, null, new HashMap<>(), null, false, false, false);
        } catch (ResourceAllocationException e) {
            fail("the restart of a forced reboot is not refused by the owner's quota: " + e.getMessage());
        } catch (Exception e) {
            // the start goes on past the quota into steps this test does not set up
        }
        verify(resourceLimitMgr, never()).checkWithinQuota(any(), any(), any());

        assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.startVirtualMachine(MOVING_VM_ID, null, null, 7L, null, new HashMap<>(), null,
                false, false, true));
    }

    @Test
    public void haAndReinstallRestartsNeverConsultTheQuota() throws Exception {
        lenient().doThrow(new ResourceAllocationException("quota expired or insufficient", Resource.ResourceType.cpu)).when(resourceLimitMgr)
                .checkWithinQuota(any(), any(), any());
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);

        userVmManagerImpl.startVirtualMachineForHA(vm, new HashMap<>(), null);
        verify(virtualMachineManager).advanceStart(eq("moving-vm"), anyMap(), nullable(DeploymentPlanner.class));

        RestoreVMCmd cmd = mock(RestoreVMCmd.class);
        when(cmd.getVmId()).thenReturn(vmId);
        when(cmd.getTemplateId()).thenReturn(null);
        when(cmd.getRootDiskOfferingId()).thenReturn(null);
        when(cmd.getDetails()).thenReturn(rootDiskSizeGiB("10"));
        rootVolumeOfTemplate(templateId);
        lenient().when(userVmVoMock.getDomainId()).thenReturn(1L);
        doReturn(false).when(userVmManagerImpl).isVMPartOfAnyCKSCluster(userVmVoMock);
        VMTemplateVO template = templateOfSize(2L * GiB_TO_BYTES);
        when(templateDao.findById(templateId)).thenReturn(template);
        userVmManagerImpl.restoreVM(cmd);
        verify(virtualMachineManager).restoreVirtualMachine(anyLong(), isNull(), isNull(), eq(false), any());

        verify(resourceLimitMgr, never()).checkWithinQuota(any(), any(), any());
    }

    @Test
    public void everyStartIsRefusedWhileTheOwnerIsOverQuota() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findById(MOVING_VM_ID, 20L)).thenReturn(offering);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(templateDao.findByIdIncludingRemoved(30L)).thenReturn(template);
        AccountVO owner = accountDao.findById(5L);
        doThrow(new ResourceAllocationException("quota expired or insufficient", Resource.ResourceType.cpu)).when(resourceLimitMgr)
                .checkWithinQuota(owner, offering, template);

        assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.startVirtualMachine(MOVING_VM_ID, null, null, null, null, new HashMap<>(), null,
                false, false));

        verifyNoInteractions(virtualMachineManager);
    }

    @Test
    public void deploymentFromVolumeMovesOnlyWhenPlanningPlacesIt() {
        assertTrue(UserVmManagerImpl.startsFromVolumeByPlacement(201L, true, null, null, null));
        assertFalse("no volume", UserVmManagerImpl.startsFromVolumeByPlacement(null, true, null, null, null));
        assertFalse("not started", UserVmManagerImpl.startsFromVolumeByPlacement(201L, false, null, null, null));
        assertFalse("a given pod", UserVmManagerImpl.startsFromVolumeByPlacement(201L, true, 3L, null, null));
        assertFalse("a given cluster", UserVmManagerImpl.startsFromVolumeByPlacement(201L, true, null, 4L, null));
        assertFalse("a given host", UserVmManagerImpl.startsFromVolumeByPlacement(201L, true, null, null, 2L));
    }

    @Test
    public void deploymentFromVolumeOnAGivenPodStartsWithoutPlacement() throws Exception {
        UserVmVO stopped = stoppedKvmVm(VirtualMachine.State.Stopped);
        UserVmVO running = stoppedKvmVm(VirtualMachine.State.Running);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(stopped, running);
        DeployVMCmdByAdmin cmd = mock(DeployVMCmdByAdmin.class);
        when(cmd.getEntityId()).thenReturn(MOVING_VM_ID);
        when(cmd.getStartVm()).thenReturn(true);
        when(cmd.getVolumeId()).thenReturn(201L);
        when(cmd.getPodId()).thenReturn(3L);
        when(cmd.getClusterId()).thenReturn(null);
        when(cmd.getHostId()).thenReturn(null);
        when(cmd.getBootIntoSetup()).thenReturn(null);
        when(cmd.getDataDiskTemplateToDiskOfferingMap()).thenReturn(new HashMap<>());
        doReturn(new Pair<>(running, new HashMap<>())).when(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), eq(3L), isNull(), isNull(), anyMap(),
                nullable(String.class), eq(false));
        when(templateDao.findByIdIncludingRemoved(30L)).thenReturn(mock(VMTemplateVO.class));

        userVmManagerImpl.startVirtualMachine(cmd);

        verify(placementService, never()).approvedMove(any(), Mockito.anyBoolean(), any());
    }

    @Test
    public void approvedMoveToAHostThatIsGoneMovesNothing() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        PlacementVerdict approved = approvedMoveToHostB();
        when(hostDao.findById(2L)).thenReturn(null);
        when(placementService.approvedMove(any(PlacementRequest.class), eq(true), eq("approval"))).thenReturn(approved);

        CloudRuntimeException e = assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.startVirtualMachine(startCmd(true, "approval")));

        assertTrue(e.getMessage(), e.getMessage().contains("nothing was moved"));
        verify(virtualMachineManager, never()).relocateStoppedVm(anyString(), anyList(), anyLong());
    }

    private static final long KEEP_VM_ID = 5151L;
    private static final long KEEP_ROOT_ID = 5152L;
    private static final long KEEP_DOMAIN_ID = 7L;

    private UserVmVO vmToDestroy(VirtualMachine.State state) throws Exception {
        UserVmVO vm = mock(UserVmVO.class);
        lenient().when(vm.getId()).thenReturn(KEEP_VM_ID);
        lenient().when(vm.getUuid()).thenReturn("keep-vm");
        lenient().when(vm.getState()).thenReturn(state);
        lenient().when(vm.getUserVmType()).thenReturn("User");
        lenient().when(vm.getDomainId()).thenReturn(KEEP_DOMAIN_ID);
        lenient().when(vm.getAccountId()).thenReturn(5L);
        lenient().when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(vm.getServiceOfferingId()).thenReturn(20L);
        lenient().when(userVmDao.findById(KEEP_VM_ID)).thenReturn(vm);
        lenient().doReturn(vm).when(userVmManagerImpl).stopVirtualMachine(anyLong(), anyBoolean());
        lenient().doReturn(vm).when(userVmManagerImpl).destroyVm(eq(KEEP_VM_ID), anyBoolean());
        lenient().doReturn(true).when(userVmManagerImpl).expunge(vm);
        return vm;
    }

    /** The detach answers with what the volume DAO does to a detached ROOT volume. */
    private VolumeVO rootToKeep() {
        VolumeVO root = new VolumeVO(Volume.Type.ROOT, "ROOT-5151", 1L, KEEP_DOMAIN_ID, 5L, 40L, Storage.ProvisioningType.THIN, 20L * GiB_TO_BYTES,
                null, null, null);
        ReflectionTestUtils.setField(root, "id", KEEP_ROOT_ID);
        root.setInstanceId(KEEP_VM_ID);
        root.setDeviceId(0L);
        root.setState(Volume.State.Ready);
        root.setTemplateId(30L);
        root.setPoolId(12L);
        lenient().when(volumeDaoMock.getInstanceRootVolume(KEEP_VM_ID)).thenReturn(root);
        lenient().when(volumeDaoMock.findById(KEEP_ROOT_ID)).thenReturn(root);
        lenient().doAnswer(invocation -> {
            root.setInstanceId(null);
            root.setDeviceId(null);
            root.setVolumeType(Volume.Type.DATADISK);
            return root;
        }).when(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
        return root;
    }

    private DestroyVMCmd destroyCmd(Boolean keepRootVolume) {
        DestroyVMCmd cmd = mock(DestroyVMCmd.class);
        lenient().when(cmd.getId()).thenReturn(KEEP_VM_ID);
        lenient().when(cmd.getExpunge()).thenReturn(false);
        lenient().when(cmd.getKeepRootVolume()).thenReturn(keepRootVolume);
        return cmd;
    }

    private UserVm destroyAsTheApiDoes(DestroyVMCmd cmd) throws Exception {
        CallContext callContext = mock(CallContext.class);
        lenient().when(callContext.getCallingAccount()).thenReturn(callerAccount);
        try (MockedStatic<CallContext> mockedCallContext = mockStatic(CallContext.class);
             MockedStatic<UsageEventUtils> ignored = mockStatic(UsageEventUtils.class)) {
            mockedCallContext.when(CallContext::current).thenReturn(callContext);
            mockedCallContext.when(() -> CallContext.register(callContext, ApiCommandResourceType.Volume)).thenReturn(callContext);
            return userVmManagerImpl.destroyVm(cmd, true);
        }
    }

    @Test
    public void destroyKeepsRootAsStandaloneVolumeByDefault() throws Exception {
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();
        VolumeVO data = mock(VolumeVO.class);
        lenient().when(data.getId()).thenReturn(5153L);
        lenient().when(data.getInstanceId()).thenReturn(KEEP_VM_ID);
        when(volumeDaoMock.findByInstanceAndType(KEEP_VM_ID, Volume.Type.DATADISK)).thenReturn(List.of(data));

        UserVm result = destroyAsTheApiDoes(destroyCmd(null));

        assertEquals(vm, result);
        InOrder order = Mockito.inOrder(userVmManagerImpl, volumeApiService, backupManager);
        order.verify(volumeApiService).checkRootVolumeDetachSupported(root, vm);
        order.verify(userVmManagerImpl).stopVirtualMachine(KEEP_VM_ID, false);
        order.verify(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
        order.verify(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, 5153L);
        order.verify(backupManager).checkAndRemoveBackupOfferingBeforeExpunge(vm);
        order.verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
        order.verify(userVmManagerImpl).expunge(vm);
        verify(userVmManagerImpl, never()).checkExpungeVmPermission(any(), any());
        verify(volumeApiService, never()).destroyVolume(eq(KEEP_ROOT_ID), any(), anyBoolean(), anyBoolean(), any());

        when(volumeDataFactory.getVolume(KEEP_ROOT_ID)).thenReturn(volumeInfo);
        when(volumeInfo.getDataStore()).thenReturn(primaryDataStore);
        when(primaryDataStore.getScope()).thenReturn(scopeMock);
        when(scopeMock.getScopeType()).thenReturn(ScopeType.HOST);
        when(volumeInfo.getTemplateId()).thenAnswer(invocation -> root.getTemplateId());
        when(volumeInfo.getInstanceId()).thenAnswer(invocation -> root.getInstanceId());
        assertEquals("an Instance is deployed from the kept root", volumeInfo, userVmManagerImpl.getVolume(KEEP_ROOT_ID, null, false));
    }

    @Test
    public void destroyWithKeepFalseUsesStockPath() throws Exception {
        destroyKeepsTheRecycleBin();
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();

        destroyAsTheApiDoes(destroyCmd(false));

        verify(userVmManagerImpl).stopVirtualMachine(KEEP_VM_ID, false);
        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, false);
        verify(userVmManagerImpl, never()).expunge(vm);
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
        verify(volumeApiService, never()).checkRootVolumeDetachSupported(any(), any());
        assertEquals("the root stays with the destroyed Instance", Long.valueOf(KEEP_VM_ID), root.getInstanceId());
    }

    @Test
    public void keepRootRefusedWithVmSnapshots() throws Exception {
        vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();
        when(vmSnapshotDaoMock.findByVm(KEEP_VM_ID)).thenReturn(List.of(mock(VMSnapshotVO.class)));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(null)));

        assertTrue(e.getMessage(), e.getMessage().contains("Instance Snapshots"));
        assertTrue(e.getMessage(), e.getMessage().contains(ApiConstants.KEEP_ROOT_VOLUME + "=false"));
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(anyLong(), anyLong());
        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
    }

    @Test
    public void keepRootRefusedForAnInstanceBetweenStates() throws Exception {
        vmToDestroy(VirtualMachine.State.Migrating);
        rootToKeep();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(true)));

        assertTrue(e.getMessage(), e.getMessage().contains("Migrating"));
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
    }

    @Test
    public void anInstanceWithoutDataInItsRootIsDestroyedWithItsRoot() throws Exception {
        destroyKeepsTheRecycleBin();
        UserVmVO failed = vmToDestroy(VirtualMachine.State.Error);
        VolumeVO root = rootToKeep();

        destroyAsTheApiDoes(destroyCmd(null));

        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, false);
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);

        when(failed.getState()).thenReturn(VirtualMachine.State.Stopped);
        root.setState(Volume.State.Allocated);
        destroyAsTheApiDoes(destroyCmd(null));

        verify(userVmManagerImpl, times(2)).destroyVm(KEEP_VM_ID, false);
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
        verify(userVmManagerImpl, never()).expunge(failed);
    }

    @Test
    public void aRootThatStaysAttachedIsNeverExpungedWithTheInstance() throws Exception {
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();
        doReturn(null).when(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);

        CloudRuntimeException e = assertThrows(CloudRuntimeException.class, () -> destroyAsTheApiDoes(destroyCmd(true)));

        assertTrue(e.getMessage(), e.getMessage().contains(root.getUuid()));
        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
        verify(userVmManagerImpl, never()).expunge(vm);
        verify(backupManager, never()).checkAndRemoveBackupOfferingBeforeExpunge(any());
    }

    @Test
    public void keptRootStaysInPrimaryStorageCount() throws Exception {
        ConfigDepotImpl depot = mock(ConfigDepotImpl.class);
        lenient().when(depot.getConfigStringValue(UserVmManager.DestroyRootVolumeOnVmDestruction.key(), ConfigKey.Scope.Domain, KEEP_DOMAIN_ID)).thenReturn("true");
        ConfigKey.init(depot);
        try {
            VolumeService engineVolumeService = mock(VolumeService.class);
            ReflectionTestUtils.setField(userVmManagerImpl, "_volService", engineVolumeService);
            UserVmVO vm = vmToDestroy(VirtualMachine.State.Stopped);
            VolumeVO root = rootToKeep();

            destroyAsTheApiDoes(destroyCmd(true));

            verify(engineVolumeService, never()).destroyVolume(anyLong());
            verify(volumeApiService, never()).destroyVolume(eq(KEEP_ROOT_ID), any(), anyBoolean(), anyBoolean(), any());
            verify(volumeOrchestrationService, never()).destroyVolume(root);
            verify(resourceLimitMgr, never()).decrementVolumeResourceCount(anyLong(), any(), any(), any(), any());
            verify(resourceLimitMgr, never()).decrementVolumePrimaryStorageResourceCount(anyLong(), any(), any(), any());
            InOrder order = Mockito.inOrder(volumeApiService, userVmManagerImpl);
            order.verify(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
            order.verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
            order.verify(userVmManagerImpl).expunge(vm);
        } finally {
            ConfigKey.init(null);
        }
    }

    @Test
    public void keepingTheRootOfAnInstanceAlreadyDestroyedIsRefused() throws Exception {
        destroyKeepsTheRecycleBin();
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Destroyed);
        rootToKeep();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(true)));

        assertTrue(e.getMessage(), e.getMessage().contains("already destroyed"));
        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
        verify(userVmManagerImpl, never()).expunge(vm);
        assertEquals("without asking, a destroyed Instance stays as it is", vm, destroyAsTheApiDoes(destroyCmd(null)));
    }

    @Test
    public void aRootThatCannotBeDetachedGoesWithTheInstanceUnlessKeepingWasAsked() throws Exception {
        destroyKeepsTheRecycleBin();
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();
        doThrow(new InvalidParameterValueException("Root volume detach is not supported for hypervisor type Hyperv")).when(volumeApiService)
                .checkRootVolumeDetachSupported(any(), any());

        destroyAsTheApiDoes(destroyCmd(null));

        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, false);
        verify(userVmManagerImpl, never()).expunge(vm);
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(true)));

        assertTrue(e.getMessage(), e.getMessage().contains("Hyperv"));
        assertTrue(e.getMessage(), e.getMessage().contains(ApiConstants.KEEP_ROOT_VOLUME + "=false"));
        verify(userVmManagerImpl, times(1)).stopVirtualMachine(anyLong(), anyBoolean());
    }

    @Test
    public void anInstanceWithoutARootIsExpungedWhenItsRootIsKept() throws Exception {
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Stopped);
        lenient().when(volumeDaoMock.getInstanceRootVolume(KEEP_VM_ID)).thenReturn(null);

        destroyAsTheApiDoes(destroyCmd(null));

        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
        verify(userVmManagerImpl).expunge(vm);
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(anyLong(), anyLong());
    }

    @Test
    public void backupsBlockKeepingTheRootBeforeAnythingChanges() throws Exception {
        destroyKeepsTheRecycleBin();
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();
        lenient().when(vm.getBackupOfferingId()).thenReturn(9L);
        lenient().when(vm.getDataCenterId()).thenReturn(zoneId);
        when(backupDao.listByVmIdAndOffering(zoneId, KEEP_VM_ID, 9L)).thenReturn(List.of(mock(Backup.class)));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(null)));

        assertTrue(e.getMessage(), e.getMessage().startsWith("Unable to keep the ROOT volume of Instance "));
        assertTrue(e.getMessage(), e.getMessage().contains(ApiConstants.KEEP_ROOT_VOLUME + "=false"));
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
        verify(backupManager, never()).checkAndRemoveBackupOfferingBeforeExpunge(any());
    }

    @Test
    public void backupsBlockExpungingAnInstanceWithoutARoot() throws Exception {
        destroyKeepsTheRecycleBin();
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Stopped);
        lenient().when(volumeDaoMock.getInstanceRootVolume(KEEP_VM_ID)).thenReturn(null);
        lenient().when(vm.getBackupOfferingId()).thenReturn(9L);
        lenient().when(vm.getDataCenterId()).thenReturn(zoneId);
        when(backupDao.listByVmIdAndOffering(zoneId, KEEP_VM_ID, 9L)).thenReturn(List.of(mock(Backup.class)));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(null)));

        assertTrue(e.getMessage(), e.getMessage().startsWith("Unable to expunge Instance "));
        assertTrue(e.getMessage(), e.getMessage().contains(ApiConstants.KEEP_ROOT_VOLUME + "=false"));
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
    }

    @Test
    public void keepRootDefaultFollowsDestroyRootSetting() throws Exception {
        destroyKeepsTheRecycleBin();
        ConfigDepotImpl depot = mock(ConfigDepotImpl.class);
        lenient().when(depot.getConfigStringValue(UserVmManager.DestroyRootVolumeOnVmDestruction.key(), ConfigKey.Scope.Domain, KEEP_DOMAIN_ID)).thenReturn("true");
        ConfigKey.init(depot);
        try {
            assertFalse(UserVmManager.keepRootVolumeByDefault(KEEP_DOMAIN_ID));
            assertTrue(UserVmManager.keepRootVolumeByDefault(9L));
            VolumeService engineVolumeService = mock(VolumeService.class);
            ReflectionTestUtils.setField(userVmManagerImpl, "_volService", engineVolumeService);
            vmToDestroy(VirtualMachine.State.Running);
            VolumeVO root = rootToKeep();

            destroyAsTheApiDoes(destroyCmd(null));

            verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, false);
            verify(engineVolumeService).destroyVolume(KEEP_ROOT_ID);
            verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);

            destroyAsTheApiDoes(destroyCmd(true));

            verify(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
            verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
            verify(engineVolumeService, times(1)).destroyVolume(KEEP_ROOT_ID);
            assertNull(root.getInstanceId());
        } finally {
            ConfigKey.init(null);
        }
    }

    /** The recoverable Destroyed state until expunge.delay, as stock CloudStack has it. */
    private void destroyKeepsTheRecycleBin() {
        updateDefaultConfigValue(UserVmManager.ExpungeOnDestroy, false, false);
    }

    private void destroyCallerIs(Account.Type type) {
        lenient().when(callerAccount.getType()).thenReturn(type);
        lenient().when(callerAccount.getId()).thenReturn(type == Account.Type.ADMIN ? 2L : 5L);
        lenient().when(accountManager.isAdmin(anyLong())).thenReturn(type == Account.Type.ADMIN);
        lenient().when(accountManager.isRootAdmin(anyLong())).thenReturn(type == Account.Type.ADMIN);
    }

    private void destroyWithoutKeepingTheRootExpungesTheInstanceWithItsRoot() throws Exception {
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();

        destroyAsTheApiDoes(destroyCmd(false));

        InOrder order = Mockito.inOrder(userVmManagerImpl, backupManager);
        order.verify(backupManager).checkAndRemoveBackupOfferingBeforeExpunge(vm);
        order.verify(userVmManagerImpl).stopVirtualMachine(KEEP_VM_ID, false);
        order.verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
        order.verify(userVmManagerImpl).expunge(vm);
        verify(userVmManagerImpl, never()).destroyVm(KEEP_VM_ID, false);
        verify(userVmManagerImpl, never()).checkExpungeVmPermission(any(), any());
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
        assertEquals("the root is the Instance's when the Instance is expunged, which removes it", Long.valueOf(KEEP_VM_ID), root.getInstanceId());
    }

    @Test
    public void aUsersDestroyWithoutKeepingTheRootExpungesTheInstanceWithItsRootAtOnce() throws Exception {
        destroyCallerIs(Account.Type.NORMAL);
        destroyWithoutKeepingTheRootExpungesTheInstanceWithItsRoot();
    }

    @Test
    public void aRootAdminsDestroyWithoutKeepingTheRootExpungesTheInstanceWithItsRootAtOnce() throws Exception {
        destroyCallerIs(Account.Type.ADMIN);
        destroyWithoutKeepingTheRootExpungesTheInstanceWithItsRoot();
    }

    @Test
    public void anInstanceWhoseRootCannotBeKeptIsExpungedWithItsRoot() throws Exception {
        UserVmVO failed = vmToDestroy(VirtualMachine.State.Error);
        rootToKeep();

        destroyAsTheApiDoes(destroyCmd(null));

        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
        verify(userVmManagerImpl).expunge(failed);
        verify(volumeApiService, never()).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
    }

    @Test
    public void anInstanceAlreadyDestroyedIsExpungedByAnotherDestroy() throws Exception {
        UserVmVO destroyed = vmToDestroy(VirtualMachine.State.Destroyed);
        rootToKeep();

        destroyAsTheApiDoes(destroyCmd(null));

        verify(userVmManagerImpl).expunge(destroyed);
    }

    private DestroyVMCmd destroyCmdAskingToExpunge(Boolean keepRootVolume) {
        DestroyVMCmd cmd = destroyCmd(keepRootVolume);
        when(cmd.getExpunge()).thenReturn(true);
        AsyncJobVO job = mock(AsyncJobVO.class);
        lenient().when(job.getCmdInfo()).thenReturn("{}");
        lenient().when(cmd.getJob()).thenReturn(job);
        return cmd;
    }

    @Test
    public void expungeAskedByAUserWithoutThePermissionToExpungeIsAccepted() throws Exception {
        destroyCallerIs(Account.Type.NORMAL);
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();

        destroyAsTheApiDoes(destroyCmdAskingToExpunge(false));

        verify(userVmManagerImpl, never()).checkExpungeVmPermission(any(), any());
        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
        verify(userVmManagerImpl).expunge(vm);
    }

    @Test
    public void withTheRecycleBinExpungingStillNeedsThePermission() throws Exception {
        destroyKeepsTheRecycleBin();
        destroyCallerIs(Account.Type.NORMAL);
        vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();

        assertThrows(PermissionDeniedException.class, () -> destroyAsTheApiDoes(destroyCmdAskingToExpunge(false)));

        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
    }

    @Test
    public void theVolumesADestroyNamesAreExpungedWhetherTheRootIsKeptOrNot() throws Exception {
        for (Boolean keep : new Boolean[] {null, false}) {
            Mockito.clearInvocations(volumeApiService);
            vmToDestroy(VirtualMachine.State.Running);
            rootToKeep();
            VolumeVO data = new VolumeVO(Volume.Type.DATADISK, "data", 1L, KEEP_DOMAIN_ID, 5L, 40L, Storage.ProvisioningType.THIN, 20L * GiB_TO_BYTES,
                    null, null, null);
            ReflectionTestUtils.setField(data, "id", 5153L);
            data.setInstanceId(KEEP_VM_ID);
            data.setState(Volume.State.Ready);
            when(volumeDaoMock.findById(5153L)).thenReturn(data);
            DestroyVMCmd cmd = destroyCmd(keep);
            when(cmd.getVolumeIds()).thenReturn(List.of(5153L));

            destroyAsTheApiDoes(cmd);

            verify(volumeApiService).destroyVolume(eq(5153L), any(), eq(true), eq(false), any());
        }
    }

    @Test
    public void withTheRecycleBinADestroyLeavesTheVolumesItNamesDestroyed() throws Exception {
        destroyKeepsTheRecycleBin();
        vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();
        VolumeVO data = new VolumeVO(Volume.Type.DATADISK, "data", 1L, KEEP_DOMAIN_ID, 5L, 40L, Storage.ProvisioningType.THIN, 20L * GiB_TO_BYTES,
                null, null, null);
        ReflectionTestUtils.setField(data, "id", 5153L);
        data.setInstanceId(KEEP_VM_ID);
        when(volumeDaoMock.findById(5153L)).thenReturn(data);
        DestroyVMCmd cmd = destroyCmd(false);
        when(cmd.getVolumeIds()).thenReturn(List.of(5153L));

        destroyAsTheApiDoes(cmd);

        verify(volumeApiService).destroyVolume(eq(5153L), any(), eq(false), eq(false), any());
        verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, false);
    }

    @Test
    public void theDestroyALeaseExpirySubmitsExpungesTheInstance() throws Exception {
        ConfigDepotImpl depot = mock(ConfigDepotImpl.class);
        lenient().when(depot.getConfigStringValue(UserVmManager.DestroyRootVolumeOnVmDestruction.key(), ConfigKey.Scope.Domain, KEEP_DOMAIN_ID)).thenReturn("true");
        ConfigKey.init(depot);
        try {
            lenient().when(callerAccount.getId()).thenReturn(Account.ACCOUNT_ID_SYSTEM);
            VolumeService engineVolumeService = mock(VolumeService.class);
            ReflectionTestUtils.setField(userVmManagerImpl, "_volService", engineVolumeService);
            UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
            rootToKeep();
            DestroyVMCmd asTheLeaseSubmitsIt = new DestroyVMCmd();
            ReflectionTestUtils.setField(asTheLeaseSubmitsIt, "id", KEEP_VM_ID);

            destroyAsTheApiDoes(asTheLeaseSubmitsIt);

            verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
            verify(userVmManagerImpl).expunge(vm);
            verify(engineVolumeService, never()).destroyVolume(anyLong());
        } finally {
            ConfigKey.init(null);
        }
    }

    private UserVmVO vmWithBackupsToDestroy() throws Exception {
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();
        lenient().when(vm.getBackupOfferingId()).thenReturn(9L);
        lenient().when(vm.getDataCenterId()).thenReturn(zoneId);
        when(backupDao.listByVmIdAndOffering(zoneId, KEEP_VM_ID, 9L)).thenReturn(List.of(mock(Backup.class)));
        return vm;
    }

    @Test
    public void aDestroyOfAnInstanceWithBackupsIsRefusedBeforeAnythingChangesSayingWhatToDo() throws Exception {
        vmWithBackupsToDestroy();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(false)));

        assertEquals("Unable to expunge Instance keep-vm while it has backups; remove its backup offering first", e.getMessage());
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
        verify(backupManager, never()).checkAndRemoveBackupOfferingBeforeExpunge(any());
        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
    }

    @Test
    public void keepingTheRootOfAnInstanceWithBackupsIsRefusedWithoutSuggestingADestroyThatExpungesToo() throws Exception {
        vmWithBackupsToDestroy();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(null)));

        assertEquals("Unable to keep the ROOT volume of Instance keep-vm while it has backups; remove its backup offering first", e.getMessage());
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
    }

    @Test
    public void aDefaultKeepOfARootThatCannotBeDetachedIsRefusedRatherThanExpungingTheRoot() throws Exception {
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();
        doThrow(new InvalidParameterValueException("Root volume detach is not supported for volumes on managed storage")).when(volumeApiService)
                .checkRootVolumeDetachSupported(any(), any());

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(destroyCmd(null)));

        assertTrue(e.getMessage(), e.getMessage().contains("managed storage"));
        assertTrue(e.getMessage(), e.getMessage().contains(ApiConstants.KEEP_ROOT_VOLUME + "=false"));
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
        verify(userVmManagerImpl, never()).expunge(vm);
        assertEquals(Long.valueOf(KEEP_VM_ID), root.getInstanceId());
    }

    private VolumeVO dataVolumeOfTheInstanceToDestroy() {
        VolumeVO data = new VolumeVO(Volume.Type.DATADISK, "data", 1L, KEEP_DOMAIN_ID, 5L, 40L, Storage.ProvisioningType.THIN, 20L * GiB_TO_BYTES,
                null, null, null);
        ReflectionTestUtils.setField(data, "id", 5153L);
        data.setInstanceId(KEEP_VM_ID);
        data.setState(Volume.State.Ready);
        when(volumeDaoMock.findById(5153L)).thenReturn(data);
        return data;
    }

    @Test
    public void aVolumeTheDestroyNamesThatCannotBeDestroyedIsRefusedBeforeAnythingChanges() throws Exception {
        vmToDestroy(VirtualMachine.State.Running);
        rootToKeep();
        VolumeVO data = dataVolumeOfTheInstanceToDestroy();
        DestroyVMCmd cmd = destroyCmd(false);
        when(cmd.getVolumeIds()).thenReturn(List.of(5153L));
        doThrow(new InvalidParameterValueException("There are snapshot operations in progress on the volume, unable to delete it")).when(volumeApiService)
                .validateDestroyVolumeWithInstance(eq(data), any(), eq(true));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> destroyAsTheApiDoes(cmd));

        assertTrue(e.getMessage(), e.getMessage().contains("snapshot operations in progress"));
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
        verify(userVmManagerImpl, never()).destroyVm(eq(KEEP_VM_ID), anyBoolean());
        verify(volumeApiService, never()).destroyVolume(anyLong(), any(), anyBoolean(), anyBoolean(), any());
    }

    @Test
    public void theRootVolumeIsNoVolumeTheDestroyNames() throws Exception {
        vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();
        for (Boolean keep : new Boolean[] {null, false, true}) {
            DestroyVMCmd cmd = destroyCmd(keep);
            when(cmd.getVolumeIds()).thenReturn(List.of(KEEP_ROOT_ID));

            InvalidParameterValueException e = assertThrows(String.valueOf(keep), InvalidParameterValueException.class, () -> destroyAsTheApiDoes(cmd));

            assertTrue(e.getMessage(), e.getMessage().contains("not DATADISK"));
        }
        verify(userVmManagerImpl, never()).stopVirtualMachine(anyLong(), anyBoolean());
        verify(volumeApiService, never()).destroyVolume(anyLong(), any(), anyBoolean(), anyBoolean(), any());
        assertEquals(Long.valueOf(KEEP_VM_ID), root.getInstanceId());
    }

    @Test
    public void theDestroyALeaseExpirySubmitsKeepsTheRootAndExpungesTheInstanceByDefault() throws Exception {
        lenient().when(callerAccount.getId()).thenReturn(Account.ACCOUNT_ID_SYSTEM);
        UserVmVO vm = vmToDestroy(VirtualMachine.State.Running);
        VolumeVO root = rootToKeep();
        DestroyVMCmd asTheLeaseSubmitsIt = new DestroyVMCmd();
        ReflectionTestUtils.setField(asTheLeaseSubmitsIt, "id", KEEP_VM_ID);

        destroyAsTheApiDoes(asTheLeaseSubmitsIt);

        InOrder order = Mockito.inOrder(volumeApiService, userVmManagerImpl);
        order.verify(volumeApiService).detachVolumeViaDestroyVM(KEEP_VM_ID, KEEP_ROOT_ID);
        order.verify(userVmManagerImpl).destroyVm(KEEP_VM_ID, true);
        order.verify(userVmManagerImpl).expunge(vm);
        assertNull("the root is kept as a volume of the owner", root.getInstanceId());
        verify(volumeApiService, never()).destroyVolume(eq(KEEP_ROOT_ID), any(), anyBoolean(), anyBoolean(), any());
    }

    @Test
    public void expungeOnDestroyIsADynamicGlobalSettingOnByDefault() {
        assertEquals("expunge.on.destroy", UserVmManager.ExpungeOnDestroy.key());
        assertEquals("true", UserVmManager.ExpungeOnDestroy.defaultValue());
        assertTrue(UserVmManager.ExpungeOnDestroy.isDynamic());
        assertEquals(ConfigKey.Scope.Global, UserVmManager.ExpungeOnDestroy.getScopes().get(0));
        assertTrue(Arrays.asList(userVmManagerImpl.getConfigKeys()).contains(UserVmManager.ExpungeOnDestroy));
    }

    private Snapshot snapshotOfAVolumeOf(long bytes) {
        Snapshot snapshot = mock(Snapshot.class);
        lenient().when(snapshot.getVolumeId()).thenReturn(301L);
        VolumeVO source = new VolumeVO(Volume.Type.ROOT, "Web-1-ROOT", 1L, KEEP_DOMAIN_ID, 5L, 40L, Storage.ProvisioningType.THIN, bytes, null, null, null);
        source.setTemplateId(templateId);
        lenient().when(volumeDaoMock.findByIdIncludingRemoved(301L)).thenReturn(source);
        return snapshot;
    }

    @Test
    public void aDeploymentFromASnapshotReservesTheRootAtTheSizeOfTheSnapshotsVolume() {
        VMTemplateVO template = templateOfSize(2L * GiB_TO_BYTES);
        Snapshot snapshot = snapshotOfAVolumeOf(20L * GiB_TO_BYTES);

        assertEquals(20L * GiB_TO_BYTES, userVmManagerImpl.rootVolumeSizeOfDeployment(new HashMap<>(), template, Hypervisor.HypervisorType.KVM,
                computeOnlyRootOffering(0L), null, snapshot, 1L));
        assertEquals("a smaller root of the offering does not shrink the volume", 20L * GiB_TO_BYTES, userVmManagerImpl.rootVolumeSizeOfDeployment(
                new HashMap<>(), template, Hypervisor.HypervisorType.KVM, computeOnlyRootOffering(10L * GiB_TO_BYTES), null, snapshot, 1L));
        assertEquals("a larger root of the offering grows it", 30L * GiB_TO_BYTES, userVmManagerImpl.rootVolumeSizeOfDeployment(new HashMap<>(), template,
                Hypervisor.HypervisorType.KVM, computeOnlyRootOffering(30L * GiB_TO_BYTES), null, snapshot, 1L));
        DiskOfferingVO custom = mock(DiskOfferingVO.class);
        lenient().when(custom.isCustomized()).thenReturn(true);
        assertEquals("so does a larger root disk size given", 50L * GiB_TO_BYTES, userVmManagerImpl.rootVolumeSizeOfDeployment(rootDiskSizeGiB("50"), template,
                Hypervisor.HypervisorType.KVM, custom, null, snapshot, 1L));
    }

    private DeployVMCmd aDeploymentFromTheSnapshot() {
        DeployVMCmd deployVMCmd = getDeployVMCmdFromSnapshot();
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(snapshotDaoMock.findById(snashotId)).thenReturn(snapshotMock);
        lenient().when(snapshotMock.getVolumeId()).thenReturn(volumeId);
        lenient().when(snapshotMock.getUuid()).thenReturn("snapshot-uuid");
        lenient().when(snapshotMock.getState()).thenReturn(Snapshot.State.BackedUp);
        lenient().when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        lenient().when(volumeInfo.getTemplateId()).thenReturn(templateId);
        return deployVMCmd;
    }

    @Test
    public void aSnapshotThatCannotBootAnInstanceIsRefusedBeforeAnythingIsDeployed() throws Exception {
        DeployVMCmd deployVMCmd = aDeploymentFromTheSnapshot();
        when(volumeInfo.getTemplateId()).thenReturn(null);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));
        assertEquals("Snapshot snapshot-uuid is not of a disk made from a template and cannot boot an Instance", e.getMessage());

        when(volumeDataFactory.getVolume(volumeId)).thenReturn(null);
        e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));
        assertEquals("a snapshot whose volume is gone tells no template", "Snapshot snapshot-uuid is not of a disk made from a template and cannot boot an Instance",
                e.getMessage());

        lenient().when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        lenient().when(volumeInfo.getTemplateId()).thenReturn(templateId);
        lenient().when(snapshotMock.getState()).thenReturn(Snapshot.State.BackingUp);
        e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));
        assertTrue(e.getMessage(), e.getMessage().contains("snapshot-uuid") && e.getMessage().contains("BackingUp"));

        verify(userVmManagerImpl, never()).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), anyBoolean(), any(), any(), any(), any());
    }

    @Test
    public void aDeploymentFromASnapshotNamesTheInstanceAfterItsAccount() throws Exception {
        DeployVMCmd deployVMCmd = aDeploymentFromTheSnapshot();
        when(entityManager.findById(DiskOffering.class, serviceOffering.getId())).thenReturn(smallerDisdkOffering);
        when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), any());
        when(_dcMock.isLocalStorageEnabled()).thenReturn(false);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        Object[] deployed = {null, null};
        Mockito.doAnswer(i -> {
            deployed[0] = userVmManagerImpl.namesInstancesAfterAccount();
            deployed[1] = i.getArgument(31);
            return userVmVoMock;
        }).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        userVmManagerImpl.createVirtualMachine(deployVMCmd);

        assertEquals(Boolean.TRUE, deployed[0]);
        assertEquals("the root is created from the snapshot", snapshotMock, deployed[1]);
        assertFalse(userVmManagerImpl.namesInstancesAfterAccount());
    }

    private VMTemplateVO templateOfSize(long bytes) {
        VMTemplateVO template = mock(VMTemplateVO.class);
        lenient().when(template.getSize()).thenReturn(bytes);
        lenient().when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        return template;
    }

    private DiskOfferingVO computeOnlyRootOffering(long fixedSizeBytes) {
        DiskOfferingVO offering = mock(DiskOfferingVO.class);
        lenient().when(offering.isComputeOnly()).thenReturn(true);
        lenient().when(offering.getDiskSize()).thenReturn(fixedSizeBytes);
        return offering;
    }

    private long rootSize(Map<String, String> parameters, VMTemplateVO template, long domainId) {
        return userVmManagerImpl.configureCustomRootDiskSize(parameters, template, Hypervisor.HypervisorType.KVM, computeOnlyRootOffering(0L), true, domainId);
    }

    private static Map<String, String> rootDiskSizeGiB(String size) {
        Map<String, String> parameters = new HashMap<>();
        parameters.put(VmDetailConstants.ROOT_DISK_SIZE, size);
        return parameters;
    }

    @Test
    public void rootDefaultsTo20GiBWhenAbsent() {
        Map<String, String> parameters = new HashMap<>();

        assertEquals(20L * GiB_TO_BYTES, rootSize(parameters, templateOfSize(2362232013L), 1L));
        assertEquals("20", parameters.get(VmDetailConstants.ROOT_DISK_SIZE));
    }

    @Test
    public void rootDefaultUsesTemplateSizeWhenLarger() {
        Map<String, String> parameters = new HashMap<>();

        assertEquals(25L * GiB_TO_BYTES, rootSize(parameters, templateOfSize(24L * GiB_TO_BYTES + GiB_TO_BYTES / 2), 1L));
        assertEquals("25", parameters.get(VmDetailConstants.ROOT_DISK_SIZE));
    }

    @Test
    public void rootBelowFloorRejectedNamingFloor() {
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> rootSize(rootDiskSizeGiB("9"), templateOfSize(2L * GiB_TO_BYTES), 1L));

        assertTrue(e.getMessage(), e.getMessage().contains("10"));
        assertEquals(10L * GiB_TO_BYTES, rootSize(rootDiskSizeGiB("10"), templateOfSize(2L * GiB_TO_BYTES), 1L));
    }

    @Test
    public void rootBelowTemplateRejected() {
        VMTemplateVO template = templateOfSize(12L * GiB_TO_BYTES + GiB_TO_BYTES / 2);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> rootSize(rootDiskSizeGiB("12"), template, 1L));

        assertTrue(e.getMessage(), e.getMessage().contains("13"));
        assertEquals(13L * GiB_TO_BYTES, rootSize(rootDiskSizeGiB("13"), template, 1L));
    }

    @Test
    public void rootBoundsAreTheOwnersDomainSettings() {
        ConfigDepotImpl depot = mock(ConfigDepotImpl.class);
        lenient().when(depot.getConfigStringValue(UserVmManager.VmRootDiskSizeDefault.key(), ConfigKey.Scope.Domain, 7L)).thenReturn("40");
        lenient().when(depot.getConfigStringValue(UserVmManager.VmRootDiskSizeMin.key(), ConfigKey.Scope.Domain, 7L)).thenReturn("30");
        lenient().when(depot.getConfigStringValue(UserVmManager.VmRootDiskSizeDefault.key(), ConfigKey.Scope.Domain, 8L)).thenReturn("5");
        ConfigKey.init(depot);
        try {
            assertEquals(40L * GiB_TO_BYTES, rootSize(new HashMap<>(), templateOfSize(2L * GiB_TO_BYTES), 7L));
            InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                    () -> rootSize(rootDiskSizeGiB("29"), templateOfSize(2L * GiB_TO_BYTES), 7L));
            assertTrue(e.getMessage(), e.getMessage().contains("30"));
            assertEquals("a default below the minimum gives the minimum", 10L * GiB_TO_BYTES, rootSize(new HashMap<>(), templateOfSize(2L * GiB_TO_BYTES), 8L));
            assertEquals(20L * GiB_TO_BYTES, rootSize(new HashMap<>(), templateOfSize(2L * GiB_TO_BYTES), 9L));
        } finally {
            ConfigKey.init(null);
        }
    }

    @Test
    public void isoVolumeAndSnapshotRootsKeepTheirSizes() {
        VMTemplateVO iso = templateOfSize(GiB_TO_BYTES / 2);
        when(iso.getFormat()).thenReturn(Storage.ImageFormat.ISO);
        Map<String, String> isoParameters = new HashMap<>();

        assertEquals(GiB_TO_BYTES / 2, rootSize(isoParameters, iso, 1L));
        assertFalse(isoParameters.containsKey(VmDetailConstants.ROOT_DISK_SIZE));
        assertEquals(5L * GiB_TO_BYTES, rootSize(rootDiskSizeGiB("5"), iso, 1L));

        Map<String, String> fromVolume = new HashMap<>();
        assertEquals(2L * GiB_TO_BYTES, userVmManagerImpl.configureCustomRootDiskSize(fromVolume, templateOfSize(2L * GiB_TO_BYTES), Hypervisor.HypervisorType.KVM,
                computeOnlyRootOffering(0L), false, 1L));
        assertFalse(fromVolume.containsKey(VmDetailConstants.ROOT_DISK_SIZE));
    }

    @Test
    public void dataDiskRangeUnchanged() {
        VolumeApiServiceImpl volumes = new VolumeApiServiceImpl() { };
        ReflectionTestUtils.setField(userVmManagerImpl, "_volumeService", volumes);
        ConfigDepotImpl depot = mock(ConfigDepotImpl.class);
        ConfigKey.init(depot);
        try {
            volumes.validateCustomDiskOfferingSizeRange(1L);
            assertThrows(InvalidParameterValueException.class, () -> volumes.validateCustomDiskOfferingSizeRange(2048L));
            assertThrows(InvalidParameterValueException.class, () -> volumes.validateVolumeSizeInBytes(2048L * GiB_TO_BYTES));
            assertThrows(InvalidParameterValueException.class, () -> rootSize(rootDiskSizeGiB("2048"), templateOfSize(2L * GiB_TO_BYTES), 1L));

            lenient().when(depot.getConfigStringValue(VolumeOrchestrationService.CustomDiskOfferingMaxSize.key(), ConfigKey.Scope.Global, null)).thenReturn("65536");
            lenient().when(depot.getConfigStringValue(VolumeOrchestrationService.MaxVolumeSize.key(), ConfigKey.Scope.Global, null)).thenReturn("65536");

            volumes.validateCustomDiskOfferingSizeRange(1L);
            volumes.validateCustomDiskOfferingSizeRange(2048L);
            assertTrue("a data disk and a resize take the same check", volumes.validateVolumeSizeInBytes(2048L * GiB_TO_BYTES));
            assertEquals(2048L * GiB_TO_BYTES, rootSize(rootDiskSizeGiB("2048"), templateOfSize(2L * GiB_TO_BYTES), 1L));
        } finally {
            ConfigKey.init(null);
        }
    }

    @Test
    public void restoreWithRootBelowFloorRejected() throws Exception {
        RestoreVMCmd cmd = mock(RestoreVMCmd.class);
        when(cmd.getVmId()).thenReturn(vmId);
        when(cmd.getTemplateId()).thenReturn(null);
        when(cmd.getRootDiskOfferingId()).thenReturn(null);
        when(cmd.getDetails()).thenReturn(rootDiskSizeGiB("9"));
        rootVolumeOfTemplate(templateId);
        lenient().when(userVmVoMock.getDomainId()).thenReturn(1L);
        doReturn(false).when(userVmManagerImpl).isVMPartOfAnyCKSCluster(userVmVoMock);
        VMTemplateVO template = templateOfSize(2L * GiB_TO_BYTES);
        when(templateDao.findById(templateId)).thenReturn(template);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.restoreVM(cmd));

        assertTrue(e.getMessage(), e.getMessage().contains("10"));
        verify(virtualMachineManager, never()).restoreVirtualMachine(anyLong(), any(), any(), anyBoolean(), any());

        when(cmd.getDetails()).thenReturn(rootDiskSizeGiB("10"));
        userVmManagerImpl.restoreVM(cmd);
        verify(virtualMachineManager).restoreVirtualMachine(anyLong(), isNull(), isNull(), eq(false), any());
    }

    private void rootVolumeOfTemplate(Long rootTemplateId) {
        VolumeVO root = mock(VolumeVO.class);
        lenient().when(root.getTemplateId()).thenReturn(rootTemplateId);
        lenient().when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(List.of(root));
    }

    @Test
    public void aReinstallWithoutATemplateFollowsTheSizeRulesOfTheTemplateOfTheRootVolume() throws Exception {
        RestoreVMCmd cmd = mock(RestoreVMCmd.class);
        when(cmd.getVmId()).thenReturn(vmId);
        when(cmd.getTemplateId()).thenReturn(null);
        when(cmd.getRootDiskOfferingId()).thenReturn(null);
        when(cmd.getDetails()).thenReturn(rootDiskSizeGiB("20"));
        lenient().when(userVmVoMock.getTemplateId()).thenReturn(templateId);
        lenient().when(userVmVoMock.getDomainId()).thenReturn(1L);
        doReturn(false).when(userVmManagerImpl).isVMPartOfAnyCKSCluster(userVmVoMock);
        VMTemplateVO small = templateOfSize(2L * GiB_TO_BYTES);
        VMTemplateVO large = templateOfSize(30L * GiB_TO_BYTES);
        lenient().when(templateDao.findById(templateId)).thenReturn(small);
        lenient().when(templateDao.findById(82L)).thenReturn(large);

        rootVolumeOfTemplate(82L);
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.restoreVM(cmd));
        assertTrue(e.getMessage(), e.getMessage().contains("30"));
        verify(virtualMachineManager, never()).restoreVirtualMachine(anyLong(), any(), any(), anyBoolean(), any());

        // the template the Instance names is too large for the size, and that of its root is not
        lenient().when(templateDao.findById(templateId)).thenReturn(large);
        lenient().when(templateDao.findById(82L)).thenReturn(small);
        userVmManagerImpl.restoreVM(cmd);
        verify(virtualMachineManager).restoreVirtualMachine(anyLong(), isNull(), isNull(), eq(false), any());
    }

    @Test
    public void aReinstallFromTheTemplateOfASwappedRootVolumeMakesItTheTemplateOfTheInstance() throws Exception {
        VolumeVO root = reinstallFixture(VirtualMachine.State.Stopped);
        doNothing().when(volumeApiService).validateDestroyVolume(eq(root), eq(accountMock), anyBoolean(), anyBoolean());
        when(root.getTemplateId()).thenReturn(82L);
        VMTemplateVO ofTheRoot = mock(VMTemplateVO.class);
        when(ofTheRoot.getId()).thenReturn(82L);
        lenient().when(ofTheRoot.getGuestOSId()).thenReturn(7L);
        when(templateDao.findById(82L)).thenReturn(ofTheRoot);
        // the template the Instance names is removed
        VMTemplateVO named = templateDao.findById(31L);
        lenient().when(templateDao.findById(31L)).thenReturn(null);
        lenient().when(templateDao.findByIdIncludingRemoved(31L)).thenReturn(named);
        when(templateDataStoreDao.findByTemplateZoneReady(82L, 1L)).thenReturn(mock(TemplateDataStoreVO.class));
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(_serviceOfferingDao.findById(anyLong())).thenReturn(offering);
        boolean[] locked = {false};
        VMInstanceVO row = mock(VMInstanceVO.class);
        when(vmInstanceDaoMock.lockRow(vmId, true)).thenAnswer(i -> {
            locked[0] = true;
            return row;
        });
        lenient().when(_serviceOfferingDao.findById(anyLong(), anyLong())).thenReturn(mock(ServiceOfferingVO.class));
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenAnswer(i -> locked[0] ? offering : mock(ServiceOfferingVO.class));
        ReflectionTestUtils.setField(userVmVoMock, "type", VirtualMachine.Type.User);
        lenient().doReturn(false).when(userVmManagerImpl).checkIfDynamicScalingCanBeEnabled(any(), any(), any(), any());
        VolumeVO duplicate = mock(VolumeVO.class);
        lenient().when(duplicate.getId()).thenReturn(71L);
        when(volumeOrchestrationService.allocateDuplicateVolume(root, null, null)).thenReturn(duplicate);
        lenient().when(volumeDaoMock.findById(71L)).thenReturn(duplicate);
        doReturn(null).when(userVmManagerImpl).getRootVolumeSizeForVmRestore(any(), any(), any(), any(), any(), eq(true));
        ReflectionTestUtils.setField(userVmManagerImpl, "_usageEventDao", mock(UsageEventDao.class));
        ReflectionTestUtils.setField(userVmManagerImpl, "internalBackupService", mock(org.apache.cloudstack.backup.InternalBackupService.class));

        when(entityManager.findById(eq(User.class), any())).thenReturn(callerUser);
        when(entityManager.findById(eq(Account.class), any())).thenReturn(callerAccount);
        Object previousEntityManager = ReflectionTestUtils.getField(CallContext.class, "s_entityMgr");
        ReflectionTestUtils.setField(CallContext.class, "s_entityMgr", entityManager);
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class);
             MockedStatic<UsageEventUtils> usage = mockStatic(UsageEventUtils.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallbackWithException.class)))
                    .thenAnswer(i -> ((TransactionCallbackWithException<Object, RuntimeException>) i.getArgument(0)).doInTransaction(null));
            userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, false, null);
        } finally {
            ReflectionTestUtils.setField(CallContext.class, "s_entityMgr", previousEntityManager);
        }

        verify(userVmVoMock).setTemplateId(82L);
        verify(userVmVoMock).setGuestOSId(7L);
        verify(resourceLimitMgr).updateVmResourceCountForTemplateChange(anyLong(), anyBoolean(), eq(offering), eq(named), eq(ofTheRoot));
    }

    private static final long OFFERING_CHANGE_VM_ID = 6161L;

    private ServiceOfferingVO offeringWithRoot(long id, boolean strict, long diskOfferingId, Long vgpuProfileId) {
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(offering.getId()).thenReturn(id);
        lenient().when(offering.getCpu()).thenReturn(4);
        lenient().when(offering.getRamSize()).thenReturn(4096);
        lenient().when(offering.getSpeed()).thenReturn(2000);
        lenient().when(offering.getState()).thenReturn(ServiceOffering.State.Active);
        lenient().when(offering.getDiskOfferingStrictness()).thenReturn(strict);
        lenient().when(offering.getDiskOfferingId()).thenReturn(diskOfferingId);
        lenient().when(offering.getVgpuProfileId()).thenReturn(vgpuProfileId);
        lenient().when(_serviceOfferingDao.findById(id)).thenReturn(offering);
        return offering;
    }

    private DiskOfferingVO rootDiskOffering(long id, long fixedSizeBytes) {
        DiskOfferingVO offering = computeOnlyRootOffering(fixedSizeBytes);
        lenient().when(offering.getId()).thenReturn(id);
        lenient().when(diskOfferingDao.findById(id)).thenReturn(offering);
        return offering;
    }

    private VolumeVO stoppedInstanceOn(ServiceOfferingVO current) {
        long currentId = current.getId();
        long currentDiskOfferingId = current.getDiskOfferingId();
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        VMInstanceVO vm = mock(VMInstanceVO.class);
        lenient().when(vm.getId()).thenReturn(OFFERING_CHANGE_VM_ID);
        lenient().when(vm.getState()).thenReturn(VirtualMachine.State.Stopped);
        lenient().when(vm.getType()).thenReturn(VirtualMachine.Type.User);
        lenient().when(vm.getDomainId()).thenReturn(1L);
        lenient().when(vm.getAccountId()).thenReturn(5L);
        lenient().when(vm.getDataCenterId()).thenReturn(zoneId);
        lenient().when(vm.getServiceOfferingId()).thenReturn(currentId);
        lenient().when(vm.getTemplateId()).thenReturn(templateId);
        lenient().when(vm.isDisplay()).thenReturn(true);
        when(vmInstanceDao.findById(OFFERING_CHANGE_VM_ID)).thenReturn(vm);
        lenient().when(vmInstanceDao.lockRow(OFFERING_CHANGE_VM_ID, true)).thenReturn(vm);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(OFFERING_CHANGE_VM_ID, currentId)).thenReturn(current);
        lenient().when(accountManager.getActiveAccountById(5L)).thenReturn(account);
        VolumeVO root = new VolumeVO(Volume.Type.ROOT, "ROOT-6161", zoneId, 1L, 5L, currentDiskOfferingId, Storage.ProvisioningType.THIN,
                20L * GiB_TO_BYTES, null, null, null);
        root.setState(Volume.State.Ready);
        lenient().when(volumeDaoMock.findReadyAndAllocatedRootVolumesByInstance(OFFERING_CHANGE_VM_ID)).thenReturn(List.of(root));
        return root;
    }

    @Test
    public void changeToComputeOnlyRootOfferingFromNonStrictAllowed() throws Exception {
        ServiceOfferingVO nonStrictOffering = offeringWithRoot(21L, false, 41L, null);
        rootDiskOffering(41L, 0L);
        ServiceOfferingVO targetOffering = offeringWithRoot(22L, true, 42L, null);
        DiskOfferingVO targetRoot = rootDiskOffering(42L, 0L);
        VolumeVO root = stoppedInstanceOn(nonStrictOffering);

        assertTrue(userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        InOrder order = Mockito.inOrder(volumeApiService, virtualMachineManager);
        order.verify(volumeApiService).reserveRootDiskOfferingChange(eq(root), eq(targetRoot), anyList());
        order.verify(volumeApiService).assignDiskOfferingKeepingSize(root, targetRoot);
        order.verify(virtualMachineManager).upgradeVmDb(OFFERING_CHANGE_VM_ID, targetOffering, nonStrictOffering);
    }

    @Test
    public void changeBetweenComputeOnlyRootOfferingsAllowed() throws Exception {
        ServiceOfferingVO vgpuOffering = offeringWithRoot(23L, true, 43L, 3L);
        rootDiskOffering(43L, 0L);
        ServiceOfferingVO targetOffering = offeringWithRoot(22L, true, 42L, null);
        DiskOfferingVO targetRoot = rootDiskOffering(42L, 0L);
        VolumeVO root = stoppedInstanceOn(vgpuOffering);

        assertTrue(userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        verify(volumeApiService).reserveRootDiskOfferingChange(eq(root), eq(targetRoot), anyList());
        verify(volumeApiService).assignDiskOfferingKeepingSize(root, targetRoot);
        verify(virtualMachineManager).upgradeVmDb(OFFERING_CHANGE_VM_ID, targetOffering, vgpuOffering);
    }

    @Test
    public void offeringChangeRootKeepsSizeTakesNewDiskOffering() throws Exception {
        updateDefaultConfigValue(UserVmManager.AllowDiskOfferingChangeDuringScaleVm, true, false);
        ServiceOfferingVO nonStrictOffering = offeringWithRoot(21L, false, 41L, null);
        rootDiskOffering(41L, 0L);
        offeringWithRoot(22L, true, 42L, null);
        DiskOfferingVO targetRoot = rootDiskOffering(42L, 0L);
        VolumeVO root = stoppedInstanceOn(nonStrictOffering);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, rootDiskSizeGiB("30")));
        assertTrue(e.getMessage(), e.getMessage().contains("keeps its size"));
        verify(volumeApiService, never()).assignDiskOfferingKeepingSize(any(), any());

        assertTrue(userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, rootDiskSizeGiB("20")));

        verify(volumeApiService).assignDiskOfferingKeepingSize(root, targetRoot);
        verify(volumeApiService, never()).changeDiskOfferingForVolume(any());
    }

    /** Records, for each step of an offering change, whether it ran inside the transaction; the change fails inside when asked. */
    private List<String> changeOfferingRecordingTheTransaction(Reserver reservation, boolean failInside) throws Exception {
        ServiceOfferingVO nonStrictOffering = offeringWithRoot(21L, false, 41L, null);
        rootDiskOffering(41L, 0L);
        offeringWithRoot(22L, true, 42L, null);
        rootDiskOffering(42L, 0L);
        stoppedInstanceOn(nonStrictOffering);
        boolean[] inTransaction = {false};
        List<String> calls = new ArrayList<>();
        lenient().doAnswer(invocation -> {
            calls.add("reserve:" + inTransaction[0]);
            ((List<Reserver>) invocation.getArgument(2)).add(reservation);
            return null;
        }).when(volumeApiService).reserveRootDiskOfferingChange(any(), any(), anyList());
        lenient().doAnswer(invocation -> {
            calls.add("assign:" + inTransaction[0]);
            return invocation.getArgument(0);
        }).when(volumeApiService).assignDiskOfferingKeepingSize(any(), any());
        lenient().doAnswer(invocation -> {
            calls.add("upgradeVmDb:" + inTransaction[0]);
            if (failInside) {
                throw new CloudRuntimeException("the Instance row could not be updated");
            }
            return true;
        }).when(virtualMachineManager).upgradeVmDb(anyLong(), any(), any());
        lenient().doAnswer(invocation -> {
            calls.add("inform:" + inTransaction[0]);
            return null;
        }).when(volumeApiService).informStorageOfDiskOfferingChange(any(), any());

        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallback.class))).thenAnswer(invocation -> {
                inTransaction[0] = true;
                try {
                    return ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null);
                } finally {
                    inTransaction[0] = false;
                }
            });
            userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>());
        } catch (CloudRuntimeException e) {
            assertTrue(e.getMessage(), failInside);
        }
        return calls;
    }

    @Test
    public void offeringChangeRelabelsTheRootAndChangesTheOfferingInOneTransaction() throws Exception {
        Reserver reservation = mock(Reserver.class);

        List<String> calls = changeOfferingRecordingTheTransaction(reservation, false);

        assertEquals("the storage tag change is reserved before the transaction, the root and the Instance change inside it, and the storage is "
                + "told once it has committed", List.of("reserve:false", "assign:true", "upgradeVmDb:true", "inform:false"), calls);
        verify(reservation).close();
    }

    @Test
    public void aFailedOfferingChangeTellsTheStorageNothingAndReleasesItsReservations() throws Exception {
        Reserver reservation = mock(Reserver.class);

        List<String> calls = changeOfferingRecordingTheTransaction(reservation, true);

        assertEquals(List.of("reserve:false", "assign:true", "upgradeVmDb:true"), calls);
        verify(volumeApiService, never()).informStorageOfDiskOfferingChange(any(), any());
        verify(reservation).close();
    }

    @Test
    public void aFailedCountOfANewInstanceDetachesTheVolumeItWasDeployedFrom() {
        UserVmVO created = mock(UserVmVO.class);
        when(created.getId()).thenReturn(KEEP_VM_ID);
        when(created.getUuid()).thenReturn("new-instance");
        Volume given = mock(Volume.class);
        when(given.getId()).thenReturn(KEEP_ROOT_ID);
        doThrow(new CloudRuntimeException("the resource count could not be updated")).when(userVmManagerImpl)
                .resourceCountIncrement(anyLong(), any(), any(), any(), any());

        CloudRuntimeException e = assertThrows(CloudRuntimeException.class,
                () -> userVmManagerImpl.incrementResourceCountForNewInstance(created, accountId, true, serviceOffering, templateMock, given));

        verify(volumeOrchestrationService).detachVolumeOfFailedDeployment(KEEP_VM_ID, KEEP_ROOT_ID);
        assertTrue(e.getIdProxyList().stream().anyMatch(proxy -> "new-instance".equals(proxy.getUuid())));
        assertThrows(CloudRuntimeException.class,
                () -> userVmManagerImpl.incrementResourceCountForNewInstance(created, accountId, true, serviceOffering, templateMock, null));
        doNothing().when(userVmManagerImpl).resourceCountIncrement(anyLong(), any(), any(), any(), any());
        userVmManagerImpl.incrementResourceCountForNewInstance(created, accountId, true, serviceOffering, templateMock, given);
        verify(volumeOrchestrationService, times(1)).detachVolumeOfFailedDeployment(anyLong(), anyLong());
    }

    @Test
    public void changeToFixedRootDiskOfferingStillRefused() throws Exception {
        offeringWithRoot(24L, true, 44L, null);
        rootDiskOffering(44L, 20L * GiB_TO_BYTES);

        stoppedInstanceOn(offeringWithRoot(23L, true, 43L, 3L));
        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 24L, new HashMap<>()));

        stoppedInstanceOn(offeringWithRoot(21L, false, 41L, null));
        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 24L, new HashMap<>()));

        verify(volumeApiService, never()).reserveRootDiskOfferingChange(any(), any(), anyList());
        verify(volumeApiService, never()).assignDiskOfferingKeepingSize(any(), any());
        verify(virtualMachineManager, never()).upgradeVmDb(anyLong(), any(), any());
    }

    @Test
    public void offeringChangeStillChecksResourceLimits() throws Exception {
        ServiceOfferingVO nonStrictOffering = offeringWithRoot(21L, false, 41L, null);
        rootDiskOffering(41L, 0L);
        ServiceOfferingVO targetOffering = offeringWithRoot(22L, true, 42L, null);
        rootDiskOffering(42L, 0L);
        stoppedInstanceOn(nonStrictOffering);
        doThrow(new ResourceAllocationException("Maximum number of resources of type 'cpu' for account has been exceeded.", Resource.ResourceType.cpu))
                .when(resourceLimitMgr).checkVmResourceLimitsForServiceOfferingChange(eq(account), eq(true), eq(4L), eq(4L), eq(4096L), eq(4096L),
                        eq(nonStrictOffering), eq(targetOffering), any(), anyList());

        assertThrows(ResourceAllocationException.class, () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        verify(volumeApiService, never()).assignDiskOfferingKeepingSize(any(), any());
        verify(virtualMachineManager, never()).upgradeVmDb(anyLong(), any(), any());
    }

    @Test
    public void deployFromVolumeReservesOnlyTheRootsStorageTagChange() throws Exception {
        ServiceOfferingVO targetOffering = offeringWithRoot(22L, true, 42L, null);
        DiskOfferingVO targetRoot = rootDiskOffering(42L, 0L);
        VolumeVO kept = new VolumeVO(Volume.Type.DATADISK, "ROOT-5151", zoneId, 1L, 5L, 43L, Storage.ProvisioningType.THIN, 20L * GiB_TO_BYTES,
                null, null, null);
        ReflectionTestUtils.setField(kept, "id", KEEP_ROOT_ID);
        kept.setState(Volume.State.Ready);
        when(volumeDaoMock.findById(KEEP_ROOT_ID)).thenReturn(kept);
        when(volumeApiService.takesRootDiskOffering(kept, targetRoot)).thenReturn(true);
        List<Reserver> reservations = new ArrayList<>();

        try (MockedConstruction<CheckedReservation> created = Mockito.mockConstruction(CheckedReservation.class)) {
            userVmManagerImpl.reserveStorageResourcesForVm(reservations, account, null, null, null, 42L, targetOffering, 2L * GiB_TO_BYTES, null, kept);

            assertTrue("the volume is counted already, so no new root volume or storage is reserved", created.constructed().isEmpty());
            verify(volumeApiService).reserveRootDiskOfferingChange(kept, targetRoot, reservations);

            when(volumeApiService.takesRootDiskOffering(kept, targetRoot)).thenReturn(false);
            userVmManagerImpl.reserveStorageResourcesForVm(reservations, account, null, null, null, 42L, targetOffering, 2L * GiB_TO_BYTES, null, kept);

            assertTrue("a volume that keeps its disk offering reserves nothing", created.constructed().isEmpty());
            verify(volumeApiService, times(1)).reserveRootDiskOfferingChange(any(), any(), anyList());
        }
    }

    private static final long BACKUP_ID = 4L;

    /**
     * Deploys an Instance from a backup whose root was 5 GiB, and returns what the root disk size computation gives for the details the
     * deployment is handed: the size in bytes, or the refusal.
     */
    private Object rootOfAnInstanceFromABackup(Long callerRootDiskSizeGiB, Long overrideDiskOfferingId, DiskOfferingVO overrideDiskOffering) throws Exception {
        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        lenient().when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        lenient().when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "backupId", BACKUP_ID);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(cmd, "rootdisksize", callerRootDiskSizeGiB);
        ReflectionTestUtils.setField(cmd, "overrideDiskOfferingId", overrideDiskOfferingId);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(offering.getDiskOfferingId()).thenReturn(40L);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(offering);
        DiskOfferingVO offeringRoot = rootDiskOffering(40L, 0L);
        if (overrideDiskOfferingId != null) {
            lenient().when(diskOfferingDao.findById(overrideDiskOfferingId)).thenReturn(overrideDiskOffering);
        }
        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(vmId);
        when(backupDao.findById(BACKUP_ID)).thenReturn(backup);
        UserVmVO backedUp = new UserVmVO();
        backedUp.setTemplateId(templateId);
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(backedUp);
        VMTemplateVO template = templateOfSize(2L * GiB_TO_BYTES);
        when(templateDao.findById(templateId)).thenReturn(template);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(new VmDiskInfo(mock(DiskOffering.class), 5L, null, null));
        when(backupManager.canCreateInstanceFromBackup(BACKUP_ID)).thenReturn(true);
        DiskOfferingVO rootOffering = overrideDiskOffering != null ? overrideDiskOffering : offeringRoot;
        Object[] outcome = {null};
        Mockito.doAnswer(invocation -> {
            Map<String, String> details = invocation.getArgument(22);
            try {
                outcome[0] = userVmManagerImpl.configureCustomRootDiskSize(new HashMap<>(details), template, Hypervisor.HypervisorType.KVM, rootOffering,
                        userVmManagerImpl.boundsTemplateRoot(null, null), 1L);
            } catch (InvalidParameterValueException e) {
                outcome[0] = e;
            }
            return userVmVoMock;
        }).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());

        userVmManagerImpl.allocateVMFromBackup(cmd);

        assertTrue("the next deployment is bounded again", userVmManagerImpl.boundsTemplateRoot(null, null));
        return outcome[0];
    }

    @Test
    public void aBackupsRecordedRootIsDeployedAtItsSize() throws Exception {
        assertEquals("neither the floor nor the default", 5L * GiB_TO_BYTES, rootOfAnInstanceFromABackup(null, null, null));
    }

    @Test
    public void aCallersRootSizeIsReplacedByTheRecordedOne() throws Exception {
        assertEquals(5L * GiB_TO_BYTES, rootOfAnInstanceFromABackup(30L, null, null));
    }

    @Test
    public void aCallersRootSizeOnACustomizedOverrideIsBoundedByTheFloor() throws Exception {
        DiskOfferingVO customized = mock(DiskOfferingVO.class);
        lenient().when(customized.isCustomized()).thenReturn(true);
        lenient().when(customized.isComputeOnly()).thenReturn(false);
        lenient().when(customized.getDiskSize()).thenReturn(0L);

        Object outcome = rootOfAnInstanceFromABackup(5L, 45L, customized);

        assertTrue(String.valueOf(outcome), outcome instanceof InvalidParameterValueException);
        assertTrue(((InvalidParameterValueException) outcome).getMessage(), ((InvalidParameterValueException) outcome).getMessage().contains("10"));
    }

    private static final long MIGRATION_VM_ID = 9201L;
    private static final long MIGRATION_HOST_ID = 9202L;
    private static final String LIVE_MIGRATION_DISABLED = "live migration is disabled";
    private static final String PAST_THE_STATE_CHECK = "the request got past the live-migration state check";
    private static final List<VirtualMachine.State> MIGRATION_REFUSED_STATES = List.of(VirtualMachine.State.Running, VirtualMachine.State.Migrating);

    private VMInstanceVO vmToMigrate(VirtualMachine.State state, VirtualMachine.Type type) {
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        VMInstanceVO vm = mock(VMInstanceVO.class);
        lenient().when(vm.getId()).thenReturn(MIGRATION_VM_ID);
        lenient().when(vm.getUuid()).thenReturn("migration-vm-uuid");
        lenient().when(vm.getState()).thenReturn(state);
        lenient().when(vm.getType()).thenReturn(type);
        lenient().when(vm.getHostId()).thenReturn(MIGRATION_HOST_ID);
        lenient().when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(vmInstanceDao.findById(MIGRATION_VM_ID)).thenReturn(vm);
        lenient().when(accountManager.isRootAdmin(anyLong())).thenReturn(true);
        ResourceManager resourceManager = mock(ResourceManager.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_resourceMgr", resourceManager);
        lenient().doThrow(new IllegalStateException(PAST_THE_STATE_CHECK)).when(resourceManager).getHost(MIGRATION_HOST_ID);
        lenient().doThrow(new IllegalStateException(PAST_THE_STATE_CHECK)).when(hostDao).findById(MIGRATION_HOST_ID);
        return vm;
    }

    private static void assertLiveMigrationRefused(org.junit.function.ThrowingRunnable migration) {
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, migration);
        assertEquals(LIVE_MIGRATION_DISABLED, e.getMessage());
    }

    @Test
    public void migrateRunningVmRefused() throws Exception {
        for (VirtualMachine.State state : MIGRATION_REFUSED_STATES) {
            vmToMigrate(state, VirtualMachine.Type.User);

            assertLiveMigrationRefused(() -> userVmManagerImpl.migrateVirtualMachine(MIGRATION_VM_ID, mock(Host.class)));
            assertLiveMigrationRefused(() -> userVmManagerImpl.migrateVirtualMachine(MIGRATION_VM_ID, null));
        }

        verify(virtualMachineManager, never()).migrate(anyString(), anyLong(), any());
        verify(virtualMachineManager, never()).migrateWithStorage(anyString(), anyLong(), anyLong(), any());
    }

    @Test
    public void migrateWithVolumeRunningVmRefused() throws Exception {
        for (VirtualMachine.State state : MIGRATION_REFUSED_STATES) {
            vmToMigrate(state, VirtualMachine.Type.User);

            assertLiveMigrationRefused(() -> userVmManagerImpl.migrateVirtualMachineWithVolume(MIGRATION_VM_ID, mock(Host.class), new HashMap<>()));
            assertLiveMigrationRefused(() -> userVmManagerImpl.migrateVirtualMachineWithVolume(MIGRATION_VM_ID, null, Map.of("volume-uuid", "pool-uuid")));
        }

        verify(virtualMachineManager, never()).migrate(anyString(), anyLong(), any());
        verify(virtualMachineManager, never()).migrateWithStorage(anyString(), anyLong(), anyLong(), any());
    }

    private MigrateSystemVMCmd systemVmMigration(ResourceService resourceService, Long hostId, Boolean autoSelect) {
        MigrateSystemVMCmd cmd = new MigrateSystemVMCmd();
        cmd._userVmService = userVmManagerImpl;
        cmd._resourceService = resourceService;
        ReflectionTestUtils.setField(cmd, "virtualMachineId", MIGRATION_VM_ID);
        ReflectionTestUtils.setField(cmd, "hostId", hostId);
        ReflectionTestUtils.setField(cmd, "autoSelect", autoSelect);
        return cmd;
    }

    @Test
    public void migrateSystemVmRunningRefused() throws Exception {
        long destinationHostId = MIGRATION_HOST_ID + 1;
        Host destination = mock(Host.class);
        lenient().when(destination.getType()).thenReturn(Host.Type.Routing);
        ResourceService resourceService = mock(ResourceService.class);
        lenient().when(resourceService.getHost(destinationHostId)).thenReturn(destination);

        for (VirtualMachine.State state : MIGRATION_REFUSED_STATES) {
            for (VirtualMachine.Type type : List.of(VirtualMachine.Type.SecondaryStorageVm, VirtualMachine.Type.ConsoleProxy, VirtualMachine.Type.DomainRouter)) {
                vmToMigrate(state, type);
                MigrateSystemVMCmd toAHost = systemVmMigration(resourceService, destinationHostId, null);
                MigrateSystemVMCmd anyHost = systemVmMigration(resourceService, null, true);

                assertLiveMigrationRefused(toAHost::execute);
                assertLiveMigrationRefused(anyHost::execute);
            }
        }

        verify(virtualMachineManager, never()).migrate(anyString(), anyLong(), any());
        verify(virtualMachineManager, never()).migrateWithStorage(anyString(), anyLong(), anyLong(), any());
    }

    @Test
    public void liveMigrationRefusalFollowsThePermissionCheck() throws Exception {
        vmToMigrate(VirtualMachine.State.Running, VirtualMachine.Type.User);
        when(accountManager.isRootAdmin(anyLong())).thenReturn(false);

        assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.migrateVirtualMachine(MIGRATION_VM_ID, null));
        assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.migrateVirtualMachineWithVolume(MIGRATION_VM_ID, null, new HashMap<>()));
    }

    @Test
    public void aVmThatIsNotRunningKeepsTheStockRefusal() throws Exception {
        vmToMigrate(VirtualMachine.State.Stopped, VirtualMachine.Type.User);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.migrateVirtualMachine(MIGRATION_VM_ID, null));
        assertTrue(e.getMessage(), e.getMessage().contains("not Running"));
        CloudRuntimeException withVolume = assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.migrateVirtualMachineWithVolume(MIGRATION_VM_ID, null, new HashMap<>()));
        assertTrue(withVolume.getMessage(), withVolume.getMessage().contains("not in Running state"));
    }

    private StoragePool poolForTheRootOfAStoppedVm() {
        VolumeVO root = mock(VolumeVO.class);
        lenient().when(root.getId()).thenReturn(9301L);
        lenient().when(root.getUuid()).thenReturn("root-uuid");
        lenient().when(root.getPoolId()).thenReturn(9400L);
        StoragePoolVO source = mock(StoragePoolVO.class);
        lenient().when(source.getScope()).thenReturn(ScopeType.HOST);
        lenient().when(source.getPodId()).thenReturn(1L);
        lenient().when(primaryDataStoreDao.findById(9400L)).thenReturn(source);
        when(volumeDaoMock.findByInstance(MIGRATION_VM_ID)).thenReturn(List.of(root));
        lenient().when(volumeDaoMock.findByUuid("root-uuid")).thenReturn(root);
        lenient().when(volumeDaoMock.getHypervisorType(9301L)).thenReturn(Hypervisor.HypervisorType.KVM);
        StoragePool destination = mock(StoragePool.class);
        lenient().when(destination.getId()).thenReturn(9401L);
        lenient().when(destination.getHypervisor()).thenReturn(Hypervisor.HypervisorType.KVM);
        StoragePoolVO destinationVo = mock(StoragePoolVO.class);
        lenient().when(destinationVo.getId()).thenReturn(9401L);
        lenient().when(destinationVo.getHypervisor()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(destinationVo.getScope()).thenReturn(ScopeType.HOST);
        lenient().when(destinationVo.getPodId()).thenReturn(1L);
        when(primaryDataStoreDao.findById(9401L)).thenReturn(destinationVo);
        lenient().when(primaryDataStoreDao.findPoolByUUID("pool-uuid")).thenReturn(destinationVo);
        when(storageManager.checkIfReadyVolumeFitsInStoragePoolWithStorageAccessGroups(any(), any())).thenReturn(new Pair<>(true, null));
        userVmManagerImpl.snapshotHelper = mock(SnapshotHelper.class);
        return destination;
    }

    @Test
    public void stoppedVmStorageMigrationStillAllowed() throws Exception {
        VMInstanceVO vm = vmToMigrate(VirtualMachine.State.Stopped, VirtualMachine.Type.User);
        lenient().when(vm.getHostId()).thenReturn(null);
        StoragePool destination = poolForTheRootOfAStoppedVm();

        userVmManagerImpl.vmStorageMigration(MIGRATION_VM_ID, destination);
        userVmManagerImpl.vmStorageMigration(MIGRATION_VM_ID, Map.of("root-uuid", "pool-uuid"));

        verify(virtualMachineManager, times(2)).storageMigration("migration-vm-uuid", Map.of(9301L, 9401L));
        verify(virtualMachineManager, never()).migrate(anyString(), anyLong(), any());
        verify(virtualMachineManager, never()).migrateWithStorage(anyString(), anyLong(), anyLong(), any());

        when(vm.getState()).thenReturn(VirtualMachine.State.Running);
        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.vmStorageMigration(MIGRATION_VM_ID, destination));
        verify(virtualMachineManager, times(2)).storageMigration(anyString(), anyMap());
    }

    private static final long RECOVER_VM_ID = 9501L;

    private RecoverVMCmd recoveryOfADestroyedVm(boolean rootStillOfTheVm) {
        UserVmVO vm = mock(UserVmVO.class);
        lenient().when(vm.getId()).thenReturn(RECOVER_VM_ID);
        lenient().when(vm.getUuid()).thenReturn("recover-vm-uuid");
        lenient().when(vm.getState()).thenReturn(VirtualMachine.State.Destroyed);
        lenient().when(userVmDao.findById(RECOVER_VM_ID)).thenReturn(vm);
        lenient().when(accountManager.isAdmin(anyLong())).thenReturn(true);
        VolumeVO root = mock(VolumeVO.class);
        when(volumeDaoMock.findByInstanceAndType(RECOVER_VM_ID, Volume.Type.ROOT)).thenReturn(rootStillOfTheVm ? List.of(root) : Collections.emptyList());
        RecoverVMCmd cmd = mock(RecoverVMCmd.class);
        when(cmd.getId()).thenReturn(RECOVER_VM_ID);
        return cmd;
    }

    @Test
    public void recoverRefusedForAnInstanceWhoseRootIsGone() throws Exception {
        RecoverVMCmd cmd = recoveryOfADestroyedVm(false);

        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.recoverVirtualMachine(cmd));

            assertTrue(e.getMessage(), e.getMessage().contains("ROOT volume"));
            transaction.verify(() -> Transaction.execute(any(TransactionCallbackWithExceptionNoReturn.class)), never());
        }
    }

    @Test
    public void recoverProceedsForAnInstanceWithItsRoot() throws Exception {
        RecoverVMCmd cmd = recoveryOfADestroyedVm(true);

        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            userVmManagerImpl.recoverVirtualMachine(cmd);

            transaction.verify(() -> Transaction.execute(any(TransactionCallbackWithExceptionNoReturn.class)));
        }
    }

    @Test
    public void storageMigrationOfAStoppedVmIsRoutedByTheCommandsToVmStorageMigration() throws Exception {
        VMInstanceVO vm = vmToMigrate(VirtualMachine.State.Stopped, VirtualMachine.Type.User);
        lenient().when(vm.getHostId()).thenReturn(null);
        StoragePool destination = poolForTheRootOfAStoppedVm();
        UserVmVO userVm = mock(UserVmVO.class);
        lenient().when(userVm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(userVmDao.findById(MIGRATION_VM_ID)).thenReturn(userVm);
        ResponseGenerator responseGenerator = mock(ResponseGenerator.class);
        lenient().when(responseGenerator.createUserVmResponse(any(), anyString(), any(UserVm.class))).thenReturn(List.of(new UserVmResponse()));
        lenient().when(responseGenerator.createSystemVmResponse(any())).thenReturn(new SystemVmResponse());
        StorageService storageService = mock(StorageService.class);
        lenient().when(storageService.getStoragePool(9401L)).thenReturn(destination);

        MigrateVMCmd migrate = new MigrateVMCmd();
        migrate._userVmService = userVmManagerImpl;
        migrate._storageService = storageService;
        migrate._responseGenerator = responseGenerator;
        ReflectionTestUtils.setField(migrate, "virtualMachineId", MIGRATION_VM_ID);
        ReflectionTestUtils.setField(migrate, "storageId", 9401L);
        migrate.execute();

        MigrateVirtualMachineWithVolumeCmd migrateWithVolume = new MigrateVirtualMachineWithVolumeCmd();
        migrateWithVolume._userVmService = userVmManagerImpl;
        migrateWithVolume._responseGenerator = responseGenerator;
        ReflectionTestUtils.setField(migrateWithVolume, "virtualMachineId", MIGRATION_VM_ID);
        ReflectionTestUtils.setField(migrateWithVolume, "migrateVolumeTo", Map.of("0", new HashMap<>(Map.of("volume", "root-uuid", "pool", "pool-uuid"))));
        migrateWithVolume.execute();

        VMInstanceVO systemVm = vmToMigrate(VirtualMachine.State.Stopped, VirtualMachine.Type.SecondaryStorageVm);
        lenient().when(systemVm.getHostId()).thenReturn(null);
        MigrateSystemVMCmd migrateSystemVm = new MigrateSystemVMCmd();
        migrateSystemVm._userVmService = userVmManagerImpl;
        migrateSystemVm._storageService = storageService;
        migrateSystemVm._responseGenerator = responseGenerator;
        ReflectionTestUtils.setField(migrateSystemVm, "virtualMachineId", MIGRATION_VM_ID);
        ReflectionTestUtils.setField(migrateSystemVm, "storageId", 9401L);
        migrateSystemVm.execute();

        verify(virtualMachineManager, times(3)).storageMigration("migration-vm-uuid", Map.of(9301L, 9401L));
        verify(userVmManagerImpl, never()).migrateVirtualMachine(any(), any());
        verify(userVmManagerImpl, never()).migrateVirtualMachineWithVolume(any(), any(), any());
    }

    private static final long SCALE_VM_ID = 9601L;
    private static final long SCALE_HOST_ID = 9602L;

    private ServiceOfferingVO scaleOffering(long id, int cpu, int ramMb) {
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(offering.getId()).thenReturn(id);
        lenient().when(offering.getCpu()).thenReturn(cpu);
        lenient().when(offering.getRamSize()).thenReturn(ramMb);
        lenient().when(offering.getSpeed()).thenReturn(1000);
        lenient().when(offering.isDynamicScalingEnabled()).thenReturn(true);
        lenient().when(offering.getVgpuProfileId()).thenReturn(null);
        return offering;
    }

    @Test
    public void liveScaleThatNeedsAnotherHostIsRefused() throws Exception {
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        ReflectionTestUtils.setField(userVmManagerImpl, "_scaleRetry", 2);
        ReflectionTestUtils.setField(userVmManagerImpl, "_capacityMgr", mock(CapacityManager.class));
        updateDefaultConfigValue(UserVmManager.EnableDynamicallyScaleVm, true, false);
        updateDefaultConfigValue(UserVmManager.AutoMigrateVmOnLiveScaleInsufficientCapacity, true, false);
        VMInstanceVO vm = mock(VMInstanceVO.class);
        lenient().when(vm.getId()).thenReturn(SCALE_VM_ID);
        lenient().when(vm.getUuid()).thenReturn("scale-vm-uuid");
        lenient().when(vm.getInstanceName()).thenReturn("i-scale");
        lenient().when(vm.getState()).thenReturn(VirtualMachine.State.Running);
        lenient().when(vm.getType()).thenReturn(VirtualMachine.Type.User);
        lenient().when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(vm.getDomainId()).thenReturn(1L);
        lenient().when(vm.getHostId()).thenReturn(SCALE_HOST_ID);
        lenient().when(vm.getServiceOfferingId()).thenReturn(10L);
        lenient().when(vm.getDataCenterId()).thenReturn(1L);
        lenient().when(vm.isDynamicallyScalable()).thenReturn(true);
        lenient().when(vmInstanceDao.findById(SCALE_VM_ID)).thenReturn(vm);
        HostVO host = mock(HostVO.class);
        lenient().when(host.getId()).thenReturn(SCALE_HOST_ID);
        lenient().when(host.getClusterId()).thenReturn(3L);
        lenient().when(host.getName()).thenReturn("scale-host");
        lenient().when(host.checkHostServiceOfferingAndTemplateTags(any(), any(), any())).thenReturn(true);
        lenient().when(hostDao.findById(SCALE_HOST_ID)).thenReturn(host);
        ServiceOfferingVO current = scaleOffering(10L, 2, 2048);
        ServiceOfferingVO bigger = scaleOffering(11L, 4, 4096);
        lenient().when(_serviceOfferingDao.findById(11L)).thenReturn(bigger);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(SCALE_VM_ID, 10L)).thenReturn(current);
        doNothing().when(userVmManagerImpl).validateDiskOfferingChecks(any(), any());
        lenient().doThrow(new IllegalStateException("a live migration was attempted")).when(virtualMachineManager).findHostAndMigrate(any(), any(), any(), any());

        try (MockedStatic<ApiDBUtils> apiDbUtils = mockStatic(ApiDBUtils.class)) {
            apiDbUtils.when(() -> ApiDBUtils.findHostById(SCALE_HOST_ID)).thenReturn(host);

            InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.upgradeVirtualMachine(SCALE_VM_ID, 11L, new HashMap<>()));

            assertTrue(e.getMessage(), e.getMessage().startsWith("live migration is disabled"));
            assertTrue(e.getMessage(), e.getMessage().contains("compute capacity"));
            assertTrue(e.getMessage(), e.getMessage().contains("i-scale"));
            assertFalse(e.getMessage(), e.getMessage().contains("scale-host"));
        }

        verify(virtualMachineManager, never()).findHostAndMigrate(any(), any(), any(), any());
        verify(virtualMachineManager, never()).reConfigureVm(any(), any(), any(), any(), anyBoolean());
        verify(resourceLimitMgr, times(2)).updateVmResourceCountForServiceOfferingChange(anyLong(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    public void upgradeAndScaleLeaveAutomigrateToTheVolumeService() {
        UpgradeVMCmd upgrade = mock(UpgradeVMCmd.class);
        when(upgrade.getDetails()).thenReturn(new HashMap<>(Map.of(ApiConstants.AUTO_MIGRATE, "true")));
        ScaleVMCmd scale = mock(ScaleVMCmd.class);
        when(scale.getDetails()).thenReturn(new HashMap<>(Map.of(ApiConstants.AUTO_MIGRATE, "true")));
        doThrow(new PermissionDeniedException("refused")).when(volumeApiService).checkCallerMayAutoMigrate(true);
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);

        assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.upgradeVirtualMachine(upgrade));
        assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.upgradeVirtualMachine(scale));
        verifyNoInteractions(vmInstanceDao);
        verify(entityManager, never()).findById(eq(VirtualMachine.class), anyLong());
    }

    @Test
    public void upgradeWithoutAutomigrateAsksForNoMove() {
        UpgradeVMCmd upgrade = mock(UpgradeVMCmd.class);
        when(upgrade.getDetails()).thenReturn(new HashMap<>());
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);

        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.upgradeVirtualMachine(upgrade));
        verify(volumeApiService).checkCallerMayAutoMigrate(false);
    }

    @Test
    public void userCannotSetLeaseDirectly() throws Exception {
        doThrow(new PermissionDeniedException("the role denies setVirtualMachineLease")).when(accountManager)
                .checkApiAccess(any(Account.class), eq(VMLeaseManager.SET_LEASE_API));

        // deploy: the lease fields are refused before anything is created
        BaseDeployVMCmd deploy = mock(BaseDeployVMCmd.class);
        when(deploy.getLeaseDuration()).thenReturn(3);
        java.lang.reflect.Method create = UserVmManagerImpl.class.getDeclaredMethod("createVirtualMachine", BaseDeployVMCmd.class, DataCenter.class,
                Account.class, ServiceOffering.class, VirtualMachineTemplate.class, Hypervisor.HypervisorType.class, Long.class, Long.class, Long.class,
                List.class, List.class, Map.class, Volume.class, Snapshot.class, Map.class);
        create.setAccessible(true);
        java.lang.reflect.InvocationTargetException deployed = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> create.invoke(userVmManagerImpl, deploy, null, accountMock, mock(ServiceOffering.class), null, null, null, null, null,
                        null, null, null, null, null, null));
        assertTrue(String.valueOf(deployed.getCause()), deployed.getCause() instanceof PermissionDeniedException);
        assertTrue(deployed.getCause().getMessage(), deployed.getCause().getMessage().contains("leaseduration"));
        verify(serviceOfferingJoinDao, never()).findById(anyLong());

        when(deploy.getLeaseDuration()).thenReturn(null);
        when(deploy.getLeaseExpiryAction()).thenReturn(VMLeaseManager.ExpiryAction.DESTROY);
        deployed = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> create.invoke(userVmManagerImpl, deploy, null, accountMock,
                mock(ServiceOffering.class), null, null, null, null, null, null, null, null, null, null, null));
        assertTrue(String.valueOf(deployed.getCause()), deployed.getCause() instanceof PermissionDeniedException);

        // updateVirtualMachine
        doNothing().when(userVmManagerImpl).validateInputsAndPermissionForUpdateVirtualMachineCommand(updateVmCommand);
        when(updateVmCommand.getLeaseDuration()).thenReturn(10);
        PermissionDeniedException updated = assertThrows(PermissionDeniedException.class, () -> userVmManagerImpl.updateVirtualMachine(updateVmCommand));
        assertTrue(updated.getMessage(), updated.getMessage().contains("leaseduration"));
        verify(vmInstanceDetailsDao, never()).addDetail(anyLong(), anyString(), anyString(), anyBoolean());
        verify(userVmDao, never()).findById(anyLong());

        // a caller that may call setVirtualMachineLease passes them as before; leaving them out needs no access
        Mockito.reset(accountManager);
        userVmManagerImpl.refuseLeaseFieldsUnlessAllowed(5, VMLeaseManager.ExpiryAction.STOP);
        verify(accountManager).checkApiAccess(any(Account.class), eq(VMLeaseManager.SET_LEASE_API));
        Mockito.reset(accountManager);
        userVmManagerImpl.refuseLeaseFieldsUnlessAllowed(null, null);
        verifyNoInteractions(accountManager);
    }

    @Test
    public void detailsOfTheLeaseAndOfARestartAreNotSetThroughUpdateVirtualMachine() throws Exception {
        for (String name : VmDetailConstants.LIFECYCLE_STATE_DETAILS) {
            Mockito.reset(updateVmCommand);
            lenient().doNothing().when(userVmManagerImpl).validateInputsAndPermissionForUpdateVirtualMachineCommand(updateVmCommand);
            lenient().doReturn(new ArrayList<Long>()).when(userVmManagerImpl).getSecurityGroupIdList(updateVmCommand);
            lenient().when(updateVmCommand.getId()).thenReturn(vmId);
            lenient().when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
            lenient().when(updateVmCommand.getUserdataId()).thenReturn(null);
            lenient().when(updateVmCommand.getDetails()).thenReturn(new HashMap<>(Map.of(name, "x")));
            lenient().when(updateVmCommand.isCleanupDetails()).thenReturn(false);
            InvalidParameterValueException e = assertThrows(name, InvalidParameterValueException.class, () -> userVmManagerImpl.updateVirtualMachine(updateVmCommand));
            assertTrue(e.getMessage(), e.getMessage().contains("should not be included in details"));
        }
        verify(userVmDao, never()).saveDetails(any());
    }

    @Test
    public void forcedRebootKeepsTheSession() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Running);
        doReturn(vm).when(userVmManagerImpl).stopVirtualMachine(MOVING_VM_ID, false);
        when(vmLeaseManager.beginRestart(MOVING_VM_ID)).thenReturn("job:31");
        doReturn(new Pair<>(vm, new HashMap<>())).when(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), eq(7L), isNull(), anyMap(),
                isNull(), eq(false), eq(false), eq(false));

        assertEquals(vm, userVmManagerImpl.forceRebootVirtualMachine(vm, 7L, false));

        InOrder inOrder = Mockito.inOrder(vmLeaseManager, userVmManagerImpl);
        inOrder.verify(vmLeaseManager).beginRestart(MOVING_VM_ID);
        inOrder.verify(userVmManagerImpl).stopVirtualMachine(MOVING_VM_ID, false);
        inOrder.verify(userVmManagerImpl).startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), eq(7L), isNull(), anyMap(), isNull(), eq(false),
                eq(false), eq(false));
        inOrder.verify(vmLeaseManager).endRestart(MOVING_VM_ID, "job:31");

        Mockito.clearInvocations(vmLeaseManager);
        doThrow(new InsufficientServerCapacityException("the host is gone", com.cloud.host.Host.class, 7L)).when(userVmManagerImpl)
                .startVirtualMachine(eq(MOVING_VM_ID), isNull(), isNull(), eq(7L), isNull(), anyMap(), isNull(), eq(false), eq(false), eq(false));
        assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.forceRebootVirtualMachine(vm, 7L, false));
        verify(vmLeaseManager).endRestart(MOVING_VM_ID, "job:31");
    }

    private VolumeVO reinstallFixture(VirtualMachine.State state) {
        return reinstallFixture(state, Volume.State.Ready);
    }

    private VolumeVO reinstallFixture(VirtualMachine.State state, Volume.State rootState) {
        long currentTemplateId = 31L;
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getUuid()).thenReturn("reinstalled-vm");
        when(userVmVoMock.getAccountId()).thenReturn(2L);
        when(userVmVoMock.getState()).thenReturn(state);
        when(userVmVoMock.getTemplateId()).thenReturn(currentTemplateId);
        when(userVmVoMock.getDataCenterId()).thenReturn(1L);
        when(accountDao.findById(2L)).thenReturn(callerAccount);
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getId()).thenReturn(currentTemplateId);
        when(templateDao.findById(currentTemplateId)).thenReturn(template);
        when(templateDao.findByIdIncludingRemoved(currentTemplateId)).thenReturn(template);
        when(templateDataStoreDao.findByTemplateZoneReady(currentTemplateId, 1L)).thenReturn(mock(TemplateDataStoreVO.class));
        VolumeVO root = mock(VolumeVO.class);
        when(root.getTemplateId()).thenReturn(currentTemplateId);
        when(root.getSize()).thenReturn(10L << 30);
        when(root.getState()).thenReturn(rootState);
        lenient().when(vmInstanceDaoMock.lockRow(vmId, true)).thenReturn(mock(VMInstanceVO.class));
        when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(List.of(root));
        doReturn(null).when(userVmManagerImpl).getRootVolumeSizeForVmRestore(any(), any(), any(), any(), any(), eq(false));
        lenient().doThrow(new CloudRuntimeException("the old root volume cannot go")).when(volumeApiService).validateDestroyVolume(eq(root),
                eq(accountMock), anyBoolean(), anyBoolean());
        return root;
    }

    @Test
    public void aReinstallTakesTheExpungeOfAUserWithoutThePermissionToExpungeWhileADestroyExpunges() throws Exception {
        VolumeVO root = reinstallFixture(VirtualMachine.State.Stopped);

        assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, true, null));
        verify(volumeApiService).validateDestroyVolume(root, accountMock, true, true);

        destroyKeepsTheRecycleBin();
        assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, true, null));
        verify(volumeApiService).validateDestroyVolume(root, accountMock, true, false);
    }

    @Test
    public void reinstallRestartKeepsTheSession() throws Exception {
        reinstallFixture(VirtualMachine.State.Running);
        when(vmLeaseManager.beginRestart(vmId)).thenReturn("job:41");

        assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, false, null));

        InOrder inOrder = Mockito.inOrder(vmLeaseManager, virtualMachineManager);
        inOrder.verify(vmLeaseManager).beginRestart(vmId);
        inOrder.verify(virtualMachineManager).stop("reinstalled-vm");
        inOrder.verify(vmLeaseManager).endRestart(vmId, "job:41");
    }

    @Test
    public void reinstallOfAStoppedInstanceIsNoRestart() throws Exception {
        reinstallFixture(VirtualMachine.State.Stopped);

        assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, false, null));

        verify(vmLeaseManager, never()).beginRestart(anyLong());
        verify(virtualMachineManager, never()).stop(anyString());
    }

    @Test
    public void restartOfASessionIsAdmittedOnItsHostWithTheCoresItHolds() throws Exception {
        UserVmVO vm = stoppedKvmVm(VirtualMachine.State.Stopped);
        when(userVmDao.findById(MOVING_VM_ID)).thenReturn(vm);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findById(MOVING_VM_ID, 20L)).thenReturn(offering);
        HostVO host = mock(HostVO.class);
        when(host.getResourceState()).thenReturn(com.cloud.resource.ResourceState.Enabled);
        when(host.getStatus()).thenReturn(com.cloud.host.Status.Up);
        when(hostDao.findById(7L)).thenReturn(host);
        doNothing().when(userVmManagerImpl).validateStrictHostTagCheck(vm, host);
        CapacityManager capacityManager = mock(CapacityManager.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_capacityMgr", capacityManager);
        when(capacityManager.checkIfHostHasCpuCapabilityAndCapacity(host, offering, false, MOVING_VM_ID)).thenReturn(new Pair<>(true, false));

        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.startVirtualMachine(MOVING_VM_ID, null, null, 7L, null,
                new HashMap<>(), null, false, false, false));

        verify(capacityManager).checkIfHostHasCpuCapabilityAndCapacity(host, offering, false, MOVING_VM_ID);
        verify(capacityManager, never()).checkIfHostHasCpuCapabilityAndCapacity(any(), any(), anyBoolean());
    }

    @Test
    public void leaseDetailsAndTheRestartMarkAreRefusedAtDeploy() throws Exception {
        java.lang.reflect.Method create = UserVmManagerImpl.class.getDeclaredMethod("createVirtualMachine", BaseDeployVMCmd.class, DataCenter.class,
                Account.class, ServiceOffering.class, VirtualMachineTemplate.class, Hypervisor.HypervisorType.class, Long.class, Long.class, Long.class,
                List.class, List.class, Map.class, Volume.class, Snapshot.class, Map.class);
        create.setAccessible(true);
        for (String name : VmDetailConstants.LIFECYCLE_STATE_DETAILS) {
            java.lang.reflect.InvocationTargetException deployed = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> create.invoke(userVmManagerImpl, mock(BaseDeployVMCmd.class), null, accountMock, mock(ServiceOffering.class), null, null, null,
                            null, null, null, null, null, null, null, new HashMap<>(Map.of(name, "x"))));
            assertTrue(String.valueOf(deployed.getCause()), deployed.getCause() instanceof InvalidParameterValueException);
        }
        verify(serviceOfferingJoinDao, never()).findById(anyLong());
    }

    /**
     * Runs updateVirtualMachine with new details over the detail table, the real Instance DAO saving the whole set that
     * updateVirtualMachine read; {@code afterTheCopyIsRead} runs right after that read.
     */
    @SuppressWarnings("unchecked")
    private void updateDetailsOver(InstanceDetailTable table, Runnable afterTheCopyIsRead) throws Exception {
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        ServiceOffering offering = getSvcoffering(512);
        when(_serviceOfferingDao.findById(anyLong(), anyLong())).thenReturn((ServiceOfferingVO) offering);
        lenient().when(nicDao.listByVmId(anyLong())).thenReturn(List.of(mock(NicVO.class)));
        lenient().when(_networkDao.findById(anyLong())).thenReturn(networkMock);
        lenient().doNothing().when(_networkMgr).saveExtraDhcpOptions(anyString(), anyLong(), anyMap());
        lenient().doNothing().when(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);
        when(updateVmCommand.getUserdataId()).thenReturn(null);
        when(updateVmCommand.getDetails()).thenReturn(new HashMap<>(Map.of("keyboard", "us")));
        when(updateVmCommand.isCleanupDetails()).thenReturn(false);
        doNothing().when(userVmManagerImpl).verifyVmLimits(any(), anyMap());
        Map<String, String>[] set = new Map[1];
        Mockito.doAnswer(i -> {
            set[0] = i.getArgument(0);
            return null;
        }).when(userVmVoMock).setDetails(anyMap());
        lenient().when(userVmVoMock.getDetails()).thenAnswer(i -> set[0]);
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        Mockito.doAnswer(i -> {
            table.userVmDao.saveDetails((UserVmVO) i.getArgument(0));
            return null;
        }).when(userVmDao).saveDetails(any(UserVmVO.class));
        boolean[] first = {true};
        Mockito.doAnswer(i -> {
            Object copy = i.callRealMethod();
            if (first[0]) {
                first[0] = false;
                afterTheCopyIsRead.run();
            }
            return copy;
        }).when(table.detailsDao).listDetails(vmId);
        ReflectionTestUtils.setField(userVmManagerImpl, "vmInstanceDetailsDao", table.detailsDao);

        try (MockedStatic<com.cloud.utils.db.TransactionLegacy> txn = mockStatic(com.cloud.utils.db.TransactionLegacy.class)) {
            txn.when(com.cloud.utils.db.TransactionLegacy::currentTxn).thenReturn(mock(com.cloud.utils.db.TransactionLegacy.class));
            userVmManagerImpl.updateVirtualMachine(updateVmCommand);
        }
    }

    @Test
    public void detailsSavedFromAnEarlierCopyKeepARestartBegunAfterTheCopy() throws Exception {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, "keyboard", "de", true);
        table.put(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE, "2027-01-15 08:00:00", false);
        table.put(vmId, VmDetailConstants.INSTANCE_LEASE_EXECUTION, "PENDING", false);

        // a forced reboot begins between updateVirtualMachine's read of the details and its save
        updateDetailsOver(table, () -> table.detailsDao.addDetail(vmId, VmDetailConstants.RESTART_IN_PROGRESS, "job:7", false));

        assertEquals("job:7", table.get(vmId, VmDetailConstants.RESTART_IN_PROGRESS));
        assertEquals("2027-01-15 08:00:00", table.get(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE));
        assertEquals("PENDING", table.get(vmId, VmDetailConstants.INSTANCE_LEASE_EXECUTION));
        assertEquals("us", table.get(vmId, "keyboard"));
    }

    @Test
    public void detailsSavedFromAnEarlierCopyDoNotReviveARestartEndedAfterTheCopy() throws Exception {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, "keyboard", "de", true);
        table.put(vmId, VmDetailConstants.RESTART_IN_PROGRESS, "job:7", false);
        table.put(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE, "2027-01-15 08:00:00", false);

        // the restart ends, without the Instance running again, between the read and the save
        updateDetailsOver(table, () -> {
            table.detailsDao.removeDetail(vmId, VmDetailConstants.RESTART_IN_PROGRESS);
            table.detailsDao.removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE);
        });

        assertNull(table.get(vmId, VmDetailConstants.RESTART_IN_PROGRESS));
        assertNull(table.get(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE));
        assertEquals("us", table.get(vmId, "keyboard"));
    }

    @Test
    public void cleanupOfDetailsLeavesTheLifecycleState() throws Exception {
        for (Account.Type type : List.of(Account.Type.ADMIN, Account.Type.NORMAL)) {
            Mockito.clearInvocations(vmInstanceDetailsDao);
            when(callerAccount.getType()).thenReturn(type);
            configureDoNothingForMethodsThatWeDoNotWantToTest();
            ServiceOffering offering = getSvcoffering(512);
            lenient().when(_serviceOfferingDao.findById(anyLong(), anyLong())).thenReturn((ServiceOfferingVO) offering);
            when(updateVmCommand.isCleanupDetails()).thenReturn(true);
            lenient().doNothing().when(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);
            when(updateVmCommand.getUserdataId()).thenReturn(null);
            // shown rows, as a whole-set save that reinserted them used to write them
            when(vmInstanceDetailsDao.listDetails(vmId)).thenReturn(List.of(new VMInstanceDetailVO(vmId, "userdetail", "foo", true),
                    new VMInstanceDetailVO(vmId, VmDetailConstants.RESTART_IN_PROGRESS, "job:7", true),
                    new VMInstanceDetailVO(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE, "2027-01-15 08:00:00", true)));

            userVmManagerImpl.updateVirtualMachine(updateVmCommand);

            verify(vmInstanceDetailsDao).removeDetail(vmId, "userdetail");
            verify(vmInstanceDetailsDao, never()).removeDetail(vmId, VmDetailConstants.RESTART_IN_PROGRESS);
            verify(vmInstanceDetailsDao, never()).removeDetail(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE);
        }
    }

    @Test
    public void reinstallRestartHoldsTheSessionUntilTheInstanceRunsAgain() throws Exception {
        // a root volume that was never created is kept, so the reinstall goes from the stop straight to the start
        reinstallFixture(VirtualMachine.State.Running, Volume.State.Allocated);
        when(vmLeaseManager.beginRestart(vmId)).thenReturn("job:42");

        userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, false, null);

        InOrder inOrder = Mockito.inOrder(vmLeaseManager, virtualMachineManager);
        inOrder.verify(vmLeaseManager).beginRestart(vmId);
        inOrder.verify(virtualMachineManager).stop("reinstalled-vm");
        inOrder.verify(virtualMachineManager).start("reinstalled-vm", null);
        inOrder.verify(vmLeaseManager).endRestart(vmId, "job:42");
    }

    @Test
    public void unmanagedInstanceEndsItsLeaseSessionBeforeItIsRemoved() {
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        VMInstanceVO vm = mock(VMInstanceVO.class);
        when(vm.getId()).thenReturn(vmId);
        when(vm.getServiceOfferingId()).thenReturn(CUSTOM_OFFERING);
        when(vmInstanceDao.lockRow(vmId, true)).thenReturn(vm);
        ServiceOfferingVO sized = mock(ServiceOfferingVO.class);
        when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, CUSTOM_OFFERING)).thenReturn(sized);

        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallback.class))).thenAnswer(i -> ((TransactionCallback<?>) i.getArgument(0)).doInTransaction(null));
            assertSame("with the size it had", sized, userVmManagerImpl.unmanageVMFromDB(vmId));
        }

        InOrder inOrder = Mockito.inOrder(vmLeaseManager, vmInstanceDetailsDao, vmInstanceDao, _serviceOfferingDao);
        inOrder.verify(vmLeaseManager).endSession(vmId);
        inOrder.verify(vmInstanceDao).lockRow(vmId, true);
        inOrder.verify(_serviceOfferingDao).findByIdIncludingRemoved(vmId, CUSTOM_OFFERING);
        inOrder.verify(vmInstanceDetailsDao).removeDetails(vmId);
        inOrder.verify(vmInstanceDao).update(eq(vmId), any(VMInstanceVO.class));
    }

    private static final long NAMED_ACCOUNT_ID = 3L;

    private AccountVO accountNamed(String name) {
        AccountVO account = mock(AccountVO.class);
        lenient().when(account.getId()).thenReturn(NAMED_ACCOUNT_ID);
        lenient().when(account.getAccountName()).thenReturn(name);
        return account;
    }

    private UserVmVO instanceNamed(long id, String name) {
        UserVmVO vm = mock(UserVmVO.class);
        lenient().when(vm.getId()).thenReturn(id);
        lenient().when(vm.getDisplayName()).thenReturn(name);
        lenient().when(vm.getDisplayNameOrHostName()).thenReturn(name);
        return vm;
    }

    private GlobalLock lockOfInstanceNames() {
        GlobalLock lock = mock(GlobalLock.class);
        lenient().doReturn(lock).when(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        lenient().doNothing().when(userVmManagerImpl).unlockInstanceNames(lock);
        GlobalLock prefixLock = mock(GlobalLock.class);
        lenient().doReturn(prefixLock).when(userVmManagerImpl).lockInstanceNamePrefix(anyString());
        lenient().doNothing().when(userVmManagerImpl).unlockInstanceNames(prefixLock);
        return lock;
    }

    private void signInProviders(SignInProviderLinks.Link link, String... providerNames) {
        SignInProviderLinks links = mock(SignInProviderLinks.class);
        lenient().when(links.findAccountLink(NAMED_ACCOUNT_ID)).thenReturn(link);
        lenient().when(links.listProviderNames()).thenReturn(List.of(providerNames));
        userVmManagerImpl.setSignInProviderLinks(List.of(links));
    }

    private void aUserOfTheAccountSignsInThrough(User.Source source) {
        UserVO user = mock(UserVO.class);
        lenient().when(user.getSource()).thenReturn(source);
        lenient().when(userDao.listByAccount(NAMED_ACCOUNT_ID)).thenReturn(List.of(user));
    }

    @Test
    public void anAccountSigningInThroughAProviderWithoutALinkToItTakesNoPrefixOfItsOwn() {
        AccountVO owner = accountNamed("baneling100");
        lenient().when(accountDao.findAccountsByName("baneling100")).thenReturn(List.of(owner));
        aUserOfTheAccountSignsInThrough(User.Source.OAUTH2);
        signInProviders(null, "snucse", "bacchus");

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.instanceNamePrefix(owner));
        assertTrue(e.getMessage(), e.getMessage().contains("sign in once through your identity provider before creating instances"));

        userVmManagerImpl.setSignInProviderLinks(Collections.emptyList());
        e = assertThrows("no provider module is wired", InvalidParameterValueException.class, () -> userVmManagerImpl.instanceNamePrefix(owner));
        assertTrue(e.getMessage(), e.getMessage().contains("sign in once through your identity provider before creating instances"));
    }

    @Test
    public void anAccountAwaitingItsAdoptionByAProviderTakesNoPrefixOfItsOwn() {
        AccountVO owner = accountNamed("baneling100");
        lenient().when(accountDao.findAccountsByName("baneling100")).thenReturn(List.of(owner));
        aUserOfTheAccountSignsInThrough(User.Source.UNKNOWN);
        when(accountDetailsDao.findDetail(NAMED_ACCOUNT_ID, SignInProviderLinks.ADOPTION_MARK))
                .thenReturn(new AccountDetailVO(NAMED_ACCOUNT_ID, SignInProviderLinks.ADOPTION_MARK, "true"));
        userVmManagerImpl.setSignInProviderLinks(Collections.emptyList());

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.instanceNamePrefix(owner));

        assertTrue(e.getMessage(), e.getMessage().contains("sign in once through your identity provider before creating instances"));
    }

    @Test
    public void anAccountWhoseUsersSignInWithAPasswordKeepsItsOwnPrefix() {
        AccountVO owner = accountNamed("admin");
        when(accountDao.findAccountsByName("admin")).thenReturn(List.of(owner));
        aUserOfTheAccountSignsInThrough(User.Source.NATIVE);
        lenient().when(accountDetailsDao.findDetail(NAMED_ACCOUNT_ID, SignInProviderLinks.ADOPTION_MARK))
                .thenReturn(new AccountDetailVO(NAMED_ACCOUNT_ID, SignInProviderLinks.ADOPTION_MARK, "false"));
        userVmManagerImpl.setSignInProviderLinks(Collections.emptyList());

        assertEquals("admin", userVmManagerImpl.instanceNamePrefix(owner));
    }

    private UserVmVO instanceCreatedBeforePrefixesWithHostname(String hostName) {
        UserVmVO vm = mock(UserVmVO.class);
        lenient().when(vm.getId()).thenReturn(61L);
        lenient().when(vm.getHostName()).thenReturn(hostName);
        lenient().when(vm.getDisplayNameOrHostName()).thenReturn(hostName);
        lenient().when(vm.getState()).thenReturn(VirtualMachine.State.Stopped);
        return vm;
    }

    @Test
    public void onlyARootAdminChangesTheHostnameOfAnInstanceCreatedBeforePrefixes() {
        UserVmVO legacy = instanceCreatedBeforePrefixesWithHostname("web");
        lenient().when(accountManager.isRootAdmin(anyLong())).thenReturn(false);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.checkVirtualMachineUpdate(legacy, null, "snucse-alice-web", null, null, null));

        assertTrue(e.getMessage(), e.getMessage().contains("root admin"));
        userVmManagerImpl.checkVirtualMachineUpdate(legacy, null, "web", null, null, null);
        verify(userVmManagerImpl, never()).checkSshNameFree(anyString(), any());
    }

    @Test
    public void aRootAdminChangesTheHostnameOfAnInstanceCreatedBeforePrefixesOnlyToAFreeSshName() {
        UserVmVO legacy = instanceCreatedBeforePrefixesWithHostname("web");
        when(accountManager.isRootAdmin(anyLong())).thenReturn(true);
        doThrow(new InvalidParameterValueException("The SSH name snucse-alice-web is taken")).when(userVmManagerImpl).checkSshNameFree("snucse-alice-web", 61L);
        doNothing().when(userVmManagerImpl).checkSshNameFree("web2", 61L);

        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.checkVirtualMachineUpdate(legacy, null, "snucse-alice-web", null, null, null));
        userVmManagerImpl.checkVirtualMachineUpdate(legacy, null, "web2", null, null, null);

        verify(userVmManagerImpl).checkSshNameFree("web2", 61L);
    }

    @Test
    public void anAccountLinkedToASignInProviderNamesItsInstancesAfterTheProviderAndTheIdOfItsUser() {
        signInProviders(new SignInProviderLinks.Link("snucse", "baneling100"), "snucse", "bacchus");
        assertEquals("snucse-baneling100", userVmManagerImpl.instanceNamePrefix(accountNamed("baneling100")));

        signInProviders(new SignInProviderLinks.Link("bacchus", "whnbaek@bacchus.snucse.org"), "snucse", "bacchus");
        assertEquals("bacchus-whnbaek", userVmManagerImpl.instanceNamePrefix(accountNamed("whnbaek@bacchus.snucse.org")));
        verifyNoInteractions(accountDao);
    }

    @Test
    public void withoutASignInProviderEveryAccountNamesItsInstancesAfterItself() {
        AccountVO owner = accountNamed("Admin");
        when(accountDao.findAccountsByName("Admin")).thenReturn(List.of(owner));

        assertEquals("admin", userVmManagerImpl.instanceNamePrefix(owner));
    }

    @Test
    public void anAccountWithoutALinkedUserCannotNameInstancesAfterAProviderAnotherAccountOrANameThatIsNoWord() {
        signInProviders(null, "snucse", "bacchus");
        AccountVO provider = accountNamed("snucse");
        lenient().when(accountDao.findAccountsByName("snucse")).thenReturn(List.of(provider));
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.instanceNamePrefix(provider));
        assertTrue(e.getMessage(), e.getMessage().contains("Account snucse "));

        AccountVO admin = accountNamed("admin");
        AccountVO other = mock(AccountVO.class);
        when(other.getId()).thenReturn(9L);
        when(other.getAccountName()).thenReturn("ADMIN");
        when(accountDao.findAccountsByName("admin")).thenReturn(List.of(admin, other));
        e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.instanceNamePrefix(admin));
        assertTrue(e.getMessage(), e.getMessage().contains("Account admin "));

        AccountVO address = accountNamed("someone@example.org");
        lenient().when(accountDao.findAccountsByName("someone@example.org")).thenReturn(List.of(address));
        e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.instanceNamePrefix(address));
        assertTrue(e.getMessage(), e.getMessage().contains("Account someone@example.org "));
    }

    @Test
    public void aNewInstanceTakesTheFirstFreeVmNumberChosenUnderTheLockOfItsOwnersNames() {
        AccountVO owner = accountNamed("admin");
        when(accountDao.findAccountsByName("admin")).thenReturn(List.of(owner));
        GlobalLock lock = lockOfInstanceNames();
        List<UserVmVO> instances = List.of(instanceNamed(20L, "VM-0"), instanceNamed(21L, "vm-2"));
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(instances);
        Map<String, String> details = new HashMap<>();

        UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, null, null, details);

        assertEquals("VM-1", names.getName());
        assertEquals("the hostname does not follow the name", "admin-vm-0", names.getHostName());
        assertEquals("admin", details.get(VmDetailConstants.SSH_NAME_PREFIX));
        verify(userVmManagerImpl, never()).unlockInstanceNames(lock);
        names.close();
        InOrder order = Mockito.inOrder(userVmManagerImpl, userVmDao);
        order.verify(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        order.verify(userVmDao).listByAccountId(NAMED_ACCOUNT_ID);
        order.verify(userVmManagerImpl).unlockInstanceNames(lock);
    }

    @Test
    public void theNameAskedForIsTheVisibleNameUnlessADisplayNameIsAsked() {
        AccountVO owner = accountNamed("admin");
        when(accountDao.findAccountsByName("admin")).thenReturn(List.of(owner));
        lockOfInstanceNames();
        List<UserVmVO> instances = List.of(instanceNamed(20L, "db"));
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(instances);

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "Web", null, new HashMap<>())) {
            assertEquals("Web", names.getName());
            assertEquals("admin-vm-0", names.getHostName());
        }
        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "ignored", "Api-1", new HashMap<>())) {
            assertEquals("Api-1", names.getName());
            assertEquals("admin-vm-0", names.getHostName());
        }
    }

    @Test
    public void aNameTheOwnerHasRegardlessOfCaseOrAnInvalidOrTooLongNameIsRefusedAtDeploy() {
        signInProviders(new SignInProviderLinks.Link("bacchus", "a".repeat(34) + "@bacchus.snucse.org"), "bacchus");
        AccountVO owner = accountNamed("a".repeat(34) + "@bacchus.snucse.org");
        GlobalLock lock = lockOfInstanceNames();
        List<UserVmVO> instances = List.of(instanceNamed(20L, "web"));
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(instances);
        Map<String, String> details = new HashMap<>();

        for (String name : List.of("WEB", "web_1", "-web", "n".repeat(21))) {
            InvalidParameterValueException e = assertThrows(name, InvalidParameterValueException.class,
                    () -> userVmManagerImpl.nameNewInstance(owner, name, null, details));
            assertTrue(e.getMessage(), e.getMessage().contains(name));
        }
        assertTrue(details.isEmpty());
        verify(userVmManagerImpl, times(4)).unlockInstanceNames(lock);

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "n".repeat(20), null, details)) {
            assertEquals(63, InstanceNames.sshName(names.getPrefix(), names.getName()).length());
            assertEquals(names.getPrefix() + "-vm-0", names.getHostName());
        }
    }

    @Test
    public void aPrefixARootAdminPassesNamesTheInstanceAndOnlyARootAdminMayPassOne() throws Exception {
        AccountVO owner = accountNamed("PrjAcct-team-1");
        lockOfInstanceNames();
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        Map<String, String> details = new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "team"));
        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, details)) {
            assertEquals("team-vm-0", names.getHostName());
        }
        verify(userVmManagerImpl, never()).instanceNamePrefix(any());

        java.lang.reflect.Method create = Arrays.stream(UserVmManagerImpl.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("createVirtualMachine") && m.getParameterCount() == 35).findFirst().orElseThrow();
        create.setAccessible(true);
        Object[] args = new Object[35];
        args[5] = owner;
        args[18] = callerAccount;
        args[24] = new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "snucse-baneling100"));
        args[29] = false;
        when(accountManager.isRootAdmin(callerAccount.getId())).thenReturn(false);
        CallContext.current().putContextParameter(UserVmManagerImpl.NAMES_AFTER_ACCOUNT, Boolean.TRUE);
        java.lang.reflect.InvocationTargetException refused;
        try {
            refused = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> create.invoke(userVmManagerImpl, args));
        } finally {
            CallContext.current().removeContextParameter(UserVmManagerImpl.NAMES_AFTER_ACCOUNT);
        }
        assertTrue(String.valueOf(refused.getCause()), refused.getCause() instanceof InvalidParameterValueException);
        assertTrue(refused.getCause().getMessage(), refused.getCause().getMessage().contains(VmDetailConstants.SSH_NAME_PREFIX));
    }

    @Test
    public void theNamePrefixIsStoredAsADetailThatIsNotDisplayed() {
        Map<String, String> details = new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "admin", "keyboard", "us"));
        assertEquals(List.of(VmDetailConstants.SSH_NAME_PREFIX), userVmManagerImpl.hiddenDeployDetails(details));

        details.put(VmDetailConstants.NAME_ON_HYPERVISOR, "i-3-7-web");
        assertEquals(new HashSet<>(List.of(VmDetailConstants.SSH_NAME_PREFIX, VmDetailConstants.NAME_ON_HYPERVISOR)),
                new HashSet<>(userVmManagerImpl.hiddenDeployDetails(details)));
        assertTrue(userVmManagerImpl.hiddenDeployDetails(new HashMap<>(Map.of("keyboard", "us"))).isEmpty());
    }

    /**
     * An Instance of {@link #NAMED_ACCOUNT_ID} with the name, named under the prefix (null for one created before Instances had
     * prefixes), whose ROOT volume has the given name, next to an Instance named "Db".
     */
    private VolumeVO instanceNamedUnderAPrefix(String prefix, String name, String rootName) {
        when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getAccountId()).thenReturn(NAMED_ACCOUNT_ID);
        lenient().when(userVmVoMock.getDisplayName()).thenReturn(name);
        lenient().when(userVmVoMock.getDisplayNameOrHostName()).thenReturn(name);
        lenient().when(userVmVoMock.getHostName()).thenReturn(prefix == null ? "legacy-host" : prefix + "-" + name.toLowerCase());
        lenient().when(vmInstanceDetailsDao.findSshNamePrefix(vmId)).thenReturn(prefix);
        lenient().when(_serviceOfferingDao.findById(anyLong(), anyLong())).thenReturn(getSvcoffering(512));
        VolumeVO root = mock(VolumeVO.class);
        lenient().when(root.getId()).thenReturn(70L);
        lenient().when(root.getName()).thenReturn(rootName);
        lenient().when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(List.of(root));
        List<UserVmVO> instances = List.of(instanceNamed(vmId, name), instanceNamed(30L, "Db"));
        lenient().when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(instances);
        return root;
    }

    private void rename(String displayName, String hostName) throws Exception {
        userVmManagerImpl.updateVirtualMachine(vmId, displayName, null, null, null, null, null, null, null, null, null, null, null, hostName, null, null, null);
    }

    private void verifyStored(String displayName, String hostName) {
        verify(userVmDao).updateVM(eq(vmId), eq(displayName), anyBoolean(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), any(),
                eq(hostName), any());
    }

    private void verifyNotStored() {
        verify(userVmDao, never()).updateVM(anyLong(), any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), any(), any(),
                any());
    }

    @Test
    public void anInstanceIsRenamedUnderTheLockOfItsOwnersNamesAndItsRootVolumeFollows() throws Exception {
        VolumeVO root = instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        GlobalLock lock = lockOfInstanceNames();

        rename("Api", null);

        verifyStored("Api", null);
        verify(root).setName("Api-ROOT");
        verify(volumeDaoMock).update(70L, root);
        InOrder order = Mockito.inOrder(userVmManagerImpl, userVmDao, volumeDaoMock);
        order.verify(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        order.verify(userVmDao).listByAccountId(NAMED_ACCOUNT_ID);
        order.verify(userVmDao).updateVM(eq(vmId), eq("Api"), anyBoolean(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), any(),
                any(), any());
        order.verify(volumeDaoMock).update(70L, root);
        order.verify(userVmManagerImpl).unlockInstanceNames(lock);
    }

    @Test
    public void aNameAnotherInstanceOfTheAccountHasRegardlessOfCaseIsRefusedOnRename() throws Exception {
        VolumeVO root = instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        lockOfInstanceNames();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> rename("DB", null));

        assertTrue(e.getMessage(), e.getMessage().contains("DB"));
        verifyNotStored();
        verify(root, never()).setName(anyString());
    }

    @Test
    public void aRenameChangingOnlyTheCaseKeepsTheInstanceItsOwnName() throws Exception {
        VolumeVO root = instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        lockOfInstanceNames();

        rename("Web", null);

        verifyStored("Web", null);
        verify(root).setName("Web-ROOT");
    }

    @Test
    public void aRootVolumeNamedOtherwiseThanAfterTheInstanceKeepsItsNameOnRename() throws Exception {
        instanceNamedUnderAPrefix("admin", "web", "ROOT-1");
        List<VolumeVO> roots = new ArrayList<>();
        for (String rootName : List.of("ROOT-1", "mydisk", "web-root", "web-ROOT-1")) {
            VolumeVO root = mock(VolumeVO.class);
            when(root.getName()).thenReturn(rootName);
            roots.add(root);
        }
        when(volumeDaoMock.findByInstanceAndType(vmId, Volume.Type.ROOT)).thenReturn(roots);
        lockOfInstanceNames();

        rename("Api", null);

        verifyStored("Api", null);
        for (VolumeVO root : roots) {
            verify(root, never()).setName(anyString());
        }
        verify(volumeDaoMock, never()).update(anyLong(), any(VolumeVO.class));
    }

    @Test
    public void aNewNameMustKeepTheSshNameOfAnInstanceWithinAHostnamesLength() throws Exception {
        instanceNamedUnderAPrefix("bacchus-" + "a".repeat(34), "web", "web-ROOT");
        lockOfInstanceNames();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> rename("n".repeat(21), null));
        assertTrue(e.getMessage(), e.getMessage().contains(" 20 "));
        verifyNotStored();

        rename("n".repeat(20), null);
        verifyStored("n".repeat(20), null);
    }

    @Test
    public void theHostnameOfAnInstanceNamedUnderAPrefixIsFixed() throws Exception {
        instanceNamedUnderAPrefix("admin", "web", "web-ROOT");

        assertThrows(InvalidParameterValueException.class, () -> rename(null, "admin-other"));
        verifyNotStored();

        rename(null, "admin-web");
        verifyStored("web", null);
    }

    @Test
    public void anInstanceCreatedBeforePrefixesKeepsItsHostnameEditableAndItsNameUnderTheSameRules() throws Exception {
        VolumeVO root = instanceNamedUnderAPrefix(null, "My VM", "ROOT-1");
        lockOfInstanceNames();

        rename("My VM", null);
        verifyStored("My VM", null);
        assertThrows(InvalidParameterValueException.class, () -> rename("my vm 2", null));
        assertThrows(InvalidParameterValueException.class, () -> rename("db", null));
        assertThrows(InvalidParameterValueException.class, () -> rename("n".repeat(31), null));

        rename("n".repeat(30), null);
        verifyStored("n".repeat(30), null);
        assertThrows("only a root admin changes a hostname", InvalidParameterValueException.class, () -> rename(null, "newhost"));
        when(accountManager.isRootAdmin(anyLong())).thenReturn(true);
        rename(null, "newhost");
        verifyStored("My VM", "newhost");
        verify(root, never()).setName(anyString());
    }

    /** Reinstalls a Stopped Instance with the display name, up to the usage event of its new ROOT volume, and returns that volume. */
    @SuppressWarnings("unchecked")
    private VolumeVO reinstallNaming(String displayName, String prefix) throws Exception {
        VolumeVO oldRoot = reinstallFixture(VirtualMachine.State.Stopped);
        doNothing().when(volumeApiService).validateDestroyVolume(eq(oldRoot), eq(accountMock), anyBoolean(), anyBoolean());
        lenient().when(userVmVoMock.getDisplayName()).thenReturn(displayName);
        lenient().when(vmInstanceDetailsDao.findSshNamePrefix(vmId)).thenReturn(prefix);
        Volume duplicate = mock(Volume.class);
        when(duplicate.getId()).thenReturn(71L);
        when(volumeOrchestrationService.allocateDuplicateVolume(oldRoot, null, null)).thenReturn(duplicate);
        VolumeVO newRoot = mock(VolumeVO.class);
        lenient().when(newRoot.getId()).thenReturn(71L);
        when(volumeDaoMock.findById(71L)).thenReturn(newRoot);
        doReturn(null).when(userVmManagerImpl).getRootVolumeSizeForVmRestore(any(), any(), any(), any(), any(), eq(true));
        UsageEventDao usageEvents = mock(UsageEventDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_usageEventDao", usageEvents);
        when(usageEvents.persist(any())).thenThrow(new CloudRuntimeException("stop after the new root volume"));

        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallbackWithException.class)))
                    .thenAnswer(i -> ((TransactionCallbackWithException<Object, RuntimeException>) i.getArgument(0)).doInTransaction(null));
            assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, null, null, false, null));
        }
        verify(usageEvents).persist(any());
        return newRoot;
    }

    @Test
    public void theNewRootVolumeOfAReinstallIsNamedAfterTheInstance() throws Exception {
        VolumeVO newRoot = reinstallNaming("Web-1", "admin");

        InOrder order = Mockito.inOrder(newRoot, volumeDaoMock);
        order.verify(newRoot).setName("Web-1-ROOT");
        order.verify(volumeDaoMock).update(71L, newRoot);
    }

    @Test
    public void theNewRootVolumeOfAReinstallOfAnInstanceNotNamedUnderAPrefixKeepsTheNameItWasGiven() throws Exception {
        VolumeVO newRoot = reinstallNaming("Web-1", null);

        verify(newRoot, never()).setName(anyString());
        verify(volumeDaoMock, never()).update(anyLong(), any(VolumeVO.class));
    }

    /** Runs updateVirtualMachine for a caller of the type with the details over the detail table. */
    @SuppressWarnings("unchecked")
    private void updateDetailsAs(Account.Type callerType, InstanceDetailTable table, Map<String, String> details, boolean cleanup) throws Exception {
        when(callerAccount.getType()).thenReturn(callerType);
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        lenient().when(_serviceOfferingDao.findById(anyLong(), anyLong())).thenReturn(getSvcoffering(512));
        lenient().doNothing().when(userVmManagerImpl).updateDisplayVmFlag(false, vmId, userVmVoMock);
        lenient().when(updateVmCommand.getUserdataId()).thenReturn(null);
        lenient().when(updateVmCommand.getDetails()).thenReturn(details);
        lenient().when(updateVmCommand.isCleanupDetails()).thenReturn(cleanup);
        lenient().doNothing().when(userVmManagerImpl).verifyVmLimits(any(), anyMap());
        Map<String, String>[] set = new Map[1];
        lenient().doAnswer(i -> {
            set[0] = i.getArgument(0);
            return null;
        }).when(userVmVoMock).setDetails(anyMap());
        lenient().when(userVmVoMock.getDetails()).thenAnswer(i -> set[0]);
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().doAnswer(i -> {
            table.userVmDao.saveDetails((UserVmVO) i.getArgument(0));
            return null;
        }).when(userVmDao).saveDetails(any(UserVmVO.class));
        ReflectionTestUtils.setField(userVmManagerImpl, "vmInstanceDetailsDao", table.detailsDao);

        try (MockedStatic<com.cloud.utils.db.TransactionLegacy> txn = mockStatic(com.cloud.utils.db.TransactionLegacy.class)) {
            txn.when(com.cloud.utils.db.TransactionLegacy::currentTxn).thenReturn(mock(com.cloud.utils.db.TransactionLegacy.class));
            userVmManagerImpl.updateVirtualMachine(updateVmCommand);
        }
    }

    private static VMInstanceDetailVO detailOf(InstanceDetailTable table, String name) {
        return table.detailsDao.listDetails(vmId).stream().filter(d -> d.getName().equals(name)).findFirst().orElse(null);
    }

    @Test
    public void aUserCannotGiveAnInstanceANamePrefix() {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, "keyboard", "de", true);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, table,
                new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "snucse-baneling100")), false));

        assertTrue(e.getMessage(), e.getMessage().contains(VmDetailConstants.SSH_NAME_PREFIX));
        assertNull(table.get(vmId, VmDetailConstants.SSH_NAME_PREFIX));
    }

    @Test
    public void aUserCannotChangeTheNamePrefixOfAnInstance() {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, table,
                new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "snucse-baneling100")), false));

        assertTrue(e.getMessage(), e.getMessage().contains(VmDetailConstants.SSH_NAME_PREFIX));
        assertEquals("admin", table.get(vmId, VmDetailConstants.SSH_NAME_PREFIX));
    }

    @Test
    public void theDetailsAUserOrARootAdminSavesOrCleansUpKeepTheNamePrefixUndisplayed() throws Exception {
        for (Account.Type type : List.of(Account.Type.NORMAL, Account.Type.ADMIN)) {
            InstanceDetailTable table = new InstanceDetailTable();
            table.put(vmId, "keyboard", "de", true);
            table.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);
            updateDetailsAs(type, table, new HashMap<>(Map.of("keyboard", "us")), false);
            assertEquals(type.name(), "us", table.get(vmId, "keyboard"));
            assertEquals(type.name(), "admin", table.get(vmId, VmDetailConstants.SSH_NAME_PREFIX));
            assertFalse(type.name(), detailOf(table, VmDetailConstants.SSH_NAME_PREFIX).isDisplay());
        }

        for (Account.Type type : List.of(Account.Type.NORMAL, Account.Type.ADMIN)) {
            InstanceDetailTable table = new InstanceDetailTable();
            table.put(vmId, "keyboard", "de", true);
            table.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);
            updateDetailsAs(type, table, null, true);
            assertNull(type.name(), table.get(vmId, "keyboard"));
            assertEquals(type.name(), "admin", table.get(vmId, VmDetailConstants.SSH_NAME_PREFIX));
        }

        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);
        updateDetailsAs(Account.Type.ADMIN, table, new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "other")), false);
        assertEquals("admin", table.get(vmId, VmDetailConstants.SSH_NAME_PREFIX));
    }

    @Test
    public void aProjectsInstancesAreNamedAfterTheProject() {
        AccountVO project = accountNamed("PrjAcct-team-12");
        when(project.getType()).thenReturn(Account.Type.PROJECT);
        ProjectVO team = mock(ProjectVO.class);
        when(team.getId()).thenReturn(12L);
        when(projectDao.findByProjectAccountId(NAMED_ACCOUNT_ID)).thenReturn(team);

        assertEquals("project-12", userVmManagerImpl.instanceNamePrefix(project));
        verifyNoInteractions(accountDao);
    }

    @Test
    public void aPrefixThatInstancesOfAnotherAccountCarryIsRefusedNamingThatAccount() {
        AccountVO owner = accountNamed("ops");
        when(accountDao.findAccountsByName("ops")).thenReturn(List.of(owner));
        GlobalLock lock = lockOfInstanceNames();
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        VMInstanceDetailVO ofTheRenamedAccount = new VMInstanceDetailVO(40L, VmDetailConstants.SSH_NAME_PREFIX, "ops", false);
        VMInstanceDetailVO ofTheOwner = new VMInstanceDetailVO(41L, VmDetailConstants.SSH_NAME_PREFIX, "ops", false);
        VMInstanceDetailVO ofARemovedInstance = new VMInstanceDetailVO(42L, VmDetailConstants.SSH_NAME_PREFIX, "ops", false);
        when(vmInstanceDetailsDao.listBySshNamePrefix("ops")).thenReturn(List.of(ofTheRenamedAccount, ofTheOwner, ofARemovedInstance));
        UserVmVO renamedAccountsInstance = mock(UserVmVO.class);
        lenient().when(renamedAccountsInstance.getId()).thenReturn(40L);
        when(renamedAccountsInstance.getAccountId()).thenReturn(9L);
        UserVmVO ownersInstance = mock(UserVmVO.class);
        lenient().when(ownersInstance.getId()).thenReturn(41L);
        when(ownersInstance.getAccountId()).thenReturn(NAMED_ACCOUNT_ID);
        instancesById(renamedAccountsInstance, ownersInstance);
        AccountVO renamed = mock(AccountVO.class);
        when(renamed.getAccountName()).thenReturn("ops2");
        when(accountDao.findByIdIncludingRemoved(9L)).thenReturn(renamed);
        Map<String, String> details = new HashMap<>();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.nameNewInstance(owner, "web", null,
                details));

        assertTrue(e.getMessage(), e.getMessage().contains("ops2"));
        assertTrue(details.isEmpty());
        verify(userVmManagerImpl).unlockInstanceNames(lock);
        InOrder order = Mockito.inOrder(userVmManagerImpl, vmInstanceDetailsDao);
        order.verify(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        order.verify(userVmManagerImpl).lockInstanceNamePrefix("ops");
        order.verify(vmInstanceDetailsDao).listBySshNamePrefix("ops");
        verify(userVmDao, never()).findById(40L);

        when(vmInstanceDetailsDao.listBySshNamePrefix("ops")).thenReturn(List.of(ofTheOwner, ofARemovedInstance));
        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, details)) {
            assertEquals("ops-vm-0", names.getHostName());
        }
    }

    @Test
    public void aDeploymentAUserAsksForNamesTheInstanceAfterItsAccountWhileItLasts() throws Exception {
        DeployVMCmd deployVMCmd = new DeployVMCmd();
        ReflectionTestUtils.setField(deployVMCmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(deployVMCmd, "templateId", templateId);
        ReflectionTestUtils.setField(deployVMCmd, "serviceOfferingId", serviceOfferingId);
        deployVMCmd._accountService = accountService;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        when(serviceOffering.getState()).thenReturn(ServiceOffering.State.Active);
        when(entityManager.findById(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(templateMock.getTemplateType()).thenReturn(Storage.TemplateType.VNF);
        when(templateMock.isDeployAsIs()).thenReturn(false);
        when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateMock.getUserDataId()).thenReturn(null);
        Mockito.doNothing().when(vnfTemplateManager).validateVnfApplianceNics(any(), nullable(List.class), nullable(Map.class));
        when(serviceOfferingJoinDao.findById(anyLong())).thenReturn(Mockito.mock(ServiceOfferingJoinVO.class));
        when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);
        boolean[] named = {false};
        Mockito.doAnswer(i -> {
            named[0] = userVmManagerImpl.namesInstancesAfterAccount();
            return userVmVoMock;
        }).when(userVmManagerImpl).createBasicSecurityGroupVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any());

        userVmManagerImpl.createVirtualMachine(deployVMCmd);

        assertTrue(named[0]);
        assertFalse(userVmManagerImpl.namesInstancesAfterAccount());
    }

    @Test
    public void aDeploymentFromABackupAUserAsksForNamesTheInstanceAfterItsAccount() throws Exception {
        Long backupId = 11L;
        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "backupId", backupId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(mock(ServiceOfferingVO.class));
        when(_dcDao.findById(zoneId)).thenReturn(mock(DataCenterVO.class));
        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(1L);
        when(backupDao.findById(backupId)).thenReturn(backup);
        when(userVmDao.findByIdIncludingRemoved(1L)).thenReturn(new UserVmVO());
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateDao.findById(templateId)).thenReturn(template);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(new VmDiskInfo(mock(DiskOfferingVO.class), 10L, 1000L, 2000L));
        when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);
        UserVmVO createdVm = mock(UserVmVO.class);
        boolean[] named = {false};
        Mockito.doAnswer(i -> {
            named[0] = userVmManagerImpl.namesInstancesAfterAccount();
            return createdVm;
        }).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());

        userVmManagerImpl.allocateVMFromBackup(cmd);

        assertTrue(named[0]);
        assertFalse(userVmManagerImpl.namesInstancesAfterAccount());
    }

    @Test
    public void theValidationInstanceOfABackupKeepsTheNamesItsCreatorGives() throws Exception {
        long backupId = 12L;
        BackupVO backup = mock(BackupVO.class);
        when(backupDao.findById(backupId)).thenReturn(backup);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(1L);
        when(backup.getAccountId()).thenReturn(accountId);
        DataCenterVO zone = mock(DataCenterVO.class);
        when(zone.getId()).thenReturn(zoneId);
        when(_dcDao.findById(zoneId)).thenReturn(zone);
        when(userVmDao.findByIdIncludingRemoved(1L)).thenReturn(new UserVmVO());
        when(backup.getDetail(ApiConstants.SERVICE_OFFERING_ID)).thenReturn("offering-uuid");
        when(_serviceOfferingDao.findByUuid("offering-uuid")).thenReturn(mock(ServiceOfferingVO.class));
        when(backup.getDetail(ApiConstants.TEMPLATE_ID)).thenReturn("template-uuid");
        when(templateDao.findByUuidIncludingRemoved("template-uuid")).thenReturn(mock(VMTemplateVO.class));
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(new VmDiskInfo(mock(DiskOfferingVO.class), 10L, 1000L, 2000L));
        when(_networkDao.findByZoneIdAndAccountIdAndGuestTypeAndName(eq(zoneId), eq(Account.ACCOUNT_ID_SYSTEM), eq(Network.GuestType.Shared), anyString()))
                .thenReturn(networkMock);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        UserVmVO createdVm = mock(UserVmVO.class);
        when(createdVm.getId()).thenReturn(2L);
        when(userVmDao.findById(2L)).thenReturn(mock(UserVmVO.class));
        boolean[] named = {true};
        Mockito.doAnswer(i -> {
            named[0] = userVmManagerImpl.namesInstancesAfterAccount();
            return createdVm;
        }).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), anyBoolean(), any(), any(), any(), any(), any());

        userVmManagerImpl.allocateVMForValidation(backupId, Hypervisor.HypervisorType.KVM);

        assertFalse(named[0]);
    }

    @Test
    public void anInstanceItsCreatorNamesKeepsTheNamesItIsGivenWithoutAPrefix() {
        Map<String, String> details = new HashMap<>(Map.of("keyboard", "us"));

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameInstance(accountNamed("PrjAcct-team-1"), "cluster-control-18a3b0c4d5e6f",
                null, details)) {
            assertEquals("cluster-control-18a3b0c4d5e6f", names.getHostName());
            assertNull(names.getName());
        }

        assertEquals(Map.of("keyboard", "us"), details);
        verify(userVmManagerImpl, never()).nameNewInstance(any(), any(), any(), any());
        verify(userVmManagerImpl, never()).lockInstanceNames(anyLong());
    }

    @Test
    public void anInstanceItsCreatorNamesCarriesNoNamePrefixEvenFromARootAdmin() throws Exception {
        java.lang.reflect.Method create = Arrays.stream(UserVmManagerImpl.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("createVirtualMachine") && m.getParameterCount() == 35).findFirst().orElseThrow();
        create.setAccessible(true);
        Object[] args = new Object[35];
        args[5] = accountNamed("admin");
        args[18] = callerAccount;
        args[24] = new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, "admin"));
        args[29] = false;
        lenient().when(accountManager.isRootAdmin(callerAccount.getId())).thenReturn(true);

        java.lang.reflect.InvocationTargetException refused = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> create.invoke(userVmManagerImpl, args));

        assertTrue(String.valueOf(refused.getCause()), refused.getCause() instanceof InvalidParameterValueException);
        assertTrue(refused.getCause().getMessage(), refused.getCause().getMessage().contains(VmDetailConstants.SSH_NAME_PREFIX));
    }

    @Test
    public void anInstanceTakesNoNamePrefixFromItsTemplate() {
        assertEquals(Map.of("rootDiskController", "virtio"),
                UserVmManagerImpl.detailsTakenFromTemplate(Map.of("rootDiskController", "virtio", VmDetailConstants.SSH_NAME_PREFIX, "snucse-baneling100")));
        assertTrue(UserVmManagerImpl.detailsTakenFromTemplate(null).isEmpty());
    }

    /** The Instance {@link #vmId}, named "web" under the prefix (none when null), in an account other than {@link #NAMED_ACCOUNT_ID}. */
    private void instanceToMove(String prefix) {
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getAccountId()).thenReturn(8L);
        lenient().when(userVmVoMock.getDisplayName()).thenReturn("web");
        lenient().when(userVmVoMock.getDisplayNameOrHostName()).thenReturn("web");
        lenient().when(userVmVoMock.getHostName()).thenReturn(prefix == null ? "web" : prefix + "-web");
        lenient().when(vmInstanceDetailsDao.findSshNamePrefix(vmId)).thenReturn(prefix);
    }

    private org.mockito.stubbing.Answer<VMInstanceVO> lockOfTheMovedRow = i -> userVmVoMock;

    /** Moves the Instance to the account, the steps that change its owner left out. */
    private void moveTo(AccountVO newAccount) throws Exception {
        Mockito.doReturn(true).when(accountManager).isRootAdmin(Mockito.anyLong());
        Mockito.doReturn(userVmVoMock).when(userVmDao).findById(Mockito.anyLong());
        Mockito.doReturn(null).when(assignVmCmdMock).getProjectId();
        Mockito.doReturn(true).when(assignVmCmdMock).isSkipNetwork();
        Mockito.doReturn(new LinkedList<VolumeVO>()).when(volumeDaoMock).findByInstance(Mockito.anyLong());
        Mockito.doReturn(newAccount).when(accountManager).finalizeOwner(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.doReturn(domainVoMock).when(domainDaoMock).findById(Mockito.anyLong());
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        Mockito.doNothing().when(userVmManagerImpl).verifyResourceLimitsForAccountAndStorage(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any());
        Mockito.lenient().doNothing().when(userVmManagerImpl).executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        Mockito.lenient().doNothing().when(userVmManagerImpl).updateDhcpEntriesOwner(userVmVoMock);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDaoMock);
        lenient().when(vmInstanceDaoMock.lockRow(anyLong(), eq(true))).thenAnswer(lockOfTheMovedRow);
        if (_serviceOfferingDao.findByIdIncludingRemoved(vmId, CUSTOM_OFFERING) == null) {
            lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenReturn(serviceOfferingVoMock);
        }
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallback.class)))
                    .thenAnswer(invocation -> ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
            userVmManagerImpl.moveVmToUser(assignVmCmdMock);
        }
    }

    @Test
    public void anInstanceMovedToAnotherAccountTakesThatAccountsPrefixAndKeepsItsHostname() throws Exception {
        instanceToMove("admin");
        AccountVO ops = accountNamed("ops");
        when(accountDao.findAccountsByName("ops")).thenReturn(List.of(ops));
        GlobalLock lock = lockOfInstanceNames();
        List<UserVmVO> opsInstances = List.of(instanceNamed(31L, "db"));
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(opsInstances);

        moveTo(ops);

        InOrder order = Mockito.inOrder(userVmManagerImpl, userVmDao, vmInstanceDetailsDao);
        order.verify(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        order.verify(userVmManagerImpl).lockInstanceNamePrefix("ops");
        order.verify(userVmDao).listByAccountId(NAMED_ACCOUNT_ID);
        order.verify(userVmManagerImpl).executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        order.verify(vmInstanceDetailsDao).addDetail(vmId, VmDetailConstants.SSH_NAME_PREFIX, "ops", false);
        order.verify(userVmManagerImpl).unlockInstanceNames(lock);
        verify(userVmVoMock, never()).setHostName(anyString());
    }

    @Test
    public void anInstanceIsNotMovedToAnAccountThatHasAnInstanceOfItsName() {
        instanceToMove("admin");
        AccountVO ops = accountNamed("ops");
        when(accountDao.findAccountsByName("ops")).thenReturn(List.of(ops));
        lockOfInstanceNames();
        List<UserVmVO> opsInstances = List.of(instanceNamed(31L, "WEB"));
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(opsInstances);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> moveTo(ops));

        assertTrue(e.getMessage(), e.getMessage().contains("web"));
        verify(userVmManagerImpl, never()).executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        verify(vmInstanceDetailsDao, never()).addDetail(anyLong(), anyString(), anyString(), anyBoolean());
    }

    @Test
    public void anInstanceCreatedBeforePrefixesStaysWithoutOneWhenMoved() throws Exception {
        instanceToMove(null);
        GlobalLock lock = lockOfInstanceNames();
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());

        moveTo(accountNamed("ops"));

        InOrder order = Mockito.inOrder(userVmManagerImpl, userVmDao);
        order.verify(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        order.verify(userVmDao).listByAccountId(NAMED_ACCOUNT_ID);
        order.verify(userVmManagerImpl).executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        order.verify(userVmManagerImpl).unlockInstanceNames(lock);
        verify(userVmManagerImpl, never()).lockInstanceNamePrefix(anyString());
        verify(vmInstanceDetailsDao, never()).addDetail(anyLong(), anyString(), anyString(), anyBoolean());
    }

    @Test
    public void anInstanceCreatedBeforePrefixesIsNotMovedToAnAccountThatHasAnInstanceOfItsName() {
        instanceToMove(null);
        lockOfInstanceNames();
        List<UserVmVO> opsInstances = List.of(instanceNamed(31L, "WEB"));
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(opsInstances);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> moveTo(accountNamed("ops")));

        assertTrue(e.getMessage(), e.getMessage().contains("web"));
        verify(userVmManagerImpl, never()).executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
    }

    private void updateWithTheNameAlone(String name) throws Exception {
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        lenient().when(updateVmCommand.getUserdataId()).thenReturn(null);
        when(updateVmCommand.getHostName()).thenReturn(name);
        when(updateVmCommand.getDisplayName()).thenReturn(name);
        when(updateVmCommand.getDisplayNameParameter()).thenReturn(null);
        userVmManagerImpl.updateVirtualMachine(updateVmCommand);
    }

    @Test
    public void theHostnameGivenAloneIsNoNewNameOfAnInstanceNamedUnderAPrefix() throws Exception {
        instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        lockOfInstanceNames();

        updateWithTheNameAlone("admin-web");

        verifyStored("web", null);
        verify(userVmManagerImpl, never()).lockInstanceNames(anyLong());
    }

    @Test
    public void theHostnameGivenAloneStillRenamesAnInstanceCreatedBeforePrefixesForARootAdmin() throws Exception {
        instanceNamedUnderAPrefix(null, "oldname", "ROOT-1");
        lockOfInstanceNames();

        assertThrows("only a root admin changes a hostname", InvalidParameterValueException.class, () -> updateWithTheNameAlone("newhost"));
        verifyNotStored();

        when(accountManager.isRootAdmin(anyLong())).thenReturn(true);
        updateWithTheNameAlone("newhost");

        verifyStored("newhost", "newhost");
    }

    /** An Instance, not removed, of the type with the hostname, named under the prefix, or under none when it is null. */
    private VMInstanceVO instanceWithHostName(long id, VirtualMachine.Type type, String hostName, String prefix) {
        VMInstanceVO vm = mock(VMInstanceVO.class);
        lenient().when(vm.getId()).thenReturn(id);
        lenient().when(vm.getType()).thenReturn(type);
        lenient().when(vm.getHostName()).thenReturn(hostName);
        lenient().when(vmInstanceDetailsDao.findSshNamePrefix(id)).thenReturn(prefix);
        return vm;
    }

    private AccountVO localAccountWithoutInstances(String name) {
        AccountVO owner = accountNamed(name);
        when(accountDao.findAccountsByName(name)).thenReturn(List.of(owner));
        lockOfInstanceNames();
        lenient().when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        return owner;
    }

    @Test
    public void anSshNameThatIsTheBastionNameOfAnInstanceWithoutOneIsRefusedAtCreation() {
        AccountVO owner = localAccountWithoutInstances("admin");
        VMInstanceVO legacy = instanceWithHostName(50L, VirtualMachine.Type.User, "Admin-Web", null);
        when(vmInstanceDaoMock.listByHostName("admin-web")).thenReturn(List.of(legacy));
        Map<String, String> details = new HashMap<>();

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.nameNewInstance(owner, "web", null,
                details));

        assertTrue(e.getMessage(), e.getMessage().contains("Admin-Web"));
        assertTrue(details.isEmpty());
    }

    /** The hostnames used under the prefix: those of Instances of any account, removed ones included. */
    private void hostNamesUsedUnderThePrefix(String prefix, String... hostNames) {
        List<VMInstanceVO> instances = new ArrayList<>();
        long id = 90L;
        for (String hostName : hostNames) {
            instances.add(instanceWithHostName(id++, VirtualMachine.Type.User, hostName, prefix));
        }
        when(vmInstanceDaoMock.listByHostNamePrefixIncludingRemoved(prefix + "-vm-")).thenReturn(instances);
    }

    @Test
    public void twoNewInstancesTakeTheFirstTwoHostnamesWhateverTheirNames() {
        AccountVO owner = localAccountWithoutInstances("admin");

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>())) {
            assertEquals("admin-vm-0", names.getHostName());
            assertEquals("admin-web", InstanceNames.sshName(names.getPrefix(), names.getName()));
        }
        hostNamesUsedUnderThePrefix("admin", "admin-vm-0");
        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "db", null, new HashMap<>())) {
            assertEquals("admin-vm-1", names.getHostName());
            assertEquals("admin-db", InstanceNames.sshName(names.getPrefix(), names.getName()));
        }
        verify(vmInstanceDaoMock, times(2)).listByHostNamePrefixIncludingRemoved("admin-vm-");
    }

    @Test
    public void theHostnameOfARemovedInstanceIsNotUsedAgain() {
        AccountVO owner = localAccountWithoutInstances("admin");
        hostNamesUsedUnderThePrefix("admin", "admin-vm-0", "admin-vm-1");

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>())) {
            assertEquals("admin-vm-2", names.getHostName());
        }
    }

    @Test
    public void theHostnameOfAnInstanceMovedToAnotherAccountIsNotUsedAgain() {
        AccountVO owner = localAccountWithoutInstances("admin");
        VMInstanceVO moved = instanceWithHostName(93L, VirtualMachine.Type.User, "admin-vm-3", "ops");
        lenient().when(moved.getAccountId()).thenReturn(77L);
        when(vmInstanceDaoMock.listByHostNamePrefixIncludingRemoved("admin-vm-")).thenReturn(List.of(moved));

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>())) {
            assertEquals("admin-vm-4", names.getHostName());
        }
    }

    @Test
    public void aNameLikeAHostnameDoesNotChooseTheHostname() {
        AccountVO owner = localAccountWithoutInstances("admin");

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "vm-7", null, new HashMap<>())) {
            assertEquals("admin-vm-0", names.getHostName());
            assertEquals("admin-vm-7", InstanceNames.sshName(names.getPrefix(), names.getName()));
        }
    }

    @Test
    public void aHostnameAnotherInstanceHasIsSkipped() {
        AccountVO owner = localAccountWithoutInstances("admin");
        VMInstanceVO router = instanceWithHostName(51L, VirtualMachine.Type.DomainRouter, "Admin-VM-0", null);
        when(vmInstanceDaoMock.listByHostName("admin-vm-0")).thenReturn(List.of(router));

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>())) {
            assertEquals("admin-vm-1", names.getHostName());
        }
    }

    @Test
    public void theHostnameIsChosenUnderTheLockOfTheOwnersNames() {
        AccountVO owner = accountNamed("admin");
        when(accountDao.findAccountsByName("admin")).thenReturn(List.of(owner));
        GlobalLock lock = lockOfInstanceNames();
        lenient().when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>())) {
            verify(userVmManagerImpl, never()).unlockInstanceNames(lock);
        }
        InOrder order = Mockito.inOrder(userVmManagerImpl, vmInstanceDaoMock);
        order.verify(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);
        order.verify(vmInstanceDaoMock).listByHostNamePrefixIncludingRemoved("admin-vm-");
        order.verify(userVmManagerImpl).unlockInstanceNames(lock);
    }

    @Test
    public void aRenameToTheBastionNameOfAnInstanceWithoutOneIsRefused() throws Exception {
        instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        lockOfInstanceNames();
        VMInstanceVO legacy = instanceWithHostName(50L, VirtualMachine.Type.User, "admin-api", null);
        when(vmInstanceDaoMock.listByHostName("admin-api")).thenReturn(List.of(legacy));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> rename("Api", null));

        assertTrue(e.getMessage(), e.getMessage().contains("admin-api"));
        verifyNotStored();
    }

    @Test
    public void aMoveGivingTheBastionNameOfAnInstanceWithoutOneIsRefused() {
        instanceToMove("admin");
        AccountVO ops = accountNamed("ops");
        when(accountDao.findAccountsByName("ops")).thenReturn(List.of(ops));
        lockOfInstanceNames();
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        VMInstanceVO legacy = instanceWithHostName(50L, VirtualMachine.Type.User, "ops-web", null);
        when(vmInstanceDaoMock.listByHostName("ops-web")).thenReturn(List.of(legacy));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> moveTo(ops));

        assertTrue(e.getMessage(), e.getMessage().contains("ops-web"));
        verify(userVmManagerImpl, never()).executeStepsToChangeOwnershipOfVm(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        verify(vmInstanceDetailsDao, never()).addDetail(anyLong(), anyString(), anyString(), anyBoolean());
    }

    /** The DAO lists the Instances by their IDs, the removed ones left out. */
    @SuppressWarnings("unchecked")
    private void instancesById(UserVmVO... instances) {
        Map<Long, UserVmVO> byId = new HashMap<>();
        for (UserVmVO instance : instances) {
            byId.put(instance.getId(), instance);
        }
        lenient().when(userVmDao.listByIds(anyList())).thenAnswer(i -> ((List<Long>) i.getArgument(0)).stream().map(byId::get)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toList()));
    }

    /** An Instance, not removed, with the display name and hostname, named under the prefix. */
    private UserVmVO instanceUnder(long id, String prefix, String name, String hostName) {
        UserVmVO vm = instanceNamed(id, name);
        lenient().when(vm.getHostName()).thenReturn(hostName);
        lenient().when(vmInstanceDetailsDao.findSshNamePrefix(id)).thenReturn(prefix);
        return vm;
    }

    @Test
    public void theLockNamesStayWithinWhatTheDatabaseTakes() {
        assertTrue(UserVmManagerImpl.instanceNamesLockName(Long.MAX_VALUE).length() <= 64);
        assertTrue(UserVmManagerImpl.instanceNamePrefixLockName("p".repeat(255)).length() <= 64);
        assertTrue(UserVmManagerImpl.instanceNamePrefixLockName("bacchus-" + "a".repeat(200)).length() <= 64);
        assertEquals(UserVmManagerImpl.instanceNamePrefixLockName("admin"), UserVmManagerImpl.instanceNamePrefixLockName("Admin"));
        assertFalse(UserVmManagerImpl.instanceNamePrefixLockName("admin").equals(UserVmManagerImpl.instanceNamePrefixLockName("ops")));
        assertFalse(UserVmManagerImpl.instanceNamePrefixLockName("3").equals(UserVmManagerImpl.instanceNamesLockName(3L)));
    }

    @Test
    public void onlyTheExactNamePrefixKeyOfARootAdminPassesAtDeploy() throws Exception {
        java.lang.reflect.Method create = Arrays.stream(UserVmManagerImpl.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("createVirtualMachine") && m.getParameterCount() == 35).findFirst().orElseThrow();
        create.setAccessible(true);
        CallContext.current().putContextParameter(UserVmManagerImpl.NAMES_AFTER_ACCOUNT, Boolean.TRUE);
        try {
            for (boolean rootAdmin : List.of(false, true)) {
                for (String key : List.of("SSH.NAME.PREFIX", "Ssh.Name.Prefix")) {
                    Object[] args = new Object[35];
                    args[5] = accountNamed("admin");
                    args[18] = callerAccount;
                    args[24] = new HashMap<>(Map.of(key, "snucse-victim"));
                    args[29] = false;
                    lenient().when(accountManager.isRootAdmin(callerAccount.getId())).thenReturn(rootAdmin);
                    java.lang.reflect.InvocationTargetException refused = assertThrows(java.lang.reflect.InvocationTargetException.class,
                            () -> create.invoke(userVmManagerImpl, args));
                    assertTrue(key + " " + refused.getCause(), refused.getCause() instanceof InvalidParameterValueException);
                    assertTrue(refused.getCause().getMessage(), refused.getCause().getMessage().contains(VmDetailConstants.SSH_NAME_PREFIX));
                }
            }
        } finally {
            CallContext.current().removeContextParameter(UserVmManagerImpl.NAMES_AFTER_ACCOUNT);
        }
    }

    @Test
    public void aUserCannotGiveAnInstanceANamePrefixInAnyCase() {
        for (String key : List.of("SSH.NAME.PREFIX", "Ssh.Name.Prefix")) {
            InstanceDetailTable legacy = new InstanceDetailTable();
            legacy.put(vmId, "keyboard", "de", true);
            InvalidParameterValueException e = assertThrows(key, InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, legacy,
                    new HashMap<>(Map.of(key, "snucse-victim")), false));
            assertTrue(e.getMessage(), e.getMessage().contains(key));
            assertNull(legacy.get(vmId, key));

            InstanceDetailTable named = new InstanceDetailTable();
            named.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);
            assertThrows(key, InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, named,
                    new HashMap<>(Map.of(key, "snucse-victim")), false));
            assertNull(named.get(vmId, key));
        }
    }

    @Test
    public void aUsersCleanupLeavesEveryDetailNamedAsTheNamePrefix() throws Exception {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, "keyboard", "de", true);
        table.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);
        table.put(vmId, "SSH.NAME.PREFIX", "shown", true);

        updateDetailsAs(Account.Type.NORMAL, table, null, true);

        assertNull(table.get(vmId, "keyboard"));
        assertEquals("admin", table.get(vmId, VmDetailConstants.SSH_NAME_PREFIX));
        assertEquals("shown", table.get(vmId, "SSH.NAME.PREFIX"));
    }

    @Test
    public void anInstanceTakesNoNamePrefixFromItsTemplateInAnyCase() {
        assertEquals(Map.of("rootDiskController", "virtio"), UserVmManagerImpl.detailsTakenFromTemplate(Map.of("rootDiskController", "virtio",
                "SSH.NAME.PREFIX", "snucse-victim", "Ssh.Name.Prefix", "snucse-victim")));
    }

    @Test
    public void aDeploymentFromABackupTakesNoNamingDetailFromTheSettingsOfTheBackedUpInstance() throws Exception {
        Long backupId = 13L;
        CreateVMFromBackupCmd cmd = new CreateVMFromBackupCmd();
        cmd._accountService = accountService;
        cmd._entityMgr = entityManager;
        when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        ReflectionTestUtils.setField(cmd, "serviceOfferingId", serviceOfferingId);
        ReflectionTestUtils.setField(cmd, "templateId", templateId);
        ReflectionTestUtils.setField(cmd, "backupId", backupId);
        ReflectionTestUtils.setField(cmd, "zoneId", zoneId);
        when(_serviceOfferingDao.findById(serviceOfferingId)).thenReturn(mock(ServiceOfferingVO.class));
        when(_dcDao.findById(zoneId)).thenReturn(mock(DataCenterVO.class));
        BackupVO backup = mock(BackupVO.class);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(1L);
        when(backupDao.findById(backupId)).thenReturn(backup);
        when(backup.getDetail(ApiConstants.VM_SETTINGS)).thenReturn("{\"key1\":\"value1\",\"ssh.name.prefix\":\"snucse-victim\",\"SSH.NAME.PREFIX\":\"snucse-victim\",\"guest.hostname\":\"victim\","
                + "\"Guest.Hostname\":\"victim\"}");
        when(userVmDao.findByIdIncludingRemoved(1L)).thenReturn(new UserVmVO());
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        when(templateDao.findById(templateId)).thenReturn(template);
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(new VmDiskInfo(mock(DiskOfferingVO.class), 10L, 1000L, 2000L));
        when(backupManager.canCreateInstanceFromBackup(backupId)).thenReturn(true);
        UserVmVO createdVm = mock(UserVmVO.class);
        when(createdVm.getId()).thenReturn(2L);
        Mockito.doReturn(createdVm).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), eq(true), any(), any(), any(), any(), any());
        when(vmInstanceDetailsDao.listDetailsKeyPairs(2L)).thenReturn(new HashMap<>());
        UserVmVO vmVO = mock(UserVmVO.class);
        when(userVmDao.findById(2L)).thenReturn(vmVO);

        userVmManagerImpl.allocateVMFromBackup(cmd);

        verify(vmVO).setDetail("key1", "value1");
        verify(vmVO, never()).setDetail(Mockito.argThat(UserVmManagerImplTest::namesAnInstance), anyString());
    }

    @Test
    public void theValidationInstanceOfABackupTakesNoNamingDetailFromItsSettings() throws Exception {
        long backupId = 14L;
        BackupVO backup = mock(BackupVO.class);
        when(backupDao.findById(backupId)).thenReturn(backup);
        when(backup.getZoneId()).thenReturn(zoneId);
        when(backup.getVmId()).thenReturn(1L);
        when(backup.getAccountId()).thenReturn(accountId);
        DataCenterVO zone = mock(DataCenterVO.class);
        when(zone.getId()).thenReturn(zoneId);
        when(_dcDao.findById(zoneId)).thenReturn(zone);
        when(userVmDao.findByIdIncludingRemoved(1L)).thenReturn(new UserVmVO());
        when(backup.getDetail(ApiConstants.SERVICE_OFFERING_ID)).thenReturn("offering-uuid");
        when(_serviceOfferingDao.findByUuid("offering-uuid")).thenReturn(mock(ServiceOfferingVO.class));
        when(backup.getDetail(ApiConstants.TEMPLATE_ID)).thenReturn("template-uuid");
        when(templateDao.findByUuidIncludingRemoved("template-uuid")).thenReturn(mock(VMTemplateVO.class));
        when(backup.getDetail(ApiConstants.VM_SETTINGS)).thenReturn("{\"key1\":\"value1\",\"Ssh.Name.Prefix\":\"admin\",\"ssh.name.prefix\":\"admin\",\"GUEST.HOSTNAME\":\"web\","
                + "\"guest.hostname\":\"web\"}");
        when(backupManager.getRootDiskInfoFromBackup(backup)).thenReturn(new VmDiskInfo(mock(DiskOfferingVO.class), 10L, 1000L, 2000L));
        when(_networkDao.findByZoneIdAndAccountIdAndGuestTypeAndName(eq(zoneId), eq(Account.ACCOUNT_ID_SYSTEM), eq(Network.GuestType.Shared), anyString()))
                .thenReturn(networkMock);
        when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        UserVmVO createdVm = mock(UserVmVO.class);
        when(createdVm.getId()).thenReturn(2L);
        UserVmVO vmVO = mock(UserVmVO.class);
        when(vmVO.getDetails()).thenReturn(new HashMap<>());
        when(userVmDao.findById(2L)).thenReturn(vmVO);
        when(vmInstanceDetailsDao.listDetailsKeyPairs(2L)).thenReturn(new HashMap<>());
        Mockito.doReturn(createdVm).when(userVmManagerImpl).createAdvancedVirtualMachine(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), nullable(Boolean.class), any(), any(), any(),
                any(), any(), any(), any(), anyBoolean(), any(), any(), any(), any(), any());

        userVmManagerImpl.allocateVMForValidation(backupId, Hypervisor.HypervisorType.KVM);

        verify(vmVO).setDetail("key1", "value1");
        verify(vmVO, never()).setDetail(Mockito.argThat(UserVmManagerImplTest::namesAnInstance), anyString());
    }

    @Test
    public void anSshNameOfAnInstanceUnderAnotherPrefixIsRefused() {
        signInProviders(new SignInProviderLinks.Link("ops", "alice"), "ops");
        AccountVO alice = accountNamed("alice");
        lockOfInstanceNames();
        when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        UserVmVO localOpsInstance = instanceUnder(60L, "ops", "alice-web", "ops-alice-web");
        when(vmInstanceDetailsDao.listBySshNamePrefix("ops")).thenReturn(List.of(new VMInstanceDetailVO(60L, VmDetailConstants.SSH_NAME_PREFIX, "ops", false)));
        instancesById(localOpsInstance);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.nameNewInstance(alice, "web", null,
                new HashMap<>()));

        assertTrue(e.getMessage(), e.getMessage().contains("ops-alice-web"));
    }

    @Test
    public void aLegacyHostnameChangeOntoTheSshNameOfAnInstanceIsRefused() throws Exception {
        instanceNamedUnderAPrefix(null, "oldname", "ROOT-1");
        UserVmVO victims = instanceUnder(61L, "snucse-victim", "web", "snucse-victim-old");
        when(vmInstanceDetailsDao.listBySshNamePrefix("snucse-victim")).thenReturn(List.of(new VMInstanceDetailVO(61L, VmDetailConstants.SSH_NAME_PREFIX,
                "snucse-victim", false)));
        instancesById(victims);
        lenient().when(accountManager.isRootAdmin(anyLong())).thenReturn(true);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> rename(null, "snucse-victim-web"));

        assertTrue("even a root admin takes no SSH name of another Instance as a hostname: " + e.getMessage(), e.getMessage().contains("snucse-victim-old"));
        verifyNotStored();
    }

    @Test
    public void aLegacyInstanceWithoutADisplayNameTakesItsHostnameBackUnchecked() throws Exception {
        String hostName = "VM-" + UUID.randomUUID();
        instanceNamedUnderAPrefix(null, "unused", "ROOT-1");
        lenient().when(userVmVoMock.getDisplayName()).thenReturn(null);
        when(userVmVoMock.getDisplayNameOrHostName()).thenReturn(hostName);
        lenient().when(userVmVoMock.getHostName()).thenReturn(hostName);

        rename(hostName, null);

        verifyStored(hostName, null);
        verify(userVmManagerImpl, never()).lockInstanceNames(anyLong());
    }

    @Test
    public void aPrefixARootAdminGivesMustBeOneOrTwoLowerCaseWordsOutsideProjects() {
        AccountVO owner = accountNamed("admin");
        lockOfInstanceNames();
        lenient().when(userVmDao.listByAccountId(NAMED_ACCOUNT_ID)).thenReturn(Collections.emptyList());
        for (String prefix : List.of("Team", "project-3", "a-b-c")) {
            assertThrows(prefix, InvalidParameterValueException.class, () -> userVmManagerImpl.nameNewInstance(owner, "web", null,
                    new HashMap<>(Map.of(VmDetailConstants.SSH_NAME_PREFIX, prefix))));
        }
        verify(userVmManagerImpl, never()).lockInstanceNames(anyLong());
    }

    @Test
    public void theNamesOfANewInstanceAreReleasedOnceAndAlsoOnAnError() {
        AccountVO owner = localAccountWithoutInstances("admin");
        GlobalLock lock = mock(GlobalLock.class);
        doReturn(lock).when(userVmManagerImpl).lockInstanceNames(NAMED_ACCOUNT_ID);

        UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>());
        names.close();
        names.close();
        verify(userVmManagerImpl, times(1)).unlockInstanceNames(lock);

        doThrow(new AssertionError("boom")).when(userVmManagerImpl).instanceNamesOfAccount(NAMED_ACCOUNT_ID, null);
        assertThrows(AssertionError.class, () -> userVmManagerImpl.nameNewInstance(owner, "web", null, new HashMap<>()));
        verify(userVmManagerImpl, times(2)).unlockInstanceNames(lock);
    }

    @Test
    public void aDeploymentHoldsTheNamesOfItsInstanceUntilItIsStoredAndReleasesThemWhenItFails() throws Exception {
        AccountVO owner = accountNamed("admin");
        VMTemplateVO template = mock(VMTemplateVO.class);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        doNothing().when(userVmManagerImpl).reserveStorageResourcesForVm(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        when(primaryDataStoreDao.countPoolsByStatus(any())).thenReturn(1L);
        when(virtualMachineManager.isBlankInstanceDefaultTemplate(template)).thenReturn(true);
        when(virtualMachineManager.isBlankInstance(template)).thenReturn(true);
        when(userVmDao.getNextInSequence(Long.class, "id")).thenReturn(99L);
        List<String> events = new ArrayList<>();
        Map<String, String> details = new HashMap<>();
        doReturn(new UserVmManagerImpl.NewInstanceNames("web", "admin-web", "admin", () -> events.add("released"))).when(userVmManagerImpl)
                .nameInstance(owner, null, null, details);
        when(guestOSDao.findById(anyLong())).thenAnswer(i -> {
            events.add("storing");
            throw new CloudRuntimeException("the database is unavailable");
        });
        java.lang.reflect.Method unchecked = Arrays.stream(UserVmManagerImpl.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("getUncheckedUserVmResource")).findFirst().orElseThrow();
        unchecked.setAccessible(true);
        Object[] args = new Object[unchecked.getParameterCount()];
        args[0] = _dcMock;
        args[3] = owner;
        args[7] = new ArrayList<NetworkVO>();
        args[14] = new ArrayList<String>();
        args[15] = callerAccount;
        args[17] = new Network.IpAddresses(null, null);
        args[21] = details;
        args[26] = false;
        args[28] = template;
        args[29] = Hypervisor.HypervisorType.KVM;
        args[30] = NAMED_ACCOUNT_ID;
        args[31] = offering;
        args[32] = false;
        args[35] = 0L;

        java.lang.reflect.InvocationTargetException failed = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> unchecked.invoke(userVmManagerImpl, args));

        assertTrue(String.valueOf(failed.getCause()), failed.getCause() instanceof CloudRuntimeException);
        assertEquals(List.of("storing", "released"), events);
    }

    @Test
    public void aDefaultNameWhoseSshNameIsTakenMovesToTheNextNumber() {
        AccountVO owner = localAccountWithoutInstances("admin");
        VMInstanceVO legacy = instanceWithHostName(50L, VirtualMachine.Type.User, "admin-vm-0", null);
        when(vmInstanceDaoMock.listByHostName("admin-vm-0")).thenReturn(List.of(legacy));

        try (UserVmManagerImpl.NewInstanceNames names = userVmManagerImpl.nameNewInstance(owner, null, null, new HashMap<>())) {
            assertEquals("VM-1", names.getName());
            assertEquals("admin-vm-1", names.getHostName());
        }
    }

    @Test
    public void aRefusedRenameAppliesNoOtherPartOfTheUpdate() throws Exception {
        instanceNamedUnderAPrefix("admin", "web", "web-ROOT");
        lockOfInstanceNames();
        configureDoNothingForMethodsThatWeDoNotWantToTest();
        lenient().when(updateVmCommand.getUserdataId()).thenReturn(null);
        when(updateVmCommand.getDisplayName()).thenReturn("DB");
        lenient().when(updateVmCommand.getDisplayNameParameter()).thenReturn("DB");
        lenient().when(updateVmCommand.getDisplayVm()).thenReturn(true);
        lenient().when(updateVmCommand.getDetails()).thenReturn(new HashMap<>(Map.of("keyboard", "us")));
        lenient().doNothing().when(userVmManagerImpl).updateDisplayVmFlag(anyBoolean(), anyLong(), any());

        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.updateVirtualMachine(updateVmCommand));

        verify(userVmManagerImpl, never()).updateDisplayVmFlag(anyBoolean(), anyLong(), any());
        verify(userVmDao, never()).saveDetails(any(UserVmVO.class));
        verifyNotStored();
    }

    /** The detail name in upper case, and with only its first letter in upper case. */
    private static List<String> otherCasesOf(String name) {
        return List.of(name.toUpperCase(java.util.Locale.ROOT), Character.toUpperCase(name.charAt(0)) + name.substring(1));
    }

    @Test
    public void aUserCannotWriteOrReplaceTheLifecycleStateOfAnInstanceInAnyCase() {
        for (String name : VmDetailConstants.LIFECYCLE_STATE_DETAILS) {
            for (String spelling : otherCasesOf(name)) {
                InstanceDetailTable leased = new InstanceDetailTable();
                leased.put(vmId, name, "genuine", false);
                InvalidParameterValueException e = assertThrows(spelling, InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL,
                        leased, new HashMap<>(Map.of(spelling, "forged")), false));
                assertTrue(e.getMessage(), e.getMessage().contains("should not be included in details"));
                assertEquals(spelling, "genuine", leased.get(vmId, name));
                assertNull(spelling, leased.get(vmId, spelling));

                InstanceDetailTable unleased = new InstanceDetailTable();
                e = assertThrows(spelling, InvalidParameterValueException.class, () -> updateDetailsAs(Account.Type.NORMAL, unleased,
                        new HashMap<>(Map.of(spelling, "forged")), false));
                assertTrue(e.getMessage(), e.getMessage().contains("should not be included in details"));
                assertNull(spelling, unleased.get(vmId, spelling));
            }
        }
    }

    @Test
    public void cleanupOfDetailsLeavesTheLifecycleStateInAnyCase() throws Exception {
        for (Account.Type type : List.of(Account.Type.NORMAL, Account.Type.ADMIN)) {
            InstanceDetailTable table = new InstanceDetailTable();
            table.put(vmId, "keyboard", "de", true);
            table.put(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE, "2027-01-15 08:00:00", false);
            table.put(vmId, "LeaseExpiryDate", "shown", true);

            updateDetailsAs(type, table, null, true);

            assertNull(type.name(), table.get(vmId, "keyboard"));
            assertEquals(type.name(), "2027-01-15 08:00:00", table.get(vmId, VmDetailConstants.INSTANCE_LEASE_EXPIRY_DATE));
        }
    }

    @Test
    public void leaseDetailsAndTheRestartMarkAreRefusedAtDeployInAnyCase() throws Exception {
        java.lang.reflect.Method create = UserVmManagerImpl.class.getDeclaredMethod("createVirtualMachine", BaseDeployVMCmd.class, DataCenter.class,
                Account.class, ServiceOffering.class, VirtualMachineTemplate.class, Hypervisor.HypervisorType.class, Long.class, Long.class, Long.class,
                List.class, List.class, Map.class, Volume.class, Snapshot.class, Map.class);
        create.setAccessible(true);
        for (String name : VmDetailConstants.LIFECYCLE_STATE_DETAILS) {
            for (String spelling : otherCasesOf(name)) {
                java.lang.reflect.InvocationTargetException deployed = assertThrows(java.lang.reflect.InvocationTargetException.class,
                        () -> create.invoke(userVmManagerImpl, mock(BaseDeployVMCmd.class), null, accountMock, mock(ServiceOffering.class), null, null, null,
                                null, null, null, null, null, null, null, new HashMap<>(Map.of(spelling, "x"))));
                assertTrue(spelling + " " + deployed.getCause(), deployed.getCause() instanceof InvalidParameterValueException
                        && deployed.getCause().getMessage().contains("should not be included in details"));
            }
        }
        verify(serviceOfferingJoinDao, never()).findById(anyLong());
    }

    private ServiceOffering gpuOffering(String hostTags, boolean gpu) {
        ServiceOffering offering = Mockito.mock(ServiceOffering.class);
        lenient().when(offering.getName()).thenReturn(hostTags);
        lenient().when(offering.getHostTag()).thenReturn(hostTags);
        lenient().when(offering.getVgpuProfileId()).thenReturn(gpu ? 3L : null);
        return offering;
    }

    private void imageRuleApplies() {
        Mockito.doCallRealMethod().when(userVmManagerImpl).checkGpuImage(any(), any(), any());
        lenient().when(accountManager.isRootAdmin(anyLong())).thenReturn(false);
        updateDefaultConfigValue(UserVmManager.GpuImageHostTags, "image-1=gpu-a;image-2=gpu-d", false);
    }

    @Test
    public void checkGpuImageReadsTheHostTagsOfTheImageFromTheSetting() {
        imageRuleApplies();
        userVmManagerImpl.checkGpuImage("image-1", "Volume root", gpuOffering("gpu-a", true));
        userVmManagerImpl.checkGpuImage("image-1", "Volume root", gpuOffering("cpu", false));
        userVmManagerImpl.checkGpuImage(null, "Volume root", gpuOffering("cpu", false));
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.checkGpuImage("image-1", "Volume root", gpuOffering("gpu-d", true)));
        assertEquals("Volume root holds the GPU image image-1, which is not made for the GPU of offering gpu-d: choose an image made for its GPU", e.getMessage());

        updateDefaultConfigValue(UserVmManager.GpuImageHostTags, "image-1=gpu-a,gpu-d", true);
        userVmManagerImpl.checkGpuImage("image-1", "Volume root", gpuOffering("gpu-d", true));
    }

    @Test
    public void checkGpuImageRefusesADiskWithoutAnImageOnAGpuButNotTheRootAdmin() {
        imageRuleApplies();
        assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.checkGpuImage(null, "Volume root", gpuOffering("gpu-a", true)));
        when(accountManager.isRootAdmin(anyLong())).thenReturn(true);
        userVmManagerImpl.checkGpuImage(null, "Volume root", gpuOffering("gpu-a", true));
    }

    @Test
    public void theImageSettingIsGlobalDynamicAndEmptyByDefaultAndRefusesAMalformedValue() {
        ConfigKey<?> key = Arrays.stream(userVmManagerImpl.getConfigKeys()).filter(k -> "gpu.image.host.tags".equals(k.key())).findFirst().orElse(null);
        assertNotNull(key);
        assertTrue(key.isDynamic());
        assertEquals("", key.defaultValue());
        assertEquals(List.of(ConfigKey.Scope.Global), key.getScopes());
        assertTrue(key instanceof ValidatedConfigKey);
        ValidatedConfigKey<?> validated = (ValidatedConfigKey<?>) key;
        validated.validateValue("");
        validated.validateValue("image-1=gpu-a, gpu-b; image-2 = gpu-d");
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> validated.validateValue("image-1=gpu-a;gpu-d"));
        assertTrue(e.getMessage(), e.getMessage().contains("gpu.image.host.tags") && e.getMessage().contains("[gpu-d]"));
    }

    private static final long ROOT_ID = 6162L;
    private static final String NO_IMAGE = "Volume ROOT-6161 holds no GPU image, and offering gpu-a-1 has a GPU: choose an image made for its GPU";

    /** An Instance on CPUs whose root volume holds the image, and offering 22 with a GPU. */
    private VMInstanceVO instanceWithRootOf(String image) {
        imageRuleApplies();
        ServiceOfferingVO cpu = offeringWithRoot(21L, false, 41L, null);
        rootDiskOffering(41L, 0L);
        ServiceOfferingVO gpu = offeringWithRoot(22L, true, 42L, 3L);
        lenient().when(gpu.getName()).thenReturn("gpu-a-1");
        lenient().when(gpu.getHostTag()).thenReturn("gpu-a");
        rootDiskOffering(42L, 0L);
        VolumeVO root = stoppedInstanceOn(cpu);
        ReflectionTestUtils.setField(root, "id", ROOT_ID);
        lenient().when(volumeDaoMock.findByInstanceAndType(OFFERING_CHANGE_VM_ID, Volume.Type.ROOT)).thenReturn(List.of(root));
        // the template the Instance names holds the image of the offering's GPU
        lenient().when(diskGpuImageDao.ofTemplate(any())).thenReturn("image-1");
        lenient().when(diskGpuImageDao.ofVolume(ROOT_ID)).thenReturn(image);
        return ((VMInstanceDao) ReflectionTestUtils.getField(userVmManagerImpl, "_vmInstanceDao")).findById(OFFERING_CHANGE_VM_ID);
    }

    @Test
    public void offeringChangeOfAStoppedInstanceGoesByTheImageOfItsRootVolume() throws Exception {
        instanceWithRootOf(null);
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));
        assertEquals(NO_IMAGE, e.getMessage());

        instanceWithRootOf("image-1");
        lenient().when(diskGpuImageDao.ofTemplate(any())).thenReturn(null);
        assertTrue("its template is gone", userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));
    }

    @Test
    public void theImageIsCheckedOnTheLockedRowBeforeTheOfferingIsWritten() throws Exception {
        instanceWithRootOf("image-1");
        VMInstanceDao vmInstanceDao = (VMInstanceDao) ReflectionTestUtils.getField(userVmManagerImpl, "_vmInstanceDao");

        assertTrue(userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        InOrder order = Mockito.inOrder(vmInstanceDao, volumeDaoMock, diskGpuImageDao, userVmManagerImpl, volumeApiService, virtualMachineManager);
        order.verify(vmInstanceDao).lockRow(OFFERING_CHANGE_VM_ID, true);
        order.verify(volumeDaoMock).findByInstanceAndType(OFFERING_CHANGE_VM_ID, Volume.Type.ROOT);
        order.verify(diskGpuImageDao).ofVolume(ROOT_ID);
        order.verify(userVmManagerImpl).checkGpuImage(eq("image-1"), any(), any());
        order.verify(volumeApiService).assignDiskOfferingKeepingSize(any(), any());
        order.verify(virtualMachineManager).upgradeVmDb(eq(OFFERING_CHANGE_VM_ID), any(), any());
    }

    @Test
    public void aRootReplacedBeforeTheRowIsLockedRefusesTheOffering() {
        VMInstanceVO vm = instanceWithRootOf("image-1");
        VMInstanceDao vmInstanceDao = (VMInstanceDao) ReflectionTestUtils.getField(userVmManagerImpl, "_vmInstanceDao");
        when(vmInstanceDao.lockRow(OFFERING_CHANGE_VM_ID, true)).thenAnswer(i -> {
            when(diskGpuImageDao.ofVolume(ROOT_ID)).thenReturn(null);
            return vm;
        });

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        assertEquals(NO_IMAGE, e.getMessage());
        verify(vmInstanceDao).lockRow(OFFERING_CHANGE_VM_ID, true);
        verify(volumeApiService, never()).assignDiskOfferingKeepingSize(any(), any());
        verify(virtualMachineManager, never()).upgradeVmDb(anyLong(), any(), any());
    }

    @Test
    public void everyRootVolumeOfTheInstanceMustSuitTheOffering() {
        instanceWithRootOf("image-1");
        VolumeVO plain = mock(VolumeVO.class);
        when(plain.getId()).thenReturn(ROOT_ID + 1);
        when(plain.getName()).thenReturn("ROOT-6161");
        VolumeVO root = volumeDaoMock.findByInstanceAndType(OFFERING_CHANGE_VM_ID, Volume.Type.ROOT).get(0);
        for (List<VolumeVO> roots : List.of(List.of(root, plain), List.of(plain, root))) {
            when(volumeDaoMock.findByInstanceAndType(OFFERING_CHANGE_VM_ID, Volume.Type.ROOT)).thenReturn(roots);
            InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                    () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));
            assertEquals(NO_IMAGE, e.getMessage());
        }
    }

    @Test
    public void aRunningInstanceNeitherTakesNorGivesBackAGpu() throws Exception {
        VMInstanceVO vm = instanceWithRootOf("image-1");
        lenient().when(vm.getState()).thenReturn(VirtualMachine.State.Running);
        lenient().when(vm.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        HostVO host = mock(HostVO.class);
        lenient().when(host.checkHostServiceOfferingAndTemplateTags(any(), any(), any())).thenReturn(true);
        lenient().when(hostDao.findById(any())).thenReturn(host);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));
        assertTrue(e.getMessage(), e.getMessage().contains("only while it is stopped"));

        ServiceOfferingVO withGpu = _serviceOfferingDao.findById(22L);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(OFFERING_CHANGE_VM_ID, 21L)).thenReturn(withGpu);
        offeringWithRoot(24L, true, 42L, null);
        e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 24L, new HashMap<>()));
        assertTrue(e.getMessage(), e.getMessage().contains("only while it is stopped"));
    }

    @Test
    public void reinstallChecksATemplateOtherThanThatOfTheRootVolume() throws Exception {
        VolumeVO root = reinstallFixture(VirtualMachine.State.Stopped);
        VMTemplateVO template = templateDao.findById(31L);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        when(userVmVoMock.getServiceOfferingId()).thenReturn(22L);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, 22L)).thenReturn(offering);

        CloudRuntimeException afterTheChecks = assertThrows(CloudRuntimeException.class,
                () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, 31L, null, false, null));
        assertEquals("the old root volume cannot go", afterTheChecks.getMessage());
        verify(userVmManagerImpl, never()).checkGpuImage(any(), any(), any());

        // the Instance still names template 31, but its root volume is of another
        when(root.getTemplateId()).thenReturn(82L);
        when(diskGpuImageDao.ofTemplate(31L)).thenReturn("image-2");
        lenient().doThrow(new InvalidParameterValueException("refused by the image rule")).when(userVmManagerImpl).checkGpuImage(eq("image-2"), any(), eq(offering));
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, 31L, null, false, null));
        assertEquals("refused by the image rule", e.getMessage());
    }

    @Test
    public void anInstanceWithoutARootVolumeTakesNoGpuWhateverTemplateItNames() throws Exception {
        // the root volume of another template is still being attached
        instanceWithRootOf(null);
        when(volumeDaoMock.findByInstanceAndType(OFFERING_CHANGE_VM_ID, Volume.Type.ROOT)).thenReturn(List.of());
        ServiceOfferingVO cpu = offeringWithRoot(24L, true, 42L, null);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));
        assertTrue(e.getMessage(), e.getMessage().contains("has no root volume, holds no GPU image, and offering gpu-a-1 has a GPU"));

        assertTrue(userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 24L, new HashMap<>()));
        verify(virtualMachineManager).upgradeVmDb(eq(OFFERING_CHANGE_VM_ID), eq(cpu), any());
    }

    private void assertDeployIsRefusedByTheImageRule(DeployVMCmd deployVMCmd, String image) throws Exception {
        lenient().when(accountService.getActiveAccountById(accountId)).thenReturn(account);
        lenient().when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        lenient().when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(serviceOffering);
        lenient().when(templateMock.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(templateMock.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        lenient().when(templateMock.getId()).thenReturn(templateId);
        lenient().doThrow(new InvalidParameterValueException("refused by the image rule")).when(userVmManagerImpl).checkGpuImage(eq(image), any(), eq(serviceOffering));

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.createVirtualMachine(deployVMCmd));

        assertEquals("refused by the image rule", e.getMessage());
        verify(userVmManagerImpl).checkGpuImage(eq(image), any(), eq(serviceOffering));
    }

    @Test
    public void aDeployFromATemplateAppliesTheImageRule() throws Exception {
        DeployVMCmd deployVMCmd = new DeployVMCmd();
        ReflectionTestUtils.setField(deployVMCmd, "zoneId", zoneId);
        ReflectionTestUtils.setField(deployVMCmd, "templateId", templateId);
        ReflectionTestUtils.setField(deployVMCmd, "serviceOfferingId", serviceOfferingId);
        deployVMCmd._accountService = accountService;
        lenient().when(accountService.finalizeAccountId(nullable(String.class), nullable(Long.class), nullable(Long.class), eq(true))).thenReturn(accountId);
        lenient().when(entityManager.findById(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        when(diskGpuImageDao.ofTemplate(templateId)).thenReturn("image-of-the-template");
        assertDeployIsRefusedByTheImageRule(deployVMCmd, "image-of-the-template");
    }

    @Test
    public void aDeployFromAVolumeAppliesTheImageRuleToTheVolume() throws Exception {
        lenient().when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        lenient().when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        lenient().when(volumeInfo.getTemplateId()).thenReturn(templateId);
        lenient().when(volumeInfo.getInstanceId()).thenReturn(null);
        lenient().when(volumeInfo.getDataStore()).thenReturn(primaryDataStore);
        lenient().when(primaryDataStore.getScope()).thenReturn(scopeMock);
        lenient().when(scopeMock.getScopeType()).thenReturn(ScopeType.ZONE);
        lenient().when(volumeInfo.getId()).thenReturn(volumeId);
        when(diskGpuImageDao.ofVolume(volumeId)).thenReturn("image-of-the-volume");
        assertDeployIsRefusedByTheImageRule(getDeployVMCmdFromVolume(), "image-of-the-volume");
    }

    @Test
    public void aDeployFromASnapshotAppliesTheImageRuleToTheSnapshot() throws Exception {
        lenient().when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(templateMock);
        lenient().when(snapshotMock.getId()).thenReturn(snashotId);
        when(diskGpuImageDao.ofSnapshot(snashotId)).thenReturn("image-of-the-snapshot");
        assertDeployIsRefusedByTheImageRule(aDeploymentFromTheSnapshot(), "image-of-the-snapshot");
    }

    private static final long ANOTHER_ACCOUNT = 99L;

    /** Access is judged as for a User account: no template of another account is public, and none grants a launch permission. */
    private void accessIsThatOfAUser(Account user) {
        AccountVO another = mock(AccountVO.class);
        lenient().when(another.getId()).thenReturn(ANOTHER_ACCOUNT);
        lenient().when(another.getType()).thenReturn(Account.Type.NORMAL);
        AccountDao accounts = mock(AccountDao.class);
        lenient().when(accounts.findById(ANOTHER_ACCOUNT)).thenReturn(another);
        DomainChecker checker = mock(DomainChecker.class, Mockito.CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(checker, "logger", org.apache.logging.log4j.LogManager.getLogger(DomainChecker.class));
        ReflectionTestUtils.setField(checker, "_accountDao", accounts);
        ReflectionTestUtils.setField(checker, "_accountService", mock(AccountService.class));
        ReflectionTestUtils.setField(checker, "_launchPermissionDao", mock(com.cloud.storage.dao.LaunchPermissionDao.class));
        lenient().when(user.getType()).thenReturn(Account.Type.NORMAL);
        lenient().doAnswer(i -> {
            for (int entity = 3; entity < i.getArguments().length; entity++) {
                Object controlled = i.getArguments()[entity];
                if (controlled instanceof VirtualMachineTemplate || controlled instanceof Volume || controlled instanceof Snapshot) {
                    checker.checkAccess((Account) i.getArgument(0), (ControlledEntity) controlled, i.getArgument(1));
                }
            }
            return null;
        }).when(accountManager).checkAccess(any(Account.class), any(), anyBoolean(), any(ControlledEntity[].class));
    }

    private VMTemplateVO templateOfAnotherAccount(long id) {
        VMTemplateVO template = mock(VMTemplateVO.class);
        lenient().when(template.getId()).thenReturn(id);
        lenient().when(template.getAccountId()).thenReturn(ANOTHER_ACCOUNT);
        lenient().when(template.isPublicTemplate()).thenReturn(false);
        lenient().when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        lenient().when(template.getHypervisorType()).thenReturn(Hypervisor.HypervisorType.KVM);
        lenient().when(template.getTemplateType()).thenReturn(Storage.TemplateType.USER);
        lenient().when(template.getUserDataId()).thenReturn(null);
        lenient().when(templateDao.findById(id)).thenReturn(template);
        lenient().when(templateDao.findByIdIncludingRemoved(id)).thenReturn(template);
        return template;
    }

    /** Deploys as a User account from a template of another account that is not public, up to the allocation of the Instance. */
    private RuntimeException deployAsAUser(DeployVMCmd cmd, long ownerOfTheDisk) throws Exception {
        accessIsThatOfAUser(callerAccount);
        lenient().when(callerAccount.getId()).thenReturn(accountId);
        lenient().when(cmd.getOverrideDiskOfferingId()).thenReturn(null);
        lenient().when(cmd.getRootDiskKmsKeyId()).thenReturn(null);
        VMTemplateVO template = templateOfAnotherAccount(templateId);
        lenient().when(accountService.getActiveAccountById(accountId)).thenReturn(callerAccount);
        lenient().when(entityManager.findById(DataCenter.class, zoneId)).thenReturn(_dcMock);
        ServiceOfferingVO offering = offeringWithRoot(serviceOfferingId, false, 41L, null);
        rootDiskOffering(41L, 0L);
        lenient().when(entityManager.findById(ServiceOffering.class, serviceOfferingId)).thenReturn(offering);
        lenient().when(entityManager.findById(VirtualMachineTemplate.class, templateId)).thenReturn(template);
        lenient().when(entityManager.findByIdIncludingRemoved(VirtualMachineTemplate.class, templateId)).thenReturn(template);
        lenient().when(_dcMock.getId()).thenReturn(zoneId);
        lenient().when(_dcMock.isLocalStorageEnabled()).thenReturn(true);
        lenient().when(_dcMock.getNetworkType()).thenReturn(DataCenter.NetworkType.Basic);

        lenient().when(volumeDataFactory.getVolume(volumeId)).thenReturn(volumeInfo);
        lenient().when(volumeInfo.getAccountId()).thenReturn(ownerOfTheDisk);
        lenient().doReturn(Volume.class).when(volumeInfo).getEntityType();
        lenient().when(volumeInfo.getTemplateId()).thenReturn(templateId);
        lenient().when(volumeInfo.getInstanceId()).thenReturn(null);
        lenient().when(volumeInfo.getDataCenterId()).thenReturn(zoneId);
        lenient().when(volumeInfo.getDataStore()).thenReturn(primaryDataStore);
        lenient().when(primaryDataStore.getScope()).thenReturn(scopeMock);
        lenient().when(scopeMock.getScopeType()).thenReturn(ScopeType.ZONE);
        lenient().when(snapshotDaoMock.findById(snashotId)).thenReturn(snapshotMock);
        lenient().when(snapshotMock.getAccountId()).thenReturn(ownerOfTheDisk);
        lenient().doReturn(Snapshot.class).when(snapshotMock).getEntityType();
        lenient().when(snapshotMock.getVolumeId()).thenReturn(volumeId);
        lenient().when(snapshotMock.getState()).thenReturn(Snapshot.State.BackedUp);
        VolumeVO source = mock(VolumeVO.class);
        lenient().when(source.getSize()).thenReturn(20L * GiB_TO_BYTES);
        lenient().when(volumeDaoMock.findByIdIncludingRemoved(volumeId)).thenReturn(source);
        SnapshotDataFactory snapshots = mock(SnapshotDataFactory.class);
        lenient().when(snapshots.getSnapshots(anyLong(), anyLong())).thenReturn(List.of(mock(SnapshotInfo.class)));
        ReflectionTestUtils.setField(userVmManagerImpl, "snapshotDataFactory", snapshots);

        VMTemplateZoneDao templateZones = mock(VMTemplateZoneDao.class);
        lenient().when(templateZones.listByZoneTemplate(zoneId, templateId)).thenReturn(List.of(mock(VMTemplateZoneVO.class)));
        ReflectionTestUtils.setField(userVmManagerImpl, "_templateZoneDao", templateZones);
        ReflectionTestUtils.setField(userVmManagerImpl, "_dedicatedDao", mock(com.cloud.dc.dao.DedicatedResourceDao.class));
        ReflectionTestUtils.setField(userVmManagerImpl, "kmsManager", mock(org.apache.cloudstack.kms.KMSManager.class));
        lenient().when(primaryDataStoreDao.countPoolsByStatus(any())).thenReturn(1L);
        NetworkVO network = mock(NetworkVO.class);
        lenient().when(network.getId()).thenReturn(networkId);
        lenient().when(network.getDataCenterId()).thenReturn(zoneId);
        lenient().when(network.getUuid()).thenReturn("network-uuid");
        lenient().doReturn(network).when(networkModel).getExclusiveGuestNetwork(zoneId);
        lenient().when(_networkDao.findById(networkId)).thenReturn(network);
        lenient().when(networkModel.areServicesSupportedInNetwork(anyLong(), any())).thenReturn(true);
        lenient().doThrow(new CloudRuntimeException("the Instance is allocated")).when(userVmDao).getNextInSequence(Long.class, "id");

        try (MockedConstruction<CheckedReservation> reservations = Mockito.mockConstruction(CheckedReservation.class)) {
            return assertThrows(RuntimeException.class, () -> userVmManagerImpl.createVirtualMachine(cmd));
        }
    }

    @Test
    public void aUserDeploysFromTheirVolumeOrSnapshotOfATemplateThatIsNoLongerPublic() throws Exception {
        assertEquals("the Instance is allocated", deployAsAUser(getDeployVMCmdFromVolume(), accountId).getMessage());
        assertEquals("the Instance is allocated", deployAsAUser(getDeployVMCmdFromSnapshot(), accountId).getMessage());
    }

    @Test
    public void aUserDoesNotDeployFromATemplateOfAnotherAccountThatIsNotPublic() throws Exception {
        DeployVMCmd cmd = buildDeployVMCmd(null, null);
        when(cmd.getTemplateId()).thenReturn(templateId);
        when(cmd.isVolumeOrSnapshotProvided()).thenReturn(false);

        RuntimeException refused = deployAsAUser(cmd, accountId);

        assertTrue(refused.toString(), refused instanceof PermissionDeniedException);
        assertTrue(refused.getMessage(), refused.getMessage().contains("does not have permission to launch instances from template"));
    }

    @Test
    public void aUserDoesNotDeployFromAVolumeOrSnapshotOfAnotherAccount() throws Exception {
        for (DeployVMCmd cmd : List.of(getDeployVMCmdFromVolume(), getDeployVMCmdFromSnapshot())) {
            RuntimeException refused = deployAsAUser(cmd, ANOTHER_ACCOUNT);
            assertTrue(refused.toString(), refused instanceof PermissionDeniedException);
            assertEquals("Caller does not have permission to operate with provided resource.", refused.getMessage());
        }
    }

    private RestoreVMCmd reinstallCmd(Long givenTemplateId) {
        RestoreVMCmd cmd = mock(RestoreVMCmd.class);
        when(cmd.getVmId()).thenReturn(vmId);
        when(cmd.getTemplateId()).thenReturn(givenTemplateId);
        when(cmd.getRootDiskOfferingId()).thenReturn(null);
        when(cmd.getDetails()).thenReturn(new HashMap<>());
        return cmd;
    }

    @Test
    public void aReinstallPassesOnTheTemplateItIsGivenAlsoWhenItIsThatOfTheRootVolume() throws Exception {
        accessIsThatOfAUser(callerAccount);
        templateOfAnotherAccount(82L);
        templateOfAnotherAccount(83L);
        rootVolumeOfTemplate(82L);
        doReturn(false).when(userVmManagerImpl).isVMPartOfAnyCKSCluster(userVmVoMock);

        userVmManagerImpl.restoreVM(reinstallCmd(null));
        verify(virtualMachineManager).restoreVirtualMachine(anyLong(), isNull(), isNull(), eq(false), any());
        userVmManagerImpl.restoreVM(reinstallCmd(82L));
        verify(virtualMachineManager).restoreVirtualMachine(anyLong(), eq(82L), isNull(), eq(false), any());
        userVmManagerImpl.restoreVM(reinstallCmd(83L));
        verify(virtualMachineManager).restoreVirtualMachine(anyLong(), eq(83L), isNull(), eq(false), any());
    }

    @Test
    public void aReinstallNamingTheTemplateOfARootNeverCreatedReplacesTheRoot() throws Exception {
        VolumeVO root = reinstallFixture(VirtualMachine.State.Stopped, Volume.State.Allocated);
        when(root.getTemplateId()).thenReturn(82L);
        templateOfAnotherAccount(82L);
        when(templateDataStoreDao.findByTemplateZoneReady(82L, 1L)).thenReturn(mock(TemplateDataStoreVO.class));
        accessIsThatOfAUser(accountMock);
        Map<String, String> details = new HashMap<>(Map.of(VmDetailConstants.ROOT_DISK_SIZE, "60"));

        CloudRuntimeException e = assertThrows(CloudRuntimeException.class,
                () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, 82L, null, false, details));
        assertEquals("the old root volume cannot go", e.getMessage());

        verify(volumeApiService).validateDestroyVolume(eq(root), eq(accountMock), eq(true), anyBoolean());
    }

    @Test
    public void aUserDoesNotReinstallFromAnotherTemplateThatIsNotPublic() throws Exception {
        VolumeVO root = reinstallFixture(VirtualMachine.State.Stopped);
        when(root.getTemplateId()).thenReturn(82L);
        templateOfAnotherAccount(82L);
        templateOfAnotherAccount(83L);
        accessIsThatOfAUser(accountMock);

        PermissionDeniedException refused = assertThrows(PermissionDeniedException.class,
                () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, 83L, null, false, null));
        assertTrue(refused.getMessage(), refused.getMessage().contains("does not have permission to launch instances from template"));
        for (Long ofTheRoot : Arrays.asList(null, 82L)) {
            CloudRuntimeException afterTheChecks = assertThrows(CloudRuntimeException.class,
                    () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, ofTheRoot, null, false, null));
            assertFalse(afterTheChecks.toString(), afterTheChecks instanceof PermissionDeniedException);
        }
    }

    /** A template that is removed, its tags and details with it, and that was linked to user data 77 last. */
    private VMTemplateVO removedTemplateLinkedToUserData(boolean userDataExists) {
        VMTemplateVO template = mock(VMTemplateVO.class);
        lenient().when(template.getId()).thenReturn(templateId);
        lenient().when(template.getName()).thenReturn("gone");
        lenient().when(template.getUserDataId()).thenReturn(77L);
        lenient().when(template.getUserDataOverridePolicy()).thenReturn(UserData.UserDataOverridePolicy.APPEND);
        lenient().when(templateDao.findById(templateId)).thenReturn(null);
        UserDataVO linked = mock(UserDataVO.class);
        lenient().when(linked.getUserData()).thenReturn("linked");
        lenient().when(userDataDao.findById(77L)).thenReturn(userDataExists ? linked : null);
        return template;
    }

    @Test
    public void aDiskOfARemovedTemplateDeploysWithTheUserDataTheTemplateHadLastWhileItExists() {
        assertEquals("linked", userVmManagerImpl.finalizeUserData(null, null, removedTemplateLinkedToUserData(true)));
        VMTemplateVO withoutUserData = removedTemplateLinkedToUserData(false);
        assertNull(userVmManagerImpl.finalizeUserData(null, null, withoutUserData));
        assertEquals("the caller's own", "given", userVmManagerImpl.finalizeUserData("given", null, withoutUserData));

        when(templateDao.findById(templateId)).thenReturn(withoutUserData);
        CloudRuntimeException e = assertThrows("a template that exists", CloudRuntimeException.class,
                () -> userVmManagerImpl.finalizeUserData(null, null, withoutUserData));
        assertEquals("UserData linked to the template gone is not found", e.getMessage());
    }

    @Test
    public void anInstanceOfARemovedTemplateIsAllocatedWithTheRootSizeOfItsOffering() throws Exception {
        DeployVMCmd cmd = getDeployVMCmdFromSnapshot();
        // the root disk offering fixes the size, which the deployment then checks against the template
        deployAsAUser(cmd, accountId);
        rootDiskOffering(41L, 30L * GiB_TO_BYTES);
        lenient().when(templateDao.findById(templateId)).thenReturn(null);
        lenient().doReturn(6170L).when(userVmDao).getNextInSequence(Long.class, "id");
        lenient().doReturn("new-uuid").when(uuidMgr).generateUuid(any(), any());
        UserVmManagerImpl.NewInstanceNames names = mock(UserVmManagerImpl.NewInstanceNames.class);
        lenient().when(names.getName()).thenReturn("Web-1");
        lenient().when(names.getHostName()).thenReturn("web-1");
        lenient().doReturn(names).when(userVmManagerImpl).nameInstance(any(), any(), any(), any());
        lenient().when(guestOSDao.findById(any())).thenReturn(mock(com.cloud.storage.GuestOSVO.class));
        ReflectionTestUtils.setField(userVmManagerImpl, "_guestOSCategoryDao", mock(com.cloud.storage.dao.GuestOSCategoryDao.class));
        lenient().doThrow(new CloudRuntimeException("the row of the Instance is written")).when(userVmDao).persist(any());

        try (MockedConstruction<CheckedReservation> reservations = Mockito.mockConstruction(CheckedReservation.class)) {
            CloudRuntimeException e = assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.createVirtualMachine(cmd));
            assertEquals("the row of the Instance is written", e.getMessage());
        }
    }

    /** A stopped Instance reinstalled from template 83, whose offering is 21 at first and 22 once its row is locked. */
    private CloudRuntimeException reinstallWhileTheOfferingChanges(VirtualMachine.State state) throws Exception {
        VolumeVO root = reinstallFixture(state);
        lenient().when(root.getState()).thenReturn(Volume.State.Ready);
        doNothing().when(volumeApiService).validateDestroyVolume(eq(root), any(), anyBoolean(), anyBoolean());
        VMTemplateVO template = mock(VMTemplateVO.class);
        lenient().when(template.getId()).thenReturn(83L);
        lenient().when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        lenient().when(templateDao.findById(83L)).thenReturn(template);
        when(templateDataStoreDao.findByTemplateZoneReady(83L, 1L)).thenReturn(mock(TemplateDataStoreVO.class));
        when(diskGpuImageDao.ofTemplate(83L)).thenReturn("image-2");
        when(userVmVoMock.getServiceOfferingId()).thenReturn(21L);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, 21L)).thenReturn(mock(ServiceOfferingVO.class, "before"));
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, 22L)).thenReturn(mock(ServiceOfferingVO.class, "after"));
        VMInstanceVO locked = mock(VMInstanceVO.class);
        lenient().when(locked.getId()).thenReturn(vmId);
        lenient().when(locked.getServiceOfferingId()).thenReturn(22L);
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        lenient().when(vmInstanceDao.lockRow(vmId, true)).thenReturn(locked);
        lenient().when(volumeOrchestrationService.allocateDuplicateVolume(any(), any(), any())).thenThrow(new CloudRuntimeException("the new root volume is allocated"));
        return assertThrows(CloudRuntimeException.class, () -> userVmManagerImpl.restoreVirtualMachine(accountMock, vmId, 83L, null, false, null));
    }

    @Test
    public void aReinstallChecksTheImageAgainstTheOfferingOfTheLockedRowBeforeItAllocatesTheRoot() throws Exception {
        assertEquals("the new root volume is allocated", reinstallWhileTheOfferingChanges(VirtualMachine.State.Stopped).getMessage());

        VMInstanceDao vmInstanceDao = (VMInstanceDao) ReflectionTestUtils.getField(userVmManagerImpl, "_vmInstanceDao");
        InOrder order = Mockito.inOrder(vmInstanceDao, _serviceOfferingDao, userVmManagerImpl, volumeOrchestrationService);
        order.verify(vmInstanceDao).lockRow(vmId, true);
        order.verify(_serviceOfferingDao).findByIdIncludingRemoved(vmId, 22L);
        order.verify(userVmManagerImpl).checkGpuImage(eq("image-2"), any(), argThat(offering -> "after".equals(String.valueOf(offering))));
        order.verify(volumeOrchestrationService).allocateDuplicateVolume(any(), any(), eq(83L));
    }

    @Test
    public void aReinstallRefusedOnTheLockedRowAllocatesNothingAndKeepsTheOldRoot() throws Exception {
        lenient().doThrow(new InvalidParameterValueException("refused by the image rule")).when(userVmManagerImpl)
                .checkGpuImage(eq("image-2"), any(), argThat(offering -> "after".equals(String.valueOf(offering))));

        assertEquals("refused by the image rule", reinstallWhileTheOfferingChanges(VirtualMachine.State.Running).getMessage());

        verify(virtualMachineManager).stop("reinstalled-vm");
        verify(volumeOrchestrationService, never()).allocateDuplicateVolume(any(), any(), any());
        verify(volumeDaoMock, never()).detachVolume(anyLong());
        verify(volumeDaoMock, never()).attachVolume(anyLong(), anyLong(), anyLong());
        verify(virtualMachineManager, never()).start(any(), any());
    }

    private void assertOfferingIsNotChangedOnceLocked(VirtualMachine.State state, ServiceOfferingVO current, String refusal) {
        long currentId = current.getId();
        VMInstanceDao vmInstanceDao = (VMInstanceDao) ReflectionTestUtils.getField(userVmManagerImpl, "_vmInstanceDao");
        VMInstanceVO locked = mock(VMInstanceVO.class);
        lenient().when(locked.getId()).thenReturn(OFFERING_CHANGE_VM_ID);
        lenient().when(locked.getType()).thenReturn(VirtualMachine.Type.User);
        lenient().when(locked.getState()).thenReturn(state);
        lenient().when(locked.getServiceOfferingId()).thenReturn(currentId);
        when(vmInstanceDao.lockRow(OFFERING_CHANGE_VM_ID, true)).thenAnswer(i -> {
            when(_serviceOfferingDao.findByIdIncludingRemoved(OFFERING_CHANGE_VM_ID, currentId)).thenReturn(current);
            return locked;
        });

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        assertTrue(e.getMessage(), e.getMessage().contains(refusal));
        verify(volumeApiService, never()).assignDiskOfferingKeepingSize(any(), any());
        verify(volumeApiService, never()).informStorageOfDiskOfferingChange(any(), any());
        verify(virtualMachineManager, never()).upgradeVmDb(anyLong(), any(), any());
        verify(resourceLimitMgr, never()).updateVmResourceCountForServiceOfferingChange(anyLong(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    public void theOfferingOfAnInstanceThatIsNoLongerStoppedIsNotChanged() {
        instanceWithRootOf("image-1");
        ServiceOfferingVO current = _serviceOfferingDao.findById(21L);
        for (VirtualMachine.State state : List.of(VirtualMachine.State.Starting, VirtualMachine.State.Running, VirtualMachine.State.Migrating)) {
            assertOfferingIsNotChangedOnceLocked(state, current, "no longer stopped");
        }
    }

    @Test
    public void anOfferingChangedMeanwhileIsNotChangedAgain() {
        instanceWithRootOf("image-1");
        assertOfferingIsNotChangedOnceLocked(VirtualMachine.State.Stopped, offeringWithRoot(23L, false, 41L, null), "changed meanwhile");
    }

    @Test
    public void aCustomOfferingResizedMeanwhileIsNotChanged() {
        instanceWithRootOf("image-1");
        ServiceOfferingVO resized = offeringWithRoot(21L, false, 41L, null);
        lenient().when(resized.getRamSize()).thenReturn(8192);
        assertOfferingIsNotChangedOnceLocked(VirtualMachine.State.Stopped, resized, "changed meanwhile");
    }

    private static final long CUSTOM_OFFERING = 77L;

    /** The custom offering with the vCPUs, speed and memory that the details of the Instance in the table give it. */
    private ServiceOfferingVO customOfferingWith(InstanceDetailTable table) {
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(offering.getId()).thenReturn(CUSTOM_OFFERING);
        lenient().when(offering.isDynamic()).thenReturn(true);
        lenient().when(offering.getVgpuProfileId()).thenReturn(null);
        lenient().when(offering.getCpu()).thenReturn(table == null ? null : Integer.valueOf(table.get(vmId, "cpuNumber")));
        lenient().when(offering.getSpeed()).thenReturn(table == null ? null : Integer.valueOf(table.get(vmId, "cpuSpeed")));
        lenient().when(offering.getRamSize()).thenReturn(table == null ? null : Integer.valueOf(table.get(vmId, "memory")));
        return offering;
    }

    private InstanceDetailTable customInstance() {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, "cpuNumber", "4", true);
        table.put(vmId, "cpuSpeed", "2000", true);
        table.put(vmId, "memory", "4096", true);
        table.put(vmId, "keyboard", "de", true);
        table.put(vmId, "hidden", "h", false);
        return table;
    }

    private static Map<String, String> sizedDetails(String cpu, String speed, String memory, String... others) {
        Map<String, String> details = new HashMap<>(Map.of("cpuNumber", cpu, "cpuSpeed", speed, "memory", memory));
        for (int i = 0; i < others.length; i += 2) {
            details.put(others[i], others[i + 1]);
        }
        return details;
    }

    private java.util.function.Consumer<VMInstanceVO> changedOnTheLockedRow = row -> { };

    /** Updates an Instance on the custom offering that is in the first state when it is read and in the second once its row is locked. */
    private VMInstanceDao updateCustomInstance(InstanceDetailTable table, Map<String, String> details, boolean cleanup, VirtualMachine.State read,
            VirtualMachine.State locked, Runnable beforeTheLock) throws Exception {
        lenient().when(userVmVoMock.getServiceOfferingId()).thenReturn(CUSTOM_OFFERING);
        lenient().when(userVmVoMock.getState()).thenReturn(read);
        lenient().when(userVmVoMock.getType()).thenReturn(VirtualMachine.Type.User);
        lenient().when(userVmVoMock.getDomainId()).thenReturn(1L);
        lenient().when(userVmVoMock.getAccountId()).thenReturn(2L);
        lenient().when(accountDao.findById(2L)).thenReturn(callerAccount);
        lenient().when(callerAccount.getAccountId()).thenReturn(2L);
        ServiceOfferingVO unsized = customOfferingWith(null);
        lenient().when(_serviceOfferingDao.findById(CUSTOM_OFFERING)).thenReturn(unsized);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, CUSTOM_OFFERING)).thenAnswer(i -> customOfferingWith(table));
        VMInstanceVO row = mock(VMInstanceVO.class);
        lenient().when(row.getId()).thenReturn(vmId);
        lenient().when(row.getState()).thenReturn(locked);
        lenient().when(row.getServiceOfferingId()).thenReturn(CUSTOM_OFFERING);
        long readTemplateId = userVmVoMock.getTemplateId();
        boolean readDisplay = userVmVoMock.isDisplay();
        lenient().when(row.getAccountId()).thenReturn(2L);
        lenient().when(row.getTemplateId()).thenReturn(readTemplateId);
        lenient().when(row.isDisplay()).thenReturn(readDisplay);
        changedOnTheLockedRow.accept(row);
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        lenient().when(vmInstanceDao.lockRow(vmId, true)).thenAnswer(i -> {
            beforeTheLock.run();
            return row;
        });
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(com.cloud.utils.db.TransactionCallback.class)))
                    .thenAnswer(i -> ((com.cloud.utils.db.TransactionCallback<?>) i.getArgument(0)).doInTransaction(null));
            updateDetailsAs(Account.Type.NORMAL, table, details, cleanup);
        }
        return vmInstanceDao;
    }

    private static void assertSize(InstanceDetailTable table, String cpu, String speed, String memory) {
        assertEquals(List.of(cpu, speed, memory), List.of(table.get(vmId, "cpuNumber"), table.get(vmId, "cpuSpeed"), table.get(vmId, "memory")));
    }

    private void verifyNothingIsCounted() {
        verify(resourceLimitMgr, never()).incrementVmCpuResourceCount(anyLong(), any(), any(), any(), any());
        verify(resourceLimitMgr, never()).decrementVmCpuResourceCount(anyLong(), any(), any(), any(), any());
        verify(resourceLimitMgr, never()).incrementVmMemoryResourceCount(anyLong(), any(), any(), any(), any());
        verify(resourceLimitMgr, never()).decrementVmMemoryResourceCount(anyLong(), any(), any(), any(), any());
    }

    @Test
    public void theSizeOfAnInstanceIsNotChangedUnlessItIsStopped() {
        for (VirtualMachine.State state : List.of(VirtualMachine.State.Running, VirtualMachine.State.Starting, VirtualMachine.State.Stopping, VirtualMachine.State.Migrating)) {
            for (VirtualMachine.State read : List.of(state, VirtualMachine.State.Stopped)) {
                for (Map<String, String> details : List.of(sizedDetails("64", "2000", "4096"), sizedDetails("4", "3000", "4096"), sizedDetails("4", "2000", "8192", "keyboard", "us"))) {
                    InstanceDetailTable table = customInstance();
                    InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                            () -> updateCustomInstance(table, details, false, read, state, () -> { }));
                    assertTrue(e.getMessage(), e.getMessage().contains("only while the Instance is stopped"));
                    assertSize(table, "4", "2000", "4096");
                    assertEquals("nothing at all is written", "de", table.get(vmId, "keyboard"));
                }
            }
        }
        verifyNothingIsCounted();
    }

    @Test
    public void theSizeOfAStoppedInstanceIsChangedOnItsLockedRow() throws Exception {
        InstanceDetailTable table = customInstance();
        Mockito.clearInvocations(_serviceOfferingDao);

        VMInstanceDao vmInstanceDao = updateCustomInstance(table, sizedDetails("8", "2000", "2048", "keyboard", "us", "new", "x"), false,
                VirtualMachine.State.Stopped, VirtualMachine.State.Stopped, () -> { });

        assertSize(table, "8", "2000", "2048");
        assertEquals("us", table.get(vmId, "keyboard"));
        assertEquals("x", table.get(vmId, "new"));
        assertEquals("h", table.get(vmId, "hidden"));
        assertFalse(detailOf(table, "hidden").isDisplay());
        InOrder order = Mockito.inOrder(vmInstanceDao, _serviceOfferingDao, table.detailsDao, resourceLimitMgr);
        order.verify(vmInstanceDao).lockRow(vmId, true);
        order.verify(_serviceOfferingDao).findByIdIncludingRemoved(vmId, CUSTOM_OFFERING);
        order.verify(table.detailsDao).addDetail(vmId, "cpuNumber", "8", true);
        order.verify(resourceLimitMgr).incrementVmCpuResourceCount(eq(2L), any(), any(), any(), eq(4L));
        order.verify(resourceLimitMgr).decrementVmMemoryResourceCount(eq(2L), any(), any(), any(), eq(2048L));
    }

    @Test
    public void aSizeChangedMeanwhileIsNotOverwritten() {
        InstanceDetailTable table = customInstance();
        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class,
                () -> updateCustomInstance(table, sizedDetails("8", "2000", "4096"), false, VirtualMachine.State.Stopped, VirtualMachine.State.Stopped,
                        () -> table.detailsDao.addDetail(vmId, "cpuNumber", "2", true)));
        assertTrue(e.getMessage(), e.getMessage().contains("changed meanwhile"));
        assertSize(table, "2", "2000", "4096");
        verifyNothingIsCounted();
    }

    @Test
    public void otherDetailsChangeInAnyStateWithoutTheLockAndWithoutWritingTheSize() throws Exception {
        for (VirtualMachine.State state : List.of(VirtualMachine.State.Running, VirtualMachine.State.Starting, VirtualMachine.State.Stopped)) {
            InstanceDetailTable table = customInstance();

            VMInstanceDao vmInstanceDao = updateCustomInstance(table, sizedDetails("4", "2000", "4096", "new", "x"), false, state, state, () -> { });

            assertSize(table, "4", "2000", "4096");
            assertEquals("x", table.get(vmId, "new"));
            assertNull("a detail left out goes", table.get(vmId, "keyboard"));
            assertEquals("h", table.get(vmId, "hidden"));
            verify(vmInstanceDao, never()).lockRow(anyLong(), any());
            for (String name : List.of("cpuNumber", "cpuSpeed", "memory")) {
                verify(table.detailsDao, never()).addDetail(eq(vmId), eq(name), anyString(), anyBoolean());
                verify(table.detailsDao, never()).removeDetail(vmId, name);
            }
            verify(table.detailsDao, never()).saveDetails(anyList());
        }
        verifyNothingIsCounted();
    }

    @Test
    public void aNameTheDatabaseTakesForThatOfASizeDetailIsRefused() {
        for (String name : List.of("CPUNumber", "cpuNumber ", "cpuN\u00famber", "MEMORY")) {
            InstanceDetailTable table = customInstance();
            assertThrows(name, InvalidParameterValueException.class, () -> updateCustomInstance(table, sizedDetails("4", "2000", "4096", name, "64"), false,
                    VirtualMachine.State.Running, VirtualMachine.State.Running, () -> { }));
            assertSize(table, "4", "2000", "4096");
        }
    }

    @Test
    public void aCleanupOfDetailsKeepsTheSizeOfAnInstanceOnACustomOffering() throws Exception {
        InstanceDetailTable table = customInstance();
        updateCustomInstance(table, new HashMap<>(), true, VirtualMachine.State.Stopped, VirtualMachine.State.Stopped, () -> { });
        assertSize(table, "4", "2000", "4096");
        assertNull(table.get(vmId, "keyboard"));
    }

    /** Instance 1 as a row of the detail table: what the DAO loads and saves of it goes to the table, and its vCPUs become 8 after each load. */
    private UserVmVO instanceResizedAfterItsDetailsAreLoaded(InstanceDetailTable table) {
        UserVmVO vm = mock(UserVmVO.class, Mockito.CALLS_REAL_METHODS);
        lenient().doReturn(vmId).when(vm).getId();
        lenient().doReturn(VirtualMachine.State.Stopped).when(vm).getState();
        lenient().when(userVmDao.findById(vmId)).thenReturn(vm);
        lenient().doAnswer(i -> {
            table.userVmDao.loadDetails(vm);
            table.detailsDao.addDetail(vmId, "cpuNumber", "8", true);
            return null;
        }).when(userVmDao).loadDetails(vm);
        lenient().doAnswer(i -> {
            table.userVmDao.saveDetails((UserVmVO) i.getArgument(0));
            return null;
        }).when(userVmDao).saveDetails(any(UserVmVO.class));
        lenient().doAnswer(i -> {
            table.userVmDao.saveDetailsOfNewInstance(i.getArgument(0), i.getArgument(1));
            return null;
        }).when(userVmDao).saveDetailsOfNewInstance(any(UserVmVO.class), anyList());
        ReflectionTestUtils.setField(userVmManagerImpl, "vmInstanceDetailsDao", table.detailsDao);
        return vm;
    }

    private void withDatabaseTransactions(Runnable action) {
        try (MockedStatic<com.cloud.utils.db.TransactionLegacy> txn = mockStatic(com.cloud.utils.db.TransactionLegacy.class)) {
            txn.when(com.cloud.utils.db.TransactionLegacy::currentTxn).thenReturn(mock(com.cloud.utils.db.TransactionLegacy.class));
            action.run();
        }
    }

    @Test
    public void anSshKeyResetKeepsASizeChangedMeanwhile() throws Exception {
        InstanceDetailTable table = customInstance();
        instanceResizedAfterItsDetailsAreLoaded(table);
        when(templateDao.findByIdIncludingRemoved(any())).thenReturn(mock(VMTemplateVO.class));
        NicVO nic = mock(NicVO.class);
        when(networkModel.getDefaultNic(vmId)).thenReturn(nic);
        when(_networkDao.findById(anyLong())).thenReturn(networkMock);
        UserDataServiceProvider element = mock(UserDataServiceProvider.class);
        when(_networkMgr.getSSHKeyResetProvider(any())).thenReturn(element);
        when(element.saveSSHKey(any(), any(), any(), any())).thenReturn(true);

        withDatabaseTransactions(() -> assertTrue(ReflectionTestUtils.<Boolean>invokeMethod(userVmManagerImpl, "resetVMSSHKeyInternal", vmId, "ssh-rsa new", "mine")));

        assertEquals("ssh-rsa new", table.get(vmId, VmDetailConstants.SSH_PUBLIC_KEY));
        assertSize(table, "8", "2000", "4096");
    }

    @Test
    public void aPasswordResetKeepsASizeChangedMeanwhile() {
        InstanceDetailTable table = customInstance();
        table.put(vmId, VmDetailConstants.SSH_PUBLIC_KEY, "ssh-rsa key", true);
        UserVmVO vm = instanceResizedAfterItsDetailsAreLoaded(table);
        userVmDao.loadDetails(vm);
        try (MockedStatic<com.cloud.utils.crypt.RSAHelper> rsa = mockStatic(com.cloud.utils.crypt.RSAHelper.class)) {
            rsa.when(() -> com.cloud.utils.crypt.RSAHelper.encryptWithSSHPublicKey(anyString(), anyString())).thenReturn("encrypted");
            withDatabaseTransactions(() -> ReflectionTestUtils.invokeMethod(userVmManagerImpl, "encryptAndStorePassword", vm, "secret"));
        }
        assertEquals("encrypted", table.get(vmId, VmDetailConstants.ENCRYPTED_PASSWORD));
        assertSize(table, "8", "2000", "4096");
    }

    @Test
    public void theRootDiskControllerSavedAtAStartKeepsASizeChangedMeanwhile() {
        InstanceDetailTable table = customInstance();
        UserVmVO vm = instanceResizedAfterItsDetailsAreLoaded(table);
        userVmDao.loadDetails(vm);
        withDatabaseTransactions(() -> userVmManagerImpl.persistDeviceBusInfo(vm, "virtio"));
        assertEquals("virtio", table.get(vmId, VmDetailConstants.ROOT_DISK_CONTROLLER));
        assertSize(table, "8", "2000", "4096");
    }

    @Test
    public void aRootAdminsRepairAndTheCreationWriteTheSize() throws Exception {
        InstanceDetailTable table = new InstanceDetailTable();
        instanceResizedAfterItsDetailsAreLoaded(table);
        when(userVmDao.getNextInSequence(Long.class, "id")).thenReturn(vmId);
        lenient().when(uuidMgr.generateUuid(any(), any())).thenReturn("new-uuid");
        when(guestOSDao.findById(any())).thenReturn(mock(GuestOSVO.class));
        ReflectionTestUtils.setField(userVmManagerImpl, "_guestOSCategoryDao", mock(com.cloud.storage.dao.GuestOSCategoryDao.class));
        lenient().doReturn(false).when(userVmManagerImpl).checkIfDynamicScalingCanBeEnabled(any(), any(), any(), any());
        VMTemplateVO template = mock(VMTemplateVO.class);
        when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        ServiceOfferingVO offering = customOfferingWith(null);
        DataCenter zone = mock(DataCenter.class);
        com.cloud.host.Host host = mock(com.cloud.host.Host.class);
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallbackWithException.class)))
                    .thenAnswer(i -> ((TransactionCallbackWithException<?, ?>) i.getArgument(0)).doInTransaction(null));
            try (MockedStatic<com.cloud.utils.db.TransactionLegacy> txn = mockStatic(com.cloud.utils.db.TransactionLegacy.class)) {
                txn.when(com.cloud.utils.db.TransactionLegacy::currentTxn).thenReturn(mock(com.cloud.utils.db.TransactionLegacy.class));
                userVmManagerImpl.importVM(zone, host, template, "i-2-1-VM", "web", account, null, callerAccount, true, null, 2L, 3L, offering, null, 1L, null,
                        Hypervisor.HypervisorType.KVM, sizedDetails("4", "2000", "4096"), VirtualMachine.PowerState.PowerOff, null);
            }
        }
        assertSize(table, "4", "2000", "4096");
        verify(userVmDao).saveDetailsOfNewInstance(any(UserVmVO.class), anyList());

        table.detailsDao.addDetail(vmId, "cpuNumber", "16", true);
        assertSize(table, "16", "2000", "4096");
        table.detailsDao.removeDetail(vmId, "cpuNumber");
        assertNull(table.get(vmId, "cpuNumber"));
    }

    private static final List<String> NAMES_THE_DATABASE_TAKES_FOR_OTHERS = List.of("cpuNumb\u00e9r", "mem\u00f3ry", "cpuNumber ", "CPUNUMBER", "ssh.name.pref\u00edx",
            "guest.hostname ", "restartinprogr\u00e9ss", "rootdisksiz\u00e9", "k\u00e9yboard", "keyboard ", " keyboard", "");

    private static void assertNamesRefused(org.junit.function.ThrowingRunnable[] calls, String name) {
        for (org.junit.function.ThrowingRunnable call : calls) {
            InvalidParameterValueException e = assertThrows(name, InvalidParameterValueException.class, call);
            assertTrue(e.getMessage(), e.getMessage().contains("[" + name + "]"));
        }
    }

    @Test
    public void everyEntryPointRefusesANameTheDatabaseTakesForAnother() throws Exception {
        for (String name : NAMES_THE_DATABASE_TAKES_FOR_OTHERS) {
            Map<String, String> details = new HashMap<>(Map.of("cpuNumber", "64", "cpuSpeed", "2000", "memory", "4096", name, "64"));
            DeployVMCmd deploy = mock(DeployVMCmd.class);
            lenient().when(deploy.getDetails()).thenReturn(details);
            UpgradeVMCmd upgrade = mock(UpgradeVMCmd.class);
            lenient().when(upgrade.getDetails()).thenReturn(details);
            ScaleVMCmd scale = mock(ScaleVMCmd.class);
            lenient().when(scale.getDetails()).thenReturn(details);
            RestoreVMCmd reinstall = mock(RestoreVMCmd.class);
            lenient().when(reinstall.getDetails()).thenReturn(details);
            assertNamesRefused(new org.junit.function.ThrowingRunnable[] {() -> userVmManagerImpl.createVirtualMachine(deploy),
                    () -> userVmManagerImpl.upgradeVirtualMachine(upgrade), () -> userVmManagerImpl.upgradeVirtualMachine(scale),
                    () -> userVmManagerImpl.restoreVM(reinstall)}, name);

            InstanceDetailTable table = customInstance();
            table.put(vmId, VmDetailConstants.SSH_NAME_PREFIX, "admin", false);
            table.put(vmId, VmDetailConstants.RESTART_IN_PROGRESS, "job:7", false);
            List<String> before = table.names(vmId);
            assertNamesRefused(new org.junit.function.ThrowingRunnable[] {() -> updateCustomInstance(table, sizedDetails("4", "2000", "4096", name, "x"), false,
                    VirtualMachine.State.Running, VirtualMachine.State.Running, () -> { })}, name);
            assertEquals(before, table.names(vmId));
            assertSize(table, "4", "2000", "4096");
        }
    }

    @Test
    public void aCreationRefusesANameTheDatabaseTakesForAnotherWhereverItComesFrom() {
        ServiceOfferingVO offering = customOfferingWith(null);
        VMTemplateVO template = mock(VMTemplateVO.class);
        lenient().when(template.getFormat()).thenReturn(Storage.ImageFormat.QCOW2);
        lenient().when(userVmDao.getNextInSequence(Long.class, "id")).thenReturn(vmId);
        lenient().doReturn(false).when(userVmManagerImpl).checkIfDynamicScalingCanBeEnabled(any(), any(), any(), any());
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallbackWithException.class)))
                    .thenAnswer(i -> ((TransactionCallbackWithException<?, ?>) i.getArgument(0)).doInTransaction(null));
            for (String name : NAMES_THE_DATABASE_TAKES_FOR_OTHERS) {
                assertNamesRefused(new org.junit.function.ThrowingRunnable[] {() -> userVmManagerImpl.importVM(mock(DataCenter.class), mock(com.cloud.host.Host.class), template,
                        "i-2-1-VM", "web", account, null, callerAccount, true, null, 2L, 3L, offering, null, 1L, null, Hypervisor.HypervisorType.KVM,
                        sizedDetails("4", "2000", "4096", name, "64"), VirtualMachine.PowerState.PowerOff, null)}, name);
            }
        }
        verify(userVmDao, never()).persist(any());
    }

    @Test
    public void aTemplateGivesAnInstanceNeitherItsSizeNorANameTheDatabaseTakesForAnother() {
        assertEquals(Map.of("rootDiskController", "virtio"), UserVmManagerImpl.detailsTakenFromTemplate(Map.of("rootDiskController", "virtio", "cpuNumber", "64",
                "MEMORY", "1", "cpuNumb\u00e9r", "64", "ssh.name.pref\u00edx", "x", "keyboard ", "us")));
    }

    @Test
    public void anExtraConfigOfVmwareIsNoWayAround() {
        doReturn(true).when(userVmManagerImpl).isValidXenOrVmwareConfiguration(any(), any());
        UserVmVO vm = mock(UserVmVO.class);
        for (String name : List.of("MEMORY", "memory", "restartinprogress", "ssh.name.prefix", "")) {
            assertThrows(name, InvalidParameterValueException.class, () -> userVmManagerImpl.persistExtraConfigVmware(name + "=64", vm));
        }
        verify(vmInstanceDetailsDao, never()).addDetail(anyLong(), anyString(), anyString(), anyBoolean());
    }

    private InstanceDetailTable instanceWithLookAlikes() {
        InstanceDetailTable table = customInstance();
        table.put(vmId, "cpuNumb\u00e9r", "4", true);
        table.put(vmId, "mem\u00f3ry", "4096", true);
        table.put(vmId, "CPUSPEED", "1", true);
        table.put(vmId, "k\u00e9yboard", "fr", true);
        return table;
    }

    @Test
    public void anUpdateThatLeavesOutPlantedLookAlikesTouchesNoSizeRow() throws Exception {
        InstanceDetailTable table = instanceWithLookAlikes();

        updateCustomInstance(table, sizedDetails("4", "2000", "4096", "keyboard", "us"), false, VirtualMachine.State.Running, VirtualMachine.State.Running, () -> { });

        assertSize(table, "4", "2000", "4096");
        assertEquals("4", table.get(vmId, "cpuNumb\u00e9r"));
        assertEquals("4096", table.get(vmId, "mem\u00f3ry"));
        assertEquals("1", table.get(vmId, "CPUSPEED"));
        assertNull("the one left out", table.get(vmId, "k\u00e9yboard"));
        assertEquals("not the one it is taken for", "us", table.get(vmId, "keyboard"));
        assertEquals("h", table.get(vmId, "hidden"));
    }

    @Test
    public void aCleanupRemovesOnlyTheRowsItNames() throws Exception {
        InstanceDetailTable table = instanceWithLookAlikes();
        table.put(vmId, "hidd\u00e9n", "shown", true);

        updateCustomInstance(table, new HashMap<>(), true, VirtualMachine.State.Running, VirtualMachine.State.Running, () -> { });

        assertSize(table, "4", "2000", "4096");
        assertEquals("h", table.get(vmId, "hidden"));
        assertNull(table.get(vmId, "hidd\u00e9n"));
        assertNull(table.get(vmId, "keyboard"));
    }

    @Test
    public void aSizeChangeLeavesOneRowOfEachSizeItWrites() throws Exception {
        InstanceDetailTable table = instanceWithLookAlikes();

        updateCustomInstance(table, sizedDetails("8", "2000", "8192", "keyboard", "us"), false, VirtualMachine.State.Stopped, VirtualMachine.State.Stopped, () -> { });

        assertSize(table, "8", "2000", "8192");
        assertNull(table.get(vmId, "cpuNumb\u00e9r"));
        assertNull(table.get(vmId, "mem\u00f3ry"));
    }

    @Test
    public void aNameThatDiffersInCaseWritesTheStoredDetail() throws Exception {
        InstanceDetailTable table = customInstance();
        updateCustomInstance(table, sizedDetails("4", "2000", "4096", "KeyBoard", "us"), false, VirtualMachine.State.Running, VirtualMachine.State.Running, () -> { });
        assertEquals("us", table.get(vmId, "keyboard"));
        assertNull(table.get(vmId, "KeyBoard"));
    }

    @Test
    public void theDetailDaoReplacesAndRemovesOnlyRowsOfTheNameItIsGiven() {
        InstanceDetailTable table = new InstanceDetailTable();
        table.put(vmId, "ssh.name.prefix", "admin", false);
        table.put(vmId, "ssh.name.pref\u00edx", "x", true);

        table.detailsDao.addDetail(vmId, "ssh.name.pref\u00edx", "y", true);
        assertEquals("admin", table.get(vmId, "ssh.name.prefix"));
        assertEquals("y", table.get(vmId, "ssh.name.pref\u00edx"));
        table.detailsDao.removeDetail(vmId, "ssh.name.pref\u00edx");
        assertEquals(List.of("ssh.name.prefix"), table.names(vmId));
        table.detailsDao.removeDetail(vmId, "ssh.name.prefix ");
        assertEquals(List.of("ssh.name.prefix"), table.names(vmId));
        table.detailsDao.addDetail(vmId, "SSH.name.prefix", "z", true);
        assertEquals("of another case it is the same", List.of("SSH.name.prefix"), table.names(vmId));
        table.detailsDao.removeDetail(vmId, "ssh.name.prefix");
        assertTrue(table.names(vmId).isEmpty());
    }

    private static String nameOf(VMInstanceDetailVO detail) {
        return detail == null ? null : detail.getName();
    }

    private static List<String> namesOf(List<VMInstanceDetailVO> details) {
        return details.stream().map(VMInstanceDetailVO::getName).collect(java.util.stream.Collectors.toList());
    }

    private static void assertRead(InstanceDetailTable table, String name, String expected) {
        List<String> found = expected == null ? List.of() : List.of(expected);
        String value = expected == null ? null : table.get(vmId, expected);
        assertEquals(expected, nameOf(table.detailsDao.findDetail(vmId, name)));
        assertEquals(found, namesOf(table.detailsDao.findDetails(vmId, name)));
        assertEquals(found, namesOf(table.detailsDao.findDetails(name)));
        assertEquals(found, namesOf(table.detailsDao.findDetails(name, null, null)));
        assertEquals(found, namesOf(table.detailsDao.listDetailsForResourceIdsAndKey(List.of(vmId), name)));
        assertEquals("by the name asked for", value == null ? Map.of() : Map.of(name, value), table.detailsDao.listDetailsKeyPairs(vmId, List.of(name)));
    }

    @Test
    public void theDetailDaoReadsTheRowsThatItWrites() {
        for (String name : List.of(VmDetailConstants.RESTART_IN_PROGRESS, VmDetailConstants.CPU_OVER_COMMIT_RATIO, VmDetailConstants.CONFIG_DRIVE_LOCATION)) {
            String accented = name.replaceFirst("i", "\u00ed");
            InstanceDetailTable table = new InstanceDetailTable();
            table.put(vmId, accented, "accent", false);
            table.put(vmId, name + " ", "space", false);
            assertRead(table, name, null);

            table.put(vmId, name.toUpperCase(), "case", false);
            assertRead(table, name, name.toUpperCase());

            table.put(vmId, name, "exact", false);
            assertRead(table, name, name);
            assertRead(table, accented, accented);
            assertEquals("the exact row is not the other's", List.of(), table.detailsDao.findDetails(name, "case", null));

            table.detailsDao.removeDetail(vmId, name);
            assertRead(table, name, name.toUpperCase());
        }
    }

    @Test
    public void aRemovalOfEveryDetailButTheSizeKeepsTheSizeAndTheLifecycleState() {
        InstanceDetailTable table = new InstanceDetailTable();
        for (String name : List.of("cpuNumber", "cpuSpeed", "memory", "keyboard", VmDetailConstants.RESTART_IN_PROGRESS)) {
            table.put(vmId, name, "1", true);
        }
        table.detailsDao.removeDetailsButSize(vmId);
        assertEquals(List.of("cpuNumber", "cpuSpeed", "memory", VmDetailConstants.RESTART_IN_PROGRESS), table.names(vmId));
        table.detailsDao.removeDetails(vmId);
        assertEquals(List.of(VmDetailConstants.RESTART_IN_PROGRESS), table.names(vmId));
    }

    /** The CPU, memory and GPU counts of the owner of an Instance, as the resource limit manager is told of their changes. */
    private long[] countsOfTheOwner(long cpu, long memory, long gpu) {
        long[] counts = {cpu, memory, gpu};
        lenient().doAnswer(i -> counts[0] -= i.<Long>getArgument(4)).when(resourceLimitMgr).decrementVmCpuResourceCount(anyLong(), any(), any(), any(), any());
        lenient().doAnswer(i -> counts[1] -= i.<Long>getArgument(4)).when(resourceLimitMgr).decrementVmMemoryResourceCount(anyLong(), any(), any(), any(), any());
        lenient().doAnswer(i -> counts[0] += i.<Long>getArgument(4)).when(resourceLimitMgr).incrementVmCpuResourceCount(anyLong(), any(), any(), any(), any());
        lenient().doAnswer(i -> counts[1] += i.<Long>getArgument(4)).when(resourceLimitMgr).incrementVmMemoryResourceCount(anyLong(), any(), any(), any(), any());
        for (int sign : new int[] {-1, 1}) {
            org.mockito.stubbing.Answer<Void> count = i -> {
                ServiceOffering offering = i.getArgument(2);
                counts[0] += sign * offering.getCpu();
                counts[1] += sign * offering.getRamSize();
                counts[2] += sign * (offering.getGpuCount() == null ? 0 : offering.getGpuCount());
                return null;
            };
            com.cloud.user.ResourceLimitService told = lenient().doAnswer(count).when(resourceLimitMgr);
            if (sign < 0) {
                told.decrementVmResourceCount(anyLong(), any(), any(), any(), any());
            } else {
                told.incrementVmResourceCount(anyLong(), any(), any(), any(), any());
            }
        }
        return counts;
    }

    private interface Change {
        void run() throws Exception;
    }

    /** Destroys the Instance, which is on the offering once it is destroyed; the change commits before it leaves Stopped. Returns what is reserved. */
    private List<Object> destroyWhile(long offeringOnceDestroyed, Change change) throws Exception {
        com.cloud.vm.dao.VmStatsDao vmStatsDao = mock(com.cloud.vm.dao.VmStatsDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "vmStatsDao", vmStatsDao);
        org.apache.cloudstack.engine.service.api.OrchestrationService orchestration = mock(org.apache.cloudstack.engine.service.api.OrchestrationService.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_orchSrvc", orchestration);
        org.apache.cloudstack.engine.cloud.entity.api.VirtualMachineEntity entity = mock(org.apache.cloudstack.engine.cloud.entity.api.VirtualMachineEntity.class);
        when(orchestration.getVirtualMachine(any())).thenReturn(entity);
        when(entity.destroy(false)).thenAnswer(i -> {
            change.run();
            return true;
        });
        UserVmVO destroyed = mock(UserVmVO.class);
        lenient().when(destroyed.getId()).thenReturn(vmId);
        lenient().when(destroyed.getServiceOfferingId()).thenReturn(offeringOnceDestroyed);
        lenient().when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(destroyed);
        lenient().when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);
        lenient().when(accountManager.getAccount(anyLong())).thenReturn(callerAccount);
        List<Object> reserved = new ArrayList<>();
        try (MockedConstruction<CheckedReservation> ignored = Mockito.mockConstruction(CheckedReservation.class, (reservation, context) -> reserved.add(context.arguments().get(1)))) {
            userVmManagerImpl.destroyVm(vmId, false);
        }
        return reserved;
    }

    @Test
    public void aDestroyGivesBackTheSizeThatTheInstanceHasOnceItLeftStopped() throws Exception {
        for (String cpu : List.of("4", "2", "16")) {
            InstanceDetailTable table = customInstance();
            long[] counts = countsOfTheOwner(10 + 4, 1000 + 4096, 3);
            lenient().when(userVmVoMock.getServiceOfferingId()).thenReturn(CUSTOM_OFFERING);
            lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, CUSTOM_OFFERING)).thenAnswer(i -> customOfferingWith(table));

            List<Object> reserved = destroyWhile(CUSTOM_OFFERING, () -> {
                if (!cpu.equals("4")) {
                    updateCustomInstance(table, sizedDetails(cpu, "2000", "2048"), false, VirtualMachine.State.Stopped, VirtualMachine.State.Stopped, () -> { });
                }
            });

            assertArrayEquals(cpu, new long[] {10, 1000, 3}, counts);
            assertEquals(List.of(Resource.ResourceType.user_vm, Resource.ResourceType.cpu, Resource.ResourceType.memory), reserved);
        }
    }

    @Test
    public void aDestroyGivesBackTheGpusOfTheOfferingThatTheInstanceHasOnceItLeftStopped() throws Exception {
        ServiceOfferingVO gpu = offeringWithRoot(23L, true, 43L, 3L);
        lenient().when(gpu.getGpuCount()).thenReturn(2);
        ServiceOfferingVO cpu = offeringWithRoot(22L, true, 42L, null);
        lenient().when(cpu.getCpu()).thenReturn(1);
        lenient().when(cpu.getGpuCount()).thenReturn(0);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, 23L)).thenReturn(gpu);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, 22L)).thenReturn(cpu);
        lenient().when(userVmVoMock.getServiceOfferingId()).thenReturn(23L);
        long[] counts = countsOfTheOwner(10 + 4, 1000 + 4096, 3 + 2);

        destroyWhile(22L, () -> {
            counts[0] -= 3;
            counts[2] -= 2;
        });
        assertArrayEquals(new long[] {10, 1000, 3}, counts);

        long[] unchanged = countsOfTheOwner(10 + 4, 1000 + 4096, 3 + 2);
        destroyWhile(23L, () -> { });
        assertArrayEquals(new long[] {10, 1000, 3}, unchanged);
    }

    @Test
    public void aFailedDeploymentGivesBackTheOfferingThatTheInstanceHasOnceItLeftStopped() throws Exception {
        ServiceOfferingVO gpu = offeringWithRoot(23L, true, 43L, 3L);
        lenient().when(gpu.getGpuCount()).thenReturn(2);
        ServiceOfferingVO cpu = offeringWithRoot(22L, true, 42L, null);
        for (Long id : List.of(22L, 23L)) {
            ServiceOfferingVO offering = id == 22L ? cpu : gpu;
            lenient().when(_serviceOfferingDao.findById(vmId, (long) id)).thenReturn(offering);
            lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, (long) id)).thenReturn(offering);
        }
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);
        lenient().when(userVmVoMock.getServiceOfferingId()).thenReturn(23L);
        UserVmVO failed = mock(UserVmVO.class);
        lenient().when(failed.getId()).thenReturn(vmId);
        lenient().when(failed.getServiceOfferingId()).thenReturn(22L);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        when(virtualMachineManager.stateTransitTo(any(), eq(VirtualMachine.Event.OperationFailedToError), isNull())).thenAnswer(i -> {
            when(userVmDao.findById(vmId)).thenReturn(failed);
            return true;
        });
        ReflectionTestUtils.setField(userVmManagerImpl, "_alertMgr", mock(com.cloud.alert.AlertManager.class));

        ReflectionTestUtils.invokeMethod(userVmManagerImpl, "updateVmStateForFailedVmCreation", vmId, 1L, null);

        verify(resourceLimitMgr).decrementVmResourceCount(anyLong(), any(), eq(cpu), any(), any());
    }

    @Test
    public void aSizeChangeOfAnInstanceWhoseOwnerTemplateOrDisplayChangedMeanwhileIsRefused() {
        for (java.util.function.Consumer<VMInstanceVO> change : List.<java.util.function.Consumer<VMInstanceVO>>of(row -> lenient().when(row.getAccountId()).thenReturn(77L),
                row -> lenient().when(row.getTemplateId()).thenReturn(77L), row -> lenient().when(row.isDisplay()).thenReturn(true))) {
            changedOnTheLockedRow = change;
            InstanceDetailTable table = customInstance();
            InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> updateCustomInstance(table, sizedDetails("2", "2000", "4096"), false,
                    VirtualMachine.State.Stopped, VirtualMachine.State.Stopped, () -> { }));
            assertTrue(e.getMessage(), e.getMessage().contains("meanwhile"));
            assertSize(table, "4", "2000", "4096");
            verifyNothingIsCounted();
        }
    }

    @Test
    public void anOfferingChangeOfAnInstanceWhoseOwnerChangedMeanwhileIsRefused() {
        ServiceOfferingVO current = offeringWithRoot(21L, false, 41L, null);
        rootDiskOffering(41L, 0L);
        offeringWithRoot(22L, true, 42L, null);
        rootDiskOffering(42L, 0L);
        stoppedInstanceOn(current);
        VMInstanceDao vmInstanceDao = (VMInstanceDao) ReflectionTestUtils.getField(userVmManagerImpl, "_vmInstanceDao");
        VMInstanceVO moved = mock(VMInstanceVO.class);
        lenient().when(moved.getId()).thenReturn(OFFERING_CHANGE_VM_ID);
        lenient().when(moved.getState()).thenReturn(VirtualMachine.State.Stopped);
        lenient().when(moved.getServiceOfferingId()).thenReturn(21L);
        lenient().when(moved.getTemplateId()).thenReturn(templateId);
        lenient().when(moved.isDisplay()).thenReturn(true);
        lenient().when(moved.getAccountId()).thenReturn(6L);
        when(vmInstanceDao.lockRow(OFFERING_CHANGE_VM_ID, true)).thenReturn(moved);

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> userVmManagerImpl.upgradeVirtualMachine(OFFERING_CHANGE_VM_ID, 22L, new HashMap<>()));

        assertTrue(e.getMessage(), e.getMessage().contains("meanwhile"));
        verify(virtualMachineManager, never()).upgradeVmDb(anyLong(), any(), any());
    }

    @Test
    public void anInstanceWhoseSizeChangedMeanwhileIsNotMovedToAnotherAccount() {
        instanceToMove("admin");
        AccountVO ops = accountNamed("ops");
        lenient().when(accountDao.findAccountsByName("ops")).thenReturn(List.of(ops));
        lockOfInstanceNames();
        InstanceDetailTable table = customInstance();
        ServiceOfferingVO read = customOfferingWith(table);
        boolean[] locked = {false};
        lenient().when(userVmVoMock.getServiceOfferingId()).thenReturn(CUSTOM_OFFERING);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenAnswer(i -> locked[0] ? customOfferingWith(table) : read);
        lockOfTheMovedRow = i -> {
            locked[0] = true;
            table.detailsDao.addDetail(vmId, "cpuNumber", "1", true);
            return userVmVoMock;
        };

        InvalidParameterValueException e = assertThrows(InvalidParameterValueException.class, () -> moveTo(ops));

        assertTrue(e.getMessage(), e.getMessage().contains("meanwhile"));
        verify(userVmManagerImpl, never()).executeStepsToChangeOwnershipOfVm(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    public void aChangeOfTheDisplayFlagCountsTheSizeOfTheLockedInstanceAndWritesTheFlagWithIt() {
        ServiceOfferingVO stale = mock(ServiceOfferingVO.class);
        ServiceOfferingVO current = mock(ServiceOfferingVO.class);
        VMInstanceDao vmInstanceDao = mock(VMInstanceDao.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_vmInstanceDao", vmInstanceDao);
        VMInstanceVO row = mock(VMInstanceVO.class);
        lenient().when(row.getId()).thenReturn(vmId);
        lenient().when(row.getAccountId()).thenReturn(9L);
        boolean[] stored = {true};
        lenient().when(row.isDisplay()).thenAnswer(i -> stored[0]);
        boolean[] inside = {false, false};
        when(vmInstanceDao.lockRow(vmId, true)).thenAnswer(i -> {
            inside[1] = inside[0];
            return row;
        });
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Error);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(anyLong(), anyLong())).thenAnswer(i -> inside[1] ? current : stale);
        when(userVmDao.update(vmId, userVmVoMock)).thenAnswer(i -> {
            assertTrue("with the count", inside[0]);
            stored[0] = false;
            return true;
        });
        try (MockedStatic<Transaction> transaction = mockStatic(Transaction.class)) {
            transaction.when(() -> Transaction.execute(any(TransactionCallback.class))).thenAnswer(i -> {
                inside[0] = true;
                try {
                    return ((TransactionCallback<?>) i.getArgument(0)).doInTransaction(null);
                } finally {
                    inside[0] = false;
                }
            });
            userVmManagerImpl.updateDisplayVmFlag(false, vmId, userVmVoMock);
            userVmManagerImpl.updateDisplayVmFlag(false, vmId, userVmVoMock);
        }
        verify(resourceLimitMgr, times(1)).decrementVmResourceCount(eq(9L), eq(true), eq(current), any(), any());
        verify(userVmDao, times(1)).update(vmId, userVmVoMock);
    }

    private static final List<Resource.ResourceType> SIZE_TYPES = List.of(Resource.ResourceType.cpu, Resource.ResourceType.memory, Resource.ResourceType.gpu);

    /** An offering of the CPUs, memory and GPUs, which an Instance is on. */
    private ServiceOfferingVO sizedOffering(long id, long[] size) {
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        lenient().when(offering.getId()).thenReturn(id);
        lenient().when(offering.getCpu()).thenReturn((int) size[0]);
        lenient().when(offering.getRamSize()).thenReturn((int) size[1]);
        lenient().when(offering.getGpuCount()).thenReturn((int) size[2]);
        lenient().when(_serviceOfferingDao.findByIdIncludingRemoved(vmId, id)).thenReturn(offering);
        return offering;
    }

    /** What the counts are once the recount is made between the destroy's state change and its subtraction, and once the destroy has ended. */
    private List<List<Long>> countsOfADestroyRecountedMeanwhile(long[] read, long[] last) throws Exception {
        sizedOffering(51L, read);
        ServiceOfferingVO lastOffering = sizedOffering(52L, last);
        List<org.apache.cloudstack.reservation.ReservationVO> reservations = new ArrayList<>();
        org.apache.cloudstack.reservation.dao.ReservationDao reservationTable = mock(org.apache.cloudstack.reservation.dao.ReservationDao.class);
        when(reservationTable.persist(any())).thenAnswer(i -> {
            org.apache.cloudstack.reservation.ReservationVO reservation = i.getArgument(0);
            ReflectionTestUtils.setField(reservation, "id", 1L + reservations.size());
            reservations.add(reservation);
            return reservation;
        });
        when(reservationTable.remove(anyLong())).thenAnswer(i -> reservations.removeIf(reservation -> reservation.getId() == i.<Long>getArgument(0)));
        when(reservationTable.getReservationsForAccount(eq(2L), any(), isNull())).thenAnswer(i -> reservations.stream()
                .filter(reservation -> reservation.getResourceType() == i.getArgument(1)).collect(java.util.stream.Collectors.toList()));
        com.cloud.api.query.dao.UserVmJoinDao view = mock(com.cloud.api.query.dao.UserVmJoinDao.class);
        List<com.cloud.api.query.vo.UserVmJoinVO> counted = new ArrayList<>();
        for (Map.Entry<Long, long[]> instance : Map.of(vmId, last, 99L, new long[] {10, 1000, 3}).entrySet()) {
            com.cloud.api.query.vo.UserVmJoinVO row = mock(com.cloud.api.query.vo.UserVmJoinVO.class);
            lenient().when(row.getId()).thenReturn(instance.getKey());
            lenient().when(row.getCpu()).thenReturn((int) instance.getValue()[0]);
            lenient().when(row.getRamSize()).thenReturn((int) instance.getValue()[1]);
            lenient().when(row.getGpuCount()).thenReturn((int) instance.getValue()[2]);
            counted.add(row);
        }
        when(view.listByAccountServiceOfferingTemplateAndNotInState(eq(2L), anyList(), isNull(), isNull())).thenAnswer(i -> new ArrayList<>(counted));
        com.cloud.configuration.dao.ResourceCountDao countDao = mock(com.cloud.configuration.dao.ResourceCountDao.class);
        List<com.cloud.configuration.ResourceCountVO> stored = new ArrayList<>();
        for (int i = 0; i < SIZE_TYPES.size(); i++) {
            com.cloud.configuration.ResourceCountVO count = new com.cloud.configuration.ResourceCountVO(SIZE_TYPES.get(i), new long[] {10, 1000, 3}[i] + last[i], 2L,
                    Resource.ResourceOwnerType.Account);
            count.setId(1L + i);
            stored.add(count);
            lenient().when(countDao.findByOwnerAndTypeAndTag(2L, Resource.ResourceOwnerType.Account, SIZE_TYPES.get(i), null)).thenReturn(count);
        }
        com.cloud.resourcelimit.ResourceLimitManagerImpl limits = Mockito.spy(new com.cloud.resourcelimit.ResourceLimitManagerImpl());
        ReflectionTestUtils.setField((Object) limits, "reservationDao", reservationTable);
        ReflectionTestUtils.setField((Object) limits, "_userVmJoinDao", view);
        ReflectionTestUtils.setField((Object) limits, "_resourceCountDao", countDao);
        Mockito.doAnswer(i -> {
            assertSame(lastOffering, i.getArgument(2));
            for (int type = 0; type < last.length; type++) {
                stored.get(type).setCount(stored.get(type).getCount() - last[type]);
            }
            return null;
        }).when(limits).decrementVmResourceCount(anyLong(), any(), any(), any(), any());
        ReflectionTestUtils.setField(userVmManagerImpl, "reservationDao", reservationTable);
        ReflectionTestUtils.setField(userVmManagerImpl, "resourceLimitService", limits);
        ReflectionTestUtils.setField(userVmManagerImpl, "_resourceLimitMgr", limits);

        ReflectionTestUtils.setField(userVmManagerImpl, "vmStatsDao", mock(com.cloud.vm.dao.VmStatsDao.class));
        org.apache.cloudstack.engine.service.api.OrchestrationService orchestration = mock(org.apache.cloudstack.engine.service.api.OrchestrationService.class);
        ReflectionTestUtils.setField(userVmManagerImpl, "_orchSrvc", orchestration);
        org.apache.cloudstack.engine.cloud.entity.api.VirtualMachineEntity entity = mock(org.apache.cloudstack.engine.cloud.entity.api.VirtualMachineEntity.class);
        when(orchestration.getVirtualMachine(any())).thenReturn(entity);
        List<List<Long>> counts = new ArrayList<>();
        Runnable record = () -> counts.add(stored.stream().map(com.cloud.configuration.ResourceCountVO::getCount).collect(java.util.stream.Collectors.toList()));
        when(entity.destroy(false)).thenAnswer(i -> {
            counted.removeIf(row -> row.getId() == vmId);
            SIZE_TYPES.forEach(type -> limits.recalculateAccountResourceCount(2L, type, null));
            record.run();
            return true;
        });
        AccountVO owner = mock(AccountVO.class);
        lenient().when(owner.getAccountId()).thenReturn(2L);
        lenient().when(owner.getId()).thenReturn(2L);
        lenient().when(owner.getDomainId()).thenReturn(1L);
        when(accountManager.getAccount(anyLong())).thenReturn(owner);
        UserVmVO destroyed = mock(UserVmVO.class);
        lenient().when(destroyed.getId()).thenReturn(vmId);
        lenient().when(destroyed.getAccountId()).thenReturn(2L);
        lenient().when(destroyed.getServiceOfferingId()).thenReturn(52L);
        when(userVmDao.findByIdIncludingRemoved(vmId)).thenReturn(destroyed);
        when(userVmDao.findById(vmId)).thenReturn(userVmVoMock);
        lenient().when(userVmVoMock.getId()).thenReturn(vmId);
        lenient().when(userVmVoMock.getState()).thenReturn(VirtualMachine.State.Stopped);
        lenient().when(userVmVoMock.getServiceOfferingId()).thenReturn(51L);
        lenient().when(userVmVoMock.getAccountId()).thenReturn(2L);

        userVmManagerImpl.destroyVm(vmId, false);

        record.run();
        assertTrue("nothing stays reserved", reservations.isEmpty());
        return counts;
    }

    @Test
    public void aRecountBetweenTheStateChangeOfADestroyAndItsSubtractionLeavesTheRightCounts() throws Exception {
        List<Long> left = List.of(10L, 1000L, 3L);
        long[] size = {4, 4096, 2};
        List<List<Long>> counts = countsOfADestroyRecountedMeanwhile(size, size);
        assertEquals("what is still to be subtracted is counted", List.of(14L, 5096L, 5L), counts.get(0));
        assertEquals(left, counts.get(1));

        for (long[] last : new long[][] {{2, 2048, 2}, {16, 8192, 2}, {1, 1024, 0}}) {
            assertEquals("the size changed meanwhile", left, countsOfADestroyRecountedMeanwhile(size, last).get(1));
        }
        assertEquals("the Instance took GPUs meanwhile", left, countsOfADestroyRecountedMeanwhile(new long[] {4, 4096, 0}, size).get(1));
    }
}
