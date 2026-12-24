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

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import org.apache.openejb.AppContext;
import org.apache.openejb.assembler.classic.AppInfo;
import org.apache.openejb.cdi.CdiScanner;
import org.apache.openejb.cdi.OpenEJBBeanInfoService;
import org.apache.openejb.cdi.StartupObject;
import org.apache.openejb.jee.Beans;
import org.apache.openejb.jee.EjbJar;
import org.apache.openejb.jee.oejb3.OpenejbJar;
import org.apache.openejb.loader.SystemInstance;
import org.apache.webbeans.config.WebBeansContext;
import org.apache.webbeans.spi.BeanArchiveService;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

public class IndexedCdiScannerTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void preserves_inherited_scopes_and_checks_duplicate_or_unindexed_classes_at_runtime() throws Exception {
        final var result = scan("ANNOTATED", true);
        assertThat(result.beans(), is(Set.of(InheritedBean.class, UnindexedBean.class)));
        assertThat(result.requested(), is(Set.of(InheritedBean.class.getName(), UnindexedBean.class.getName(), Duplicate.class.getName())));
    }

    @Test
    public void all_mode_preserves_classes_without_bean_annotations() throws Exception {
        final var result = scan("ALL", true);
        assertThat(result.beans(), is(Set.of(InheritedBean.class, UnindexedBean.class, Duplicate.class, Plain.class, Data.class, Choice.class)));
    }

    @Test
    public void without_the_module_option_the_loader_still_sees_every_class() throws Exception {
        final var result = scan("ANNOTATED", false);
        assertThat(result.beans(), is(Set.of(InheritedBean.class, UnindexedBean.class)));
        assertThat(result.requested().size(), is(6));
    }

    private Result scan(final String mode, final boolean indexed) throws Exception {
        final List<String> names = List.of(InheritedBean.class.getName(), UnindexedBean.class.getName(), Duplicate.class.getName(),
                Plain.class.getName(), Data.class.getName(), Choice.class.getName());
        final Set<String> requested = new HashSet<>();
        final ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            public Class<?> loadClass(final String name) throws ClassNotFoundException {
                if (names.contains(name)) {
                    requested.add(name);
                }
                return super.loadClass(name);
            }
        };
        final URL root = directory(InheritedBean.class, Duplicate.class, Plain.class, Data.class, Choice.class);
        final var archive = new WebappAggregatedArchive(loader, Map.of(), List.of(root, directory(Duplicate.class)));
        final EjbModule module = new EjbModule(new EjbJar("web"), new OpenejbJar());
        module.setWebapp(true);
        module.setFinder(new FinderFactory.ModuleLimitedFinder(new FinderFactory.OpenEJBAnnotationFinder(archive)));
        if (indexed) {
            module.getOpenejbJar().getProperties().setProperty("openejb.cdi.use-annotation-index", "true");
        }
        final Beans beans = new Beans();
        beans.setVersion("4.0");
        beans.setBeanDiscoveryMode(mode);
        beans.setUri(root.toExternalForm());
        beans.getManagedClasses().put(root, names);
        module.setBeans(beans);
        final AppInfo app = new AppInfo();
        app.webAppAlone = true;
        app.ejbJars.add(new EjbJarInfoBuilder().buildInfo(module));
        final var archives = new OpenEJBBeanInfoService();
        final var context = new WebBeansContext(Map.of(BeanArchiveService.class, archives), new Properties());
        final AppContext application = new AppContext("test", SystemInstance.get(), loader, null, null, true);
        application.setWebBeansContext(context);
        final CdiScanner scanner = new CdiScanner();
        scanner.setContext(context);
        requested.clear();
        scanner.init(new StartupObject(application, app, List.of()));
        return new Result(scanner.getBeanClassesPerBda().get(archives.getBeanArchiveInformation(root)), requested);
    }

    private URL directory(final Class<?>... types) throws IOException {
        final var root = folder.newFolder().toPath();
        for (final Class<?> type : types) {
            final String path = type.getName().replace('.', '/') + ".class";
            final var file = root.resolve(path);
            Files.createDirectories(file.getParent());
            try (var bytes = type.getResourceAsStream("/" + path)) {
                Files.copy(bytes, file);
            }
        }
        return root.toUri().toURL();
    }

    private record Result(Set<Class<?>> beans, Set<String> requested) {
    }

    @ApplicationScoped
    public static class Parent {
    }

    public static class InheritedBean extends Parent {
    }

    @Dependent
    public static class UnindexedBean {
    }

    public static class Plain {
    }

    public static class Duplicate {
    }

    public record Data(String name) {
    }

    public enum Choice {
        ONE
    }
}
