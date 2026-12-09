package com.android.settings.spa.app.appinfo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.GosPackageState
import android.content.pm.GosPackageStateFlag
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.ext.AppCommunicationScopeRule
import android.ext.PackageId
import android.net.Uri
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.android.settings.R
import com.android.settingslib.spa.framework.common.SettingsPageProvider
import com.android.settingslib.spa.framework.compose.navigator
import com.android.settingslib.spa.widget.preference.CheckboxPreference
import com.android.settingslib.spa.widget.preference.CheckboxPreferenceModel
import com.android.settingslib.spa.widget.preference.Preference
import com.android.settingslib.spa.widget.preference.PreferenceModel
import com.android.settingslib.spa.widget.preference.SwitchPreference
import com.android.settingslib.spa.widget.preference.SwitchPreferenceModel
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category
import com.android.settingslib.spa.widget.ui.Footer
import com.android.settingslib.spaprivileged.model.app.installed
import com.android.settingslib.spaprivileged.model.app.toRoute
import com.android.settingslib.spaprivileged.model.app.userId
import com.android.settingslib.spaprivileged.template.app.AppInfoProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ARG_PACKAGE_NAME = "packageName"
private const val ARG_USER_ID = "userId"

@Composable
fun AppCommunicationScopePreference(app: ApplicationInfo) {
    if (app.isSystemApp || !app.installed) {
        return
    }
    val context = LocalContext.current
    val gosPs = GosPackageState.get(app.packageName, app.userId)
    val restricted = gosPs.hasFlag(GosPackageStateFlag.RESTRICT_APP_COMMUNICATION)
    val allowedCount = if (restricted) {
        AppCommunicationScopeRule.decodeAllowlist(gosPs.communicationScopes).size
    } else {
        0
    }
    val summaryText = when {
        !restricted -> stringResource(R.string.app_communication_scope_summary_off)
        allowedCount == 0 -> stringResource(R.string.app_communication_scope_summary_none)
        else -> context.resources.getQuantityString(
            R.plurals.app_communication_scope_summary_allowed,
            allowedCount,
            allowedCount
        )
    }

    Preference(object : PreferenceModel {
        override val title = stringResource(R.string.app_communication_scope_title)
        override val summary = { summaryText }
        override val onClick = navigator(AppCommunicationScopePageProvider.getRoute(app))
    })
}

object AppCommunicationScopePageProvider : SettingsPageProvider {
    override val name = "AppCommunicationScope"

    override val parameter = listOf(
        navArgument(ARG_PACKAGE_NAME) { type = NavType.StringType },
        navArgument(ARG_USER_ID) { type = NavType.IntType },
    )

    fun getRoute(app: ApplicationInfo): String = "$name/${app.toRoute()}"

    @Composable
    override fun Page(arguments: Bundle?) {
        val packageName = arguments!!.getString(ARG_PACKAGE_NAME)!!
        val userId = arguments.getInt(ARG_USER_ID)
        AppCommunicationScopeScreen(packageName, userId)
    }
}

private data class PeerAppItem(
    val packageName: String,
    val label: String,
    val uid: Int,
    val siblingPackages: List<String>,
)

private data class PeerRestrictionStatus(
    val restricted: Boolean,
    val allowsSelf: Boolean,
)

private data class DefaultHelperPackages(
    val launcherPkg: String? = null,
    val browserPkg: String? = null,
    val autofillPkg: String? = null,
    val keyboardPkg: String? = null,
)

private data class QuickSuggestion(
    val title: String,
    val peer: PeerAppItem,
)

