package com.example.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.ln

data class AutoEqProfile(
    val id: String,
    val name: String,
    val source: String,
    val formFactor: String, // "IEM", "Over-Ear", "TWS", "Soundbar"
    val preampDb: Float,
    val bands10Db: List<Float>,
    val remotePath: String? = null
)

/**
 * Curated offline AutoEq headphone/IEM preset pack + live search & ParametricEQ.txt/FixedBandEQ.txt
 * parser against `jaakkopasanen/AutoEq` on GitHub, mapping targets cleanly onto DualSync's
 * 10-band 32-bit float biquad EQ (31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz).
 */
class AutoEqRepository {
    companion object {
        private val DUALSYNC_BANDS_HZ = floatArrayOf(
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )

        private const val INDEX_URL =
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md"
        private const val RAW_RESULTS_BASE =
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/"

        /**
         * Curated built-in Harman-target AutoEq curves for popular IEMs, wired headphones, and TWS.
         */
        val CURATED_PACK: List<AutoEqProfile> = listOf(
            AutoEqProfile(
                id = "autoeq_moondrop_chu2",
                name = "Moondrop Chu II",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -3.8f,
                bands10Db = listOf(1.2f, 0.8f, -1.6f, -1.1f, 0.5f, 1.4f, 0.8f, -1.8f, -2.4f, 1.0f)
            ),
            AutoEqProfile(
                id = "autoeq_truthear_zero_red",
                name = "Truthear x Crinacle Zero:RED",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -2.6f,
                bands10Db = listOf(1.8f, 0.9f, -0.5f, -0.4f, 0.3f, 0.7f, 1.4f, 0.6f, -1.5f, 0.8f)
            ),
            AutoEqProfile(
                id = "autoeq_truthear_hexa",
                name = "Truthear Hexa",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -4.2f,
                bands10Db = listOf(3.2f, 2.4f, 0.8f, -0.6f, 0.2f, 0.5f, 1.2f, 0.8f, -1.2f, 1.1f)
            ),
            AutoEqProfile(
                id = "autoeq_7hz_salnotes_zero",
                name = "7Hz Salnotes Zero",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -4.1f,
                bands10Db = listOf(3.0f, 2.1f, 0.4f, -0.8f, -0.3f, 0.6f, 0.9f, -0.9f, -2.1f, 1.4f)
            ),
            AutoEqProfile(
                id = "autoeq_tangzu_waner",
                name = "Tangzu Wan'er S.G",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -3.0f,
                bands10Db = listOf(1.1f, 0.6f, -1.4f, -1.0f, 0.2f, 0.9f, 1.5f, -0.6f, -1.8f, 2.0f)
            ),
            AutoEqProfile(
                id = "autoeq_kiwi_cadenza",
                name = "Kiwi Ears Cadenza",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -3.4f,
                bands10Db = listOf(0.8f, 0.2f, -1.5f, -1.2f, 0.4f, 1.1f, 1.6f, -1.1f, -1.6f, 1.8f)
            ),
            AutoEqProfile(
                id = "autoeq_kz_zs10_pro",
                name = "KZ ZS10 Pro",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -4.8f,
                bands10Db = listOf(-1.8f, -2.2f, -2.8f, -1.0f, 1.6f, 2.2f, 0.5f, -3.4f, -4.2f, 0.6f)
            ),
            AutoEqProfile(
                id = "autoeq_moondrop_blessing3",
                name = "Moondrop Blessing 3",
                source = "AutoEq • Harman IEM",
                formFactor = "IEM",
                preampDb = -3.6f,
                bands10Db = listOf(2.8f, 2.0f, 0.5f, -0.2f, 0.0f, 0.4f, -0.6f, -0.4f, -1.0f, 0.8f)
            ),
            AutoEqProfile(
                id = "autoeq_sony_xm5",
                name = "Sony WH-1000XM5",
                source = "AutoEq • Harman Over-Ear",
                formFactor = "Over-Ear",
                preampDb = -5.2f,
                bands10Db = listOf(-2.4f, -3.8f, -4.6f, -2.6f, 0.9f, 2.4f, 3.2f, 2.6f, 1.2f, 2.8f)
            ),
            AutoEqProfile(
                id = "autoeq_hd600",
                name = "Sennheiser HD 600",
                source = "AutoEq • Harman Over-Ear",
                formFactor = "Over-Ear",
                preampDb = -5.4f,
                bands10Db = listOf(5.2f, 3.8f, 1.2f, -1.2f, -0.6f, 0.0f, -0.8f, -1.6f, 0.4f, 2.2f)
            ),
            AutoEqProfile(
                id = "autoeq_ath_m50x",
                name = "Audio-Technica ATH-M50x",
                source = "AutoEq • Harman Over-Ear",
                formFactor = "Over-Ear",
                preampDb = -4.6f,
                bands10Db = listOf(-0.6f, -2.2f, -2.8f, -0.8f, 1.8f, 1.2f, -1.4f, -2.2f, -1.8f, 1.6f)
            ),
            AutoEqProfile(
                id = "autoeq_dt770_80",
                name = "Beyerdynamic DT 770 Pro 80Ω",
                source = "AutoEq • Harman Over-Ear",
                formFactor = "Over-Ear",
                preampDb = -4.9f,
                bands10Db = listOf(1.6f, 0.8f, -1.2f, 2.0f, 0.6f, -0.4f, 1.8f, -1.2f, -5.2f, 0.8f)
            ),
            AutoEqProfile(
                id = "autoeq_airpods_pro2",
                name = "Apple AirPods Pro 2",
                source = "AutoEq • Harman TWS",
                formFactor = "TWS",
                preampDb = -2.2f,
                bands10Db = listOf(1.0f, 0.4f, -1.0f, -0.8f, 0.3f, 0.6f, 1.2f, 0.9f, -1.4f, 1.2f)
            ),
            AutoEqProfile(
                id = "autoeq_mivi_fort_s60_room",
                name = "Mivi Fort S60 (Balanced Room)",
                source = "DualSync • Soundbar Target",
                formFactor = "Soundbar",
                preampDb = -1.5f,
                bands10Db = listOf(1.8f, 2.4f, -1.2f, -1.8f, 0.8f, 1.6f, 2.2f, 1.8f, 1.4f, 1.0f)
            )
        )

        /**
         * Parses an AutoEq `FixedBandEQ.txt` or `ParametricEQ.txt` payload into our 10-band EQ curve.
         */
        fun parseAutoEqTextTo10Bands(text: String): Pair<Float, List<Float>>? {
            var preamp = 0f
            val accum = FloatArray(10)
            var foundAny = false

            val preampRegex = Regex("Preamp:\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*dB", RegexOption.IGNORE_CASE)
            val filterRegex = Regex(
                "Filter\\s+\\d+:\\s+ON\\s+\\w+\\s+Fc\\s+(\\d+(?:\\.\\d+)?)\\s*Hz\\s+Gain\\s+([-+]?\\d+(?:\\.\\d+)?)\\s*dB",
                RegexOption.IGNORE_CASE
            )

            text.lineSequence().forEach { line ->
                preampRegex.find(line)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let {
                    preamp = it.coerceIn(-12f, 6f)
                }
                filterRegex.find(line)?.let { m ->
                    val fc = m.groupValues[1].toFloatOrNull() ?: return@let
                    val gain = m.groupValues[2].toFloatOrNull() ?: return@let
                    if (fc > 10f) {
                        val nearestIdx = DUALSYNC_BANDS_HZ.indices.minByOrNull { idx ->
                            abs(ln(DUALSYNC_BANDS_HZ[idx].toDouble()) - ln(fc.toDouble()))
                        } ?: 0
                        accum[nearestIdx] = (accum[nearestIdx] + gain).coerceIn(-12f, 12f)
                        foundAny = true
                    }
                }
            }
            if (!foundAny) return null
            return preamp to accum.map { it.coerceIn(-12f, 12f) }
        }
    }

