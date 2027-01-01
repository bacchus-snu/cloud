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
package org.apache.cloudstack.api.command.user.vm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.util.List;

import org.junit.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import org.apache.cloudstack.api.ApiErrorCode;
import org.apache.cloudstack.api.ServerApiException;
import org.apache.cloudstack.context.CallContext;

import com.cloud.exception.AccountLimitException;
import com.cloud.exception.InvalidParameterValueException;
import com.cloud.exception.PermissionDeniedException;
import com.cloud.user.Account;
import com.cloud.user.User;
import com.cloud.utils.exception.CloudRuntimeException;
import com.cloud.vm.UserVmService;

public class UpdateVMCmdTest {

    @Test
    public void theDisplayNameDefaultsToTheNameWhileTheParameterStaysAsGiven() {
        UpdateVMCmd cmd = new UpdateVMCmd();
        ReflectionTestUtils.setField(cmd, "name", "admin-web");

        assertEquals("admin-web", cmd.getDisplayName());
        assertNull(cmd.getDisplayNameParameter());

        ReflectionTestUtils.setField(cmd, "displayName", "Web");
        assertEquals("Web", cmd.getDisplayName());
        assertEquals("Web", cmd.getDisplayNameParameter());
    }

    private static RuntimeException thrownBy(RuntimeException failure) throws Exception {
        UpdateVMCmd cmd = new UpdateVMCmd();
        cmd._userVmService = Mockito.mock(UserVmService.class);
        Mockito.when(cmd._userVmService.updateVirtualMachine(cmd)).thenThrow(failure);
        CallContext.register(Mockito.mock(User.class), Mockito.mock(Account.class));
        try {
            return assertThrows(RuntimeException.class, cmd::execute);
        } finally {
            CallContext.unregister();
        }
    }

    @Test
    public void theRefusalsThatAnswerTheCallerPassAsTheyAre() throws Exception {
        for (RuntimeException refusal : List.of(new InvalidParameterValueException("refused"), new PermissionDeniedException("refused"),
                new AccountLimitException("refused"), new ServerApiException(ApiErrorCode.PARAM_ERROR, "refused"))) {
            assertSame(refusal, thrownBy(refusal));
        }
    }

    @Test
    public void anotherFailureIsToldAsOneOfTheUpdate() throws Exception {
        CloudRuntimeException failure = new CloudRuntimeException("broken");
        RuntimeException thrown = thrownBy(failure);
        assertEquals(CloudRuntimeException.class, thrown.getClass());
        assertEquals("Failed to update Instance, due to: broken", thrown.getMessage());
        assertSame(failure, thrown.getCause());
    }
}
