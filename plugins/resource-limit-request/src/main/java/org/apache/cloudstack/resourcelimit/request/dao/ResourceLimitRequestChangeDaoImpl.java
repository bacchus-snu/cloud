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


package org.apache.cloudstack.resourcelimit.request.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.annotation.PostConstruct;
import javax.inject.Inject;

import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;
import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;

import com.cloud.utils.db.GenericDaoBase;
import com.cloud.utils.db.JoinBuilder;
import com.cloud.utils.db.SearchBuilder;
import com.cloud.utils.db.SearchCriteria;
import com.cloud.utils.db.TransactionLegacy;
import com.cloud.utils.exception.CloudRuntimeException;

public class ResourceLimitRequestChangeDaoImpl extends GenericDaoBase<ResourceLimitRequestChangeVO, Long> implements ResourceLimitRequestChangeDao {

    @Inject
    ResourceLimitRequestDao requestDao;

    private static final String REVISIONS = "SELECT request_id, GREATEST(MAX(seq), COALESCE(MAX(ended_seq), 0)) FROM resource_limit_request_change "
            + "WHERE removed IS NULL AND request_id IN (%s) GROUP BY request_id";
    private static final String LAST_FINISHED = "SELECT c.id FROM resource_limit_request_change c JOIN (SELECT request_id, MAX(COALESCE(ended_seq, seq)) AS last_seq "
            + "FROM resource_limit_request_change WHERE removed IS NULL AND state != 'Pending' AND request_id IN (%s) GROUP BY request_id) l "
            + "ON c.request_id = l.request_id AND COALESCE(c.ended_seq, c.seq) = l.last_seq WHERE c.removed IS NULL AND c.state != 'Pending'";
    private static final String JOURNAL = "SELECT id FROM resource_limit_request_change WHERE removed IS NULL AND request_id = ? "
            + "ORDER BY COALESCE(ended_seq, seq) LIMIT ?, ?";

    private SearchBuilder<ResourceLimitRequestChangeVO> idSearch;
    private SearchBuilder<ResourceLimitRequestChangeVO> eventSearch;
    private SearchBuilder<ResourceLimitRequestChangeVO> requestStateSearch;
    private SearchBuilder<ResourceLimitRequestChangeVO> accountStateSearch;

    @PostConstruct
    public void init() {
        idSearch = createSearchBuilder();
        idSearch.and("ids", idSearch.entity().getId(), SearchCriteria.Op.IN);
        idSearch.done();

        eventSearch = createSearchBuilder();
        eventSearch.and("requestId", eventSearch.entity().getRequestId(), SearchCriteria.Op.EQ);
        eventSearch.and().op("seq", eventSearch.entity().getSeq(), SearchCriteria.Op.EQ);
        eventSearch.or("endedSeq", eventSearch.entity().getEndedSeq(), SearchCriteria.Op.EQ);
        eventSearch.cp();
        eventSearch.done();

        requestStateSearch = createSearchBuilder();
        requestStateSearch.and("requestIds", requestStateSearch.entity().getRequestId(), SearchCriteria.Op.IN);
        requestStateSearch.and("kind", requestStateSearch.entity().getKind(), SearchCriteria.Op.EQ);
        requestStateSearch.and("state", requestStateSearch.entity().getState(), SearchCriteria.Op.EQ);
        requestStateSearch.done();

        SearchBuilder<ResourceLimitRequestVO> accountSearch = requestDao.createSearchBuilder();
        accountSearch.and("accountId", accountSearch.entity().getAccountId(), SearchCriteria.Op.EQ);
        accountStateSearch = createSearchBuilder();
        accountStateSearch.and("kind", accountStateSearch.entity().getKind(), SearchCriteria.Op.EQ);
        accountStateSearch.and("state", accountStateSearch.entity().getState(), SearchCriteria.Op.EQ);
        accountStateSearch.join("accountSearch", accountSearch, accountStateSearch.entity().getRequestId(), accountSearch.entity().getId(),
                JoinBuilder.JoinType.INNER);
        accountStateSearch.done();
    }

    @Override
    public long revisionOf(long requestId) {
        return revisionsOf(Collections.singletonList(requestId)).getOrDefault(requestId, 0L);
    }

    @Override
    public Map<Long, Long> revisionsOf(Collection<Long> requestIds) {
        Map<Long, Long> revisions = new HashMap<>();
        if (!requestIds.isEmpty()) {
            read(String.format(REVISIONS, parameters(requestIds)), requestIds, row -> revisions.put(row.getLong(1), row.getLong(2)));
        }
        return revisions;
    }