    @Volatile
    private var cachedIndexEntries: List<Pair<String, String>>? = null

    /**
     * Searches curated local AutoEq curves immediately, plus queries `jaakkopasanen/AutoEq`
     * online index when network is available.
     */
    suspend fun searchProfiles(query: String): List<AutoEqProfile> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        val curatedMatches = if (q.isBlank()) {
            CURATED_PACK
        } else {
            CURATED_PACK.filter {
                it.name.lowercase().contains(q) || it.formFactor.lowercase().contains(q)
            }
        }
        if (q.length < 2) return@withContext curatedMatches

        val onlineMatches = runCatching {
            val index = loadOrFetchIndex()
            val tokens = q.split(Regex("\\s+")).filter { it.isNotBlank() }
            index.asSequence()
                .filter { (name, _) ->
                    val low = name.lowercase()
                    tokens.all { low.contains(it) }
                }
                .take(12)
                .map { (name, relPath) ->
                    AutoEqProfile(
                        id = "github_${relPath.hashCode()}",
                        name = name,
                        source = "GitHub • jaakkopasanen/AutoEq",
                        formFactor = if (relPath.contains("in-ear", true)) "IEM" else "Headphone",
                        preampDb = 0f,
                        bands10Db = List(10) { 0f },
                        remotePath = relPath
                    )
                }
                .toList()
        }.getOrDefault(emptyList())

