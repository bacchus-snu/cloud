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

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.inject.Inject;
import javax.naming.ConfigurationException;

import org.apache.cloudstack.api.ApiCommandResourceType;
import org.apache.cloudstack.api.response.ListResponse;
import org.apache.cloudstack.context.CallContext;
import org.apache.cloudstack.framework.config.ConfigKey;
import org.apache.cloudstack.framework.config.ConfigKeyScheduledExecutionWrapper;
import org.apache.cloudstack.framework.config.Configurable;
import org.apache.cloudstack.framework.config.dao.ConfigurationDao;
import org.apache.cloudstack.framework.messagebus.MessageBus;
import org.apache.cloudstack.managed.context.ManagedContextRunnable;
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
import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestChangeDao;
import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestDao;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;
import org.apache.cloudstack.utils.mailing.MailAddress;
import org.apache.cloudstack.utils.mailing.SMTPMailProperties;
import org.apache.cloudstack.utils.mailing.SMTPMailSender;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;

import com.cloud.alert.AlertManager;
import com.cloud.capacity.CapacityManager;
import com.cloud.configuration.Config;
import com.cloud.configuration.Resource;
import com.cloud.configuration.Resource.ResourceOwnerType;
import com.cloud.configuration.Resource.ResourceType;
import com.cloud.configuration.ResourceLimitVO;
import com.cloud.configuration.dao.ResourceLimitDao;
import com.cloud.domain.DomainVO;
import com.cloud.domain.dao.DomainDao;
import com.cloud.event.ActionEventUtils;
import com.cloud.event.EventTypes;
import com.cloud.exception.InvalidParameterValueException;
import com.cloud.exception.PermissionDeniedException;
import com.cloud.offering.ServiceOffering;
import com.cloud.projects.Project.ListProjectResourcesCriteria;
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
import com.cloud.utils.component.ManagerBase;
import com.cloud.utils.concurrency.NamedThreadFactory;
import com.cloud.utils.db.Filter;
import com.cloud.utils.db.GlobalLock;
import com.cloud.utils.db.SearchBuilder;
import com.cloud.utils.db.SearchCriteria;
import com.cloud.utils.db.Transaction;
import com.cloud.utils.db.TransactionCallback;
import com.cloud.utils.exception.CloudRuntimeException;

public class ResourceLimitRequestServiceImpl extends ManagerBase implements ResourceLimitRequestService, Configurable {

    private static final String SWEEP_LOCK = "resource.limit.request.sweep";
    private static final String MAIL_NAMESPACE = "resource.request.smtp";
    private static final String MAIL_NAME = "SNUCSE Cloud";
    private static final String MAIL_LINK = "https://cloud.snucse.org";
    private static final String MAIL_CONTACT = "contact@bacchus.snucse.org";
    private static final String OVER_QUOTA = "남은 쿼터를 넘는 인스턴스는 정지된 뒤 다시 시작할 수 없습니다.";
    private static final String OVER_QUOTA_ENGLISH = "Instances over the remaining quota cannot start again once they stop.";
    private static final String OVER_PRESENT_QUOTA = "지금 쿼터를 넘는 인스턴스는 정지된 뒤 다시 시작할 수 없습니다.";
    private static final String OVER_PRESENT_QUOTA_ENGLISH = "Instances above the present quota cannot start again once they stop.";
    private static final String MAIL_TIMEOUT_MILLIS = "30000";
    private static final long DAY_MILLIS = TimeUnit.DAYS.toMillis(1);
    private static final long FIRST_SWEEP_DELAY_SECONDS = 60;
    static final String REPORTED_UNSIZED_GPU_TYPES = "resource.request.unsized.gpu.types.reported";
    private static final long MAX_REQUESTED = Integer.MAX_VALUE;
    private static final DateTimeFormatter MAIL_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss zzz");

    @Inject
    ResourceLimitRequestDao requestDao;
    @Inject
    ResourceLimitRequestChangeDao changeDao;
    @Inject
    AccountManager accountManager;
    @Inject
    AccountDao accountDao;
    @Inject
    DomainDao domainDao;
    @Inject
    UserDao userDao;
    @Inject
    ResourceLimitService resourceLimitService;
    @Inject
    ResourceLimitDao resourceLimitDao;
    @Inject
    ServiceOfferingDao serviceOfferingDao;
    @Inject
    ConfigurationDao configurationDao;
    @Inject
    MessageBus messageBus;
    @Inject
    AlertManager alertManager;

    private SearchBuilder<ServiceOfferingVO> unitOfferingSearch;
    private SearchBuilder<ServiceOfferingVO> offeringWithoutGpuSearch;
    private SearchBuilder<ServiceOfferingVO> gpuOfferingSearch;
    private ScheduledExecutorService sweepExecutor;
    private ExecutorService mailExecutor;

    /** The size of one GPU of a type: the vCPUs and memory its one-GPU offering gives with it. */
    static final class GpuUnit {
        final long vcpus;
        final long memoryMib;

        GpuUnit(long vcpus, long memoryMib) {
            this.vcpus = vcpus;
            this.memoryMib = memoryMib;
        }
    }

    /** The values of one category each, as the larger of the defaults and every active grant; -1 is unlimited. */
    static final class Quota {
        long cpu;
        long memoryMib;
        long storageGib;
        final Map<String, Long> gpus = new TreeMap<>();

        /** Raises each item to the value where that is larger; a GPU type that the quota does not have counts nothing. */
        void raiseTo(Values values) {
            cpu = larger(cpu, values.cpu);
            memoryMib = larger(memoryMib, values.memoryMib);
            storageGib = larger(storageGib, values.storageGib);
            gpus.replaceAll((type, count) -> larger(count, values.gpus.getOrDefault(type, 0L)));
        }
    }

    /** The account defaults, read when a recompute runs. */
    static final class Defaults {
        long cpu;
        long memoryMib;
        long storageGib;
        long gpusPerType;
        long snapshots;
        long secondaryStorageGib;
    }

    /** One limit to write; the value is in the unit {@link ResourceLimitService#updateResourceLimit} takes. */
    static final class LimitRow {
        final ResourceType type;
        final String tag;
        final long value;

        LimitRow(ResourceType type, String tag, long value) {
            this.type = type;
            this.tag = tag;
            this.value = value;
        }

        long storedValue() {
            return ResourceType.isStorageType(type) && value >= 0 ? value * ResourceType.bytesToGiB : value;
        }

        @Override
        public String toString() {
            return String.format("%s%s=%d", type, tag == null ? "" : "/" + tag, value);
        }
    }

    /** What is asked for or granted: the values of a request and the end of the grant, null for none. */
    static final class Values {
        final long cpu;
        final long memoryMib;
        final long storageGib;
        final Map<String, Long> gpus;
        final Date expiry;

        Values(long cpu, long memoryMib, long storageGib, Map<String, Long> gpus, Date expiry) {
            this.cpu = cpu;
            this.memoryMib = memoryMib;
            this.storageGib = storageGib;
            this.gpus = gpus;
            this.expiry = expiry;
        }

