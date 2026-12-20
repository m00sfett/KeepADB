package de.hohnepeople.keepadb.endpoint.discovery;

/** Allows discovery tests to track lock ownership even when Android methods are stubbed. */
public interface KeepADBMulticastLock {
    void acquire();

    void release();

    boolean isHeld();
}
