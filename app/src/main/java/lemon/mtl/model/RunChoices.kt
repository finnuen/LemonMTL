package lemon.mtl.model

import kotlinx.serialization.Serializable

/**
 * The Processing sheet's choices for one project (1.181).
 *
 * Every field is stored as written by the sheet, with an empty string or an
 * empty list meaning "the app default": a project whose sheet was never touched
 * behaves exactly as it did before, and Settings keeps being the place the
 * defaults are chosen. The language and the instructions are the project's own
 * fields (`targetLanguage`, `instructions`), because the project list and the
 * exports already show and use those; [instructionsChosen] is what tells an
 * untouched project - whose `instructions` is empty - apart from one whose
 * guidance the user deliberately cleared.
 */
@Serializable
data class RunChoices(
    /** The stage names ticked in the sheet, in order; see [stagesChosen]. */
    val stages: List<String> = emptyList(),
    /** True once the ticks were chosen; without it an empty list means "all". */
    val stagesChosen: Boolean = false,
    val detectorModel: String = "",
    val ocrModel: String = "",
    val inpaintModel: String = "",
    val maskModel: String = "",
    /** The translator and model this project runs through; "" is Settings. */
    val provider: String = "",
    val model: String = "",
    /** True once the sheet wrote this project's [Project.instructions]. */
    val instructionsChosen: Boolean = false,
    /**
     * The profile this project's guidance lives in, when it has one of its own
     * (1.189): an imported project's guidance is filed as
     * `Instructions/<project name>.txt` so it is a profile like any other
     * instead of an invisible override, and the sheet names it.
     */
    val instructionsProfile: String = "",
) {
    /** The stage ticks as this project will run them; null when never chosen. */
    fun chosenStages(): Set<Stage>? = if (stagesChosen) {
        stages.mapNotNullTo(HashSet()) { name -> Stage.entries.firstOrNull { it.name == name } }
    } else {
        null
    }

    companion object {
        /** The default every fresh project carries. */
        val EMPTY = RunChoices()
    }
}

/**
 * What a run will actually use: the project's choices with the app defaults
 * filled in. Built once per run and read by the pipeline, so the sheet, the
 * downloads and the work itself cannot disagree about a project.
 */
data class EffectiveRun(
    val stages: Set<Stage>,
    val detectorModel: String,
    val ocrModel: String,
    val inpaintModel: String,
    val maskModel: String,
    val provider: String,
    val model: String,
    val targetLanguage: String,
    val instructions: String,
)

/**
 * [project]'s run settings, with [defaults] from Settings for anything the
 * project has not chosen. Pure, so the rule is testable and the view model and
 * the sheet share it.
 *
 * [profileInstructions] is the text of the profile the project's own guidance
 * lives in, when it has one (an imported project, 1.189); the caller resolves
 * the file, so this function stays pure.
 */
fun Project.effectiveRun(
    defaultStages: Set<Stage>,
    defaultDetectorModel: String,
    defaultOcrModel: String,
    defaultInpaintModel: String,
    defaultMaskModel: String,
    defaultProvider: String,
    defaultModel: String,
    defaultInstructions: String,
    profileInstructions: String? = null,
): EffectiveRun {
    val choices = run
    val provider = choices.provider.ifBlank { defaultProvider }
    return EffectiveRun(
        stages = choices.chosenStages() ?: defaultStages,
        detectorModel = choices.detectorModel.ifBlank { defaultDetectorModel },
        ocrModel = choices.ocrModel.ifBlank { defaultOcrModel },
        inpaintModel = choices.inpaintModel.ifBlank { defaultInpaintModel },
        maskModel = choices.maskModel.ifBlank { defaultMaskModel },
        provider = provider,
        model = if (provider == defaultProvider) {
            choices.model.ifBlank { defaultModel }
        } else {
            // Another translator has its own model; "" lets its client pick the
            // default instead of sending this provider's model name.
            choices.model
        },
        targetLanguage = targetLanguage.ifBlank { "English" },
        instructions = profileInstructions
            ?: if (choices.instructionsChosen) instructions else defaultInstructions,
    )
}
