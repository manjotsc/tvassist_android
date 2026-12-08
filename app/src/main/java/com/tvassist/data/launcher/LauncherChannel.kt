package com.tvassist.data.launcher

import android.content.ComponentName
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.tv.TvContract
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.tvassist.R
import com.tvassist.overlay.SidebarActivity
import com.tvassist.ui.MainActivity

/**
 * A "TV Assist" row on the launcher whose one card opens the sidebar — issue #9. Projectivy, the
 * stock Android TV home screen and any launcher that reads the system's TV provider list an app's
 * *preview channels* beside each other, so this is the one mechanism they all share; it is the same
 * one tvQuickActions' "Use menu as channel" uses, which is what the #8 reporter had to chain to a
 * Home Assistant webhook to get a button on screen.
 *
 * The card launches [SidebarActivity] with OPEN, not TOGGLE: the sidebar closes when it loses
 * focus, so whenever a launcher row is focused the sidebar is shut and toggle would only ever open
 * it anyway — open says what the card does.
 *
 * Everything here is idempotent and keyed on [INTERNAL_ID], so [sync] can run on every process
 * start: the channel is found again rather than added a second time, and a launcher that the user
 * already arranged keeps its arrangement. A TV with no TV provider (some boxes strip it) has nothing
 * to publish to; that is logged and skipped, never thrown, since this runs from the Application.
 */
internal object LauncherChannel {
    private const val TAG = "LauncherChannel"

    /** Our marker on the channel and on its card. Stored on users' TVs: don't rename. */
    internal const val INTERNAL_ID = "tvassist-sidebar"

    /**
     * What the card asks the sidebar to do. OPEN, not TOGGLE — see the class comment. A constant so
     * the test can pin it: toggle would look identical in every manual test and differ only when the
     * sidebar happened to be open.
     */
    internal const val CARD_ACTION = SidebarActivity.ACTION_OPEN

    /** The first id to keep and the rest to delete: the channel is one row, by contract. */
    internal fun keepFirst(ids: List<Long>): Pair<Long?, List<Long>> = ids.firstOrNull() to ids.drop(1)

    /**
     * Which of a channel's cards to keep and which to delete, given (id, internal provider id) rows.
     * The first card carrying [INTERNAL_ID] is ours; anything else in our channel — a second copy
     * from an interrupted run, or a row from an older build with no marker — goes.
     */
    internal fun planCards(rows: List<Pair<Long, String?>>): Pair<Long?, List<Long>> {
        val keep = rows.firstOrNull { it.second == INTERNAL_ID }?.first
        return keep to rows.map { it.first }.filter { it != keep }
    }

    /** False when the TV has no TV provider at all, so the setting can say so instead of failing. */
    fun isSupported(context: Context): Boolean =
        context.packageManager.resolveContentProvider(TvContract.AUTHORITY, 0) != null

    /** Publishes the channel when [enabled], removes it when not. Safe to call repeatedly. */
    fun sync(context: Context, enabled: Boolean) {
        if (!isSupported(context)) {
            if (enabled) Log.w(TAG, "no TV provider on this device; launcher channel not published")
            return
        }
        runCatching { if (enabled) publish(context) else remove(context.contentResolver) }
            .onFailure { Log.w(TAG, "launcher channel ${if (enabled) "publish" else "removal"} failed", it) }
    }

