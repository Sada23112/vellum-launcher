package app.vellum.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import java.util.Locale

class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val selfPkg: String = context.packageName

    // Compact icon LRU cache tuned for 4 GB RAM devices
    private val iconCache = object : LruCache<String, Drawable>(48) {}

    @Volatile
    private var cachedApps: List<AppEntry> = emptyList()

    fun getApps(): List<AppEntry> = cachedApps

    fun reloadApps(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val seen = HashSet<String>(resolveInfos.size)
        val entries = ArrayList<AppEntry>(resolveInfos.size)

        for (info in resolveInfos) {
            val pkg = info.activityInfo.packageName ?: continue
            if (pkg == selfPkg) continue
            val actName = info.activityInfo.name ?: continue
            val uniqueKey = "$pkg/$actName"
            if (!seen.add(uniqueKey)) continue

            val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
            val firstChar = label.firstOrNull()?.uppercaseChar()?.let {
                if (it in 'A'..'Z') it else '#'
            } ?: '#'
            val lower = label.lowercase(Locale.ROOT)
            val initials = buildString {
                var takeNext = true
                for (c in lower) {
                    if (c.isLetterOrDigit()) {
                        if (takeNext) {
                            append(c)
                            takeNext = false
                        }
                    } else {
                        takeNext = true
                    }
                }
            }

            entries.add(
                AppEntry(
                    label = label,
                    packageName = pkg,
                    componentName = ComponentName(pkg, actName),
                    initial = firstChar,
                    searchKey = lower,
                    initialsKey = initials
                )
            )
        }

        entries.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        cachedApps = entries
        return entries
    }

    fun getIcon(entry: AppEntry): Drawable? {
        val key = entry.componentName.flattenToShortString()
        iconCache.get(key)?.let { return it }
        val loaded = try {
            pm.getActivityIcon(entry.componentName)
        } catch (_: Exception) {
            try {
                pm.getApplicationIcon(entry.packageName)
            } catch (_: Exception) {
                null
            }
        }
        if (loaded != null) {
            iconCache.put(key, loaded)
        }
        return loaded
    }

    fun trimIconCache(keepRatio: Float) {
        val target = (iconCache.size() * keepRatio).toInt().coerceAtLeast(8)
        iconCache.trimToSize(target)
    }

    fun clearIconCache() {
        iconCache.evictAll()
    }

    fun findDefaultFavorites(allApps: List<AppEntry>): List<String> {
        val priorityHints = listOf(
            listOf("dialer", "phone", "telecom"),
            listOf("messaging", "messages", "mms"),
            listOf("whatsapp"),
            listOf("camera"),
            listOf("chrome", "browser", "sbrowser"),
            listOf("spotify", "music", "ytmusic"),
            listOf("maps", "gmm"),
            listOf("youtube")
        )
        val chosen = ArrayList<String>(LauncherPrefs.MAX_PINNED)
        val usedPkgs = HashSet<String>()

        // Prefer any installed Vellum companion apps (except Vellum Calc which sits in the utility footer)
        for (app in allApps) {
            if (chosen.size >= LauncherPrefs.MAX_PINNED) break
            if (app.packageName.startsWith("app.vellum.") && app.packageName != "app.vellum.calc") {
                if (usedPkgs.add(app.packageName)) {
                    chosen.add(app.packageName)
                }
            }
        }

        for (hints in priorityHints) {
            if (chosen.size >= LauncherPrefs.MAX_PINNED) break
            val match = allApps.firstOrNull { app ->
                val pkgLower = app.packageName.lowercase(Locale.ROOT)
                app.packageName !in usedPkgs &&
                    hints.any { h -> pkgLower.contains(h) || app.searchKey.contains(h) }
            }
            if (match != null) {
                chosen.add(match.packageName)
                usedPkgs.add(match.packageName)
            }
        }

        // Fill remaining slots with everyday installed apps
        for (app in allApps) {
            if (chosen.size >= LauncherPrefs.MAX_PINNED) break
            if (usedPkgs.add(app.packageName)) {
                chosen.add(app.packageName)
            }
        }
        return chosen
    }

    fun findUtilityApp(
        allApps: List<AppEntry>,
        keyword: String,
        preferredPackages: List<String> = emptyList()
    ): AppEntry? {
        // 1. Always prefer our own Vellum suite companion apps first
        for (preferred in preferredPackages) {
            allApps.firstOrNull { it.packageName == preferred }?.let { return it }
        }
        // 2. Next prefer any app.vellum.* app matching the keyword
        allApps.firstOrNull {
            it.packageName.startsWith("app.vellum.") &&
                (it.searchKey.contains(keyword) || it.packageName.lowercase(Locale.ROOT).contains(keyword))
        }?.let { return it }
        // 3. Fallback to installed system/third-party app
        return allApps.firstOrNull {
            it.searchKey.contains(keyword) || it.packageName.lowercase(Locale.ROOT).contains(keyword)
        }
    }

    fun search(query: String, source: List<AppEntry>): List<AppEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return source

        val prefix = ArrayList<AppEntry>()
        val wordStart = ArrayList<AppEntry>()
        val contains = ArrayList<AppEntry>()
        val initials = ArrayList<AppEntry>()

        for (app in source) {
            when {
                app.searchKey.startsWith(q) -> prefix.add(app)
                app.searchKey.contains(" $q") -> wordStart.add(app)
                app.searchKey.contains(q) -> contains.add(app)
                app.initialsKey.contains(q) -> initials.add(app)
            }
        }
        return ArrayList<AppEntry>(prefix.size + wordStart.size + contains.size + initials.size).apply {
            addAll(prefix)
            addAll(wordStart)
            addAll(contains)
            addAll(initials)
        }
    }
}
