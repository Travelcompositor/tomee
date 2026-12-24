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


package org.apache.openejb.config;

import jakarta.enterprise.context.Dependent;
import org.apache.openejb.AppContext;
import org.apache.openejb.assembler.classic.AppInfo;
import org.apache.openejb.assembler.classic.BeansInfo;
import org.apache.openejb.assembler.classic.EjbJarInfo;
import org.apache.openejb.cdi.CdiScanner;
import org.apache.openejb.cdi.OpenEJBBeanInfoService;
import org.apache.openejb.cdi.StartupObject;
import org.apache.openejb.loader.SystemInstance;
import org.apache.webbeans.config.WebBeansContext;
import org.apache.webbeans.spi.BeanArchiveService;
import org.junit.Test;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

public class CdiScannerTest {
    @Test
    public void annotated_archive_does_not_resolve_field_types_of_non_beans() throws IOException {
        try (var loader = new ArchiveLoader()) {
            scan(loader, "ANNOTATED");
            assertThat(loader.plainDependencyRequested, is(false));
            assertThat(loader.beanDependencyRequested, is(true));
        }
    }

    @Test
    public void all_archive_checks_dependencies_even_without_a_bean_annotation() throws IOException {
        try (var loader = new ArchiveLoader()) {
            scan(loader, "ALL");
            assertThat(loader.plainDependencyRequested, is(true));
            assertThat(loader.beanDependencyRequested, is(true));
        }
    }

    private void scan(final ClassLoader loader, final String mode) throws IOException {
        final OpenEJBBeanInfoService archives = new OpenEJBBeanInfoService();
        final WebBeansContext context = new WebBeansContext(Map.of(BeanArchiveService.class, archives), new Properties());
        final AppContext application = new AppContext("test", SystemInstance.get(), loader, null, null, true);
        application.setWebBeansContext(context);
        final AppInfo app = new AppInfo();
        final EjbJarInfo jar = new EjbJarInfo();
        app.ejbJars.add(jar);
        jar.beans = new BeansInfo();
        jar.beans.version = "4.0";
        jar.beans.discoveryMode = mode;
        final BeansInfo.BDAInfo archive = new BeansInfo.BDAInfo();
        archive.discoveryMode = mode;
        archive.uri = URI.create("file:/test/beans.xml");
        archive.managedClasses.addAll(List.of(Plain.class.getName(), BrokenBean.class.getName(), ValidBean.class.getName()));
        jar.beans.bdas.add(archive);
        jar.beans.startupClasses.addAll(archive.managedClasses);
        final CdiScanner scanner = new CdiScanner();
        scanner.setContext(context);
        scanner.init(new StartupObject(application, app, List.of()));

        final var discovered = scanner.getBeanClassesPerBda().get(archives.getBeanArchiveInformation(archive.uri.toURL()));
        assertThat(discovered, is(Set.<Class<?>>of(ValidBean.class)));
        assertThat(scanner.getStartupClasses(), is(discovered));
    }

    public static class Plain {
        public PlainDependency field;
    }

    public static class PlainDependency {
    }

    @Dependent
    public static class BrokenBean {
        public BeanDependency field;
    }

    public static class BeanDependency {
    }

    @Dependent
    public static class ValidBean {
    }

    private static class ArchiveLoader extends URLClassLoader {
        private boolean plainDependencyRequested;
        private boolean beanDependencyRequested;

        ArchiveLoader() {
            super(new URL[]{CdiScannerTest.class.getProtectionDomain().getCodeSource().getLocation()}, CdiScannerTest.class.getClassLoader());
        }

        @Override
        public Class<?> loadClass(final String name) throws ClassNotFoundException {
            if (name.equals(Plain.class.getName()) || name.equals(BrokenBean.class.getName())) {
                return findClass(name);
            }
            if (name.equals(PlainDependency.class.getName())) {
                plainDependencyRequested = true;
                throw new ClassNotFoundException(name);
            }
            if (name.equals(BeanDependency.class.getName())) {
                beanDependencyRequested = true;
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name);
        }
    }
}
