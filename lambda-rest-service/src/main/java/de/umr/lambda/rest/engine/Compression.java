package de.umr.lambda.rest.engine;

import de.umr.chronicledb.event.store.config.ContainerConfigPojo;

/**
 * Compression codec to use when writing an event store (stream or clustered index) to disk.
 *
 * <ul>
 *   <li>{@link #LZ4}  — fast block compression; reduces disk footprint with minimal CPU overhead.</li>
 *   <li>{@link #NONE} — no compression; best for already-compressed payloads or maximum write speed.</li>
 * </ul>
 */
public enum Compression {

    LZ4(ContainerConfigPojo.CompressionType.LZ4),
    NONE(ContainerConfigPojo.CompressionType.NONE);

    final ContainerConfigPojo.CompressionType chronicleType;

    Compression(ContainerConfigPojo.CompressionType chronicleType) {
        this.chronicleType = chronicleType;
    }
}
