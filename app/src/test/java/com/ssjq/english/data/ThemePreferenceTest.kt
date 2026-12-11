package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 深色模式三态循环的单元测试。
 *
 * 对应缺陷：整行点击旧实现写的是 `setDarkThemeMode(mode != true)`，值域只有 true/false，
 * 循环退化成 跟随系统 → 深色 → 浅色 → 深色 ……，一旦离开「跟随系统」就再也回不去。
 * 修复后由 [ThemePreference.next] 保证三态闭环。
 */
class ThemePreferenceTest {

    @Test
    fun 三态循环可回到跟随系统() {
        // 跟随系统 → 深色 → 浅色 → 跟随系统
        assertEquals(true, ThemePreference.next(null))
        assertEquals(false, ThemePreference.next(true))
        assertNull(ThemePreference.next(false))
    }

    @Test
    fun 连续点击四次回到初始态() {
        var mode: Boolean? = null
        repeat(3) { mode = ThemePreference.next(mode) }
        assertNull("三次点击必须回到跟随系统，旧实现会卡在深色", mode)

        var again: Boolean? = true
        repeat(3) { again = ThemePreference.next(again) }
        assertEquals("从深色出发三次点击应回到深色", true, again)
    }

    @Test
    fun 循环不会长期停留在非跟随系统态() {
        // 旧实现的 bug 本质：false 态永远回不到 null
        var mode: Boolean? = false
        mode = ThemePreference.next(mode)
        assertNull("浅色态下一跳必须是跟随系统", mode)
    }

    @Test
    fun 状态文案与取值一一对应() {
        assertEquals("跟随系统", ThemePreference.label(null))
        assertEquals("深色", ThemePreference.label(true))
        assertEquals("浅色", ThemePreference.label(false))
    }
}
