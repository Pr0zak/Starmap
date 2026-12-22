package com.starmap.app.sky

import com.starmap.app.astro.AstroMath
import com.starmap.app.astro.MeteorShowers
import java.text.Normalizer
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2

/** Something the user can search for and be guided to. */
sealed interface SearchTarget {
    val label: String

    data class StarT(val index: Int, override val label: String) : SearchTarget
    data class PlanetT(override val label: String) : SearchTarget
    data class AsteroidT(override val label: String) : SearchTarget
    data class CometT(override val label: String) : SearchTarget
    data class MessierT(override val label: String) : SearchTarget
    data class ConstellationT(override val label: String) : SearchTarget
    data class ShowerT(override val label: String) : SearchTarget // a meteor shower's radiant
    data class SpecialT(override val label: String) : SearchTarget // Sun, Moon, ISS
}

/**
 * An indexed, searchable entry (built once from the loaded catalogs). [demote] lowers its
 * score, for names that would otherwise crowd out a better-known object.
 */
class SearchEntry(
    val target: SearchTarget,
    val display: String,
    val kind: String,
    val key: String,
    val demote: Int = 0,
)

/** A ranked search hit shown in the UI. */
data class SearchResult(val target: SearchTarget, val display: String, val kind: String)

/**
 * Tiny dependency-free fuzzy matcher: exact > prefix > word-boundary substring >
 * substring > in-order subsequence. Good enough to find "betelgeuse" from "bet"
 * or "canis major" from "α CMa".
 */
object FuzzySearch {

    private val greek = mapOf(
        'α' to "alpha", 'β' to "beta", 'γ' to "gamma", 'δ' to "delta", 'ε' to "epsilon",
        'ζ' to "zeta", 'η' to "eta", 'θ' to "theta", 'ι' to "iota", 'κ' to "kappa",
        'λ' to "lambda", 'μ' to "mu", 'ν' to "nu", 'ξ' to "xi", 'ο' to "omicron",
        'π' to "pi", 'ρ' to "rho", 'σ' to "sigma", 'τ' to "tau", 'υ' to "upsilon",
        'φ' to "phi", 'χ' to "chi", 'ψ' to "psi", 'ω' to "omega",
    )