@Composable
private fun AppCommunicationScopeScreen(packageName: String, userId: Int) {
    val context = LocalContext.current
    val userContext = remember(userId) {
        context.createContextAsUser(UserHandle.of(userId), 0)
    }
    val pm = userContext.packageManager

    var refreshTick by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    val packageInfo: PackageInfo? = remember(packageName, userId) {
        try {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }
    val targetApp = packageInfo?.applicationInfo

    val selfSiblings = remember(targetApp?.uid) {
        val uid = targetApp?.uid
        if (uid != null) {
            pm.getPackagesForUid(uid)?.sorted() ?: listOf(packageName)
        } else {
            listOf(packageName)
        }
    }

    var peerApps by remember(userId, targetApp?.uid) {
        mutableStateOf<List<PeerAppItem>?>(null)
    }
    var helperPkgs by remember(userId, targetApp?.uid) {
        mutableStateOf(DefaultHelperPackages())
    }
    var peerStatuses by remember(userId, targetApp?.uid) {
        mutableStateOf<Map<String, PeerRestrictionStatus>>(emptyMap())
    }

    // Load installed third-party peers and default helper apps once off the main thread.
    LaunchedEffect(userId, targetApp?.uid) {
        val selfUid = targetApp?.uid ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            Pair(
                loadThirdPartyPeers(pm, selfUid),
                loadDefaultHelperPackages(userContext, pm)
            )
        }
        peerApps = loaded.first
        helperPkgs = loaded.second
    }

    // Refresh per-peer GosPackageState off the main thread whenever peers load or scopes change.
    LaunchedEffect(userId, peerApps, selfSiblings, refreshTick) {
        val peers = peerApps ?: return@LaunchedEffect
        peerStatuses = withContext(Dispatchers.IO) {
            loadPeerStatuses(peers, userId, selfSiblings)
        }
    }

    RegularScaffold(title = stringResource(R.string.app_communication_scope_title)) {
        if (packageInfo == null || targetApp == null) {
            return@RegularScaffold
        }

        val appInfoProvider = remember(packageInfo) { AppInfoProvider(packageInfo) }
        appInfoProvider.AppInfo()

        val isSystem = targetApp.isSystemApp || targetApp.isUpdatedSystemApp
        val gosPs = remember(packageName, userId, refreshTick) {
            GosPackageState.get(packageName, userId)
        }
        val restricted = !isSystem && gosPs.hasFlag(GosPackageStateFlag.RESTRICT_APP_COMMUNICATION)
        val allowedSet = remember(gosPs) {
            AppCommunicationScopeRule.decodeAllowlist(gosPs.communicationScopes)
        }

        Category {
            SwitchPreference(object : SwitchPreferenceModel {
                override val title = stringResource(R.string.app_communication_scope_switch_title)
                override val summary = {
                    if (isSystem) {
                        context.getString(R.string.app_communication_scope_system_disabled)
                    } else {
                        ""
                    }
                }
                override val changeable = { !isSystem }
                override val checked = { restricted }
                override val onCheckedChange = { newChecked: Boolean ->
                    if (!isSystem) {
                        GosPackageState.edit(packageName, userId).apply {
                            setFlagState(GosPackageStateFlag.RESTRICT_APP_COMMUNICATION, newChecked)
                            apply()
                        }
                        refreshTick++
                    }
                    Unit
                }
            })
        }

        if (restricted) {
            val loadedPeers = peerApps ?: emptyList()
            val peerByPkg = remember(loadedPeers) {
                loadedPeers.associateBy { it.packageName }
            }

            fun canAddPeer(peer: PeerAppItem): Boolean {
                val needed = peer.siblingPackages.count { it !in allowedSet }
                return allowedSet.size + needed <= AppCommunicationScopeRule.MAX_ALLOWLIST_ENTRIES
            }

            fun updateAllowlist(peer: PeerAppItem, allow: Boolean) {
                val updated = allowedSet.toMutableSet()
                if (allow) {
                    updated.addAll(peer.siblingPackages)
                    if (updated.size > AppCommunicationScopeRule.MAX_ALLOWLIST_ENTRIES) {
                        return
                    }
                } else {
                    updated.removeAll(peer.siblingPackages.toSet())
                }
                val encoded = AppCommunicationScopeRule.encodeAllowlist(updated)
                GosPackageState.edit(packageName, userId).apply {
                    setCommunicationScopes(encoded)
                    apply()
                }
                refreshTick++
            }

            fun allowBothWays(peer: PeerAppItem) {
                val peerState = GosPackageState.get(peer.packageName, userId)
                val peerAllowed = AppCommunicationScopeRule
                    .decodeAllowlist(peerState.communicationScopes)
                    .toMutableSet()
                peerAllowed.addAll(selfSiblings)
                if (peerAllowed.size > AppCommunicationScopeRule.MAX_ALLOWLIST_ENTRIES) {
                    return
                }
                val encodedPeer = AppCommunicationScopeRule.encodeAllowlist(peerAllowed)
                GosPackageState.edit(peer.packageName, userId).apply {
                    setCommunicationScopes(encodedPeer)
                    apply()
                }
                refreshTick++
            }

            val suggestions = remember(userContext, helperPkgs, peerByPkg, allowedSet) {
                buildQuickSuggestions(userContext, helperPkgs, peerByPkg, allowedSet)
            }

            if (suggestions.isNotEmpty()) {
                Category(title = stringResource(R.string.app_communication_scope_suggestions_category)) {
                    for (suggestion in suggestions) {
                        val withinCap = canAddPeer(suggestion.peer)
                        Preference(object : PreferenceModel {
                            override val title = suggestion.title
                            override val enabled = { withinCap }
                            override val onClick = {
                                updateAllowlist(suggestion.peer, allow = true)
                            }
                        })
                    }
                }
            }

            Category(title = stringResource(R.string.app_communication_scope_allowed_category)) {
                if (peerApps == null) {
                    // Initial IO load in flight
                } else if (loadedPeers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.app_communication_scope_no_other_apps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.app_communication_scope_search_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(
                                            R.string.app_communication_scope_clear_search
                                        ),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )

                    val query = searchQuery.trim()
                    val filteredPeers = if (query.isEmpty()) {
                        loadedPeers
                    } else {
                        loadedPeers.filter {
                            it.label.contains(query, ignoreCase = true) ||
                                it.packageName.contains(query, ignoreCase = true)
                        }
                    }

                    for (peer in filteredPeers) {
                        val isAllowed = peer.siblingPackages.any { it in allowedSet }
                        val canToggleOn = isAllowed || canAddPeer(peer)
                        val status = peerStatuses[peer.packageName]
                        val needsMutual = isAllowed && status != null
                            && status.restricted && !status.allowsSelf

                        CheckboxPreference(object : CheckboxPreferenceModel {
                            override val title = peer.label
                            override val summary = {
                                when {
                                    needsMutual -> context.getString(
                                        R.string.app_communication_scope_peer_also_restricted
                                    )
                                    !canToggleOn -> context.getString(
                                        R.string.app_communication_scope_limit_reached,
                                        AppCommunicationScopeRule.MAX_ALLOWLIST_ENTRIES
                                    )
                                    else -> peer.packageName
                                }
                            }
                            override val changeable = { canToggleOn }
                            override val checked = { isAllowed }
                            override val onCheckedChange = { checked: Boolean ->
                                updateAllowlist(peer, allow = checked)
                            }
                        })

                        if (needsMutual) {
                            Preference(object : PreferenceModel {
                                override val title = context.getString(
                                    R.string.app_communication_scope_allow_both_ways,
                                    peer.label
                                )
                                override val onClick = { allowBothWays(peer) }
                            })
                        }
                    }
                }
            }
        }

        val footerParts = buildList {
            add(stringResource(R.string.app_communication_scope_intro))
            if (packageName == PackageId.GMS_CORE_NAME || packageName == PackageId.PLAY_STORE_NAME) {
                add(stringResource(R.string.app_communication_scope_play_note))
            }
            if (selfSiblings.size > 1) {
                val others = selfSiblings.filter { it != packageName }.joinToString(", ")
                add(stringResource(R.string.app_communication_scope_shared_uid_warning, others))
            }
        }
        Footer {
            Text(
                text = footerParts.joinToString("\n\n"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun loadThirdPartyPeers(pm: PackageManager, selfUid: Int): List<PeerAppItem> {
    val installed = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
    val peers = ArrayList<PeerAppItem>()
    for (ai in installed) {
        if (ai.uid == selfUid) continue
        if (ai.isSystemApp || ai.isUpdatedSystemApp) continue
        val label = pm.getApplicationLabel(ai).toString()
        val siblings = pm.getPackagesForUid(ai.uid)?.sorted() ?: listOf(ai.packageName)
        peers.add(PeerAppItem(ai.packageName, label, ai.uid, siblings))
    }
    peers.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    return peers
}

private fun loadPeerStatuses(
    peers: List<PeerAppItem>,
    userId: Int,
    selfSiblings: List<String>,
): Map<String, PeerRestrictionStatus> {
    val result = HashMap<String, PeerRestrictionStatus>(peers.size)
    for (peer in peers) {
        val peerGosPs = GosPackageState.get(peer.packageName, userId)
        val peerRestricted = peerGosPs.hasFlag(GosPackageStateFlag.RESTRICT_APP_COMMUNICATION)
        val peerAllowsSelf = !peerRestricted || AppCommunicationScopeRule
            .decodeAllowlist(peerGosPs.communicationScopes)
            .any { it in selfSiblings }
        result[peer.packageName] = PeerRestrictionStatus(peerRestricted, peerAllowsSelf)
    }
    return result
}

private fun loadDefaultHelperPackages(
    userContext: Context,
    pm: PackageManager,
): DefaultHelperPackages {
    val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val homePkg = pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName

    val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
    val browserPkg = pm.resolveActivity(browserIntent, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName

    val autofillComp = Settings.Secure.getString(
        userContext.contentResolver,
        Settings.Secure.AUTOFILL_SERVICE
    )
    val autofillPkg = autofillComp?.let { ComponentName.unflattenFromString(it)?.packageName }

    val imeComp = Settings.Secure.getString(
        userContext.contentResolver,
        Settings.Secure.DEFAULT_INPUT_METHOD
    )
    val imePkg = imeComp?.let { ComponentName.unflattenFromString(it)?.packageName }

    return DefaultHelperPackages(
        launcherPkg = homePkg,
        browserPkg = browserPkg,
        autofillPkg = autofillPkg,
        keyboardPkg = imePkg,
    )
}

private fun buildQuickSuggestions(
    userContext: Context,
    helpers: DefaultHelperPackages,
    peerByPkg: Map<String, PeerAppItem>,
    allowedSet: Set<String>,
): List<QuickSuggestion> {
    val result = ArrayList<QuickSuggestion>(4)
    val seenUids = HashSet<Int>()

    fun maybeAdd(pkgName: String?, stringRes: Int) {
        if (pkgName.isNullOrEmpty()) return
        val peer = peerByPkg[pkgName] ?: return
        if (peer.siblingPackages.any { it in allowedSet }) return
        if (!seenUids.add(peer.uid)) return
        result.add(QuickSuggestion(userContext.getString(stringRes, peer.label), peer))
    }

    maybeAdd(helpers.launcherPkg, R.string.app_communication_scope_suggest_launcher)
    maybeAdd(helpers.browserPkg, R.string.app_communication_scope_suggest_browser)
    maybeAdd(helpers.autofillPkg, R.string.app_communication_scope_suggest_autofill)
    maybeAdd(helpers.keyboardPkg, R.string.app_communication_scope_suggest_keyboard)

    return result
}
