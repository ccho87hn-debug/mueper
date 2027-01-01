package com.mueper.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import android.graphics.drawable.ColorDrawable
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.ImageResult
import coil.request.SuccessResult
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 실제 폰 없이 화면을 PNG로 그려서 디자인을 확인한다. 출력: app/build/outputs/roborazzi/ */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
class ScreenshotTest {
    private val lib = listOf(
        "flex (Prod. By 기리보이)" to "aaaaaaaaaa1", "Heartbreaker" to "aaaaaaaaaa2", "Bansanka" to "aaaaaaaaaa3",
        "못 죽는 기사와 비단 요람" to "aaaaaaaaaa4", "Stereo Hearts" to "aaaaaaaaaa5", "Blue Paradise" to "aaaaaaaaaa6",
        "Hype Boy" to "aaaaaaaaaa7", "Ditto" to "aaaaaaaaaa8",
    ).map { (t, id) -> Song("$t [$id].mp3", t, id) }

    /** 이 환경에서는 유튜브 썸네일을 못 받으니, 표지 자리에 차분한 색을 채운다 (폰에서는 실제 표지). */
    @Before fun fakeImages() {
        val palette = listOf(0xFF5B6B4E, 0xFF2F4A6B, 0xFF7A5C46, 0xFF8B8F95, 0xFF3E3550, 0xFF9C7F5E, 0xFF4F6F6A, 0xFF6B3F3F)
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        Coil.setImageLoader(ImageLoader.Builder(ctx).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                    val c = palette[Math.floorMod(chain.request.data.hashCode(), palette.size)]
                    return SuccessResult(ColorDrawable(c.toInt()), chain.request, DataSource.MEMORY)
                }
            })
        }.build())
    }

    private fun vm(): MainViewModel {
        MainViewModel.connectPlayer = false
        val v = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        v.setDemo(
            lib,
            listOf(
                Playlist("p1", "걸으면서", lib.take(5).map { it.file }),
                Playlist("p2", "쇼미", lib.drop(2).take(3).map { it.file }),
                Playlist("p3", "밴드", lib.drop(3).take(5).map { it.file }),
                Playlist("p4", "G-DRAGON", lib.take(4).map { it.file }),
            ),
            listOf(
                Video("vvvvvvvvvv1", "Heartbreaker (Official MV)", "G-DRAGON", 223, null),
                Video("vvvvvvvvvv2", "Bansanka", "tuki.", 201, null),
                Video("vvvvvvvvvv3", "Stereo Hearts", "Gym Class Heroes", 211, null),
                Video("vvvvvvvvvv4", "못 죽는 기사와 비단 요람", "LUCY", 240, null),
            ),
            mapOf(
                "vvvvvvvvvv2" to Job("vvvvvvvvvv2", "downloading", null),
                "vvvvvvvvvv3" to Job("vvvvvvvvvv3", "done", null),
                "vvvvvvvvvv4" to Job("vvvvvvvvvv4", "error", "HTTP Error 429"),
            ),
            "flex (Prod. By 기리보이)", true, posMs = 78_000L, durMs = 201_000L,
        )
        return v
    }

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("build/outputs/roborazzi/$name.png") { MueperTheme { content() } }

    @Test fun library_lists() { val v = vm(); shot("1_library_lists") { MainApp(v, true, startTab = 1, askNotif = false, startMode = 0) } }
    @Test fun library_songs() { val v = vm(); shot("2_library_songs") { MainApp(v, true, startTab = 1, askNotif = false, startMode = 1) } }
    @Test fun search_results() { val v = vm(); shot("3_search_results") { MainApp(v, true, startTab = 0, askNotif = false) } }
    @Test fun now_playing() { val v = vm(); shot("4_now_playing") { NowPlayingScreen(v) {} } }
}
