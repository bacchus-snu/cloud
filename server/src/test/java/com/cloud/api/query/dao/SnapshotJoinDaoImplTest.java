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
package com.cloud.api.query.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.apache.cloudstack.annotation.dao.AnnotationDao;
import org.apache.cloudstack.api.ResponseObject;
import org.apache.cloudstack.api.response.SnapshotResponse;
import org.apache.cloudstack.context.CallContext;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.api.ApiDBUtils;
import com.cloud.api.query.vo.SnapshotJoinVO;
import com.cloud.storage.Snapshot;
import com.cloud.storage.VMTemplateVO;
import com.cloud.storage.Volume;
import com.cloud.storage.VolumeVO;
import com.cloud.storage.dao.VMTemplateDao;
import com.cloud.storage.dao.VolumeDao;
import com.cloud.user.Account;
import com.cloud.user.AccountService;
import com.cloud.user.User;
import com.cloud.utils.db.SearchBuilder;
import com.cloud.utils.db.SearchCriteria;
import com.google.gson.Gson;

@RunWith(MockitoJUnitRunner.class)
public class SnapshotJoinDaoImplTest {

    @Spy
    @InjectMocks
    SnapshotJoinDaoImpl snapshotJoinDao = new SnapshotJoinDaoImpl();

    @Mock
    SearchCriteria<SnapshotJoinVO> mockSearchCriteria;

    @Before
    public void setUp() {
        SnapshotJoinVO mockSnap = mock(SnapshotJoinVO.class);
        SearchBuilder<SnapshotJoinVO> mockSearchBuilder = mock(SearchBuilder.class);
        when(mockSearchBuilder.entity()).thenReturn(mockSnap);
        doReturn(mockSearchBuilder).when(snapshotJoinDao).createSearchBuilder();
        when(mockSearchBuilder.create()).thenReturn(mockSearchCriteria);
    }

    @Test
    public void testFindById_WithNullZoneId_EmptyResult() {
        Long zoneId = null;
        long id = 1L;
        doReturn(Collections.emptyList()).when(snapshotJoinDao).search(mockSearchCriteria, null);
        List<SnapshotJoinVO> result = snapshotJoinDao.findById(zoneId, id);
        assertNull(result);
        verify(mockSearchCriteria).setParameters("id", id);
        verify(mockSearchCriteria, never()).setParameters("zoneId", zoneId);
    }

    @Test
    public void testFindById_WithValidZoneId_EmptyResult() {
        Long zoneId = 1L;
        long id = 1L;
        doReturn(Collections.emptyList()).when(snapshotJoinDao).search(mockSearchCriteria, null);
        List<SnapshotJoinVO> result = snapshotJoinDao.findById(zoneId, id);
        assertNull(result);
        verify(mockSearchCriteria).setParameters("id", id);
        verify(mockSearchCriteria).setParameters("zoneId", zoneId);
    }

    @Test
    public void testFindById_WithValidResults() {
        Long zoneId = 1L;
        long id = 1L;
        SnapshotJoinVO snapshot1 = mock(SnapshotJoinVO.class);
        when(snapshot1.getSnapshotStorePair()).thenReturn("Primary_1");
        SnapshotJoinVO snapshot2 = mock(SnapshotJoinVO.class);
        when(snapshot2.getSnapshotStorePair()).thenReturn("Image_1");
        doReturn(Arrays.asList(snapshot1, snapshot2)).when(snapshotJoinDao).search(mockSearchCriteria, null);
        List<SnapshotJoinVO> result = snapshotJoinDao.findById(zoneId, id);
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Image_1", result.get(0).getSnapshotStorePair());
        verify(mockSearchCriteria).setParameters("id", id);
        verify(mockSearchCriteria).setParameters("zoneId", zoneId);
    }

    @Test
    public void testFindById_WithNullResults() {
        long id = 1L;
        doReturn(null).when(snapshotJoinDao).search(mockSearchCriteria, null);
        List<SnapshotJoinVO> result = snapshotJoinDao.findById(null, id);
        assertNull(result);
    }

