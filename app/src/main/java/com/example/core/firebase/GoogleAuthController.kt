package com.example.core.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface GoogleSignInOutcome {
  data class Success(
    val user: FirebaseUser,
    val googleIdToken: String,
  ) : GoogleSignInOutcome

  data object Cancelled : GoogleSignInOutcome
  data class NoAccountAvailable(val message: String) : GoogleSignInOutcome
  data class Error(val message: String) : GoogleSignInOutcome
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

class GoogleAuthController(
  private val appContext: Context,
  private val injectedAuth: FirebaseAuth? = null,
) {
  private val auth: FirebaseAuth? by lazy {
    injectedAuth ?: runCatching {
      if (FirebaseApp.getApps(appContext).isEmpty()) {
        FirebaseApp.initializeApp(appContext)
      }
      FirebaseAuth.getInstance()
    }.getOrNull()
  }

  private val credentialManager: CredentialManager = CredentialManager.create(appContext)

  val currentUser: FirebaseUser?
    get() = auth?.currentUser

  fun observeAuthUser(): Flow<FirebaseUser?> = callbackFlow {
    val firebaseAuth = auth
    if (firebaseAuth == null) {
      trySend(null)
      close()
      return@callbackFlow
    }
    val listener = FirebaseAuth.AuthStateListener { instance ->
      trySend(instance.currentUser)
    }
    firebaseAuth.addAuthStateListener(listener)
    trySend(firebaseAuth.currentUser)
    awaitClose { firebaseAuth.removeAuthStateListener(listener) }
  }

  suspend fun signInWithGoogle(activityContext: Context): GoogleSignInOutcome {
    val activity = activityContext.findActivity()
      ?: return GoogleSignInOutcome.Error("Unable to locate foreground screen for Google Sign-In.")
    val webClientId = activity.getString(R.string.default_web_client_id).trim()
    if (webClientId.isBlank()) {
      return GoogleSignInOutcome.Error("Google Sign-In client configuration missing.")
    }

    val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
    val request = GetCredentialRequest.Builder()
      .addCredentialOption(googleOption)
      .build()

    return executeCredentialSignIn(activity, request)
  }

  suspend fun tryAutoSignIn(activityContext: Context): GoogleSignInOutcome {
    if (auth?.currentUser != null) {
      return GoogleSignInOutcome.Cancelled
    }
    val activity = activityContext.findActivity() ?: return GoogleSignInOutcome.Cancelled
    val webClientId = activity.getString(R.string.default_web_client_id).trim()
    if (webClientId.isBlank()) return GoogleSignInOutcome.Cancelled

    val autoOption = GetGoogleIdOption.Builder()
      .setFilterByAuthorizedAccounts(true)
      .setServerClientId(webClientId)
      .setAutoSelectEnabled(true)
      .build()
    val request = GetCredentialRequest.Builder()
      .addCredentialOption(autoOption)
      .build()

    return executeCredentialSignIn(activity, request)
  }

  private suspend fun executeCredentialSignIn(
    activity: Activity,
    request: GetCredentialRequest,
  ): GoogleSignInOutcome {
    return try {
      val result = credentialManager.getCredential(activity, request)
      val cred = result.credential
      if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
        val idToken = googleCred.idToken
        val firebaseAuth = auth
          ?: return GoogleSignInOutcome.Error("Firebase Auth is not initialized on this device.")
        val authResult = firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        val firebaseUser = authResult.user
          ?: return GoogleSignInOutcome.Error("Google sign-in completed but user session was empty.")
        GoogleSignInOutcome.Success(user = firebaseUser, googleIdToken = idToken)
      } else {
        GoogleSignInOutcome.Error("Unsupported credential type returned.")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: GetCredentialCancellationException) {
      GoogleSignInOutcome.Cancelled
    } catch (_: NoCredentialException) {
      GoogleSignInOutcome.NoAccountAvailable(
        "No authorized Google account found on this device. Add a Google account in Android settings or use email sign up.",
      )
    } catch (e: GetCredentialException) {
      GoogleSignInOutcome.Error(e.localizedMessage ?: "Google Sign-In failed.")
    } catch (e: Exception) {
      GoogleSignInOutcome.Error(e.localizedMessage ?: "Firebase Google authentication failed.")
    }
  }

  suspend fun signOut(beforeFirebaseSignOut: suspend () -> Unit = {}) {
    withContext(NonCancellable) {
      runCatching { beforeFirebaseSignOut() }
      runCatching { auth?.signOut() }
      runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
    }
  }
}
