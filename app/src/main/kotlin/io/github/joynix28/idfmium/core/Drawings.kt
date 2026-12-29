// SPDX-License-Identifier: MIT
package io.github.joynix28.idfmium.core

/**
 * Les véhicules, dessinés pour cette application. Des tracés et des rôles, sans couleur : la carrosserie
 * prend celle de la ligne. Servent à l'écran, aux widgets et à la carte. Le sol est à y = 40.
 */
enum class Role { BODY, SHADE, ROOF, GLASS, STRIPE, PANEL, DARK, HUB, LAMP, WIRE }

class Shape(val role: Role, val d: String, /** 0 : rempli. */ val stroke: Float = 0f)
class Drawing(val width: Float, val shapes: List<Shape>) { val height get() = 40f }

object Drawings {
    private fun rect(x: Double, y: Double, w: Double, h: Double, r: Double = 1.6) = "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h${-(w - 2 * r)}a$r $r 0 0 1 -$r -${r}v${-(h - 2 * r)}a$r $r 0 0 1 $r -${r}z"
    private fun disc(x: Double, y: Double, r: Double) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"
    private fun rects(y: Double, w: Double, h: Double, vararg x: Double, r: Double = 1.6) = x.joinToString("") { rect(it, y, w, h, r) }
    private fun wheels(y: Double, r: Double, vararg x: Double) = listOf(Shape(Role.DARK, x.joinToString("") { disc(it, y, r) }), Shape(Role.HUB, x.joinToString("") { disc(it, y, r * 0.36) }))
    private fun doors(y: Double, h: Double, glass: Double, vararg x: Double) = listOf(Shape(Role.PANEL, x.joinToString("") { rect(it, y, 10.0, h, 1.4) }), Shape(Role.GLASS, x.joinToString("") { rect(it + 1.3, y + 1.6, 3.2, glass, 0.9) + rect(it + 5.5, y + 1.6, 3.2, glass, 0.9) }))

    val train = Drawing(116f, wheels(36.2, 3.6, 13.0, 25.0, 72.0, 84.0) + listOf(
        Shape(Role.WIRE, "M42 9L48.5 4L55 9M44.5 3.6H52.5", 1.3f),
        Shape(Role.BODY, "M6.5 9H86C98 9 107 15.5 112.5 25C114.6 28.8 113 33.4 108.5 33.4H6.5C4 33.4 2 31.4 2 28.9V13.5C2 11 4 9 6.5 9Z"),
        Shape(Role.ROOF, "M6.5 9H86C90.6 9 94.8 9.9 98.6 11.6H2.4C3.1 10.1 4.7 9 6.5 9Z"),
        Shape(Role.SHADE, "M2 28.4H114C113.9 31.2 112 33.4 108.5 33.4H6.5C4 33.4 2 31.4 2 28.9Z"),
        Shape(Role.STRIPE, "M2 25.4H112.7C113.2 26.3 113.5 27.2 113.7 28.1H2Z"),
        Shape(Role.GLASS, rects(14.2, 10.5, 8.2, 6.5, 31.5, 44.0, 69.5) + "M85.5 14.2C93.6 14.2 100.6 17.2 105.4 22.4H90C87.5 22.4 85.5 20.4 85.5 17.9Z"),
    ) + doors(13.2, 18.6, 9.0, 19.2, 56.8) + Shape(Role.LAMP, disc(109.0, 28.3, 1.6)))