        boolean allZero() {
            return cpu == 0 && memoryMib == 0 && storageGib == 0 && gpus.values().stream().allMatch(count -> count == 0);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Values)) {
                return false;
            }
            Values that = (Values)other;
            return cpu == that.cpu && memoryMib == that.memoryMib && storageGib == that.storageGib && gpus.equals(that.gpus)
                    && Objects.equals(expiry, that.expiry);
        }

        @Override
        public int hashCode() {
            return Objects.hash(cpu, memoryMib, storageGib, gpus, expiry);
        }
    }

    /** What an account is told of by mail after a decision. */
    enum Notice {
        APPROVED, REJECTED, REVOKED, CHANGE_APPROVED, CHANGE_REJECTED, AMENDED
    }

    /** The text of a notice around the quota and the comment. */
    static final class NoticeText {
        final String subject;
        final String opening;
        final String next;
        final String english;

        NoticeText(String subject, String opening, String next, String english) {
            this.subject = subject;
            this.opening = opening;
            this.next = next;
            this.english = english;
        }
    }

    /** What a transition needs of the request before it is looked at. */
    private static final class Needs {
        static final Needs NOTHING = new Needs(false, false, null);

        final boolean followsGrants;
        final boolean revision;
        final Long seen;

        /**
         * @param followsGrants whether the transition grants something, which needs an account whose limits follow its grants
         * @param revision whether the revision that was shown must be given; one that is given must hold in any case
         */
        Needs(boolean followsGrants, boolean revision, Long seen) {
            this.followsGrants = followsGrants;
            this.revision = revision;
            this.seen = seen;
        }
    }

    /** What a transition did: what it returns, and the event it is recorded as. */
    private static final class Outcome<T> {
        final T result;
        final String event;
        final String description;

        Outcome(T result, String event, String description) {
            this.result = result;
            this.event = event;
            this.description = description;
        }
    }

    @Override
    public boolean configure(String name, Map<String, Object> params) throws ConfigurationException {
        unitOfferingSearch = serviceOfferingDao.createSearchBuilder();
        unitOfferingSearch.and("vgpuProfileId", unitOfferingSearch.entity().getVgpuProfileId(), SearchCriteria.Op.NNULL);
        unitOfferingSearch.and("gpuCount", unitOfferingSearch.entity().getGpuCount(), SearchCriteria.Op.EQ);
        unitOfferingSearch.and("state", unitOfferingSearch.entity().getState(), SearchCriteria.Op.EQ);
        unitOfferingSearch.and("systemUse", unitOfferingSearch.entity().isSystemUse(), SearchCriteria.Op.EQ);
        unitOfferingSearch.done();
        offeringWithoutGpuSearch = serviceOfferingDao.createSearchBuilder();
        offeringWithoutGpuSearch.and("vgpuProfileId", offeringWithoutGpuSearch.entity().getVgpuProfileId(), SearchCriteria.Op.NULL);
        offeringWithoutGpuSearch.and("state", offeringWithoutGpuSearch.entity().getState(), SearchCriteria.Op.EQ);
        offeringWithoutGpuSearch.and("systemUse", offeringWithoutGpuSearch.entity().isSystemUse(), SearchCriteria.Op.EQ);
        offeringWithoutGpuSearch.done();
        gpuOfferingSearch = serviceOfferingDao.createSearchBuilder();
        gpuOfferingSearch.and("vgpuProfileId", gpuOfferingSearch.entity().getVgpuProfileId(), SearchCriteria.Op.NNULL);
        gpuOfferingSearch.and("state", gpuOfferingSearch.entity().getState(), SearchCriteria.Op.EQ);
        gpuOfferingSearch.and("systemUse", gpuOfferingSearch.entity().isSystemUse(), SearchCriteria.Op.EQ);
        gpuOfferingSearch.done();
        sweepExecutor = Executors.newScheduledThreadPool(1, new NamedThreadFactory("ResourceLimitRequestSweep"));
        mailExecutor = Executors.newSingleThreadExecutor(new NamedThreadFactory("ResourceLimitRequestMail"));
        return true;
    }

    @Override
    public boolean start() {
        messageBus.subscribe(AccountManager.MESSAGE_ADD_ACCOUNT_EVENT, (sender, subject, args) -> onAccountsAdded(args));
        messageBus.subscribe(AccountManager.MESSAGE_REMOVE_ACCOUNT_EVENT, (sender, subject, args) -> onAccountRemoved(args));
        sweepRunner(sweepExecutor).start();
        if (ExpiryCheckInterval.value() > 0) {
            sweepExecutor.schedule(new SweepTask(), FIRST_SWEEP_DELAY_SECONDS, TimeUnit.SECONDS);
        }
        return true;
    }

    @Override
    public boolean stop() {
        if (sweepExecutor != null) {
            sweepExecutor.shutdown();
        }
        if (mailExecutor != null) {
            mailExecutor.shutdown();
        }
        return true;
    }

    @Override
    public List<Class<?>> getCommands() {
        List<Class<?>> commands = new ArrayList<>();
        commands.add(CreateResourceLimitRequestCmd.class);
        commands.add(ListResourceLimitRequestsCmd.class);
        commands.add(CancelResourceLimitRequestCmd.class);
        commands.add(ApproveResourceLimitRequestCmd.class);
        commands.add(RejectResourceLimitRequestCmd.class);
        commands.add(RevokeResourceLimitRequestCmd.class);
        commands.add(CreateResourceLimitRequestChangeCmd.class);
        commands.add(CancelResourceLimitRequestChangeCmd.class);
        commands.add(ApproveResourceLimitRequestChangeCmd.class);
        commands.add(RejectResourceLimitRequestChangeCmd.class);
        commands.add(AmendResourceLimitRequestCmd.class);
        commands.add(ListResourceLimitRequestChangesCmd.class);
        return commands;
    }

    @Override
    public String getConfigComponentName() {
        return ResourceLimitRequestServiceImpl.class.getSimpleName();
    }

    @Override
    public String[] getAccessControlConfigKeyNames() {
        return new String[] {SmtpHost.key(), SmtpPort.key(), SmtpUseAuth.key(), SmtpUseStartTLS.key(), SmtpEnabledSecurityProtocols.key(), SmtpUsername.key(),
                SmtpPassword.key()};
    }

    @Override
    public ConfigKey<?>[] getConfigKeys() {
        return new ConfigKey<?>[] {ExpiryRequired, ExpiryDefaultDays, ExpiryMaxDays, ExpiryTimezone, ExpiryWarningDays, ExpiryCheckInterval, SmtpHost, SmtpPort,
                SmtpUseAuth, SmtpUsername, SmtpPassword, SmtpUseStartTLS, SmtpEnabledSecurityProtocols, SmtpSender};
    }

    @Override
    public ResourceLimitRequestVO createRequest(CreateResourceLimitRequestCmd cmd) {
        CallContext context = CallContext.current();
        Account owner = accountManager.finalizeOwner(context.getCallingAccount(), cmd.getAccountName(), cmd.getDomainId(), null);
        if (!followsGrants(owner)) {
            throw new InvalidParameterValueException(String.format("The limits of Account %s are not set by grants; it cannot request them", owner.getAccountName()));
        }
        long cpu = requested(CPU, cmd.getCpu());
        long memory = requested(MEMORY, cmd.getMemory());
        long storage = requested(STORAGE, cmd.getStorage());
        Map<String, Long> gpus = requestedGpus(cmd.getGpu());
        if (cpu + memory + storage + gpus.values().stream().mapToLong(Long::longValue).sum() == 0) {
            throw new InvalidParameterValueException("A resource limit request asks for at least one of cpu, memory, storage and gpu");
        }
        String reason = StringUtils.trimToNull(cmd.getReason());
        return inTransaction(status -> {
            lockAccount(owner.getId());
            Date expiry = expiryOf(cmd.getExpiry(), now());
            List<ResourceLimitRequestVO> pending = requestDao.listByAccountAndStates(owner.getId(), ResourceLimitRequestVO.State.Pending);
            if (!pending.isEmpty()) {
                throw new InvalidParameterValueException(String.format("Account %s already has the pending resource limit request %s; cancel it or wait "
                        + "for its decision", owner.getAccountName(), pending.get(0).getUuid()));
            }
            ResourceLimitRequestVO created = requestDao.persist(new ResourceLimitRequestVO(owner.getId(), owner.getDomainId(), cpu, memory, storage, gpus,
                    reason, expiry));
            recordEvent(context.getCallingUserId(), owner, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CREATE, String.format("Resource limit request %s: %s",
                    created.getUuid(), describe(cpu, memory, storage, gpus, expiry)));
            return created;
        });
    }

    @Override
    public ListResponse<ResourceLimitRequestResponse> listRequests(ListResourceLimitRequestsCmd cmd) {
        List<Long> permittedAccounts = new ArrayList<>();
        Ternary<Long, Boolean, ListProjectResourcesCriteria> scope = listScope(cmd.getId(), cmd.getAccountName(), cmd.getDomainId(), cmd.isRecursive(),
                cmd.listAll(), permittedAccounts);
        boolean byId = cmd.getId() != null;
        if (cmd.isWaiting()) {
            Map<Long, ResourceLimitRequestChangeVO> asks = changeDao.listPendingAsks().stream()
                    .collect(Collectors.toMap(ResourceLimitRequestChangeVO::getRequestId, ask -> ask, (first, second) -> first));
            List<ResourceLimitRequestVO> waiting = requestDao.searchWaiting(cmd.getId(), cmd.getState(), permittedAccounts, scope.first(),
                    Boolean.TRUE.equals(scope.second()), asks.keySet()).stream()
                    .filter(request -> request.getState() == ResourceLimitRequestVO.State.Pending || isDecidable(asks.get(request.getId()), request))
                    .sorted(Comparator.comparing((ResourceLimitRequestVO request) -> request.getState() == ResourceLimitRequestVO.State.Pending
                            ? request.getCreated() : asks.get(request.getId()).getCreated()).thenComparing(ResourceLimitRequestVO::getId))
                    .collect(Collectors.toList());
            return entries(page(waiting, cmd.getStartIndex(), cmd.getPageSizeVal()), waiting.size(), byId, cmd.isQuotaViews());
        }
        Filter filter = new Filter(ResourceLimitRequestVO.class, "created", false, cmd.getStartIndex(), cmd.getPageSizeVal());
        filter.addOrderBy(ResourceLimitRequestVO.class, "id", false);
        Pair<List<ResourceLimitRequestVO>, Integer> found = requestDao.search(cmd.getId(), cmd.getState(), permittedAccounts, scope.first(),
                Boolean.TRUE.equals(scope.second()), filter);
        return entries(found.first(), found.second(), byId, cmd.isQuotaViews());
    }

    /** Which requests the caller may see: fills the permitted accounts, and returns the domain and whether its subdomains count. */
    private Ternary<Long, Boolean, ListProjectResourcesCriteria> listScope(Long id, String accountName, Long domainId, boolean recursive, boolean listAll,
            List<Long> permittedAccounts) {
        Account caller = CallContext.current().getCallingAccount();
        Ternary<Long, Boolean, ListProjectResourcesCriteria> scope = new Ternary<>(domainId, recursive, null);
        accountManager.buildACLSearchParameters(caller, id, accountName, null, permittedAccounts, scope, listAll, false);
        if (permittedAccounts.isEmpty() && scope.first() == null && caller.getType() != Account.Type.ADMIN) {
            scope.first(caller.getDomainId());
            scope.second(true);
        }
        return scope;
    }

    private static <T> List<T> page(List<T> all, Long start, Long size) {
        if (start == null || size == null) {
            return all;
        }
        int from = (int)Math.min(start, all.size());
        return all.subList(from, (int)Math.min(from + size, all.size()));
    }

    private ListResponse<ResourceLimitRequestResponse> entries(List<ResourceLimitRequestVO> requests, int count, boolean byId, boolean quotaViews) {
        Answer answer = new Answer(requests);
        List<ResourceLimitRequestResponse> entries = new ArrayList<>();
        for (ResourceLimitRequestVO request : requests) {
            ResourceLimitRequestResponse entry = createResponse(request, answer);
            boolean waits = request.getState() == ResourceLimitRequestVO.State.Pending || entry.getPendingChange() != null;
            if (byId || quotaViews && waits) {
                AccountQuota quota = answer.quotaOf(request.getAccountId());
                if (quota != null) {
                    entry.setEffective(quota.effective);
                    entry.setBaseline(quota.baselineOf(request));
                }
            }
            entries.add(entry);
        }
        ListResponse<ResourceLimitRequestResponse> response = new ListResponse<>();
        response.setResponses(entries, count);
        return response;
    }

    @Override
    public ListResponse<ResourceLimitRequestChangeResponse> listChanges(ListResourceLimitRequestChangesCmd cmd) {
        List<Long> permittedAccounts = new ArrayList<>();
        Ternary<Long, Boolean, ListProjectResourcesCriteria> scope = listScope(cmd.getId(), null, null, false, false, permittedAccounts);
        List<ResourceLimitRequestVO> found = requestDao.search(cmd.getId(), null, permittedAccounts, scope.first(), Boolean.TRUE.equals(scope.second()),
                new Filter(ResourceLimitRequestVO.class, "id", true)).first();
        if (found.isEmpty()) {
            throw new InvalidParameterValueException("No such resource limit request");
        }
        Answer answer = new Answer(found);
        ListResponse<ResourceLimitRequestChangeResponse> response = new ListResponse<>();
        response.setResponses(changeDao.listJournal(found.get(0).getId(), cmd.getStartIndex(), cmd.getPageSizeVal()).stream()
                .map(change -> createChangeResponse(change, found.get(0), answer)).collect(Collectors.toList()), changeDao.countJournal(found.get(0).getId()));
        return response;
    }

    /** What the entries of one answer have in common, each read once however many entries there are. */
    private final class Answer {
        private final Date now = now();
        private final Map<Long, Long> revisions;
        private final Map<Long, ResourceLimitRequestChangeVO> waitingAsks = new HashMap<>();
        private final Map<Long, ResourceLimitRequestChangeVO> lastChanges = new HashMap<>();
        private final Map<Long, String> usernames = new HashMap<>();
        private final Map<Long, AccountQuota> quotas = new HashMap<>();
        private Defaults defaults;
        private Set<String> gpuTypes;

        Answer(List<ResourceLimitRequestVO> requests) {
            Map<Long, ResourceLimitRequestVO> byId = new HashMap<>();
            requests.forEach(request -> byId.put(request.getId(), request));
            revisions = changeDao.revisionsOf(byId.keySet());
            changeDao.listPendingAsks(byId.keySet()).stream().filter(ask -> isDecidable(ask, byId.get(ask.getRequestId())))
                    .forEach(ask -> waitingAsks.put(ask.getRequestId(), ask));
            changeDao.listLastFinished(byId.keySet()).forEach(change -> lastChanges.put(change.getRequestId(), change));
        }

        String usernameOf(Long userId) {
            if (userId != null && !usernames.containsKey(userId)) {
                UserVO user = userDao.findByIdIncludingRemoved(userId);
                usernames.put(userId, user == null ? null : user.getUsername());
            }
            return usernames.get(userId);
        }

        /** @return the quota of the account, or null for an account whose limits do not follow its grants */
        AccountQuota quotaOf(long accountId) {
            if (!quotas.containsKey(accountId)) {
                Account account = accountDao.findById(accountId);
                quotas.put(accountId, followsGrants(account) ? read(account) : null);
            }
            return quotas.get(accountId);
        }

        private AccountQuota read(Account account) {
            if (defaults == null) {
                defaults = defaults();
                gpuTypes = gpuUnits().keySet();
            }
            return new AccountQuota(enforcedQuota(account, gpuTypes), defaults, gpuTypes,
                    requestDao.listByAccountAndStates(account.getId(), ResourceLimitRequestVO.State.Approved), now);
        }
    }

    private static final class AccountQuota {
        final ResourceLimitQuotaResponse effective;
        private final Defaults defaults;
        private final Set<String> gpuTypes;
        private final List<ResourceLimitRequestVO> grants;
        private final Date now;

        AccountQuota(ResourceLimitQuotaResponse effective, Defaults defaults, Set<String> gpuTypes, List<ResourceLimitRequestVO> grants, Date now) {
            this.effective = effective;
            this.defaults = defaults;
            this.gpuTypes = gpuTypes;
            this.grants = grants;
            this.now = now;
        }

        /** @return the quota as a recompute would write it if the request granted nothing */
        ResourceLimitQuotaResponse baselineOf(ResourceLimitRequestVO request) {
            Quota quota = quotaOf(defaults, gpuTypes, grants.stream().filter(grant -> grant.getId() != request.getId()).collect(Collectors.toList()), now);
            return new ResourceLimitQuotaResponse(quota.cpu, quota.memoryMib, quota.storageGib, quota.gpus);
        }
    }

    /**
     * The quota as the account's limits enforce it, read from the limits that {@link #limitRows} writes. The vCPUs and
     * memory of Instances without a GPU are the limits of the host tags that are no GPU type; where those differ, and for a
     * GPU type that is no limit tag, there is no one value.
     */
    private ResourceLimitQuotaResponse enforcedQuota(Account account, Set<String> gpuTypes) {
        List<String> tags = resourceLimitService.getResourceLimitHostTags();
        List<String> tagsWithoutGpu = tags.stream().filter(tag -> !gpuTypes.contains(tag)).collect(Collectors.toList());
        if (tags.isEmpty()) {
            tagsWithoutGpu.add(null);
        }
        long storage = resourceLimitService.findCorrectResourceLimitForAccount(account, ResourceType.primary_storage, null);
        Map<String, Long> gpus = new TreeMap<>();
        tags.stream().filter(gpuTypes::contains)
                .forEach(type -> gpus.put(type, resourceLimitService.findCorrectResourceLimitForAccount(account, ResourceType.gpu, type)));
        return new ResourceLimitQuotaResponse(commonLimit(account, ResourceType.cpu, tagsWithoutGpu), commonLimit(account, ResourceType.memory, tagsWithoutGpu),
                storage < 0 ? storage : storage / ResourceType.bytesToGiB, gpus);
    }

    private Long commonLimit(Account account, ResourceType type, List<String> tags) {
        List<Long> limits = tags.stream().map(tag -> resourceLimitService.findCorrectResourceLimitForAccount(account, type, tag)).distinct()
                .collect(Collectors.toList());
        return limits.size() == 1 ? limits.get(0) : null;
    }

    @Override
    public ResourceLimitRequestVO cancelRequest(long id) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(id);
        accountManager.checkAccess(context.getCallingAccount(), null, true, request);
        Account owner = accountDao.findByIdIncludingRemoved(request.getAccountId());
        long userId = context.getCallingUserId();
        return transition(owner.getId(), id, Needs.NOTHING, (current, now) -> {
            if (current.getState() != ResourceLimitRequestVO.State.Pending && current.getState() != ResourceLimitRequestVO.State.Approved) {
                throw new InvalidParameterValueException(String.format("Resource limit request %s is %s; only a pending request or a grant can be cancelled",
                        current.getUuid(), current.getState()));
            }
            boolean grant = current.getState() == ResourceLimitRequestVO.State.Approved;
            if (grant && context.getCallingAccount().getId() != current.getAccountId()) {
                throw new PermissionDeniedException(String.format("Grant %s is given up only by its own Account; another account ends it with "
                        + "revokeResourceLimitRequest", current.getUuid()));
            }
            return () -> {
                cancelWaitingAsk(current, userId, now);
                journal(current, grant ? ResourceLimitRequestChangeVO.Kind.GiveBack : ResourceLimitRequestChangeVO.Kind.Cancel, userId, now, null,
                        changed -> changed.setState(ResourceLimitRequestVO.State.Cancelled));
                return new Outcome<>(current, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CANCEL, String.format("Resource limit request %s cancelled",
                        current.getUuid()));
            };
        });
    }

    @Override
    public ResourceLimitRequestVO approveRequest(ApproveResourceLimitRequestCmd cmd) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(cmd.getId());
        Account owner = decidableOwner(context.getCallingAccount(), request);
        requireFollowsGrants(owner);
        long userId = context.getCallingUserId();
        String comment = StringUtils.trimToNull(cmd.getComment());
        ResourceLimitRequestVO approved = transition(owner.getId(), cmd.getId(), new Needs(true, false, null), (current, now) -> {
            requirePending(current);
            Values grant = new Values(cmd.getCpu() == null ? current.getCpu() : requested(CPU, cmd.getCpu()),
                    cmd.getMemory() == null ? current.getMemoryMib() : requested(MEMORY, cmd.getMemory()),
                    cmd.getStorage() == null ? current.getStorageGib() : requested(STORAGE, cmd.getStorage()),
                    grantedGpus(cmd.getGpu(), current.getGpus(), null),
                    cmd.getExpiry() == null ? grantExpiryOf(current.getRequestedExpiry(), now) : expiryOf(cmd.getExpiry(), now));
            return () -> {
                journal(current, ResourceLimitRequestChangeVO.Kind.Approve, userId, now, comment, granted(grant, userId, now, comment));
                return new Outcome<>(current, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_APPROVE, String.format("Resource limit request %s approved: %s",
                        current.getUuid(), describe(grant)));
            };
        });
        notifyAfterCommit("Mailing the decision of " + approved, () -> mailDecision(Notice.APPROVED, approved, owner));
        return approved;
    }

    @Override
    public ResourceLimitRequestVO rejectRequest(long id, String reason) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(id);
        Account owner = decidableOwner(context.getCallingAccount(), request);
        long userId = context.getCallingUserId();
        String comment = StringUtils.trimToNull(reason);
        ResourceLimitRequestVO rejected = transition(owner.getId(), id, Needs.NOTHING, (current, now) -> {
            requirePending(current);
            return () -> {
                journal(current, ResourceLimitRequestChangeVO.Kind.Reject, userId, now, comment, changed -> {
                    changed.setState(ResourceLimitRequestVO.State.Rejected);
                    changed.decide(userId, now, comment);
                });
                return new Outcome<>(current, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_REJECT, String.format("Resource limit request %s rejected",
                        current.getUuid()));
            };
        });
        notifyAfterCommit("Mailing the decision of " + rejected, () -> mailDecision(Notice.REJECTED, rejected, owner));
        return rejected;
    }

    @Override
    public ResourceLimitRequestVO revokeRequest(long id, Long revision, String reason) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(id);
        Account owner = decidableOwner(context.getCallingAccount(), request);
        long userId = context.getCallingUserId();
        String comment = StringUtils.trimToNull(reason);
        AtomicBoolean askCancelled = new AtomicBoolean();
        ResourceLimitRequestVO revoked = transition(owner.getId(), id, new Needs(false, false, revision), (current, now) -> {
            if (current.getState() != ResourceLimitRequestVO.State.Approved) {
                throw new InvalidParameterValueException(String.format("Resource limit request %s is %s; only a grant can be revoked", current.getUuid(),
                        current.getState()));
            }
            return () -> {
                askCancelled.set(cancelWaitingAsk(current, userId, now));
                journal(current, ResourceLimitRequestChangeVO.Kind.Revoke, userId, now, comment, changed -> {
                    changed.setState(ResourceLimitRequestVO.State.Revoked);
                    changed.decide(userId, now, comment);
                });
                return new Outcome<>(current, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_REVOKE, String.format("Resource limit grant %s revoked",
                        current.getUuid()));
            };
        });
        notifyAfterCommit("Mailing the decision of " + revoked, () -> mailRevoked(revoked, owner, askCancelled.get()));
        return revoked;
    }

    @Override
    public ResourceLimitRequestResponse createResponse(ResourceLimitRequestVO request) {
        return createResponse(request, new Answer(Collections.singletonList(request)));
    }

    private ResourceLimitRequestResponse createResponse(ResourceLimitRequestVO request, Answer answer) {
        ResourceLimitRequestResponse response = new ResourceLimitRequestResponse();
        response.setId(request.getUuid());
        AccountVO account = accountDao.findByIdIncludingRemoved(request.getAccountId());
        if (account != null) {
            response.setAccountName(account.getAccountName());
            response.setAccountId(account.getUuid());
        }
        DomainVO domain = domainDao.findByIdIncludingRemoved(request.getDomainId());
        if (domain != null) {
            response.setDomainName(domain.getName());
            response.setDomainId(domain.getUuid());
        }
        response.setCpu(request.getCpu());
        response.setMemory(request.getMemoryMib());
        response.setStorage(request.getStorageGib());
        response.setGpu(request.getGpus());
        response.setReason(request.getReason());
        response.setExpiry(request.getRequestedExpiry());
        response.setState(request.getState().toString());
        if (request.getApprovedCpu() != null) {
            response.setApprovedCpu(request.getApprovedCpu());
            response.setApprovedMemory(request.getApprovedMemoryMib());
            response.setApprovedStorage(request.getApprovedStorageGib());
            response.setApprovedGpu(request.getApprovedGpus());
            response.setApprovedExpiry(request.getApprovedExpiry());
        }
        response.setApprover(answer.usernameOf(request.getApproverId()));
        response.setDecided(request.getDecidedAt());
        response.setComment(request.getComment());
        response.setExpiryWarningDays(request.getExpiryWarningDays());
        response.setCreated(request.getCreated());
        response.setRevision(answer.revisions.getOrDefault(request.getId(), 0L));
        ResourceLimitRequestChangeVO ask = answer.waitingAsks.get(request.getId());
        if (ask != null) {
            response.setPendingChange(createChangeResponse(ask, request, answer));
        }
        ResourceLimitRequestChangeVO last = answer.lastChanges.get(request.getId());
        if (last != null) {
            response.setLastChange(whatHappened(last, request, answer));
        }
        return response;
    }

    @Override
    public ResourceLimitRequestChangeVO createChange(CreateResourceLimitRequestChangeCmd cmd) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(cmd.getId());
        Account owner = context.getCallingAccount();
        requireOwn(owner, request);
        if (!followsGrants(owner)) {
            throw new InvalidParameterValueException(String.format("The limits of Account %s are not set by grants; it cannot request them", owner.getAccountName()));
        }
        String reason = StringUtils.trimToNull(cmd.getReason());
        long userId = context.getCallingUserId();
        return transition(owner.getId(), cmd.getId(), new Needs(false, false, cmd.getRevision()), (current, now) -> {
            if (!isDecided(current)) {
                throw new InvalidParameterValueException(String.format("Resource limit request %s is %s; a change is asked for of an approved, rejected, "
                        + "expired or revoked request", current.getUuid(), current.getState()));
            }
            Values inForce = inForce(current);
            Values asked = new Values(requested(CPU, cmd.getCpu()), requested(MEMORY, cmd.getMemory()), requested(STORAGE, cmd.getStorage()),
                    requestedGpus(cmd.getGpu(), inForce), expiryOf(cmd.getExpiry(), now));
            if (asked.allZero()) {
                throw new InvalidParameterValueException("A change of a resource limit request asks for at least one of cpu, memory, storage and gpu");
            }
            if (asked.equals(inForce)) {
                throw new InvalidParameterValueException(String.format("What is asked for is what is in force by resource limit request %s", current.getUuid()));
            }
            return () -> {
                cancelWaitingAsk(current, userId, now);
                ResourceLimitRequestChangeVO ask = changeDao.persist(ResourceLimitRequestChangeVO.ask(current, nextEvent(current), userId, now, asked.cpu,
                        asked.memoryMib, asked.storageGib, asked.gpus, asked.expiry, reason));
                return new Outcome<>(ask, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_CREATE, String.format("Change %s of resource limit request %s: %s",
                        ask.getUuid(), current.getUuid(), describe(asked)));
            };
        });
    }

    @Override
    public ResourceLimitRequestChangeVO cancelChange(long id) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(askOf(id).getRequestId());
        Account owner = context.getCallingAccount();
        requireOwn(owner, request);
        long userId = context.getCallingUserId();
        return transition(owner.getId(), request.getId(), Needs.NOTHING, (current, now) -> {
            ResourceLimitRequestChangeVO ask = waitingAsk(id);
            return () -> {
                endAsk(ask, current, ResourceLimitRequestChangeVO.State.Cancelled, userId, now, null, null);
                return new Outcome<>(ask, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_CANCEL, String.format("Change %s of resource limit request %s cancelled",
                        ask.getUuid(), current.getUuid()));
            };
        });
    }

    @Override
    public ResourceLimitRequestChangeVO approveChange(ApproveResourceLimitRequestChangeCmd cmd) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(askOf(cmd.getId()).getRequestId());
        Account owner = decidableOwner(context.getCallingAccount(), request);
        requireFollowsGrants(owner);
        long userId = context.getCallingUserId();
        String comment = StringUtils.trimToNull(cmd.getComment());
        ResourceLimitRequestChangeVO approved = transition(owner.getId(), request.getId(), new Needs(true, true, cmd.getRevision()), (current, now) -> {
            ResourceLimitRequestChangeVO ask = waitingAsk(cmd.getId());
            Values grant = new Values(cmd.getCpu() == null ? ask.getAskedCpu() : requested(CPU, cmd.getCpu()),
                    cmd.getMemory() == null ? ask.getAskedMemoryMib() : requested(MEMORY, cmd.getMemory()),
                    cmd.getStorage() == null ? ask.getAskedStorageGib() : requested(STORAGE, cmd.getStorage()),
                    grantedGpus(cmd.getGpu(), ask.getAskedGpus(), inForce(current)),
                    cmd.getExpiry() == null ? grantExpiryOf(ask.getAskedExpiry(), now) : expiryOf(cmd.getExpiry(), now));
            requireSomething(grant);
            if (grant.equals(inForce(current))) {
                throw new InvalidParameterValueException(String.format("This is what is in force by resource limit request %s: nothing would change; reject the "
                        + "change that was asked for instead", current.getUuid()));
            }
            return () -> {
                endAsk(ask, current, ResourceLimitRequestChangeVO.State.Approved, userId, now, comment, granted(grant, userId, now, comment)
                        .andThen(changed -> changed.ask(ask.getAskedCpu(), ask.getAskedMemoryMib(), ask.getAskedStorageGib(), ask.getAskedGpus(),
                                ask.getReason(), ask.getAskedExpiry())));
                return new Outcome<>(ask, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_APPROVE, String.format(
                        "Change %s of resource limit request %s approved: %s", ask.getUuid(), current.getUuid(), describe(grant)));
            };
        });
        notifyAfterCommit("Mailing the decision of " + approved, () -> mailChangeApproved(approved, owner));
        return approved;
    }

    @Override
    public ResourceLimitRequestChangeVO rejectChange(long id, Long revision, String reason) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(askOf(id).getRequestId());
        Account owner = decidableOwner(context.getCallingAccount(), request);
        long userId = context.getCallingUserId();
        String comment = StringUtils.trimToNull(reason);
        ResourceLimitRequestChangeVO rejected = transition(owner.getId(), request.getId(), new Needs(false, true, revision), (current, now) -> {
            ResourceLimitRequestChangeVO ask = waitingAsk(id);
            return () -> {
                endAsk(ask, current, ResourceLimitRequestChangeVO.State.Rejected, userId, now, comment, null);
                return new Outcome<>(ask, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_REJECT, String.format("Change %s of resource limit request %s rejected",
                        ask.getUuid(), current.getUuid()));
            };
        });
        notifyAfterCommit("Mailing the decision of " + rejected, () -> mailChangeRejected(rejected, owner));
        return rejected;
    }

    @Override
    public ResourceLimitRequestVO amendRequest(AmendResourceLimitRequestCmd cmd) {
        CallContext context = CallContext.current();
        ResourceLimitRequestVO request = requestOf(cmd.getId());
        Account owner = decidableOwner(context.getCallingAccount(), request);
        requireFollowsGrants(owner);
        String comment = StringUtils.trimToNull(cmd.getComment());
        if (comment == null) {
            throw new InvalidParameterValueException("A change of a resource limit request needs a comment that says why");
        }
        long userId = context.getCallingUserId();
        ResourceLimitRequestChangeVO amended = transition(owner.getId(), cmd.getId(), new Needs(true, true, cmd.getRevision()), (current, now) -> {
            if (current.getState() == ResourceLimitRequestVO.State.Pending) {
                throw new InvalidParameterValueException(String.format("Resource limit request %s is %s; approve it with other values, or reject it",
                        current.getUuid(), current.getState()));
            }
            ResourceLimitRequestChangeVO ask = changeDao.findPendingAsk(current.getId());
            if (ask != null) {
                throw new InvalidParameterValueException(String.format("The Account of resource limit request %s has asked for the change %s; approve it, with "
                        + "other values if need be, or reject it first", current.getUuid(), ask.getUuid()));
            }
            Values inForce = inForce(current);
            boolean hadGrant = current.getApprovedCpu() != null;
            Values kept = hadGrant ? lastGranted(current) : new Values(current.getCpu(), current.getMemoryMib(), current.getStorageGib(),
                    current.getGpus(), current.getRequestedExpiry());
            Values grant = new Values(cmd.getCpu() == null ? kept.cpu : requested(CPU, cmd.getCpu()),
                    cmd.getMemory() == null ? kept.memoryMib : requested(MEMORY, cmd.getMemory()),
                    cmd.getStorage() == null ? kept.storageGib : requested(STORAGE, cmd.getStorage()),
                    grantedGpus(cmd.getGpu(), kept.gpus, inForce), hadGrant ? amendedExpiry(cmd.getExpiry(), kept.expiry, now)
                            : cmd.getExpiry() == null ? grantExpiryOf(kept.expiry, now) : expiryOf(cmd.getExpiry(), now));
            requireSomething(grant);
            if (grant.equals(inForce)) {
                throw new InvalidParameterValueException(String.format("The change is what is in force by resource limit request %s", current.getUuid()));
            }
            return () -> {
                ResourceLimitRequestChangeVO change = journal(current, ResourceLimitRequestChangeVO.Kind.Direct, userId, now, comment,
                        granted(grant, userId, now, comment));
                return new Outcome<>(change, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_AMEND, String.format("Resource limit request %s changed: %s",
                        current.getUuid(), describe(grant)));
            };
        });
        notifyAfterCommit("Mailing the change " + amended, () -> mailAmended(amended, owner));
        return requestOf(cmd.getId());
    }

    /** @return the expiry as it is when the given day is its own or none is given, which needs it not to be past; else the end of the given day */
    private Date amendedExpiry(String day, Date kept, Date now) {
        boolean unchanged = day == null || (kept == null ? StringUtils.isBlank(day)
                : day.trim().equals(kept.toInstant().atZone(expiryZone()).toLocalDate().toString()));
        if (!unchanged) {
            return expiryOf(day, now);
        }
        if (past(kept, now)) {
            throw new InvalidParameterValueException(String.format("The expiry %s is past; give another", formatted(kept)));
        }
        return kept;
    }

    @Override
    public ResourceLimitRequestChangeResponse createChangeResponse(ResourceLimitRequestChangeVO change) {
        ResourceLimitRequestVO request = requestOf(change.getRequestId());
        return createChangeResponse(change, request, new Answer(Collections.singletonList(request)));
    }

    /** The entry without the values: what happened, who did it, when and with which comment. */
    private static ResourceLimitRequestChangeResponse whatHappened(ResourceLimitRequestChangeVO change, ResourceLimitRequestVO request, Answer answer) {
        ResourceLimitRequestChangeResponse response = new ResourceLimitRequestChangeResponse();
        response.setId(change.getUuid());
        response.setRequestId(request.getUuid());
        response.setKind(change.getKind().toString());
        response.setState(change.getState().toString());
        response.setActor(answer.usernameOf(change.getActorId()));
        response.setCreated(change.getCreated());
        response.setDecider(answer.usernameOf(change.getDeciderId()));
        response.setDecided(change.getDecidedAt());
        response.setComment(change.getComment());
        return response;
    }

    private static ResourceLimitRequestChangeResponse createChangeResponse(ResourceLimitRequestChangeVO change, ResourceLimitRequestVO request, Answer answer) {
        ResourceLimitRequestChangeResponse response = whatHappened(change, request, answer);
        if (change.getKind() == ResourceLimitRequestChangeVO.Kind.Ask) {
            response.setCpu(change.getAskedCpu());
            response.setMemory(change.getAskedMemoryMib());
            response.setStorage(change.getAskedStorageGib());
            response.setGpu(change.getAskedGpus());
            response.setExpiry(change.getAskedExpiry());
            response.setReason(change.getReason());
        }
        if (change.getBeforeState() != null) {
            response.setBeforeState(change.getBeforeState().toString());
            response.setBeforeCpu(change.getBeforeCpu());
            response.setBeforeMemory(change.getBeforeMemoryMib());
            response.setBeforeStorage(change.getBeforeStorageGib());
            response.setBeforeGpu(change.getBeforeGpus());
            response.setBeforeReason(change.getBeforeReason());
            response.setBeforeExpiry(change.getBeforeRequestedExpiry());
            response.setBeforeApprover(answer.usernameOf(change.getBeforeApproverId()));
            response.setBeforeDecided(change.getBeforeDecidedAt());
            response.setBeforeComment(change.getBeforeComment());
        }
        if (change.getBeforeApprovedCpu() != null) {
            response.setBeforeApprovedCpu(change.getBeforeApprovedCpu());
            response.setBeforeApprovedMemory(change.getBeforeApprovedMemoryMib());
            response.setBeforeApprovedStorage(change.getBeforeApprovedStorageGib());
            response.setBeforeApprovedGpu(change.getBeforeApprovedGpus());
            response.setBeforeApprovedExpiry(change.getBeforeApprovedExpiry());
        }
        if (change.getAfterState() != null) {
            response.setAfterState(change.getAfterState().toString());
        }
        if (change.getAfterApprovedCpu() != null) {
            response.setAfterApprovedCpu(change.getAfterApprovedCpu());
            response.setAfterApprovedMemory(change.getAfterApprovedMemoryMib());
            response.setAfterApprovedStorage(change.getAfterApprovedStorageGib());
            response.setAfterApprovedGpu(change.getAfterApprovedGpus());
            response.setAfterApprovedExpiry(change.getAfterApprovedExpiry());
        }
        return response;
    }

    /** Runs a notification of a change that is already saved: a failure is logged and neither fails nor undoes the change. */
    private void notifyAfterCommit(String what, Runnable notification) {
        try {
            notification.run();
        } catch (RuntimeException e) {
            logger.warn("{} failed; the change itself is kept: {}", what, e.getMessage(), e);
        }
    }

    private ResourceLimitRequestVO requestOf(long id) {
        ResourceLimitRequestVO request = requestDao.findById(id);
        if (request == null) {
            throw new InvalidParameterValueException("No such resource limit request");
        }
        return request;
    }

    private ResourceLimitRequestChangeVO askOf(long id) {
        ResourceLimitRequestChangeVO ask = changeDao.findById(id);
        if (ask == null || ask.getKind() != ResourceLimitRequestChangeVO.Kind.Ask) {
            throw new InvalidParameterValueException("No such change of a resource limit request was asked for");
        }
        return ask;
    }

    /** @return the Ask, which still waits; read under the lock on the account */
    private ResourceLimitRequestChangeVO waitingAsk(long id) {
        ResourceLimitRequestChangeVO ask = askOf(id);
        if (ask.getState() != ResourceLimitRequestChangeVO.State.Pending) {
            throw new InvalidParameterValueException(String.format("Change %s of a resource limit request is %s, not pending", ask.getUuid(), ask.getState()));
        }
        return ask;
    }

    /** Only the owning account asks for a change and withdraws it; whoever decides changes the request directly. */
    private static void requireOwn(Account caller, ResourceLimitRequestVO request) {
        if (caller.getId() != request.getAccountId()) {
            throw new PermissionDeniedException("A change of a resource limit request is asked for and withdrawn only by the Account of the request");
        }
    }

    /**
     * What is decided or asked for applies to the request as it was shown. What the system does on its own is no move while nothing
     * followed it: the expiry was shown with the request, and an Ask that cannot be decided is not shown as waiting.
     */
    private void requireUnmoved(ResourceLimitRequestVO current, Needs needs) {
        if (needs.seen == null) {
            if (needs.revision) {
                throw new InvalidParameterValueException("A decision names the revision of the resource limit request that it is made on");
            }
            return;
        }
        long revision = changeDao.revisionOf(current.getId());
        if (needs.seen != revision && !(needs.seen == revision - 1 && isOfTheSystem(changeDao.findByEvent(current.getId(), revision), revision))) {
            throw new InvalidParameterValueException(String.format("Resource limit request %s changed: it is at revision %d, not %d; look again", current.getUuid(),
                    revision, needs.seen));
        }
    }

    /** @return whether the event is the expiry of the grant, or the end of an Ask that nobody decided or withdrew */
    private static boolean isOfTheSystem(ResourceLimitRequestChangeVO change, long event) {
        return change != null && (change.getKind() == ResourceLimitRequestChangeVO.Kind.Expire
                || Objects.equals(change.getEndedSeq(), event) && change.getState() == ResourceLimitRequestChangeVO.State.Cancelled && change.getDeciderId() == null);
    }

    private static void requireSomething(Values grant) {
        if (grant.allZero()) {
            throw new InvalidParameterValueException("A change grants at least one of cpu, memory, storage and gpu; revokeResourceLimitRequest ends a grant");
        }
    }

    /**
     * An Ask is decided on a request that has been decided and not withdrawn or given back. A revocation ends the Ask that
     * waits; one that was made of the grant before the revocation was left by a server that does not know the journal, and is
     * not decided. An Ask made of the revoked request itself is none of these, whatever the clocks say.
     */
    private boolean isDecidable(ResourceLimitRequestChangeVO ask, ResourceLimitRequestVO request) {
        if (!isDecided(request)) {
            return false;
        }
        return request.getState() != ResourceLimitRequestVO.State.Revoked || request.getDecidedAt() == null || !request.getDecidedAt().after(ask.getCreated())
                || stateWhenAsked(ask) == ResourceLimitRequestVO.State.Revoked;
    }

    /** @return the state in which the event before the Ask left the request, or null when the Ask is the first event */
    private ResourceLimitRequestVO.State stateWhenAsked(ResourceLimitRequestChangeVO ask) {
        ResourceLimitRequestChangeVO before = changeDao.findByEvent(ask.getRequestId(), ask.getSeq() - 1);
        return before == null ? null : before.getAfterState();
    }

    private static boolean isDecided(ResourceLimitRequestVO request) {
        return request.getState() != ResourceLimitRequestVO.State.Pending && request.getState() != ResourceLimitRequestVO.State.Cancelled;
    }

    private static void requirePending(ResourceLimitRequestVO current) {
        if (current.getState() != ResourceLimitRequestVO.State.Pending) {
            throw new InvalidParameterValueException(String.format("Resource limit request %s is %s, not pending", current.getUuid(), current.getState()));
        }
    }

    /**
     * Runs one transition of a request in one transaction, under the lock on the request's account and on the account and the
     * row as they are under that lock. What is due by then comes first, as events of their own: a grant that is past its expiry
     * is expired, and an Ask that cannot be decided is ended. {@code decide} gets the row and the time, which is the one time of
     * the transaction; it reads and refuses but writes nothing, and what it returns writes. A refusal so leaves nothing written
     * but what was due, which holds whatever follows it.
     */
    private <T> T transition(long accountId, long requestId, Needs needs, BiFunction<ResourceLimitRequestVO, Date, Supplier<Outcome<T>>> decide) {
        AtomicReference<RuntimeException> refusal = new AtomicReference<>();
        T result = inTransaction(status -> {
            Account owner = lockAccount(accountId);
            ResourceLimitRequestVO current = requestOf(requestId);
            Date now = now();
            Values before = inForce(current);
            boolean expired = expireIfDue(current, owner, now);
            boolean ended = endUndecidableAsk(current, now);
            Supplier<Outcome<T>> operation = null;
            try {
                if (needs.followsGrants) {
                    requireFollowsGrants(owner);
                }
                requireUnmoved(current, needs);
                operation = decide.apply(current, now);
            } catch (InvalidParameterValueException | PermissionDeniedException e) {
                if (!expired && !ended) {
                    throw e;
                }
                refusal.set(e);
            }
            Outcome<T> outcome = operation == null ? null : operation.get();
            if (!Objects.equals(before, inForce(current)) && followsGrants(owner)) {
                writeLimits(owner, now);
            }
            if (outcome == null) {
                return null;
            }
            recordEvent(CallContext.current().getCallingUserId(), owner, outcome.event, outcome.description);
            return outcome.result;
        });
        if (refusal.get() != null) {
            throw refusal.get();
        }
        return result;
    }

    /** @return the number of the request's next event; the caller holds the account's row lock, so no other event takes it */
    private long nextEvent(ResourceLimitRequestVO request) {
        return changeDao.revisionOf(request.getId()) + 1;
    }

    /**
     * Applies a change to a request and writes its entry in the journal; the caller holds the account's row lock.
     *
     * @param actorId the user who acts, or null for the system
     */
    private ResourceLimitRequestChangeVO journal(ResourceLimitRequestVO request, ResourceLimitRequestChangeVO.Kind kind, Long actorId, Date now, String comment,
            Consumer<ResourceLimitRequestVO> change) {
        ResourceLimitRequestChangeVO entry = ResourceLimitRequestChangeVO.of(request, nextEvent(request), kind, actorId, now);
        change.accept(request);
        requestDao.update(request.getId(), request);
        entry.after(request);
        entry.setComment(comment);
        return changeDao.persist(entry);
    }

    /**
     * Ends an Ask that waits, with the request before and after it; the caller holds the account's row lock.
     *
     * @param deciderId the user who decided or withdrew it, or null for the system
     * @param change what the Ask does to the request, or null when it takes no effect
     */
    private void endAsk(ResourceLimitRequestChangeVO ask, ResourceLimitRequestVO request, ResourceLimitRequestChangeVO.State state, Long deciderId, Date now,
            String comment, Consumer<ResourceLimitRequestVO> change) {
        ask.before(request);
        if (change != null) {
            change.accept(request);
            requestDao.update(request.getId(), request);
        }
        ask.after(request);
        ask.end(nextEvent(request), state, deciderId, now, comment);
        changeDao.update(ask.getId(), ask);
    }

    /** @return whether an Ask waited */
    private boolean cancelWaitingAsk(ResourceLimitRequestVO request, Long userId, Date now) {
        ResourceLimitRequestChangeVO ask = changeDao.findPendingAsk(request.getId());
        if (ask == null) {
            return false;
        }
        endAsk(ask, request, ResourceLimitRequestChangeVO.State.Cancelled, userId, now, null, null);
        return true;
    }

    /**
     * Ends the Ask that waits on the request if it cannot be decided; the caller holds the account's row lock.
     *
     * @return whether there was one
     */
    private boolean endUndecidableAsk(ResourceLimitRequestVO request, Date now) {
        ResourceLimitRequestChangeVO ask = changeDao.findPendingAsk(request.getId());
        if (ask == null || isDecidable(ask, request)) {
            return false;
        }
        endAsk(ask, request, ResourceLimitRequestChangeVO.State.Cancelled, null, now, null, null);
        return true;
    }

    private static Consumer<ResourceLimitRequestVO> granted(Values grant, long approverId, Date now, String comment) {
        return request -> {
            if (!Objects.equals(request.getApprovedExpiry(), grant.expiry)) {
                request.setExpiryWarningDays(null);
            }
            request.approve(grant.cpu, grant.memoryMib, grant.storageGib, grant.gpus, grant.expiry);
            request.decide(approverId, now, comment);
        };
    }

    /** Expires a grant that is past its expiry; the caller holds the account's row lock and writes the limits. */
    private boolean expireIfDue(ResourceLimitRequestVO request, Account owner, Date now) {
        if (request.getState() != ResourceLimitRequestVO.State.Approved || !expired(request, now)) {
            return false;
        }
        journal(request, ResourceLimitRequestChangeVO.Kind.Expire, null, now, null, grant -> grant.setState(ResourceLimitRequestVO.State.Expired));
        recordEvent(User.UID_SYSTEM, owner, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRE, String.format("Resource limit grant %s expired", request.getUuid()));
        return true;
    }

    /** @return what the request grants, or null unless it is approved */
    private static Values inForce(ResourceLimitRequestVO request) {
        return request.getState() == ResourceLimitRequestVO.State.Approved ? lastGranted(request) : null;
    }

    private static long orZero(Long value) {
        return value == null ? 0 : value;
    }

    private static Values lastGranted(ResourceLimitRequestVO request) {
        return new Values(orZero(request.getApprovedCpu()), orZero(request.getApprovedMemoryMib()), orZero(request.getApprovedStorageGib()),
                request.getApprovedGpus(), request.getApprovedExpiry());
    }

    /**
     * A decision needs access to the requesting account, as for its limits, and is never the caller's own: no account
     * grants itself limits.
     */
    private Account decidableOwner(Account caller, ResourceLimitRequestVO request) {
        Account owner = accountDao.findById(request.getAccountId());
        if (owner == null) {
            throw new InvalidParameterValueException(String.format("The Account of resource limit request %s no longer exists", request.getUuid()));
        }
        accountManager.checkAccess(caller, null, true, request);
        if (caller.getId() == owner.getId()) {
            throw new PermissionDeniedException("An Account cannot decide its own resource limit request");
        }
        return owner;
    }

    /** What grants needs an account whose limits follow its grants; what closes does not, so that nothing waits or is granted for ever. */
    private void requireFollowsGrants(Account owner) {
        if (!followsGrants(owner)) {
            throw new InvalidParameterValueException(String.format("The limits of Account %s are not set by grants; its requests can be rejected or revoked, "
                    + "not approved", owner.getAccountName()));
        }
    }

    private static long requested(String name, Long value) {
        if (value == null) {
            return 0;
        }
        if (value < 0 || value > MAX_REQUESTED) {
            throw new InvalidParameterValueException(String.format("%s must be between 0 and %d", name, MAX_REQUESTED));
        }
        return value;
    }

    private Map<String, Long> requestedGpus(Map<String, Long> counts) {
        return requestedGpus(counts, null);
    }

    /**
     * @param inForce what the request grants now, or null: a count that it grants already needs no offering of the type
     * @return the given GPU counts without zero counts, after checking that each other one names a GPU type
     */
    private Map<String, Long> requestedGpus(Map<String, Long> counts, Values inForce) {
        Map<String, Long> gpus = new TreeMap<>();
        if (counts == null || counts.isEmpty()) {
            return gpus;
        }
        Set<String> types = gpuUnits().keySet();
        for (Map.Entry<String, Long> count : counts.entrySet()) {
            long value = requested(GPU + " " + count.getKey(), count.getValue());
            if (value == 0) {
                continue;
            }
            if (!types.contains(count.getKey()) && !isInForce(count, inForce)) {
                throw new InvalidParameterValueException(String.format("%s is not a GPU type; the GPU types are %s", count.getKey(), types));
            }
            gpus.put(count.getKey(), value);
        }
        return gpus;
    }

    /**
     * The GPUs to grant: the given ones, which are the whole set, or the kept ones when none are given. A kept type that nothing
     * sizes and that is not in force would count nothing; whether it is left out is for the one who grants to say.
     */
    private Map<String, Long> grantedGpus(Map<String, Long> given, Map<String, Long> kept, Values inForce) {
        if (given != null) {
            return requestedGpus(given, inForce);
        }
        Set<String> types = gpuUnits().keySet();
        for (Map.Entry<String, Long> count : kept.entrySet()) {
            if (count.getValue() > 0 && !types.contains(count.getKey()) && !isInForce(count, inForce)) {
                throw new InvalidParameterValueException(String.format("GPU type %s has no offering with one GPU and is not in force, so it cannot be granted "
                        + "unasked; send gpu, with %s at 0 or with the set to grant", count.getKey(), count.getKey()));
            }
        }
        return requestedGpus(kept, inForce);
    }

    private static boolean isInForce(Map.Entry<String, Long> count, Values inForce) {
        return inForce != null && count.getValue().equals(inForce.gpus.get(count.getKey()));
    }

    protected Date now() {
        return new Date();
    }

    private ZoneId expiryZone() {
        return ZoneId.of(ExpiryTimezone.value());
    }

    /** @return the end of the given day, 23:59:59 in the expiry zone, after checking it against the expiry settings */
    protected Date expiryOf(String day, Date now) {
        if (StringUtils.isBlank(day)) {
            return grantExpiryOf(null, now);
        }
        LocalDate date;
        try {
            date = LocalDate.parse(day.trim());
        } catch (DateTimeParseException e) {
            throw new InvalidParameterValueException(String.format("%s is not a date of the form yyyy-MM-dd", day));
        }
        return endOf(date, now);
    }

    /** @return the end of the day on which the given expiry ends, checked against the expiry settings as they are now */
    private Date grantExpiryOf(Date expiry, Date now) {
        if (expiry == null) {
            if (ExpiryRequired.value()) {
                throw new InvalidParameterValueException("An expiry date is required");
            }
            int maxDays = ResourceLimitGrantService.maxExpiryDays();
            if (maxDays > 0) {
                throw new InvalidParameterValueException(String.format("An expiry date at most %d days from today is required", maxDays));
            }
            return null;
        }
        return endOf(expiry.toInstant().atZone(expiryZone()).toLocalDate(), now);
    }

    private Date endOf(LocalDate date, Date now) {
        ZoneId zone = expiryZone();
        LocalDate today = now.toInstant().atZone(zone).toLocalDate();
        if (date.isBefore(today)) {
            throw new InvalidParameterValueException(String.format("The expiry date %s is in the past", date));
        }
        int maxDays = ResourceLimitGrantService.maxExpiryDays();
        if (maxDays > 0 && date.isAfter(today.plusDays(maxDays))) {
            throw new InvalidParameterValueException(String.format("The expiry date %s is more than %d days from today; the latest is %s", date, maxDays,
                    today.plusDays(maxDays)));
        }
        return Date.from(date.atTime(23, 59, 59).atZone(zone).toInstant());
    }

    private static boolean expired(ResourceLimitRequestVO grant, Date now) {
        return past(grant.getApprovedExpiry(), now);
    }

    private static boolean past(Date expiry, Date now) {
        return expiry != null && now.after(expiry);
    }

    protected <T> T inTransaction(TransactionCallback<T> callback) {
        return Transaction.execute(callback);
    }

    /** @return the account as it is under the lock */
    private Account lockAccount(long accountId) {
        Account account = accountDao.lockRow(accountId, true);
        if (account == null) {
            throw new CloudRuntimeException(String.format("Account %d no longer exists", accountId));
        }
        return account;
    }

    /** Accounts whose limits follow their grants: root admin accounts are unlimited, and project accounts follow the project defaults. */
    protected boolean followsGrants(Account account) {
        return ResourceLimitGrantService.limitsFollowGrants(account, candidate -> accountManager.isRootAdmin(candidate.getId()));
    }

    @Override
    public void recompute(Account account) {
        if (!followsGrants(account)) {
            return;
        }
        inTransaction(status -> {
            lockAccount(account.getId());
            writeLimits(account, now());
            return null;
        });
    }

    /** Writes the account's limits; the caller holds the account's row lock in the transaction it runs in. */
    protected void writeLimits(Account account, Date now) {
        Defaults defaults = defaults();
        Map<String, GpuUnit> units = gpuUnits();
        Quota quota = effectiveQuota(account, now, defaults, units.keySet());
        boolean combined = Boolean.TRUE.equals(ResourceLimitService.ResourceLimitStorageCombined.valueIn(account.getId()));
        List<LimitRow> rows = limitRows(quota, defaults, units, combined, resourceLimitService.getResourceLimitHostTags());
        CallContext.register(accountManager.getSystemUser(), accountManager.getSystemAccount());
        try {
            for (LimitRow row : rows) {
                ResourceLimitVO current = resourceLimitDao.findByOwnerIdAndTypeAndTag(account.getId(), ResourceOwnerType.Account, row.type, row.tag);
                if (current != null && current.getMax() != null && current.getMax() == row.storedValue()) {
                    continue;
                }
                resourceLimitService.updateResourceLimit(account.getId(), null, row.type.getOrdinal(), row.value, row.tag);
            }
        } finally {
            CallContext.unregister();
        }
    }

    /** The account defaults as configured now; a default that is not a number fails the recompute rather than grant something else. */
    protected Defaults defaults() {
        Defaults defaults = new Defaults();
        defaults.cpu = configured(Config.DefaultMaxAccountCpus.key(), Config.DefaultMaxAccountCpus.getDefaultValue());
        defaults.memoryMib = configured(Config.DefaultMaxAccountMemory.key(), Config.DefaultMaxAccountMemory.getDefaultValue());
        defaults.storageGib = configured(Config.DefaultMaxAccountPrimaryStorage.key(), Config.DefaultMaxAccountPrimaryStorage.getDefaultValue());
        defaults.gpusPerType = configured(ResourceLimitService.DefaultMaxAccountGpus.key(), ResourceLimitService.DefaultMaxAccountGpus.defaultValue());
        defaults.snapshots = configured(Config.DefaultMaxAccountSnapshots.key(), Config.DefaultMaxAccountSnapshots.getDefaultValue());
        defaults.secondaryStorageGib = configured(ResourceLimitService.MaxAccountSecondaryStorage.key(), ResourceLimitService.MaxAccountSecondaryStorage.defaultValue());
        return defaults;
    }

    private long configured(String key, String fallback) {
        String value = configurationDao.getValue(key);
        String effective = StringUtils.isBlank(value) ? fallback : value.trim();
        try {
            long parsed = Long.parseLong(effective);
            return parsed < 0 ? Resource.RESOURCE_UNLIMITED : parsed;
        } catch (NumberFormatException e) {
            throw new CloudRuntimeException(String.format("The account default %s is not a number: %s", key, value));
        }
    }

    /** Per category the larger of the default and the approved value of every grant that has not expired; the default never expires. */
    protected Quota effectiveQuota(Account account, Date now, Defaults defaults, Set<String> gpuTypes) {
        return quotaOf(defaults, gpuTypes, requestDao.listByAccountAndStates(account.getId(), ResourceLimitRequestVO.State.Approved), now);
    }

    private static Quota quotaOf(Defaults defaults, Set<String> gpuTypes, List<ResourceLimitRequestVO> grants, Date now) {
        Quota quota = new Quota();
        quota.cpu = defaults.cpu;
        quota.memoryMib = defaults.memoryMib;
        quota.storageGib = defaults.storageGib;
        for (String type : gpuTypes) {
            quota.gpus.put(type, defaults.gpusPerType);
        }
        for (ResourceLimitRequestVO grant : grants) {
            if (!expired(grant, now)) {
                quota.raiseTo(lastGranted(grant));
            }
        }
        return quota;
    }

    /**
     * The limits of the quota: untagged first, then those of each resource limit host tag. A GPU type's tag gets the GPUs of
     * that type with their vCPUs and memory; any other tag gets the vCPUs and memory of Instances without a GPU. An
     * Instance has at least one vCPU and a volume at least one GiB, so the counts of Instances and volumes follow from the
     * other categories.
     */
    protected static List<LimitRow> limitRows(Quota quota, Defaults defaults, Map<String, GpuUnit> units, boolean combinedStorage, List<String> tags) {
        long gpuVcpus = 0;
        long gpuMemory = 0;
        long gpus = 0;
        for (Map.Entry<String, GpuUnit> unit : units.entrySet()) {
            long count = quota.gpus.getOrDefault(unit.getKey(), 0L);
            gpuVcpus = plus(gpuVcpus, times(count, unit.getValue().vcpus));
            gpuMemory = plus(gpuMemory, times(count, unit.getValue().memoryMib));
            gpus = plus(gpus, count);
        }
        List<LimitRow> rows = new ArrayList<>();
        rows.add(new LimitRow(ResourceType.cpu, null, plus(quota.cpu, gpuVcpus)));
        rows.add(new LimitRow(ResourceType.memory, null, plus(quota.memoryMib, gpuMemory)));
        rows.add(new LimitRow(ResourceType.gpu, null, gpus));
        rows.add(new LimitRow(ResourceType.user_vm, null, plus(quota.cpu, gpus)));
        rows.add(new LimitRow(ResourceType.primary_storage, null, quota.storageGib));
        rows.add(new LimitRow(ResourceType.volume, null, quota.storageGib));
        rows.add(new LimitRow(ResourceType.secondary_storage, null, combinedStorage ? Resource.RESOURCE_UNLIMITED : defaults.secondaryStorageGib));
        rows.add(new LimitRow(ResourceType.snapshot, null, defaults.snapshots));
        for (String tag : tags) {
            GpuUnit unit = units.get(tag);
            if (unit == null) {
                rows.add(new LimitRow(ResourceType.user_vm, tag, quota.cpu));
                rows.add(new LimitRow(ResourceType.cpu, tag, quota.cpu));
                rows.add(new LimitRow(ResourceType.memory, tag, quota.memoryMib));
                rows.add(new LimitRow(ResourceType.gpu, tag, 0));
            } else {
                long count = quota.gpus.getOrDefault(tag, 0L);
                rows.add(new LimitRow(ResourceType.user_vm, tag, count));
                rows.add(new LimitRow(ResourceType.cpu, tag, times(count, unit.vcpus)));
                rows.add(new LimitRow(ResourceType.memory, tag, times(count, unit.memoryMib)));
                rows.add(new LimitRow(ResourceType.gpu, tag, count));
            }
        }
        return rows;
    }

    private static long larger(long a, long b) {
        return a == Resource.RESOURCE_UNLIMITED || b == Resource.RESOURCE_UNLIMITED ? Resource.RESOURCE_UNLIMITED : Math.max(a, b);
    }

    private static long plus(long a, long b) {
        if (a == Resource.RESOURCE_UNLIMITED || b == Resource.RESOURCE_UNLIMITED) {
            return Resource.RESOURCE_UNLIMITED;
        }
        try {
            return Math.addExact(a, b);
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    private static long times(long count, long unit) {
        if (count == 0) {
            return 0;
        }
        if (count == Resource.RESOURCE_UNLIMITED) {
            return Resource.RESOURCE_UNLIMITED;
        }
        try {
            return Math.multiplyExact(count, unit);
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    /**
     * The GPU types and their sizes, from the active one-GPU offerings: a type is the one host tag of such an offering. Of
     * several offerings of a type, the newest counts.
     */
    protected Map<String, GpuUnit> gpuUnits() {
        Map<String, ServiceOfferingVO> byType = new TreeMap<>();
        for (ServiceOfferingVO offering : listOneGpuOfferings()) {
            if (!CapacityManager.isHostCapacityExempt(offering) || offering.getGpuCount() == null || offering.getGpuCount() != 1) {
                continue;
            }
            List<String> tags = com.cloud.utils.StringUtils.csvTagsToList(offering.getHostTag());
            if (tags.size() != 1) {
                logger.warn("One-GPU offering {} has host tags {}, not one GPU type; it does not size a GPU type", offering, tags);
                continue;
            }
            ServiceOfferingVO known = byType.get(tags.get(0));
            if (known == null || offering.getId() > known.getId()) {
                byType.put(tags.get(0), offering);
            }
        }
        Map<String, GpuUnit> units = new TreeMap<>();
        byType.forEach((type, offering) -> units.put(type, new GpuUnit(offering.getCpu(), offering.getRamSize())));
        return units;
    }

    @Override
    public List<String> quotaGpuTypes() {
        return new ArrayList<>(gpuUnits().keySet());
    }

    protected List<ServiceOfferingVO> listOfferingsWithoutGpu() {
        SearchCriteria<ServiceOfferingVO> sc = offeringWithoutGpuSearch.create();
        sc.setParameters("state", ServiceOffering.State.Active);
        sc.setParameters("systemUse", false);
        return serviceOfferingDao.search(sc, null);
    }

    /**
     * Reports the GPU types that no active one-GPU offering sizes: those named by an approved, unexpired grant, and the
     * resource limit host tags that no one-GPU offering sizes and no active offering without a GPU carries. Their grants
     * count nothing until such an offering exists. Also reports the active GPU offerings that carry more than one resource
     * limit host tag: each start of one needs room under every such tag, and no grant sizes it, so every start is refused
     * for quota. Logged on every run; an alert is raised when the report differs from the one last made, which is kept in
     * the database so that a restart or another management server does not repeat it.
     */
    protected void reportUnsizedGpuTypes(Date now) {
        Set<String> sized = gpuUnits().keySet();
        Set<String> unsized = new TreeSet<>();
        for (ResourceLimitRequestVO grant : requestDao.listByState(ResourceLimitRequestVO.State.Approved)) {
            if (!expired(grant, now)) {
                grant.getApprovedGpus().keySet().stream().filter(type -> !sized.contains(type)).forEach(unsized::add);
            }
        }
        Set<String> tagsWithoutGpu = new TreeSet<>();
        for (ServiceOfferingVO offering : listOfferingsWithoutGpu()) {
            tagsWithoutGpu.addAll(com.cloud.utils.StringUtils.csvTagsToList(offering.getHostTag()));
        }
        Set<String> limitTags = new TreeSet<>();
        for (String tag : resourceLimitService.getResourceLimitHostTags()) {
            if (StringUtils.isNotBlank(tag)) {
                limitTags.add(tag);
                if (!sized.contains(tag) && !tagsWithoutGpu.contains(tag)) {
                    unsized.add(tag);
                }
            }
        }
        Map<String, String> severalTags = new TreeMap<>();
        for (ServiceOfferingVO offering : listGpuOfferings()) {
            List<String> counted = com.cloud.utils.StringUtils.csvTagsToList(offering.getHostTag()).stream().filter(limitTags::contains).distinct()
                    .collect(Collectors.toList());
            if (counted.size() > 1) {
                severalTags.put(offering.getUuid(), String.format("%s (%s)", offering.getName(), String.join(",", counted)));
            }
        }
        String current = String.join(",", unsized) + (severalTags.isEmpty() ? "" : ";" + String.join(",", severalTags.keySet()));
        String reported = StringUtils.defaultString(configurationDao.getValueAndInitIfNotExist(REPORTED_UNSIZED_GPU_TYPES, "Hidden", ""));
        if (unsized.isEmpty() && severalTags.isEmpty()) {
            if (!reported.isEmpty()) {
                configurationDao.update(REPORTED_UNSIZED_GPU_TYPES, "Hidden", "");
            }
            return;
        }
        List<String> subjects = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        if (!unsized.isEmpty()) {
            logger.warn("GPU types {} have no active one-GPU offering; their grants count nothing until one exists", unsized);
            subjects.add(String.format("GPU types without a one-GPU offering: %s", String.join(", ", unsized)));
            bodies.add("Resource limit grants of these GPU types count nothing, and their resource limit host tags get no GPUs, until an active offering "
                    + "with one GPU of the type exists.");
        }
        if (!severalTags.isEmpty()) {
            logger.warn("GPU offerings {} carry more than one resource limit host tag; every start of them is refused for quota", severalTags.values());
            subjects.add(String.format("GPU offerings counted against several resource limit host tags: %s", String.join(", ", severalTags.values())));
            bodies.add("Each start of such an offering needs room under every resource limit host tag it carries, and no grant sizes it, so every start "
                    + "is refused for quota. Give a GPU offering one resource limit host tag.");
        }
        if (!current.equals(reported)) {
            alertManager.sendAlert(AlertManager.AlertType.ALERT_TYPE_RESOURCE_LIMIT_EXCEEDED, 0L, null, String.join("; ", subjects), String.join(" ", bodies));
            configurationDao.update(REPORTED_UNSIZED_GPU_TYPES, "Hidden", current);
        }
    }

    protected List<ServiceOfferingVO> listGpuOfferings() {
        SearchCriteria<ServiceOfferingVO> sc = gpuOfferingSearch.create();
        sc.setParameters("state", ServiceOffering.State.Active);
        sc.setParameters("systemUse", false);
        return serviceOfferingDao.search(sc, null);
    }

    protected List<ServiceOfferingVO> listOneGpuOfferings() {
        SearchCriteria<ServiceOfferingVO> sc = unitOfferingSearch.create();
        sc.setParameters("gpuCount", 1);
        sc.setParameters("state", ServiceOffering.State.Active);
        sc.setParameters("systemUse", false);
        return serviceOfferingDao.search(sc, null);
    }

    @SuppressWarnings("unchecked")
    protected void onAccountsAdded(Object args) {
        for (Long accountId : ((Map<Long, Long>)args).keySet()) {
            try {
                recompute(accountDao.findById(accountId));
            } catch (RuntimeException e) {
                logger.error("Writing the limits of new Account {} failed; the next expiry check writes them: {}", accountId, e.getMessage(), e);
            }
        }
    }

    protected void onAccountRemoved(Object args) {
        long accountId = (Long)args;
        try {
            closeRequestsOfRemoved(accountId);
        } catch (RuntimeException e) {
            logger.error("Cancelling the open resource limit requests of removed Account {} failed; the next expiry check cancels them: {}", accountId,
                    e.getMessage(), e);
        }
    }

    /**
     * Expires the grants of a removed account that are past their expiry, and cancels its other open requests and its waiting
     * Asks. The account's row is gone and cannot be locked, so nothing else changes its requests but another run of this; each
     * request is locked for that.
     */
    private void closeRequestsOfRemoved(long accountId) {
        Account owner = accountDao.findByIdIncludingRemoved(accountId);
        inTransaction(status -> {
            Date now = now();
            Set<Long> requestIds = new TreeSet<>();
            requestDao.listByAccountAndStates(accountId, ResourceLimitRequestVO.State.Pending, ResourceLimitRequestVO.State.Approved)
                    .forEach(request -> requestIds.add(request.getId()));
            changeDao.listPendingAsksByAccount(accountId).forEach(ask -> requestIds.add(ask.getRequestId()));
            for (long requestId : requestIds) {
                ResourceLimitRequestVO request = requestDao.lockRow(requestId, true);
                expireIfDue(request, owner, now);
                cancelWaitingAsk(request, null, now);
                if (request.getState() == ResourceLimitRequestVO.State.Pending || request.getState() == ResourceLimitRequestVO.State.Approved) {
                    journal(request, ResourceLimitRequestChangeVO.Kind.Remove, null, now, null,
                            open -> open.setState(ResourceLimitRequestVO.State.Cancelled));
                }
            }
            return null;
        });
    }

    /**
     * Ends what no transition leaves but a failed removal or a server that does not know the journal can: what a removed
     * account has open, and Asks that wait but are not decided.
     */
    private void closeLeftovers() {
        Set<Long> accountIds = new TreeSet<>();
        for (ResourceLimitRequestVO.State open : Arrays.asList(ResourceLimitRequestVO.State.Pending, ResourceLimitRequestVO.State.Approved)) {
            requestDao.listByState(open).forEach(request -> accountIds.add(request.getAccountId()));
        }
        Map<Long, Long> undecidable = new TreeMap<>();
        for (ResourceLimitRequestChangeVO ask : changeDao.listPendingAsks()) {
            ResourceLimitRequestVO request = requestOf(ask.getRequestId());
            accountIds.add(request.getAccountId());
            if (!isDecidable(ask, request)) {
                undecidable.put(request.getId(), request.getAccountId());
            }
        }
        for (long accountId : accountIds) {
            if (accountDao.findById(accountId) == null) {
                undecidable.values().removeIf(id -> id == accountId);
                try {
                    closeRequestsOfRemoved(accountId);
                } catch (RuntimeException e) {
                    logger.warn("Cancelling the open resource limit requests of removed Account {} failed: {}", accountId, e.getMessage(), e);
                }
            }
        }
        undecidable.forEach((requestId, accountId) -> {
            try {
                inTransaction(status -> {
                    lockAccount(accountId);
                    endUndecidableAsk(requestOf(requestId), now());
                    return null;
                });
            } catch (RuntimeException e) {
                logger.warn("Cancelling the change that waits on resource limit request {} failed: {}", requestId, e.getMessage(), e);
            }
        });
    }

    protected ConfigKeyScheduledExecutionWrapper sweepRunner(ScheduledExecutorService executor) {
        return new ConfigKeyScheduledExecutionWrapper(executor, new SweepTask(), ExpiryCheckInterval, TimeUnit.SECONDS);
    }

    final class SweepTask extends ManagedContextRunnable {
        @Override
        protected void runInContext() {
            runSweep();
        }
    }

    /** Runs the sweep on one management server at a time. */
    protected void runSweep() {
        GlobalLock lock = GlobalLock.getInternLock(SWEEP_LOCK);
        try {
            if (!lock.lock(0)) {
                logger.debug("Another management server runs the resource limit expiry check");
                return;
            }
            CallContext.register(accountManager.getSystemUser(), accountManager.getSystemAccount());
            try {
                sweep();
            } finally {
                CallContext.unregister();
                lock.unlock();
            }
        } finally {
            lock.releaseRef();
        }
    }

    /**
     * Expires the grants past their expiry, writes every account's limits from its grants and the defaults as they are
     * now, ends what was left open and cannot be decided, and sends the expiry warnings that are due. Running Instances are
     * left alone.
     */
    protected void sweep() {
        try {
            reportUnsizedGpuTypes(now());
        } catch (RuntimeException e) {
            logger.warn("Checking the GPU types of the resource limit grants failed: {}", e.getMessage(), e);
        }
        for (AccountVO account : accountDao.listAll()) {
            if (!followsGrants(account)) {
                continue;
            }
            try {
                inTransaction(status -> {
                    lockAccount(account.getId());
                    Date now = now();
                    for (ResourceLimitRequestVO grant : requestDao.listByAccountAndStates(account.getId(), ResourceLimitRequestVO.State.Approved)) {
                        expireIfDue(grant, account, now);
                    }
                    writeLimits(account, now);
                    return null;
                });
            } catch (RuntimeException e) {
                logger.warn("Expiring the grants and writing the limits of Account {} failed: {}", account, e.getMessage(), e);
            }
        }
        try {
            closeLeftovers();
        } catch (RuntimeException e) {
            logger.warn("Looking for resource limit requests and changes that were left open failed: {}", e.getMessage(), e);
        }
        sendExpiryWarnings(now());
    }

    /** @return the days of {@code resource.request.expiry.warning.days}, ascending */
    protected List<Integer> warningDays() {
        String value = ExpiryWarningDays.value();
        Set<Integer> days = new TreeSet<>();
        if (StringUtils.isNotBlank(value)) {
            for (String day : value.split(",")) {
                int parsed = NumberUtils.toInt(day.trim(), 0);
                if (parsed > 0) {
                    days.add(parsed);
                }
            }
        }
        return new ArrayList<>(days);
    }

    /**
     * Warns once for the narrowest warning window a grant is in: a grant that enters it late, or whose warnings were missed,
     * gets that window's warning and not the wider ones it passed.
     */
    protected void sendExpiryWarnings(Date now) {
        List<Integer> days = warningDays();
        if (days.isEmpty()) {
            return;
        }
        for (ResourceLimitRequestVO grant : requestDao.listApprovedWithExpiry()) {
            if (expired(grant, now)) {
                continue;
            }
            long left = grant.getApprovedExpiry().getTime() - now.getTime();
            Integer due = days.stream().filter(day -> left <= day * DAY_MILLIS).findFirst().orElse(null);
            if (due == null || (grant.getExpiryWarningDays() != null && grant.getExpiryWarningDays() <= due)) {
                continue;
            }
            AccountVO owner = accountDao.findById(grant.getAccountId());
            if (!followsGrants(owner)) {
                continue;
            }
            try {
                ResourceLimitRequestVO warned = inTransaction(status -> {
                    lockAccount(owner.getId());
                    ResourceLimitRequestVO current = requestDao.findById(grant.getId());
                    if (current.getState() != ResourceLimitRequestVO.State.Approved
                            || !grant.getApprovedExpiry().equals(current.getApprovedExpiry())
                            || (current.getExpiryWarningDays() != null && current.getExpiryWarningDays() <= due)) {
                        return null;
                    }
                    current.setExpiryWarningDays(due);
                    requestDao.update(current.getId(), current);
                    recordEvent(User.UID_SYSTEM, owner, EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRING, String.format(
                            "Resource limit grant %s expires within %d day(s), at %s", current.getUuid(), due, formatted(current.getApprovedExpiry())));
                    return current;
                });
                if (warned != null) {
                    mailExpiryWarning(warned, owner, due);
                }
            } catch (RuntimeException e) {
                logger.warn("Warning Account {} of the expiry of grant {} failed: {}", owner, grant.getUuid(), e.getMessage(), e);
            }
        }
    }

    protected void recordEvent(long userId, Account owner, String type, String description) {
        ActionEventUtils.onActionEvent(userId, owner.getId(), owner.getDomainId(), type, description, owner.getId(), ApiCommandResourceType.Account.toString());
    }

    private String formatted(Date date) {
        return date == null ? "no end" : MAIL_DATE.format(date.toInstant().atZone(expiryZone()));
    }

    private String describe(Values values) {
        return describe(values.cpu, values.memoryMib, values.storageGib, values.gpus, values.expiry);
    }

    private String describe(long cpu, long memory, long storage, Map<String, Long> gpus, Date expiry) {
        return String.format("cpu %d, memory %d MiB, storage %d GiB, gpu %s, until %s", cpu, memory, storage, gpus.isEmpty() ? "none" : gpus, formatted(expiry));
    }

    private void mailChangeApproved(ResourceLimitRequestChangeVO ask, Account owner) {
        mailChanged(Notice.CHANGE_APPROVED, ask, owner);
    }

    private void mailAmended(ResourceLimitRequestChangeVO change, Account owner) {
        mailChanged(Notice.AMENDED, change, owner);
    }

    private void mailChanged(Notice notice, ResourceLimitRequestChangeVO change, Account owner) {
        boolean hadGrant = change.getBeforeState() == ResourceLimitRequestVO.State.Approved;
        String before = hadGrant ? beforeForMail(change) : "이 신청으로 적용 중인 쿼터 없음";
        String after = quotaForMail(change.getAfterApprovedCpu(), change.getAfterApprovedMemoryMib(), change.getAfterApprovedStorageGib(),
                change.getAfterApprovedGpus(), change.getAfterApprovedExpiry());
        NoticeText text = textOf(notice);
        boolean lowers = hadGrant && lowers(change);
        String english = text.english + (lowers ? " " + OVER_PRESENT_QUOTA_ENGLISH : hadGrant ? "" : " There was nothing in force from this request before.");
        notifyAccount(owner, text.subject, bodyOf(text, String.format("- 변경 전: %s\n- 변경 후: %s", before, after), change.getComment(),
                lowers ? text.next + " " + OVER_PRESENT_QUOTA : text.next, english));
    }

    private void mailChangeRejected(ResourceLimitRequestChangeVO ask, Account owner) {
        NoticeText text = textOf(Notice.CHANGE_REJECTED);
        String asked = quotaForMail(ask.getAskedCpu(), ask.getAskedMemoryMib(), ask.getAskedStorageGib(), ask.getAskedGpus(), ask.getAskedExpiry());
        String stays = String.format("쿼터 신청은 %s 상태 그대로", nameForMail(ask.getBeforeState()))
                + (ask.getBeforeState() == ResourceLimitRequestVO.State.Approved
                        ? String.format("이며, 지금 쿼터(%s)를 계속 사용할 수 있습니다. ", beforeForMail(ask)) : "입니다. ");
        notifyAccount(owner, text.subject, bodyOf(text, "- 신청 내용: " + asked, ask.getComment(), stays + text.next,
                text.english + String.format(" Your quota request stays %s.", ask.getBeforeState().toString().toLowerCase(Locale.ROOT))));
    }

    private String beforeForMail(ResourceLimitRequestChangeVO change) {
        return quotaForMail(change.getBeforeApprovedCpu(), change.getBeforeApprovedMemoryMib(), change.getBeforeApprovedStorageGib(),
                change.getBeforeApprovedGpus(), change.getBeforeApprovedExpiry());
    }

    private static boolean lowers(ResourceLimitRequestChangeVO change) {
        Map<String, Long> after = change.getAfterApprovedGpus();
        return change.getAfterApprovedCpu() < change.getBeforeApprovedCpu() || change.getAfterApprovedMemoryMib() < change.getBeforeApprovedMemoryMib()
                || change.getAfterApprovedStorageGib() < change.getBeforeApprovedStorageGib()
                || change.getBeforeApprovedGpus().entrySet().stream().anyMatch(gpu -> after.getOrDefault(gpu.getKey(), 0L) < gpu.getValue());
    }

    private void mailDecision(Notice notice, ResourceLimitRequestVO request, Account owner) {
        NoticeText text = textOf(notice);
        String quota = notice == Notice.REJECTED
                ? "- 신청 내용: " + quotaForMail(request.getCpu(), request.getMemoryMib(), request.getStorageGib(), request.getGpus(), request.getRequestedExpiry())
                : "- 승인된 쿼터: " + grantForMail(request);
        notifyAccount(owner, text.subject, bodyOf(text, quota, request.getComment(), text.next, text.english));
    }

    private void mailRevoked(ResourceLimitRequestVO request, Account owner, boolean askCancelled) {
        NoticeText text = textOf(Notice.REVOKED);
        notifyAccount(owner, text.subject, bodyOf(text, "- 회수된 쿼터: " + grantForMail(request), request.getComment(),
                OVER_QUOTA + (askCancelled ? " 이 쿼터에 낸 변경 신청도 함께 취소되었습니다. " : " ") + text.next,
                text.english + " " + OVER_QUOTA_ENGLISH + (askCancelled ? " The change you asked for was cancelled with it." : "")
                        + " If you still need the quota, ask for a change of your request."));
    }

    private String grantForMail(ResourceLimitRequestVO request) {
        return quotaForMail(request.getApprovedCpu(), request.getApprovedMemoryMib(), request.getApprovedStorageGib(), request.getApprovedGpus(),
                request.getApprovedExpiry());
    }

    private static String bodyOf(NoticeText text, String quota, String comment, String next, String english) {
        return text.opening + "\n\n" + quota + "\n" + (StringUtils.isBlank(comment) ? "" : "- 운영진 의견: " + comment.trim() + "\n") + "\n" + next + "\n\n"
                + english;
    }

    /** Without a default: a notice without a text of its own fails, and is never told as another one. */
    static NoticeText textOf(Notice notice) {
        switch (notice) {
            case APPROVED:
                return new NoticeText("쿼터 신청이 승인되었습니다", "신청하신 쿼터가 승인되었습니다.", "이제 이 쿼터 안에서 인스턴스를 만들 수 있습니다.",
                        "Your quota request was approved. You can now create instances within the quota above.");
            case REJECTED:
                return new NoticeText("쿼터 신청이 거부되었습니다", "신청하신 쿼터가 거부되었습니다.", "내용을 고쳐 변경 신청을 할 수 있습니다.",
                        "Your quota request was rejected. You can ask for a change of it with other values.");
            case REVOKED:
                return new NoticeText("쿼터가 회수되었습니다", "승인되었던 쿼터가 회수되었습니다.", "계속 필요하면 변경 신청을 하세요.",
                        "Your quota was revoked.");
            case CHANGE_APPROVED:
                return new NoticeText("쿼터 변경 신청이 승인되었습니다", "신청하신 쿼터 변경이 승인되었습니다.", "이제 변경된 쿼터 안에서 인스턴스를 만들 수 있습니다.",
                        "Your quota change was approved. You can now create instances within the changed quota above.");
            case CHANGE_REJECTED:
                return new NoticeText("쿼터 변경 신청이 거부되었습니다", "신청하신 쿼터 변경이 거부되었습니다.", "내용을 고쳐 변경 신청을 새로 낼 수 있습니다.",
                        "Your quota change request was rejected.");
            case AMENDED:
                return new NoticeText("쿼터가 변경되었습니다", "운영진이 쿼터를 변경했습니다.", "이제 변경된 쿼터 안에서 인스턴스를 만들 수 있습니다.",
                        "An administrator changed your quota. You can now create instances within the changed quota above.");
        }
        throw new IllegalArgumentException("No text for " + notice);
    }

    static String nameForMail(ResourceLimitRequestVO.State state) {
        switch (state) {
            case Pending:
                return "대기";
            case Approved:
                return "승인";
            case Rejected:
                return "거부";
            case Cancelled:
                return "취소";
            case Expired:
                return "만료";
            case Revoked:
                return "회수";
        }
        throw new IllegalArgumentException("No name for " + state);
    }

    private void mailExpiryWarning(ResourceLimitRequestVO grant, Account owner, int days) {
        String quota = quotaForMail(grant.getApprovedCpu(), grant.getApprovedMemoryMib(), grant.getApprovedStorageGib(), grant.getApprovedGpus(),
                grant.getApprovedExpiry());
        boolean asked = changeDao.findPendingAsk(grant.getId()) != null;
        notifyAccount(owner, String.format("쿼터가 %d일 안에 만료됩니다", days), String.format("쿼터가 %s에 만료됩니다.\n\n- 만료되는 쿼터: %s\n\n"
                + "그 뒤에는 남은 쿼터를 넘는 인스턴스를 시작할 수 없습니다. %s\n\n"
                + "Your quota ends at the time above. Instances over the remaining quota cannot start after that%s",
                formatted(grant.getApprovedExpiry()), quota,
                asked ? "이 쿼터에 낸 변경 신청이 결정을 기다리고 있습니다." : "계속 사용하려면 그 전에 변경 신청을 하세요.",
                asked ? ". Your change request is waiting for a decision." : "; to keep it, ask for a change of your request before then."));
    }

    /** The items that are not zero, as "vCPU 4개, 메모리 8GiB, 2027-01-31까지". */
    private String quotaForMail(Long cpu, Long memoryMib, Long storageGib, Map<String, Long> gpus, Date expiry) {
        List<String> items = new ArrayList<>();
        if (cpu != null && cpu > 0) {
            items.add("vCPU " + cpu + "개");
        }
        if (memoryMib != null && memoryMib > 0) {
            items.add("메모리 " + (memoryMib % 1024 == 0 ? memoryMib / 1024 + "GiB" : memoryMib + "MiB"));
        }
        if (storageGib != null && storageGib > 0) {
            items.add("스토리지 " + storageGib + "GiB");
        }
        gpus.forEach((type, count) -> items.add("GPU " + type + " " + count + "개"));
        items.add(expiry == null ? "기한 없음" : expiry.toInstant().atZone(expiryZone()).toLocalDate() + "까지");
        return String.join(", ", items);
    }

    @Override
    public void notifyAccount(Account account, String subject, String body) {
        if (smtpUnset(subject)) {
            return;
        }
        mail(recipientsOf(account), String.format("[%s] %s", MAIL_NAME, subject),
                String.format("안녕하세요, %s입니다.%n%n%s%n%n%s%n문의: %s%n", MAIL_NAME, body, MAIL_LINK, MAIL_CONTACT));
    }

    /** @return true, after logging one line, when no relay host is set and so nothing is sent */
    protected boolean smtpUnset(String subject) {
        if (StringUtils.isNotBlank(SmtpHost.value())) {
            return false;
        }
        logger.info("Not mailing \"{}\": {} is not set", subject, SmtpHost.key());
        return true;
    }

    private Set<MailAddress> recipientsOf(Account account) {
        Set<MailAddress> recipients = new LinkedHashSet<>();
        for (UserVO user : userDao.listByAccount(account.getId())) {
            if (user.getRemoved() == null && user.getState() == Account.State.ENABLED && StringUtils.isNotBlank(user.getEmail())) {
                recipients.add(new MailAddress(user.getEmail().trim(), StringUtils.trimToEmpty(String.format("%s %s",
                        StringUtils.defaultString(user.getFirstname()), StringUtils.defaultString(user.getLastname())))));
            }
        }
        return recipients;
    }

    private void mail(Set<MailAddress> recipients, String subject, String body) {
        if (recipients.isEmpty()) {
            logger.debug("Not mailing \"{}\": no recipient has an e-mail address", subject);
            return;
        }
        SMTPMailProperties mail = new SMTPMailProperties();
        mail.setSender(new MailAddress(SmtpSender.value(), MAIL_NAME));
        mail.setSubject(subject);
        mail.setContent(body);
        mail.setContentType("text/plain; charset=utf-8");
        mail.setRecipients(recipients);
        SMTPMailSender sender = mailSender();
        mailExecutor().execute(() -> sender.sendMail(mail));
    }

    /** A sender for the relay as configured now, so that a changed setting applies to the next mail. */
    protected SMTPMailSender mailSender() {
        Map<String, String> configs = new HashMap<>();
        configs.put(SmtpHost.key(), SmtpHost.value());
        configs.put(SmtpPort.key(), String.valueOf(SmtpPort.value()));
        configs.put(SmtpUseAuth.key(), String.valueOf(SmtpUseAuth.value()));
        configs.put(SmtpUsername.key(), StringUtils.trimToNull(SmtpUsername.value()));
        configs.put(SmtpPassword.key(), StringUtils.trimToNull(SmtpPassword.value()));
        configs.put(SmtpUseStartTLS.key(), String.valueOf(SmtpUseStartTLS.value()));
        configs.put(SmtpEnabledSecurityProtocols.key(), SmtpEnabledSecurityProtocols.value());
        configs.put(MAIL_NAMESPACE + "." + SMTPMailSender.CONFIG_TIMEOUT, MAIL_TIMEOUT_MILLIS);
        configs.put(MAIL_NAMESPACE + "." + SMTPMailSender.CONFIG_CONNECTION_TIMEOUT, MAIL_TIMEOUT_MILLIS);
        return new SMTPMailSender(configs, MAIL_NAMESPACE);
    }

    protected Executor mailExecutor() {
        return mailExecutor;
    }
}
