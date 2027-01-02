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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.apache.cloudstack.resourcelimit.request.api.command.AmendResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.ApproveResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestChangeCmd;
import org.apache.cloudstack.resourcelimit.request.api.command.CreateResourceLimitRequestCmd;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;
import org.apache.cloudstack.utils.mailing.SMTPMailProperties;
import org.apache.cloudstack.utils.mailing.SMTPMailSender;
import org.junit.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.configuration.Resource.ResourceType;
import com.cloud.event.EventTypes;
import com.cloud.user.Account;
import com.cloud.user.AccountVO;
import com.cloud.user.User;
import com.cloud.user.UserVO;
import com.cloud.utils.exception.CloudRuntimeException;

/**
 * Every combination of the state of a request, a waiting ask, an ask that has ended, the ask an action names, who acts,
 * the condition of the account, the revision an administrator has seen and the action, against the one table of what is
 * allowed. What the table does not hold is refused, and a refusal writes nothing.
 */
public class ResourceLimitRequestTableTest extends ResourceLimitRequestTestBase {

    /**
     * The state of the request and how it came to it. PAST is approved and past its expiry, and no expiry check has run since;
     * EXPIRED_THEN_ASKED is expired with an ask made after that; REVIVED is approved again after it had expired. On the three LEFT
     * an ask was left by a server without the journal, which is not shown as waiting; on the last the expiry check has ended it.
     */
    private enum D {
        PENDING, APPROVED, PAST, REJECTED, EXPIRED, EXPIRED_THEN_ASKED, REVIVED, REVOKED, WITHDRAWN, GIVEN_BACK,
        LEFT_ON_CANCELLED, LEFT_ON_REVOKED, LEFT_AND_ENDED
    }

    /** In these only what the system does on its own happened since the revision before was shown. */
    private static final Set<D> ONLY_THE_SYSTEM_FOLLOWED = EnumSet.of(D.EXPIRED, D.LEFT_AND_ENDED);
    private static final Set<D> WITH_AN_ASK_LEFT = EnumSet.of(D.LEFT_ON_CANCELLED, D.LEFT_ON_REVOKED);

    private enum Actor {
        OWNER, ADMINISTRATOR, OTHER_ACCOUNT, SYSTEM
    }

    /** The condition of the account of the request when the action comes. */
    private enum Condition {
        FOLLOWS_GRANTS, DISABLED, ROOT_ADMIN, PROJECT, REMOVED;

        /** a disabled account keeps its grants */
        boolean followsGrants() {
            return this == FOLLOWS_GRANTS || this == DISABLED;
        }
    }

    private enum Action {
        ASK, WITHDRAW, CANCEL, APPROVE, REJECT, REVOKE, APPROVE_ASK, REJECT_ASK, AMEND, EXPIRY_CHECK, ACCOUNT_REMOVED
    }

    /** What an action on an ask names: the one that waits, one that has ended, or an entry of the journal that is no ask. */
    private enum Target {
        WAITING, ENDED, NO_ASK
    }

    /** The revision sent: the one shown, the one before or after it, or none. */
    private enum Seen {
        SHOWN, EARLIER, NEXT, NONE
    }

    private enum InForce {
        AS_BEFORE, AS_GRANTED, AS_ASKED, AS_CHANGED, NOTHING
    }

    private static final Set<Action> ON_AN_ASK = EnumSet.of(Action.WITHDRAW, Action.APPROVE_ASK, Action.REJECT_ASK);
    private static final Set<Action> WITH_A_REVISION = EnumSet.of(Action.ASK, Action.APPROVE_ASK, Action.REJECT_ASK, Action.REVOKE, Action.AMEND);
    private static final Set<Action> MAY_LEAVE_OUT_THE_REVISION = EnumSet.of(Action.ASK, Action.REVOKE);
    private static final Set<Action> OF_THE_SYSTEM = EnumSet.of(Action.EXPIRY_CHECK, Action.ACCOUNT_REMOVED);

    private static final String ACCOUNT_MAIL = "[SNUCSE Cloud] ";

    /** One cell of the table: who may do what to a request in which state, and what comes of it. */
    private static final class Cell {
        final Set<D> states;
        final boolean waits;
        final Actor actor;
        final Action action;
        ResourceLimitRequestVO.State state;
        ResourceLimitRequestChangeVO.State waitingAsk;
        ResourceLimitRequestChangeVO.Kind entry;
        InForce inForce = InForce.AS_BEFORE;
        String event;
        String mail;

        Cell(Set<D> states, boolean waits, Actor actor, Action action) {
            this.states = states;
            this.waits = waits;
            this.actor = actor;
            this.action = action;
        }

        /** the request's state after; without it the request's row stays as it is */
        Cell to(ResourceLimitRequestVO.State state, InForce inForce) {
            this.state = state;
            this.inForce = inForce;
            return this;
        }

        /** the state in which the ask that waited ends; without it, it still waits */
        Cell ends(ResourceLimitRequestChangeVO.State waitingAsk) {
            this.waitingAsk = waitingAsk;
            return this;
        }

