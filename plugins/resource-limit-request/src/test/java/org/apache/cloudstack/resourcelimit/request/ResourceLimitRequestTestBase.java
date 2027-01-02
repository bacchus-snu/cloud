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
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;

import javax.persistence.Column;

import org.apache.cloudstack.acl.ControlledEntity;
import org.apache.cloudstack.api.response.ListResponse;
import org.apache.cloudstack.context.CallContext;
import org.apache.cloudstack.framework.config.ConfigKey;
import org.apache.cloudstack.framework.config.ConfigKeyScheduledExecutionWrapper;
import org.apache.cloudstack.framework.config.dao.ConfigurationDao;
import org.apache.cloudstack.framework.config.impl.ConfigDepotImpl;
import org.apache.cloudstack.framework.messagebus.MessageBus;
import org.apache.cloudstack.resourcelimit.request.api.command.AmendResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ListResourceLimitRequestsCmd;
import org.apache.cloudstack.resourcelimit.request.api.response.ResourceLimitRequestResponse;
import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestChangeDao;
import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestDao;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;
import org.junit.After;
import org.junit.Before;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.alert.AlertManager;
import com.cloud.configuration.Resource.ResourceOwnerType;
import com.cloud.configuration.Resource.ResourceType;
import com.cloud.configuration.ResourceLimitVO;
import com.cloud.configuration.dao.ResourceLimitDao;
import com.cloud.domain.DomainVO;
import com.cloud.domain.dao.DomainDao;
import com.cloud.exception.PermissionDeniedException;
import com.cloud.service.ServiceOfferingVO;
import com.cloud.service.dao.ServiceOfferingDao;
import com.cloud.user.Account;
import com.cloud.user.AccountManager;
import com.cloud.user.AccountVO;
import com.cloud.user.ResourceLimitService;
import com.cloud.user.User;
import com.cloud.user.UserVO;
import com.cloud.user.dao.AccountDao;
import com.cloud.user.dao.UserDao;
import com.cloud.utils.Pair;
import com.cloud.utils.Ternary;
import com.cloud.utils.db.Filter;
import com.cloud.utils.db.TransactionCallback;
import com.cloud.utils.exception.CloudRuntimeException;

/** The service over in-memory tables, accounts and settings; what it writes is rolled back when its transaction fails. */
@RunWith(MockitoJUnitRunner.Silent.class)
public abstract class ResourceLimitRequestTestBase {

    protected static final long SYSTEM = Account.ACCOUNT_ID_SYSTEM;
    protected static final long ADMIN = 2L;
    protected static final long STUDENT = 5L;
    protected static final long CLASSMATE = 6L;
    protected static final long TEACHER = 7L;
    protected static final long RESOURCE_ADMIN = 8L;
    protected static final long OUTSIDER = 13L;
    protected static final long MEMBER = 9L;
    protected static final long PROJECT = 12L;
    protected static final long DOMAIN = 3L;
    protected static final long OTHER_DOMAIN = 4L;
    protected static final long GIB = 1024L * 1024L * 1024L;
    protected static final List<String> TAGS = Arrays.asList("cpu", "a6000", "a100-40g", "a100-80g", "gtx1080");
    protected static final String ASK_EXPIRY = "2026-11-30";
    /** the columns of a request that no transition changes, and expiry_warning_days, which counts mails sent and is no decision */
    protected static final Set<String> NOT_IN_THE_JOURNAL = Set.of("id", "uuid", "account_id", "domain_id", "created", "removed", "expiry_warning_days");
    protected static final List<String> GRANT_COLUMNS = Arrays.asList("state", "approved_cpu", "approved_memory_mib", "approved_storage_gib", "approved_gpus",
            "approved_expiry");

    @Spy
    @InjectMocks
    protected ResourceLimitRequestServiceImpl service = new ResourceLimitRequestServiceImpl();

    @Mock
    protected ResourceLimitRequestDao requestDao;
    @Mock
    protected ResourceLimitRequestChangeDao changeDao;
    @Mock
    protected AccountManager accountManager;
    @Mock
    protected AccountDao accountDao;
    @Mock
    protected DomainDao domainDao;
    @Mock
    protected UserDao userDao;
    @Mock
    protected ResourceLimitService resourceLimitService;
    @Mock
    protected ResourceLimitDao resourceLimitDao;
    @Mock
    protected ServiceOfferingDao serviceOfferingDao;
    @Mock
    protected ConfigurationDao configurationDao;
    @Mock
    protected MessageBus messageBus;
    @Mock
    protected AlertManager alertManager;

