package com.example.myapplication

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.myapplication.databinding.ActivityMainBinding
import com.example.myapplication.databinding.DialogForecastBinding
import com.example.myapplication.network.ForecastTimestamp
import com.example.myapplication.network.MeteoApiClient
import com.example.myapplication.network.Place
import com.example.myapplication.network.UnauthenticatedException
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    private var allPlaces: List<Place> = emptyList()
    private var selectedDivision: String? = null
    private var placesJob: Job? = null
    private var filterJob: Job? = null
    private var forecastJob: Job? = null
    private var activeForecastDialog: BottomSheetDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val currentUser = auth.currentUser
        if (currentUser == null) {
            redirectToAuth()
            return
        }

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences(OSMDROID_PREFS, MODE_PRIVATE)
        )
        Configuration.getInstance().userAgentValue = OSM_USER_AGENT

        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar(currentUser.email)
        setupMap()
        setupFilters()
        loadPlaces()
    }

    override fun onStart() {
        super.onStart()
        if (auth.currentUser == null) {
            redirectToAuth()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::binding.isInitialized) {
            binding.mapView.onResume()
        }
    }

    override fun onPause() {
        super.onPause()
        if (::binding.isInitialized) {
            binding.mapView.onPause()
        }
    }

    override fun onDestroy() {
        dismissForecastSheet()
        placesJob?.cancel()
        filterJob?.cancel()
        if (::binding.isInitialized) {
            binding.mapView.onDetach()
        }
        super.onDestroy()
    }

    private fun setupToolbar(userEmail: String?) {
        binding.toolbar.subtitle = userEmail.orEmpty()
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_logout -> {
                    logout()
                    true
                }
                R.id.action_refresh -> {
                    loadPlaces()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupMap() {
        val osmTileSource = XYTileSource(
            TILE_SOURCE_NAME,
            0,
            19,
            256,
            ".png",
            arrayOf("https://tile.openstreetmap.org/")
        )
        binding.mapView.apply {
            setTileSource(osmTileSource)
            setMultiTouchControls(true)
            controller.setZoom(DEFAULT_ZOOM)
            controller.setCenter(GeoPoint(LITHUANIA_LAT, LITHUANIA_LON))
        }
    }

    private fun setupFilters() {
        binding.searchEditText.doAfterTextChanged {
            scheduleFilterAndRender(recenterIfFiltered = false, debounceMs = SEARCH_DEBOUNCE_MS)
        }
    }

    private fun loadPlaces() {
        if (auth.currentUser == null) {
            Toast.makeText(this, R.string.error_unauthenticated, Toast.LENGTH_SHORT).show()
            redirectToAuth()
            return
        }

        placesJob?.cancel()
        binding.placesProgress.visibility = View.VISIBLE
        binding.statusTextView.setText(R.string.status_loading_places)

        lateinit var currentJob: Job
        currentJob = lifecycleScope.launch {
            try {
                val fetched = MeteoApiClient.service.getPlaces()
                    .filter { it.coordinates != null }

                if (auth.currentUser == null) {
                    redirectToAuth()
                    return@launch
                }

                allPlaces = fetched
                populateDivisionFilter(fetched)
                scheduleFilterAndRender(recenterIfFiltered = false, debounceMs = 0L)
            } catch (e: CancellationException) {
                throw e
            } catch (_: UnauthenticatedException) {
                Toast.makeText(this@MainActivity, R.string.error_unauthenticated, Toast.LENGTH_SHORT).show()
                redirectToAuth()
            } catch (e: Exception) {
                val message = e.localizedMessage
                binding.statusTextView.text = if (message.isNullOrBlank()) {
                    getString(R.string.error_load_places_unknown)
                } else {
                    getString(R.string.error_load_places, message)
                }
            } finally {
                if (placesJob === currentJob) {
                    binding.placesProgress.visibility = View.GONE
                }
            }
        }
        placesJob = currentJob
    }

    private fun populateDivisionFilter(places: List<Place>) {
        val allLabel = getString(R.string.filter_all_divisions)
        val divisions = listOf(allLabel) + places
            .mapNotNull { it.administrativeDivision?.takeIf { div -> div.isNotBlank() } }
            .distinct()
            .sorted()

        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_dropdown_item_1line,
            divisions
        )
        binding.divisionDropdown.setAdapter(adapter)
        binding.divisionDropdown.setText(selectedDivision ?: allLabel, false)
        binding.divisionDropdown.setOnItemClickListener { _, _, position, _ ->
            val picked = divisions[position]
            selectedDivision = if (picked == allLabel) null else picked
            scheduleFilterAndRender(recenterIfFiltered = selectedDivision != null, debounceMs = 0L)
        }
    }

    private fun scheduleFilterAndRender(recenterIfFiltered: Boolean, debounceMs: Long) {
        filterJob?.cancel()
        val query = binding.searchEditText.text?.toString()?.trim().orEmpty()
        val division = selectedDivision
        val placesSnapshot = allPlaces

        filterJob = lifecycleScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }

            val normalizedQuery = normalizeForSearch(query)
            val matching = withContext(Dispatchers.Default) {
                placesSnapshot.filter { place ->
                    val matchesDivision = division == null ||
                        place.administrativeDivision.equals(division, ignoreCase = true)
                    val matchesQuery = normalizedQuery.isEmpty() ||
                        normalizeForSearch(place.name).contains(normalizedQuery) ||
                        place.administrativeDivision?.let { normalizeForSearch(it).contains(normalizedQuery) } == true
                    matchesDivision && matchesQuery
                }
            }

            renderFilteredMarkers(matching, placesSnapshot.size, recenterIfFiltered)
        }
    }

    private fun renderFilteredMarkers(
        matching: List<Place>,
        totalCount: Int,
        recenterIfFiltered: Boolean
    ) {
        val visible = matching.take(MAX_VISIBLE_MARKERS)

        binding.statusTextView.text = when {
            matching.isEmpty() -> getString(R.string.status_no_places_match)
            matching.size > MAX_VISIBLE_MARKERS -> getString(
                R.string.status_places_capped,
                visible.size,
                matching.size
            )
            else -> getString(R.string.status_places_shown, visible.size, totalCount)
        }

        binding.mapView.overlays.clear()
        for (place in visible) {
            val coords = place.coordinates ?: continue
            val marker = Marker(binding.mapView).apply {
                position = GeoPoint(coords.latitude, coords.longitude)
                title = place.name
                subDescription = place.administrativeDivision.orEmpty()
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setOnMarkerClickListener { _, _ ->
                    showForecastBottomSheet(place)
                    true
                }
            }
            binding.mapView.overlays.add(marker)
        }
        binding.mapView.invalidate()

        if (recenterIfFiltered && visible.isNotEmpty()) {
            val firstCoords = visible.first().coordinates
            if (firstCoords != null) {
                binding.mapView.controller.animateTo(
                    GeoPoint(firstCoords.latitude, firstCoords.longitude)
                )
            }
        }
    }

    private fun normalizeForSearch(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
    }

    private fun showForecastBottomSheet(place: Place) {
        if (auth.currentUser == null) {
            Toast.makeText(this, R.string.error_unauthenticated, Toast.LENGTH_SHORT).show()
            redirectToAuth()
            return
        }

        dismissForecastSheet()

        val dialog = BottomSheetDialog(this)
        activeForecastDialog = dialog
        val sheetBinding = DialogForecastBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.placeNameTextView.text = place.name
        sheetBinding.placeDivisionTextView.text = place.administrativeDivision.orEmpty()
        sheetBinding.closeButton.setOnClickListener { dialog.dismiss() }

        fun loadForecast() {
            if (auth.currentUser == null) {
                dialog.dismiss()
                redirectToAuth()
                return
            }

            sheetBinding.loadingContainer.visibility = View.VISIBLE
            sheetBinding.errorContainer.visibility = View.GONE
            sheetBinding.forecastContentContainer.visibility = View.GONE

            forecastJob?.cancel()
            forecastJob = lifecycleScope.launch {
                try {
                    val response = MeteoApiClient.service.getLongTermForecast(place.code)
                    val nearest = findNearestForecast(response.forecastTimestamps.orEmpty())
                    if (nearest == null) {
                        sheetBinding.loadingContainer.visibility = View.GONE
                        sheetBinding.errorContainer.visibility = View.VISIBLE
                        sheetBinding.forecastErrorTextView.setText(R.string.forecast_unavailable)
                    } else {
                        bindForecastSummary(sheetBinding, nearest)
                        sheetBinding.loadingContainer.visibility = View.GONE
                        sheetBinding.forecastContentContainer.visibility = View.VISIBLE
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: UnauthenticatedException) {
                    dialog.dismiss()
                    Toast.makeText(this@MainActivity, R.string.error_unauthenticated, Toast.LENGTH_SHORT).show()
                    redirectToAuth()
                } catch (e: Exception) {
                    sheetBinding.loadingContainer.visibility = View.GONE
                    sheetBinding.errorContainer.visibility = View.VISIBLE
                    val message = e.localizedMessage
                    sheetBinding.forecastErrorTextView.text = if (message.isNullOrBlank()) {
                        getString(R.string.forecast_error_unknown)
                    } else {
                        getString(R.string.forecast_error, message)
                    }
                }
            }
        }

        sheetBinding.retryButton.setOnClickListener { loadForecast() }
        dialog.setOnDismissListener {
            forecastJob?.cancel()
            forecastJob = null
            if (activeForecastDialog === dialog) {
                activeForecastDialog = null
            }
        }

        dialog.show()
        loadForecast()
    }

    private fun dismissForecastSheet() {
        forecastJob?.cancel()
        forecastJob = null
        activeForecastDialog?.dismiss()
        activeForecastDialog = null
    }

    private fun findNearestForecast(timestamps: List<ForecastTimestamp>): ForecastTimestamp? {
        if (timestamps.isEmpty()) return null
        val utcFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val nowUtc = utcFormat.format(Date())
        return timestamps.firstOrNull { it.forecastTimeUtc >= nowUtc } ?: timestamps.last()
    }

    private fun bindForecastSummary(
        sheetBinding: DialogForecastBinding,
        forecast: ForecastTimestamp
    ) {
        sheetBinding.forecastTimeTextView.text = getString(
            R.string.forecast_time_utc,
            forecast.forecastTimeUtc
        )
        sheetBinding.conditionValueTextView.text = getConditionLabel(forecast.conditionCode)
        sheetBinding.temperatureValueTextView.text = getString(
            R.string.format_temperature,
            forecast.airTemperature
        )
        sheetBinding.feelsLikeValueTextView.text = getString(
            R.string.format_temperature,
            forecast.feelsLikeTemperature
        )
        sheetBinding.windSpeedValueTextView.text = getString(
            R.string.format_wind_speed,
            forecast.windSpeed
        )
        sheetBinding.humidityValueTextView.text = getString(
            R.string.format_humidity,
            forecast.relativeHumidity
        )
    }

    private fun getConditionLabel(code: String?): String {
        val resId = when (code) {
            "clear" -> R.string.condition_clear
            "partly-cloudy" -> R.string.condition_partly_cloudy
            "cloudy-with-sunny-intervals" -> R.string.condition_cloudy_with_sunny_intervals
            "cloudy" -> R.string.condition_cloudy
            "light-rain" -> R.string.condition_light_rain
            "rain" -> R.string.condition_rain
            "heavy-rain" -> R.string.condition_heavy_rain
            "thunder" -> R.string.condition_thunder
            "isolated-thunderstorms" -> R.string.condition_isolated_thunderstorms
            "thunderstorms" -> R.string.condition_thunderstorms
            "heavy-rain-with-thunderstorms" -> R.string.condition_heavy_rain_with_thunderstorms
            "light-sleet" -> R.string.condition_light_sleet
            "sleet" -> R.string.condition_sleet
            "freezing-rain" -> R.string.condition_freezing_rain
            "hail" -> R.string.condition_hail
            "light-snow" -> R.string.condition_light_snow
            "snow" -> R.string.condition_snow
            "heavy-snow" -> R.string.condition_heavy_snow
            "fog" -> R.string.condition_fog
            else -> R.string.condition_unknown
        }
        return getString(resId)
    }

    private fun logout() {
        dismissForecastSheet()
        placesJob?.cancel()
        filterJob?.cancel()
        allPlaces = emptyList()
        if (::binding.isInitialized) {
            binding.mapView.overlays.clear()
            binding.mapView.invalidate()
        }
        auth.signOut()
        Toast.makeText(this, R.string.msg_signed_out, Toast.LENGTH_SHORT).show()
        redirectToAuth()
    }

    private fun redirectToAuth() {
        val intent = Intent(this, AuthActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    companion object {
        private const val OSMDROID_PREFS = "osmdroid_prefs"
        private const val OSM_USER_AGENT = "MeteoMap-MADT-Lab6/1.0 (Android)"
        private const val TILE_SOURCE_NAME = "OSM-MeteoMap"
        private const val LITHUANIA_LAT = 55.1694
        private const val LITHUANIA_LON = 23.8813
        private const val DEFAULT_ZOOM = 7.5
        private const val MAX_VISIBLE_MARKERS = 100
        private const val SEARCH_DEBOUNCE_MS = 250L
        private val DIACRITICS_REGEX = "\\p{Mn}+".toRegex()
    }
}
