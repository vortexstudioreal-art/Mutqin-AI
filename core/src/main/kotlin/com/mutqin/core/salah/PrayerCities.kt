/**
 * Places the timetable can be computed for without asking the device.
 *
 * Location is the primary answer, but it is not the only one: a learner may
 * refuse the permission, may be indoors with no fix, or may want to see the
 * times for a city they are travelling to. A short bundled list is a better
 * fallback than either a blank screen or a silent default the learner never
 * chose.
 *
 * The list is deliberately shallow — one well-known point per city is enough,
 * because prayer times vary by about a minute per 5 km and the screen shows
 * minutes.
 */
package com.mutqin.core.salah

/** A named place a learner can pick by hand. */
val PRAYER_CITIES: List<PrayerPlace> = listOf(
    PrayerPlace("Bauchi, Nigeria", 10.3158, 9.8442),
    PrayerPlace("Abuja, Nigeria", 9.0765, 7.3986),
    PrayerPlace("Kano, Nigeria", 12.0022, 8.5920),
    PrayerPlace("Kaduna, Nigeria", 10.5222, 7.4383),
    PrayerPlace("Lagos, Nigeria", 6.5244, 3.3792),
    PrayerPlace("Ibadan, Nigeria", 7.3775, 3.9470),
    PrayerPlace("Ilorin, Nigeria", 8.4966, 4.5421),
    PrayerPlace("Jos, Nigeria", 9.8965, 8.8583),
    PrayerPlace("Maiduguri, Nigeria", 11.8311, 13.1510),
    PrayerPlace("Port Harcourt, Nigeria", 4.8156, 7.0498),
    PrayerPlace("Sokoto, Nigeria", 13.0059, 5.2476),
    PrayerPlace("Zaria, Nigeria", 11.0855, 7.7199),
    PrayerPlace("Enugu, Nigeria", 6.4584, 7.5464),
    PrayerPlace("Makkah, Saudi Arabia", 21.4225, 39.8262),
    PrayerPlace("Madinah, Saudi Arabia", 24.4672, 39.6111),
    PrayerPlace("Riyadh, Saudi Arabia", 24.7136, 46.6753),
    PrayerPlace("Cairo, Egypt", 30.0444, 31.2357),
    PrayerPlace("Istanbul, Türkiye", 41.0082, 28.9784),
    PrayerPlace("Dubai, UAE", 25.2048, 55.2708),
    PrayerPlace("Doha, Qatar", 25.2854, 51.5310),
    PrayerPlace("Amman, Jordan", 31.9454, 35.9284),
    PrayerPlace("Baghdad, Iraq", 33.3152, 44.3661),
    PrayerPlace("Karachi, Pakistan", 24.8607, 67.0011),
    PrayerPlace("Lahore, Pakistan", 31.5204, 74.3587),
    PrayerPlace("Islamabad, Pakistan", 33.6844, 73.0479),
    PrayerPlace("Dhaka, Bangladesh", 23.8103, 90.4125),
    PrayerPlace("Delhi, India", 28.6139, 77.2090),
    PrayerPlace("Jakarta, Indonesia", -6.2088, 106.8456),
    PrayerPlace("Kuala Lumpur, Malaysia", 3.1390, 101.6869),
    PrayerPlace("London, United Kingdom", 51.5074, -0.1278),
    PrayerPlace("Toronto, Canada", 43.6532, -79.3832),
    PrayerPlace("New York, USA", 40.7128, -74.0060),
    PrayerPlace("Nairobi, Kenya", -1.2921, 36.8219),
    PrayerPlace("Dakar, Senegal", 14.7167, -17.4677),
    PrayerPlace("Casablanca, Morocco", 33.5731, -7.5898),
    PrayerPlace("Cape Town, South Africa", -33.9249, 18.4241),
)

/** The fallback when nothing else is known: the app's original fixed point. */
val DEFAULT_PRAYER_PLACE: PrayerPlace = PRAYER_CITIES.first()

/** Case-insensitive search over the bundled list. Blank returns the whole list. */
fun searchPrayerCities(query: String): List<PrayerPlace> {
    val q = query.trim()
    if (q.isEmpty()) return PRAYER_CITIES
    return PRAYER_CITIES.filter { it.name.contains(q, ignoreCase = true) }
}
