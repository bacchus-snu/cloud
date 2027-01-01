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

import java.util.Objects;

import javax.inject.Inject;

import org.apache.commons.lang3.StringUtils;

import com.cloud.server.ResourceTag.ResourceObjectType;
import com.cloud.storage.SnapshotVO;
import com.cloud.storage.VolumeVO;
import com.cloud.tags.dao.ResourceTagDao;

public class DiskGpuImageDaoImpl implements DiskGpuImageDao {
    @Inject
    ResourceTagDao resourceTagDao;
    @Inject
    VolumeDao volumeDao;
    @Inject
    SnapshotDao snapshotDao;

    @Override
    public String ofTemplate(Long templateId) {
        if (templateId == null) {
            return null;
        }
        return resourceTagDao.listBy(templateId, ResourceObjectType.Template).stream().filter(tag -> TEMPLATE_TAG.equals(tag.getKey()))
                .map(tag -> StringUtils.trimToNull(tag.getValue())).filter(Objects::nonNull).findFirst().orElse(null);
    }

    @Override
    public String ofVolume(long volumeId) {
        VolumeVO volume = volumeDao.findByIdIncludingRemoved(volumeId);
        return volume == null ? null : ofTemplate(volume.getTemplateId());
    }

    @Override
    public String ofSnapshot(long snapshotId) {
        SnapshotVO snapshot = snapshotDao.findByIdIncludingRemoved(snapshotId);
        return snapshot == null ? null : ofVolume(snapshot.getVolumeId());
    }
}
