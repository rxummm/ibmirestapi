package com.example.ibmirestapi.attachment;

/**
 * Binary storage for order attachments. Implementations are selected with
 * {@code app.attachments.storage}.
 */
public interface AttachmentStorage {

    /**
     * Stores the bytes and returns an opaque location to keep in
     * {@code ORDER_ATTACHMENT.STORAGE_PATH}. A {@code null} result means the
     * bytes stay in the attachment row itself (Db2 BLOB mode).
     */
    String store(String filename, String contentType, byte[] data);

    byte[] load(String path);

    void delete(String path);
}
