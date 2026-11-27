# Release builds are not minified yet (isMinifyEnabled = false).

# FirebaseClaimAi reads AICore error codes (BUSY, quota) from this class by name.
-keepnames class com.google.mlkit.genai.common.GenAiException
-keepclassmembers class com.google.mlkit.genai.common.GenAiException {
    public int getErrorCode();
}
