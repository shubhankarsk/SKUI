package com.example.glasslauncher

import android.content.ComponentName
import android.content.Intent
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.os.Parcelable
import android.os.UserHandle

/**
 * Where a closing app should go. As the swipe that leaves an app is let go, the phone asks the Home app for the
 * place of that app's icon and shrinks the real window into it. The names are those of Android's own Launcher3
 * (Apache 2.0), which is also what One UI sends to Home apps other than Samsung's.
 */
object Homecoming {
    private const val CONTRACT = "gesture_nav_contract_v1"
    private const val PLACE = "gesture_nav_contract_icon_position"
    private const val CALLBACK = "android.intent.extra.REMOTE_CALLBACK"

    /** Set by the Home Screen: where the icon of an app is on the page in view, or null when it is not on it. */
    var placeOf: ((ComponentName, UserHandle) -> RectF?)? = null

    /** Whether the window now closing is on its way to an icon, so that nothing else has to fly there. */
    var aimed = false

    /** Answers the question in [intent], if it holds one. Returns whether it did. */
    fun answer(intent: Intent): Boolean {
        val asked = runCatching { intent.getBundleExtra(CONTRACT) }.getOrNull() ?: return false
        // Once only, since Android may hand over the same intent again.
        intent.removeExtra(CONTRACT)
        val app = asked.read<ComponentName>(Intent.EXTRA_COMPONENT_NAME) ?: return true
        val user = asked.read<UserHandle>(Intent.EXTRA_USER) ?: return true
        val back = asked.read<Message>(CALLBACK) ?: return true
        val place = placeOf?.invoke(app, user) ?: return true
        val reply = Message.obtain()
        reply.copyFrom(back)
        reply.data = Bundle().apply { putParcelable(PLACE, place) }
        aimed = runCatching { reply.replyTo.send(reply) }.isSuccess
        return true
    }

    private inline fun <reified T : Parcelable> Bundle.read(name: String): T? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelable(name, T::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelable(name) as? T
        }
    }.getOrNull()
}
