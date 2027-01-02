package lemon.mtl.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Processing sheet's rule (1.210/1.212): a project keeps its stage ticks,
 * its language pair and its guidance; the stage models are the app's Settings,
 * shared by every chapter.
 */
class RunChoicesTest {

    private val defaults = setOf(Stage.DETECTION, Stage.MASKING, Stage.INPAINTING, Stage.OCR, Stage.TRANSLATION)

    private fun project(
        language: String = "English",
        source: String = "",
        instructions: String = "",
        run: RunChoices = RunChoices.EMPTY,
    ) = Project(
        id = "p",
        name = "chapter",
        createdAt = 1,
        sourceLanguage = source,
        targetLanguage = language,
        instructions = instructions,
        run = run,
    )

    private fun resolve(
        project: Project,
        defaultSource: String = "Japanese",
        defaultTarget: String = "English",
    ) = project.effectiveRun(
        defaultStages = defaults,
        defaultDetectorModel = "yolo12n",
        defaultOcrModel = "charspot-nano",
        defaultInpaintModel = "hayai-nano",
        defaultMaskModel = "",
        defaultSourceLanguage = defaultSource,
        defaultTargetLanguage = defaultTarget,
        defaultInstructions = "global guidance",
    )

    @Test
    fun `an untouched project runs on the defaults`() {
        val run = resolve(project())
        assertEquals(defaults, run.stages)
        assertEquals("yolo12n", run.detectorModel)
        // The pair: the source follows Settings until the chapter names one,
        // the target is the chapter's (set at create).
        assertEquals("Japanese", run.sourceLanguage)
        assertEquals("English", run.targetLanguage)
        assertEquals("global guidance", run.instructions)
    }

    @Test
    fun `cleared instructions stay cleared`() {
        val cleared = project(run = RunChoices(instructionsChosen = true))
        assertEquals("", resolve(cleared).instructions)
        val written = project(instructions = "keep it short")
        assertEquals("keep it short", resolve(written.copy(run = RunChoices(instructionsChosen = true))).instructions)
    }

    @Test
    fun `the language is the project's own`() {
        assertEquals("French", resolve(project(language = "French")).targetLanguage)
    }

    @Test
    fun `a profile of its own beats the stored text`() {
        // An imported chapter's guidance lives in a profile (1.189); the file's
        // text is what runs, and the scene's copy is only a cache.
        val imported = project(
            run = RunChoices(instructionsChosen = true, instructionsProfile = "chapter 1"),
            instructions = "stale copy",
        )
        val run = imported.effectiveRun(
            defaultStages = defaults,
            defaultDetectorModel = "yolo12n",
            defaultOcrModel = "charspot-nano",
            defaultInpaintModel = "hayai-nano",
            defaultMaskModel = "",
            defaultSourceLanguage = "Japanese",
            defaultTargetLanguage = "English",
            defaultInstructions = "global guidance",
            profileInstructions = "from the profile",
        )
        assertEquals("from the profile", run.instructions)
        assertEquals(GuidanceSource.PROFILE, run.guidanceSource)
    }

    @Test
    fun `a profile that is gone becomes None`() {
        // The file was deleted (or the reference outlived it): the primary is
        // None rather than pulling Settings' active profile (1.573). A literal
        // backup file is restored into Instructions/ before effectiveRun is
        // asked (1.540).
        val stale = project(
            run = RunChoices(instructionsChosen = true, instructionsProfile = "chapter 1"),
            instructions = "stale copy",
        )
        val run = resolve(stale)
        assertEquals("", run.instructions)
        assertEquals("", run.primaryInstructions)
        assertEquals(GuidanceSource.NONE, run.guidanceSource)
    }

