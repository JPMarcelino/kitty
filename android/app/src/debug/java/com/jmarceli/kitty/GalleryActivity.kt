package com.jmarceli.kitty

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.jmarceli.kitty.data.*
import com.jmarceli.kitty.ui.*
import java.time.LocalDate

/** Debug only: Home with sample data, so the UI can be checked without signing in.
 *  adb shell am start -n com.jmarceli.kitty/.GalleryActivity [--ez empty true] */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val empty = intent.getBooleanExtra("empty", false)
        setContent {
            KittyTheme {
                val actions = Actions(remember { SnackbarHostState() }, rememberCoroutineScope())
                CompositionLocalProvider(LocalActions provides actions) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        HomeScreen(if (empty) emptyList() else sample(), null, {}, {}, {}, {}, {})
                    }
                }
            }
        }
    }

    private fun sample(): List<SubBundle> {
        val me = Repo.uid
        val start = LocalDate.now().minusMonths(3).withDayOfMonth(5)
        fun member(uid: String, name: String, cents: Long, owner: Boolean = false) =
            Member(uid, name, owner, MemberState.ACTIVE, start, null, listOf(ShareStep(start, cents)), emptySet())
        fun sub(id: String, name: String, emoji: String, color: Long, owner: String, ownerName: String, total: Long, ids: List<String>) =
            Sub(id, name, emoji, color, owner, ownerName, total, "EUR", Cycle.MONTHLY, start, "ABC123", 3, "", false, ids, ids)
        fun paid(uid: String, name: String, cents: Long, state: PayState = PayState.CONFIRMED) =
            Payment("p$uid$cents$state", uid, name, cents, "mbway", "", state, uid, System.currentTimeMillis(), "")
        val spotify = SubBundle(
            sub("1", "Spotify Family", "🎵", 0xFF5BB974, me, "You", 1799, listOf(me, "a", "b", "c")),
            listOf(member(me, "You", 450, true), member("a", "Ana", 450), member("b", "Bruno", 450), member("c", "Carla", 449)),
            listOf(paid("a", "Ana", 1800), paid("b", "Bruno", 1350), paid("c", "Carla", 449, PayState.PENDING)), emptyList(),
        )
        val google = SubBundle(
            sub("2", "Google One", "☁️", 0xFF3D8BFD, me, "You", 999, listOf(me, "d")),
            listOf(member(me, "You", 500, true), member("d", "Diogo", 499)), listOf(paid("d", "Diogo", 1996)), emptyList(),
        )
        val netflix = SubBundle(
            sub("3", "Netflix", "🍿", 0xFFE8505B, "o", "Marta", 1999, listOf("o", me, "e")),
            listOf(member("o", "Marta", 667, true), member(me, "You", 666), member("e", "Eva", 666)), listOf(paid(me, "You", 1332)), emptyList(),
        )
        val xbox = SubBundle(
            sub("4", "Xbox Game Pass", "🎮", 0xFF6E5BD6, "o2", "Rui", 1749, listOf("o2", me)),
            listOf(member("o2", "Rui", 875, true), member(me, "You", 874)), listOf(paid(me, "You", 3496)), emptyList(),
        )
        return listOf(spotify, google, netflix, xbox)
    }
}
