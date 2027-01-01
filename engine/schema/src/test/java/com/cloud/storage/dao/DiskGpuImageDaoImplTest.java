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
package com.cloud.storage.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import com.cloud.server.ResourceTag.ResourceObjectType;
import com.cloud.storage.SnapshotVO;
import com.cloud.storage.VolumeVO;
import com.cloud.tags.ResourceTagVO;
import com.cloud.tags.dao.ResourceTagDao;

public class DiskGpuImageDaoImplTest {
    private static final long TEMPLATE = 81L;
    private static final long PLAIN_TEMPLATE = 82L;

    private final DiskGpuImageDaoImpl images = new DiskGpuImageDaoImpl();

    @Before
    public void setUp() {
        images.resourceTagDao = mock(ResourceTagDao.class);
        images.volumeDao = mock(VolumeDao.class);
        images.snapshotDao = mock(SnapshotDao.class);
        tags("gpu-image", " image-1 ");
    }

    private void tags(String... keysAndValues) {
        List<ResourceTagVO> tags = new ArrayList<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            tags.add(new ResourceTagVO(keysAndValues[i], keysAndValues[i + 1], 1L, 1L, TEMPLATE, ResourceObjectType.Template, null, "template-uuid"));
        }
        doReturn(tags).when(images.resourceTagDao).listBy(TEMPLATE, ResourceObjectType.Template);
    }

    /** A volume and a snapshot of it that only a look-up of removed rows finds. */
    private void removedVolumeAndSnapshot(long volumeId, Long templateId, long snapshotId) {
        VolumeVO volume = mock(VolumeVO.class);
        when(volume.getTemplateId()).thenReturn(templateId);
        when(images.volumeDao.findByIdIncludingRemoved(volumeId)).thenReturn(volume);
        SnapshotVO snapshot = mock(SnapshotVO.class);
        when(snapshot.getVolumeId()).thenReturn(volumeId);
        when(images.snapshotDao.findByIdIncludingRemoved(snapshotId)).thenReturn(snapshot);
    }

    @Test
    public void aTemplateHoldsTheImageItsTagNames() {
        assertEquals("image-1", images.ofTemplate(TEMPLATE));
        assertNull(images.ofTemplate(PLAIN_TEMPLATE));
        assertNull(images.ofTemplate(null));
        tags("gpu-image", "  ");
        assertNull("a blank tag names none", images.ofTemplate(TEMPLATE));
    }

    @Test
    public void aVolumeAndASnapshotHoldTheImageOfTheirTemplateRemovedOrNot() {
        removedVolumeAndSnapshot(1L, TEMPLATE, 11L);
        assertEquals("image-1", images.ofVolume(1L));
        assertEquals("image-1", images.ofSnapshot(11L));
    }

    @Test
    public void aDiskOfAPlainTemplateOrOfNoneHoldsNoImage() {
        removedVolumeAndSnapshot(1L, PLAIN_TEMPLATE, 11L);
        removedVolumeAndSnapshot(2L, null, 12L);
        assertNull(images.ofVolume(1L));
        assertNull(images.ofSnapshot(11L));
        assertNull(images.ofVolume(2L));
        assertNull("no such volume", images.ofVolume(3L));
        assertNull("no such snapshot", images.ofSnapshot(13L));
    }

    @Test
    public void aKeyThatOnlyTheDatabaseTakesForTheSameIsNotRead() {
        tags("GPU-Image", "image-2", "gpu-image ", "image-2", "gpu-im\u00e1ge", "image-2");
        assertNull(images.ofTemplate(TEMPLATE));
        tags("GPU-Image", "image-2", "gpu-image", "image-1");
        assertEquals("image-1", images.ofTemplate(TEMPLATE));
    }
}
