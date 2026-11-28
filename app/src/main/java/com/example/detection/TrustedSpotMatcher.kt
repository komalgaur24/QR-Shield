package com.example.detection

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import java.security.MessageDigest
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

enum class SpotCheckStatus {
    MATCHES_SPOT,
    SWAPPED_STICKER,
}

enum class SpotMatchReason {
    USER_SELECTED,
    NEARBY_COARSE_LOCATION,
}

data class SpotComparisonResult(
    val spot: TrustedSpotEntity,
    val status: SpotCheckStatus,
    val matchReason: SpotMatchReason,
    val expectedDomain: String,
    val foundDomain: String,
    val expectedFingerprint: String,
    val foundFingerprint: String,
    val exactAddressMatch: Boolean,
    val distanceMeters: Double?,
)

/**
 * On-device helper for Feature 2 (Trusted Spots & Swap Alarm):
 * - Rounds optional coarse coordinates to ~100 m grid cells (0.001 deg ~ 111 m).
 * - Never requests fine/GPS-only background permissions; strictly ACCESS_COARSE_LOCATION.
 * - Compares scanned registrable domains & URL SHA-256 fingerprints against saved spots.
 */
object TrustedSpotMatcher {

    const val NEARBY_RADIUS_METERS = 200.0

    fun roundTo100Meters(coord: Double): Double = round(coord * 1000.0) / 1000.0

    fun formatRoundedCoord(coord: Double): String = "%.3f".format(java.util.Locale.US, roundTo100Meters(coord))

    fun hasCoarseLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Reads best last-known location only if ACCESS_COARSE_LOCATION is already granted,
     * and immediately rounds latitude/longitude to ~100 m before returning.
     */
    @SuppressLint("MissingPermission")
    fun readCoarseLocationRounded(context: Context): Pair<Double, Double>? {
        if (!hasCoarseLocationPermission(context)) return null
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return null
            val candidates = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
                LocationManager.GPS_PROVIDER,
            ).mapNotNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }
            val best: Location = candidates.maxByOrNull { it.time } ?: return null
            roundTo100Meters(best.latitude) to roundTo100Meters(best.longitude)
        }.getOrNull()
    }

    fun haversineMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Double {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return earthRadiusMeters * c
    }

    fun findNearestSpot(
        spots: List<TrustedSpotEntity>,
        coarseLat: Double,
        coarseLon: Double,
        maxDistanceMeters: Double = NEARBY_RADIUS_METERS,
    ): Pair<TrustedSpotEntity, Double>? {
        val rLat = roundTo100Meters(coarseLat)
        val rLon = roundTo100Meters(coarseLon)
        return spots
            .mapNotNull { spot ->
                val sLat = spot.coarseLat ?: return@mapNotNull null
                val sLon = spot.coarseLon ?: return@mapNotNull null
                val dist = haversineMeters(rLat, rLon, sLat, sLon)
                if (dist <= maxDistanceMeters) spot to dist else null
            }
            .minByOrNull { it.second }
    }

    fun extractDomainKey(scan: ScanEntity): String {
        return scan.registrableDomain
            .ifBlank { scan.host }
            .ifBlank { scan.payloadType }
            .trim()
            .lowercase()
    }

    fun computeAddressFingerprint(scan: ScanEntity): String {
        val canonical = scan.normalizedUrl.ifBlank { scan.rawPayloadRedacted }
        val bytes = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun compareScanAgainstSpot(
        scan: ScanEntity,
        spot: TrustedSpotEntity,
        matchReason: SpotMatchReason,
        distanceMeters: Double? = null,
    ): SpotComparisonResult {
        val foundDomain = extractDomainKey(scan)
        val expectedDomain = spot.registrableDomain.trim().lowercase()
        val foundFp = computeAddressFingerprint(scan)
        val expectedFp = spot.addressFingerprint

        val domainMatches = expectedDomain.isNotEmpty() && foundDomain == expectedDomain
        val exactAddressMatch = foundFp == expectedFp || scan.payloadSha256 == expectedFp
        val status = if (domainMatches) SpotCheckStatus.MATCHES_SPOT else SpotCheckStatus.SWAPPED_STICKER

        return SpotComparisonResult(
            spot = spot,
            status = status,
            matchReason = matchReason,
            expectedDomain = expectedDomain.ifEmpty { spot.expectedDisplay },
            foundDomain = foundDomain.ifEmpty { scan.defangedDisplay },
            expectedFingerprint = expectedFp,
            foundFingerprint = foundFp,
            exactAddressMatch = exactAddressMatch,
            distanceMeters = distanceMeters,
        )
    }
}
