package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.data.local.StoreDao
import com.example.data.local.UserEntity
import com.example.model.UserProfile
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

const val ADMIN_EMAIL = "asarulsk8695@gmail.com"
private const val TAG = "SweetAppAuth"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class AuthRepository(
    private val context: Context,
    private val dao: StoreDao
) {
    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    val isGoogleSignInReady: Boolean
        get() = isFirebaseConfigured(context) && resolveDefaultWebClientId() != null

    fun resolveDefaultWebClientId(): String? {
        return try {
            context.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun firestoreOrNull(): FirebaseFirestore? {
        if (!isFirebaseConfigured(context)) return null
        return try {
            val dbId = context.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun restoreSession(): UserProfile? {
        if (!isGoogleSignInReady) return null
        val firebaseUser = Firebase.auth.currentUser ?: return null
        val profile = syncFirebaseUser(firebaseUser)
        if (profile.isBlocked) {
            signOut()
            return null
        }
        _currentUser.value = profile
        return profile
    }

    suspend fun attemptSilentGoogleSignIn(): UserProfile? {
        if (!isGoogleSignInReady) return null
        Firebase.auth.currentUser?.let { existing ->
            val profile = syncFirebaseUser(existing)
            if (!profile.isBlocked) {
                _currentUser.value = profile
                return profile
            }
        }
        val activity = context.findActivity() ?: return null
        val clientId = resolveDefaultWebClientId() ?: return null
        return try {
            val credentialManager = CredentialManager.create(activity)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val user = authResult.user ?: return null
                val profile = syncFirebaseUser(user)
                if (profile.isBlocked) {
                    signOut()
                    return null
                }
                _currentUser.value = profile
                profile
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun signInWithGoogle(activityContext: Context): Result<UserProfile> {
        val activity = activityContext.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to launch Google Sign-In without an Activity."))
        val clientId = resolveDefaultWebClientId()
            ?: return Result.failure(IllegalStateException("Google Sign-In is not configured (missing default_web_client_id)."))

        return try {
            val credentialManager = CredentialManager.create(activity)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val firebaseUser = authResult.user
                    ?: return Result.failure(IllegalStateException("Google Sign-In returned an empty user."))
                val profile = syncFirebaseUser(firebaseUser)
                if (profile.isBlocked) {
                    signOut()
                    return Result.failure(IllegalStateException("Your account has been suspended by the Sweet App administrator."))
                }
                _currentUser.value = profile
                Result.success(profile)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type received."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    suspend fun getFirebaseIdToken(forceRefresh: Boolean = false): String? {
        if (!isGoogleSignInReady) return null
        return try {
            Firebase.auth.currentUser?.getIdToken(forceRefresh)?.await()?.token
        } catch (_: Exception) {
            null
        }
    }

    suspend fun signOut(beforeFirebaseSignOut: suspend () -> Unit = {}) {
        withContext(NonCancellable) {
            try {
                beforeFirebaseSignOut()
            } catch (e: Exception) {
                Log.w(TAG, "Pre-signout cleanup error: ${e.message}")
            }
            try {
                if (isGoogleSignInReady) {
                    withTimeoutOrNull(1500L) {
                        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                if (isGoogleSignInReady) {
                    try {
                        Firebase.auth.signOut()
                    } catch (_: Exception) {
                    }
                }
                _currentUser.value = null
            }
        }
    }

    private suspend fun syncFirebaseUser(firebaseUser: FirebaseUser): UserProfile {
        val now = System.currentTimeMillis()
        val existingLocal = dao.getUser(firebaseUser.uid)
        val email = firebaseUser.email.orEmpty().trim()
        val isAdmin = email.equals(ADMIN_EMAIL, ignoreCase = true) && firebaseUser.isEmailVerified
        var isBlocked = existingLocal?.isBlocked ?: false

        val displayName = firebaseUser.displayName?.takeIf { it.isNotBlank() }
            ?: email.substringBefore("@").ifBlank { "Sweet App User" }
        val existingCustomPhoto = existingLocal?.photoUrl?.takeIf { it.startsWith("data:image", ignoreCase = true) }
        var resolvedPhotoUrl = existingCustomPhoto ?: firebaseUser.photoUrl?.toString()

        // Sync user profile to Firestore (preserving createdAt, custom photo, & checking block status)
        firestoreOrNull()?.let { db ->
            withTimeoutOrNull(2500L) {
                try {
                    val docRef = db.collection("users").document(firebaseUser.uid)
                    val snap = docRef.get().await()
                    if (snap.exists()) {
                        isBlocked = snap.getBoolean("isBlocked") ?: isBlocked
                        val remotePhoto = snap.getString("photoUrl")?.takeIf { it.isNotBlank() }
                        if (existingCustomPhoto == null && remotePhoto?.startsWith("data:image", ignoreCase = true) == true) {
                            resolvedPhotoUrl = remotePhoto
                        }
                        val updateMap = mutableMapOf<String, Any>(
                            "displayName" to displayName,
                            "emailVerified" to firebaseUser.isEmailVerified,
                            "lastLoginAt" to FieldValue.serverTimestamp()
                        )
                        resolvedPhotoUrl?.takeIf { it.isNotBlank() }?.let { photo ->
                            if (remotePhoto?.startsWith("data:image", ignoreCase = true) != true) {
                                updateMap["photoUrl"] = photo
                            }
                        }
                        docRef.update(updateMap).await()
                    } else {
                        val createMap = mutableMapOf<String, Any>(
                            "uid" to firebaseUser.uid,
                            "email" to email,
                            "displayName" to displayName,
                            "emailVerified" to firebaseUser.isEmailVerified,
                            "isBlocked" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "lastLoginAt" to FieldValue.serverTimestamp()
                        )
                        resolvedPhotoUrl?.takeIf { it.isNotBlank() }?.let { photo ->
                            createMap["photoUrl"] = photo
                        }
                        docRef.set(createMap, SetOptions.merge()).await()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Firestore user sync failed: ${e.message}")
                }
            }
        }

        val profile = UserProfile(
            uid = firebaseUser.uid,
            email = email,
            displayName = displayName,
            photoUrl = resolvedPhotoUrl,
            emailVerified = firebaseUser.isEmailVerified,
            isAdmin = isAdmin,
            isBlocked = isBlocked,
            createdAt = existingLocal?.createdAt ?: now,
            lastLoginAt = now
        )
        dao.upsertUser(profile.toEntity())
        return profile
    }

    suspend fun updateCustomProfilePhoto(uid: String, photoPayload: String?): UserProfile? {
        val cleaned = photoPayload?.trim()?.takeIf { it.isNotBlank() }
        val existing = dao.getUser(uid) ?: _currentUser.value?.toEntity()
        val updatedEntity = existing?.copy(photoUrl = cleaned, lastLoginAt = System.currentTimeMillis())
        if (updatedEntity != null) {
            dao.upsertUser(updatedEntity)
        }
        val domain = updatedEntity?.toDomain() ?: _currentUser.value?.copy(photoUrl = cleaned)
        if (_currentUser.value?.uid == uid && domain != null) {
            _currentUser.value = domain
        }
        firestoreOrNull()?.let { db ->
            withTimeoutOrNull(2500L) {
                runCatching {
                    db.collection("users").document(uid)
                        .update(
                            mapOf(
                                "photoUrl" to cleaned,
                                "lastLoginAt" to FieldValue.serverTimestamp()
                            )
                        )
                        .await()
                }.onFailure { e ->
                    Log.w(TAG, "Firestore profile photo update failed: ${e.message}")
                }
            }
        }
        return domain
    }

    fun observeUsers(): Flow<List<UserEntity>> = dao.observeAllUsers()
}

fun UserProfile.toEntity() = UserEntity(
    uid = uid,
    email = email,
    displayName = displayName,
    photoUrl = photoUrl,
    emailVerified = emailVerified,
    isAdmin = isAdmin,
    isBlocked = isBlocked,
    createdAt = createdAt,
    lastLoginAt = lastLoginAt
)

fun UserEntity.toDomain() = UserProfile(
    uid = uid,
    email = email,
    displayName = displayName,
    photoUrl = photoUrl,
    emailVerified = emailVerified,
    isAdmin = email.equals(ADMIN_EMAIL, ignoreCase = true) && emailVerified,
    isBlocked = isBlocked,
    createdAt = createdAt,
    lastLoginAt = lastLoginAt
)
