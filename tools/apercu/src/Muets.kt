// SPDX-License-Identifier: MIT
import androidx.compose.ui.text.input.TextFieldValue
import io.github.joynix28.idfmium.core.*
import io.github.joynix28.idfmium.data.*
import io.github.joynix28.idfmium.ui.view.*

// Les gestes de chaque écran, sans effet : sur une image, personne ne touche.

val R = object : ResultsActions { override fun back() {}; override fun from() {}; override fun to() {}; override fun swap() {}; override fun time() {}; override fun wishes() {}; override fun set(w: Wishes) {}; override fun open(o: Option, j: Journey) {}; override fun later() {}; override fun earlier() {}; override fun retry() {}; override fun save() {}; override fun keys() {} }
val D = object : DetailActions { override fun start() {}; override fun save() {}; override fun share() {}; override fun watch() {}; override fun take(leg: Int, d: Departure) {}; override fun stop(c: Call) {}; override fun line(l: Line) {}; override fun show(i: Int) {}; override fun alert(a: Alert, l: Line?) {} }
val V = object : LiveActions { override fun quit() {}; override fun voice() {}; override fun next() {}; override fun back() {}; override fun steps() {}; override fun take(d: Departure) {}; override fun replan() {} }
val H = object : HomeActions { override fun search() {}; override fun mic() {}; override fun ask() {}; override fun go(p: Place) {}; override fun setHome() {}; override fun setWork() {}; override fun addPlace() {}; override fun edit(p: Place) {}; override fun trip(t: Trip, j: Journey?) {}; override fun tripMenu(t: Trip) {}; override fun stop(p: Place) {}; override fun locate() {}; override fun resume() {}; override fun keys() {}; override fun update() {}; override fun line(l: Line) {}; override fun plans() {} }
val S = object : SearchActions { override fun back() {}; override fun type(t: TextFieldValue) {}; override fun pick(p: Place) {}; override fun line(l: Line) {}; override fun here() {}; override fun map() {}; override fun mic() {}; override fun ask() {}; override fun chat() {}; override fun forget() {} }
val A = object : StopActions { override fun back() {}; override fun save() {}; override fun from() {}; override fun to() {}; override fun screen() {}; override fun only(id: String?) {}; override fun line(l: Line) {}; override fun open(d: Departure) {}; override fun retry() {}; override fun widget() {}; override fun alert(a: Alert, l: Line?) {} }
val B = object : ScreenActions { override fun back() {}; override fun only(id: String?) {}; override fun kind(k: Show) {}; override fun platform(v: String?) {}; override fun toward(t: String?) {}; override fun widget() {} }
val T = object : TrafficActions { override fun line(l: Line) {}; override fun retry() {}; override fun keys() {}; override fun find() {} }
val L = object : LineActions { override fun back() {}; override fun mine() {}; override fun stop(c: Call) {}; override fun vehicle(v: Vehicle) {}; override fun sheet(s: io.github.joynix28.idfmium.net.Places.Sheet) {}; override fun map() {}; override fun retry() {}; override fun keys() {} }
