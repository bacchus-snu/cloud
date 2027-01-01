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

/**
 * The GPU image that a disk holds, such as the one of a GPU driver branch; null for a disk without GPU drivers. A template names it in its
 * resource tag {@link #TEMPLATE_TAG}, which outlives the template; a volume holds the image of the template it is made from, and a snapshot
 * that of its volume, whether or not these are removed.
 * <p>
 * The database compares tag keys loosely (case, accents, trailing spaces); only a tag of exactly the key counts.
 */
public interface DiskGpuImageDao {
    String TEMPLATE_TAG = "gpu-image";

    String ofTemplate(Long templateId);

    String ofVolume(long volumeId);

    String ofSnapshot(long snapshotId);
}
