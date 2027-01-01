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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Locale;

import org.junit.Test;

public class VmDetailConstantsTest {

    @Test
    public void theLifecycleStateIsNamedRegardlessOfCase() {
        for (String name : VmDetailConstants.LIFECYCLE_STATE_DETAILS) {
            for (String spelling : List.of(name, name.toUpperCase(Locale.ROOT), Character.toUpperCase(name.charAt(0)) + name.substring(1))) {
                assertTrue(spelling, VmDetailConstants.isLifecycleState(spelling));
            }
        }
        assertFalse(VmDetailConstants.isLifecycleState("leaseexpirydates"));
        assertFalse(VmDetailConstants.isLifecycleState("leasehours"));
        assertFalse(VmDetailConstants.isLifecycleState("keyboard"));
        assertFalse(VmDetailConstants.isLifecycleState(null));
    }

    @Test
    public void theDetailsNamingAnInstanceAreNamedRegardlessOfCase() {
        for (String name : List.of(VmDetailConstants.SSH_NAME_PREFIX, VmDetailConstants.GUEST_HOSTNAME)) {
            for (String spelling : List.of(name, name.toUpperCase(Locale.ROOT), Character.toUpperCase(name.charAt(0)) + name.substring(1))) {
                assertTrue(spelling, VmDetailConstants.isNamingDetail(spelling));
                assertEquals(spelling, name, VmDetailConstants.namingDetail(spelling));
            }
        }
        assertFalse(VmDetailConstants.isNamingDetail("guest.hostnames"));
        assertFalse(VmDetailConstants.isNamingDetail("keyboard"));
        assertNull(VmDetailConstants.namingDetail(null));
    }

    @Test
    public void theNamesOfDetailsAreVisibleAsciiWithSpacesOnlyInside() {
        for (String name : java.util.List.of("keyboard", "a", "my note-1", "!", "~", "External:x", "extraconfig-1", "cpuNumber", "cpuSpeed", "memory")) {
            org.junit.Assert.assertTrue(name, VmDetailConstants.isPlainName(name));
            VmDetailConstants.checkNames(java.util.Map.of(name, "x"));
        }
        for (String name : java.util.List.of("", " ", "a ", " a", "a\t", "a\nb", "a\n", "a\u0000", "a\u007f", "k\u00e9yboard", "\u212aeyboard", "a\u00a0", "a\u200b", "\ud55c\uae00")) {
            org.junit.Assert.assertFalse(name, VmDetailConstants.isPlainName(name));
            com.cloud.exception.InvalidParameterValueException e = org.junit.Assert.assertThrows(name, com.cloud.exception.InvalidParameterValueException.class,
                    () -> VmDetailConstants.checkNames(java.util.Map.of("keyboard", "us", name, "x")));
            org.junit.Assert.assertTrue(e.getMessage(), e.getMessage().contains("[" + name + "]"));
        }
        VmDetailConstants.checkNames(null);
    }

    @Test
    public void aSizeDetailIsSpelledExactly() {
        for (String name : java.util.List.of("CPUNUMBER", "cpunumber", "CpuSpeed", "Memory")) {
            org.junit.Assert.assertThrows(name, com.cloud.exception.InvalidParameterValueException.class, () -> VmDetailConstants.checkNames(java.util.Map.of(name, "2")));
        }
    }
}
