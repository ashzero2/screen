package io.github.ashzero2.doorkeep

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedDispatcher

fun goHome(context: Context) =
    context.startActivity(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

/** Takes over from the overlay. Being a real screen, it makes the app underneath pause. */
class BlockActivity : Activity() {
    /** False once the user has gone elsewhere, even though the activity still exists. */
    var visible = false
        private set

    val pkg
        get() = intent.getStringExtra("pkg")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        // Back must leave the app, not reveal it. Android 13+ reports the gesture here instead of
        // onBackPressed.
        if (Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                ::leave,
            )
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val same =
            intent.getStringExtra("pkg") == pkg &&
                intent.getLongExtra("since", 0) == this.intent.getLongExtra("since", 0)
        setIntent(intent)
        // The blocker asks again until the app is covered. That must not rebuild the door.
        if (same) reportDrawn() else render()
    }

    private fun render() {
        val pkg = pkg ?: return finish()
        setContentView(
            BlockView(
                    this,
                    pkg,
                    intent.getBooleanExtra("ended", false),
                    onLeave = ::leave,
                    onAllowed = ::finish,
                    since = intent.getLongExtra("since", 0),
                )
                .apply { fitsSystemWindows = true }
        )
        reportDrawn()
    }

    private fun reportDrawn() {
        val pkg = pkg ?: return
        window.decorView.viewTreeObserver.registerFrameCommitCallback {
            BlockerService.running?.onBlockDrawn(pkg, "activity")
        }
        window.decorView.invalidate()
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    private fun leave() {
        goHome(this)
        finish()
    }

    @Deprecated("Used below Android 13")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = leave()

    companion object {
        /** Main thread only. */
        @SuppressLint("StaticFieldLeak") var current: BlockActivity? = null

        fun intent(context: Context, pkg: String, ended: Boolean, since: Long) =
            Intent(context, BlockActivity::class.java)
                .putExtra("pkg", pkg)
                .putExtra("ended", ended)
                .putExtra("since", since)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
