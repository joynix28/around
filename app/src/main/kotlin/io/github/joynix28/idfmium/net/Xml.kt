// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.net

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/**
 * Un document SIRI, lu balise après balise. Les préfixes tombent : « siri:LineRef » et « LineRef » sont la même. Ce qu'il
 * cite au-dehors n'est jamais pris.
 */
internal abstract class Xml : DefaultHandler() {
    private val said = StringBuilder()
    /** Une balise s'ouvre. */ abstract fun open(name: String, a: Attributes?)
    /** Elle se ferme. @param text ce qu'elle disait, tel quel. */ abstract fun close(name: String, text: String)
    fun read(b: ByteArray) = javax.xml.parsers.SAXParserFactory.newInstance().newSAXParser().parse(b.inputStream(), this)
    final override fun resolveEntity(a: String?, b: String?) = InputSource(java.io.StringReader(""))
    final override fun characters(c: CharArray, s: Int, n: Int) { said.append(c, s, n) }
    final override fun startElement(u: String?, l: String?, q: String, a: Attributes?) { said.setLength(0); open(q.substringAfterLast(':'), a) }
    final override fun endElement(u: String?, l: String?, q: String) { val t = said.toString(); said.setLength(0); close(q.substringAfterLast(':'), t) }
}
