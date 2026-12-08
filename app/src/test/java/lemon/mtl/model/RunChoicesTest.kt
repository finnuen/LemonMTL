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
        instructions: String = "",
        run: RunChoices = RunChoices.EMPTY,
    ) = Project(
        id = "p",
        name = "chapter",
        createdAt = 1,
        targetLanguage = language,
        instructions = instructions,
        run = run,
    )

    private fun resolve(project: Project) = project.effectiveRun(
        defaultStages = defaults,
        defaultDetectorModel = "yolo12n",
        defaultOcrModel = "charspot-nano",
        defaultInpaintModel = "hayai-nano",
        defaultMaskModel = "",
        defaultProvider = "gemini",
        defaultModel = "gemini-flash",
        defaultInstructions = "global guidance",
    )

    @Test
    fun `an untouched project runs on the defaults`() {
        val run = resolve(project())
        assertEquals(defaults, run.stages)
        assertEquals("yolo12n", run.detectorModel)
        assertEquals("gemini", run.provider)
        assertEquals("gemini-flash", run.model)
        // Its own language (set at create), the default guidance (it has none).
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
            defaultProvider = "gemini",
            defaultModel = "gemini-flash",
            defaultInstructions = "global guidance",
            profileInstructions = "from the profile",
        )
        assertEquals("from the profile", run.instructions)
    }

    @Test
    fun `another translator keeps its own model`() {
        val run = resolve(project(run = RunChoices(provider = "deepseek", model = "")))
        assertEquals("deepseek", run.provider)
        // Empty lets that client pick its default instead of sending Gemini's.
        assertEquals("", run.model)
        val chosen = resolve(project(run = RunChoices(provider = "deepseek", model = "deepseek-chat")))
        assertEquals("deepseek-chat", chosen.model)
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