    protected final ConfigDepotImpl configDepot = mock(ConfigDepotImpl.class);
    protected final Map<String, String> settings = new HashMap<>();
    protected final Map<Long, AccountVO> accounts = new LinkedHashMap<>();
    protected final Map<Long, ResourceLimitRequestVO> requests = new LinkedHashMap<>();
    protected final Map<Long, ResourceLimitRequestChangeVO> changes = new LinkedHashMap<>();
    protected final Map<String, Long> limits = new HashMap<>();
    protected final List<String> writes = new ArrayList<>();
    protected final List<String> events = new ArrayList<>();
    protected final List<ServiceOfferingVO> oneGpuOfferings = new ArrayList<>();
    protected final List<ServiceOfferingVO> offeringsWithoutGpu = new ArrayList<>();
    protected final List<ServiceOfferingVO> offeringsOfSeveralGpus = new ArrayList<>();
    protected Date now = Date.from(Instant.parse("2026-11-01T03:00:00Z"));
    protected final Set<Long> removedAccounts = new HashSet<>();
    /** the rows as the last persist or update wrote them, by entity */
    private Map<Object, Map<String, Object>> stored = new IdentityHashMap<>();
    private final Set<Long> lockedAccounts = new HashSet<>();
    /** the writes of requests and journal entries, those of failed transactions too */
    protected int stores;
    private boolean removingAccount;
    protected boolean inTransaction;
    protected int transactions;
    protected Integer failAtWrite;
    protected User systemUser;
    protected Account systemAccount;