    val rer = Drawing(116f, wheels(36.2, 3.6, 13.0, 25.0, 74.0, 86.0) + listOf(
        Shape(Role.WIRE, "M52 4.4L57 1.2L62 4.4M54 1H60", 1.2f),
        Shape(Role.BODY, "M6.5 4.4H84C97 4.4 106.6 12.4 112.4 24.2C114.6 28.8 113 33.4 108.5 33.4H6.5C4 33.4 2 31.4 2 28.9V8.9C2 6.4 4 4.4 6.5 4.4Z"),
        Shape(Role.ROOF, "M6.5 4.4H84C88.4 4.4 92.4 5.3 96 7H2.4C3.1 5.4 4.7 4.4 6.5 4.4Z"),
        Shape(Role.SHADE, "M2 28.6H113.9C113.7 31.4 111.9 33.4 108.5 33.4H6.5C4 33.4 2 31.4 2 28.9Z"),
        Shape(Role.STRIPE, "M2 16.9H108.2C108.8 17.8 109.4 18.8 110 19.7H2Z"),
        Shape(Role.GLASS, rects(8.8, 10.0, 6.4, 6.5, 30.5, 42.5, 54.5, 78.0) + rects(21.4, 10.0, 6.0, 6.5, 30.5, 42.5, 54.5, 78.0) + "M90.4 8.8C97 10.2 101.8 13 105.4 17.6H94C92 17.6 90.4 16 90.4 14Z"),
    ) + doors(8.0, 24.0, 13.0, 18.4, 66.2) + Shape(Role.LAMP, disc(109.2, 27.6, 1.6)))

    val metro = Drawing(106f, wheels(36.0, 3.8, 14.0, 27.0, 74.0, 87.0) + listOf(
        Shape(Role.BODY, "M7 8.4H89.5C96 8.4 99.7 12 100.8 18L102.8 29C103.3 31.4 101.6 33.4 99.2 33.4H7C4.2 33.4 2 31.2 2 28.4V13.4C2 10.6 4.2 8.4 7 8.4Z"),
        Shape(Role.ROOF, "M7 8.4H89.5C92.8 8.4 95.4 9.3 97.3 11H2.6C3.4 9.4 5 8.4 7 8.4Z"),
        Shape(Role.SHADE, "M2 27.8H102.6L102.8 29C103.3 31.4 101.6 33.4 99.2 33.4H7C4.2 33.4 2 31.2 2 28.4Z"),
        Shape(Role.STRIPE, "M2 25.2H102.1L102.6 27.6H2Z"),
        Shape(Role.GLASS, rects(13.4, 10.6, 8.8, 6.0) + rects(13.4, 14.6, 8.8, 31.2) + rects(13.4, 14.6, 8.8, 60.2) + "M89 13.4H91.4C94.2 13.4 95.8 14.9 96.4 17.4L97.6 22.2H89Z"),
    ) + doors(12.4, 19.4, 9.6, 18.6, 47.8, 76.8) + Shape(Role.LAMP, disc(99.4, 28.6, 1.5)))

    val tram = Drawing(120f, listOf(
        Shape(Role.WIRE, "M52 8L57.5 3.2L63 8M54.4 2.8H60.6", 1.3f), Shape(Role.DARK, disc(22.0, 36.6, 2.8) + disc(32.0, 36.6, 2.8) + disc(88.0, 36.6, 2.8) + disc(98.0, 36.6, 2.8)),
        Shape(Role.BODY, "M16 7.6H100C109 7.6 113.6 17.6 117 29C118 32.6 115.8 36 112 36H8C4.2 36 2 32.6 3 29C6.4 17.6 8 7.6 16 7.6Z"),
        Shape(Role.GLASS, "M17.4 12H98.4C104 12 107.8 17.6 110.2 24.4H9.8C12.2 17.6 13.4 12 17.4 12Z"),
        Shape(Role.BODY, rect(38.0, 11.0, 2.6, 14.0, 0.2) + rect(79.4, 11.0, 2.6, 14.0, 0.2)),
        Shape(Role.SHADE, "M3.8 26.6C3.5 27.4 3.3 28.2 3 29C2 32.6 4.2 36 8 36H112C115.8 36 118 32.6 117 29C116.7 28.2 116.5 27.4 116.2 26.6Z"),
        Shape(Role.STRIPE, "M9 26.6H111L111.9 28.8H8.1Z"),
        Shape(Role.PANEL, rect(25.6, 11.6, 10.0, 21.8, 1.2) + rect(55.0, 11.6, 10.0, 21.8, 1.2) + rect(84.4, 11.6, 10.0, 21.8, 1.2)),
        Shape(Role.GLASS, listOf(25.6, 55.0, 84.4).joinToString("") { rect(it + 1.2, 13.0, 3.3, 14.0, 0.8) + rect(it + 5.5, 13.0, 3.3, 14.0, 0.8) }),
        Shape(Role.SHADE, rect(46.6, 7.6, 1.8, 28.4, 0.2) + rect(71.6, 7.6, 1.8, 28.4, 0.2)),
        Shape(Role.LAMP, disc(112.6, 31.0, 1.5)),
    ))

