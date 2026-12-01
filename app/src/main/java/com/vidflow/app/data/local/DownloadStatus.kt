package com.vidflow.app.data.local

/**
 * Represents the lifecycle state of a media download task.
 */
enum class DownloadStatus {
    /**
     * Download task has been created and enqueued, awaiting worker pickup.
     */
    PENDING,

    /**
     * Media data is actively streaming and being written to disk.
     */
    DOWNLOADING,

    /**
     * Download has been paused by the user or due to network policy (e.g. Wi-Fi lost).
     */
    PAUSED,

    /**
     * Media file download finished successfully and is verified on disk.
     */
    COMPLETED,

    /**
     * Download encountered an unrecoverable error or was cancelled.
     */
    FAILED;

    /**
     * Whether the download is currently active or in-flight.
     */
    val isActive: Boolean
        get() = this == DOWNLOADING || this == PENDING
}