    @Before
    public void setUp() {
        ConfigKey.init(configDepot);
        when(configDepot.getConfigStringValue(anyString(), any(ConfigKey.Scope.class), nullable(Long.class))).thenAnswer(i -> settings.get((String)i.getArgument(0)));
        when(configurationDao.getValue(anyString())).thenAnswer(i -> settings.get((String)i.getArgument(0)));
        when(configurationDao.getValueAndInitIfNotExist(anyString(), anyString(), anyString()))
                .thenAnswer(i -> settings.computeIfAbsent(i.getArgument(0), name -> i.getArgument(2)));
        when(configurationDao.update(anyString(), anyString(), anyString())).thenAnswer(i -> {
            settings.put(i.getArgument(0), i.getArgument(2));
            return true;
        });
        settings.put("max.account.cpus", "2");
        settings.put("max.account.memory", "4096");
        settings.put("max.account.primary.storage", "20");
        settings.put("max.account.gpus", "0");
        settings.put("max.account.snapshots", "-1");
        settings.put("max.account.secondary.storage", "400");

        doAnswer(i -> now).when(service).now();
        doAnswer(i -> {
            assertFalse("transitions do not nest", inTransaction);
            Map<String, Long> limitsBefore = new HashMap<>(limits);
            Map<Long, ResourceLimitRequestVO> requestsBefore = new LinkedHashMap<>(requests);
            Map<Long, ResourceLimitRequestChangeVO> changesBefore = new LinkedHashMap<>(changes);
            Map<Object, Map<String, Object>> storedBefore = new IdentityHashMap<>(stored);
            int writesBefore = writes.size();
            int eventsBefore = events.size();
            transactions++;
            inTransaction = true;
            lockedAccounts.clear();
            try {
                Object result = ((TransactionCallback<?>)i.getArgument(0)).doInTransaction(null);
                for (Object entity : entities()) {
                    assertEquals("a changed row is written: " + entity, columns(entity), stored.get(entity));
                }
                requests.keySet().forEach(this::assertNumbered);
                return result;
            } catch (RuntimeException e) {
                replace(limits, limitsBefore);
                replace(requests, requestsBefore);
                replace(changes, changesBefore);
                stored = storedBefore;
                stored.forEach(ResourceLimitRequestTestBase::restore);
                writes.subList(writesBefore, writes.size()).clear();
                events.subList(eventsBefore, events.size()).clear();
                throw e;
            } finally {
                inTransaction = false;
            }
        }).when(service).inTransaction(any());
        doAnswer(i -> {
            Account owner = i.getArgument(1);
            events.add(i.getArgument(2) + " " + owner.getId() + " by " + i.getArgument(0) + ": " + i.getArgument(3));
            return null;
        }).when(service).recordEvent(anyLong(), any(Account.class), anyString(), anyString());
        doAnswer(i -> {
            removingAccount = true;
            try {
                return i.callRealMethod();
            } finally {
                removingAccount = false;
            }
        }).when(service).onAccountRemoved(any());
        doReturn((Executor)Runnable::run).when(service).mailExecutor();
        doAnswer(i -> new ArrayList<>(oneGpuOfferings)).when(service).listOneGpuOfferings();
        doAnswer(i -> new ArrayList<>(offeringsWithoutGpu)).when(service).listOfferingsWithoutGpu();
        lenient().doAnswer(i -> {
            List<ServiceOfferingVO> withGpus = new ArrayList<>(oneGpuOfferings);
            withGpus.addAll(offeringsOfSeveralGpus);
            return withGpus;
        }).when(service).listGpuOfferings();
        ServiceOfferingVO cpuOffering = mock(ServiceOfferingVO.class);
        when(cpuOffering.getHostTag()).thenReturn("cpu");
        offeringsWithoutGpu.add(cpuOffering);
        gpuOffering(31L, "a6000", 12, 24 * 1024);
        gpuOffering(32L, "a100-40g", 12, 96 * 1024);
        gpuOffering(33L, "a100-80g", 12, 96 * 1024);
        gpuOffering(34L, "gtx1080", 6, 12 * 1024);
        when(resourceLimitService.getResourceLimitHostTags()).thenAnswer(i -> new ArrayList<>(TAGS));

        account(SYSTEM, "system", Account.Type.ADMIN, null);
        account(ADMIN, "admin", Account.Type.ADMIN, "admin@example.org");
        account(STUDENT, "student", Account.Type.NORMAL, "student@example.org");
        account(CLASSMATE, "classmate", Account.Type.NORMAL, "classmate@example.org");
        account(TEACHER, "teacher", Account.Type.DOMAIN_ADMIN, "teacher@example.org");
        account(MEMBER, "member", Account.Type.ADMIN, "member@example.org");
        account(RESOURCE_ADMIN, "operator", Account.Type.RESOURCE_DOMAIN_ADMIN, "operator@example.org", OTHER_DOMAIN);
        account(OUTSIDER, "outsider", Account.Type.NORMAL, "outsider@example.org", OTHER_DOMAIN);
        account(PROJECT, "PrjAcct-course", Account.Type.PROJECT, null);
        when(accountManager.isRootAdmin(anyLong())).thenAnswer(i -> {
            AccountVO account = accounts.get((Long)i.getArgument(0));
            return account != null && account.getType() == Account.Type.ADMIN;
        });
        when(accountDao.listAll()).thenAnswer(i -> accounts.values().stream().filter(a -> !removedAccounts.contains(a.getId())).collect(Collectors.toList()));
        when(accountDao.findById(anyLong())).thenAnswer(i -> existing(i.getArgument(0)));
        when(accountDao.findByIdIncludingRemoved(anyLong())).thenAnswer(i -> accounts.get((Long)i.getArgument(0)));
        when(accountDao.lockRow(anyLong(), anyBoolean())).thenAnswer(i -> {
            assertTrue("an account is locked inside a transaction", inTransaction);
            return lock(i.getArgument(0));
        });
        systemUser = mock(User.class);
        when(systemUser.getId()).thenReturn(User.UID_SYSTEM);
        systemAccount = accounts.get(SYSTEM);
        when(accountManager.getSystemUser()).thenReturn(systemUser);
        when(accountManager.getSystemAccount()).thenReturn(systemAccount);
        DomainVO domain = mock(DomainVO.class);
        when(domain.getName()).thenReturn("students");
        when(domain.getUuid()).thenReturn("domain-uuid");
        when(domainDao.findByIdIncludingRemoved(DOMAIN)).thenReturn(domain);

        // the access rules of the account manager: a normal account reaches only its own; admin accounts reach every account
        doAnswer(i -> {
            Account caller = i.getArgument(0);
            for (Object entity : Arrays.copyOfRange(i.getArguments(), 3, i.getArguments().length)) {
                long owner = entity instanceof Account ? ((Account)entity).getId() : ((ResourceLimitRequestVO)entity).getAccountId();
                if (caller.getType() == Account.Type.NORMAL && owner != caller.getId()) {
                    throw new PermissionDeniedException("no access");
                }
            }
            return null;
        }).when(accountManager).checkAccess(any(Account.class), isNull(), eq(true), any(ControlledEntity[].class));
        when(accountManager.finalizeOwner(any(Account.class), nullable(String.class), nullable(Long.class), isNull())).thenAnswer(i -> {
            Account caller = i.getArgument(0);
            String name = i.getArgument(1);
            if (name == null) {
                return caller;
            }
            Account owner = accounts.values().stream().filter(a -> a.getAccountName().equals(name)).findFirst().orElseThrow();
            if (caller.getType() == Account.Type.NORMAL && owner.getId() != caller.getId()) {
                throw new PermissionDeniedException("no access");
            }
            return owner;
        });
        // as stock: a normal account sees its own; without listall an account sees its own; with listall a domain admin sees its
        // subtree and other admin types are not narrowed here
        doAnswer(i -> {
            Account caller = i.getArgument(0);
            Long id = i.getArgument(1);
            List<Long> permitted = i.getArgument(4);
            Ternary<Long, Boolean, ?> scope = i.getArgument(5);
            boolean listAll = i.getArgument(6);
            if (scope.first() == null) {
                if (caller.getType() == Account.Type.NORMAL) {
                    permitted.add(caller.getId());
                } else if (!listAll) {
                    if (id == null) {
                        permitted.add(caller.getId());
                    } else if (caller.getType() != Account.Type.ADMIN) {
                        scope.first(caller.getDomainId());
                        scope.second(true);
                    }
                } else if (caller.getType() == Account.Type.DOMAIN_ADMIN) {
                    scope.first(caller.getDomainId());
                    scope.second(true);
                }
            } else if (caller.getType() == Account.Type.NORMAL) {
                permitted.add(caller.getId());
            }
            return null;
        }).when(accountManager).buildACLSearchParameters(any(Account.class), nullable(Long.class), nullable(String.class), isNull(), any(), any(), anyBoolean(),
                eq(false));

        when(requestDao.persist(any(ResourceLimitRequestVO.class))).thenAnswer(i -> {
            ResourceLimitRequestVO request = i.getArgument(0);
            ReflectionTestUtils.setField(request, "id", (long)(requests.size() + 100));
            ReflectionTestUtils.setField(request, "created", now);
            requests.put(request.getId(), request);
            store(request, request.getAccountId());
            return request;
        });
        when(requestDao.findById(anyLong())).thenAnswer(i -> {
            ResourceLimitRequestVO request = requests.get((Long)i.getArgument(0));
            assertLocked(request);
            return request;
        });
        when(requestDao.lockRow(anyLong(), eq(true))).thenAnswer(i -> {
            assertTrue("a request is locked inside a transaction", inTransaction);
            return requests.get((Long)i.getArgument(0));
        });
        when(requestDao.update(anyLong(), any(ResourceLimitRequestVO.class))).thenAnswer(i -> {
            ResourceLimitRequestVO request = i.getArgument(1);
            assertEquals(Long.valueOf(request.getId()), i.getArgument(0));
            store(request, request.getAccountId());
            return true;
        });
        when(changeDao.persist(any(ResourceLimitRequestChangeVO.class))).thenAnswer(i -> {
            ResourceLimitRequestChangeVO change = i.getArgument(0);
            assertTrue("the number is not taken: " + change, journalOf(change.getRequestId()).stream().noneMatch(c -> c.getSeq() == change.getSeq()));
            ReflectionTestUtils.setField(change, "id", (long)(changes.size() + 500));
            changes.put(change.getId(), change);
            assertFalse("no stamp is later than the clock: " + change, change.getCreated().after(now));
            store(change, requests.get(change.getRequestId()).getAccountId());
            return change;
        });
        when(changeDao.findById(anyLong())).thenAnswer(i -> {
            ResourceLimitRequestChangeVO change = changes.get((Long)i.getArgument(0));
            assertLocked(change == null ? null : requests.get(change.getRequestId()));
            return change;
        });
        when(changeDao.update(anyLong(), any(ResourceLimitRequestChangeVO.class))).thenAnswer(i -> {
            ResourceLimitRequestChangeVO change = i.getArgument(1);
            assertEquals(Long.valueOf(change.getId()), i.getArgument(0));
            assertFalse("no stamp is later than the clock: " + change, change.getDecidedAt().after(now));
            store(change, requests.get(change.getRequestId()).getAccountId());
            return true;
        });
        when(changeDao.revisionOf(anyLong())).thenAnswer(i -> revisionIn(i.getArgument(0)));
        when(changeDao.revisionsOf(any())).thenAnswer(i -> ((Collection<?>)i.getArgument(0)).stream().map(id -> (Long)id).filter(id -> !journalOf(id).isEmpty())
                .collect(Collectors.toMap(id -> id, this::revisionIn)));
        when(changeDao.findByEvent(anyLong(), anyLong())).thenAnswer(i -> journalOf(i.getArgument(0)).stream()
                .filter(c -> c.getSeq() == (Long)i.getArgument(1) || Objects.equals(c.getEndedSeq(), i.getArgument(1)))
                .findFirst().orElse(null));
        when(changeDao.listPendingAsks(any())).thenAnswer(i -> changes.values().stream().filter(ResourceLimitRequestTestBase::waits)
                .filter(c -> ((Collection<?>)i.getArgument(0)).contains(c.getRequestId())).collect(Collectors.toList()));
        when(changeDao.listLastFinished(any())).thenAnswer(i -> ((Collection<?>)i.getArgument(0)).stream().map(id -> journalInOrder((Long)id).stream()
                .filter(c -> !waits(c)).reduce((earlier, later) -> later).orElse(null)).filter(Objects::nonNull).collect(Collectors.toList()));
        when(changeDao.listJournal(anyLong(), nullable(Long.class), nullable(Long.class))).thenAnswer(i -> journalInOrder(i.getArgument(0)).stream()
                .skip(i.getArgument(1) == null ? 0L : (Long)i.getArgument(1)).limit(i.getArgument(2) == null ? Long.MAX_VALUE : (Long)i.getArgument(2))
                .collect(Collectors.toList()));
        when(changeDao.countJournal(anyLong())).thenAnswer(i -> journalOf(i.getArgument(0)).size());
        when(changeDao.listPendingAsks()).thenAnswer(i -> changes.values().stream().filter(ResourceLimitRequestTestBase::waits).collect(Collectors.toList()));
        when(changeDao.findPendingAsk(anyLong())).thenAnswer(i -> {
            List<ResourceLimitRequestChangeVO> waiting = journalOf(i.getArgument(0)).stream().filter(ResourceLimitRequestTestBase::waits)
                    .collect(Collectors.toList());
            assertTrue("one ask waits per request", waiting.size() <= 1);
            return waiting.isEmpty() ? null : waiting.get(0);
        });
        when(changeDao.listPendingAsksByAccount(anyLong())).thenAnswer(i -> changes.values().stream().filter(ResourceLimitRequestTestBase::waits)
                .filter(c -> requests.get(c.getRequestId()).getAccountId() == (Long)i.getArgument(0)).collect(Collectors.toList()));
        when(requestDao.listByAccountAndStates(anyLong(), any(ResourceLimitRequestVO.State[].class))).thenAnswer(i -> {
            long accountId = i.getArgument(0);
            List<ResourceLimitRequestVO.State> states = new ArrayList<>();
            for (Object state : Arrays.copyOfRange(i.getArguments(), 1, i.getArguments().length)) {
                if (state instanceof ResourceLimitRequestVO.State[]) {
                    states.addAll(Arrays.asList((ResourceLimitRequestVO.State[])state));
                } else {
                    states.add((ResourceLimitRequestVO.State)state);
                }
            }
            return requests.values().stream().filter(r -> r.getAccountId() == accountId && states.contains(r.getState())).collect(Collectors.toList());
        });
        when(requestDao.listByState(any(ResourceLimitRequestVO.State.class))).thenAnswer(i -> requests.values().stream()
                .filter(r -> r.getState() == i.getArgument(0)).collect(Collectors.toList()));
        when(requestDao.listApprovedWithExpiry()).thenAnswer(i -> requests.values().stream()
                .filter(r -> r.getState() == ResourceLimitRequestVO.State.Approved && r.getApprovedExpiry() != null).collect(Collectors.toList()));
        when(requestDao.search(nullable(Long.class), nullable(ResourceLimitRequestVO.State.class), any(), nullable(Long.class), anyBoolean(), any(Filter.class)))
                .thenAnswer(i -> {
                    Long id = i.getArgument(0);
                    ResourceLimitRequestVO.State state = i.getArgument(1);
                    List<Long> permitted = i.getArgument(2);
                    Long domainId = i.getArgument(3);
                    List<ResourceLimitRequestVO> found = requests.values().stream()
                            .filter(r -> id == null || r.getId() == id)
                            .filter(r -> state == null || r.getState() == state)
                            .filter(r -> permitted.isEmpty() || permitted.contains(r.getAccountId()))
                            .filter(r -> !permitted.isEmpty() || domainId == null || r.getDomainId() == domainId)
                            .collect(Collectors.toList());
                    return new Pair<>(found, found.size());
                });

        when(requestDao.searchWaiting(nullable(Long.class), nullable(ResourceLimitRequestVO.State.class), any(), nullable(Long.class), anyBoolean(), any()))
                .thenAnswer(i -> requestDao.search(i.getArgument(0), i.getArgument(1), i.getArgument(2), i.getArgument(3), i.getArgument(4),
                        new Filter(ResourceLimitRequestVO.class, "id", true)).first().stream()
                        .filter(r -> r.getState() == ResourceLimitRequestVO.State.Pending || ((Collection<?>)i.getArgument(5)).contains(r.getId()))
                        .collect(Collectors.toList()));
        // as stock: no row means the default, and a tag without a row follows the untagged limit
        when(resourceLimitService.findCorrectResourceLimitForAccount(any(Account.class), any(ResourceType.class), nullable(String.class))).thenAnswer(i -> {
            long accountId = ((Account)i.getArgument(0)).getId();
            Long stored = limits.get(key(accountId, i.getArgument(1), i.getArgument(2)));
            return stored != null ? stored : limits.getOrDefault(key(accountId, i.getArgument(1), null), -1L);
        });

        when(resourceLimitService.updateResourceLimit(anyLong(), isNull(), any(Integer.class), anyLong(), nullable(String.class))).thenAnswer(i -> {
            assertTrue("limits are written in the account's transaction", inTransaction);
            assertEquals("limits are written as the system", SYSTEM, CallContext.current().getCallingAccount().getId());
            if (failAtWrite != null && writes.size() == failAtWrite) {
                throw new CloudRuntimeException("database connection lost");
            }
            long accountId = i.getArgument(0);
            ResourceType type = typeOf(i.getArgument(2));
            long max = i.getArgument(3);
            String tag = i.getArgument(4);
            limits.put(key(accountId, type, tag), ResourceType.isStorageType(type) && max >= 0 ? max * GIB : max);
            writes.add(key(accountId, type, tag) + "=" + max);
            return null;
        });
        when(resourceLimitDao.findByOwnerIdAndTypeAndTag(anyLong(), eq(ResourceOwnerType.Account), any(ResourceType.class), nullable(String.class))).thenAnswer(i -> {
            Long stored = limits.get(key(i.getArgument(0), i.getArgument(2), i.getArgument(3)));
            return stored == null ? null : new ResourceLimitVO(i.getArgument(2), stored, i.getArgument(0), ResourceOwnerType.Account, i.getArgument(3));
        });

        as(STUDENT);
    }

