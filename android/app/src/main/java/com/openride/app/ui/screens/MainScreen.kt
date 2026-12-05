package com.openride.app.ui.screens

import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.openride.app.AppViewModel
import com.openride.app.ui.components.Banner
import com.openride.app.ui.components.BannerTone
import com.openride.app.ui.components.PrimaryButton
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/** Home screen (PDF p2): map, Where to? sheet, saved places, drivers nearby, bottom nav. */
@Composable
fun MainScreen(vm: AppViewModel, onSearch: () -> Unit, onTab: (String) -> Unit) {
    val context = LocalContext.current
    val map = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(14.0)
            controller.setCenter(GeoPoint(36.7538, 3.0588))
        }
    }

    // Re-draw driver markers whenever the list changes
    DisposableEffect(vm.nearbyDrivers) {
        map.overlays.removeAll { it is Marker && it.id?.startsWith("driver") == true }
        vm.nearbyDrivers.forEach { d ->
            val m = Marker(map).apply {
                id = "driver${d.id}"
                position = GeoPoint(d.lat, d.lng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = androidx.core.content.ContextCompat.getDrawable(context, android.R.drawable.ic_menu_mylocation)
                title = d.name
            }
            map.overlays.add(m)
        }
        map.invalidate()
        onDispose { }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { map },
            modifier = Modifier.fillMaxSize(),
        )

        Column(Modifier.fillMaxSize()) {
            if (vm.offlineMapsReady) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 40.dp)) {
                    Banner("Offline maps ready", tone = BannerTone.NEUTRAL)
                }
            }

            Spacer(Modifier.weight(1f))

            // Bottom sheet
            Surface(
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Good evening, ${vm.user?.name?.split(" ")?.first() ?: ""}",
                                fontFamily = Manrope,
                                style = MonoType.caption,
                                color = Muted,
                            )
                            Text("Where are we going?", fontFamily = Manrope, style = MonoType.title)
                        }
                        Row(
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                .clickable { onTab("driver") }
                                .padding(10.dp),
                        ) {
                            Text("Drive", fontFamily = Manrope, style = MonoType.caption)
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    // Where to? search field
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp))
                            .clickable { onSearch() }
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("whereTo"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("🔍", style = MonoType.body)
                        Spacer(Modifier.width(10.dp))
                        Text("Where to?", fontFamily = Manrope, style = MonoType.bodyStrong)
                        Spacer(Modifier.weight(1f))
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                            Text(
                                "Now",
                                fontFamily = Manrope,
                                style = MonoType.caption,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    // Saved places quick row
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        val saved = vm.places.filter { it.kind == "saved" }.take(3)
                        saved.forEach { p ->
                            Column(
                                Modifier
                                    .weight(1f)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
                                    .clickable { onSearch() }
                                    .padding(12.dp),
                            ) {
                                Text(p.label, fontFamily = Manrope, style = MonoType.bodyStrong)
                                Text("${p.minutes ?: p.visits} min" + if (p.minutes == null) " · ${p.distanceKm ?: ""} km" else "", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "● ${vm.nearbyDrivers.size} drivers nearby",
                            fontFamily = Manrope,
                            style = MonoType.caption,
                            color = Muted,
                        )
                    }
                    Spacer(Modifier.height(8.dp))

                    PrimaryButton(text = "Search destination", onClick = onSearch)
                    Spacer(Modifier.height(12.dp))

                    // Bottom nav
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        BottomNavItem("🚗", "Ride", true) { }
                        BottomNavItem("📋", "Activity", false) { onTab("activity") }
                        BottomNavItem("👛", "Wallet", false) { onTab("wallet") }
                        BottomNavItem("👤", "Account", false) { onTab("account") }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomNavItem(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable { onClick() }
            .padding(6.dp),
    ) {
        Text(icon, style = MonoType.bodyStrong)
        Text(
            label,
            fontFamily = Manrope,
            style = MonoType.caption,
            color = if (active) MaterialTheme.colorScheme.onSurface else Muted,
        )
    }
}