    /** Lowercase, romanize Greek letters, strip accents and punctuation. */
    fun normalize(s: String): String {
        val sb = StringBuilder()
        for (c in s.lowercase()) {
            val g = greek[c]
            if (g != null) sb.append(g).append(' ') else sb.append(c)
        }
        val nfd = Normalizer.normalize(sb, Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun score(q: String, key: String): Int {
        if (q.isEmpty()) return 0
        if (key == q) return 1000
        val idx = key.indexOf(q)
        if (idx == 0) return 850 - (key.length - q.length).coerceAtMost(100)
        if (idx > 0) {
            val boundary = key[idx - 1] == ' '
            return (if (boundary) 720 else 600) - idx - (key.length - q.length).coerceAtMost(50)
        }
        // In-order subsequence.
        var ki = 0; var qi = 0; var gaps = 0; var first = -1
        while (ki < key.length && qi < q.length) {
            if (key[ki] == q[qi]) {
                if (first < 0) first = ki
                qi++
            } else if (qi > 0) {
                gaps++
            }
            ki++
        }
        return if (qi == q.length) (400 - first - gaps).coerceAtLeast(1) else -1
    }

    fun search(query: String, entries: List<SearchEntry>, limit: Int = 40): List<SearchResult> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        return entries.asSequence()
            .mapNotNull { e -> score(q, e.key).takeIf { it > 0 }?.let { (it - e.demote).coerceAtLeast(1) to e } }
            .sortedWith(compareByDescending<Pair<Int, SearchEntry>> { it.first }
                .thenBy { it.second.display.length })
            .take(limit)
            .map { SearchResult(it.second.target, it.second.display, it.second.kind) }
            .toList()
    }
}

/** Common nicknames / asterisms so "big dipper" finds Ursa Major, etc. (keyed by IAU abbr). */
val constellationAliases: Map<String, String> = mapOf(
    "uma" to "big dipper plough plow saucepan the great bear wagon",
    "umi" to "little dipper little bear",
    "ori" to "the hunter orions belt",
    "cyg" to "northern cross the swan",
    "sgr" to "the teapot the archer",
    "sco" to "the scorpion fishhook",
    "cru" to "southern cross",
    "leo" to "the lion the sickle",
    "tau" to "the bull pleiades seven sisters hyades",
    "gem" to "the twins",
    "cas" to "the w the queen",
    "lyr" to "the harp",
    "aql" to "the eagle",
    "cma" to "great dog",
    "cmi" to "little dog",
    "boo" to "the herdsman the kite",
    "peg" to "great square the winged horse",
    "and" to "the chained princess",
    "aur" to "the charioteer",
    "del" to "the dolphin jobs coffin",
    "crv" to "the crow",
    "her" to "the keystone",
)

/**
 * A search result as the object its card would show, placed where it is in [model]. The
 * position is missing when its layer isn't in the model (comets switched off, say).
 */
fun identifiedFrom(r: SearchResult, model: SkyModel?): IdentifiedObject {
    val target = r.target
    val kind = when {
        target !is SearchTarget.SpecialT -> r.kind
        target.label == "Sun" -> "Star"
        target.label == "Moon" -> "Moon"
        else -> r.kind
    }
    val enu = model?.let { resolveTargetEnu(it, target) }
    return IdentifiedObject(
        name = r.display,
        kind = kind,
        detail = "",
        target = target,
        altDeg = enu?.let { Math.toDegrees(asin(it[2].coerceIn(-1f, 1f).toDouble())).toFloat() },
        azDeg = enu?.let { ((Math.toDegrees(atan2(it[0].toDouble(), it[1].toDouble())) + 360.0) % 360.0).toFloat() },
        mag = when (target) {
            is SearchTarget.StarT -> model?.starMag?.getOrNull(target.index)
            is SearchTarget.CometT -> model?.comets?.firstOrNull { it.name == target.label }?.magnitude
            is SearchTarget.MessierT -> model?.messier?.firstOrNull { it.name == target.label }?.mag
            else -> null
        },
        note = when {
            kind == "Moon" -> model?.moonDetail?.substringBefore('\n')
            target is SearchTarget.ShowerT -> MeteorShowers.all.firstOrNull { it.name == target.label }?.let(::showerNote)
            else -> null
        },
    )
}

private fun showerNote(s: MeteorShowers.Shower): String {
    fun day(mmdd: Int) = "${mmdd % 100} ${Month.of(mmdd / 100).getDisplayName(TextStyle.FULL, Locale.US)}"
    return "the shower peaks around ${day(s.peak)} every year, with at most ${s.zhr} meteors an hour in ideal " +
        "conditions. The position is the point its meteors seem to come from"
}

/** Resolves the current local ENU direction of a search target from the sky model. */
fun resolveTargetEnu(model: SkyModel, target: SearchTarget): FloatArray? = when (target) {
    is SearchTarget.StarT -> if (target.index in 0 until model.count) {
        val b = target.index * 3
        floatArrayOf(model.starEnu[b], model.starEnu[b + 1], model.starEnu[b + 2])
    } else {
        null
    }
    is SearchTarget.PlanetT -> model.planets.firstOrNull { it.name == target.label }?.enu
    is SearchTarget.AsteroidT -> model.asteroids.firstOrNull { it.name == target.label }?.enu
    is SearchTarget.CometT -> model.comets.firstOrNull { it.name == target.label }?.enu
    is SearchTarget.MessierT -> model.messier.firstOrNull { it.name == target.label }?.enu
    is SearchTarget.ConstellationT -> model.constellations.firstOrNull { it.name == target.label }?.labelEnu
    // Worked out here rather than read from the model, which only lists showers active today.
    is SearchTarget.ShowerT -> MeteorShowers.all.firstOrNull { it.name == target.label }?.let { s ->
        val lst = AstroMath.lstDegrees(AstroMath.julianDay(model.timeMillis), model.location.longitude)
        val basis = AstroMath.enuBasis(lst, model.location.latitude)
        val v = AstroMath.equatorialToVec(s.raDeg, s.decDeg)
        floatArrayOf(
            AstroMath.dot(v, basis.east).toFloat(),
            AstroMath.dot(v, basis.north).toFloat(),
            AstroMath.dot(v, basis.up).toFloat(),
        )
    }
    is SearchTarget.SpecialT -> when (target.label) {
        "Sun" -> model.sun?.enu
        "Moon" -> model.moon?.enu
        else -> {
            var r: FloatArray? = null
            for (i in 0 until model.satCount) {
                if (model.satNames[i].contains(target.label, ignoreCase = true)) {
                    val b = i * 3
                    r = floatArrayOf(model.satEnu[b], model.satEnu[b + 1], model.satEnu[b + 2])
                    break
                }
            }
            r
        }
    }
}
