package com.example.parkkkk

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.example.parkkkk.ui.theme.PARKKKKTheme
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

data class LatLng(val latitude: Double, val longitude: Double)

class MainActivity : ComponentActivity() {
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osmdroid", MODE_PRIVATE)
        )
        Configuration.getInstance().userAgentValue = packageName

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        setContent {
            PARKKKKTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ParkAppScreen(
                        fusedLocationClient = fusedLocationClient,
                        saveLocationCallback = { latLng -> saveLocation(latLng) },
                        loadLocationCallback = { loadSavedLocation() },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun saveLocation(latLng: LatLng) {
        getPreferences(MODE_PRIVATE)?.edit()?.apply {
            putString("latitude", latLng.latitude.toString())
            putString("longitude", latLng.longitude.toString())
            apply()
        }
    }

    private fun loadSavedLocation(): LatLng? {
        val prefs = getPreferences(MODE_PRIVATE) ?: return null
        val latitude = prefs.getString("latitude", null)?.toDoubleOrNull() ?: return null
        val longitude = prefs.getString("longitude", null)?.toDoubleOrNull() ?: return null
        return LatLng(latitude, longitude)
    }
}

@Composable
fun ParkAppScreen(
    fusedLocationClient: FusedLocationProviderClient,
    saveLocationCallback: (LatLng) -> Unit,
    loadLocationCallback: () -> LatLng?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var showRationale by remember { mutableStateOf(false) }

    var currentLocation by remember { mutableStateOf<LatLng?>(null) }
    var carLocation by remember { mutableStateOf<LatLng?>(loadLocationCallback()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasLocationPermission = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            try {
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    if (location != null) {
                        currentLocation = LatLng(location.latitude, location.longitude)
                    }
                }

                // Request continuous location updates so the navigation arrow moves dynamically as the user moves
                val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000L)
                    .setMinUpdateIntervalMillis(2000L)
                    .build()

                val locationCallback = object : LocationCallback() {
                    override fun onLocationResult(locationResult: LocationResult) {
                        locationResult.lastLocation?.let { location ->
                            currentLocation = LatLng(location.latitude, location.longitude)
                        }
                    }
                }

                fusedLocationClient.requestLocationUpdates(
                    locationRequest,
                    locationCallback,
                    Looper.getMainLooper()
                )
            } catch (e: SecurityException) {
                e.printStackTrace()
            }
        } else {
            val activity = context as? ComponentActivity
            if (activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            ) {
                showRationale = true
            } else {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text("Location Permission Required") },
            text = { Text("This app needs location access to show your moving navigation arrow on the map and remember where you parked your car.") },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }) {
                    Text("Grant")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRationale = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(object : XYTileSource(
                        "MapTiler", 0, 19, 256, ".png", arrayOf("https://api.maptiler.com/maps/streets-v2/")
                    ) {
                        override fun getTileURLString(pTile: Long): String {
                            val zoom = org.osmdroid.util.MapTileIndex.getZoom(pTile)
                            val x = org.osmdroid.util.MapTileIndex.getX(pTile)
                            val y = org.osmdroid.util.MapTileIndex.getY(pTile)
                            return "https://api.maptiler.com/maps/streets-v2/$zoom/$x/$y.png?key=JNICyYtXHvumD9RSEXnT"
                        }
                    })
                    setMultiTouchControls(true)
                    controller.setZoom(16.0)
                    controller.setCenter(GeoPoint(37.7749, -122.4194))
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { mapView ->
                mapView.overlays.clear()

                val centerPoint = if (carLocation != null) {
                    GeoPoint(carLocation!!.latitude, carLocation!!.longitude)
                } else if (currentLocation != null) {
                    GeoPoint(currentLocation!!.latitude, currentLocation!!.longitude)
                } else {
                    GeoPoint(37.7749, -122.4194)
                }
                mapView.controller.setCenter(centerPoint)

                // Add Moving Navigation Arrow Indicator for current location
                if (currentLocation != null) {
                    val userMarker = Marker(mapView).apply {
                        position = GeoPoint(currentLocation!!.latitude, currentLocation!!.longitude)
                        title = "Your Location"
                        icon = ContextCompat.getDrawable(context, R.drawable.ic_navigation_arrow)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    }
                    mapView.overlays.add(userMarker)
                }

                // Add Car Parked Marker
                if (carLocation != null) {
                    val carMarker = Marker(mapView).apply {
                        position = GeoPoint(carLocation!!.latitude, carLocation!!.longitude)
                        title = "Parked Car"
                        icon = ContextCompat.getDrawable(context, R.drawable.ic_car)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    mapView.overlays.add(carMarker)
                }

                mapView.invalidate()
            }
        )

        Button(
            onClick = {
                currentLocation?.let { latLng ->
                    carLocation = latLng
                    saveLocationCallback(latLng)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp)
                .fillMaxWidth(0.8f)
        ) {
            Text("I’m parked here")
        }
    }
}
