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
package org.apache.cloudstack.storage.image;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.cloudstack.engine.subsystem.api.storage.CopyCommandResult;
import org.apache.cloudstack.engine.subsystem.api.storage.DataObject;
import org.apache.cloudstack.engine.subsystem.api.storage.DataStore;
import org.apache.cloudstack.engine.subsystem.api.storage.EndPoint;
import org.apache.cloudstack.engine.subsystem.api.storage.EndPointSelector;
import org.apache.cloudstack.framework.async.AsyncCompletionCallback;
import org.apache.cloudstack.framework.config.dao.ConfigurationDao;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnitRunner;

import com.cloud.agent.AgentManager;
import com.cloud.agent.api.Answer;
import com.cloud.agent.api.Command;
import com.cloud.agent.api.to.DataObjectType;
import com.cloud.agent.api.to.NfsTO;
import com.cloud.exception.AgentUnavailableException;
import com.cloud.host.HostVO;
import com.cloud.host.dao.HostDao;
import com.cloud.secstorage.CommandExecLogDao;
import com.cloud.secstorage.CommandExecLogVO;
import com.cloud.storage.DataStoreRole;
import com.cloud.utils.exception.CloudRuntimeException;
import com.cloud.vm.SecondaryStorageVmVO;
import com.cloud.vm.dao.SecondaryStorageVmDao;

@RunWith(MockitoJUnitRunner.class)
public class BaseImageStoreDriverImplTest {
    private static final long ENDPOINT_ID = 7L;
    private static final long RECORD_ID = 42L;
    private static final String SSVM_NAME = "s-1-VM";

    @Mock
    EndPointSelector endPointSelector;
    @Mock
    ConfigurationDao configDao;
    @Mock
    HostDao hostDao;
    @Mock
    CommandExecLogDao commandExecLogDao;
    @Mock
    SecondaryStorageVmDao secondaryStorageVmDao;
    @Mock
    AgentManager agentManager;
    @Mock
    DataObject source;
    @Mock
    DataObject destination;
    @Mock
    DataStore sourceStore;
    @Mock
    DataStore destinationStore;
    @Mock
    EndPoint endPoint;
    @Mock
    HostVO ssvmHost;
    @Mock
    SecondaryStorageVmVO ssvm;
    @Mock
    CommandExecLogVO record;
    @Mock
    AsyncCompletionCallback<CopyCommandResult> callback;

    private BaseImageStoreDriverImpl driver;

    @Before
    public void setUp() {
        driver = Mockito.mock(BaseImageStoreDriverImpl.class, Mockito.withSettings().useConstructor().defaultAnswer(Mockito.CALLS_REAL_METHODS));
        driver._epSelector = endPointSelector;
        driver.configDao = configDao;
        driver.hostDao = hostDao;
        driver._cmdExecLogDao = commandExecLogDao;
        driver._secStorageVmDao = secondaryStorageVmDao;
        driver.agentMgr = agentManager;

        for (DataObject data : List.of(source, destination)) {
            Mockito.when(data.getType()).thenReturn(DataObjectType.TEMPLATE);
        }
        Mockito.when(source.getDataStore()).thenReturn(sourceStore);
        Mockito.when(destination.getDataStore()).thenReturn(destinationStore);
        for (DataStore store : List.of(sourceStore, destinationStore)) {
            Mockito.when(store.getTO()).thenReturn(Mockito.mock(NfsTO.class));
            Mockito.when(store.getRole()).thenReturn(DataStoreRole.Image);
        }

        Mockito.lenient().when(endPointSelector.findAllEndpointsForScope(sourceStore)).thenReturn(new ArrayList<>(List.of(endPoint)));
        Mockito.lenient().when(hostDao.listSsvmHostsWithPendingMigrateJobsOrderedByJobCount()).thenReturn(Collections.emptyList());
        Mockito.lenient().when(endPoint.getId()).thenReturn(ENDPOINT_ID);
        Mockito.lenient().when(hostDao.findById(ENDPOINT_ID)).thenReturn(ssvmHost);
        Mockito.lenient().when(ssvmHost.getName()).thenReturn(SSVM_NAME);
        Mockito.lenient().when(secondaryStorageVmDao.findByInstanceName(SSVM_NAME)).thenReturn(ssvm);
        Mockito.lenient().when(commandExecLogDao.persist(any(CommandExecLogVO.class))).thenReturn(record);
        Mockito.lenient().when(record.getId()).thenReturn(RECORD_ID);
    }

