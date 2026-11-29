package com.sentinel.data.network

import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.sentinel.core.common.AppDispatchers
import com.sentinel.domain.usecase.ResolvedSearchTarget
import com.sentinel.domain.usecase.TargetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

enum class Confidence { VERIFIED, LIKELY, UNVERIFIED }

data class LiveIntelFinding(
    val id: String,
    val sourcePlatform: String,
    val category: String,
    val summary: String,
    val profileOrPivotUrl: String,
    val confidence: Confidence = Confidence.UNVERIFIED,
    val details: Map<String, String> = emptyMap(),
)

private typealias Probe = suspend () -> List<LiveIntelFinding>

private class HttpResult(val code: Int, val body: String)

private const val UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
private const val MAX_BODY = 3_000_000

private fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

private fun details(vararg pairs: Pair<String, String?>): Map<String, String> =
    pairs.mapNotNull { (k, v) -> if (v.isNullOrBlank()) null else k to v }.toMap()

private fun epochDate(seconds: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(seconds * 1000))

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

private fun md5(s: String): String =
    MessageDigest.getInstance("MD5").digest(s.trim().lowercase().toByteArray())
        .joinToString("") { "%02x".format(it) }

class LiveOsintProbeEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val dispatchers: AppDispatchers,
) {

    fun streamFindings(targets: List<ResolvedSearchTarget>): Flow<LiveIntelFinding> = channelFlow {
        targets.flatMap { probesFor(it) }.forEach { probe ->
            launch {
                val results = try {
                    probe()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                results.forEach { send(it) }
            }
        }
    }

    private fun probesFor(t: ResolvedSearchTarget): List<Probe> {
        val v = t.normalizedValue
        return when (t.kind) {
            TargetKind.USERNAME -> usernameProbes(v)
            TargetKind.EMAIL -> emailProbes(v)
            TargetKind.DOMAIN -> domainProbes(v)
            TargetKind.PHONE -> listOf<Probe>({ phoneFindings(v) })
            else -> listOf<Probe>({ searchPivots(v) })
        }
    }

    // ---------- HTTP ----------

    private suspend fun get(url: String, accept: String? = null): HttpResult? = withContext(dispatchers.io) {
        val builder = Request.Builder().url(url).header("User-Agent", UA)
        if (accept != null) builder.header("Accept", accept)
        runCatching {
            okHttpClient.newCall(builder.build()).execute().use { res ->
                HttpResult(res.code, res.body?.string().orEmpty().take(MAX_BODY))
            }
        }.getOrNull()
    }

    // ---------- builders ----------

    private fun found(platform: String, url: String, user: String, conf: Confidence, d: Map<String, String>) =
        LiveIntelFinding(
            id = "${platform}_$user",
            sourcePlatform = platform,
            category = "Social Profile",
            summary = if (conf == Confidence.VERIFIED) "Profile exists: @$user" else "Profile probably exists: @$user",
            profileOrPivotUrl = url,
            confidence = conf,
            details = d,
        )

    private fun pivot(platform: String, user: String, url: String) = LiveIntelFinding(
        id = "pivot_${platform}_$user",
        sourcePlatform = platform,
        category = "Manual check",
        summary = "Open $platform to check @$user (cannot be verified automatically)",
        profileOrPivotUrl = url,
    )

    private fun link(id: String, platform: String, summary: String, url: String) = LiveIntelFinding(
        id = id, sourcePlatform = platform, category = "Manual check", summary = summary, profileOrPivotUrl = url,
    )

    // ---------- usernames ----------

    private fun usernameProbes(u: String): List<Probe> = listOf<Probe>(
        { listOfNotNull(github(u)) },
        { listOfNotNull(reddit(u)) },
        { listOfNotNull(gitlab(u)) },
        { listOfNotNull(hackerNews(u)) },
        { listOfNotNull(devTo(u)) },
        { listOfNotNull(keybase(u)) },
        { listOfNotNull(statusProbe("Linktree", "https://linktr.ee/$u", "https://linktr.ee/$u", u, Confidence.LIKELY)) },
        {
            listOf(
                pivot("Instagram", u, "https://www.instagram.com/$u/"),
                pivot("X", u, "https://x.com/$u"),
                pivot("TikTok", u, "https://www.tiktok.com/@$u"),
                pivot("Telegram", u, "https://t.me/$u"),
                pivot("Snapchat", u, "https://www.snapchat.com/add/$u"),
            )
        },
    )

    private suspend fun statusProbe(
        platform: String, checkUrl: String, profileUrl: String, user: String, ok: Confidence,
    ): LiveIntelFinding? {
        val r = get(checkUrl) ?: return pivot(platform, user, profileUrl)
        return when (r.code) {
            200 -> found(platform, profileUrl, user, ok, emptyMap())
            404 -> null
            else -> pivot(platform, user, profileUrl)
        }
    }

    private suspend fun github(u: String): LiveIntelFinding? {
        val url = "https://github.com/$u"
        val r = get("https://api.github.com/users/$u", "application/vnd.github+json") ?: return pivot("GitHub", u, url)
        return when (r.code) {
            200 -> {
                val j = runCatching { JSONObject(r.body) }.getOrNull()
                found(
                    "GitHub", url, u, Confidence.VERIFIED,
                    if (j == null) emptyMap() else details(
                        "Name" to j.str("name"),
                        "Bio" to j.str("bio"),
                        "Company" to j.str("company"),
                        "Location" to j.str("location"),
                        "Blog" to j.str("blog"),
                        "Public repos" to j.str("public_repos"),
                        "Followers" to j.str("followers"),
                        "Created" to j.str("created_at")?.take(10),
                    ),
                )
            }
            404 -> null
            else -> pivot("GitHub", u, url)
        }
    }

    private suspend fun reddit(u: String): LiveIntelFinding? {
        val url = "https://www.reddit.com/user/$u"
        val r = get("https://www.reddit.com/user/$u/about.json") ?: return pivot("Reddit", u, url)
        return when (r.code) {
            200 -> {
                val d = runCatching { JSONObject(r.body).optJSONObject("data") }.getOrNull()
                found(
                    "Reddit", url, u, Confidence.VERIFIED,
                    if (d == null) emptyMap() else details(
                        "Created" to d.optLong("created_utc").takeIf { it > 0 }?.let { epochDate(it) },
                        "Karma" to d.str("total_karma"),
                    ),
                )
            }
            404 -> null
            else -> pivot("Reddit", u, url)
        }
    }

    private suspend fun gitlab(u: String): LiveIntelFinding? {
        val r = get("https://gitlab.com/api/v4/users?username=$u") ?: return null
        if (r.code != 200) return null
        val first = runCatching { JSONArray(r.body).optJSONObject(0) }.getOrNull() ?: return null
        return found(
            "GitLab", first.str("web_url") ?: "https://gitlab.com/$u", u, Confidence.VERIFIED,
            details("Name" to first.str("name"), "State" to first.str("state")),
        )
    }

    private suspend fun hackerNews(u: String): LiveIntelFinding? {
        val r = get("https://hacker-news.firebaseio.com/v0/user/$u.json") ?: return null
        if (r.code != 200 || r.body.trim() == "null") return null
        val j = runCatching { JSONObject(r.body) }.getOrNull()
        return found(
            "Hacker News", "https://news.ycombinator.com/user?id=$u", u, Confidence.VERIFIED,
            if (j == null) emptyMap() else details(
                "Karma" to j.str("karma"),
                "Created" to j.optLong("created").takeIf { it > 0 }?.let { epochDate(it) },
                "About" to j.str("about")?.take(160),
            ),
        )
    }

    private suspend fun devTo(u: String): LiveIntelFinding? {
        val r = get("https://dev.to/api/users/by_username?url=$u") ?: return null
        if (r.code != 200) return null
        val j = runCatching { JSONObject(r.body) }.getOrNull() ?: return null
        return found(
            "DEV", "https://dev.to/$u", u, Confidence.VERIFIED,
            details(
                "Name" to j.str("name"),
                "Summary" to j.str("summary")?.take(160),
                "Location" to j.str("location"),
                "GitHub" to j.str("github_username"),
                "Twitter" to j.str("twitter_username"),
                "Joined" to j.str("joined_at"),
            ),
        )
    }

    private suspend fun keybase(u: String): LiveIntelFinding? {
        val r = get("https://keybase.io/_/api/1.0/user/lookup.json?usernames=$u&fields=basics,profile,proofs_summary")
            ?: return null
        if (r.code != 200) return null
        val me = runCatching { JSONObject(r.body).optJSONArray("them")?.optJSONObject(0) }.getOrNull() ?: return null
        val proofs = me.optJSONObject("proofs_summary")?.optJSONArray("all")?.objects()
            ?.joinToString(", ") { "${it.optString("proof_type")}: ${it.optString("nametag")}" }
        val profile = me.optJSONObject("profile")
        return found(
            "Keybase", "https://keybase.io/$u", u, Confidence.VERIFIED,
            details(
                "Name" to profile?.str("full_name"),
                "Location" to profile?.str("location"),
                "Linked accounts" to proofs,
            ),
        )
    }

    // ---------- email ----------

    private fun emailProbes(email: String): List<Probe> = listOf<Probe>(
        { listOfNotNull(gravatar(email)) },
        {
            listOf(
                link("pivot_email_google_$email", "Google", "Search the exact address \"$email\"", "https://www.google.com/search?q=${enc("\"$email\"")}"),
                link("pivot_email_hibp_$email", "Have I Been Pwned", "Check whether $email appears in known breaches", "https://haveibeenpwned.com/account/${enc(email)}"),
            )
        },
    )

    private suspend fun gravatar(email: String): LiveIntelFinding? {
        val hash = md5(email)
        val r = get("https://gravatar.com/$hash.json") ?: return null
        if (r.code != 200) return null
        val entry = runCatching { JSONObject(r.body).optJSONArray("entry")?.optJSONObject(0) }.getOrNull() ?: return null
        val accounts = entry.optJSONArray("accounts")?.objects()
            ?.joinToString(", ") { "${it.optString("shortname")}: ${it.optString("url")}" }
        return LiveIntelFinding(
            id = "gravatar_$hash",
            sourcePlatform = "Gravatar",
            category = "Email Profile",
            summary = "A public Gravatar profile is linked to this email",
            profileOrPivotUrl = entry.str("profileUrl") ?: "https://gravatar.com/$hash",
            confidence = Confidence.VERIFIED,
            details = details(
                "Display name" to entry.str("displayName"),
                "Username" to entry.str("preferredUsername"),
                "About" to entry.str("aboutMe")?.take(160),
                "Location" to entry.str("currentLocation"),
                "Linked accounts" to accounts,
            ),
        )
    }

    // ---------- domains ----------

    private fun domainProbes(d: String): List<Probe> = listOf<Probe>(
        { listOfNotNull(rdap(d)) },
        { listOfNotNull(certTransparency(d)) },
        {
            listOf(
                link("pivot_dom_icann_$d", "ICANN Lookup", "Registration record for $d", "https://lookup.icann.org/en/lookup?name=$d"),
                link("pivot_dom_vt_$d", "VirusTotal", "Reputation and passive DNS for $d", "https://www.virustotal.com/gui/domain/$d"),
                link("pivot_dom_urlscan_$d", "urlscan.io", "Past scans of $d", "https://urlscan.io/search/#domain:$d"),
                link("pivot_dom_wayback_$d", "Wayback Machine", "Archived versions of $d", "https://web.archive.org/web/*/$d"),
            )
        },
    )

    private suspend fun rdap(d: String): LiveIntelFinding? {
        val r = get("https://rdap.org/domain/$d", "application/rdap+json") ?: return null
        if (r.code != 200) return null
        val j = runCatching { JSONObject(r.body) }.getOrNull() ?: return null
        val events = j.optJSONArray("events")?.objects().orEmpty()
        fun ev(action: String) = events.firstOrNull { it.optString("eventAction") == action }
            ?.optString("eventDate")?.take(10)
        val ns = j.optJSONArray("nameservers")?.objects()?.mapNotNull { it.str("ldhName")?.lowercase() }
            ?.joinToString(", ")
        val status = j.optJSONArray("status")?.let { a -> (0 until a.length()).joinToString(", ") { a.optString(it) } }
        val registrar = j.optJSONArray("entities")?.objects()?.firstOrNull { e ->
            e.optJSONArray("roles")?.let { roles -> (0 until roles.length()).any { roles.optString(it) == "registrar" } } == true
        }?.optJSONArray("vcardArray")?.optJSONArray(1)?.let { props ->
            (0 until props.length()).firstNotNullOfOrNull { i ->
                props.optJSONArray(i)?.takeIf { it.optString(0) == "fn" }?.optString(3)
            }
        }
        return LiveIntelFinding(
            id = "rdap_$d",
            sourcePlatform = "RDAP",
            category = "Domain Registration",
            summary = "Registration record found for $d",
            profileOrPivotUrl = "https://lookup.icann.org/en/lookup?name=$d",
            confidence = Confidence.VERIFIED,
            details = details(
                "Registrar" to registrar,
                "Registered" to ev("registration"),
                "Expires" to ev("expiration"),
                "Last changed" to ev("last changed"),
                "Status" to status,
                "Nameservers" to ns,
            ),
        )
    }

    private suspend fun certTransparency(d: String): LiveIntelFinding? {
        val r = get("https://crt.sh/?q=%25.$d&output=json") ?: return null
        if (r.code != 200) return null
        val arr = runCatching { JSONArray(r.body) }.getOrNull() ?: return null
        val names = sortedSetOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i)?.optString("name_value") ?: continue
            v.split('\n').forEach { n ->
                val c = n.trim().lowercase().removePrefix("*.")
                if (c.endsWith(d) && c != d) names.add(c)
            }
        }
        if (names.isEmpty()) return null
        return LiveIntelFinding(
            id = "crt_$d",
            sourcePlatform = "crt.sh",
            category = "Certificate Transparency",
            summary = "${names.size} subdomain(s) seen in public certificate logs",
            profileOrPivotUrl = "https://crt.sh/?q=%25.$d",
            confidence = Confidence.VERIFIED,
            details = mapOf("Subdomains" to names.take(30).joinToString(", ") + if (names.size > 30) " …" else ""),
        )
    }

    // ---------- phone ----------

    private fun phoneFindings(digits: String): List<LiveIntelFinding> {
        val util = PhoneNumberUtil.getInstance()
        val num = runCatching { util.parse("+$digits", null) }.getOrNull()?.takeIf { util.isValidNumber(it) }
            ?: runCatching { util.parse(digits, "OM") }.getOrNull()
        val out = mutableListOf<LiveIntelFinding>()
        if (num != null) {
            val valid = util.isValidNumber(num)
            val region = util.getRegionCodeForNumber(num)
            out += LiveIntelFinding(
                id = "phone_$digits",
                sourcePlatform = "Number analysis",
                category = "Phone",
                summary = if (valid) "Valid number (region ${region ?: "unknown"})" else "Not a valid number for any region",
                profileOrPivotUrl = "",
                confidence = Confidence.VERIFIED,
                details = details(
                    "International" to util.format(num, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL),
                    "Region" to region,
                    "Line type" to util.getNumberType(num).name,
                ),
            )
        }
        out += link("pivot_wa_$digits", "WhatsApp", "Open a WhatsApp chat with +$digits", "https://wa.me/$digits")
        out += link("pivot_tg_$digits", "Telegram", "Look up +$digits on Telegram", "https://t.me/+$digits")
        out += link("pivot_phone_google_$digits", "Google", "Search the number +$digits", "https://www.google.com/search?q=${enc("\"+$digits\"")}")
        return out
    }

    // ---------- names / free text ----------

    private fun searchPivots(q: String): List<LiveIntelFinding> = listOf(
        link("pivot_g_$q", "Google", "Exact-match search for \"$q\"", "https://www.google.com/search?q=${enc("\"$q\"")}"),
        link("pivot_ddg_$q", "DuckDuckGo", "Search \"$q\"", "https://duckduckgo.com/?q=${enc(q)}"),
        link("pivot_li_$q", "LinkedIn", "People matching \"$q\"", "https://www.linkedin.com/search/results/people/?keywords=${enc(q)}"),
        link("pivot_fb_$q", "Facebook", "Search \"$q\"", "https://www.facebook.com/search/top?q=${enc(q)}"),
        link("pivot_x_$q", "X", "Posts mentioning \"$q\"", "https://x.com/search?q=${enc(q)}"),
    )
}
