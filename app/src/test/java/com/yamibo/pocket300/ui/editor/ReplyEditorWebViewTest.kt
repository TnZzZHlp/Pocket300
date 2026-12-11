package com.yamibo.pocket300.ui.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReplyEditorWebViewTest {
    @Test
    fun injectsDarkThemeColorsIntoInitialEditorHtml() {
        val html = """
            <style>
            :root { --surface: #fff; --ink: #202124; --muted: #616161; --accent: #485b8a; --panel: #eee; }
            html, body { background: var(--surface); color: var(--ink); }
            </style>
        """.trimIndent()
        val colors = ReplyEditorColors(
            surface = "#211f1b",
            ink = "#e8e1d5",
            muted = "#b8afa2",
            accent = "#d9b58b",
            panel = "#292620",
            dark = true,
        )

        val themed = applyInitialEditorTheme(html, colors)

        assertTrue(themed.contains("color-scheme: dark;"))
        assertTrue(themed.contains("--surface: #211f1b;"))
        assertTrue(themed.contains("--ink: #e8e1d5;"))
        assertTrue(themed.contains("--muted: #b8afa2;"))
        assertTrue(themed.contains("--accent: #d9b58b;"))
        assertTrue(themed.contains("--panel: #292620;"))
        assertFalse(themed.contains("--surface: #fff;"))
    }

    @Test
    fun injectsLightThemeColorsIntoEditorAssetTemplate() {
        val assetFile = listOf(
            File("src/main/assets/reply_editor.html"),
            File("app/src/main/assets/reply_editor.html"),
        ).first(File::exists)
        val template = assetFile.readText(Charsets.UTF_8)
        val colors = ReplyEditorColors(
            surface = "#faf8f3",
            ink = "#302e29",
            muted = "#6b655b",
            accent = "#755338",
            panel = "#fffdf9",
            dark = false,
        )

        val themed = applyInitialEditorTheme(template, colors)

        assertTrue(themed.contains("color-scheme: light;"))
        assertTrue(themed.contains("--surface: #faf8f3;"))
        assertFalse(themed.contains("--surface: #fff;"))
    }

    @Test
    fun editorAssetTemplateAutoLinkifiesPastedUrls() {
        val assetFile = listOf(
            File("src/main/assets/reply_editor.html"),
            File("app/src/main/assets/reply_editor.html"),
        ).first(File::exists)
        val template = assetFile.readText(Charsets.UTF_8)

        assertTrue(template.contains("function validPasteUrl("))
        assertTrue(template.contains("function trimMatchedUrl("))
        assertTrue(template.contains("function appendLinkifiedText("))
        assertTrue(template.contains("document.execCommand('createLink', false, singleUrl)"))
        assertTrue(template.contains("if (appendLinkifiedText(plain, container, true))"))
    }
}
