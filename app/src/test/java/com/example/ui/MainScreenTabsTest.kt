package com.example.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.BottomNavigationBar
import com.example.ui.screens.STATS_ROUTE
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Thanh dưới với các màn giả: Ghi chú thay chỗ Thống kê, và từ Thống kê luôn quay về lịch được. Không dựng cả MainScreen
 * vì Robolectric luôn báo bàn phím đang mở, mà lúc đó app ẩn thanh dưới.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp")
class MainScreenTabsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var nav: NavHostController

    private fun tab(title: String) = rule.onNode(hasText(title) and isSelectable())

    @Test
    fun theCalendarTabLeadsBackFromStats() {
        rule.setContent {
            nav = rememberNavController()
            Column {
                NavHost(nav, startDestination = "home", modifier = Modifier.weight(1f)) {
                    listOf("home", "calendar", "ai", "notes", "settings", STATS_ROUTE).forEach { route ->
                        composable(route) { Text("screen $route") }
                    }
                }
                BottomNavigationBar(nav)
            }
        }
        tab("Thống kê").assertDoesNotExist()
        tab("Lịch trình").performClick()
        rule.runOnIdle { nav.navigate(STATS_ROUTE) { launchSingleTop = true } }
        rule.onNodeWithText("screen stats").assertExists()
        tab("Lịch trình").assertIsSelected().performClick()
        rule.onNodeWithText("screen calendar").assertExists()

        // Đang ở Thống kê mà sang tab khác rồi về: còn ở Thống kê, bấm lần nữa thì ra lịch
        rule.runOnIdle { nav.navigate(STATS_ROUTE) { launchSingleTop = true } }
        tab("Ghi chú").performClick()
        rule.onNodeWithText("screen notes").assertExists()
        tab("Lịch trình").performClick()
        rule.onNodeWithText("screen stats").assertExists()
        tab("Lịch trình").performClick()
        rule.onNodeWithText("screen calendar").assertExists()
    }
}
