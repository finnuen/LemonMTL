package lemon.mtl.model

import kotlinx.serialization.Serializable
import lemon.mtl.domain.combineGuidance

/**
 * What one project keeps of its own run setup: its stage ticks, its run scope,
 * its ticked pages, its language pair and its translation guidance.
 *
 * The stage ticks, the scope and the ticked pages are **local only**: they are
 * saved with the project on this phone but never written into a project
 * archive, so an export carries only the pair and the guidance. A chapter that
 * never touched the ticks starts with every stage, and a new chapter starts on
 * *Current page* with nothing ticked. The stage models are the app's, held in
 * Settings (1.210), and the provider is app-wide too; none of them is part of
 * an export.
 */
@Serializable
data class RunChoices(
    /** The stage names ticked for this project; see [stagesChosen]. */
    val stages: List<String> = emptyList(),
    /** True once the ticks were chosen; without it an empty list means "all". */
    val stagesChosen: Boolean = false,
    /** The run scope saved with this project; see [scopeOrDefault]. */
    val scope: String = Scope.PAGE.name,
    /** Page ids ticked in the pages drawer, saved with the project (1.221). */
    val selectedPages: List<String> = emptyList(),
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
     * A second profile this project adds to the first, when it wants one (1.329).
     * The two are never merged on disk: their texts are joined when a run, a
     * `.csv` export or a project zip needs one string, and the separator lives
     * in `domain/combineGuidance`.
     */
    val instructionsProfile2: String = "",
    /**
     * True after the user cleared or deleted the secondary profile, so the
     * automatic secondary-profile setting does not fill it again (1.579).
     */
    val autoSecondaryDeclined: Boolean = false,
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
    fun chosenStages(): Set<Stage>? {
        if (!stagesChosen) return null
        val known = stages.mapNotNullTo(HashSet()) { name ->
            Stage.entries.firstOrNull { it.name == name }
        }
        // A non-empty list with no name this build knows is a scene from a
        // renamed stage, not a deliberate clear: follow the defaults instead of
        // showing no stages at all. An empty list is a real clear.
        return if (known.isEmpty() && stages.isNotEmpty()) null else known
    }

    /** The saved scope, or *Current page* for a new or unreadable one. */
    fun scopeOrDefault(): Scope =
        Scope.entries.firstOrNull { it.name == scope } ?: Scope.PAGE

    /**
     * Where this project's guidance comes from (1.194), given whether the
     * profile it names still exists.
     *
     * A profile that resolves is the truth, even when the scene carries a copy
     * of its text. A reference nobody can resolve means the file is gone: the
     * project runs without a primary profile ([GuidanceSource.NONE]) rather
     * than pulling Settings' active profile (1.573). Missing named profile
     * files are restored from the project's own backup copies into
     * `Instructions/` before this is asked (1.540), so a restored profile
     * resolves as a live [PROFILE]. Text the user typed and no profile holds
     * is the chapter's own; a blank own text is an explicit `None`. A scene
     * that never chose guidance is a legacy follow-Settings project until the
     * one-time migration pins it (1.573).
     */
    fun guidanceSource(profileKnown: Boolean): GuidanceSource = when {
        profileKnown -> GuidanceSource.PROFILE
        instructionsProfile.isNotBlank() -> GuidanceSource.NONE
        instructionsChosen -> GuidanceSource.OWN
        else -> GuidanceSource.SETTINGS
    }

    /**
     * The choices after [names] are deleted (1.336): each slot is cleared only
     * when it names one of them, so deleting the primary leaves the second in
     * place, and vice versa. A deleted primary becomes an explicit `None`
     * ([instructionsChosen] true with a blank profile) rather than following
     * Settings; the caller clears the scene's cached text too. A deleted second
     * leaves the primary's marker and text alone.
     */
    fun withoutProfiles(names: Set<String>): RunChoices {
        if (names.isEmpty()) return this
        val primaryGone = instructionsProfile in names
        val secondaryGone = instructionsProfile2 in names
        return copy(
            instructionsProfile = if (primaryGone) "" else instructionsProfile,
            instructionsProfile2 = if (secondaryGone) "" else instructionsProfile2,
            autoSecondaryDeclined = autoSecondaryDeclined || secondaryGone,
            instructionsChosen = if (primaryGone) true else instructionsChosen,
        )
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

    /** No primary guidance: an explicit `None` or a deleted profile file. */
    NONE,

    /** Legacy: Settings' active profile until the one-time pin (1.573). */
    SETTINGS,
}

/**
 * The project after profile files in [names] are gone (1.573): a deleted
 * primary clears both the reference and the scene's cached text, becoming an
 * explicit `None`, while a deleted second only empties its slot.
 */
fun Project.withoutProfiles(names: Set<String>): Project {
    if (names.isEmpty()) return this
    val primaryGone = run.instructionsProfile in names
    return copy(
        instructions = if (primaryGone) "" else instructions,
        run = run.withoutProfiles(names),
    )
}

/**
 * One-time pin for a project that never stored a guidance choice (the old
 * follow-Settings rule, 1.573). A project that already chose a profile, own
 * text, or `None` is left alone.
 */
fun Project.pinLegacyProfile(profile: String): Project {
    if (run.instructionsProfile.isNotBlank() || run.instructionsChosen) return this
    return copy(
        // The old inline text was never used while following Settings; clear it
        // so a pinned `None` cannot read it as own guidance.
        instructions = "",
        run = run.copy(
            instructionsProfile = profile,
            instructionsChosen = true,
        ),
    )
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
fun resolveLanguages(
    chosen: Boolean,
    sourceLanguage: String,
    targetLanguage: String,
    defaultSource: String,
    defaultTarget: String,
): Pair<String, String> {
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

fun Project.languages(defaultSource: String, defaultTarget: String): Pair<String, String> =
    resolveLanguages(run.languagesChosen, sourceLanguage, targetLanguage, defaultSource, defaultTarget)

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
    /** The primary and the second profile's text, joined for the request (1.329). */
    val instructions: String,
    /** The primary text as its source holds it, before any join (1.329). */
    val primaryInstructions: String,
    /** The second profile's text; blank when the chapter uses one (1.329). */
    val secondaryInstructions: String,
    /** Which guidance rule produced [primaryInstructions] (1.194). */
    val guidanceSource: GuidanceSource,
)

/**
 * [project]'s run settings: its stage ticks, its language pair and its
 * guidance, with the app's models from Settings. Pure, so the rule is testable
 * and the view model and the sheet share it.
 *
 * The language pair is the chapter's once the sheet chose it; a project that
 * never did follows Settings (see [languages], and 1.199 for the legacy
 * defaults). The stage ticks are the chapter's once the sheet touched them
 * (1.212); an untouched chapter starts from [defaultStages]. The four stage
 * models are always the `default*Model` values (1.210): they are one choice for
 * the app, not a chapter's.
 *
 * [profileInstructions] is the text of the profile the project's own guidance
 * lives in, when it has one and the file is still there (1.189); the caller
 * resolves the file (restoring a missing profile from the project's backup
 * first, 1.540), so this function stays pure. A null here for a project that
 * names a profile means the profile is gone: the primary is `None` (1.573)
 * instead of using the copy its scene kept or pulling Settings' profile.
 *
 * [secondProfileInstructions] is the second profile's text, when one is named
 * and its file is there (1.329). The two texts are joined with the rule in
 * `combineGuidance`; the sheet gets them apart so each field can edit its own
 * profile. A missing second profile contributes nothing and leaves the primary
 * (or Settings) alone.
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
    secondProfileInstructions: String? = null,
): EffectiveRun {
    val source = run.guidanceSource(profileKnown = profileInstructions != null)
    val (sourceLanguage, targetLanguage) =
        languages(defaultSourceLanguage, defaultTargetLanguage)
    val primaryInstructions = when (source) {
        GuidanceSource.PROFILE -> profileInstructions ?: ""
        GuidanceSource.OWN -> instructions
        GuidanceSource.NONE -> ""
        GuidanceSource.SETTINGS -> defaultInstructions
    }
    val secondaryInstructions = secondProfileInstructions.orEmpty()
    return EffectiveRun(
        // A chapter that never ticked a stage follows the app default; once it
        // did, its own set wins, empty included (1.212).
        stages = run.chosenStages() ?: defaultStages,
        detectorModel = defaultDetectorModel,
        ocrModel = defaultOcrModel,
        inpaintModel = defaultInpaintModel,
        maskModel = defaultMaskModel,
        sourceLanguage = sourceLanguage,
        targetLanguage = targetLanguage,
        instructions = combineGuidance(primaryInstructions, secondaryInstructions),
        primaryInstructions = primaryInstructions,
        secondaryInstructions = secondaryInstructions,
        guidanceSource = source,
    )
}
