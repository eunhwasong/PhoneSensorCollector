package com.uvr.hqs_phone.privacy

import android.content.Context
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

object PlaceClassifier {
    private const val PREFS_NAME = "hqs_place_classifier"
    private const val ANCHORS_KEY = "place_anchors_v1"
    private const val ANCHOR_RADIUS_METERS = 200.0
    private const val MAX_ACCEPTED_ACCURACY_METERS = 200f
    private const val MAX_ANCHORS = 20
    private const val CONFIRMED_SUPPORT_COUNT = 2

    @Synchronized
    fun classify(context: Context, location: Location, timestampMs: Long): PlaceClassification {
        if (location.accuracy > MAX_ACCEPTED_ACCURACY_METERS) {
            return PlaceClassification("unknown", "low_accuracy")
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val anchors = loadAnchors(prefs.getString(ANCHORS_KEY, null))
        val matched = anchors
            .map { anchor ->
                anchor to distanceMeters(
                    location.latitude,
                    location.longitude,
                    anchor.latitude,
                    anchor.longitude
                )
            }
            .filter { (_, distance) -> distance <= ANCHOR_RADIUS_METERS }
            .minByOrNull { (_, distance) -> distance }

        if (matched != null) {
            val (anchor, distance) = matched
            anchor.supportCount += 1
            saveAnchors(context, anchors)
            val confidence = anchor.confidence()
            return PlaceClassification(
                anchor.label,
                "matched_existing_anchor;distance_m=${distance.roundToInt()};support=${anchor.supportCount};confidence=$confidence"
            )
        }

        if (anchors.size >= MAX_ANCHORS) {
            return PlaceClassification("other", "outside_known_anchors;max_anchors_reached")
        }

        val newAnchor = PlaceAnchor(
            label = "anchor_${anchors.size + 1}",
            latitude = location.latitude,
            longitude = location.longitude,
            supportCount = 1
        )
        anchors.add(newAnchor)
        saveAnchors(context, anchors)
        return PlaceClassification(
            newAnchor.label,
            "created_pending_anchor;support=1;confidence=${newAnchor.confidence()}"
        )
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val results = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0].toDouble()
    }

    private fun loadAnchors(raw: String?): MutableList<PlaceAnchor> {
        if (raw.isNullOrBlank()) return mutableListOf()
        return runCatching {
            val array = JSONArray(raw)
            MutableList(array.length()) { index ->
                val item = array.getJSONObject(index)
                PlaceAnchor(
                    label = item.getString("label"),
                    latitude = item.getDouble("latitude"),
                    longitude = item.getDouble("longitude"),
                    supportCount = item.optInt("supportCount", 1).coerceAtLeast(1)
                )
            }
        }.getOrDefault(mutableListOf())
    }

    private fun saveAnchors(context: Context, anchors: List<PlaceAnchor>) {
        val array = JSONArray()
        anchors.forEach { anchor ->
            array.put(
                JSONObject()
                    .put("label", anchor.label)
                    .put("latitude", anchor.latitude)
                    .put("longitude", anchor.longitude)
                    .put("supportCount", anchor.supportCount)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(ANCHORS_KEY, array.toString())
            .apply()
    }

    private data class PlaceAnchor(
        val label: String,
        val latitude: Double,
        val longitude: Double,
        var supportCount: Int
    ) {
        fun confidence(): String =
            if (supportCount >= CONFIRMED_SUPPORT_COUNT) "confirmed" else "pending"
    }
}

data class PlaceClassification(
    val label: String,
    val reason: String
)