    private fun publish(context: Context) {
        val cr = context.contentResolver
        val (keep, extra) = keepFirst(ownChannelIds(cr))
        // A second copy can only come from an interrupted earlier run; one row is the contract.
        extra.forEach { cr.delete(TvContract.buildChannelUri(it), null, null) }

        val channel = ContentValues().apply {
            put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_PREVIEW)
            put(TvContract.Channels.COLUMN_DISPLAY_NAME, "TV Assist")
            put(TvContract.Channels.COLUMN_DESCRIPTION, "Home Assistant controls")
            put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI, appIntent(context))
            put(TvContract.Channels.COLUMN_INTERNAL_PROVIDER_ID, INTERNAL_ID)
        }
        val channelId = keep?.also {
            cr.update(TvContract.buildChannelUri(it), channel, null, null)
        } ?: run {
            val uri = cr.insert(TvContract.Channels.CONTENT_URI, channel) ?: error("channel insert refused")
            val id = android.content.ContentUris.parseId(uri)
            // The first channel an app adds is its default one, which the stock home screen shows
            // without asking. Projectivy ignores this and lists every channel in its own settings.
            runCatching { TvContract.requestChannelBrowsable(context, id) }
                .onFailure { Log.i(TAG, "requestChannelBrowsable not honoured: ${it.message}") }
            id
        }
        // Every publish, not only on insert, so the provider always holds today's logo. A launcher
        // may still show the old one: the logo's URI is fixed per channel, and Projectivy caches by
        // URI — on the emulator only a new channel (setting off, then on) brought the new logo.
        storeLogo(context, channelId)
        upsertCard(context, cr, channelId)
        Log.i(TAG, "launcher channel published (id $channelId)")
    }

    private fun upsertCard(context: Context, cr: ContentResolver, channelId: Long) {
        val card = ContentValues().apply {
            put(TvContract.PreviewPrograms.COLUMN_CHANNEL_ID, channelId)
            // Required by the provider. No type means "an action", so the most neutral one: a clip
            // with no duration draws as a plain card.
            put(TvContract.PreviewPrograms.COLUMN_TYPE, TvContract.PreviewPrograms.TYPE_CLIP)
            put(TvContract.PreviewPrograms.COLUMN_TITLE, "Open sidebar")
            put(TvContract.PreviewPrograms.COLUMN_SHORT_DESCRIPTION, "Control Home Assistant")
            put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI, cardArtUri(context))
            put(
                TvContract.PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO,
                TvContract.PreviewPrograms.ASPECT_RATIO_16_9,
            )
            put(TvContract.PreviewPrograms.COLUMN_INTENT_URI, sidebarIntent(context))
            put(TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, INTERNAL_ID)
        }
        val cardId = cr.query(
            TvContract.buildPreviewProgramsUriForChannel(channelId),
            arrayOf(TvContract.PreviewPrograms._ID, TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID),
            null, null, null,
        )?.use { c ->
            val rows = buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
            val (keep, extra) = planCards(rows)
            extra.forEach { cr.delete(TvContract.buildPreviewProgramUri(it), null, null) }
            keep
        }
        if (cardId != null) {
            cr.update(TvContract.buildPreviewProgramUri(cardId), card, null, null)
        } else {
            cr.insert(TvContract.PreviewPrograms.CONTENT_URI, card) ?: error("card insert refused")
        }
    }

    private fun remove(cr: ContentResolver) {
        val ids = ownChannelIds(cr)
        // Deleting the channel takes its cards with it.
        ids.forEach { cr.delete(TvContract.buildChannelUri(it), null, null) }
        if (ids.isNotEmpty()) Log.i(TAG, "launcher channel removed")
    }

    /** Our preview channels. The provider only ever returns the calling app's own rows. */
    private fun ownChannelIds(cr: ContentResolver): List<Long> =
        cr.query(
            TvContract.Channels.CONTENT_URI,
            arrayOf(TvContract.Channels._ID, TvContract.Channels.COLUMN_TYPE),
            null, null, null,
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.getString(1) == TvContract.Channels.TYPE_PREVIEW) add(c.getLong(0))
                }
            }
        }.orEmpty()

    private fun storeLogo(context: Context, channelId: Long) {
        // Transparent, so it sits on whatever the launcher draws behind a row title.
        val logo = ContextCompat.getDrawable(context, R.drawable.ic_brand_logo_transparent) ?: return
        val bitmap = logo.toBitmap(256, 256, Bitmap.Config.ARGB_8888)
        runCatching {
            context.contentResolver.openOutputStream(TvContract.buildChannelLogoUri(channelId))?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }.onFailure { Log.i(TAG, "channel logo not stored: ${it.message}") }
    }

    /**
     * The card's picture, addressed by resource *name*. Launchers cache card art by URI — Projectivy
     * kept drawing the old picture after it was replaced, even across its own restart — and a
     * numeric-id URI does not change when the file does, since a resource keeps its id. So **when
     * the art changes, give the file a new name**; the URI changes with it and every launcher
     * fetches the new one. Read through `R.drawable` so resource shrinking still sees it in use.
     */
    private fun cardArtUri(context: Context): String {
        val res = context.resources
        val id = R.drawable.channel_card_toggle
        return "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${res.getResourcePackageName(id)}/" +
            "${res.getResourceTypeName(id)}/${res.getResourceEntryName(id)}"
    }

    private fun sidebarIntent(context: Context): String =
        Intent(CARD_ACTION)
            .setComponent(ComponentName(context, SidebarActivity::class.java))
            // A launcher may start it from a non-activity context, which throws without NEW_TASK.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .toUri(Intent.URI_INTENT_SCHEME)

    private fun appIntent(context: Context): String =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .toUri(Intent.URI_INTENT_SCHEME)
}
