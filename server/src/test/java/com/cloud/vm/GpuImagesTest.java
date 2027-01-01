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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;
import org.mockito.Mockito;

import com.cloud.exception.InvalidParameterValueException;
import com.cloud.offering.ServiceOffering;
import com.cloud.storage.Volume;
import org.apache.cloudstack.framework.config.ValidatedConfigKey;

public class GpuImagesTest {
    private static final Map<String, Set<String>> HOST_TAGS = GpuImages.hostTagsByImage("image-1=gpu-a,gpu-b,gpu-c;image-2=gpu-d");

    private static ServiceOffering offering(String name, String hostTags, boolean gpu) {
        ServiceOffering offering = Mockito.mock(ServiceOffering.class);
        Mockito.when(offering.getName()).thenReturn(name);
        Mockito.when(offering.getHostTag()).thenReturn(hostTags);
        Mockito.when(offering.getVgpuProfileId()).thenReturn(gpu ? 7L : null);
        return offering;
    }

    private static final ServiceOffering CPU = offering("cpu", "cpu", false);
    private static final ServiceOffering GPU_A = offering("gpu-a-1", "gpu-a", true);
    private static final ServiceOffering GPU_B_FAST = offering("gpu-b-fast-4", "gpu-b,gpu-b-fast", true);
    private static final ServiceOffering GPU_D = offering("gpu-d-1", "gpu-d", true);

    @Test
    public void theSettingNamesTheHostTagsOfEachImage() {
        assertEquals(Map.of("image-1", Set.of("gpu-a", "gpu-b", "gpu-c"), "image-2", Set.of("gpu-d")), HOST_TAGS);
        assertEquals(Map.of("image-1", Set.of("gpu-a", "gpu-b"), "image-2", Set.of("gpu-d")),
                GpuImages.hostTagsByImage(" image-1 = gpu-a, ,gpu-b , ; ;image-2= gpu-d ;"));
        assertEquals("an image named twice", Map.of("x", Set.of("a", "b")), GpuImages.hostTagsByImage("x=a;x=b"));
        assertTrue(GpuImages.hostTagsByImage("").isEmpty());
        assertTrue(GpuImages.hostTagsByImage(null).isEmpty());
    }

    @Test
    public void aMalformedSettingIsRefusedWhenWrittenAndNamesNothingWhenRead() {
        for (String malformed : List.of("image-1", "=gpu-a", " =gpu-a", "image-1=", "image-1= , ", "image-1=gpu-a=gpu-d", "image-1=gpu-a;gpu-d",
                "image-1=gpu-a,image-2=gpu-d")) {
            assertThrows(malformed, InvalidParameterValueException.class, () -> ((ValidatedConfigKey<String>) UserVmManager.GpuImageHostTags).validateValue(malformed));
            assertTrue(malformed, GpuImages.hostTagsByImage(malformed).isEmpty());
        }
        for (String accepted : Arrays.asList(null, "", " ", "image-1=gpu-a", "image-1 = gpu-a , gpu-d ; image-2=gpu-d;", "x=a;x=b")) {
            ((ValidatedConfigKey<String>) UserVmManager.GpuImageHostTags).validateValue(accepted);
        }
        assertNotNull(GpuImages.refusal("image-1", GPU_A, GpuImages.hostTagsByImage("image-1=gpu-a;gpu-d"), "Volume root"));
    }

    @Test
    public void anOfferingWithAGpuRunsADiskOfAnImageTheSettingNamesWithItsHostTag() {
        assertNull(GpuImages.refusal("image-1", GPU_A, HOST_TAGS, "Volume root"));
        assertNull(GpuImages.refusal("image-1", GPU_B_FAST, HOST_TAGS, "Volume root"));
        assertNull(GpuImages.refusal("image-2", GPU_D, HOST_TAGS, "Volume root"));
        assertEquals("Volume root holds the GPU image image-1, which is not made for the GPU of offering gpu-d-1: choose an image made for its GPU",
                GpuImages.refusal("image-1", GPU_D, HOST_TAGS, "Volume root"));
        assertNotNull(GpuImages.refusal("image-2", GPU_A, HOST_TAGS, "Volume root"));
        assertEquals("Volume root holds the GPU image image-3, which is assigned to no GPU offering: choose an image made for the GPU of offering gpu-a-1",
                GpuImages.refusal("image-3", GPU_A, HOST_TAGS, "Volume root"));
    }

    @Test
    public void aGpuTypeAddedToTheSettingRunsAnExistingDisk() {
        assertNotNull(GpuImages.refusal("image-2", GPU_A, HOST_TAGS, "Volume root"));
        assertNull(GpuImages.refusal("image-2", GPU_A, GpuImages.hostTagsByImage("image-2=gpu-d,gpu-a"), "Volume root"));
    }

    @Test
    public void aDiskWithoutAnImageNeverRunsOnAnOfferingWithAGpu() {
        assertEquals("Volume root holds no GPU image, and offering gpu-a-1 has a GPU: choose an image made for its GPU",
                GpuImages.refusal(null, GPU_A, HOST_TAGS, "Volume root"));
    }

    @Test
    public void anOfferingWithoutAGpuRunsAnyDisk() {
        assertNull(GpuImages.refusal("image-1", CPU, HOST_TAGS, "Volume root"));
        assertNull(GpuImages.refusal("image-3", CPU, Map.of(), "Volume root"));
        assertNull(GpuImages.refusal(null, CPU, Map.of(), "Volume root"));
    }

    @Test
    public void aHostTagMatchesWholeTagsOnly() {
        assertNotNull(GpuImages.refusal("x", GPU_B_FAST, GpuImages.hostTagsByImage("x=gpu"), "Volume root"));
    }

    @Test
    public void theTemplateOfAnInstancesDiskIsThatOfItsRootVolume() {
        Volume root = Mockito.mock(Volume.class);
        Mockito.when(root.getTemplateId()).thenReturn(2L);
        assertEquals(Long.valueOf(2L), GpuImages.templateIdOf(List.of(root)));
        assertNull("no root volume", GpuImages.templateIdOf(List.of()));
        Mockito.when(root.getTemplateId()).thenReturn(null);
        assertNull("a root volume not made from a template", GpuImages.templateIdOf(List.of(root)));
    }
}
