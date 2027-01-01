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
package com.cloud.agent.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.junit.Assert;
import org.junit.Test;

import com.cloud.agent.transport.LoggingExclusionStrategy;
import com.cloud.serializer.GsonHelper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

public class AttachOrDettachConfigDriveCommandTest {

    @Test
    public void theMetadataIsSentAndNotLoggedAtAnyLevel() {
        List<String[]> vmData = new ArrayList<>();
        vmData.add(new String[] {"metadata", "metrics-token", "the-token"});
        Command command = new AttachOrDettachConfigDriveCommand("i-2-9-VM", vmData, "config-2", false);
        Logger everyLevel = mock(Logger.class);
        when(everyLevel.isEnabled(any(Level.class))).thenReturn(true);
        Gson logGson = GsonHelper.setDefaultGsonConfig(new GsonBuilder().setExclusionStrategies(new LoggingExclusionStrategy(everyLevel)));

        String logged = logGson.toJson(command);
        Assert.assertTrue(logged, logged.contains("i-2-9-VM"));
        Assert.assertFalse(logged, logged.contains("the-token"));
        Assert.assertTrue(GsonHelper.getGson().toJson(command).contains("the-token"));
    }
}