    @Override
    public ResourceLimitRequestChangeVO findByEvent(long requestId, long number) {
        SearchCriteria<ResourceLimitRequestChangeVO> sc = eventSearch.create();
        sc.setParameters("requestId", requestId);
        sc.setParameters("seq", number);
        sc.setParameters("endedSeq", number);
        return findOneBy(sc);
    }

    @Override
    public ResourceLimitRequestChangeVO findPendingAsk(long requestId) {
        return findOneBy(pendingAsks(Collections.singletonList(requestId)));
    }

    @Override
    public List<ResourceLimitRequestChangeVO> listPendingAsks(Collection<Long> requestIds) {
        return requestIds.isEmpty() ? new ArrayList<>() : listBy(pendingAsks(requestIds));
    }

    private SearchCriteria<ResourceLimitRequestChangeVO> pendingAsks(Collection<Long> requestIds) {
        SearchCriteria<ResourceLimitRequestChangeVO> sc = requestStateSearch.create();
        sc.setParameters("requestIds", requestIds.toArray());
        sc.setParameters("kind", ResourceLimitRequestChangeVO.Kind.Ask);
        sc.setParameters("state", ResourceLimitRequestChangeVO.State.Pending);
        return sc;
    }

    @Override
    public List<ResourceLimitRequestChangeVO> listLastFinished(Collection<Long> requestIds) {
        List<Long> ids = new ArrayList<>();
        if (!requestIds.isEmpty()) {
            read(String.format(LAST_FINISHED, parameters(requestIds)), requestIds, row -> ids.add(row.getLong(1)));
        }
        return listInOrder(ids);
    }

    @Override
    public List<ResourceLimitRequestChangeVO> listJournal(long requestId, Long offset, Long limit) {
        List<Long> ids = new ArrayList<>();
        read(JOURNAL, Arrays.asList(requestId, offset == null ? 0L : offset, limit == null ? Long.MAX_VALUE : limit), row -> ids.add(row.getLong(1)));
        return listInOrder(ids);
    }

    @Override
    public int countJournal(long requestId) {
        SearchCriteria<ResourceLimitRequestChangeVO> sc = requestStateSearch.create();
        sc.setParameters("requestIds", requestId);
        return getCount(sc);
    }

    /** @return the entries of the IDs, in the order of the IDs */
    private List<ResourceLimitRequestChangeVO> listInOrder(List<Long> ids) {
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        SearchCriteria<ResourceLimitRequestChangeVO> sc = idSearch.create();
        sc.setParameters("ids", ids.toArray());
        Map<Long, ResourceLimitRequestChangeVO> byId = new HashMap<>();
        listBy(sc).forEach(change -> byId.put(change.getId(), change));
        return ids.stream().map(byId::get).filter(Objects::nonNull).collect(Collectors.toList());
    }

    private interface RowReader {
        void read(ResultSet row) throws SQLException;
    }

    private static String parameters(Collection<Long> values) {
        return String.join(", ", Collections.nCopies(values.size(), "?"));
    }

    private void read(String sql, Collection<Long> parameters, RowReader reader) {
        try (PreparedStatement statement = TransactionLegacy.currentTxn().prepareStatement(sql)) {
            int index = 1;
            for (Long parameter : parameters) {
                statement.setLong(index++, parameter);
            }
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    reader.read(rows);
                }
            }
        } catch (SQLException e) {
            throw new CloudRuntimeException("Reading the journal of resource limit requests failed", e);
        }
    }

    @Override
    public List<ResourceLimitRequestChangeVO> listPendingAsks() {
        SearchCriteria<ResourceLimitRequestChangeVO> sc = requestStateSearch.create();
        sc.setParameters("kind", ResourceLimitRequestChangeVO.Kind.Ask);
        sc.setParameters("state", ResourceLimitRequestChangeVO.State.Pending);
        return listBy(sc);
    }

    @Override
    public List<ResourceLimitRequestChangeVO> listPendingAsksByAccount(long accountId) {
        SearchCriteria<ResourceLimitRequestChangeVO> sc = accountStateSearch.create();
        sc.setParameters("kind", ResourceLimitRequestChangeVO.Kind.Ask);
        sc.setParameters("state", ResourceLimitRequestChangeVO.State.Pending);
        sc.setJoinParameters("accountSearch", "accountId", accountId);
        return listBy(sc);
    }
}