    /** The response of listSnapshots for a snapshot of volume 9, which is removed or not and is made from the template or, when null, from none. */
    private SnapshotResponse responseForSnapshotOfVolume(boolean volumeRemoved, Long templateId) {
        SnapshotJoinVO snapshot = mock(SnapshotJoinVO.class);
        lenient().when(snapshot.getUuid()).thenReturn("snapshot-uuid");
        lenient().when(snapshot.getDomainPath()).thenReturn("/");
        lenient().when(snapshot.getVolumeId()).thenReturn(9L);
        lenient().when(snapshot.getVolumeUuid()).thenReturn("volume-uuid");
        lenient().when(snapshot.getVolumeType()).thenReturn(Volume.Type.ROOT);
        lenient().when(snapshot.getVolumeState()).thenReturn(volumeRemoved ? Volume.State.Expunged : Volume.State.Ready);
        lenient().when(snapshot.getStatus()).thenReturn(Snapshot.State.BackedUp);
        VolumeVO volume = mock(VolumeVO.class);
        lenient().when(volume.getVolumeType()).thenReturn(Volume.Type.ROOT);
        lenient().when(volume.getInstanceId()).thenReturn(null);
        lenient().when(volume.getRemoved()).thenReturn(volumeRemoved ? new Date() : null);
        lenient().when(volume.getTemplateId()).thenReturn(templateId);
        VMTemplateVO template = mock(VMTemplateVO.class);
        lenient().when(template.getUuid()).thenReturn("template-uuid");
        lenient().when(template.getName()).thenReturn("template-name");
        lenient().when(template.getDisplayText()).thenReturn("Template Text");
        VMTemplateDao templateDao = mock(VMTemplateDao.class);
        lenient().when(templateDao.findByIdIncludingRemoved(81L)).thenReturn(template);
        snapshotJoinDao.templateDao = templateDao;
        VolumeDao volumeDao = mock(VolumeDao.class);
        lenient().when(volumeDao.findById(9L)).thenReturn(volumeRemoved ? null : volume);
        lenient().when(volumeDao.findByIdIncludingRemoved(9L)).thenReturn(volume);
        Object previousVolumeDao = ReflectionTestUtils.getField(ApiDBUtils.class, "s_volumeDao");
        ReflectionTestUtils.setField(ApiDBUtils.class, "s_volumeDao", volumeDao);
        snapshotJoinDao.annotationDao = mock(AnnotationDao.class);
        snapshotJoinDao.accountService = mock(AccountService.class);
        CallContext.register(mock(User.class), mock(Account.class));
        try (MockedStatic<ApiDBUtils> apiDbUtils = Mockito.mockStatic(ApiDBUtils.class)) {
            apiDbUtils.when(() -> ApiDBUtils.findVolumeById(9L)).thenCallRealMethod();
            return snapshotJoinDao.newSnapshotResponse(ResponseObject.ResponseView.Restricted, false, snapshot);
        } finally {
            ReflectionTestUtils.setField(ApiDBUtils.class, "s_volumeDao", previousVolumeDao);
            CallContext.unregister();
        }
    }

    @Test
    public void theResponseStatesTheTemplateOfTheSnapshotsVolume() {
        SnapshotResponse response = responseForSnapshotOfVolume(false, 81L);
        assertEquals("template-uuid", response.getTemplateId());
        assertEquals("template-name", response.getTemplateName());
        assertEquals("Template Text", response.getTemplateDisplayText());
        assertEquals("the volume is removed", "template-uuid", responseForSnapshotOfVolume(true, 81L).getTemplateId());
    }

    @Test
    public void theResponseHasNoTemplateForAVolumeWithoutOneAndIsOtherwiseTheSame() {
        SnapshotResponse without = responseForSnapshotOfVolume(false, null);
        assertNull(without.getTemplateId());
        assertNull(without.getTemplateName());
        assertNull(without.getTemplateDisplayText());

        SnapshotResponse with = responseForSnapshotOfVolume(false, 81L);
        with.setTemplateId(null);
        with.setTemplateName(null);
        with.setTemplateDisplayText(null);
        assertEquals(new Gson().toJson(without), new Gson().toJson(with));
    }
}
