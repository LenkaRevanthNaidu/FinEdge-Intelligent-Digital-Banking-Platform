package com.finedge.customer.storage;

/** Where uploaded files are kept. Local disk now; an S3 version can replace it without other changes. */
public interface DocumentStorage {

    void save(String key, byte[] content);

    byte[] read(String key);

    void delete(String key);
}
