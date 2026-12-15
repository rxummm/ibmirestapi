package com.example.ibmirestapi.attachment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Default storage: the bytes stay in {@code ORDER_ATTACHMENT.CONTENT} (Db2
 * BLOB), so there is no external path to manage. The service writes the content
 * to the attachment row when {@link #store} returns {@code null}.
 */
@Component
@ConditionalOnProperty(prefix = "app.attachments", name = "storage",
        havingValue = "db", matchIfMissing = true)
public class DbAttachmentStorage implements AttachmentStorage {

    @Override
    public String store(String filename, String contentType, byte[] data) {
        return null;
    }

    @Override
    public byte[] load(String path) {
        return null;
    }

    @Override
    public void delete(String path) {
        // Nothing to do: deleting the attachment row deletes the BLOB.
    }
}