    @After
    public void tearDown() {
        CallContext.unregisterAll();
        ConfigKey.init(null);
    }

    protected AccountVO lock(long accountId) {
        lockedAccounts.add(accountId);
        return existing(accountId);
    }

    /** Takes the request's columns, which the test set itself, as what the database holds. */
    protected void restored(ResourceLimitRequestVO request) {
        stored.put(request, columns(request));
    }

    private AccountVO existing(Long accountId) {
        return removedAccounts.contains(accountId) ? null : accounts.get(accountId);
    }

    private static <K, V> void replace(Map<K, V> map, Map<K, V> content) {
        map.clear();
        map.putAll(content);
    }

    private List<Object> entities() {
        List<Object> entities = new ArrayList<>(requests.values());
        entities.addAll(changes.values());
        return entities;
    }

    private void store(Object entity, long accountId) {
        assertTrue("a request and its journal are written inside a transaction", inTransaction);
        assertTrue("a request and its journal are written under the lock on the account", removingAccount || removedAccounts.contains(accountId)
                || lockedAccounts.contains(accountId));
        stored.put(entity, columns(entity));
        stores++;
    }

    /** Empties the tables and the records, and gives every account its state back. */
    protected void clear() {
        requests.clear();
        changes.clear();
        stored.clear();
        limits.clear();
        writes.clear();
        events.clear();
        removedAccounts.clear();
    }

