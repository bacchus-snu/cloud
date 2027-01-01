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
package com.cloud.vm.dao;


import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import org.apache.cloudstack.resourcedetail.ResourceDetailsDaoBase;

import com.cloud.utils.db.SearchBuilder;
import com.cloud.utils.db.SearchCriteria;
import com.cloud.utils.db.TransactionLegacy;
import com.cloud.vm.VMInstanceDetailVO;
import com.cloud.vm.VmDetailConstants;

/**
 * The saves and removals of an Instance's whole detail set leave its lifecycle state
 * ({@link VmDetailConstants#LIFECYCLE_STATE_DETAILS}) as it is: they neither remove it nor write it back. A save of an Instance that exists
 * leaves the details that size it ({@link VmDetailConstants#SIZE_DETAILS}) too: a copy of the set read earlier may hold an old size, and
 * these change one by one, on the locked row of the stopped Instance.
 */
@Component
public class VMInstanceDetailsDaoImpl extends ResourceDetailsDaoBase<VMInstanceDetailVO> implements VMInstanceDetailsDao {
    private static final String LIFECYCLE_STATE = "lifecycleState";
    private static final String KEPT = "kept";
    private static final List<String> LIFECYCLE_STATE_AND_SIZE_DETAILS = Stream.concat(VmDetailConstants.LIFECYCLE_STATE_DETAILS.stream(),
            VmDetailConstants.SIZE_DETAILS.stream()).collect(Collectors.toList());

    private final SearchBuilder<VMInstanceDetailVO> detailsOutsideSearch;
    private final SearchBuilder<VMInstanceDetailVO> detailOfInstancesSearch;

    public VMInstanceDetailsDaoImpl() {
        detailsOutsideSearch = createSearchBuilder();
        detailsOutsideSearch.and("vmId", detailsOutsideSearch.entity().getResourceId(), SearchCriteria.Op.EQ);
        detailsOutsideSearch.and(KEPT, detailsOutsideSearch.entity().getName(), SearchCriteria.Op.NIN);
        detailsOutsideSearch.done();
        detailOfInstancesSearch = createSearchBuilder();
        detailOfInstancesSearch.and("vmIds", detailOfInstancesSearch.entity().getResourceId(), SearchCriteria.Op.IN);
        detailOfInstancesSearch.and("name", detailOfInstancesSearch.entity().getName(), SearchCriteria.Op.EQ);
        detailOfInstancesSearch.done();
    }

    /**
     * Detail names compare regardless of case and callers write displayed details, so a detail that names an Instance is the row that is
     * hidden and named exactly as it.
     */
    private static boolean isNamingRow(VMInstanceDetailVO detail, String name) {
        return name.equals(detail.getName()) && !detail.isDisplay();
    }

    private static boolean isSshNamePrefixRow(VMInstanceDetailVO detail) {
        return isNamingRow(detail, VmDetailConstants.SSH_NAME_PREFIX);
    }

    @Override
    public String findSshNamePrefix(long vmId) {
        return findDetails(vmId, VmDetailConstants.SSH_NAME_PREFIX).stream().filter(VMInstanceDetailsDaoImpl::isSshNamePrefixRow)
                .map(VMInstanceDetailVO::getValue).findFirst().orElse(null);
    }

    @Override
    public Map<Long, String> findSshNamePrefixes(Collection<Long> vmIds) {
        Map<Long, String> prefixes = new HashMap<>();
        if (vmIds.isEmpty()) {
            return prefixes;
        }
        SearchCriteria<VMInstanceDetailVO> sc = detailOfInstancesSearch.create();
        sc.setParameters("vmIds", vmIds.toArray());
        sc.setParameters("name", VmDetailConstants.SSH_NAME_PREFIX);
        for (VMInstanceDetailVO detail : listBy(sc)) {
            if (isSshNamePrefixRow(detail)) {
                prefixes.putIfAbsent(detail.getResourceId(), detail.getValue());
            }
        }
        return prefixes;
    }

    @Override
    public List<VMInstanceDetailVO> listBySshNamePrefix(String prefix) {
        return findDetails(VmDetailConstants.SSH_NAME_PREFIX, prefix, false).stream()
                .filter(detail -> isSshNamePrefixRow(detail) && prefix.equalsIgnoreCase(detail.getValue())).collect(Collectors.toList());
    }

    @Override
    public String findGuestHostName(long vmId) {
        return findDetails(vmId, VmDetailConstants.GUEST_HOSTNAME).stream().filter(detail -> isNamingRow(detail, VmDetailConstants.GUEST_HOSTNAME))
                .map(VMInstanceDetailVO::getValue).findFirst().orElse(null);
    }

    @Override
    public void addDetail(long resourceId, String key, String value, boolean display) {
        List<VMInstanceDetailVO> replaced = VmDetailConstants.SIZE_DETAILS.contains(key)
                ? super.findDetails(resourceId, key).stream().filter(detail -> key.equals(VmDetailConstants.sizeDetail(detail.getName()))).collect(Collectors.toList())
                : findDetails(resourceId, key);
        replaced.forEach(detail -> remove(detail.getId()));
        persist(new VMInstanceDetailVO(resourceId, key, value, display));
    }

