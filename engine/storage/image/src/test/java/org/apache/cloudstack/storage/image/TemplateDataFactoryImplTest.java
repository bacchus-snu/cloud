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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.cloudstack.engine.subsystem.api.storage.DataStore;
import org.apache.cloudstack.engine.subsystem.api.storage.TemplateInfo;
import org.apache.cloudstack.storage.datastore.db.TemplateDataStoreDao;
import org.apache.cloudstack.storage.image.store.TemplateObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import com.cloud.storage.DataStoreRole;
import com.cloud.storage.VMTemplateStoragePoolVO;
import com.cloud.storage.VMTemplateVO;
import com.cloud.storage.dao.VMTemplateDao;
import com.cloud.storage.dao.VMTemplatePoolDao;
import com.cloud.utils.component.ComponentContext;

public class TemplateDataFactoryImplTest {
    private static final long REMOVED = 81L;

    private final TemplateDataFactoryImpl factory = new TemplateDataFactoryImpl();
    private final VMTemplateDao templateDao = mock(VMTemplateDao.class);
    private final VMTemplatePoolDao templatePoolDao = mock(VMTemplatePoolDao.class);
    private final VMTemplateVO removed = mock(VMTemplateVO.class);
    private MockedStatic<ComponentContext> componentContext;

    @Before
    public void setUp() {
        factory.imageDataDao = templateDao;
        factory.templatePoolDao = templatePoolDao;
        factory.templateStoreDao = mock(TemplateDataStoreDao.class);
        when(removed.getId()).thenReturn(REMOVED);
        when(removed.getUuid()).thenReturn("template-uuid");
        when(removed.getSize()).thenReturn(10L);
        when(removed.getUrl()).thenReturn("http://images/ubuntu.qcow2");
        when(templateDao.findByIdIncludingRemoved(REMOVED)).thenReturn(removed);
        componentContext = Mockito.mockStatic(ComponentContext.class);
        componentContext.when(() -> ComponentContext.inject(TemplateObject.class)).thenAnswer(i -> {
            TemplateObject template = new TemplateObject();
            ReflectionTestUtils.setField(template, "imageDao", templateDao);
            ReflectionTestUtils.setField(template, "templatePoolDao", templatePoolDao);
            return template;
        });
    }

    @After
    public void tearDown() {
        componentContext.close();
    }

    private static DataStore store(DataStoreRole role) {
        DataStore store = mock(DataStore.class);
        when(store.getId()).thenReturn(11L);
        when(store.getRole()).thenReturn(role);
        return store;
    }

    @Test
    public void theBaseOfARemovedTemplateIsFoundOnAPrimaryStorage() {
        DataStore pool = store(DataStoreRole.Primary);
        when(templatePoolDao.findByPoolTemplate(11L, REMOVED, null)).thenReturn(mock(VMTemplateStoragePoolVO.class));

        TemplateInfo base = factory.getTemplate(REMOVED, pool);

        assertSame(pool, base.getDataStore());
        assertEquals("template-uuid", base.getUuid());
        assertEquals(Long.valueOf(10L), base.getSize());
        assertEquals("http://images/ubuntu.qcow2", base.getUri());
    }

    @Test
    public void aRemovedTemplateIsNotFoundOnAnImageStoreNorWithoutAStore() {
        assertNull(factory.getTemplate(REMOVED, store(DataStoreRole.Image)));
        assertNull(factory.getTemplate(REMOVED, (DataStore) null));
        assertNull(factory.getTemplate(REMOVED));
        assertNull("no such template", factory.getTemplate(82L, store(DataStoreRole.Primary)));
    }
}
