package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.ibmirestapi.attachment.AttachmentStorage;
import com.example.ibmirestapi.exception.ApiException;
import com.example.ibmirestapi.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Order attachments: metadata listing, upload (single file, max 1 MB),
 * binary download and delete.
 */
@Service
@RequiredArgsConstructor
public class OrderAttachmentService {

    public static final long MAX_FILE_SIZE = 1024 * 1024;

    private static final List<String> METADATA_COLUMNS =
            List.of("ID", "ORDER_ID", "FILENAME", "CONTENT_TYPE", "FILE_SIZE", "UPLOADED_BY", "UPLOADED_AT");

    private final OrderAttachmentMapper orderAttachmentMapper;
    private final AttachmentStorage attachmentStorage;

    public List<OrderAttachment> list(Integer orderId) {
        QueryWrapper<OrderAttachment> wrapper = new QueryWrapper<>();
        wrapper.select(METADATA_COLUMNS.toArray(new String[0]))
                .eq("ORDER_ID", orderId)
                .orderByAsc("UPLOADED_AT");
        return orderAttachmentMapper.selectList(wrapper);
    }

    public OrderAttachment upload(Integer orderId, MultipartFile file, String uploadedBy) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "file is required");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "file must be at most " + MAX_FILE_SIZE + " bytes");
        }
        String filename = sanitizeFilename(file.getOriginalFilename());
        if (!StringUtils.hasText(filename)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "file name is required");
        }

        OrderAttachment attachment = new OrderAttachment();
        attachment.setId(UUID.randomUUID().toString());
        attachment.setOrderId(orderId);
        attachment.setFilename(filename.length() > 120 ? filename.substring(0, 120) : filename);
        attachment.setContentType(StringUtils.hasText(file.getContentType())
                ? file.getContentType() : "application/octet-stream");
        attachment.setFileSize((int) file.getSize());
        attachment.setUploadedBy(uploadedBy == null ? null
                : uploadedBy.substring(0, Math.min(uploadedBy.length(), 10)));
        attachment.setUploadedAt(LocalDateTime.now());

        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.IBM_I_ERROR, "Unable to read the uploaded file", e);
        }
        String storagePath = attachmentStorage.store(
                attachment.getFilename(), attachment.getContentType(), data);
        attachment.setStoragePath(storagePath);
        if (storagePath == null) {
            // Db2 BLOB mode: the bytes stay in the attachment row.
            attachment.setContent(data);
        }

        orderAttachmentMapper.insert(attachment);
        return attachment;
    }

    /** The attachment, verified to belong to the given order. */
    public OrderAttachment get(Integer orderId, String attachmentId) {
        OrderAttachment attachment = orderAttachmentMapper.selectById(attachmentId);
        if (attachment == null || !orderId.equals(attachment.getOrderId())) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "Attachment not found: " + attachmentId);
        }
        return attachment;
    }

    /** The bytes plus the original file name and content type, for download. */
    public DownloadedAttachment download(Integer orderId, String attachmentId) {
        OrderAttachment attachment = get(orderId, attachmentId);
        byte[] data = StringUtils.hasText(attachment.getStoragePath())
                ? attachmentStorage.load(attachment.getStoragePath())
                : attachment.getContent();
        if (data == null) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Attachment content is missing");
        }
        return new DownloadedAttachment(
                attachment.getFilename(), attachment.getContentType(), data);
    }

    public void delete(Integer orderId, String attachmentId) {
        OrderAttachment attachment = get(orderId, attachmentId);
        orderAttachmentMapper.deleteById(attachmentId);
        if (StringUtils.hasText(attachment.getStoragePath())) {
            attachmentStorage.delete(attachment.getStoragePath());
        }
    }

    private String sanitizeFilename(String filename) {
        if (filename == null) {
            return null;
        }
        String name = filename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        return name.trim();
    }

    public static final class DownloadedAttachment {
        private final String filename;
        private final String contentType;
        private final byte[] content;

        public DownloadedAttachment(String filename, String contentType, byte[] content) {
            this.filename = filename;
            this.contentType = contentType;
            this.content = content;
        }

        public String getFilename() {
            return filename;
        }

        public String getContentType() {
            return contentType;
        }

        public byte[] getContent() {
            return content;
        }
    }
}