    private CopyCommandResult resultGivenToTheCallback() {
        ArgumentCaptor<CopyCommandResult> result = ArgumentCaptor.forClass(CopyCommandResult.class);
        Mockito.verify(callback).complete(result.capture());
        return result.getValue();
    }

    @Test
    public void copyAsyncRemovesTheExecutionRecordWhenTheCopyHasRun() throws Exception {
        Mockito.when(agentManager.send(eq(ENDPOINT_ID), any(Command.class))).thenReturn(new Answer(null, true, null));

        driver.copyAsync(source, destination, callback);

        InOrder order = Mockito.inOrder(commandExecLogDao, agentManager, callback);
        order.verify(commandExecLogDao).persist(any(CommandExecLogVO.class));
        order.verify(agentManager).send(eq(ENDPOINT_ID), any(Command.class));
        order.verify(commandExecLogDao).expunge(RECORD_ID);
        order.verify(callback).complete(any(CopyCommandResult.class));

        ArgumentCaptor<CommandExecLogVO> persisted = ArgumentCaptor.forClass(CommandExecLogVO.class);
        Mockito.verify(commandExecLogDao).persist(persisted.capture());
        Assert.assertEquals("DataMigrationCommand", persisted.getValue().getCommandName());
        Assert.assertEquals(ENDPOINT_ID, persisted.getValue().getHostId());
        Assert.assertTrue(resultGivenToTheCallback().isSuccess());
    }

    @Test
    public void copyAsyncKeepsTheAnswerWhenTheExecutionRecordCannotBeRemoved() throws Exception {
        Answer answer = new Answer(null, true, null);
        Mockito.when(agentManager.send(eq(ENDPOINT_ID), any(Command.class))).thenReturn(answer);
        Mockito.when(commandExecLogDao.expunge(RECORD_ID)).thenThrow(new CloudRuntimeException("DB Exception"));

        driver.copyAsync(source, destination, callback);

        CopyCommandResult result = resultGivenToTheCallback();
        Assert.assertTrue(result.isSuccess());
        Assert.assertSame(answer, result.getAnswer());
    }

    @Test
    public void copyAsyncReportsAFailedCopyAsFailed() throws Exception {
        Mockito.when(agentManager.send(eq(ENDPOINT_ID), any(Command.class))).thenReturn(new Answer(null, false, "No space left on device"));

        driver.copyAsync(source, destination, callback);

        CopyCommandResult result = resultGivenToTheCallback();
        Assert.assertTrue(result.isFailed());
        Assert.assertEquals("No space left on device", result.getResult());
        Mockito.verify(commandExecLogDao).expunge(RECORD_ID);
    }

    @Test
    public void copyAsyncReportsAFailedCopyWithoutDetailsAsFailed() throws Exception {
        Mockito.when(agentManager.send(eq(ENDPOINT_ID), any(Command.class))).thenReturn(new Answer(null, false, null));

        driver.copyAsync(source, destination, callback);

        Assert.assertTrue(resultGivenToTheCallback().isFailed());
    }

    @Test
    public void copyAsyncReportsAMissingEndpointAsFailed() {
        Mockito.when(endPointSelector.findAllEndpointsForScope(sourceStore)).thenReturn(new ArrayList<>());

        driver.copyAsync(source, destination, callback);

        Assert.assertTrue(resultGivenToTheCallback().isFailed());
        Mockito.verify(commandExecLogDao, Mockito.never()).persist(any(CommandExecLogVO.class));
    }

    @Test
    public void copyAsyncTreatsNoAnswerAsACommandThatCouldNotBeSent() throws Exception {
        Mockito.when(agentManager.send(eq(ENDPOINT_ID), any(Command.class))).thenReturn(null);

        Assert.assertThrows(CloudRuntimeException.class, () -> driver.copyAsync(source, destination, callback));

        Mockito.verify(commandExecLogDao).expunge(RECORD_ID);
        Mockito.verify(callback, Mockito.never()).complete(any());
    }

    @Test
    public void copyAsyncRemovesTheExecutionRecordWhenTheCommandCannotBeSent() throws Exception {
        Mockito.when(agentManager.send(eq(ENDPOINT_ID), any(Command.class))).thenThrow(new AgentUnavailableException(ENDPOINT_ID));

        Assert.assertThrows(CloudRuntimeException.class, () -> driver.copyAsync(source, destination, callback));

        Mockito.verify(commandExecLogDao).expunge(RECORD_ID);
        Mockito.verify(callback, Mockito.never()).complete(any());
    }
}
