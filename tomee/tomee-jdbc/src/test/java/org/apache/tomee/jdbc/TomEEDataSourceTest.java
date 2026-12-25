/**
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.tomee.jdbc;

import org.apache.tomee.jdbc.TomEEDataSourceCreator.TomEEDataSource;
import org.hsqldb.jdbc.JDBCDataSource;
import org.hsqldb.jdbc.JDBCDriver;
import org.junit.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TomEEDataSourceTest {
    @Test
    public void protectsDriverConfigurationAndKeepsThePoolClosedAfterDestroy() throws Throwable {
        final TomEEDataSourceCreator creator = new TomEEDataSourceCreator();
        final Properties properties = properties();
        properties.setProperty("JdbcDriver", "org.hsqldb.jdbcDriver");
        properties.setProperty("JdbcUrl", "jdbc:hsqldb:mem:driverPool");
        properties.setProperty("username", "sa");
        properties.setProperty("password", "");

        final TomEEDataSource ds = (TomEEDataSource) creator.pool("driverPool", "org.hsqldb.jdbcDriver", properties);
        try {
            ds.getPoolProperties().setUrl("jdbc:invalid:");
            ds.setPassword("not-the-database-password");
            ds.setMaxActive(5);
            ds.getPool().getPoolProperties().setMaxActive(6);
            assertEquals(2, ds.getMaxActive());
            assertEquals(2, ds.getPool().getPoolProperties().getMaxActive());
            try (Connection connection = ds.getConnection()) {
                assertTrue(connection.isValid(1));
            }
        } finally {
            creator.destroy(ds);
        }

        assertThrows(SQLException.class, ds::getConnection);
        assertEquals(2, ds.getMaxActive());
    }

    @Test
    public void protectsPoolSettingsButAllowsTheBackingDataSourceToBeSet() throws Throwable {
        final JDBCDataSource database = new JDBCDataSource();
        database.setUrl("jdbc:hsqldb:mem:suppliedPool");
        database.setUser("sa");
        database.setPassword("");
        final TomEEDataSourceCreator creator = new TomEEDataSourceCreator();
        final TomEEDataSource ds = (TomEEDataSource) creator.pool("suppliedPool", new JDBCDataSource(), properties());
        try {
            ds.setDataSource(database);
            ds.getPoolProperties().setMaxWait(50);
            ds.setMaxIdle(1);
            assertSame(database, ds.getPool().getPoolProperties().getDataSource());
            assertEquals(3000, ds.getMaxWait());
            assertEquals(2, ds.getMaxIdle());
            try (Connection connection = ds.getConnection()) {
                assertTrue(connection.isValid(1));
            }
        } finally {
            creator.destroy(ds);
        }
    }

    @Test
    public void retriesAfterTheDatabaseWasUnavailableAtStartup() throws Throwable {
        final String url = "jdbc:hsqldb:mem:retryPool";
        final Properties properties = properties();
        properties.setProperty("JdbcDriver", "org.hsqldb.jdbcDriver");
        properties.setProperty("JdbcUrl", url + ";ifexists=true");
        properties.setProperty("InitialSize", "1");
        properties.setProperty("username", "sa");
        properties.setProperty("password", "");

        final TomEEDataSourceCreator creator = new TomEEDataSourceCreator();
        final TomEEDataSource ds = (TomEEDataSource) creator.pool("retryPool", "org.hsqldb.jdbcDriver", properties);
        try (Connection database = DriverManager.getConnection(url, "sa", "");
             Connection connection = ds.getConnection()) {
            assertTrue(connection.isValid(1));
            ds.setMaxActive(5);
            assertEquals(2, ds.getMaxActive());
        } finally {
            creator.destroy(ds);
        }
    }

    @Test
    public void usesTheJdbcDriverVisibleToTheApplication() throws Throwable {
        final Properties properties = properties();
        properties.setProperty("JdbcDriver", JDBCDriver.class.getName());
        properties.setProperty("JdbcUrl", "jdbc:hsqldb:mem:applicationDriver");
        properties.setProperty("username", "sa");
        properties.setProperty("password", "");

        final TomEEDataSourceCreator creator = new TomEEDataSourceCreator();
        final TomEEDataSource ds = (TomEEDataSource) creator.pool("applicationDriver", JDBCDriver.class.getName(), properties);
        final Thread thread = Thread.currentThread();
        final ClassLoader original = thread.getContextClassLoader();
        final URL driverJar = JDBCDriver.class.getProtectionDomain().getCodeSource().getLocation();
        try (URLClassLoader application = new URLClassLoader(new URL[]{driverJar}, ClassLoader.getPlatformClassLoader())) {
            thread.setContextClassLoader(application);
            try (Connection connection = ds.getConnection()) {
                assertSame(application, connection.getMetaData().getClass().getClassLoader());
            } finally {
                thread.setContextClassLoader(original);
            }
        } finally {
            creator.destroy(ds);
        }
    }

    private static Properties properties() {
        final Properties properties = new Properties();
        properties.setProperty("InitialSize", "0");
        properties.setProperty("MinIdle", "0");
        properties.setProperty("MaxActive", "2");
        properties.setProperty("MaxIdle", "2");
        properties.setProperty("MaxWait", "3000");
        return properties;
    }
}
