package com.example.myapplication.network

import com.google.firebase.auth.FirebaseAuth
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException
import java.util.concurrent.TimeUnit

class UnauthenticatedException : IOException("Authenticated user required for API requests")

class AuthGuardInterceptor(
    private val isAuthenticated: () -> Boolean = { FirebaseAuth.getInstance().currentUser != null }
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (!isAuthenticated()) {
            throw UnauthenticatedException()
        }
        return chain.proceed(chain.request())
    }
}

interface MeteoApiService {
    @GET("places")
    suspend fun getPlaces(): List<Place>

    @GET("places/{placeCode}/forecasts/long-term")
    suspend fun getLongTermForecast(
        @Path("placeCode") placeCode: String
    ): ForecastResponse
}

object MeteoApiClient {
    private const val BASE_URL = "https://api.meteo.lt/v1/"
    private const val TIMEOUT_SECONDS = 15L

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(AuthGuardInterceptor())
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    val service: MeteoApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MeteoApiService::class.java)
    }
}