    @Test
    fun `a missing secondary keeps the primary only`() {
        val chapter = project(
            run = RunChoices(
                instructionsChosen = true,
                instructionsProfile = "general",
                instructionsProfile2 = "names",
            ),
        )
        val run = chapter.effectiveRun(
            defaultStages = defaults,
            defaultDetectorModel = "yolo12n",
            defaultOcrModel = "charspot-nano",
            defaultInpaintModel = "hayai-nano",
            defaultMaskModel = "",
            defaultSourceLanguage = "Japanese",
            defaultTargetLanguage = "English",
            defaultInstructions = "global guidance",
            profileInstructions = "keep honorifics",
            secondProfileInstructions = null,
        )
        assertEquals("keep honorifics", run.instructions)
        assertEquals(GuidanceSource.PROFILE, run.guidanceSource)
    }

    @Test
    fun `a missing primary keeps the live secondary without pulling Settings`() {
        // A missing primary is None; a live second profile still joins after it
        // (1.573), never Settings' active profile.
        val chapter = project(
            run = RunChoices(
                instructionsChosen = true,
                instructionsProfile = "general",
                instructionsProfile2 = "names",
            ),
        )
        val run = chapter.effectiveRun(
            defaultStages = defaults,
            defaultDetectorModel = "yolo12n",
            defaultOcrModel = "charspot-nano",
            defaultInpaintModel = "hayai-nano",
            defaultMaskModel = "",
            defaultSourceLanguage = "Japanese",
            defaultTargetLanguage = "English",
            defaultInstructions = "global guidance",
            profileInstructions = null,
            secondProfileInstructions = "katakana = the name",
        )
        assertEquals("katakana = the name", run.instructions)
        assertEquals("", run.primaryInstructions)
        assertEquals(GuidanceSource.NONE, run.guidanceSource)
    }

    @Test
    fun `a legacy follow-Settings project is pinned once`() {
        val legacy = project(instructions = "stale")
        val pinned = legacy.pinLegacyProfile("general")
        assertEquals("general", pinned.run.instructionsProfile)
        assertEquals(true, pinned.run.instructionsChosen)
        assertEquals("", pinned.instructions)
        val none = legacy.pinLegacyProfile("")
        assertEquals("", none.run.instructionsProfile)
        assertEquals(true, none.run.instructionsChosen)
        assertEquals(GuidanceSource.OWN, none.run.guidanceSource(profileKnown = false))
        assertEquals("", resolve(none).instructions)
        // A project that already chose a profile or None is left alone.
        assertEquals(pinned, pinned.pinLegacyProfile("other"))
        assertEquals(none, none.pinLegacyProfile("other"))
    }

    @Test
    fun `deleting the primary profile clears its cached text and keeps the second`() {
        val chapter = project(
            instructions = "cached profile text",
            run = RunChoices(
                instructionsChosen = true,
                instructionsProfile = "general",
                instructionsProfile2 = "names",
            ),
        )
        val after = chapter.withoutProfiles(setOf("general"))
        assertEquals("", after.instructions)
        assertEquals("", after.run.instructionsProfile)
        assertEquals("names", after.run.instructionsProfile2)
        assertEquals(true, after.run.instructionsChosen)
        assertEquals(GuidanceSource.OWN, after.run.guidanceSource(profileKnown = false))
        assertEquals("", resolve(after).primaryInstructions)
    }

    @Test
    fun `text no profile holds is the project's own`() {
        val own = project(
            run = RunChoices(instructionsChosen = true),
            instructions = "keep the honorifics",
        )
        val run = resolve(own)
        assertEquals("keep the honorifics", run.instructions)
        assertEquals(GuidanceSource.OWN, run.guidanceSource)
    }

    @Test
    fun `the source language is the chapter's when it names one`() {
        assertEquals("Japanese", resolve(project()).sourceLanguage)
        assertEquals("Korean", resolve(project(source = "Korean")).sourceLanguage)
    }

    @Test
    fun `a scene from before the language sheet follows Settings`() {
        // 1.163 wrote "English"/"Japanese" into every project and the pipeline
        // never read them, so an untouched scene has no choice in it (1.199).
        val old = project(language = "English", source = "Japanese")
        val run = resolve(old, defaultSource = "Korean", defaultTarget = "French")
        assertEquals("Korean", run.sourceLanguage)
        assertEquals("French", run.targetLanguage)
    }

