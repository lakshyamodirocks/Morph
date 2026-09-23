package com.example.core.model

import kotlinx.coroutines.flow.Flow

/**
 * Isolated low-level transport interface for model inference protocols.
 * Decouples vendor-specific network/SDK mechanisms from the core ModelProvider contract.
 */
interface ModelTransport {
    val transportName: String

    /**
     * Returns true if credentials and connectivity prerequisites are fulfilled.
     */
    fun isConfigured(apiKey: String?): Boolean

    /**
     * Executes the streaming request through this transport mechanism.
     */
    fun stream(request: ModelRequest, apiKey: String?): Flow<ModelResponseChunk>
}
