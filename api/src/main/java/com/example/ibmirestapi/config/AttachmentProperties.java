package com.example.ibmirestapi.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Where order attachment binaries are kept: the Db2 BLOB column (default),
 * an IFS directory on IBM i, or a local directory for development and tests.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.attachments")
public class AttachmentProperties {

    /** db | ifs | local */
    private String storage = "db";

    private String ifsDir = "/home/ibmiapi/attachments";

    /**
     * Server registry entry whose host and account are used for the IFS
     * connection. When empty the server of the current request is used.
     */
    private String ifsServer;

    private String localDir = "./data/attachments";
}