    val bus = Drawing(88f, listOf(
        Shape(Role.BODY, "M7.5 4.6H74.6C79.2 4.6 82.4 7.4 83.2 11.8L85.3 23.6C85.5 24.6 85.6 25.6 85.6 26.6V31.6C85.6 33.9 83.8 35.8 81.4 35.8H7.5C4.4 35.8 2 33.4 2 30.3V10.1C2 7 4.4 4.6 7.5 4.6Z"),
        Shape(Role.ROOF, "M7.5 4.6H74.6C77.6 4.6 80 5.7 81.5 7.6H2.7C3.6 5.8 5.4 4.6 7.5 4.6Z"),
        Shape(Role.SHADE, "M2 28.6H85.6V31.6C85.6 33.9 83.8 35.8 81.4 35.8H7.5C4.4 35.8 2 33.4 2 30.3Z"),
        Shape(Role.STRIPE, "M2 25.8H85.6V28.4H2Z"),
        Shape(Role.GLASS, rects(10.4, 13.0, 11.6, 6.0, 20.8, 35.6) + rects(10.4, 11.6, 11.6, 50.4) + "M77.6 10.4C79.6 10.6 80.4 11.6 80.8 13.4L82.4 22H77.6Z"),
        Shape(Role.PANEL, rect(64.4, 9.6, 11.2, 23.4, 1.3)), Shape(Role.GLASS, rect(65.8, 11.0, 3.8, 18.6, 0.9) + rect(70.6, 11.0, 3.8, 18.6, 0.9)),
        Shape(Role.LAMP, rect(81.4, 27.6, 3.6, 2.6, 1.0)),
    ) + wheels(35.0, 5.2, 17.6, 56.0))

    val coach = Drawing(102f, listOf(
        Shape(Role.BODY, "M7 4H84C90 4 94.4 7 96.6 12.6L99.6 24C99.9 25.2 100 26.4 100 27.6V31.8C100 34 98.2 35.8 96 35.8H7C4.2 35.8 2 33.6 2 30.8V9C2 6.2 4.2 4 7 4Z"),
        Shape(Role.ROOF, "M7 4H84C87.4 4 90.2 5 92.4 6.8H2.5C3.3 5.1 5 4 7 4Z"), Shape(Role.SHADE, "M2 28.6H100V31.8C100 34 98.2 35.8 96 35.8H7C4.2 35.8 2 33.6 2 30.8Z"),
        Shape(Role.GLASS, "M7.4 9.4H80V18.6H6V10.8C6 10 6.6 9.4 7.4 9.4ZM83 9.4H86.4C89.6 9.4 91.6 11 92.8 14L95.8 22.4H83Z"), Shape(Role.BODY, rects(9.0, 1.6, 10.0, 20.4, 35.0, 49.6, 64.2, r = 0.1)),
        Shape(Role.STRIPE, "M2 21.6H82V23.8H2Z"), Shape(Role.LAMP, rect(95.4, 28.0, 3.8, 2.6, 1.0)),
    ) + wheels(35.0, 5.2, 21.0, 74.0))

    val tgv = Drawing(130f, wheels(37.0, 3.2, 14.0, 25.0, 84.0, 95.0) + listOf(
        Shape(Role.WIRE, "M34 11L40 6.4L46 11M36.6 6H43.4", 1.2f),
        Shape(Role.BODY, "M6 11H76C95 11 111 18.6 124 29.8C127.4 32.8 125.8 35 121.6 35H6C3.8 35 2 33.2 2 31V15C2 12.8 3.8 11 6 11Z"),
        Shape(Role.ROOF, "M6 11H76C82.4 11 88.4 11.9 94.2 13.4H2.4C3 12 4.4 11 6 11Z"), Shape(Role.SHADE, "M2 29.6H123.7C127.4 32.8 125.8 35 121.6 35H6C3.8 35 2 33.2 2 31Z"),
        Shape(Role.STRIPE, "M2 26.6H120.1C121 27.4 122 28.3 122.9 29.1H2Z"), Shape(Role.GLASS, rects(17.0, 7.4, 6.6, 7.0, 16.6, 26.2, 35.8, 45.4, 55.0, 64.6) + "M88 16.4C95.4 18 101 20.4 105.6 23.6H93C90.2 23.6 88 21.4 88 18.6Z"),
        Shape(Role.LAMP, disc(118.6, 29.4, 1.5)),
    ))

