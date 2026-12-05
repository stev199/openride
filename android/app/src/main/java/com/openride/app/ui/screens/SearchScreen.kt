package com.openride.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openride.app.AppViewModel
import com.openride.app.data.Place
import com.openride.app.ui.components.MonoCard
import com.openride.app.ui.components.MonoChip
import com.openride.app.ui.components.SectionHeader
import com.openride.app.ui.theme.Manrope
import com.openride.app.ui.theme.MonoType
import com.openride.app.ui.theme.Muted

/** Destination selection (PDF p3). Shared object across screens. */
object Trip {
    var pickup: Place? = null
    var dropoff: Place? = null
}

/** Screen 3: search destination — tabs All/Saved/Recent/Visited, results with distances. */
@Composable
fun SearchScreen(vm: AppViewModel, onBack: () -> Unit, onSelected: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("All") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    val saved = vm.places.filter { it.kind == "saved" }

    // default: pickup = Home
    LaunchedEffect(Unit) {
        if (Trip.pickup == null) {
            Trip.pickup = vm.places.firstOrNull { it.label == "Home" } ?: Place(0, null, "Current location", "Algiers", 36.7538, 3.0588)
        }
        results = vm.places
    }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            results = vm.places
        } else {
            vm.searchPlaces(query) { results = it }
        }
    }

    val shown = when (tab) {
        "Saved" -> results.filter { it.kind == "saved" }
        "Recent" -> results.filter { it.kind == "poi" || it.kind == "recent" }.take(6)
        "Visited" -> results.filter { it.kind == "poi" }
        else -> results
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back", fontFamily = Manrope) }
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                placeholder = { Text("Search destination", fontFamily = Manrope) },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().testTag("searchField"),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Saved", "Recent", "Visited").forEach { t ->
                MonoChip(text = t, selected = tab == t, onClick = { tab = t })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "From: ${Trip.pickup?.label ?: "Current location"}",
            fontFamily = Manrope,
            style = MonoType.caption,
            color = Muted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (query.isBlank() && tab != "Recent") {
                item {
                    SectionHeader("SAVED")
                }
                items(saved, key = { "s${it.id}" }) { p ->
                    PlaceRow(p) { select(vm, p, onSelected) }
                }
                item { SectionHeader("RESULTS") }
            }
            items(shown, key = { it.id }) { p ->
                PlaceRow(p) { select(vm, p, onSelected) }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

private fun select(vm: AppViewModel, p: Place, onSelected: () -> Unit) {
    Trip.dropoff = p
    Trip.pickup?.let { pk ->
        vm.getEstimate(pk.lat, pk.lng, p.lat, p.lng)
    }
    onSelected()
}

@Composable
private fun PlaceRow(p: Place, onClick: () -> Unit) {
    MonoCard(modifier = Modifier.clickable { onClick() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.label, fontFamily = Manrope, style = MonoType.bodyStrong)
                Text(p.address, fontFamily = Manrope, style = MonoType.caption, color = Muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    p.distanceKm?.let { "${"%.1f".format(it)} km" } ?: (p.minutes?.let { "$it min" } ?: ""),
                    fontFamily = Manrope,
                    style = MonoType.caption,
                )
                if (p.kind == "saved") {
                    Text(p.visits.let { "" } + if (p.minutes != null) "★" else "", fontFamily = Manrope, style = MonoType.caption, color = Muted)
                }
            }
        }
    }
}
