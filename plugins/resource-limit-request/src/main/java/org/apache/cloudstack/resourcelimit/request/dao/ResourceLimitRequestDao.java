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

import org.apache.cloudstack.resourcelimit.request.vo.ResourceLimitRequestVO;

import com.cloud.utils.Pair;
import com.cloud.utils.db.Filter;
import com.cloud.utils.db.GenericDao;

public interface ResourceLimitRequestDao extends GenericDao<ResourceLimitRequestVO, Long> {

    /** @return the account's requests in any of the given states */
    List<ResourceLimitRequestVO> listByAccountAndStates(long accountId, ResourceLimitRequestVO.State... states);

    /** @return every request in the state, of any account */
    List<ResourceLimitRequestVO> listByState(ResourceLimitRequestVO.State state);

    /** @return every grant that is approved and has an expiry, whether or not it is past */
    List<ResourceLimitRequestVO> listApprovedWithExpiry();

    /**
     * The requests a caller may see: those of the permitted accounts when there are any, else those of the domain,
     * or of the domain and its subdomains when recursive; newest first.
     */
    Pair<List<ResourceLimitRequestVO>, Integer> search(Long id, ResourceLimitRequestVO.State state, List<Long> permittedAccounts, Long domainId,
            boolean recursive, Filter filter);

    /**
     * Of the requests a caller may see, as in {@link #search}, those that wait for a decision: the pending ones, and those
     * of the given IDs, for which an Ask waits.
     */
    List<ResourceLimitRequestVO> searchWaiting(Long id, ResourceLimitRequestVO.State state, List<Long> permittedAccounts, Long domainId, boolean recursive,
            Collection<Long> askedRequestIds);
}
