package org.syntheticdreams.dentalclaimfiller.ai

/**
 * AICore error codes, copied from `com.google.mlkit.genai.common.GenAiException.ErrorCode`
 * in genai-common 1.0.0-beta5 (pulled in by firebase-ai-ondevice 16.0.0-beta08). Recheck
 * the values when the on-device artifact is updated.
 */
internal object AiCoreErrorCodes {
    const val EXCEPTION_CLASS = "com.google.mlkit.genai.common.GenAiException"

    /** The request did not pass AICore's own check on the input. It fails at once, before the model runs. */
    const val REQUEST_PROCESSING_ERROR = 4
    const val NOT_AVAILABLE = 8
    const val BUSY = 9
    const val REQUEST_TOO_LARGE = 12
    const val NOT_SUPPORTED = 16
    const val PER_APP_BATTERY_USE_QUOTA_EXCEEDED = 27
    const val BACKGROUND_USE_BLOCKED = 30
    const val NEEDS_SYSTEM_UPDATE = 604
    const val AICORE_INCOMPATIBLE = -101
    const val STRUCTURED_OUTPUT_RESPONSE_ERROR = -105
    const val STRUCTURED_OUTPUT_MAX_TOKENS_ERROR = -106

    /** Null when the code is unknown or absent, so the caller can fall back. */
    fun kindOf(code: Int?): AiFailure.Kind? = when (code) {
        BUSY -> AiFailure.Kind.Busy
        PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> AiFailure.Kind.QuotaExceeded
        BACKGROUND_USE_BLOCKED -> AiFailure.Kind.BackgroundBlocked
        REQUEST_TOO_LARGE -> AiFailure.Kind.RequestTooLarge
        REQUEST_PROCESSING_ERROR -> AiFailure.Kind.InputRefused
        NOT_AVAILABLE, NOT_SUPPORTED, AICORE_INCOMPATIBLE, NEEDS_SYSTEM_UPDATE -> AiFailure.Kind.ModelUnavailable
        STRUCTURED_OUTPUT_RESPONSE_ERROR, STRUCTURED_OUTPUT_MAX_TOKENS_ERROR -> AiFailure.Kind.NoUsableAnswer
        else -> null
    }
}
