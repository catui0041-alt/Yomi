package app.yomi.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "جديد" على غلاف: فصول وصلت بعد آخر مرة فُتح فيها العنوان.
 *
 * الحالة لا تُخزَّن في Room عمدًا. هي حقيقة عرض، لا حقيقة مكتبة: لو حُذفت
 * تفضيلات التطبيق، فقد يظهر غلاف بلا شارة — وهذا نقص لا ضرر. لو خُزّنت في
 * جدول لاحتجنا ترحيلًا كاملًا لقيمة زخرفية.
 *
 * القاعدة الحاكمة: العنوان الذي لم يُفتح بعد **لا** يحمل شارة. من أضاف مئة عنوان
 * دفعة واحدة يجب ألّا يستقبل مئة نقطة برتقالية؛ «جديد» تعني «تغيّر منذ زيارتك»،
 * لا «لم تقرأه».
 */

/** أحدث وقت رفع بين فصول العنوان؛ صفر عندما لا يذكر المصدر تاريخًا. */
internal fun latestChapterUpload(chapters: List<ChapterEntity>): Long =
    chapters.maxOfOrNull { it.uploadedAt } ?: 0L

/**
 * الشارة تظهر بثلاثة شروط معًا: سبق أن فُتح العنوان (`seenAt > 0`)، وهناك فصل
 * غير مقروء، ووصل فصل أحدث من آخر زيارة.
 *
 * التاريخ صفر لا يسبق شيئًا: الرفّ المحلي الذي لا يعرف تاريخ رفع لا يحصل على
 * شارة أبدًا، بدل أن يدّعيها على كل إعادة فحص.
 */
internal fun hasNewChapters(latestUpload: Long, unreadChapters: Int, seenAt: Long): Boolean =
    seenAt > 0L && unreadChapters > 0 && latestUpload > seenAt

/**
 * The visited marker only moves forward. A slow refresh that returns an older
 * upload date must not reopen news the reader already saw.
 */
internal fun nextSeen(current: Long, uploadedAt: Long): Long =
    if (uploadedAt > current) uploadedAt else current

/**
 * آخر زيارة لكل عنوان، مفهرسة بالمعرّف.
 *
 * `markSeen` يرفع القيمة فقط ولا يخفضها: فحص قديم وصل متأخرًا لا يجوز أن يُعيد
 * شارة أُغلقت بالفعل.
 */
class ChapterNewsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _seen = MutableStateFlow(read())
    val seen: StateFlow<Map<Long, Long>> = _seen.asStateFlow()

    fun markSeen(mangaId: Long, uploadedAt: Long) {
        if (uploadedAt <= 0L) return
        val current = _seen.value
        val next = nextSeen(current[mangaId] ?: 0L, uploadedAt)
        if (next == (current[mangaId] ?: 0L)) return
        _seen.value = current + (mangaId to next)
        prefs.edit().putLong(key(mangaId), next).apply()
    }

    fun markSeen(mangaId: Long, chapters: List<ChapterEntity>) =
        markSeen(mangaId, latestChapterUpload(chapters))

    private fun read(): Map<Long, Long> = buildMap {
        prefs.all.forEach { (name, value) ->
            val id = name.toLongOrNull() ?: return@forEach
            val uploadedAt = (value as? Long) ?: return@forEach
            if (uploadedAt > 0L) put(id, uploadedAt)
        }
    }

    private fun key(mangaId: Long): String = mangaId.toString()

    private companion object {
        const val FILE = "chapter_news"
    }
}