    @Test
    fun `a language the sheet chose survives Settings`() {
        val chosen = project(
            language = "English",
            source = "Japanese",
            run = RunChoices(languagesChosen = true),
        )
        val run = resolve(chosen, defaultSource = "Korean", defaultTarget = "French")
        assertEquals("Japanese", run.sourceLanguage)
        assertEquals("English", run.targetLanguage)
    }

    @Test
    fun `an unmarked language that is not the old default is kept`() {
        // A scene from the unpublished window may carry a language picked in the
        // sheet before the marker existed; a non-default value can only be one.
        val picked = project(language = "French", source = "Korean")
        val run = resolve(picked, defaultSource = "Japanese", defaultTarget = "English")
        assertEquals("Korean", run.sourceLanguage)
        assertEquals("French", run.targetLanguage)
    }

    @Test
    fun `archived and trashed entries resolve language like a project`() {
        assertEquals(
            "French",
            resolveLanguages(true, "Japanese", "French", "Korean", "German").second,
        )
        assertEquals(
            "German",
            resolveLanguages(false, "Japanese", "English", "Korean", "German").second,
        )
    }

    @Test
    fun `stage models come from Settings`() {
        val run = resolve(project(language = "French"))
        assertEquals("yolo12n", run.detectorModel)
        assertEquals("charspot-nano", run.ocrModel)
        assertEquals("hayai-nano", run.inpaintModel)
        assertEquals("", run.maskModel)
    }

    @Test
    fun `a project keeps its own stage ticks`() {
        val chosen = project(
            run = RunChoices(
                stages = listOf(Stage.INPAINTING.name, Stage.TRANSLATION.name),
                stagesChosen = true,
            ),
        )
        assertEquals(
            setOf(Stage.INPAINTING, Stage.TRANSLATION),
            resolve(chosen).stages,
        )
    }

    @Test
    fun `clearing every stage is a choice, not the default`() {
        val cleared = project(run = RunChoices(stagesChosen = true))
        assertEquals(emptySet<Stage>(), resolve(cleared).stages)
    }

    @Test
    fun `a new project starts on Current page`() {
        assertEquals(Scope.PAGE, RunChoices.EMPTY.scopeOrDefault())
    }

    @Test
    fun `a saved scope is read back`() {
        val chosen = RunChoices(scope = Scope.SELECTED_PAGES.name)
        assertEquals(Scope.SELECTED_PAGES, chosen.scopeOrDefault())
    }

    @Test
    fun `ticked pages are kept in the project run`() {
        val chosen = RunChoices(selectedPages = listOf("p1", "p2"))
        assertEquals(listOf("p1", "p2"), chosen.selectedPages)
        assertEquals(emptyList<String>(), RunChoices.EMPTY.selectedPages)
    }

    @Test
    fun `an unknown scope falls back to Current page`() {
        assertEquals(Scope.PAGE, RunChoices(scope = "REMOVED_SCOPE").scopeOrDefault())
    }

    @Test
    fun `a scene from 1_209 keeps its own stage ticks`() {
        // The per-project ticks were in the scene from 1.181 to 1.209, then
        // removed for 1.210 and 1.211. They are read again, and the old model
        // keys are ignored (1.212/1.213).
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString(
            RunChoices.serializer(),
            """{"stages":["OCR","TRANSLATION"],"stagesChosen":true,"ocrModel":"old"}""",
        )
        assertEquals(setOf(Stage.OCR, Stage.TRANSLATION), decoded.chosenStages())
    }