    @Override
    public void removeDetail(long resourceId, String key) {
        if (key != null) {
            findDetails(resourceId, key).forEach(detail -> remove(detail.getId()));
        }
    }

    /**
     * The database finds details of other names too, which differ from the given one in accents or trailing spaces.
     *
     * @return those of an Instance's details that have exactly the name, or the name regardless of case when none has
     */
    private static List<VMInstanceDetailVO> named(List<VMInstanceDetailVO> details, String key) {
        List<VMInstanceDetailVO> exact = details.stream().filter(detail -> detail.getName().equals(key)).collect(Collectors.toList());
        return exact.isEmpty() ? details.stream().filter(detail -> detail.getName().equalsIgnoreCase(key)).collect(Collectors.toList()) : exact;
    }

    /**
     * @return those of the details, of any Instances, that {@link #findDetails(long, String)} finds
     */
    private List<VMInstanceDetailVO> namedInEachInstance(List<VMInstanceDetailVO> details, String key) {
        return details.stream().filter(detail -> detail.getName().equals(key) || (detail.getName().equalsIgnoreCase(key)
                && findDetails(detail.getResourceId(), key).stream().anyMatch(found -> found.getId() == detail.getId()))).collect(Collectors.toList());
    }

    @Override
    public VMInstanceDetailVO findDetail(long resourceId, String name) {
        return findDetails(resourceId, name).stream().findFirst().orElse(null);
    }

    @Override
    public List<VMInstanceDetailVO> findDetails(long resourceId, String key) {
        return named(super.findDetails(resourceId, key), key);
    }

    @Override
    public List<VMInstanceDetailVO> findDetails(String key) {
        return namedInEachInstance(super.findDetails(key), key);
    }

    @Override
    public List<VMInstanceDetailVO> findDetails(String name, String value, Boolean display) {
        List<VMInstanceDetailVO> details = super.findDetails(name, value, display);
        return name == null ? details : namedInEachInstance(details, name);
    }

    @Override
    public List<VMInstanceDetailVO> listDetailsForResourceIdsAndKey(List<Long> resourceIds, String key) {
        return namedInEachInstance(super.listDetailsForResourceIdsAndKey(resourceIds, key), key);
    }

    /**
     * @return the values by the names asked for, whatever the case the names are stored in
     */
    @Override
    public Map<String, String> listDetailsKeyPairs(long resourceId, List<String> keys) {
        List<VMInstanceDetailVO> details = listDetails(resourceId);
        Map<String, String> values = new HashMap<>();
        for (String key : keys) {
            named(details, key).stream().findFirst().ifPresent(detail -> values.put(key, detail.getValue()));
        }
        return values;
    }

    @Override
    public void saveDetails(List<VMInstanceDetailVO> details) {
        replaceDetails(details, LIFECYCLE_STATE_AND_SIZE_DETAILS, name -> VmDetailConstants.isLifecycleState(name) || VmDetailConstants.sizeDetail(name) != null);
    }

    @Override
    public void saveDetailsOfNewInstance(List<VMInstanceDetailVO> details) {
        replaceDetails(details, VmDetailConstants.LIFECYCLE_STATE_DETAILS, VmDetailConstants::isLifecycleState);
    }

    private void replaceDetails(List<VMInstanceDetailVO> details, Collection<String> kept, Predicate<String> isKept) {
        if (details.isEmpty()) {
            return;
        }
        TransactionLegacy txn = TransactionLegacy.currentTxn();
        txn.start();
        expunge(detailsOutside(kept, details.get(0).getResourceId()));
        for (VMInstanceDetailVO detail : details) {
            if (!isKept.test(detail.getName())) {
                persist(detail);
            }
        }
        txn.commit();
    }

    @Override
    public void removeDetails(long vmId) {
        remove(detailsOutside(VmDetailConstants.LIFECYCLE_STATE_DETAILS, vmId));
    }

    @Override
    public void removeDetailsButSize(long vmId) {
        remove(detailsOutside(LIFECYCLE_STATE_AND_SIZE_DETAILS, vmId));
    }

    @Override
    public int removeDetailsWithPrefix(long vmId, String prefix) {
        if (StringUtils.isBlank(prefix)) {
            return 0;
        }
        SearchBuilder<VMInstanceDetailVO> sb = createSearchBuilder();
        sb.and("vmId", sb.entity().getResourceId(), SearchCriteria.Op.EQ);
        sb.and("prefix", sb.entity().getName(), SearchCriteria.Op.LIKE);
        sb.and(LIFECYCLE_STATE, sb.entity().getName(), SearchCriteria.Op.NIN);
        sb.done();
        SearchCriteria<VMInstanceDetailVO> sc = sb.create();
        sc.setParameters("vmId", vmId);
        sc.setParameters("prefix", prefix + "%");
        sc.setParameters(LIFECYCLE_STATE, VmDetailConstants.LIFECYCLE_STATE_DETAILS.toArray());
        return super.remove(sc);
    }

    private SearchCriteria<VMInstanceDetailVO> detailsOutside(Collection<String> kept, long vmId) {
        SearchCriteria<VMInstanceDetailVO> sc = detailsOutsideSearch.create();
        sc.setParameters("vmId", vmId);
        sc.setParameters(KEPT, kept.toArray());
        return sc;
    }
}
