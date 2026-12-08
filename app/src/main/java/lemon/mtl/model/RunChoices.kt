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
    /** True once the sheet wrote this project's [Project.instructions]. */
    val instructionsChosen: Boolean = false,
    /**
     * The profile this project's guidance lives in, when it has one of its own
     * (1.189): an imported project's guidance is filed as
     * `Instructions/<project name>.txt` so it is a profile like any other
     * instead of an invisible override, and the sheet names it.
     */
    val instructionsProfile: String = "",
    /**
     * True once the sheet's Source language or Target language row was used
     * (1.199). Every scene written before that carries the data-class defaults
     * (`Japanese` / `English`) that the old pipeline never read, so without this
     * flag a public 1.163 project would be pinned to them instead of following
     * Settings as it always did.
     */
    val languagesChosen: Boolean = false,
) {
    /** The stage ticks as this project will run them; null when never chosen. */
    fun chosenStages(): Set<Stage>? = if (stagesChosen) {
        stages.mapNotNullTo(HashSet()) { name -> Stage.entries.firstOrNull { it.name == name } }
    } else {
        null
    }

    /**
     * Where this project's guidance comes from (1.194), given whether the
     * profile it names still exists.
     *
     * A profile that resolves is the truth, even when the scene carries a copy
     * of its text. A reference nobody can resolve means the file was deleted,
     * and the chapter follows Settings again rather than keeping a copy of
     * guidance the user removed - which is also what its label says. Text the
     * user typed and no profile holds is the chapter's own.
     */
    fun guidanceSource(profileKnown: Boolean): GuidanceSource = when {
        profileKnown -> GuidanceSource.PROFILE
        instructionsProfile.isNotBlank() -> GuidanceSource.SETTINGS
        instructionsChosen -> GuidanceSource.OWN
        else -> GuidanceSource.SETTINGS
    }

    companion object {
        /** The default every fresh project carries. */
        val EMPTY = RunChoices()
    }
}

/**
 * Where a project's translation guidance comes from (1.194).
 *
 * The label in the sheet and the text the run sends are both derived from this,
 * so a deleted profile cannot leave the sheet naming one profile while the run
 * uses another.
 */
enum class GuidanceSource {
    /** The profile named by [RunChoices.instructionsProfile]. */
    PROFILE,

    /** Text the user typed into the sheet; no profile holds it. */
    OWN,

    /** Settings' active profile: the project has no guidance of its own. */
    SETTINGS,
}

/**
 * The two values `Project` carried before the run sheet could choose a
 * language (1.164-1.192). They were data-class defaults the old pipeline
 * ignored, so a scene that still holds one of them, with [RunChoices
 * .languagesChosen] false, has no choice in it (1.199).
 */
const val LEGACY_SOURCE_LANGUAGE = "Japanese"
const val LEGACY_TARGET_LANGUAGE = "English"

/**
 * The language pair this project runs with.
 *
 * A scene the user chose a language for keeps both fields. A scene written
 * before the sheet could choose one - no marker, and a value that is still the
 * legacy default - follows Settings, exactly as it did on 1.163. A value that
 * differs from the legacy default can only have been set by hand, so it is
 * kept even without the marker: this is the migration, and it needs no write
 * (1.199).
 */
fun Project.languages(defaultSource: String, defaultTarget: String): Pair<String, String> {
    val chosen = run.languagesChosen
    val source = when {
        chosen -> sourceLanguage.ifBlank { defaultSource }
        sourceLanguage.isNotBlank() && sourceLanguage != LEGACY_SOURCE_LANGUAGE -> sourceLanguage
        else -> defaultSource
    }
    val target = when {
        chosen -> targetLanguage.ifBlank { defaultTarget }
        targetLanguage.isNotBlank() && targetLanguage != LEGACY_TARGET_LANGUAGE -> targetLanguage
        else -> defaultTarget
    }
    return source to target
}

/**
 * What a run will actually use: the project's choices with the app defaults
 * filled in. Built once per run and read by the pipeline, so the sheet, the
 * downloads and the work itself cannot disagree about a project.
 *
 * The translator is not here: it is one choice for the whole app, held in
 * Settings, so every chapter runs through the service picked last (1.192).
 */
data class EffectiveRun(
    val stages: Set<Stage>,
    val detectorModel: String,
    val ocrModel: String,
    val inpaintModel: String,
    val maskModel: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val instructions: String,
    /** Which of the three guidance rules produced [instructions] (1.194). */
    val guidanceSource: GuidanceSource,
)

/**
 * [project]'s run settings, with [defaults] from Settings for anything the
 * project has not chosen. Pure, so the rule is testable and the view model and
 * the sheet share it.
 *
 * The language pair is the chapter's once the sheet chose it; a project that
 * never did follows Settings (see [languages], and 1.199 for the legacy
 * defaults).
 *
 * [profileInstructions] is the text of the profile the project's own guidance
 * lives in, when it has one and the file is still there (1.189); the caller
 * resolves the file, so this function stays pure. A null here for a project
 * that names a profile means the profile is gone: the chapter follows Settings
 * (1.194) instead of using the copy its scene kept.
 */
fun Project.effectiveRun(
    defaultStages: Set<Stage>,
    defaultDetectorModel: String,
    defaultOcrModel: String,
    defaultInpaintModel: String,
    defaultMaskModel: String,
    defaultSourceLanguage: String,
    defaultTargetLanguage: String,
    defaultInstructions: String,
    profileInstructions: String? = null,
): EffectiveRun {
    val choices = run
    val source = choices.guidanceSource(profileKnown = profileInstructions != null)
    val (sourceLanguage, targetLanguage) =
        languages(defaultSourceLanguage, defaultTargetLanguage)
    return EffectiveRun(
        stages = choices.chosenStages() ?: defaultStages,
        detectorModel = choices.detectorModel.ifBlank { defaultDetectorModel },
        ocrModel = choices.ocrModel.ifBlank { defaultOcrModel },
        inpaintModel = choices.inpaintModel.ifBlank { defaultInpaintModel },
        maskModel = choices.maskModel.ifBlank { defaultMaskModel },
        sourceLanguage = sourceLanguage,
        targetLanguage = targetLanguage,
        instructions = when (source) {
            GuidanceSource.PROFILE -> profileInstructions ?: ""
            GuidanceSource.OWN -> instructions
            GuidanceSource.SETTINGS -> defaultInstructions
        },
        guidanceSource = source,
    )
}
