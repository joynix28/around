// SPDX-License-Identifier: MIT
package io.github.joynix28.around

import io.github.joynix28.around.data.Change
import io.github.joynix28.around.data.Release
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Se mettre à jour : reconnaître une version plus récente, et dire ce qu'elle change. */
class ReleaseTest {
    private val mark = "2ef1cfc187cbc0260620dc181934f8458ed6abf21e2eeb93c7475301db49baf3"

    @Test fun `une version se lit dans son empreinte`() { val r = Release.read("$mark  around-1.7.0.apk\n")!!; assertEquals("1.7.0", r.version); assertEquals("around-1.7.0.apk", r.file); assertEquals(mark, r.mark)
        assertEquals("les anciennes aussi", "1.6.14", Release.read("$mark *idfmium-1.6.14.apk")!!.version); assertNull("une page d'erreur n'est pas une version", Release.read("<html>Not Found</html>")); assertNull(Release.read("abc  around-1.7.0.apk")) }
    /** Depuis que l'application a changé de nom de paquet, la liste nomme aussi celle qui fait le passage. */
    @Test fun `de plusieurs versions, la plus recente`() { val r = Release.read("${mark.reversed()}  around-1.7.3.apk\n$mark  around-1.8.0.apk\n")!!; assertEquals("1.8.0", r.version); assertEquals(mark, r.mark); assertEquals("1.10.0", Release.read("$mark  around-1.10.0.apk\n$mark  around-1.9.2.apk")!!.version) }
    @Test fun `1,7,10 vient apres 1,7,9`() { assertTrue(Release.newer("1.7.10", "1.7.9")); assertTrue(Release.newer("1.7.0", "1.6.14")); assertTrue(Release.newer("2.0", "1.9.9")); assertFalse(Release.newer("1.7.0", "1.7.0")); assertFalse(Release.newer("1.7", "1.7.0")); assertFalse(Release.newer("1.6.14", "1.7.0")) }

    private val notes = "# Versions\n\n## 1.7.1\n\n- **Un.** Voir [la liste](docs/liste.md) et le widget *Mon trajet*.\n  suite de la phrase.\n  - un détail\n\n## 1.7.0\n\n- Deux\n\n## 1.6.14\n\n- Trois\n"
    @Test fun `on lit tout ce qui a change depuis sa version`() { val l = Change.read(notes, "1.6.14"); assertEquals(listOf("1.7.1", "1.7.0"), l.map { it.version }); assertEquals(listOf(0 to "**Un.** Voir la liste et le widget « Mon trajet ». suite de la phrase.", 1 to "un détail"), l[0].points) }
    @Test fun `a jour, on relit la derniere`() { assertEquals(listOf("1.7.1"), Change.read(notes, "1.7.1").map { it.version }); assertTrue(Change.read("", "1.0").isEmpty()) }
    /** Les notes d'une version sont écrites avant qu'elle ne sorte. */
    @Test fun `une version pas encore sortie n'est pas annoncee`() { assertEquals(listOf("1.7.0"), Change.read(notes, "1.6.14", "1.7.0").map { it.version }); assertEquals("à jour, on lit les notes de sa propre version", listOf("1.7.0"), Change.read(notes, "1.7.0", "1.7.0").map { it.version }) }
    /** Les notes livrées se lisent, dans les deux langues, et parlent des mêmes versions. */
    @Test fun `les vraies notes se lisent`() { val fr = Change.read(File("../CHANGELOG.md").readText(), "1.6.14"); val en = Change.read(File("../CHANGELOG.en.md").readText(), "1.6.14"); assertEquals(fr.map { it.version }, en.map { it.version }); for ((a, b) in fr.zip(en)) assertEquals("autant de points en ${a.version}", a.points.map { it.first }, b.points.map { it.first })
        for (c in fr + en) for ((_, t) in c.points) { assertTrue(t, t.length > 8 && "](" !in t); assertEquals("gras mal fermé : $t", 1, t.split("**").size % 2) } }
}