    private void assertLocked(ResourceLimitRequestVO request) {
        assertTrue("a row is read under the lock on the account of the request", !inTransaction || removingAccount || request == null
                || removedAccounts.contains(request.getAccountId()) || lockedAccounts.contains(request.getAccountId()));
    }

    /** Closes the request as a server that does not know the journal does: an ask that waits waits on, and no entry is written. */
    protected void closedElsewhere(ResourceLimitRequestVO request, ResourceLimitRequestVO.State state, Date decided) {
        request.setState(state);
        if (state == ResourceLimitRequestVO.State.Revoked) {
            request.decide(MEMBER * 10, decided, "the term ended");
        }
        restored(request);
    }

    /** An ask of the account on the request that nothing of this service wrote, whatever the state of the request. */
    protected ResourceLimitRequestChangeVO leftAsk(ResourceLimitRequestVO request) {
        ResourceLimitRequestChangeVO ask = ResourceLimitRequestChangeVO.ask(request, revisionIn(request.getId()) + 1, request.getAccountId() * 10, now, 12, 0, 0, null, request.getRequestedExpiry(),
                "left");
        ReflectionTestUtils.setField(ask, "id", (long)(changes.size() + 500));
        changes.put(ask.getId(), ask);
        stored.put(ask, columns(ask));
        return ask;
    }

