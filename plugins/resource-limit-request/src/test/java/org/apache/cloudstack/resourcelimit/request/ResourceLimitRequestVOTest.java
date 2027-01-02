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
import static org.junit.Assert.assertTrue;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.apache.cloudstack.resourcelimit.request.dao.ResourceLimitRequestDaoImpl;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.domain.dao.DomainDaoImpl;
import com.cloud.utils.Ternary;
import com.cloud.utils.db.Attribute;
import com.cloud.utils.db.GenericDaoBase;
import com.cloud.utils.db.SearchCriteria;

/**
 * A decision on a request reaches the database only as changes the DAO recorded on an entity it produced, and the
 * DAO records only setter calls.
 */
public class ResourceLimitRequestVOTest {

    /** @return the columns an update of the entity writes, with their values */
    private static Map<String, Object> changes(ResourceLimitRequestVO entity) {
        Map<String, Object> changed = new TreeMap<>();
        for (Ternary<Attribute, Boolean, Object> change : GenericDaoBase.getUpdateBuilder(entity).getChanges()) {
            changed.put(change.first().getColumnName(), change.third());
        }
        return changed;
    }

    @Test
    public void anApprovalWritesTheGrantAndTheDecision() {
        ResourceLimitRequestVO request = new ResourceLimitRequestDaoImpl().createForUpdate(7L);
        Date expiry = new Date(1_800_000_000_000L);
        Date decided = new Date(1_790_000_000_000L);
        request.approve(4, 8192, 50, Map.of("a6000", 1L), expiry);
        request.decide(2L, decided, "ok");

        Map<String, Object> changed = changes(request);
        assertEquals(Set.of("state", "approved_cpu", "approved_memory_mib", "approved_storage_gib", "approved_gpus", "approved_expiry",
                "approver_id", "decided_at", "comment"), changed.keySet());
        assertEquals(ResourceLimitRequestVO.State.Approved, changed.get("state"));
        assertEquals(4L, changed.get("approved_cpu"));
        assertEquals("{\"a6000\":1}", changed.get("approved_gpus"));
        assertEquals(expiry, changed.get("approved_expiry"));
        assertEquals(2L, changed.get("approver_id"));
        assertEquals(decided, changed.get("decided_at"));
    }

    @Test
    public void aRejectionWritesItsDecider() {
        ResourceLimitRequestVO request = new ResourceLimitRequestDaoImpl().createForUpdate(8L);
        request.setState(ResourceLimitRequestVO.State.Rejected);
        request.decide(2L, new Date(), null);

        Map<String, Object> expected = new HashMap<>();
        expected.put("state", ResourceLimitRequestVO.State.Rejected);
        expected.put("approver_id", 2L);
        expected.put("comment", null);
        Map<String, Object> changed = changes(request);
        assertEquals(Set.of("state", "approver_id", "decided_at", "comment"), changed.keySet());
        changed.remove("decided_at");
        assertEquals(expected, changed);
    }

    @Test
    public void whatWasAskedIsWrittenWithTheChangeThatTakesEffect() {
        ResourceLimitRequestVO request = new ResourceLimitRequestDaoImpl().createForUpdate(9L);
        request.ask(4, 8192, 50, Map.of("a6000", 1L), "a larger model", new Date());
        request.setExpiryWarningDays(null);

        Map<String, Object> changed = changes(request);
        assertEquals(Set.of("cpu", "memory_mib", "storage_gib", "gpus", "reason", "requested_expiry", "expiry_warning_days"), changed.keySet());
        assertEquals("{\"a6000\":1}", changed.get("gpus"));
    }

    @Test
    public void theWaitingSearchKeepsItsConditionTogetherBesideEachFilter() {
        StringBuilder searched = new StringBuilder();
        ResourceLimitRequestDaoImpl dao = new ResourceLimitRequestDaoImpl() {
            @Override
            public List<ResourceLimitRequestVO> listBy(SearchCriteria<ResourceLimitRequestVO> sc) {
                searched.append(sc.getWhereClause().replaceAll("\\s+", " ").trim());
                return List.of();
            }
        };
        ReflectionTestUtils.setField(dao, "domainDao", new DomainDaoImpl());
        dao.init();
        String waits = "\\( resource_limit_request.state = \\? OR resource_limit_request.id IN \\(\\?,\\?\\) ?\\)";

        dao.searchWaiting(null, null, List.of(), null, false, List.of(7L, 8L));
        assertTrue(searched.toString(), searched.toString().matches(waits));
        searched.setLength(0);
        dao.searchWaiting(7L, ResourceLimitRequestVO.State.Approved, List.of(5L), null, false, List.of(7L, 8L));
        assertTrue(searched.toString(), searched.toString().matches("resource_limit_request.id = \\? AND resource_limit_request.state = \\? AND "
                + "resource_limit_request.account_id ?=\\? ?AND " + waits));
        searched.setLength(0);
        dao.searchWaiting(null, null, List.of(), 3L, false, List.of());
        assertTrue(searched.toString(), searched.toString().matches("resource_limit_request.domain_id = \\? AND \\( resource_limit_request.state = \\? ?\\)"));
    }
}