        Cell writes(ResourceLimitRequestChangeVO.Kind entry) {
            this.entry = entry;
            return this;
        }

        Cell event(String event) {
            this.event = event;
            return this;
        }

        Cell mails(String subject) {
            this.mail = subject;
            return this;
        }

        @Override
        public String toString() {
            return states + (waits ? " / waits " : " ") + actor + " " + action;
        }
    }

    private static final boolean WAITS = true;
    private static final boolean NO_ASK_WAITS = false;
    private static final Set<D> CLOSED = EnumSet.of(D.REJECTED, D.EXPIRED, D.EXPIRED_THEN_ASKED, D.REVOKED, D.LEFT_ON_REVOKED);
    private static final Set<D> APPROVED = EnumSet.of(D.APPROVED, D.REVIVED);
    private static final Set<D> CANCELLED = EnumSet.of(D.WITHDRAWN, D.GIVEN_BACK, D.LEFT_ON_CANCELLED, D.LEFT_AND_ENDED);

    private static Cell cell(D state, boolean waits, Actor actor, Action action) {
        return new Cell(EnumSet.of(state), waits, actor, action);
    }

    private static Cell cell(Set<D> states, boolean waits, Actor actor, Action action) {
        return new Cell(states, waits, actor, action);
    }

    private static List<Cell> table() {
        List<Cell> cells = new ArrayList<>();
        // Pending
        for (Actor withdrawing : Arrays.asList(Actor.OWNER, Actor.ADMINISTRATOR)) {
            cells.add(cell(D.PENDING, NO_ASK_WAITS, withdrawing, Action.CANCEL).to(ResourceLimitRequestVO.State.Cancelled, InForce.NOTHING)
                    .writes(ResourceLimitRequestChangeVO.Kind.Cancel).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CANCEL));
        }
        cells.add(cell(D.PENDING, NO_ASK_WAITS, Actor.ADMINISTRATOR, Action.APPROVE).to(ResourceLimitRequestVO.State.Approved, InForce.AS_GRANTED)
                .writes(ResourceLimitRequestChangeVO.Kind.Approve).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_APPROVE).mails(ACCOUNT_MAIL + "쿼터 신청이 승인"));
        cells.add(cell(D.PENDING, NO_ASK_WAITS, Actor.ADMINISTRATOR, Action.REJECT).to(ResourceLimitRequestVO.State.Rejected, InForce.NOTHING)
                .writes(ResourceLimitRequestChangeVO.Kind.Reject).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_REJECT).mails(ACCOUNT_MAIL + "쿼터 신청이 거부되었습니다"));
        cells.add(cell(D.PENDING, NO_ASK_WAITS, Actor.SYSTEM, Action.ACCOUNT_REMOVED).to(ResourceLimitRequestVO.State.Cancelled, InForce.NOTHING)
                .writes(ResourceLimitRequestChangeVO.Kind.Remove));
        // Approved, whether or not an ask waits
        for (boolean waits : new boolean[] {NO_ASK_WAITS, WAITS}) {
            cells.add(cell(APPROVED, waits, Actor.OWNER, Action.CANCEL).to(ResourceLimitRequestVO.State.Cancelled, InForce.NOTHING)
                    .ends(waits ? ResourceLimitRequestChangeVO.State.Cancelled : null).writes(ResourceLimitRequestChangeVO.Kind.GiveBack)
                    .event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CANCEL));
            cells.add(cell(APPROVED, waits, Actor.ADMINISTRATOR, Action.REVOKE).to(ResourceLimitRequestVO.State.Revoked, InForce.NOTHING)
                    .ends(waits ? ResourceLimitRequestChangeVO.State.Cancelled : null).writes(ResourceLimitRequestChangeVO.Kind.Revoke).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_REVOKE).mails(ACCOUNT_MAIL + "쿼터가 회수"));
            cells.add(cell(APPROVED, waits, Actor.SYSTEM, Action.ACCOUNT_REMOVED).to(ResourceLimitRequestVO.State.Cancelled, InForce.NOTHING)
                    .ends(waits ? ResourceLimitRequestChangeVO.State.Cancelled : null).writes(ResourceLimitRequestChangeVO.Kind.Remove));
        }
        // the asks: of an approved request and of a closed one
        for (Set<D> decided : Arrays.asList(APPROVED, CLOSED)) {
            for (boolean waits : new boolean[] {NO_ASK_WAITS, WAITS}) {
                cells.add(cell(decided, waits, Actor.OWNER, Action.ASK).ends(waits ? ResourceLimitRequestChangeVO.State.Cancelled : null)
                        .writes(ResourceLimitRequestChangeVO.Kind.Ask).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_CREATE));
            }
            cells.add(cell(decided, WAITS, Actor.OWNER, Action.WITHDRAW).ends(ResourceLimitRequestChangeVO.State.Cancelled)
                    .event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_CANCEL));
            cells.add(cell(decided, WAITS, Actor.ADMINISTRATOR, Action.APPROVE_ASK).to(ResourceLimitRequestVO.State.Approved, InForce.AS_ASKED)
                    .ends(ResourceLimitRequestChangeVO.State.Approved).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_APPROVE)
                    .mails(ACCOUNT_MAIL + "쿼터 변경 신청이 승인되었습니다"));
            cells.add(cell(decided, WAITS, Actor.ADMINISTRATOR, Action.REJECT_ASK).ends(ResourceLimitRequestChangeVO.State.Rejected)
                    .event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_CHANGE_REJECT).mails(ACCOUNT_MAIL + "쿼터 변경 신청이 거부되었습니다"));
        }
        // the direct change, of every decided request for which no ask waits
        for (Set<D> decided : Arrays.asList(APPROVED, CLOSED, CANCELLED)) {
            cells.add(cell(decided, NO_ASK_WAITS, Actor.ADMINISTRATOR, Action.AMEND).to(ResourceLimitRequestVO.State.Approved, InForce.AS_CHANGED)
                    .writes(ResourceLimitRequestChangeVO.Kind.Direct).event(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_AMEND)
                    .mails(ACCOUNT_MAIL + "쿼터가 변경되었습니다"));
        }
        cells.add(cell(CLOSED, WAITS, Actor.SYSTEM, Action.ACCOUNT_REMOVED).ends(ResourceLimitRequestChangeVO.State.Cancelled));
        return cells;
    }

    private final List<String> mails = new ArrayList<>();

    private ResourceLimitRequestVO request;
    /** another grant of the same account, which each action leaves alone but the removal of the account */
    private ResourceLimitRequestVO other;
    private ResourceLimitRequestChangeVO waiting;
    private ResourceLimitRequestChangeVO ended;
    /** the ask that was left, or null */
    private ResourceLimitRequestChangeVO left;

    private static boolean canHaveEnded(D state, ResourceLimitRequestChangeVO.State ended) {
        if (ended == null) {
            return true;
        }
        // an ask needs a decided request, and an approved ask makes the request approved
        return state != D.PENDING && state != D.WITHDRAWN && (state != D.REJECTED || ended != ResourceLimitRequestChangeVO.State.Approved);
    }

    private static boolean canWait(D state) {
        return (APPROVED.contains(state) || state == D.PAST || CLOSED.contains(state)) && !WITH_AN_ASK_LEFT.contains(state);
    }

    /** Brings a request of the student into the state, with an ask that has ended and one that waits. */
    private void arrange(D state, ResourceLimitRequestChangeVO.State endedAsk, boolean waits) {
        clear();
        mails.clear();
        now = at("2026-11-01T03:00:00Z");
        bring(Condition.FOLLOWS_GRANTS);
        ended = null;
        waiting = null;
        left = null;
        boolean expires = EnumSet.of(D.PAST, D.EXPIRED, D.EXPIRED_THEN_ASKED, D.REVIVED).contains(state);
        String until = expires ? "2026-11-10" : "2026-11-29";
        settings.put("resource.request.smtp.host", "");
        as(STUDENT);
        service.recompute(accounts.get(STUDENT));
        other = service.createRequest(command(new CreateResourceLimitRequestCmd(), "cpu", 4L, "memory", 8192L, "storage", 30L, "gpu", gpus("gtx1080", 1),
                "expiry", "2026-11-29"));
        as(ADMIN);
        service.approveRequest(command(new ApproveResourceLimitRequestCmd(), "id", other.getId()));
        as(STUDENT);
        request = service.createRequest(command(new CreateResourceLimitRequestCmd(), "cpu", 16L, "memory", 32768L, "storage", 200L, "gpu",
                gpus("a100-40g", 2), "expiry", until, "reason", "thesis experiments"));
        if (state == D.WITHDRAWN) {
            service.cancelRequest(request.getId());
        } else if (state == D.REJECTED) {
            as(ADMIN);
            service.rejectRequest(request.getId(), "first no");
        } else if (state != D.PENDING) {
            as(ADMIN);
            service.approveRequest(command(new ApproveResourceLimitRequestCmd(), "id", request.getId(), "cpu", 8L, "comment", "first yes"));
        }
        if (endedAsk != null) {
            as(STUDENT);
            ended = service.createChange(change(12L, 16384L, 150L, "a100-40g", 1, until));
            as(ADMIN);
            if (endedAsk == ResourceLimitRequestChangeVO.State.Approved) {
                service.approveChange(command(new ApproveResourceLimitRequestChangeCmd(), "id", ended.getId(), "revision", revision(request)));
            } else if (endedAsk == ResourceLimitRequestChangeVO.State.Rejected) {
                service.rejectChange(ended.getId(), revision(request), "no change");
            } else {
                as(STUDENT);
                service.cancelChange(ended.getId());
            }
        }
        if (state == D.REVOKED) {
            as(ADMIN);
            service.revokeRequest(request.getId(), null, "the term ended");
        } else if (state == D.GIVEN_BACK) {
            as(STUDENT);
            service.cancelRequest(request.getId());
        }
        if (WITH_AN_ASK_LEFT.contains(state) || state == D.LEFT_AND_ENDED) {
            as(STUDENT);
            left = service.createChange(change(20L, 65536L, 300L, "a6000", 1, ASK_EXPIRY));
            now = new Date(now.getTime() + 5000);
            closedElsewhere(request, stateOf(state), now);
            service.recompute(accounts.get(STUDENT));
            if (state == D.LEFT_AND_ENDED) {
                service.sweep();
            }
        }
        boolean askedAfterTheExpiry = state == D.EXPIRED_THEN_ASKED || state == D.REVIVED;
        if (waits && !askedAfterTheExpiry) {
            askToWait();
        }
        if (expires) {
            now = at("2026-11-11T03:00:00Z");
            if (state != D.PAST) {
                service.sweep();
            }
        }
        if (state == D.REVIVED) {
            as(ADMIN);
            service.amendRequest(command(new AmendResourceLimitRequestCmd(), "id", request.getId(), "revision", revision(request), "expiry", "2026-11-29", "comment",
                    "once more"));
        }
        if (waits && askedAfterTheExpiry) {
            askToWait();
        }
        assertEquals(stateOf(state), request.getState());
        assertEquals(endedAsk, ended == null ? null : ended.getState());
        assertEquals(WITH_AN_ASK_LEFT.contains(state) ? left : waiting, changeDao.findPendingAsk(request.getId()));
        settings.put("resource.request.smtp.host", "127.0.0.1");
    }

    private void askToWait() {
        as(STUDENT);
        waiting = service.createChange(change(20L, 65536L, 300L, "a6000", 1, ASK_EXPIRY));
    }

    private static ResourceLimitRequestVO.State stateOf(D state) {
        switch (state) {
            case PENDING:
                return ResourceLimitRequestVO.State.Pending;
            case APPROVED:
            case PAST:
            case REVIVED:
                return ResourceLimitRequestVO.State.Approved;
            case REJECTED:
                return ResourceLimitRequestVO.State.Rejected;
            case EXPIRED:
            case EXPIRED_THEN_ASKED:
                return ResourceLimitRequestVO.State.Expired;
            case REVOKED:
            case LEFT_ON_REVOKED:
                return ResourceLimitRequestVO.State.Revoked;
            default:
                return ResourceLimitRequestVO.State.Cancelled;
        }
    }

    private void bring(Condition condition) {
        AccountVO requester = accounts.get(STUDENT);
        requester.setType(condition == Condition.ROOT_ADMIN ? Account.Type.ADMIN : condition == Condition.PROJECT ? Account.Type.PROJECT : Account.Type.NORMAL);
        requester.setState(condition == Condition.DISABLED ? Account.State.DISABLED : Account.State.ENABLED);
        ReflectionTestUtils.setField(requester, "removed", condition == Condition.REMOVED ? now : null);
        if (condition == Condition.REMOVED) {
            removedAccounts.add(STUDENT);
        }
    }

    /** A command as the API fills it, of its parameters by name; a GPU count map becomes the parameter's entries. */
    private static <T> T command(T command, Object... parameters) {
        for (int i = 0; i < parameters.length; i += 2) {
            Object value = parameters[i + 1];
            if ("gpu".equals(parameters[i])) {
                Map<String, Map<String, String>> entries = new TreeMap<>();
                ((Map<?, ?>)value).forEach((type, count) -> entries.put(String.valueOf(entries.size()), Map.of("type", type.toString(), "count", count.toString())));
                value = entries;
            }
            ReflectionTestUtils.setField(command, (String)parameters[i], value);
        }
        return command;
    }

    private CreateResourceLimitRequestChangeCmd change(long cpu, long memory, long storage, String gpuType, long gpus, String expiry) {
        return command(new CreateResourceLimitRequestChangeCmd(), "id", request.getId(), "cpu", cpu, "memory", memory, "storage", storage, "gpu",
                gpus(gpuType, gpus), "expiry", expiry, "reason", "a larger model");
    }

    private void become(Actor actor) {
        switch (actor) {
            case OWNER:
                as(STUDENT);
                break;
            case ADMINISTRATOR:
                as(MEMBER);
                break;
            case OTHER_ACCOUNT:
                as(CLASSMATE);
                break;
            default:
                as(SYSTEM);
        }
    }

    private void act(Action action, Long target, Long revision) {
        switch (action) {
            case ASK:
                service.createChange(command(change(24L, 8192L, 50L, "gtx1080", 1, ASK_EXPIRY), "revision", revision));
                break;
            case WITHDRAW:
                service.cancelChange(target);
                break;
            case CANCEL:
                service.cancelRequest(request.getId());
                break;
            case APPROVE:
                service.approveRequest(command(new ApproveResourceLimitRequestCmd(), "id", request.getId(), "cpu", 6L, "comment", "decided"));
                break;
            case REJECT:
                service.rejectRequest(request.getId(), "decided");
                break;
            case REVOKE:
                service.revokeRequest(request.getId(), revision, "decided");
                break;
            case APPROVE_ASK:
                service.approveChange(command(new ApproveResourceLimitRequestChangeCmd(), "id", target, "revision", revision, "cpu", 18L, "comment", "decided"));
                break;
            case REJECT_ASK:
                service.rejectChange(target, revision, "decided");
                break;
            case AMEND:
                service.amendRequest(command(new AmendResourceLimitRequestCmd(), "id", request.getId(), "revision", revision, "cpu", 28L, "memory", 12288L, "storage",
                        70L, "gpu", gpus("a100-80g", 1), "expiry", ASK_EXPIRY, "comment", "decided"));
                break;
            case EXPIRY_CHECK:
                service.sweep();
                break;
            case ACCOUNT_REMOVED:
                bring(Condition.REMOVED);
                service.onAccountRemoved(STUDENT);
                break;
            default:
                fail("no such action: " + action);
        }
    }

    /** Whether the one who acts may take the action on a request of the account at all, whatever the state of the request. */
    private static boolean mayAct(Actor actor, Action action, Condition condition, Target target) {
        if (OF_THE_SYSTEM.contains(action)) {
            return action == Action.ACCOUNT_REMOVED || condition == Condition.REMOVED || condition.followsGrants();
        }
        if (condition == Condition.REMOVED || target == Target.NO_ASK) {
            return false;
        }
        switch (action) {
            case ASK:
                return actor == Actor.OWNER && condition.followsGrants();
            case WITHDRAW:
                return actor == Actor.OWNER;
            case CANCEL:
                return actor == Actor.OWNER || actor == Actor.ADMINISTRATOR;
            case REJECT:
            case REVOKE:
            case REJECT_ASK:
                return actor == Actor.ADMINISTRATOR;
            default:
                return actor == Actor.ADMINISTRATOR && condition.followsGrants();
        }
    }

    private Cell cellOf(List<Cell> table, D state, boolean waits, Actor actor, Action action) {
        List<Cell> found = table.stream().filter(c -> c.states.contains(state) && c.waits == waits && c.actor == actor && c.action == action)
                .collect(Collectors.toList());
        assertTrue("one cell per case: " + found, found.size() <= 1);
        return found.isEmpty() ? null : found.get(0);
    }

    private static <T> List<T> orNone(boolean applies, T[] values) {
        return applies ? Arrays.asList(values) : Collections.singletonList(null);
    }

    private static List<Actor> actorsOf(Action action) {
        return OF_THE_SYSTEM.contains(action) ? Collections.singletonList(Actor.SYSTEM) : Arrays.asList(Actor.OWNER, Actor.ADMINISTRATOR, Actor.OTHER_ACCOUNT);
    }

    private static List<Seen> seenOf(Action action) {
        return orNone(WITH_A_REVISION.contains(action), Seen.values());
    }

    private Long targetOf(Target target) {
        if (target == null) {
            return null;
        }
        switch (target) {
            case WAITING:
                return waiting == null ? null : waiting.getId();
            case ENDED:
                return ended == null ? null : ended.getId();
            default:
                return journalOf(request.getId()).stream().filter(c -> c.getKind() != ResourceLimitRequestChangeVO.Kind.Ask)
                        .map(ResourceLimitRequestChangeVO::getId).findFirst().orElse(null);
        }
    }

    private static Long revisionOf(Seen seen, long shown) {
        if (seen == null || seen == Seen.NONE) {
            return null;
        }
        return seen == Seen.SHOWN ? shown : seen == Seen.NEXT ? shown + 1 : shown - 1;
    }

    @Test
    public void everyCombinationDoesWhatTheTableSaysOrIsRefused() {
        settings.put("resource.request.smtp.sender", "cloud@example.org");
        SMTPMailSender sender = mock(SMTPMailSender.class);
        doAnswer(i -> {
            mails.add(((SMTPMailProperties)i.getArgument(0)).getSubject());
            return null;
        }).when(sender).sendMail(any());
        doReturn(sender).when(service).mailSender();
        // the walk calls the accounts, users and GPU sizes millions of times: they are plain objects, and the doubles forget their calls
        accounts.clear();
        for (long id : new long[] {SYSTEM, ADMIN, STUDENT, CLASSMATE, MEMBER}) {
            AccountVO account = new AccountVO("account" + id, DOMAIN, null, id == STUDENT || id == CLASSMATE ? Account.Type.NORMAL : Account.Type.ADMIN, "uuid" + id);
            account.setId(id);
            account.setState(Account.State.ENABLED);
            accounts.put(id, account);
            UserVO user = new UserVO(id, "user" + id, null, "First", "Last", "user" + id + "@example.org", null, "user-uuid" + id, User.Source.UNKNOWN);
            user.setState(Account.State.ENABLED);
            doReturn(Collections.singletonList(user)).when(userDao).listByAccount(id);
        }
        Map<String, ResourceLimitRequestServiceImpl.GpuUnit> units = service.gpuUnits();
        doReturn(units).when(service).gpuUnits();
        doReturn(new UserVO(User.UID_SYSTEM)).when(accountManager).getSystemUser();
        doReturn(accounts.get(SYSTEM)).when(accountManager).getSystemAccount();
        List<Object> doubles = new ArrayList<>(Arrays.<Object>asList(service, requestDao, changeDao, accountManager, accountDao, domainDao, userDao, resourceLimitService,
                resourceLimitDao, serviceOfferingDao, configurationDao, configDepot, sender));
        doubles.addAll(oneGpuOfferings);
        doubles.addAll(offeringsWithoutGpu);
        List<Cell> table = table();
        Map<Cell, Integer> reached = new IdentityHashMap<>();
        Set<Action> acted = new HashSet<>();
        int walked = 0;
        int refused = 0;
        for (D state : D.values()) {
            for (ResourceLimitRequestChangeVO.State endedAsk : Arrays.asList(null, ResourceLimitRequestChangeVO.State.Approved,
                    ResourceLimitRequestChangeVO.State.Rejected, ResourceLimitRequestChangeVO.State.Cancelled)) {
                for (boolean waits : new boolean[] {NO_ASK_WAITS, WAITS}) {
                    if (!canHaveEnded(state, endedAsk) || waits && !canWait(state) || !waits && state == D.EXPIRED_THEN_ASKED) {
                        continue;
                    }
                    for (Action action : Action.values()) {
                        for (Actor actor : actorsOf(action)) {
                            for (Condition condition : Condition.values()) {
                                for (Target target : orNone(ON_AN_ASK.contains(action), Target.values())) {
                                    for (Seen seen : seenOf(action)) {
                                        if (target == Target.WAITING && !waits || target == Target.ENDED && endedAsk == null
                                                || target == Target.NO_ASK && state == D.PENDING) {
                                            continue;
                                        }
                                        arrange(state, endedAsk, waits);
                                        Long named = targetOf(target);
                                        assertEquals(target == null, named == null);
                                        String combination = state + (endedAsk == null ? "" : ", an ask ended " + endedAsk) + (waits ? ", an ask waits" : "")
                                                + "; " + actor + " of a " + condition + " account: " + action + (target == null ? "" : " of " + target)
                                                + (seen == null ? "" : " at revision " + seen);
                                        Cell cell = walk(table, combination, state, waits, action, actor, condition, target, named, seen);
                                        walked++;
                                        Mockito.clearInvocations(doubles.toArray());
                                        acted.add(action);
                                        if (cell == null) {
                                            refused++;
                                        } else {
                                            reached.merge(cell, 1, Integer::sum);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        for (Cell cell : table) {
            assertTrue("the walk reaches " + cell, reached.containsKey(cell));
        }
        assertEquals(EnumSet.allOf(Action.class), acted);
        System.out.printf("resource limit request table: %d cells, %d combinations, %d of them refused or without effect%n", table.size(), walked, refused);
    }

    /** @return the cell the combination falls in, or null when it is refused or nothing comes of it */
    private Cell walk(List<Cell> table, String combination, D state, boolean waits, Action action, Actor actor, Condition condition, Target target, Long named,
            Seen seen) {
        boolean mayAct = mayAct(actor, action, condition, target);
        // the expiry check closes what a removed account has open, as the removal would have
        boolean removal = action == Action.ACCOUNT_REMOVED || action == Action.EXPIRY_CHECK && condition == Condition.REMOVED;
        // the lock of an action finds a grant past its expiry and expires it before the action is looked at
        boolean expires = state == D.PAST && mayAct;
        D applied = expires ? D.EXPIRED : state;
        // and an ask that was left, which the expiry check ends for any account
        boolean endsWhatWasLeft = WITH_AN_ASK_LEFT.contains(state) && (mayAct || action == Action.EXPIRY_CHECK);
        boolean first = expires || endsWhatWasLeft;
        boolean seenAsItIs = seen == null || seen == Seen.SHOWN || seen == Seen.NEXT && first || seen == Seen.EARLIER && ONLY_THE_SYSTEM_FOLLOWED.contains(state)
                || seen == Seen.NONE && MAY_LEAVE_OUT_THE_REVISION.contains(action);
        Cell cell = mayAct && seenAsItIs && (target == null || target == Target.WAITING) ? cellOf(table, applied, waits, actor,
                removal ? Action.ACCOUNT_REMOVED : action) : null;
        if (expires && action == Action.EXPIRY_CHECK && !removal) {
            assertNull(cell);
        }

        Map<String, Object> shown = columns(request);
        Map<String, Object> row = expires ? with(shown, "state", ResourceLimitRequestVO.State.Expired) : shown;
        Map<Long, Map<String, Object>> journal = journalColumns();
        Map<String, Long> limitsBefore = limitsOfTheRequester();
        long writesBefore = writesOfTheRequester();
        int eventsBefore = events.size();
        int storesBefore = stores;
        mails.clear();
        long shownRevision = revision(request);
        Map<String, Object> otherRow = columns(other);
        Long revision = revisionOf(seen, shownRevision);
        bring(condition);
        become(actor);

        RuntimeException refusal = null;
        try {
            act(action, named, revision);
        } catch (CloudRuntimeException e) {
            refusal = e;
        }

        if (cell == null && !OF_THE_SYSTEM.contains(action)) {
            assertNotNull(combination + ": is refused", refusal);
        } else {
            assertNull(combination + ": is done, not refused: " + refusal, refusal);
        }
        List<ResourceLimitRequestChangeVO> added = journalOf(request.getId()).stream().filter(c -> !journal.containsKey(c.getId())).collect(Collectors.toList());
        List<ResourceLimitRequestChangeVO.Kind> entries = new ArrayList<>();
        List<String> expectedEvents = new ArrayList<>();
        if (expires) {
            entries.add(ResourceLimitRequestChangeVO.Kind.Expire);
            expectedEvents.add(EventTypes.EVENT_RESOURCE_LIMIT_REQUEST_EXPIRE + " " + STUDENT + " by " + User.UID_SYSTEM);
        }
        if (cell != null && cell.entry != null) {
            entries.add(cell.entry);
        }
        if (cell != null && cell.event != null) {
            expectedEvents.add(cell.event + " " + STUDENT + " by " + (actor == Actor.OWNER ? STUDENT * 10 : MEMBER * 10));
        }
        assertEquals(combination + ": journal", entries, added.stream().map(ResourceLimitRequestChangeVO::getKind).collect(Collectors.toList()));
        assertEquals(combination + ": events", expectedEvents, events.subList(eventsBefore, events.size()).stream().map(e -> e.substring(0, e.indexOf(':')))
                .collect(Collectors.toList()));
        assertEquals(combination + ": mails " + mails, cell == null || cell.mail == null ? 0 : 1, mails.size());
        if (!mails.isEmpty()) {
            assertTrue(combination + ": " + mails, mails.get(0).startsWith(cell.mail));
        }
        if (cell == null && !first) {
            assertEquals(combination + ": a refusal writes nothing, not even to undo it", storesBefore + (removal ? 2 : 0), stores);
            assertEquals(combination + ": limits", writesBefore, writesOfTheRequester());
        }

        assertEquals(combination + ": the other grant", removal ? with(otherRow, "state", ResourceLimitRequestVO.State.Cancelled) : otherRow, columns(other));

        Map<String, Object> after = columns(request);
        if (cell == null || cell.state == null) {
            assertEquals(combination + ": the request", row, after);
        } else {
            assertEquals(combination, cell.state, request.getState());
        }
        ResourceLimitRequestChangeVO.State endedAs = cell == null ? null : cell.waitingAsk;
        for (Map.Entry<Long, Map<String, Object>> entry : journal.entrySet()) {
            if (endsWhatWasLeft && entry.getKey() == left.getId()) {
                assertEquals(combination + ": what was left ends", ResourceLimitRequestChangeVO.State.Cancelled, left.getState());
                assertNull(combination + ": by the system", left.getDeciderId());
                assertEquals(now, left.getDecidedAt());
                assertEquals(combination + ": before anything else", Long.valueOf(shownRevision + 1), left.getEndedSeq());
                assertSnapshots(left, shown, shown);
            } else if (endedAs == null || waiting == null || entry.getKey() != waiting.getId()) {
                assertEquals(combination + ": an entry of the journal stays as it is", entry.getValue(), columns(changes.get(entry.getKey())));
            }
        }
        if (endedAs != null) {
            assertEquals(combination + ": the ask that waited", endedAs, waiting.getState());
            assertEquals(combination + ": when", now, waiting.getDecidedAt());
            assertEquals(combination + ": the ask ends after an expiry that was found and before anything else", Long.valueOf(shownRevision + (expires ? 2 : 1)),
                    waiting.getEndedSeq());
            assertEquals(combination + ": who ended the ask", actor == Actor.SYSTEM ? null : actor == Actor.OWNER ? STUDENT * 10 : (Long)(MEMBER * 10),
                    waiting.getDeciderId());
            // only an approved ask touches the request
            assertSnapshots(waiting, row, endedAs == ResourceLimitRequestChangeVO.State.Approved ? after : row);
        }
        for (ResourceLimitRequestChangeVO entry : added) {
            assertAdded(combination, entry, actor, shown, row, after);
            assertEquals(combination + ": one time for all", now, entry.getCreated());
            assertEquals(combination + ": the expiry first, what was done last", entry.getKind() == ResourceLimitRequestChangeVO.Kind.Expire ? shownRevision + 1
                    : shownRevision + 1 + (first ? 1 : 0) + (endedAs == null ? 0 : 1), entry.getSeq());
        }
        assertDecision(combination, cell, action, row, after);
        assertInForce(combination, cell, expires, condition, limitsBefore);
        return cell;
    }

    private void assertAdded(String combination, ResourceLimitRequestChangeVO entry, Actor actor, Map<String, Object> shown, Map<String, Object> row,
            Map<String, Object> after) {
        Long user = actor == Actor.OWNER ? STUDENT * 10 : MEMBER * 10;
        if (entry.getKind() == ResourceLimitRequestChangeVO.Kind.Ask) {
            assertEquals(combination, ResourceLimitRequestChangeVO.State.Pending, entry.getState());
            assertEquals(combination, user, entry.getActorId());
            assertEquals(Long.valueOf(24L), entry.getAskedCpu());
            assertNull("an ask has no before until it ends", entry.getBeforeState());
        } else if (entry.getKind() == ResourceLimitRequestChangeVO.Kind.Expire) {
            assertNull(combination, entry.getActorId());
            assertSnapshots(entry, shown, row);
        } else {
            assertEquals(combination, actor == Actor.SYSTEM ? null : user, entry.getActorId());
            assertEquals(combination, entry.getKind() == ResourceLimitRequestChangeVO.Kind.Direct ? ResourceLimitRequestChangeVO.State.Approved
                    : ResourceLimitRequestChangeVO.State.Recorded, entry.getState());
            assertSnapshots(entry, row, after);
        }
    }

    /** A decision names who made it, when and why; whatever else happens keeps the decision before it. */
    private void assertDecision(String combination, Cell cell, Action action, Map<String, Object> row, Map<String, Object> after) {
        boolean decides = cell != null && cell.state != null && cell.actor == Actor.ADMINISTRATOR && action != Action.CANCEL;
        assertEquals(combination + ": decider", decides ? (Object)(MEMBER * 10) : row.get("approver_id"), after.get("approver_id"));
        assertEquals(combination + ": decided at", decides ? (Object)now : row.get("decided_at"), after.get("decided_at"));
        assertEquals(combination + ": comment", decides ? (Object)"decided" : row.get("comment"), after.get("comment"));
        boolean asked = action == Action.APPROVE_ASK && cell != null;
        assertEquals(combination + ": what was asked", asked ? 20L : row.get("cpu"), after.get("cpu"));
        assertEquals(combination + ": why", asked ? "a larger model" : row.get("reason"), after.get("reason"));
        assertEquals(combination + ": until when", asked ? at("2026-11-30T14:59:59Z") : row.get("requested_expiry"), after.get("requested_expiry"));
    }

    private void assertInForce(String combination, Cell cell, boolean expires, Condition condition, Map<String, Long> limitsBefore) {
        InForce inForce = cell == null || cell.inForce == InForce.AS_BEFORE ? null : cell.inForce;
        if (!condition.followsGrants() || removedAccounts.contains(STUDENT) || inForce == null && !expires) {
            assertEquals(combination + ": the limits", limitsBefore, limitsOfTheRequester());
            return;
        }
        // without this request the other grant remains, and is smaller than what this one grants
        Map<String, Long> expected = new TreeMap<>();
        expected.put("cpu", 4L);
        expected.put("memory", 8192L);
        expected.put("storage", 30L);
        Map<String, Long> gpus = new TreeMap<>();
        Date expiry = null;
        if (inForce == InForce.AS_GRANTED) {
            expected.put("cpu", 6L);
            expected.put("memory", 32768L);
            expected.put("storage", 200L);
            gpus.put("a100-40g", 2L);
            expiry = request.getRequestedExpiry();
        } else if (inForce == InForce.AS_ASKED) {
            expected.put("cpu", 18L);
            expected.put("memory", 65536L);
            expected.put("storage", 300L);
            gpus.put("a6000", 1L);
            expiry = at("2026-11-30T14:59:59Z");
        } else if (inForce == InForce.AS_CHANGED) {
            expected.put("cpu", 28L);
            expected.put("memory", 12288L);
            expected.put("storage", 70L);
            gpus.put("a100-80g", 1L);
            expiry = at("2026-11-30T14:59:59Z");
        }
        if (expiry != null) {
            assertEquals(combination, expected.get("cpu"), request.getApprovedCpu());
            assertEquals(combination, expected.get("memory"), request.getApprovedMemoryMib());
            assertEquals(combination, expected.get("storage"), request.getApprovedStorageGib());
            assertEquals(combination, gpus, request.getApprovedGpus());
            assertEquals(combination, expiry, request.getApprovedExpiry());
        }
        assertEquals(combination + ": vCPU limit", expected.get("cpu").longValue(), limit(ResourceType.cpu, "cpu"));
        assertEquals(combination + ": memory limit", expected.get("memory").longValue(), limit(ResourceType.memory, "cpu"));
        assertEquals(combination + ": storage limit", expected.get("storage") * GIB, limit(ResourceType.primary_storage, null));
        gpus.put("gtx1080", 1L);
        for (String type : TAGS) {
            if (!"cpu".equals(type)) {
                assertEquals(combination + ": limit of " + type, gpus.getOrDefault(type, 0L).longValue(), limit(ResourceType.gpu, type));
            }
        }
    }

    private static Map<String, Object> with(Map<String, Object> row, String column, Object value) {
        Map<String, Object> changed = new TreeMap<>(row);
        changed.put(column, value);
        return changed;
    }

    /** The expiry check writes the limits of every account; only those of the request's account matter here. */
    private Map<String, Long> limitsOfTheRequester() {
        Map<String, Long> own = new TreeMap<>();
        limits.forEach((key, value) -> {
            if (key.startsWith(STUDENT + ":")) {
                own.put(key, value);
            }
        });
        return own;
    }

    private long writesOfTheRequester() {
        return writes.stream().filter(w -> w.startsWith(STUDENT + ":")).count();
    }

    private Map<Long, Map<String, Object>> journalColumns() {
        Map<Long, Map<String, Object>> columns = new TreeMap<>();
        changes.forEach((id, change) -> columns.put(id, columns(change)));
        return columns;
    }
}
