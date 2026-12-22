package com.smattme;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.*;
import java.util.Properties;
import java.util.logging.Logger;

public class MysqlBackup4JBigIntTest {

    private static final long BIG_VALUE = 1770253965515L;

    @Test
    void givenBigIntValueOutsideIntRange_whenExportingTable_thenValueIsWrittenAsLong(@TempDir Path tempDir) throws Exception {
        Properties properties = new Properties();
        properties.setProperty(MysqlExportService.DB_NAME, "testdb");
        properties.setProperty(MysqlExportService.DB_USERNAME, "user");
        properties.setProperty(MysqlExportService.JDBC_CONNECTION_STRING, "jdbc:fakebigint:test");
        properties.setProperty(MysqlExportService.JDBC_DRIVER_NAME, FakeBigIntDriver.class.getName());
        properties.setProperty(MysqlExportService.TEMP_DIR, tempDir.toString());

        MysqlExportService service = new MysqlExportService(properties);
        service.export();

        String sql = service.getGeneratedSql();
        Assertions.assertTrue(sql.contains("INSERT INTO `scheduler_state`"),
                "expected the export to include the table's INSERT statement, got:\n" + sql);
        Assertions.assertTrue(sql.contains(String.valueOf(BIG_VALUE)),
                "expected the BIGINT value to be written as a long, got:\n" + sql);
    }

    public static class FakeBigIntDriver implements Driver {
        static {
            try {
                DriverManager.registerDriver(new FakeBigIntDriver());
            } catch (SQLException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        @Override
        public Connection connect(String url, Properties info) {
            if (!acceptsURL(url)) {
                return null;
            }
            return proxy(Connection.class, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "createStatement":
                        return fakeStatement();
                    case "close":
                        return null;
                    default:
                        return defaultValue(method.getReturnType());
                }
            });
        }

        @Override
        public boolean acceptsURL(String url) {
            return url != null && url.startsWith("jdbc:fakebigint:");
        }

        @Override
        public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
            return new DriverPropertyInfo[0];
        }

        @Override
        public int getMajorVersion() {
            return 1;
        }

        @Override
        public int getMinorVersion() {
            return 0;
        }

        @Override
        public boolean jdbcCompliant() {
            return false;
        }

        @Override
        public Logger getParentLogger() {
            return Logger.getGlobal();
        }
    }

    private static Statement fakeStatement() {
        return proxy(Statement.class, (proxy, method, args) -> {
            if ("executeQuery".equals(method.getName())) {
                String query = (String) args[0];
                if (query.startsWith("SHOW TABLE STATUS")) {
                    return singleColumnResultSet("Name", "Comment", "scheduler_state", "TABLE");
                }
                if (query.startsWith("SHOW CREATE TABLE")) {
                    return singleColumnResultSet(null, null, "scheduler_state",
                            "CREATE TABLE `scheduler_state` (`ID` int, `LAST_CHECKIN_TIME` bigint)");
                }
                if (query.startsWith("SELECT * FROM `scheduler_state`")) {
                    return dataResultSet();
                }
                return emptyResultSet();
            }
            return defaultValue(method.getReturnType());
        });
    }

    private static ResultSet dataResultSet() {
        boolean[] first = {true};
        boolean[] afterLast = {false};
        int[][] row = {{0}};
        return proxy(ResultSet.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "last":
                    row[0][0] = 1;
                    afterLast[0] = false;
                    first[0] = false;
                    return true;
                case "getRow":
                    return row[0][0];
                case "beforeFirst":
                    row[0][0] = 0;
                    afterLast[0] = false;
                    first[0] = true;
                    return null;
                case "next":
                    if (row[0][0] == 0) {
                        row[0][0] = 1;
                        afterLast[0] = false;
                        first[0] = true;
                        return true;
                    }
                    row[0][0] = 2;
                    afterLast[0] = true;
                    return false;
                case "isLast":
                    return afterLast[0];
                case "getMetaData":
                    return dataMetaData();
                case "getObject": {
                    int index = (Integer) args[0];
                    if (index == 1) {
                        return 7;
                    }
                    return BIG_VALUE;
                }
                case "getInt": {
                    int index = (Integer) args[0];
                    if (index == 1) {
                        return 7;
                    }
                    throw new SQLDataException("Value '" + BIG_VALUE
                            + "' is outside of valid range for type java.lang.Integer");
                }
                case "getLong": {
                    int index = (Integer) args[0];
                    if (index == 1) {
                        return 7L;
                    }
                    return BIG_VALUE;
                }
                case "close":
                    return null;
                default:
                    return defaultValue(method.getReturnType());
            }
        });
    }

    private static ResultSetMetaData dataMetaData() {
        return proxy(ResultSetMetaData.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getColumnCount":
                    return 2;
                case "getColumnName":
                case "getColumnLabel": {
                    int index = (Integer) args[0];
                    return index == 1 ? "ID" : "LAST_CHECKIN_TIME";
                }
                case "getColumnType": {
                    int index = (Integer) args[0];
                    return index == 1 ? Types.INTEGER : Types.BIGINT;
                }
                case "getColumnTypeName": {
                    int index = (Integer) args[0];
                    return index == 1 ? "INT" : "BIGINT";
                }
                default:
                    return defaultValue(method.getReturnType());
            }
        });
    }

    private static ResultSet singleColumnResultSet(String nameLabel, String commentLabel, String name, String comment) {
        int[] row = {0};
        return proxy(ResultSet.class, (proxy, method, args) -> {
            switch (method.getName()) {
                case "next":
                    if (row[0] == 0) {
                        row[0] = 1;
                        return true;
                    }
                    return false;
                case "getString": {
                    Object col = args[0];
                    if (col instanceof String) {
                        if ("Name".equals(col)) {
                            return name;
                        }
                        if ("Comment".equals(col)) {
                            return comment;
                        }
                        return null;
                    }
                    int index = (Integer) col;
                    if (index == 1) {
                        return name;
                    }
                    if (index == 2) {
                        return comment;
                    }
                    return null;
                }
                case "getMetaData":
                    return proxy(ResultSetMetaData.class, (p2, m2, a2) -> {
                        if ("getColumnCount".equals(m2.getName())) {
                            return 2;
                        }
                        return defaultValue(m2.getReturnType());
                    });
                default:
                    return defaultValue(method.getReturnType());
            }
        });
    }

    private static ResultSet emptyResultSet() {
        return proxy(ResultSet.class, (proxy, method, args) -> {
            if ("next".equals(method.getName())) {
                return false;
            }
            if ("getMetaData".equals(method.getName())) {
                return proxy(ResultSetMetaData.class, (p2, m2, a2) -> {
                    if ("getColumnCount".equals(m2.getName())) {
                        return 2;
                    }
                    return defaultValue(m2.getReturnType());
                });
            }
            return defaultValue(method.getReturnType());
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> iface, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, handler);
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return (char) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == double.class) {
            return 0d;
        }
        return null;
    }
}
