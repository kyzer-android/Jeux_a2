package com.kyzer.jeuxa2

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kyzer.jeuxa2.core.Catalogue

class JeuxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Push.init(this)
    }
}

/** Alerte « Untel t'invite » quand l'app est fermée. Sans configuration Firebase à la compilation, tout est inactif. */
object Push {
    private const val CHANNEL = "invitations"
    private var enabled = false

    /** Vrai tant que l'app est à l'écran : l'invitation s'affiche alors dedans, pas en notification. */
    @Volatile var appVisible = false

    fun init(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Invitations à jouer", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) }
        )
        if (BuildConfig.FB_APP_ID.isEmpty()) return
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder().setApplicationId(BuildConfig.FB_APP_ID).setApiKey(BuildConfig.FB_API_KEY)
                .setProjectId(BuildConfig.FB_PROJECT).setGcmSenderId(BuildConfig.FB_SENDER).build(),
        )
        enabled = true
    }

    fun token(onToken: (String) -> Unit) {
        if (enabled) FirebaseMessaging.getInstance().token.addOnSuccessListener(onToken)
    }

    fun show(context: Context, invite: String, name: String, game: String) {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = Catalogue.find(game)?.name ?: "Jeux à 2"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$name t'invite à jouer")
            .setContentText("$title : touche pour répondre")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setTimeoutAfter(90_000)
            .setContentIntent(open)
            .build()
        // Sans l'autorisation de notifier, Android ignore simplement l'appel.
        context.getSystemService(NotificationManager::class.java).notify(invite.hashCode(), notification)
    }

    fun hide(context: Context, invite: String) =
        context.getSystemService(NotificationManager::class.java).cancel(invite.hashCode())

    fun hideAll(context: Context) = context.getSystemService(NotificationManager::class.java).cancelAll()
}

class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        val invite = d["invite"] ?: return
        when (d["type"]) {
            "invite" -> if (!Push.appVisible) Push.show(this, invite, d["name"].orEmpty().take(20), d["game"].orEmpty())
            "invite-end" -> Push.hide(this, invite)
        }
    }

    // Le jeton est renvoyé au serveur à chaque connexion : rien à faire ici.
    override fun onNewToken(token: String) = Unit
}
