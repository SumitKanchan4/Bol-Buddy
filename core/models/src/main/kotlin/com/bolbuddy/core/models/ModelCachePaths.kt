package com.bolbuddy.core.models

import java.io.File

/**
 * Resolves deterministic on-device storage locations for downloaded offline model packs.
 */
object ModelCachePaths {
    private const val MODELS_ROOT = "models"
    private const val STAGING_ROOT = "models_staging"

    /** Returns the extracted root directory for [packId] inside [filesDir]. */
    fun packDir(filesDir: File, packId: String): File =
        File(File(filesDir, MODELS_ROOT), packId)

    /** Returns the temporary staging directory used during download and extraction. */
    fun stagingDir(filesDir: File, packId: String): File =
        File(File(filesDir, STAGING_ROOT), packId)
}
