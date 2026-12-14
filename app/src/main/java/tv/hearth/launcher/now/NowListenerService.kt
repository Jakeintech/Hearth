package tv.hearth.launcher.now

import android.service.notification.NotificationListenerService

/**
 * Empty on purpose. Android shows an app what is playing only if the owner has given it notification
 * access, and this class is what that access is given to. The manifest asks Android to send it no
 * notifications at all, and there is no code here that could read one.
 */
class NowListenerService : NotificationListenerService()