        val seenNames = curatedMatches.map { it.name.lowercase() }.toHashSet()
        curatedMatches + onlineMatches.filter { it.name.lowercase() !in seenNames }
    }

    /**
     * Resolves a remote `jaakkopasanen/AutoEq` profile by fetching its `FixedBandEQ.txt`
     * (or `ParametricEQ.txt` fallback) and mapping to DualSync's 10-band EQ.
     */
    suspend fun resolveProfileBands(profile: AutoEqProfile): AutoEqProfile = withContext(Dispatchers.IO) {
        val remote = profile.remotePath ?: return@withContext profile
        val cleanRel = remote.removePrefix("./").trim('/')
        val encodedRel = cleanRel.split("/").joinToString("/") { seg ->
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        val leafName = cleanRel.substringAfterLast("/")
        val encodedLeaf = URLEncoder.encode(leafName, "UTF-8").replace("+", "%20")

        val candidates = listOf(
            "$RAW_RESULTS_BASE$encodedRel/${encodedLeaf}%20FixedBandEQ.txt",
            "$RAW_RESULTS_BASE$encodedRel/${encodedLeaf}%20ParametricEQ.txt"
        )
        for (urlStr in candidates) {
            val payload = fetchText(urlStr) ?: continue
            val parsed = parseAutoEqTextTo10Bands(payload)
            if (parsed != null) {
                return@withContext profile.copy(
                    preampDb = parsed.first,
                    bands10Db = parsed.second
                )
            }
        }
        profile
    }

    private fun loadOrFetchIndex(): List<Pair<String, String>> {
        cachedIndexEntries?.let { return it }
        val md = fetchText(INDEX_URL) ?: return emptyList()
        // Markdown links look like: - [Moondrop Chu](./crinacle/711%20in-ear/Moondrop%20Chu)
        val linkRegex = Regex("\\[([^\\]]+)]\\(\\./([^)]+)\\)")
        val entries = ArrayList<Pair<String, String>>(2500)
        md.lineSequence().forEach { line ->
            val m = linkRegex.find(line) ?: return@forEach
            val name = m.groupValues[1].trim()
            val path = m.groupValues[2].replace("%20", " ").trim()
            if (name.isNotBlank() && path.isNotBlank()) {
                entries.add(name to path)
            }
        }
        if (entries.isNotEmpty()) {
            cachedIndexEntries = entries
        }
        return entries
    }

    private fun fetchText(urlStr: String): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "DualSync-Android/1.0")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return@runCatching null
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            text
        }.getOrNull()
    }
}
