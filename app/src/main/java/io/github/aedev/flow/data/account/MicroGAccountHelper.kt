package io.github.aedev.flow.data.account

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Integrates with MicroG-RE (`app.revanced.android.gms`) and compatible GmsCore providers using
 * standard Android [AccountManager] APIs — no proprietary Play Services SDK required.
 */
object MicroGAccountHelper {
    const val MICROG_RE_PACKAGE = "app.revanced.android.gms"
    private val GMS_CANDIDATE_PACKAGES =
        listOf(
            MICROG_RE_PACKAGE,
            "org.microg.gms",
            "com.mgoogle.android.gms",
        )
    val SUPPORTED_ACCOUNT_TYPES = arrayOf("app.revanced", "com.google")
    const val YOUTUBE_OAUTH_SCOPE = "oauth2:https://www.googleapis.com/auth/youtube"

    fun findInstalledGmsPackage(context: Context): String? {
        val pm = context.packageManager
        return GMS_CANDIDATE_PACKAGES.firstOrNull { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
        }
    }

    fun isMicroGReInstalled(context: Context): Boolean = findInstalledGmsPackage(context) != null

    fun createAccountPickerIntent(): Intent =
        AccountManager.newChooseAccountIntent(
            null,
            null,
            SUPPORTED_ACCOUNT_TYPES,
            null,
            null,
            null,
            null,
        )

    @Suppress("DEPRECATION")
    suspend fun fetchOAuthToken(
        context: Context,
        accountName: String,
        accountType: String,
        activity: Activity? = null,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val account = Account(accountName, accountType)
                val am = AccountManager.get(context)
                val options = Bundle()
                val future =
                    if (activity != null) {
                        am.getAuthToken(account, YOUTUBE_OAUTH_SCOPE, options, activity, null, null)
                    } else {
                        am.getAuthToken(account, YOUTUBE_OAUTH_SCOPE, options, false, null, null)
                    }
                val bundle = future.result ?: error("MicroG-RE returned a null OAuth bundle.")
                val token = bundle.getString(AccountManager.KEY_AUTHTOKEN)
                if (token.isNullOrBlank()) {
                    val intent =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            bundle.getParcelable(AccountManager.KEY_INTENT, Intent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            bundle.getParcelable(AccountManager.KEY_INTENT)
                        }
                    if (intent != null) {
                        throw MicroGConsentRequiredException(intent)
                    }
                    error("MicroG-RE returned an empty OAuth token.")
                }
                Result.success(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    suspend fun invalidateToken(
        context: Context,
        accountType: String,
        token: String,
    ) {
        withContext(Dispatchers.IO) {
            try {
                AccountManager.get(context).invalidateAuthToken(accountType, token)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
    }
}

data class MicroGConsentRequest(
    val accountName: String,
    val accountType: String,
    val intent: Intent,
)

class MicroGConsentRequiredException(
    val consentIntent: Intent,
) : IllegalStateException("Additional MicroG-RE consent required.")
