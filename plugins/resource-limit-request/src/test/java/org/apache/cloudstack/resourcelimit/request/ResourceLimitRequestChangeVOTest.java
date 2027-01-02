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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestChangeDaoImpl;
import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestDaoImpl;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.utils.Ternary;
import com.cloud.utils.db.Attribute;
import com.cloud.utils.db.GenericDaoBase;
import com.cloud.utils.db.SearchCriteria;

public class ResourceLimitRequestChangeVOTest {

    private static final Date NOW = new Date(1_790_000_000_000L);
    private static final Date EXPIRY = new Date(1_800_000_000_000L);

    private static ResourceLimitRequestVO approved() {
        ResourceLimitRequestVO request = new ResourceLimitRequestVO(5L, 3L, 16, 32768, 200, Map.of("a100-40g", 2L), "thesis", EXPIRY);
        request.approve(8, 8192, 50, Map.of("a6000", 1L), EXPIRY);
        request.decide(2L, NOW, "ok");
        return request;
    }

    @Test
    public void anEntryHoldsTheRequestBeforeAndAfter() {
        ResourceLimitRequestVO request = approved();

        ResourceLimitRequestChangeVO change = ResourceLimitRequestChangeVO.of(request, 4, ResourceLimitRequestChangeVO.Kind.Revoke, 9L, NOW);
        request.setState(ResourceLimitRequestVO.State.Revoked);
        request.decide(9L, new Date(), "the term ended");
        change.after(request);

        assertEquals(ResourceLimitRequestChangeVO.State.Recorded, change.getState());
        assertEquals(ResourceLimitRequestVO.State.Approved, change.getBeforeState());
        assertEquals(Long.valueOf(16), change.getBeforeCpu());
        assertEquals(Map.of("a100-40g", 2L), change.getBeforeGpus());
        assertEquals("thesis", change.getBeforeReason());
        assertEquals(EXPIRY, change.getBeforeRequestedExpiry());
        assertEquals(Map.of("a6000", 1L), change.getBeforeApprovedGpus());
        assertEquals(Long.valueOf(2), change.getBeforeApproverId());
        assertEquals("ok", change.getBeforeComment());
        assertEquals(ResourceLimitRequestVO.State.Revoked, change.getAfterState());
        assertEquals(Long.valueOf(8), change.getAfterApprovedCpu());
        assertEquals(4, change.getSeq());
        assertNull("only an Ask ends", change.getEndedSeq());
    }

    @Test
    public void onlyAnAskStartsPendingAndADirectChangeIsApproved() {
        ResourceLimitRequestVO request = approved();
        for (ResourceLimitRequestChangeVO.Kind kind : ResourceLimitRequestChangeVO.Kind.values()) {
            if (kind == ResourceLimitRequestChangeVO.Kind.Ask) {
                assertThrows(IllegalArgumentException.class, () -> ResourceLimitRequestChangeVO.of(request, 4, kind, 9L, NOW));
            } else {
                assertEquals(kind.toString(), kind == ResourceLimitRequestChangeVO.Kind.Direct ? ResourceLimitRequestChangeVO.State.Approved
                        : ResourceLimitRequestChangeVO.State.Recorded, ResourceLimitRequestChangeVO.of(request, 4, kind, 9L, NOW).getState());
            }
        }

        ResourceLimitRequestChangeVO ask = ResourceLimitRequestChangeVO.ask(request, 7, 50L, NOW, 4, 8192, 10, Map.of("a6000", 2L), EXPIRY, "more");

        assertEquals(ResourceLimitRequestChangeVO.Kind.Ask, ask.getKind());
        assertEquals(ResourceLimitRequestChangeVO.State.Pending, ask.getState());
        assertEquals(Long.valueOf(4), ask.getAskedCpu());
        assertEquals(Map.of("a6000", 2L), ask.getAskedGpus());
        assertNull("nothing has happened to the request yet", ask.getBeforeState());
    }

    /** The DAO writes only what the setters of an entity it produced were called with. */
    @Test
    public void theEndOfAnAskWritesEveryColumnOfBeforeAndAfter() {
        ResourceLimitRequestChangeVO ask = new ResourceLimitRequestChangeDaoImpl().createForUpdate(7L);
        ResourceLimitRequestVO request = approved();
        ask.before(request);
        ask.after(request);
        ask.end(9, ResourceLimitRequestChangeVO.State.Rejected, 9L, NOW, "no");

        Map<String, Object> changed = new TreeMap<>();
        for (Ternary<Attribute, Boolean, Object> change : GenericDaoBase.getUpdateBuilder(ask).getChanges()) {
            changed.put(change.first().getColumnName(), change.third());
        }
        Set<String> expected = ResourceLimitRequestTestBase.columns(new ResourceLimitRequestChangeVO()).keySet().stream()
                .filter(c -> c.startsWith("before_") || c.startsWith("after_") || Set.of("state", "decider_id", "decided_at", "ended_seq", "comment").contains(c))
                .collect(Collectors.toSet());
        assertEquals(expected, changed.keySet());
        assertEquals("{\"a6000\":1}", changed.get("before_approved_gpus"));
        assertEquals(ResourceLimitRequestChangeVO.State.Rejected, changed.get("state"));
    }

    @Test
    public void theDaoSearchesTheJournalOfARequestAndTheWaitingAsksOfAnAccount() {
        StringBuilder searched = new StringBuilder();
        ResourceLimitRequestChangeDaoImpl dao = new ResourceLimitRequestChangeDaoImpl() {
            @Override
            public ResourceLimitRequestChangeVO findOneBy(SearchCriteria<ResourceLimitRequestChangeVO> sc) {
                searched.append(sc.getWhereClause());
                return null;
            }

            @Override
            public List<ResourceLimitRequestChangeVO> listBy(SearchCriteria<ResourceLimitRequestChangeVO> sc) {
                searched.append(sc.getWhereClause()).append(" joins ").append(sc.getJoins() == null ? 0 : sc.getJoins().size());
                return null;
            }
        };
        ReflectionTestUtils.setField(dao, "requestDao", new ResourceLimitRequestDaoImpl());
        dao.init();

        dao.findPendingAsk(7L);
        assertTrue(searched.toString(), searched.toString().matches("(?s).*request_id.*kind.*state.*"));
        searched.setLength(0);
        dao.listPendingAsks(List.of(7L, 8L));
        assertTrue(searched.toString(), searched.toString().matches("(?s).*request_id IN \\(\\?,\\?\\).*kind = \\?.*state = \\?.*"));
        searched.setLength(0);
        assertTrue("no requests, no search", dao.listPendingAsks(List.of()).isEmpty() && dao.listLastFinished(List.of()).isEmpty()
                && dao.revisionsOf(List.of()).isEmpty() && searched.length() == 0);
        dao.findByEvent(7L, 3);
        assertTrue(searched.toString(), searched.toString().matches("(?s).*request_id = \\?.*AND +\\( *[a-z_.]*\\.seq = \\?.*OR.*ended_seq = \\? *\\).*"));
        searched.setLength(0);
        dao.listPendingAsks();
        assertTrue(searched.toString(), searched.toString().matches("(?s).*kind = \\?.*state = \\?.*") && !searched.toString().contains("request_id"));
        searched.setLength(0);
        dao.listPendingAsksByAccount(5L);
        assertTrue(searched.toString(), searched.toString().matches("(?s).*kind.*state.*joins 1"));
    }
}
