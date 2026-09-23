package com.example.core.security

/**
 * Risk classification for capabilities and operations.
 */
enum class RiskLevel {
    /** Read-only or safe local operations (e.g. pure reasoning, local time) */
    SAFE,

    /** Low-impact operations (e.g. flashlight, reading app-private workspace) */
    LOW,

    /** Operations modifying workspace, capturing media, or invoking external networks */
    MEDIUM,

    /** High-risk operations (e.g. deleting files, terminal commands, screen capture) */
    HIGH,

    /** Critical operations affecting device configuration or system UI */
    CRITICAL
}
