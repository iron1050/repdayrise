package com.repdayrise.app.data.account

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.repdayrise.app.BuildConfig

/** The person closed Google's sheet. Not an error worth showing. */
class SignInCancelled : Exception("Sign-in cancelled.")

/**
 * Shows Google's account sheet and returns an ID token for the backend's Web client. Google only issues it if this
 * app's package and signing key are registered as an Android client in the same Google Cloud project.
 */
object GoogleSignIn {
    suspend fun requestIdToken(activity: Activity): String {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (e: GetCredentialCancellationException) {
            throw SignInCancelled()
        } catch (e: NoCredentialException) {
            throw IllegalStateException("Add a Google account to this phone first, then try again.")
        } catch (e: GetCredentialException) {
            throw IllegalStateException("Google sign-in didn't work: ${e.message ?: e.type}")
        }
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalStateException("Google sign-in returned something unexpected.")
        }
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }
}