    val cable = Drawing(56f, listOf(
        Shape(Role.WIRE, "M0 3.4H56M28 3.4V11.6", 1.6f), Shape(Role.DARK, rect(23.0, 1.0, 10.0, 4.8, 1.6)),
        Shape(Role.BODY, "M13 11H43C46.4 11 49 13.6 49 17V30C49 33.4 46.4 36 43 36H13C9.6 36 7 33.4 7 30V17C7 13.6 9.6 11 13 11Z"), Shape(Role.SHADE, "M7 28.6H49V30C49 33.4 46.4 36 43 36H13C9.6 36 7 33.4 7 30Z"), Shape(Role.GLASS, rects(15.0, 9.4, 10.4, 10.8, 22.8 + 0.6, 36.0)),
    ))

    val boat = Drawing(98f, listOf(
        Shape(Role.WIRE, "M2 38.6C8 38.6 8 36.8 14 36.8S20 38.6 26 38.6S32 36.8 38 36.8S44 38.6 50 38.6S56 36.8 62 36.8S68 38.6 74 38.6S80 36.8 86 36.8S92 38.6 96 38.6", 1.5f),
        Shape(Role.ROOF, "M18 12H68C72 12 75 13.8 77 17.4L81.4 25H14V16C14 13.8 15.8 12 18 12Z"), Shape(Role.GLASS, rects(15.4, 10.0, 7.2, 18.0, 30.4, 42.8, 55.2) + "M68 15.4H69.4C71.6 15.4 72.8 16.2 73.8 18L76.4 22.6H68Z"),
        Shape(Role.BODY, "M4 25H94C93 30 89.6 35 84 35H15C9.4 35 5.4 30.4 4 25Z"), Shape(Role.STRIPE, "M4.6 27.4H93.4L92.4 29.6H5.5Z"),
    ))

    fun of(m: Mode): Drawing = when (m) { Mode.METRO -> metro; Mode.RER -> rer; Mode.TRAIN -> train; Mode.TGV -> tgv; Mode.TRAM -> tram; Mode.BUS, Mode.NIGHT -> bus; Mode.COACH -> coach; Mode.CABLE, Mode.FUNI -> cable; Mode.BOAT -> boat; else -> bus }

    /** La couleur de chaque rôle, pour une ligne et un fond donnés. */
    fun color(r: Role, line: Int, dark: Boolean): Int = when (r) {
        Role.BODY -> line
        Role.SHADE -> Tint.mix(line, 0xFF000000.toInt(), if (Tint.light(line) > 0.45) 0.20 else 0.26)
        Role.ROOF -> Tint.mix(line, Tint.WHITE, if (Tint.light(line) > 0.45) 0.42 else 0.26)
        Role.GLASS -> if (Tint.light(line) > 0.30) 0xFF22324A.toInt() else 0xFFE4EEF9.toInt()
        Role.STRIPE -> Tint.mix(line, Tint.WHITE, 0.90)
        Role.PANEL -> Tint.mix(line, Tint.WHITE, if (Tint.light(line) > 0.45) 0.34 else 0.18)
        Role.DARK -> if (dark) 0xFF56657C.toInt() else 0xFF2A374A.toInt()
        Role.HUB -> if (dark) 0xFFB6C2D3.toInt() else 0xFF9FB0C4.toInt()
        Role.LAMP -> 0xFFFFF2B8.toInt()
        Role.WIRE -> if (dark) 0xFF7F8EA5.toInt() else 0xFF8494A8.toInt()
    }
}
