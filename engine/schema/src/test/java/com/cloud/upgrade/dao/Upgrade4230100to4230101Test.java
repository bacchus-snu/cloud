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
package com.cloud.upgrade.dao;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class Upgrade4230100to4230101Test {

    private static final String[] CHANGE_COLUMNS = {
        "id", "uuid", "request_id", "seq", "kind", "state", "actor_id", "created",
        "asked_cpu", "asked_memory_mib", "asked_storage_gib", "asked_gpus", "asked_expiry", "reason",
        "decider_id", "decided_at", "ended_seq", "comment",
        "before_state", "before_cpu", "before_memory_mib", "before_storage_gib", "before_gpus", "before_reason", "before_requested_expiry",
        "before_approved_cpu", "before_approved_memory_mib", "before_approved_storage_gib", "before_approved_gpus", "before_approved_expiry",
        "before_approver_id", "before_decided_at", "before_comment",
        "after_state", "after_approved_cpu", "after_approved_memory_mib", "after_approved_storage_gib", "after_approved_gpus", "after_approved_expiry",
        "removed"
    };

    private final DbUpgrade upgrade = new Upgrade4230100to4230101();

    @Test
    public void upgradesTheSchemaWithoutTouchingSystemVmTemplates() {
        assertFalse(upgrade instanceof DbUpgradeSystemVmTemplate);
    }

    @Test
    public void upgradesFrom4230100To4230101() {
        assertArrayEquals(new String[] {"4.23.0.100", "4.23.0.101"}, upgrade.getUpgradableVersionRange());
        assertEquals("4.23.0.101", upgrade.getUpgradedVersion());
    }

    @Test
    public void prepareAndCleanupScriptsAreFound() throws IOException {
        assertOneScript(upgrade.getPrepareScripts());
        assertOneScript(upgrade.getCleanupScripts());
    }

    @Test
    public void prepareScriptCreatesTheChangeTableWithEveryColumn() throws IOException {
        String script = prepareScript();
        int start = script.indexOf("CREATE TABLE IF NOT EXISTS `cloud`.`resource_limit_request_change`");
        assertTrue(start >= 0);
        String table = script.substring(start, script.indexOf("\n) ENGINE=InnoDB", start));
        for (String column : CHANGE_COLUMNS) {
            assertTrue(column, table.contains("\n  `" + column + "` "));
        }
        assertTrue("one change per number of a request", table.contains("\n  UNIQUE KEY `uk_resource_limit_request_change__request_id__seq` (`request_id`, `seq`),"));
        assertFalse("the unique key serves the foreign key", table.contains("(`request_id`, `id`)"));
        assertEquals(CHANGE_COLUMNS.length, table.split("\n {2}`", -1).length - 1);
    }

    private String prepareScript() throws IOException {
        try (InputStream script = upgrade.getPrepareScripts()[0]) {
            return new String(script.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void assertOneScript(InputStream[] scripts) throws IOException {
        assertEquals(1, scripts.length);
        assertNotNull(scripts[0]);
        scripts[0].close();
    }
}
