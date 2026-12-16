package tv.hearth.launcher.home

import android.media.tv.TvInputService

/**
 * Not an input, and never bound. TCL's TVs refuse to start an app's services after a restart, the Home
 * button's among them, unless the app declares a TV input; this is that declaration. It has no
 * description file on purpose: without one Android leaves it out of the list of inputs.
 */
class BootPassService : TvInputService() {
    override fun onCreateSession(inputId: String): Session? = null
}
