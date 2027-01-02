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

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestChangeVO;

import com.cloud.utils.db.GenericDao;

public interface ResourceLimitRequestChangeDao extends GenericDao<ResourceLimitRequestChangeVO, Long> {

    /** @return the number of the last event of the request, which is the request's revision; 0 without a journal */
    long revisionOf(long requestId);

    /** @return the revisions of those of the requests that have a journal, by request */
    Map<Long, Long> revisionsOf(Collection<Long> requestIds);

    /** @return the entry that the event of the number made, or the Ask that it ended */
    ResourceLimitRequestChangeVO findByEvent(long requestId, long number);

    /** @return the Ask of the request that waits for its decision, or null */
    ResourceLimitRequestChangeVO findPendingAsk(long requestId);

    /** @return the Asks that wait on the requests, at most one of each */
    List<ResourceLimitRequestChangeVO> listPendingAsks(Collection<Long> requestIds);

    /** @return of each request the finished entry that took effect or ended last */
    List<ResourceLimitRequestChangeVO> listLastFinished(Collection<Long> requestIds);

    /**
     * The journal of a request in the order of its events: an entry stands at the event that made it, an Ask that has ended at
     * the one that ended it.
     *
     * @param offset the entries to leave out, or null for none
     * @param limit the entries to return at most, or null for all that follow
     */
    List<ResourceLimitRequestChangeVO> listJournal(long requestId, Long offset, Long limit);

    /** @return the number of entries in the journal of the request */
    int countJournal(long requestId);

    /** @return every Ask that waits, on any request */
    List<ResourceLimitRequestChangeVO> listPendingAsks();

    /** @return the Asks that wait on any request of the account, whatever the state of the request */
    List<ResourceLimitRequestChangeVO> listPendingAsksByAccount(long accountId);
}