    /** The events of a request are numbered from 1, each once and none left out, and nothing is stamped with a time to come. */
    private void assertNumbered(long requestId) {
        List<Long> numbers = new ArrayList<>();
        for (ResourceLimitRequestChangeVO change : journalOf(requestId)) {
            numbers.add(change.getSeq());
            assertEquals("an ask has the number of its end when it has ended: " + change, change.getKind() == ResourceLimitRequestChangeVO.Kind.Ask && !waits(change),
                    change.getEndedSeq() != null);
            if (change.getEndedSeq() != null) {
                numbers.add(change.getEndedSeq());
            }
        }
        Collections.sort(numbers);
        for (int i = 0; i < numbers.size(); i++) {
            assertEquals("the numbers of the events: " + numbers, Long.valueOf(i + 1), numbers.get(i));
        }
    }

    private long revisionIn(Long requestId) {
        return journalOf(requestId).stream().mapToLong(ResourceLimitRequestTestBase::lastNumberOf).max().orElse(0);
    }

    protected static long lastNumberOf(ResourceLimitRequestChangeVO change) {
        return change.getEndedSeq() == null ? change.getSeq() : change.getEndedSeq();
    }

    private List<ResourceLimitRequestChangeVO> journalInOrder(long requestId) {
        return journalOf(requestId).stream().sorted(Comparator.comparingLong(ResourceLimitRequestTestBase::lastNumberOf)).collect(Collectors.toList());
    }

    private static boolean waits(ResourceLimitRequestChangeVO change) {
        return change.getKind() == ResourceLimitRequestChangeVO.Kind.Ask && change.getState() == ResourceLimitRequestChangeVO.State.Pending;
    }

