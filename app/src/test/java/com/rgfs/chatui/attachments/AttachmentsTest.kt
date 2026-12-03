package com.rgfs.chatui.attachments

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.AttachmentEntity
import com.rgfs.chatui.ui.chat.VoiceInput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachmentsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = AttachmentStore(context)

    private fun text(name: String, content: String, created: Boolean = false) =
        AttachmentEntity(kind = AttachmentEntity.KIND_TEXT, name = name, mime = "text/plain", path = "/x", sizeBytes = content.length.toLong(), text = content, createdByReply = created, createdAt = 0)

    @Test
    fun prompt_quotesFiles_namesImages_andCutsLongFiles() {
        val image = AttachmentEntity(kind = AttachmentEntity.KIND_IMAGE, name = "cat.jpg", mime = "image/jpeg", path = "/x", sizeBytes = 1, createdAt = 0)
        assertEquals("Hi", AttachmentPrompt.compose("Hi", emptyList(), 100))
        assertEquals(
            "[Image: cat.jpg]\n\nFile “a.kt”:\n```kt\nval x = 1\n```\n\nWhat is this?",
            AttachmentPrompt.compose("What is this?", listOf(image, text("a.kt", "val x = 1\n")), 100),
        )
        val long = AttachmentPrompt.compose("", listOf(text("long.txt", "x".repeat(50))), 10)
        assertTrue(long.startsWith("File “long.txt” (the first 10 of 50 characters):"))
        // A fence inside the file doesn't end the quote early.
        assertTrue(AttachmentPrompt.compose("", listOf(text("r.md", "```\ncode\n```")), 100).contains("````md\n```\ncode\n```\n````"))
        // Files a reply created aren't the user's message.
        assertEquals("ok", AttachmentPrompt.compose("ok", listOf(text("made.md", "x", created = true)), 100))
    }

    @Test
    fun helpers() {
        assertEquals(1024 to 768, AttachmentStore.scaledSize(4000, 3000, 1024))
        assertEquals(500 to 300, AttachmentStore.scaledSize(500, 300, 1024))
        assertEquals("passwd", AttachmentStore.safeName("../../etc/passwd"))
        assertEquals("notes.md", AttachmentStore.safeName("notes.md"))
        assertEquals("ab.txt", AttachmentStore.safeName("a<b>.txt"))
        assertTrue(AttachmentStore.isTextFile("Main.kt", "application/octet-stream"))
        assertTrue(AttachmentStore.isTextFile("x", "text/csv"))
        assertFalse(AttachmentStore.isTextFile("x.pdf", "application/pdf"))
        assertTrue(AttachmentStore.looksLikeText("héllo wörld".toByteArray()))
        assertFalse(AttachmentStore.looksLikeText(byteArrayOf(0x25, 0x50, 0x00, 0x46)))
        assertEquals(0f, VoiceInput.levelOf(-5f))
        assertEquals(1f, VoiceInput.levelOf(12f))
        assertEquals(0.5f, VoiceInput.levelOf(4f))
    }

    @Test
    fun import_textFile_andRefuseBinary() = runBlocking {
        val notes = File(context.cacheDir, "notes.md").apply { writeText("﻿# Notes\nOne") }
        val imported = store.import(Uri.fromFile(notes), isTemporary = false)
        assertEquals(AttachmentEntity.KIND_TEXT, imported.kind)
        assertEquals("notes.md", imported.name)
        assertEquals("# Notes\nOne", imported.text)
        assertTrue(File(imported.path).exists())
        assertTrue(imported.path.startsWith(File(context.filesDir, "attachments").path))

        val binary = File(context.cacheDir, "data.bin").apply { writeBytes(byteArrayOf(1, 0, 2, 0, 3)) }
        assertThrows(AttachmentException::class.java) { runBlocking { store.import(Uri.fromFile(binary), isTemporary = false) } }
        Unit
    }

    @Test
    fun import_image_isShrunkToJpeg_andPruneRemovesOrphans() = runBlocking {
        val big = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
        val png = File(context.cacheDir, "wide.png").apply { outputStream().use { big.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val image = store.import(Uri.fromFile(png), isTemporary = true)
        assertEquals(AttachmentEntity.KIND_IMAGE, image.kind)
        assertEquals("wide.jpg", image.name)
        assertTrue(image.path.contains("/temporary/"))
        val decoded = android.graphics.BitmapFactory.decodeFile(image.path)
        assertEquals(1024, decoded.width)
        assertEquals(512, decoded.height)

        val kept = store.create("keep.txt", "a", isTemporary = false)
        val orphan = store.create("orphan.txt", "b", isTemporary = false)
        store.prune(listOf(kept.path))
        assertTrue(File(kept.path).exists())
        assertFalse(File(orphan.path).exists())
    }
}
