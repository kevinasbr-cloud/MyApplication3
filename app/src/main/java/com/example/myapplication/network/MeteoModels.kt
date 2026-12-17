package com.example.myapplication.network

import com.google.gson.annotations.SerializedName

data class Place(
    @SerializedName("code") val code: String,
    @SerializedName("name") val name: String,
    @SerializedName("administrativeDivision") val administrativeDivision: String?,
    @SerializedName("countryCode") val countryCode: String?,
    @SerializedName("coordinates") val coordinates: Coordinates?
)

data class Coordinates(
    @SerializedName("latitude") val latitude: Double,
    @SerializedName("longitude") val longitude: Double
)

data class ForecastResponse(
    @SerializedName("place") val place: Place?,
    @SerializedName("forecastType") val forecastType: String?,
    @SerializedName("forecastCreationTimeUtc") val forecastCreationTimeUtc: String?,
    @SerializedName("forecastTimestamps") val forecastTimestamps: List<ForecastTimestamp>? = null
)

data class ForecastTimestamp(
    @SerializedName("forecastTimeUtc") val forecastTimeUtc: String,
    @SerializedName("airTemperature") val airTemperature: Double,
    @SerializedName("feelsLikeTemperature") val feelsLikeTemperature: Double,
    @SerializedName("windSpeed") val windSpeed: Double,
    @SerializedName("relativeHumidity") val relativeHumidity: Int,
    @SerializedName("conditionCode") val conditionCode: String?
)
