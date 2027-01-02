package lemon.mtl.data

import lemon.mtl.model.Box
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.RunChoices
import lemon.mtl.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Format 2 of a project folder: text boxes in `textboxes/` and literal backup
 * copies of the project's named profiles in its `Instructions/` folder, so one
 * corrupt file costs only its own part (1.532, 1.540, 1.543).
 */
class SceneSplitTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun layer(id: String, translation: String) = TextLayer(
        id = id,
        source = "source",
        translation = translation,
        box = Box(10f, 10f, 110f, 60f),
    )

    private fun project(
        pages: List<Page>,
        name: String = "test",
        instructions: String = "",
        run: RunChoices = RunChoices.EMPTY,
    ) = Project(
        id = "p-test",
        name = name,
        createdAt = 1L,
        pages = pages,
        instructions = instructions,
        run = run,
    )

    private fun page(id: String, text: List<TextLayer>) = Page(
        id = id,
        label = id,
        imageFile = "0001-$id.png",
        width = 300,
        height = 400,
        text = text,
    )

    private fun decodeScene(dir: File): Project = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
    }.decodeFromString(Project.serializer(), File(dir, "project.json").readText())

    @Test
    fun `text boxes round-trip through their file`() {
        val dir = temp.newFolder("p")
        File(dir, SceneSplit.TEXTBOXES).mkdirs()
        val text = listOf(layer("tx-1", "Hello"), layer("tx-2", "World"))
        SceneSplit.textBoxFile(dir, "pg-aaaaaaaa").writeText(SceneSplit.encodeTextBoxes(text))

        assertEquals(text, SceneSplit.readTextBoxes(dir, "pg-aaaaaaaa"))
    }

    @Test
    fun `a missing textbox file is simply no text`() {
        val dir = temp.newFolder("p")
        assertNull(SceneSplit.readTextBoxes(dir, "pg-aaaaaaaa"))
    }

    @Test
    fun `a corrupt textbox file costs only its own page`() {
        val dir = temp.newFolder("p")
        File(dir, SceneSplit.TEXTBOXES).mkdirs()
        SceneSplit.textBoxFile(dir, "pg-aaaaaaaa")
            .writeText(SceneSplit.encodeTextBoxes(listOf(layer("tx-1", "Kept"))))
        SceneSplit.textBoxFile(dir, "pg-bbbbbbbb").writeText("{not json")

        val project = project(
            listOf(
                page("pg-aaaaaaaa", emptyList()),
                page("pg-bbbbbbbb", emptyList()),
            ),
        )
        val hydrated = SceneSplit.hydrate(dir, project)
        assertEquals(listOf("Kept"), hydrated.pages[0].text.map { it.translation })
        assertTrue("the corrupt page reads as empty", hydrated.pages[1].text.isEmpty())
    }

    @Test
    fun `profile file names are cleaned like Instructions names`() {
        assertEquals("Chapter One.txt", SceneSplit.profileFileName("Chapter One"))
        assertEquals("a_b.txt", SceneSplit.profileFileName("a:b"))
        assertEquals("Default.txt", SceneSplit.profileFileName("   "))
        assertEquals("Default.txt", SceneSplit.profileFileName(""))
        assertEquals("${"x".repeat(60)}.txt", SceneSplit.profileFileName("x".repeat(80)))
    }

    @Test
    fun `backup profile names keep the named primary and a distinct second only`() {
        val both = project(
            emptyList(),
            run = RunChoices(instructionsProfile = "general", instructionsProfile2 = "names"),
        )
        assertEquals(listOf("general", "names"), SceneSplit.backupProfileNames(both))

        val same = project(
            emptyList(),
            run = RunChoices(instructionsProfile = "general", instructionsProfile2 = "general"),
        )
        assertEquals(listOf("general"), SceneSplit.backupProfileNames(same))

        val cleanedCollision = project(
            emptyList(),
            run = RunChoices(instructionsProfile = "a:b", instructionsProfile2 = "a_b"),
        )
        assertEquals(listOf("a:b"), SceneSplit.backupProfileNames(cleanedCollision))

        // Settings-following (no named primary) and own-guidance chapters have
        // no primary backup; a second profile they name is still backed up.
        val following = project(
            emptyList(),
            run = RunChoices(instructionsProfile = "", instructionsProfile2 = "names"),
        )
        assertEquals(listOf("names"), SceneSplit.backupProfileNames(following))

        val settingsOnly = project(emptyList(), run = RunChoices.EMPTY)
        assertTrue(SceneSplit.backupProfileNames(settingsOnly).isEmpty())
    }

    @Test
    fun `write copies live profiles literally and hydrate leaves guidance to them`() {
        val dir = temp.newFolder("p")
        val original = project(
            listOf(page("pg-aaaaaaaa", listOf(layer("tx-1", "Hi there")))),
            run = RunChoices(
                instructionsChosen = true,
                instructionsProfile = "general",
                instructionsProfile2 = "names",
            ),
        )
        val primaryBytes = "\uFEFFKeep honorifics".toByteArray()
        val secondBytes = "katakana = the name".toByteArray()
        SceneSplit.write(dir, original, mapOf("general" to primaryBytes, "names" to secondBytes))

        assertEquals(2, decodeScene(dir).format)
        assertEquals(emptyList<TextLayer>(), decodeScene(dir).pages.single().text)
        assertEquals("", decodeScene(dir).instructions)
        assertTrue(File(dir, "textboxes/pg-aaaaaaaa.json").isFile)
        assertTrue(
            "primary backup is literal bytes in Instructions/",
            File(dir, "Instructions/general.txt").readBytes().contentEquals(primaryBytes),
        )
        assertTrue(
            "second backup is literal bytes in Instructions/",
            File(dir, "Instructions/names.txt").readBytes().contentEquals(secondBytes),
        )
        assertFalse("no combined snapshot is written", File(dir, "test profile.txt").exists())
        assertFalse("no backup sits in the project root", File(dir, "general.txt").exists())

        val hydrated = SceneSplit.hydrate(dir, decodeScene(dir))
        assertEquals("Hi there", hydrated.pages.single().text.single().translation)
        assertEquals("profile-backed guidance is not copied into the scene", "", hydrated.instructions)
    }

    @Test
    fun `own guidance no profile holds stays inline in the scene`() {
        val dir = temp.newFolder("p")
        val own = project(
            emptyList(),
            name = "My chapter",
            instructions = "Keep honorifics",
            run = RunChoices(instructionsChosen = true),
        )
        SceneSplit.write(dir, own)

        assertEquals("Keep honorifics", decodeScene(dir).instructions)
        val hydrated = SceneSplit.hydrate(dir, decodeScene(dir))
        assertEquals("Keep honorifics", hydrated.instructions)
        assertTrue("no profile is named, so no backup file is written", dir.listFiles()!!.none { it.extension == "txt" })
    }

    @Test
    fun `a missing live profile keeps the last good backup`() {
        val dir = temp.newFolder("p")
        val chapter = project(
            emptyList(),
            run = RunChoices(instructionsChosen = true, instructionsProfile = "general"),
        )
        SceneSplit.write(dir, chapter, mapOf("general" to "first".toByteArray()))
        assertEquals("first", File(dir, "Instructions/general.txt").readText())

        // The live profile could not be read (no entry): the existing backup stays.
        SceneSplit.write(dir, chapter, emptyMap())
        assertEquals("first", File(dir, "Instructions/general.txt").readText())

        // A profile the project no longer uses loses its backup on the next save.
        SceneSplit.write(dir, project(emptyList(), run = RunChoices.EMPTY), emptyMap())
        assertFalse(File(dir, "Instructions/general.txt").exists())
    }

    @Test
    fun `stale backups are cleaned up on save while root files and snapshots stay`() {
        val dir = temp.newFolder("p")
        File(dir, "Old.txt").writeText("unrelated user text")
        File(dir, "notes profile.txt").writeText("unrelated user snapshot-like file")
        File(dir, "Old name profile.txt").writeText("old combined snapshot")
        File(dir, "general.txt").writeText("legacy root backup")
        val first = project(
            emptyList(),
            name = "Old name",
            run = RunChoices(instructionsChosen = true, instructionsProfile = "general"),
        )
        SceneSplit.write(dir, first, mapOf("general" to "general text".toByteArray()))
        assertTrue("unrelated root txt is left alone", File(dir, "Old.txt").exists())
        assertTrue("an unrelated profile-named root txt is left alone", File(dir, "notes profile.txt").exists())
        assertTrue("old combined snapshots are no longer auto-deleted", File(dir, "Old name profile.txt").exists())
        assertTrue("a differing root file is left in place", File(dir, "general.txt").exists())
        assertEquals("general text", File(dir, "Instructions/general.txt").readText())

        val renamed = first.copy(
            name = "New name",
            run = first.run.copy(instructionsProfile = "style", instructionsProfile2 = "names"),
        )
        SceneSplit.write(
            dir,
            renamed,
            mapOf("style" to "style text".toByteArray(), "names" to "names text".toByteArray()),
        )
        assertFalse("removed profile backup is deleted", File(dir, "Instructions/general.txt").exists())
        assertTrue("dropped profile root backup stays", File(dir, "general.txt").exists())
        assertTrue("unrelated root txt still survives", File(dir, "Old.txt").exists())
        assertTrue("old snapshot still survives a rename", File(dir, "Old name profile.txt").exists())
        assertEquals("style text", File(dir, "Instructions/style.txt").readText())
        assertEquals("names text", File(dir, "Instructions/names.txt").readText())
    }

    @Test
    fun `legacy root backups are removed only when identical to a live profile`() {
        val dir = temp.newFolder("p")
        val chapter = project(emptyList(), run = RunChoices.EMPTY)
        File(dir, "general.txt").writeText("dropped known profile")
        File(dir, "names.txt").writeText("same bytes as live profile")
        File(dir, "edited.txt").writeText("user text with the same name as a live profile")
        File(dir, "my profile.txt").writeText("live profile whose name ends in profile")
        File(dir, "other.txt").writeText("not a live profile")
        SceneSplit.write(
            dir,
            chapter,
            liveProfiles = mapOf(
                "names" to "same bytes as live profile".toByteArray(),
                "edited" to "different live profile bytes".toByteArray(),
                "my profile" to "live profile whose name ends in profile".toByteArray(),
            ),
        )
        assertTrue("a known dropped profile root file stays", File(dir, "general.txt").exists())
        assertFalse(File(dir, "names.txt").exists())
        assertFalse(File(dir, "my profile.txt").exists())
        assertTrue("a name-only match with different bytes is kept", File(dir, "edited.txt").exists())
        assertTrue(File(dir, "other.txt").exists())
    }

    @Test
    fun `a differing root file stays when the Instructions backup differs`() {
        val dir = temp.newFolder("p")
        File(dir, "general.txt").writeText("root user or stale file")
        File(dir, "Instructions").mkdirs()
        File(dir, "Instructions/general.txt").writeText("existing backup")
        val chapter = project(
            emptyList(),
            run = RunChoices(instructionsChosen = true, instructionsProfile = "general"),
        )
        SceneSplit.write(dir, chapter, mapOf("general" to "live text".toByteArray()))
        assertEquals("live text", File(dir, "Instructions/general.txt").readText())
        assertTrue("root file differing from the backup is kept", File(dir, "general.txt").exists())
    }

    @Test
    fun `a failed legacy root migration keeps the root backup`() {
        val dir = temp.newFolder("p")
        File(dir, "general.txt").writeText("last good backup")
        // Make Instructions/ a regular file so the copy cannot be written.
        File(dir, "Instructions").writeText("not a directory")
        val chapter = project(
            emptyList(),
            run = RunChoices(instructionsChosen = true, instructionsProfile = "general"),
        )
        SceneSplit.write(dir, chapter, emptyMap())
        assertTrue("root backup survives a failed copy", File(dir, "general.txt").isFile)
        assertEquals("last good backup", File(dir, "general.txt").readText())
    }

    @Test
    fun `restore copies a missing live profile and never overwrites a live one`() {
        val dir = temp.newFolder("p")
        File(dir, "Instructions").mkdirs()
        File(dir, "Instructions/general.txt").writeBytes("\uFEFFKeep honorifics".toByteArray())
        val live = File(temp.root, "Instructions/general.txt")

        assertEquals(SceneSplit.RestoreResult.RESTORED, SceneSplit.restoreProfileBackup(dir, "general", live))
        assertTrue(live.readBytes().contentEquals("\uFEFFKeep honorifics".toByteArray()))

        // An existing live file (edited or not) is the source of truth.
        live.writeText("edited live profile")
        assertEquals(SceneSplit.RestoreResult.LIVE_EXISTS, SceneSplit.restoreProfileBackup(dir, "general", live))
        assertEquals("edited live profile", live.readText())

        assertEquals(
            SceneSplit.RestoreResult.NO_BACKUP,
            SceneSplit.restoreProfileBackup(dir, "missing", File(temp.root, "Instructions/missing.txt")),
        )
        assertFalse(File(temp.root, "Instructions/missing.txt").exists())
    }

    @Test
    fun `a legacy root backup still restores and moves into Instructions on save`() {
        val dir = temp.newFolder("p")
        File(dir, "general.txt").writeText("legacy backup")
        val live = File(temp.root, "Instructions/general.txt")
        assertEquals(SceneSplit.RestoreResult.RESTORED, SceneSplit.restoreProfileBackup(dir, "general", live))
        assertEquals("legacy backup", live.readText())

        val chapter = project(
            emptyList(),
            run = RunChoices(instructionsChosen = true, instructionsProfile = "general"),
        )
        SceneSplit.write(dir, chapter, emptyMap())
        assertEquals("legacy backup", File(dir, "Instructions/general.txt").readText())
        assertFalse(File(dir, "general.txt").exists())
    }

    @Test
    fun `the old combined snapshot is read only for its exact project name`() {
        val dir = temp.newFolder("p")
        File(dir, "Old name profile.txt").writeText("Keep it short.")
        assertNull("another project's snapshot is not read", SceneSplit.readLegacySnapshot(dir, "New name"))
        assertEquals("Keep it short.", SceneSplit.readLegacySnapshot(dir, "Old name"))
        File(dir, "New name profile.txt").writeText("New guidance")
        assertEquals("New guidance", SceneSplit.readLegacySnapshot(dir, "New name"))
    }

    @Test
    fun `own guidance fallback reads only a snapshot named for this project`() {
        val dir = temp.newFolder("p")
        val own = project(
            emptyList(),
            name = "My chapter",
            instructions = "",
            run = RunChoices(instructionsChosen = true),
        )
        SceneSplit.write(dir, own)
        File(dir, "Other profile.txt").writeText("stale guidance")
        assertEquals("", SceneSplit.hydrate(dir, decodeScene(dir)).instructions)
        File(dir, "My chapter profile.txt").writeText("own guidance")
        assertEquals("own guidance", SceneSplit.hydrate(dir, decodeScene(dir)).instructions)
    }

    @Test
    fun `an old snapshot is not read as own guidance when a profile backup is present`() {
        // An own-guidance chapter with a second profile keeps its own primary
        // blank; hydrate must not mistake that profile's backup for own guidance.
        val dir = temp.newFolder("p")
        val own = project(
            emptyList(),
            run = RunChoices(
                instructionsChosen = true,
                instructionsProfile = "",
                instructionsProfile2 = "names",
            ),
        )
        SceneSplit.write(dir, own, mapOf("names" to "katakana".toByteArray()))
        val hydrated = SceneSplit.hydrate(dir, decodeScene(dir))
        assertEquals("", hydrated.instructions)
        assertEquals("katakana", File(dir, "Instructions/names.txt").readText())
    }

    @Test
    fun `a page with no text has no textbox file`() {
        val dir = temp.newFolder("p")
        SceneSplit.write(dir, project(listOf(page("pg-aaaaaaaa", emptyList()))))
        assertTrue(!SceneSplit.textBoxFile(dir, "pg-aaaaaaaa").exists())
    }

    @Test
    fun `profile slots manifest survives project json loss`() {
        val dir = temp.newFolder("p")
        val chapter = project(
            emptyList(),
            run = RunChoices(
                instructionsChosen = false,
                instructionsProfile = "general",
                instructionsProfile2 = "names",
            ),
        )
        SceneSplit.write(
            dir,
            chapter,
            mapOf("general" to "general text".toByteArray(), "names" to "names text".toByteArray()),
        )
        assertEquals(
            SceneSplit.ProfileSlots("general", "names", instructionsChosen = false),
            SceneSplit.readProfileSlots(dir),
        )
        File(dir, "project.json").delete()
        assertEquals("general", SceneSplit.readProfileSlots(dir)?.primary)
        assertEquals("names", SceneSplit.readProfileSlots(dir)?.secondary)

        // A project that no longer names profiles keeps a blank manifest, and a
        // user .txt in Instructions/ is not read as a profile slot (1.552).
        val dir2 = temp.newFolder("q")
        SceneSplit.write(
            dir2,
            chapter,
            mapOf("general" to "general text".toByteArray(), "names" to "names text".toByteArray()),
        )
        SceneSplit.write(dir2, project(emptyList(), run = RunChoices.EMPTY), emptyMap())
        File(dir2, "Instructions/notes.txt").writeText("my own notes")
        assertEquals(
            SceneSplit.ProfileSlots("", "", instructionsChosen = false),
            SceneSplit.readProfileSlots(dir2),
        )
    }

    @Test
    fun `profile slots manifest keeps the auto-select opt-out`() {
        val dir = temp.newFolder("p")
        val chapter = project(
            emptyList(),
            run = RunChoices(
                instructionsProfile = "general",
                instructionsProfile2 = "",
                instructionsChosen = true,
                autoSecondaryDeclined = true,
            ),
        )
        SceneSplit.write(dir, chapter, mapOf("general" to "general text".toByteArray()))
        assertEquals(
            SceneSplit.ProfileSlots(
                primary = "general",
                secondary = "",
                instructionsChosen = true,
                autoSecondaryDeclined = true,
            ),
            SceneSplit.readProfileSlots(dir),
        )
        assertTrue(decodeScene(dir).run.autoSecondaryDeclined)
    }

    @Test
    fun `a user txt in project Instructions is preserved on save`() {
        val dir = temp.newFolder("p")
        val chapter = project(
            emptyList(),
            run = RunChoices(instructionsChosen = true, instructionsProfile = "general"),
        )
        SceneSplit.write(dir, chapter, mapOf("general" to "first".toByteArray()))
        File(dir, "Instructions/notes.txt").writeText("my own notes")
        SceneSplit.write(dir, chapter, mapOf("general" to "second".toByteArray()))
        assertEquals("my own notes", File(dir, "Instructions/notes.txt").readText())
        assertFalse(File(dir, "Instructions/general.txt").exists().not())
    }

    @Test
    fun `oversized and unsafe textbox side files are refused`() {
        val dir = temp.newFolder("p")
        val file = SceneSplit.textBoxFile(dir, "pg-aaaaaaaa")
        file.parentFile?.mkdirs()
        java.io.RandomAccessFile(file, "rw").use { it.setLength(SceneSplit.MAX_TEXTBOX_BYTES + 1L) }
        assertNull(SceneSplit.readTextBoxes(dir, "pg-aaaaaaaa"))
        assertNull(SceneSplit.readTextBoxes(dir, "../outside"))
    }

    @Test
    fun `a textbox file of a deleted page is removed`() {
        val dir = temp.newFolder("p")
        SceneSplit.write(
            dir,
            project(listOf(page("pg-aaaaaaaa", listOf(layer("tx-1", "Gone"))))),
        )
        assertTrue(SceneSplit.textBoxFile(dir, "pg-aaaaaaaa").isFile)
        SceneSplit.write(dir, project(emptyList()))
        assertTrue(!SceneSplit.textBoxFile(dir, "pg-aaaaaaaa").exists())
    }
}
