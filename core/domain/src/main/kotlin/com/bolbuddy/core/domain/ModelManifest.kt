package com.bolbuddy.core.domain

import kotlinx.serialization.Serializable

/**
 * Metadata describing a downloadable offline AI model pack hosted on GitHub Releases.
 */
@Serializable
data class ModelPackInfo(
    val id: String,
    val name: String,
    val language: String,
    val version: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val license: String,
    val noticeText: String,
)

/**
 * Root catalog of downloadable model packs for BolBuddy.
 */
@Serializable
data class ModelManifest(
    val schemaVersion: Int,
    val packs: List<ModelPackInfo>,
)
