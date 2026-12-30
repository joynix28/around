// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.joynix28.idfmium.Graph
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.place
import io.github.joynix28.idfmium.ui.kit.*
import io.github.joynix28.idfmium.ui.map.Chart

// Ce que partagent les pages posées sur la carte.

/** La page prend la carte pour elle : seuls ses arrêts et ses véhicules se touchent. */
internal fun Chart.hold(vehicle: (Vehicle) -> Unit = {}) { clear(); onStop = { Nav.stop(it) }; onVehicle = vehicle; onPoint = {}; onPoi = {} }

/** L'arrêt d'une course, tel que l'application le connaît quand elle le connaît. */
internal fun Call.known(): Place = Graph.open.stops.find(zone)?.let(Graph.open.stops::place) ?: place()

/** Revenir, en haut à gauche. */
@Composable
internal fun GlassBack(pad: PaddingValues, start: Dp = 12.dp) = Row(Modifier.padding(top = pad.calculateTopPadding() + 8.dp, start = start)) { GlassButton(Ic.Back, tr("Retour", "Back")) { Nav.back() } }

/** Se retrouver et choisir la carte, en haut à droite. */
@Composable
internal fun BoxScope.MapCorner(pad: PaddingValues, onLocate: () -> Unit) = MapButtons(Modifier.align(Alignment.TopEnd).padding(top = pad.calculateTopPadding() + 8.dp, end = 12.dp), onLocate = onLocate)

/** Ce que la page dit, posé en bas de la carte. @param tall sa hauteur, en pixels : la carte montre ce qui compte au-dessus d'elle. */
@Composable
internal fun BoxScope.MapPanel(pad: PaddingValues, tall: (Int) -> Unit = { Nav.chart.bottom = it }, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { tall(it.height) }.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Ui.c.card).padding(20.dp).padding(bottom = pad.calculateBottomPadding()), Arrangement.spacedBy(14.dp), content = content)
