package com.noir.lynx.feature.hud.data

/** Null means an unmigrated installation; an explicitly empty dock stays empty. */
internal object HudDockPolicy {
    val defaults = listOf("com.android.chrome", "com.whatsapp", "org.telegram.messenger", "com.discord",
        "com.google.android.youtube", "com.google.android.calculator", "com.transsion.calculator", "com.android.calculator2")

    fun candidatePackages(saved: List<String>?): List<String> =
        (saved ?: defaults).distinct()

    fun packages(saved: List<String>?, installed: Set<String>): List<String> =
        candidatePackages(saved).filter { it in installed }

    fun toggle(
        saved: List<String>?,
        installed: Set<String>,
        packageName: String,
        enable: Boolean
    ): List<String> {
        val base = (saved ?: packages(null, installed)).distinct().toMutableList()
        if (enable) {
            if (packageName !in base) base.add(packageName)
        } else {
            base.remove(packageName)
        }
        return base
    }

    /** Safely moves [packageName] among currently installed dock packages without index out-of-bounds. */
    fun move(
        saved: List<String>?,
        installed: Set<String>,
        packageName: String,
        delta: Int
    ): List<String> {
        val visible = packages(saved, installed).toMutableList()
        val from = visible.indexOf(packageName)
        if (from == -1) return (saved ?: visible).distinct()
        val to = from + delta
        if (to !in visible.indices) return (saved ?: visible).distinct()

        val full = (saved ?: visible).distinct().toMutableList()
        val fullFrom = full.indexOf(packageName)
        val fullTo = full.indexOf(visible[to])
        if (fullFrom in full.indices && fullTo in full.indices) {
            java.util.Collections.swap(full, fullFrom, fullTo)
            return full
        }
        java.util.Collections.swap(visible, from, to)
        return visible
    }
}
