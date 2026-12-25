package `in`.farmerbook.app.data.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import `in`.farmerbook.app.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

data class GoogleSignInIdentity(
    val googleSub: String,
    val email: String,
    val displayName: String,
)

sealed class AuthSignInResult {
    data class Success(val identity: GoogleSignInIdentity) : AuthSignInResult()
    data object MissingWebClientId : AuthSignInResult()
    data object Cancelled : AuthSignInResult()
    data class Failed(val code: String, val detail: String = "") : AuthSignInResult()
}

sealed class DriveAuthorizationOutcome {
    data class Granted(val accessToken: String) : DriveAuthorizationOutcome()
    data class NeedsConsent(val intentSender: IntentSender) : DriveAuthorizationOutcome()
    data class Failed(val code: String, val detail: String = "") : DriveAuthorizationOutcome()
}

/**
 * Handles:
 * 1) Google Sign-In via Jetpack Credential Manager (NO client secret ever used).
 * 2) Drive/Sheets OAuth access token strictly scoped to drive.file via AuthorizationClient.
 *
 * SECURITY RULE: Never logs tokens, emails, display names, or financial data.
 */
class GoogleAuthManager(private val context: Context) {

    private val credentialManager = CredentialManager.create(context)

    fun isWebClientIdConfigured(): Boolean {
        val id = BuildConfig.GOOGLE_WEB_CLIENT_ID.trim()
        return id.isNotEmpty() && !id.startsWith("YOUR_")
    }

    suspend fun signInWithGoogle(activity: Activity): AuthSignInResult {
        if (!isWebClientIdConfigured()) {
            return AuthSignInResult.MissingWebClientId
        }
        val webClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID.trim()

        val option = GetSignInWithGoogleOption.Builder(webClientId)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        return try {
            val response = credentialManager.getCredential(activity, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val sub = extractJwtSub(googleCred.idToken).ifBlank { googleCred.id }
                AuthSignInResult.Success(
                    GoogleSignInIdentity(
                        googleSub = sub,
                        email = googleCred.id,
                        displayName = googleCred.displayName.orEmpty(),
                    )
                )
            } else {
                AuthSignInResult.Failed("UNEXPECTED_CREDENTIAL", credential.type)
            }
        } catch (_: GetCredentialCancellationException) {
            AuthSignInResult.Cancelled
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Credential sign-in error: ${e.type}")
            AuthSignInResult.Failed(e.type, sanitizeErrorDetail(e.errorMessage?.toString()))
        } catch (e: ApiException) {
            val code = formatApiErrorCode(e)
            Log.w(TAG, "Credential sign-in API error: $code")
            AuthSignInResult.Failed(code, sanitizeErrorDetail(e.status.statusMessage))
        } catch (e: Exception) {
            val code = e.javaClass.simpleName.ifBlank { "UNKNOWN" }
            Log.w(TAG, "Credential sign-in unexpected error: $code")
            AuthSignInResult.Failed(code, sanitizeErrorDetail(e.message))
        }
    }

    /**
     * Requests ONLY https://www.googleapis.com/auth/drive.file using Google Identity Services.
     * Never requests broad Drive scopes.
     */
    suspend fun requestDriveAccessToken(activity: Activity): DriveAuthorizationOutcome {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()

        val client = Identity.getAuthorizationClient(activity)
        return suspendCancellableCoroutine { cont ->
            client.authorize(request)
                .addOnSuccessListener { result ->
                    if (result.hasResolution()) {
                        val pending = result.pendingIntent
                        if (pending != null) {
                            cont.resume(DriveAuthorizationOutcome.NeedsConsent(pending.intentSender))
                        } else {
                            cont.resume(DriveAuthorizationOutcome.Failed("NO_PENDING_INTENT"))
                        }
                    } else {
                        val token = result.accessToken
                        if (!token.isNullOrBlank()) {
                            cont.resume(DriveAuthorizationOutcome.Granted(token))
                        } else {
                            cont.resume(DriveAuthorizationOutcome.Failed("EMPTY_TOKEN"))
                        }
                    }
                }
                .addOnFailureListener { e ->
                    val (code, detail) = if (e is ApiException) {
                        formatApiErrorCode(e) to sanitizeErrorDetail(e.status.statusMessage)
                    } else {
                        e.javaClass.simpleName.ifBlank { "AUTH_FAILED" } to sanitizeErrorDetail(e.message)
                    }
                    Log.w(TAG, "Drive authorization failed: $code")
                    cont.resume(DriveAuthorizationOutcome.Failed(code, detail))
                }
        }
    }

    fun parseAuthorizationActivityResult(data: Intent?): DriveAuthorizationOutcome {
        if (data == null) return DriveAuthorizationOutcome.Failed("CONSENT_DATA_NULL")
        return try {
            val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = result.accessToken?.takeIf { it.isNotBlank() }
            if (token != null) {
                DriveAuthorizationOutcome.Granted(token)
            } else {
                DriveAuthorizationOutcome.Failed("EMPTY_TOKEN")
            }
        } catch (e: ApiException) {
            val code = formatApiErrorCode(e)
            Log.w(TAG, "Drive consent result error: $code")
            DriveAuthorizationOutcome.Failed(code, sanitizeErrorDetail(e.status.statusMessage))
        } catch (e: Exception) {
            val code = e.javaClass.simpleName.ifBlank { "CONSENT_PARSE_ERROR" }
            Log.w(TAG, "Drive consent result parse error: $code")
            DriveAuthorizationOutcome.Failed(code, sanitizeErrorDetail(e.message))
        }
    }

    suspend fun clearCredentialState() {
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private fun extractJwtSub(jwt: String): String = runCatching {
        val parts = jwt.split(".")
        if (parts.size < 2) return ""
        val decoded = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        JSONObject(String(decoded, Charsets.UTF_8)).optString("sub")
    }.getOrDefault("")

    companion object {
        private const val TAG = "FarmerBookAuth"
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

        internal fun formatApiErrorCode(e: ApiException): String {
            val statusName = CommonStatusCodes.getStatusCodeString(e.statusCode)
            return "$statusName (${e.statusCode})"
        }

        internal fun sanitizeErrorDetail(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val cleaned = raw.trim()
                .replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[redacted]")
                .replace(Regex("ya29\\.[A-Za-z0-9_.-]+"), "[redacted]")
                .replace(Regex("\\d+-\\S+\\.apps\\.googleusercontent\\.com"), "[client-id]")
            return cleaned.take(140)
        }
    }
}
