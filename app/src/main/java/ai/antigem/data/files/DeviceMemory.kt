package ai.antigem.data.files

import android.app.ActivityManager
import android.content.Context

/**
 * Memory tier of the phone, so caches scale with the device instead of assuming a flagship: a 4 GB Unisoc phone
 * (the common low-end class) gets half the budgets, a 2-3 GB phone a quarter. Computed once per process — the
 * phone's RAM does not change while it runs.
 */
object DeviceMemory {

    enum class Tier { SMALL, MEDIUM, FULL }

    @Volatile private var tierCache: Tier? = null

    fun tier(context: Context): Tier {
        tierCache?.let { return it }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalGb = mi.totalMem / (1024.0 * 1024 * 1024)
        val tier = when {
            // Android's own low-RAM flag, or the 2-3 GB class
            am.isLowRamDevice || totalGb < 3.5 -> Tier.SMALL
            totalGb < 5.5 -> Tier.MEDIUM
            else -> Tier.FULL
        }
        tierCache = tier
        return tier
    }

    /** Budget for [CacheJanitor]: how big the app's temporary copies (bridge media, attachments, shares) may get. */
    fun cacheBudgetBytes(context: Context): Long = when (tier(context)) {
        Tier.SMALL -> 128L * 1024 * 1024
        Tier.MEDIUM -> 256L * 1024 * 1024
        Tier.FULL -> 512L * 1024 * 1024
    }

    /** Browser tab previews: a 0.4x capture costs 1-2 MB per tab, which adds up fast on a 4 GB phone. */
    fun previewScale(context: Context): Float = when (tier(context)) {
        Tier.SMALL -> 0.2f
        Tier.MEDIUM -> 0.3f
        Tier.FULL -> 0.4f
    }
}
