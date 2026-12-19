package com.example.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.json.JSONObject
import java.io.File

private const val TAG = "FirebaseConfigImporter"
private const val SAVED_CONFIG_FILE = "google_services_runtime.json"

data class FirebaseConfigStatus(
    val isInitialized: Boolean,
    val projectId: String?,
    val isImportedFromUser: Boolean,
    val packageMatched: Boolean = true
)

object FirebaseConfigImporter {

    private fun savedFile(context: Context): File =
        File(context.applicationContext.filesDir, SAVED_CONFIG_FILE)

    fun getStatus(context: Context): FirebaseConfigStatus {
        val apps = FirebaseApp.getApps(context.applicationContext)
        val projectId = apps.firstOrNull()?.options?.projectId
        val hasSaved = savedFile(context).exists()
        return FirebaseConfigStatus(
            isInitialized = apps.isNotEmpty(),
            projectId = projectId,
            isImportedFromUser = hasSaved
        )
    }

    /**
     * Attempts to initialize FirebaseApp from a previously imported google-services.json
     * when the default build-time google-services.json resources are absent.
     */
    fun tryInitializeFromSavedJson(context: Context, intent: Intent? = null): Boolean {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            return true
        }
        val file = savedFile(appContext)
        if (!file.exists()) return false
        return try {
            val raw = file.readText()
            val parsed = parseOptions(appContext.packageName, raw)
            if (parsed.isSuccess) {
                val (options, _) = parsed.getOrThrow()
                if (FirebaseApp.getApps(appContext).isEmpty()) {
                    FirebaseApp.initializeApp(appContext, options)
                }
                configureAppCheck(context, intent)
                Log.d(TAG, "Firebase initialized from imported JSON (project=${options.projectId}).")
                true
            } else {
                Log.w(TAG, "Saved Firebase JSON failed validation.")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase from saved JSON", e)
            false
        }
    }

    fun readJsonFromUri(context: Context, uri: Uri): Result<String> {
        return try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text.isNullOrBlank()) {
                Result.failure(IllegalArgumentException("Selected file is empty."))
            } else {
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Could not read selected file: ${e.localizedMessage}"))
        }
    }

    /**
     * Validates, persists securely in app-private storage, and immediately initializes FirebaseApp + App Check.
     */
    fun importAndInitialize(
        context: Context,
        rawJson: String,
        intent: Intent? = null
    ): Result<FirebaseConfigStatus> {
        val appContext = context.applicationContext
        val parsed = parseOptions(appContext.packageName, rawJson)
        if (parsed.isFailure) {
            return Result.failure(parsed.exceptionOrNull() ?: IllegalArgumentException("Invalid google-services.json"))
        }

        val (options, packageMatched) = parsed.getOrThrow()
        return try {
            // Persist trimmed JSON in app-private internal storage
            savedFile(appContext).writeText(rawJson.trim())

            val existingApps = FirebaseApp.getApps(appContext)
            if (existingApps.isEmpty()) {
                FirebaseApp.initializeApp(appContext, options)
            } else {
                // Re-initialize default app if user replaced config with a different project
                val current = existingApps.first()
                if (current.options.projectId != options.projectId ||
                    current.options.applicationId != options.applicationId
                ) {
                    current.delete()
                    FirebaseApp.initializeApp(appContext, options)
                }
            }

            configureAppCheck(context, intent)

            Result.success(
                FirebaseConfigStatus(
                    isInitialized = FirebaseApp.getApps(appContext).isNotEmpty(),
                    projectId = options.projectId,
                    isImportedFromUser = true,
                    packageMatched = packageMatched
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save/initialize imported Firebase config", e)
            Result.failure(IllegalStateException("Initialization failed: ${e.localizedMessage}"))
        }
    }

    fun clearImportedConfig(context: Context): FirebaseConfigStatus {
        val appContext = context.applicationContext
        val file = savedFile(appContext)
        if (file.exists()) {
            file.delete()
        }
        return getStatus(appContext)
    }

    private fun parseOptions(
        expectedPackage: String,
        rawJson: String
    ): Result<Pair<FirebaseOptions, Boolean>> {
        return try {
            val root = JSONObject(rawJson.trim())
            val projectInfo = root.optJSONObject("project_info")
                ?: return Result.failure(IllegalArgumentException("Missing 'project_info' in google-services.json."))

            val projectId = projectInfo.optString("project_id").trim()
            val projectNumber = projectInfo.optString("project_number").trim()
            val storageBucket = projectInfo.optString("storage_bucket").trim()
            if (projectId.isBlank()) {
                return Result.failure(IllegalArgumentException("Missing 'project_info.project_id'."))
            }

            val clients = root.optJSONArray("client")
                ?: return Result.failure(IllegalArgumentException("Missing 'client' array in google-services.json."))
            if (clients.length() == 0) {
                return Result.failure(IllegalArgumentException("'client' array is empty."))
            }

            var chosen: JSONObject? = null
            var matched = false
            for (i in 0 until clients.length()) {
                val c = clients.getJSONObject(i)
                val pkg = c.optJSONObject("client_info")
                    ?.optJSONObject("android_client_info")
                    ?.optString("package_name")
                    .orEmpty()
                if (pkg == expectedPackage) {
                    chosen = c
                    matched = true
                    break
                }
            }
            if (chosen == null) {
                chosen = clients.getJSONObject(0)
            }

            val appId = chosen.optJSONObject("client_info")
                ?.optString("mobilesdk_app_id")
                ?.trim()
                .orEmpty()
            val apiKey = chosen.optJSONArray("api_key")
                ?.optJSONObject(0)
                ?.optString("current_key")
                ?.trim()
                .orEmpty()

            if (appId.isBlank() || apiKey.isBlank()) {
                return Result.failure(
                    IllegalArgumentException("Missing 'mobilesdk_app_id' or 'api_key.current_key' in client entry.")
                )
            }

            val builder = FirebaseOptions.Builder()
                .setProjectId(projectId)
                .setApplicationId(appId)
                .setApiKey(apiKey)
            if (projectNumber.isNotBlank()) builder.setGcmSenderId(projectNumber)
            if (storageBucket.isNotBlank()) builder.setStorageBucket(storageBucket)

            Result.success(Pair(builder.build(), matched))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid JSON format: ${e.localizedMessage}"))
        }
    }
}
