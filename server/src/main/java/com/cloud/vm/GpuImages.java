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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.cloud.exception.InvalidParameterValueException;
import com.cloud.offering.ServiceOffering;
import com.cloud.storage.Volume;

/**
 * Which compute offerings run a disk, by the GPU image the disk holds ({@link com.cloud.storage.dao.DiskGpuImageDao}) and the host tags
 * that {@link UserVmManager#GpuImageHostTags} names for that image.
 * <ul>
 * <li>An offering with a GPU runs only a disk of an image that the setting names with one of the offering's host tags.</li>
 * <li>An offering without a GPU runs any disk, so that an Instance can start on CPUs, take a GPU later and give it back.</li>
 * <li>A disk without an image has no GPU drivers, and an Instance without a root volume is judged as one.</li>
 * </ul>
 * An offering has a GPU when it has a vGPU profile, as listServiceOfferings's gpuenabled filter has it.
 */
public final class GpuImages {
    private static final Logger LOGGER = LogManager.getLogger(GpuImages.class);

    private GpuImages() {
    }

    /**
     * @param setting a value of {@link UserVmManager#GpuImageHostTags}
     * @return the host tags of each image the setting names; nothing at all when any part of it is malformed
     */
    public static Map<String, Set<String>> hostTagsByImage(String setting) {
        try {
            return parseHostTags(setting);
        } catch (InvalidParameterValueException e) {
            LOGGER.warn("No offering with a GPU runs any disk until the setting is corrected: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * @throws InvalidParameterValueException when the setting is not empty and not of the form image=tag,tag;image=tag
     */
    public static Map<String, Set<String>> parseHostTags(String setting) {
        Map<String, Set<String>> hostTags = new HashMap<>();
        for (String entry : StringUtils.defaultString(setting).split(";")) {
            if (StringUtils.isBlank(entry)) {
                continue;
            }
            String[] parts = entry.split("=", -1);
            List<String> tags = parts.length == 2 ? com.cloud.utils.StringUtils.csvTagsToList(parts[1]) : new ArrayList<>();
            tags.removeIf(String::isEmpty);
            if (tags.isEmpty() || StringUtils.isBlank(parts[0])) {
                throw new InvalidParameterValueException(String.format("The setting %s is malformed at [%s]: each of its entries, separated by ';', is image=tag,tag",
                        UserVmManager.GpuImageHostTags.key(), entry.trim()));
            }
            hostTags.computeIfAbsent(parts[0].trim(), image -> new LinkedHashSet<>()).addAll(tags);
        }
        return hostTags;
    }

    /**
     * @param rootVolumes the root volumes an Instance has
     * @return the ID of the template the Instance's disk is made from, or null when it has no root volume or one not made from a template.
     *         The template the Instance itself names is no substitute: a root volume of another template may be about to be attached.
     */
    public static Long templateIdOf(List<? extends Volume> rootVolumes) {
        return rootVolumes.isEmpty() ? null : rootVolumes.get(0).getTemplateId();
    }

    public static boolean hasGpu(ServiceOffering offering) {
        return offering.getVgpuProfileId() != null;
    }

    /**
     * @param image the GPU image of the disk, or null for a disk without one
     * @param disk what to call the disk in the answer
     * @return why the offering cannot run the disk, or null when it can
     */
    public static String refusal(String image, ServiceOffering offering, Map<String, Set<String>> hostTagsByImage, String disk) {
        if (!hasGpu(offering)) {
            return null;
        }
        if (image == null) {
            return String.format("%s holds no GPU image, and offering %s has a GPU: choose an image made for its GPU", disk, offering.getName());
        }
        Set<String> hostTags = hostTagsByImage.get(image);
        if (hostTags == null) {
            return String.format("%s holds the GPU image %s, which is assigned to no GPU offering: choose an image made for the GPU of offering %s", disk, image,
                    offering.getName());
        }
        for (String tag : com.cloud.utils.StringUtils.csvTagsToList(offering.getHostTag())) {
            if (hostTags.contains(tag)) {
                return null;
            }
        }
        return String.format("%s holds the GPU image %s, which is not made for the GPU of offering %s: choose an image made for its GPU", disk, image,
                offering.getName());
    }
}