    private static void restore(Object entity, Map<String, Object> columns) {
        for (Field field : entity.getClass().getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                ReflectionTestUtils.setField(entity, field.getName(), columns.get(column.name()));
            }
        }
    }

    /** @return the values of the entity per column, as they are now */
    protected static Map<String, Object> columns(Object entity) {
        Map<String, Object> columns = new TreeMap<>();
        for (Field field : entity.getClass().getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                columns.put(column.name(), ReflectionTestUtils.getField(entity, field.getName()));
            }
        }
        return columns;
    }

    /** @return the entries of the request's journal, oldest first */
    protected List<ResourceLimitRequestChangeVO> journalOf(long requestId) {
        return changes.values().stream().filter(c -> c.getRequestId() == requestId).collect(Collectors.toList());
    }

    /** Checks an entry against the whole row before the change, by column, and the state and grant after it. */
    protected static void assertSnapshots(ResourceLimitRequestChangeVO change, Map<String, Object> before, Map<String, Object> after) {
        Map<String, Object> entry = columns(change);
        for (Map.Entry<String, Object> column : before.entrySet()) {
            if (!NOT_IN_THE_JOURNAL.contains(column.getKey())) {
                assertTrue("the journal holds " + column.getKey(), entry.containsKey("before_" + column.getKey()));
                assertEquals(change + ": " + column.getKey() + " before", column.getValue(), entry.get("before_" + column.getKey()));
            }
        }
        for (String column : GRANT_COLUMNS) {
            assertEquals(change + ": " + column + " after", after.get(column), entry.get("after_" + column));
        }
    }

    protected static String key(long accountId, ResourceType type, String tag) {
        return accountId + ":" + type + (tag == null ? "" : "/" + tag);
    }

    protected static ResourceType typeOf(int ordinal) {
        return Arrays.stream(ResourceType.values()).filter(t -> t.getOrdinal() == ordinal).findFirst().orElseThrow();
    }

    protected void gpuOffering(long id, String type, int vcpus, int memoryMib) {
        ServiceOfferingVO offering = mock(ServiceOfferingVO.class);
        when(offering.getId()).thenReturn(id);
        when(offering.getHostTag()).thenReturn(type);
        when(offering.getCpu()).thenReturn(vcpus);
        when(offering.getRamSize()).thenReturn(memoryMib);
        when(offering.getVgpuProfileId()).thenReturn(id + 100);
        when(offering.getGpuCount()).thenReturn(1);
        oneGpuOfferings.add(offering);
    }

    protected AccountVO account(long id, String name, Account.Type type, String email) {
        return account(id, name, type, email, DOMAIN);
    }

    protected AccountVO account(long id, String name, Account.Type type, String email, long domainId) {
        AccountVO account = mock(AccountVO.class);
        when(account.getId()).thenReturn(id);
        when(account.getUuid()).thenReturn(name + "-uuid");
        when(account.getAccountName()).thenReturn(name);
        when(account.getType()).thenReturn(type);
        when(account.getDomainId()).thenReturn(domainId);
        when(account.getState()).thenReturn(Account.State.ENABLED);
        accounts.put(id, account);
        UserVO user = mock(UserVO.class);
        when(user.getId()).thenReturn(id * 10);
        when(user.getAccountId()).thenReturn(id);
        when(user.getUsername()).thenReturn(name);
        when(user.getEmail()).thenReturn(email);
        when(user.getState()).thenReturn(Account.State.ENABLED);
        when(userDao.listByAccount(id)).thenReturn(Collections.singletonList(user));
        when(userDao.findByIdIncludingRemoved(id * 10)).thenReturn(user);
        return account;
    }

    protected void as(long accountId) {
        CallContext.unregisterAll();
        CallContext.register(new UserVO(accountId * 10), accounts.get(accountId));
    }

    /** Starts the service with an executor of its own, so that no sweep runs in the test. */
    protected void started() {
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        ReflectionTestUtils.setField(service, "sweepExecutor", executor);
        doReturn(mock(ConfigKeyScheduledExecutionWrapper.class)).when(service).sweepRunner(executor);
        service.start();
    }

    protected Date at(String instant) {
        return Date.from(Instant.parse(instant));
    }

    protected CreateResourceLimitRequestCmd ask(Long cpu, Long memory, Long storage, Map<String, Long> gpus, String expiry) {
        CreateResourceLimitRequestCmd cmd = mock(CreateResourceLimitRequestCmd.class);
        when(cmd.getCpu()).thenReturn(cpu);
        when(cmd.getMemory()).thenReturn(memory);
        when(cmd.getStorage()).thenReturn(storage);
        when(cmd.getGpu()).thenReturn(gpus);
        when(cmd.getExpiry()).thenReturn(expiry);
        when(cmd.getReason()).thenReturn("thesis experiments");
        return cmd;
    }

    protected ApproveResourceLimitRequestCmd approval(long id) {
        ApproveResourceLimitRequestCmd cmd = mock(ApproveResourceLimitRequestCmd.class);
        when(cmd.getId()).thenReturn(id);
        // a mocked getter of a number or a map answers 0 or an empty map; an approval without adjustments answers null
        when(cmd.getCpu()).thenReturn(null);
        when(cmd.getMemory()).thenReturn(null);
        when(cmd.getStorage()).thenReturn(null);
        when(cmd.getGpu()).thenReturn(null);
        return cmd;
    }

    protected CreateResourceLimitRequestChangeCmd askChange(long requestId, Long cpu, Long memory, Long storage, Map<String, Long> gpus, String expiry) {
        CreateResourceLimitRequestChangeCmd cmd = mock(CreateResourceLimitRequestChangeCmd.class);
        when(cmd.getId()).thenReturn(requestId);
        when(cmd.getCpu()).thenReturn(cpu);
        when(cmd.getMemory()).thenReturn(memory);
        when(cmd.getStorage()).thenReturn(storage);
        when(cmd.getGpu()).thenReturn(gpus);
        when(cmd.getExpiry()).thenReturn(expiry);
        when(cmd.getReason()).thenReturn("a larger model");
        when(cmd.getRevision()).thenReturn(null);
        return cmd;
    }

    protected ApproveResourceLimitRequestChangeCmd changeApproval(long id, Long revision) {
        ApproveResourceLimitRequestChangeCmd cmd = mock(ApproveResourceLimitRequestChangeCmd.class);
        when(cmd.getId()).thenReturn(id);
        when(cmd.getRevision()).thenReturn(revision);
        when(cmd.getCpu()).thenReturn(null);
        when(cmd.getMemory()).thenReturn(null);
        when(cmd.getStorage()).thenReturn(null);
        when(cmd.getGpu()).thenReturn(null);
        return cmd;
    }

    /** A direct change at the revision as it is, with a comment and no values. */
    protected AmendResourceLimitRequestCmd amendment(ResourceLimitRequestVO request) {
        long revision = revision(request);
        AmendResourceLimitRequestCmd cmd = mock(AmendResourceLimitRequestCmd.class);
        when(cmd.getId()).thenReturn(request.getId());
        when(cmd.getRevision()).thenReturn(revision);
        when(cmd.getCpu()).thenReturn(null);
        when(cmd.getMemory()).thenReturn(null);
        when(cmd.getStorage()).thenReturn(null);
        when(cmd.getGpu()).thenReturn(null);
        when(cmd.getComment()).thenReturn("agreed by mail");
        return cmd;
    }

    protected long revision(ResourceLimitRequestVO request) {
        return service.createResponse(request).getRevision();
    }

    protected static Map<String, Long> gpus(Object... typeAndCount) {
        Map<String, Long> counts = new TreeMap<>();
        for (int i = 0; i < typeAndCount.length; i += 2) {
            counts.put((String)typeAndCount[i], ((Number)typeAndCount[i + 1]).longValue());
        }
        return counts;
    }

    /** A grant of the student, approved by the member as asked. */
    protected ResourceLimitRequestVO grant(Long cpu, Long memory, Long storage, Map<String, Long> gpus, String expiry) {
        as(STUDENT);
        ResourceLimitRequestVO request = service.createRequest(ask(cpu, memory, storage, gpus, expiry));
        as(MEMBER);
        service.approveRequest(approval(request.getId()));
        as(STUDENT);
        return request;
    }

    protected long limit(ResourceType type, String tag) {
        Long stored = limits.get(key(STUDENT, type, tag));
        assertNotNull("no " + type + "/" + tag + " limit was written", stored);
        return stored;
    }

    protected ListResourceLimitRequestsCmd listing(boolean listAll, ResourceLimitRequestVO.State state, Long id) {
        ListResourceLimitRequestsCmd cmd = mock(ListResourceLimitRequestsCmd.class);
        when(cmd.getDomainId()).thenReturn(null);
        when(cmd.listAll()).thenReturn(listAll);
        when(cmd.getState()).thenReturn(state);
        when(cmd.getId()).thenReturn(id);
        return cmd;
    }

    protected List<String> listedIds(ListResourceLimitRequestsCmd cmd) {
        ListResponse<ResourceLimitRequestResponse> response = service.listRequests(cmd);
        return response.getResponses().stream().map(ResourceLimitRequestResponse::getId).collect(Collectors.toList());
    }

    protected FakeSmtpServer relay() throws Exception {
        FakeSmtpServer server = new FakeSmtpServer();
        settings.put("resource.request.smtp.host", "127.0.0.1");
        settings.put("resource.request.smtp.port", String.valueOf(server.getPort()));
        settings.put("resource.request.smtp.sender", "cloud@example.org");
        return server;
    }
}