    @Test
    fun `a second profile is joined after the first`() {
        // Two profiles are names, not a merged file (1.329): each is read and
        // the send gets the primary, a rule, then the second.
        val chapter = project(
            run = RunChoices(
                instructionsChosen = true,
                instructionsProfile = "general",
                instructionsProfile2 = "names",
            ),
            instructions = "stale copy",
        )
        val run = chapter.effectiveRun(
            defaultStages = defaults,
            defaultDetectorModel = "yolo12n",
            defaultOcrModel = "charspot-nano",
            defaultInpaintModel = "hayai-nano",
            defaultMaskModel = "",
            defaultSourceLanguage = "Japanese",
            defaultTargetLanguage = "English",
            defaultInstructions = "global guidance",
            profileInstructions = "keep honorifics",
            secondProfileInstructions = "katakana = the name",
        )
        assertEquals("keep honorifics\n\n---\n\nkatakana = the name", run.instructions)
        assertEquals("keep honorifics", run.primaryInstructions)
        assertEquals("katakana = the name", run.secondaryInstructions)
        assertEquals(GuidanceSource.PROFILE, run.guidanceSource)
    }

    @Test
    fun `a missing second profile leaves the first alone`() {
        val chapter = project(
            run = RunChoices(instructionsProfile = "general", instructionsProfile2 = "gone"),
        )
        val run = chapter.effectiveRun(
            defaultStages = defaults,
            defaultDetectorModel = "yolo12n",
            defaultOcrModel = "charspot-nano",
            defaultInpaintModel = "hayai-nano",
            defaultMaskModel = "",
            defaultSourceLanguage = "Japanese",
            defaultTargetLanguage = "English",
            defaultInstructions = "global guidance",
            profileInstructions = "keep honorifics",
            secondProfileInstructions = null,
        )
        assertEquals("keep honorifics", run.instructions)
        assertEquals("", run.secondaryInstructions)
    }

    @Test
    fun `deleting the primary profile keeps the second`() {
        val run = RunChoices(
            instructionsProfile = "general",
            instructionsProfile2 = "names",
            instructionsChosen = true,
        )
        val after = run.withoutProfiles(setOf("general"))
        assertEquals("", after.instructionsProfile)
        assertEquals("names", after.instructionsProfile2)
        assertEquals(true, after.instructionsChosen)
    }

    @Test
    fun `deleting the second profile leaves the primary alone`() {
        val run = RunChoices(
            instructionsProfile = "general",
            instructionsProfile2 = "names",
            instructionsChosen = true,
        )
        val after = run.withoutProfiles(setOf("names"))
        assertEquals("general", after.instructionsProfile)
        assertEquals("", after.instructionsProfile2)
        assertEquals(true, after.instructionsChosen)
        assertTrue("a deleted second profile opts out of auto-select", after.autoSecondaryDeclined)
    }

    @Test
    fun `deleting the primary profile does not opt out of auto-select`() {
        val run = RunChoices(
            instructionsProfile = "general",
            instructionsProfile2 = "names",
            instructionsChosen = true,
        )
        val after = run.withoutProfiles(setOf("general"))
        assertEquals("names", after.instructionsProfile2)
        assertFalse(after.autoSecondaryDeclined)
    }

    @Test
    fun `deleting an unrelated profile changes nothing`() {
        val run = RunChoices(instructionsProfile = "general", instructionsProfile2 = "names")
        assertEquals(run, run.withoutProfiles(setOf("other")))
    }

    @Test
    fun `deleting both profiles clears both slots`() {
        val run = RunChoices(
            instructionsProfile = "general",
            instructionsProfile2 = "names",
            instructionsChosen = true,
        )
        val after = run.withoutProfiles(setOf("general", "names"))
        assertEquals("", after.instructionsProfile)
        assertEquals("", after.instructionsProfile2)
        assertEquals(true, after.instructionsChosen)
    }

    @Test
    fun `an unknown stage name falls back to the defaults`() {
        // A stage renamed or removed between builds must not empty the run.
        val stale = project(
            run = RunChoices(stages = listOf("REMOVED_STAGE"), stagesChosen = true),
        )
        assertEquals(defaults, resolve(stale).stages)
    }
}
