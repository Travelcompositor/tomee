/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.openejb.util.proxy;

import org.apache.webbeans.proxy.OwbNormalScopeProxy;
import org.junit.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;

public class ClassDefinerTest {
    @Test
    public void reuses_a_normal_scope_proxy_already_loaded_for_another_map_producer() throws IOException {
        final ClassDefiner definer = new ClassDefiner();
        final String proxyName = MapProxy.class.getName();
        try (var bytes = MapProxy.class.getResourceAsStream("/" + proxyName.replace('.', '/') + ".class")) {
            final Class<?> proxy = definer.defineAndLoad(proxyName, bytes.readAllBytes(), Map.class);
            assertThat(proxy, sameInstance(MapProxy.class));
        }
    }

    public static class MapProxy extends HashMap<String, Object> implements OwbNormalScopeProxy {
        private static final long serialVersionUID = 1L;
    }
}
