package com.example.ibmirestapi.config;

import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

/**
 * Routes each connection request to the pool of the IBM i server selected
 * for the current request (see {@link ServerContext}).
 */
public class ServerRoutingDataSource extends AbstractRoutingDataSource {

    @Override
    protected Object determineCurrentLookupKey() {
        return ServerContext.get();
    }
}
