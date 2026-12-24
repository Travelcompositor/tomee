/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.catalina.startup;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import org.apache.catalina.webresources.FileResource;
import org.apache.catalina.webresources.StandardRoot;
import org.apache.openejb.assembler.classic.ClassListInfo;
import org.apache.openejb.assembler.classic.WebAppInfo;
import org.apache.tomcat.util.descriptor.web.WebXml;
import org.apache.tomee.catalina.TomcatWebAppBuilder;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.class)
public class OpenEJBContextConfigTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Mock
    private TomcatWebAppBuilder.StandardContextInfo context;

    @Test
    public void only_processes_an_existing_resource_in_the_matching_module() throws IOException {
        final File module = folder.newFolder("module");
        final File sibling = folder.newFolder("module-other");
        final OpenEJBContextConfig config = deployment(module, servletFile(module));
        assertThat(scan(config, sibling).isEmpty(), is(true));
        assertThat(scan(config, new File(module, "missing")).isEmpty(), is(true));
        assertThat(scan(config, folder.newFolder("module", "nested")), is(Map.of("/sample", "sample")));
        assertThat(scan(config, module).isEmpty(), is(true));
    }

    @Test
    public void matches_individual_classes_in_the_shared_web_inf_classes_directory() throws IOException {
        final File classes = folder.newFolder("WEB-INF", "classes");
        final File servlet = servletFile(classes);
        final OpenEJBContextConfig config = deployment(classes, servlet);
        assertThat(scan(config, classes).isEmpty(), is(true));
        assertThat(scan(config, servlet), is(Map.of("/sample", "sample")));
    }

    private OpenEJBContextConfig deployment(final File root, final File servlet) {
        final WebAppInfo web = new WebAppInfo();
        final ClassListInfo classes = new ClassListInfo();
        classes.name = root.toURI().toASCIIString();
        classes.list.add(servlet.toURI().toASCIIString());
        web.webAnnotatedClasses.add(classes);
        when(context.get()).thenReturn(web);
        return new OpenEJBContextConfig(context);
    }

    private File servletFile(final File root) throws IOException {
        final File servlet = new File(root, "Sample.class");
        try (var bytes = Sample.class.getResourceAsStream("/" + Sample.class.getName().replace('.', '/') + ".class")) {
            Files.copy(bytes, servlet.toPath());
        }
        return servlet;
    }

    private Map<String, String> scan(final OpenEJBContextConfig config, final File file) {
        final WebXml fragment = new WebXml();
        config.processAnnotationsWebResource(new FileResource(new StandardRoot(), "/" + file.getName(), file, true, null), fragment, false, new HashMap<>());
        return fragment.getServletMappings();
    }

    @WebServlet(name = "sample", value = "/sample")
    public static class Sample extends HttpServlet {
        private static final long serialVersionUID = 1L;
    }
}
