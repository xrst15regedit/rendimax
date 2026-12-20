package com.rendimax.app.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

data class GameApp(
    val pkg: String,
    val label: String,
    val known: Boolean
)

object GameDetector {

    /** Juegos populares que suelen dar problemas en gama baja. */
    val knownGames: Map<String, String> = mapOf(
        "com.dts.freefireth" to "Free Fire",
        "com.dts.freefiremax" to "Free Fire MAX",
        "com.activision.callofduty.shooter" to "Call of Duty Mobile",
        "com.tencent.ig" to "PUBG Mobile",
        "com.pubg.imobile" to "BGMI",
        "com.mobile.legends" to "Mobile Legends",
        "com.garena.game.codm" to "COD Mobile (Garena)",
        "com.miHoYo.GenshinImpact" to "Genshin Impact",
        "com.supercell.clashofclans" to "Clash of Clans",
        "com.supercell.brawlstars" to "Brawl Stars",
        "com.roblox.client" to "Roblox",
        "com.innersloth.spacemafia" to "Among Us",
        "com.kiloo.subwaysurf" to "Subway Surfers",
        "com.epicgames.fortnite" to "Fortnite",
        "com.mojang.minecraftpe" to "Minecraft"
    )

    fun detect(ctx: Context): List<GameApp> {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val seen = HashSet<String>()
        val games = ArrayList<GameApp>()
        for (ri in pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))) {
            val ai = ri.activityInfo.applicationInfo
            val pkg = ai.packageName
            if (pkg == ctx.packageName || !seen.add(pkg)) continue
            val known = pkg in knownGames
            val isGame = known || ai.category == ApplicationInfo.CATEGORY_GAME
            if (!isGame) continue
            games += GameApp(pkg, knownGames[pkg] ?: ri.loadLabel(pm).toString(), known)
        }
        return games.sortedWith(compareByDescending<GameApp> { it.known }.thenBy { it.label.lowercase() })
    }
}
