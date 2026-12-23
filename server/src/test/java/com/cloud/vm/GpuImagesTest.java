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
import static org.junit.Assert.assertTrue;

import java.util.Set;

import org.junit.Test;
import org.mockito.Mockito;

import com.cloud.offering.ServiceOffering;

public class GpuImagesTest {
    private static final Set<String> A100_IMAGE = GpuImages.typesOf("a100-40g,a100-80g,a6000");
    private static final Set<String> GTX_IMAGE = GpuImages.typesOf("gtx1080");
    private static final Set<String> PLAIN_IMAGE = GpuImages.typesOf(null);

    private static ServiceOffering offering(String name, String hostTags, boolean gpu) {
        ServiceOffering offering = Mockito.mock(ServiceOffering.class);
        Mockito.when(offering.getName()).thenReturn(name);
        Mockito.when(offering.getHostTag()).thenReturn(hostTags);
        Mockito.when(offering.getVgpuProfileId()).thenReturn(gpu ? 7L : null);
        return offering;
    }

    private static final ServiceOffering CPU = offering("cpu", "cpu", false);
    private static final ServiceOffering A6000 = offering("a6000-1", "a6000", true);
    private static final ServiceOffering A100_40G_NVSWITCH = offering("a100-40g-nvswitch-4", "a100-40g,a100-40g-nvswitch", true);
    private static final ServiceOffering A100_80G = offering("a100-80g-1", "a100-80g", true);
    private static final ServiceOffering GTX1080 = offering("gtx1080-1", "gtx1080", true);

    @Test
    public void typesOfTrimsAndDropsEmptyEntries() {
        assertEquals(Set.of("a100-40g", "a6000"), GpuImages.typesOf(" a6000, ,a100-40g ,"));
        assertTrue(GpuImages.typesOf("").isEmpty());
        assertTrue(GpuImages.typesOf("  ").isEmpty());
    }

    @Test
    public void a100ImageRunsA100AndA6000Offerings() {
        for (boolean newDisk : new boolean[] {true, false}) {
            assertNull(GpuImages.refusal(A100_IMAGE, A6000, newDisk, "Ubuntu (A100)"));
            assertNull(GpuImages.refusal(A100_IMAGE, A100_40G_NVSWITCH, newDisk, "Ubuntu (A100)"));
            assertNull(GpuImages.refusal(A100_IMAGE, A100_80G, newDisk, "Ubuntu (A100)"));
        }
    }

    @Test
    public void gpuImageRefusesAnotherGpuType() {
        String refusal = GpuImages.refusal(A100_IMAGE, GTX1080, true, "Ubuntu (A100)");
        assertNotNull(refusal);
        assertTrue(refusal, refusal.contains("gtx1080-1"));
        assertNotNull(GpuImages.refusal(A100_IMAGE, GTX1080, false, "Ubuntu (A100)"));
        assertNotNull(GpuImages.refusal(GTX_IMAGE, A6000, true, "Ubuntu (GTX1080)"));
        assertNull(GpuImages.refusal(GTX_IMAGE, GTX1080, true, "Ubuntu (GTX1080)"));
    }

    @Test
    public void plainImageNeverRunsAGpuOffering() {
        assertNotNull(GpuImages.refusal(PLAIN_IMAGE, A6000, true, "Ubuntu"));
        assertNotNull(GpuImages.refusal(PLAIN_IMAGE, A6000, false, "Ubuntu"));
        assertNotNull(GpuImages.refusal(PLAIN_IMAGE, GTX1080, false, "Ubuntu"));
        assertNull(GpuImages.refusal(PLAIN_IMAGE, CPU, true, "Ubuntu"));
        assertNull(GpuImages.refusal(PLAIN_IMAGE, CPU, false, "Ubuntu"));
    }

    @Test
    public void gpuImageMakesNoNewCpuDiskButAnExistingOneMovesToCpu() {
        String refusal = GpuImages.refusal(A100_IMAGE, CPU, true, "Ubuntu (A100)");
        assertNotNull(refusal);
        assertTrue(refusal, refusal.contains("Ubuntu (A100)"));
        assertNull(GpuImages.refusal(A100_IMAGE, CPU, false, "Ubuntu (A100)"));
        assertNull(GpuImages.refusal(GTX_IMAGE, CPU, false, "Ubuntu (GTX1080)"));
    }

    @Test
    public void aGpuTypeMatchesWholeHostTagsOnly() {
        // a100-40g-nvswitch is the class tag, not a GPU type an image can list
        assertNotNull(GpuImages.refusal(GpuImages.typesOf("a100-40g-nvswitch"), A100_80G, true, "x"));
        assertNotNull(GpuImages.refusal(GpuImages.typesOf("a100"), A100_80G, true, "x"));
    }
}
