// SPDX-FileCopyrightText: 2026 naxril-patches contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.naxril.tiktok.streak

import app.naxril.bundle.Logger
import java.lang.reflect.Method

private const val SERVICE_MANAGER = "com.ss.android.ugc.aweme.framework.services.ServiceManager"
private const val ACCOUNT_USER_SERVICE = "com.ss.android.ugc.aweme.IAccountUserService"

private class AccountLookup(
    val manager: Any,
    val accountClass: Class<*>,
    val getService: Method,
    val isLogin: Method,
    val getCurUserId: Method,
)

@Volatile private var lookup: AccountLookup? = null
@Volatile private var unavailable = false

/** The signed-in account's uid, or null while signed out or TikTok's service is not ready. */
internal fun signedInUid(): String? {
    val found = accountLookup() ?: return null
    return try {
        val service = found.getService.invoke(found.manager, found.accountClass) ?: return null
        if (found.isLogin.invoke(service) != true) return null
        val uid = found.getCurUserId.invoke(service)
        (uid as? String)?.takeIf { it.isNotEmpty() }
    } catch (error: Throwable) {
        Logger.info(error) { "Streak: account service not ready" }
        null
    }
}

private fun accountLookup(): AccountLookup? {
    lookup?.let { return it }
    if (unavailable) return null
    return try {
        val managerClass = Class.forName(SERVICE_MANAGER)
        val accountClass = Class.forName(ACCOUNT_USER_SERVICE)
        val manager = managerClass.getMethod("get").invoke(null) ?: return null
        AccountLookup(
            manager = manager,
            accountClass = accountClass,
            getService = managerClass.getMethod("getService", Class::class.java),
            isLogin = accountClass.getMethod("isLogin"),
            getCurUserId = accountClass.getMethod("getCurUserId"),
        ).also { lookup = it }
    } catch (_: ClassNotFoundException) {
        unavailable = true
        null
    } catch (_: NoSuchMethodException) {
        unavailable = true
        null
    } catch (error: Throwable) {
        Logger.info(error) { "Streak: account lookup not ready" }
        null
    }
}
