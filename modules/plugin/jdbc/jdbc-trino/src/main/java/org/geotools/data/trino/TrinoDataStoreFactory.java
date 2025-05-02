package org.geotools.data.trino;

import org.geotools.api.data.DataStore;
import org.geotools.api.data.Parameter;
import org.geotools.jdbc.JDBCDataStoreFactory;
import org.geotools.jdbc.SQLDialect;
import org.geotools.util.SimpleInternationalString;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;

public class TrinoDataStoreFactory extends JDBCDataStoreFactory {
    public static final String DBTYPE = "trino";
    public static final String HOST = "host";
    public static final String PORT = "port";
    public static final String CATALOG = "catalog";
    public static final String SCHEMA = "schema";
    public static final String USER = "user";
    public static final String PASSWORD = "password";

    public static final Parameter<String> DBTYPE_PARAM = new Parameter<>(DBTYPE, String.class, "Type", true, "trino", null, null, null);
    public static final Parameter<String> HOST_PARAM = new Parameter<>(HOST, String.class, "Trino coordinator hostname/IP", true, null, null, null, null);
    public static final Parameter<Integer> PORT_PARAM = new Parameter<>(PORT, Integer.class, "Trino coordinator port", true, 8080, null, null, null);
    public static final Parameter<String> CATALOG_PARAM = new Parameter<>(
            CATALOG,
            String.class,
            "Trino catalog",
            true,
            null,
            Collections.singletonMap(Parameter.LEVEL, "program"));
    public static final Parameter<String> SCHEMA_PARAM = new Parameter<>(SCHEMA, String.class, "Trino schema within the catalog", true, null, null, null, null);
    public static final Parameter<String> USER_PARAM = new Parameter<>(USER, String.class, "Trino username", true, null, null, null, null);
    public static final Parameter<String> PASSWORD_PARAM = new Parameter<>(PASSWORD, String.class, "Trino password", true, null, null, null, Collections.singletonMap(Parameter.IS_PASSWORD, Boolean.TRUE));

    @Override
    protected String getDatabaseID() {
        return DBTYPE;
    }

    @Override
    protected String getDriverClassName() {
        return "io.trino.jdbc.TrinoDriver";
    }

    @Override
    protected String getValidationQuery() {
        return "SHOW CATALOGS";
    }

    @Override
    protected SQLDialect createSQLDialect(JDBCDataStore dataStore) {
        return new TrinoDialect(dataStore);
    }

    @Override
    protected String getJDBCUrl(Map<String, ?> params) throws IOException {
        String host = (String) HOST_PARAM.lookUp(params);
        Integer port = (Integer) PORT_PARAM.lookUp(params);
        String catalog = (String) CATALOG_PARAM.lookUp(params);
        String schema = (String) SCHEMA_PARAM.lookUp(params);

        return String.format("jdbc:trino://%s:%d/%s/%s", host, port, catalog, schema);
    }

    @Override
    protected void setupParameters(Map<String, Object> parameters) {
        super.setupParameters(parameters);
        parameters.put(DBTYPE_PARAM.key, DBTYPE);
        parameters.put(CATALOG_PARAM.key, CATALOG_PARAM);
    }

    @Override
    protected DataStore createDataStoreInternal(JDBCDataStore dataStore, Map<String, ?> params) throws IOException {
        // Configure the JDBCDataStore with Trino-specific settings
        dataStore.setDatabaseSchema((String) SCHEMA_PARAM.lookUp(params));
        return dataStore;
    }
} 