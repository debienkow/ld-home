package de.dennis.wombicoon

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders.Background
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ModifiersBuilders.Corner
import androidx.wear.protolayout.ModifiersBuilders.Modifiers
import androidx.wear.protolayout.ModifiersBuilders.Padding
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime

val TILES = listOf(ShopTile::class.java, EventTile::class.java, MoneyTile::class.java)

private const val WHITE = 0xFFFFFFFF.toInt()
private const val MUTED = 0xFFC3CCE6.toInt()
private const val SOFT = 0xFFA9C6FF.toInt()
private const val BLUE = 0xFF2462D4.toInt()

abstract class WombiTile(private val minutes: Long) : TileService() {
    // Daten kurz auffrischen, danach zeichnen; dauert es zu lange, zählt der letzte Stand
    abstract suspend fun load()
    abstract suspend fun draw(col: Column.Builder)
    abstract val ziel: String

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val out = SettableFuture.create<TileBuilders.Tile>()
        Repo.scope.launch {
            val col = Column.Builder().setWidth(expand())
            val target = if (Repo.signedIn.value) ziel else ""
            runCatching {
                if (target.isEmpty()) col.addContent(text("WombiCoon", 16f, WHITE, true)).addContent(gap(6f)).addContent(text("Tippe zum Anmelden", 14f, MUTED))
                else { withTimeoutOrNull(6_000) { runCatching { load() } }; draw(col) }
            }
            val root = Box.Builder().setWidth(expand()).setHeight(expand())
                .setModifiers(Modifiers.Builder().setClickable(open(target)).setPadding(Padding.Builder().setStart(dp(22f)).setEnd(dp(22f)).build()).build()).addContent(col.build()).build()
            out.set(TileBuilders.Tile.Builder().setResourcesVersion("1").setFreshnessIntervalMillis(minutes * 60_000L).setTileTimeline(Timeline.fromLayoutElement(root)).build())
        }
        return out
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion("1").build())

    private fun open(z: String): Clickable {
        val a = ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name)
        if (z.isNotEmpty()) a.addKeyToExtraMapping(EXTRA_ZIEL, ActionBuilders.stringExtra(z))
        return Clickable.Builder().setId("z$z").setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(a.build()).build()).build()
    }

    protected fun text(s: String, size: Float, color: Int, bold: Boolean = false, lines: Int = 1): LayoutElement =
        Text.Builder().setText(s).setMaxLines(lines).setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END).setFontStyle(
            FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL).build(),
        ).build()

    protected fun gap(h: Float): LayoutElement = Spacer.Builder().setHeight(dp(h)).build()

    protected fun button(label: String, z: String, w: Float): LayoutElement = Box.Builder().setWidth(dp(w)).setHeight(dp(40f)).setModifiers(
        Modifiers.Builder().setClickable(open(z)).setBackground(Background.Builder().setColor(argb(BLUE)).setCorner(Corner.Builder().setRadius(dp(20f)).build()).build()).build(),
    ).addContent(text(label, 14f, WHITE, true)).build()
}

class ShopTile : WombiTile(60) {
    override val ziel = "einkauf"
    override suspend fun load() = Repo.loadItems()
    override suspend fun draw(col: Column.Builder) {
        val n = Repo.itemCount()
        val names = Repo.itemNames()
        col.addContent(text("Einkauf", 14f, MUTED))
        if (n < 0) { col.addContent(gap(6f)).addContent(text("Tippe zum Laden", 15f, WHITE)); return }
        col.addContent(text(if (n == 0) "–" else "$n", 40f, SOFT, true)).addContent(text(if (n == 0) "Nichts auf der Liste" else if (n == 1) "Artikel fehlt" else "Artikel fehlen", 14f, WHITE, true))
        if (names.isNotEmpty()) col.addContent(gap(2f)).addContent(text(names.take(3).joinToString(", ") + (if (n > 3) " …" else ""), 13f, MUTED, lines = 2))
        col.addContent(gap(7f)).addContent(button("Einsprechen", "sprechen", 116f))
    }
}

class EventTile : WombiTile(120) {
    override val ziel = "termin"
    private var list: List<Event> = emptyList()
    override suspend fun load() { list = upcoming(Repo.events(maxAgeMin = 30), Repo.me, LocalDateTime.now()) }
    override suspend fun draw(col: Column.Builder) {
        val e = list.firstOrNull()
        if (e == null) { col.addContent(text("Nächster Termin", 14f, MUTED)).addContent(gap(6f)).addContent(text("Nichts geplant", 16f, WHITE, true)); return }
        val now = LocalDateTime.now()
        val timed = !e.allDay && e.startTime.isNotBlank()
        col.addContent(text(e.title, 17f, WHITE, true, 2))
        if (timed) col.addContent(text(e.startTime, 36f, SOFT, true))
        // Kein „in 3 Std.“, weil die Kachel länger stehen bleibt
        col.addContent(text(dayText(e.start, now.toLocalDate()), if (timed) 14f else 22f, if (timed) WHITE else SOFT, !timed))
        list.getOrNull(1)?.let { col.addContent(text("Danach: ${it.title}", 12f, MUTED)) }
        if (routeIntent(e) != null) col.addContent(gap(6f)).addContent(button("Route", "route", 96f))
    }
}

class MoneyTile : WombiTile(180) {
    override val ziel = "saldo"
    override suspend fun load() { Repo.loadMoney(60) }
    override suspend fun draw(col: Column.Builder) {
        val m = Repo.money()
        col.addContent(text(if (m == null) "Saldo" else Repo.saldoText(m), 14f, MUTED, lines = 2)).addContent(gap(2f))
        if (m == null) col.addContent(text("Tippe zum Laden", 15f, WHITE)) else if (m.cents != 0L) col.addContent(text(money(kotlin.math.abs(m.cents)), 34f, WHITE, true))
        col.addContent(gap(8f)).addContent(button("Neue Ausgabe", "ausgabe", 128f))
    }
}
