package com.sentinel.data.network

import com.sentinel.core.common.AppDispatchers
import com.sentinel.domain.usecase.ResolvedSearchTarget
import com.sentinel.domain.usecase.TargetKind
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

data class LiveIntelFinding(
    val id: String,
    val sourcePlatform: String,
    val category: String,
    val summary: String,
    val profileOrPivotUrl: String,
)

class LiveOsintProbeEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val dispatchers: AppDispatchers,
) {
    private val platforms = listOf(
        "GitHub" to "https://api.github.com/users/%s",
        "Reddit" to "https://www.reddit.com/user/%s/about.json",
        "Telegram" to "https://t.me/%s",
        "Linktree" to "https://linktr.ee/%s",
        "Instagram" to "https://www.instagram.com/%s/",
    )

    fun streamFindings(targets: List<ResolvedSearchTarget>): Flow<LiveIntelFinding> = channelFlow {
        coroutineScope {
            targets.forEach { target ->
                when (target.kind) {
                    TargetKind.USERNAME -> {
                        platforms.map { (name, template) ->
                            async(dispatchers.io) {
                                probeUsername(name, template, target.normalizedValue)?.let { send(it) }
                            }
                        }.awaitAll()
                    }
                    TargetKind.DOMAIN -> {
                        send(
                            LiveIntelFinding(
                                id = "rdap_${target.normalizedValue}",
                                sourcePlatform = "ICANN RDAP & crt.sh",
                                category = "Domain Intelligence",
                                summary = "Inspect registration & SSL transparency logs for ${target.normalizedValue}",
                                profileOrPivotUrl = "https://lookup.icann.org/en/lookup?name=${target.normalizedValue}",
                            ),
                        )
                    }
                    TargetKind.PHONE -> {
                        send(
                            LiveIntelFinding(
                                id = "wa_${target.normalizedValue}",
                                sourcePlatform = "WhatsApp & Telegram",
                                category = "Messaging Presence",
                                summary = "Check WhatsApp direct profile for +${target.normalizedValue}",
                                profileOrPivotUrl = "https://wa.me/${target.normalizedValue}",
                            ),
                        )
                    }
                    else -> {
                        send(
                            LiveIntelFinding(
                                id = "dork_${target.normalizedValue}",
                                sourcePlatform = "Cross-Platform Discovery",
                                category = "Entity Search",
                                summary = "Search exact mentions of \"${target.normalizedValue}\" across social & Meta Ads",
                                profileOrPivotUrl = "https://www.google.com/search?q=\"${target.normalizedValue}\"",
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun probeUsername(name: String, template: String, user: String): LiveIntelFinding? =
        withContext(dispatchers.io) {
            val url = template.format(user)
            val req = Request.Builder().url(url).header("User-Agent", "SentinelOSINT/1.0").build()
            runCatching {
                okHttpClient.newCall(req).execute().use { res ->
                    if (res.code == 200) {
                        LiveIntelFinding(
                            id = "${name}_$user",
                            sourcePlatform = name,
                            category = "Social Profile",
                            summary = "Active public profile detected on $name for @$user",
                            profileOrPivotUrl = url.replace("api.github.com/users/", "github.com/").removeSuffix("/about.json"),
                        )
                    } else null
                }
            }.getOrNull()
        }
}
