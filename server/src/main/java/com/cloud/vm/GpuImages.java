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
package com.cloud.vm;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang3.StringUtils;

import com.cloud.offering.ServiceOffering;

/**
 * Which compute offerings a template's disk runs with. A template made for GPUs carries the resource tag {@link #TAG}, whose value
 * lists the GPU types it is made for: the host tags that name a GPU type, such as {@code a100-40g,a100-80g,a6000}. A template without
 * the tag has no GPU drivers.
 * <ul>
 * <li>An offering with a GPU runs only a disk of a template made for its GPU type, one of the offering's host tags.</li>
 * <li>A new disk from a template made for GPUs (a new Instance, a reinstall) goes only with an offering that has a GPU.</li>
 * <li>A disk that already exists (an offering change, a new Instance from a volume or snapshot) may go to an offering without a GPU
 * whatever its template, so that an Instance can give its GPU back and keep running on CPUs.</li>
 * </ul>
 * An offering has a GPU when it has a vGPU profile, as listServiceOfferings's gpuenabled filter has it.
 */
public final class GpuImages {
    /** the resource tag key of a template made for GPUs; its value is a comma separated list of GPU types */
    public static final String TAG = "gpu";

    private GpuImages() {
    }

    /** @return the GPU types a template's {@link #TAG} value lists, empty for a template without the tag */
    public static Set<String> typesOf(String tagValue) {
        if (StringUtils.isBlank(tagValue)) {
            return Collections.emptySet();
        }
        Set<String> types = new TreeSet<>();
        for (String type : tagValue.split(",")) {
            if (StringUtils.isNotBlank(type)) {
                types.add(type.trim());
            }
        }
        return types;
    }

    public static boolean hasGpu(ServiceOffering offering) {
        return offering.getVgpuProfileId() != null;
    }

    /**
     * @param imageTypes the GPU types of the template the disk is or will be made from ({@link #typesOf})
     * @param newDisk whether the disk is new from the template rather than one that exists
     * @return why the offering cannot run the disk, or null when it can
     */
    public static String refusal(Set<String> imageTypes, ServiceOffering offering, boolean newDisk, String templateName) {
        if (hasGpu(offering)) {
            if (imageTypes.isEmpty()) {
                return String.format("Template %s has no GPU drivers, and offering %s has a GPU: choose the template made for its GPU",
                        templateName, offering.getName());
            }
            for (String tag : com.cloud.utils.StringUtils.csvTagsToList(offering.getHostTag())) {
                if (imageTypes.contains(tag)) {
                    return null;
                }
            }
            return String.format("Template %s is made for the GPUs %s, not for the GPU of offering %s: choose the template made for its GPU",
                    templateName, String.join(", ", imageTypes), offering.getName());
        }
        if (newDisk && !imageTypes.isEmpty()) {
            return String.format("Template %s is made for the GPUs %s, and offering %s has none: choose a template without GPU drivers",
                    templateName, String.join(", ", imageTypes), offering.getName());
        }
        return null;
    }
}
