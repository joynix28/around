// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.joynix28.idfmium.guide.Guide
import io.github.joynix28.idfmium.notify.Notices
import io.github.joynix28.idfmium.notify.Planner
import io.github.joynix28.idfmium.ui.screen.Nav
import io.github.joynix28.idfmium.ui.screen.Phone
import io.github.joynix28.idfmium.ui.screen.Root
import io.github.joynix28.idfmium.ui.screen.WelcomePage

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); Graph.start(this); enableEdgeToEdge(); Phone.attach(this); Notices.channels(this)
        if (!Graph.store.prefs.value.welcomed && Nav.stack.isEmpty()) Nav.stack += WelcomePage() else if (s == null) Nav.follow(intent)
        if (Graph.store.ongoing() != null) Guide.resume()
        setContent { Root() }; Planner.set(this)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); Nav.follow(i) }
    override fun onResume() { super.onResume(); Phone.turn++ }
    override fun onDestroy() { Phone.detach(this); super.onDestroy() }
}
