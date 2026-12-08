package lemon.mtl.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Processing sheet's rule (1.181): what a project chose wins, and anything
 * it left alone comes from Settings - so a project that never opened the sheet
 * runs exactly as it did before, while another chapter can translate into a
 * different language on a different model.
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
    fun `a cleared stage list is a choice, not a default`() {
        val none = project(run = RunChoices(stages = emptyList(), stagesChosen = true))
        assertTrue(resolve(none).stages.isEmpty())
        val onlyOne = project(run = RunChoices(stages = listOf("INPAINTING"), stagesChosen = true))
        assertEquals(setOf(Stage.INPAINTING), resolve(onlyOne).stages)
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
    fun `a profile that is gone falls back to Settings`() {
        // The file was deleted (or the reference outlived it): the chapter
        // follows Settings again instead of running on the scene's copy of
        // guidance the user removed (1.194).
        val stale = project(
            run = RunChoices(instructionsChosen = true, instructionsProfile = "chapter 1"),
            instructions = "copy of a deleted profile",
        )
        val run = resolve(stale)
        assertEquals("global guidance", run.instructions)
        assertEquals(GuidanceSource.SETTINGS, run.guidanceSource)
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
    fun `stage models are the project's when set`() {
        val run = resolve(
            project(
                run = RunChoices(
                    detectorModel = "yolo12x",
                    ocrModel = "paddle-medium",
                    inpaintModel = "lama",
                    maskModel = "comic-mask",
                ),
            ),
        )
        assertEquals("yolo12x", run.detectorModel)
        assertEquals("paddle-medium", run.ocrModel)
        assertEquals("lama", run.inpaintModel)
        assertEquals("comic-mask", run.maskModel)
    }
}
