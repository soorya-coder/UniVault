package com.univault.app.data.privatevault

import kotlinx.serialization.Serializable

@Serializable
enum class PrivateVaultMediaType {
    PHOTO,
    VIDEO
}

@Serializable
data class PrivateVaultHeader(
    val version: Int = CURRENT_VERSION,
    val saltBase64: String,
    val argon2MemoryKiB: Int = DEFAULT_MEMORY_KIB,
    val argon2Iterations: Int = DEFAULT_ITERATIONS,
    val argon2Parallelism: Int = DEFAULT_PARALLELISM,
    val wrappedVmkBase64: String
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val DEFAULT_MEMORY_KIB = 19 * 1024 // 19 MiB floor (OWASP)
        const val DEFAULT_ITERATIONS = 2
        const val DEFAULT_PARALLELISM = 1
        const val MAX_MEMORY_KIB = 256 * 1024
        const val MAX_ITERATIONS = 20
        const val MAX_PARALLELISM = 8
    }
}

@Serializable
data class PrivateVaultItem(
    val id: String,
    val mediaFileName: String,
    val thumbFileName: String? = null,
    val originalName: String,
    val mimeType: String,
    val mediaType: PrivateVaultMediaType,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val addedAtMs: Long,
    val fileKeyBase64: String
)

@Serializable
data class PrivateVaultIndex(
    val version: Int = 1,
    val items: List<PrivateVaultItem> = emptyList()
)

@Serializable
data class PrivateVaultLockoutState(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long = 0L
)
