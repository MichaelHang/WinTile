package com.wintile.app.ui.tiles

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.wintile.core.Suit
import com.wintile.core.TileType

// ============================================================
// TileGraphics — maps tile types to the 34 PNG faces in drawable-nodpi
// (port of TileGraphics.tsx which loaded /assets/*.png)
// ============================================================

private val painterCache = HashMap<String, Int>()

private fun resId(context: Context, name: String): Int = painterCache.getOrPut(name) {
    context.resources.getIdentifier(name, "drawable", context.packageName)
}

/** Drawable resource name for a tile face, mirroring the web /assets naming. */
fun tileImageName(type: TileType): String = when (type) {
    is TileType.SuitTile -> when (type.suit) {
        Suit.WAN -> "wan_${type.rank}"
        Suit.TIAO -> "bamboo_${type.rank}"
        Suit.TONG -> "tong_${type.rank}"
    }
    is TileType.HonorTile -> type.honor.name.lowercase() // east/south/west/north/zhong/fa/bai
}

@Composable
fun tilePainter(type: TileType): Painter? {
    val context = LocalContext.current
    val id = resId(context, tileImageName(type))
    return if (id != 0) painterResource(id) else null
}
