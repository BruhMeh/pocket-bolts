package com.brumeh.pocketbolts.systems

import android.content.SharedPreferences
import com.brumeh.pocketbolts.emulators.RETROARCH
import com.brumeh.pocketbolts.emulators.Standalone
import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.Core
import com.brumeh.pocketbolts.retroarch.GameSystem
import com.brumeh.pocketbolts.retroarch.Tier

/** Where the user's picks are kept: the app's "setup" preferences, a map in tests. */
interface PickStore {
    fun get(key: String): String?
    fun set(key: String, value: String?)
}

/** This device's picks: the chip's power from its SoC, the user's values from the setup preferences. */
fun android.content.Context.picks(installed: (Standalone) -> Boolean = { false }) =
    Picks(
        com.brumeh.pocketbolts.device.DeviceTier.current(), getSharedPreferences("setup", 0).pickStore(),
        achievements = getSharedPreferences("achievements", 0).getString("user", null) != null,
        installed = installed,
    )

fun SharedPreferences.pickStore() = object : PickStore {
    override fun get(key: String) = getString(key, null)
    override fun set(key: String, value: String?) = edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
}

/**
 * What each system is set up with: our curation for the device power in use, and on top only what
 * the user changed. A value equal to our pick is never stored, so an untouched system follows our
 * curation when a new version changes it. [chip] is the chip's own power; [installed] tells which
 * standalone emulators are on the device (one installed by the user counts as their pick).
 */
class Picks(
    val chip: Tier,
    private val store: PickStore,
    /** Signed in to RetroAchievements: our core avoids the ones it does not support. */
    val achievements: Boolean = false,
    private val installed: (Standalone) -> Boolean = { false },
) {
    /** The power the user chose, null while it is the chip's. */
    val chosen: Tier? get() = store.get(POWER)?.let { runCatching { Tier.valueOf(it) }.getOrNull() }?.takeIf { it != chip }

    /** The power whose curation and tuning apply. */
    val power: Tier get() = chosen ?: chip

    fun choosePower(t: Tier) = store.set(POWER, t.name.takeIf { t != chip })

    /** Systems only standalone emulators run, that one of them runs at the chip's or the chosen power. */
    fun standaloneOnly(): List<String> = Standalone.systems.filter { s -> Catalog.systems.none { it.id == s } && emulators(s).isNotEmpty() }

    /** Systems only standalones run that no emulator runs at either power. */
    fun tooHeavy(): List<String> = Standalone.systems.filter { s -> Catalog.systems.none { it.id == s } && emulators(s).isEmpty() }

    /**
     * The standalones offered for [system], ours first: offered at the higher of the two powers, so
     * choosing a lower one takes nothing away.
     */
    fun emulators(system: String): List<Standalone> {
        val all = Standalone.forSystem(system, maxOf(chip, power).standalone)
        val ours = ourEmulator(system)
        return all.sortedByDescending { it.name == ours }
    }

    /**
     * Our emulator for [system]: the main standalone at the power in use, else RetroArch. A system no
     * emulator runs at that power (a lower power chosen) keeps the chip's main standalone.
     */
    fun ourEmulator(system: String): String {
        val atPower = Standalone.mainFor(system, power.standalone)
        val atChip = if (Standalone.forSystem(system, power.standalone).isEmpty()) Standalone.mainFor(system, chip.standalone) else null
        return (atPower ?: atChip)?.name ?: RETROARCH
    }

    /**
     * An installed standalone that is not our pick: the user's own choice, unless they picked
     * something. Not the one that was our pick when this device was last set up: this app installed
     * it, so it says nothing about the user (a new version that moves the pick reaches them).
     */
    private fun kept(system: String): String? {
        val ours = ourEmulator(system)
        return emulators(system).firstOrNull(installed)?.name?.takeIf { it != ours && it != formerOurs(system) }
    }

    /** Our emulator for [system] in the curation kept at the last setup (see [curation]), if any. */
    private fun formerOurs(system: String): String? =
        store.get(CURATION)?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
            ?.get(system)?.substringBefore('|')

    /**
     * Before a new curation is kept: where our pick moved off a standalone still installed (this app
     * installed it as ours), ours is stored, so it holds over that app once [formerOurs] is the new
     * curation. A system the user set stays as it is.
     */
    fun holdOverFormerPicks() {
        for (s in systems()) {
            val was = formerOurs(s) ?: continue
            if (store.get(EMULATOR + s) != null || was == RETROARCH || was == ourEmulator(s)) continue
            val app = runCatching { Standalone.valueOf(was) }.getOrNull() ?: continue
            if (installed(app)) store.set(EMULATOR + s, ourEmulator(s))
        }
    }

    /** The emulator [system] plays in: a [Standalone] name or [RETROARCH]. */
    fun emulator(system: String): String = store.get(EMULATOR + system) ?: kept(system) ?: ourEmulator(system)

    /** Ours is stored only to hold it over an installed standalone, which would otherwise count as the user's pick. */
    fun setEmulator(system: String, emulator: String) =
        store.set(EMULATOR + system, emulator.takeIf { it != ourEmulator(system) || kept(system) != null })

    fun ourCore(system: GameSystem): Core = system.coreFor(power).let { c ->
        RA_INSTEAD[c.lib]?.takeIf { achievements }?.let { lib -> system.cores(power).firstOrNull { it.lib == lib } } ?: c
    }

    /** The core ES-DE and RetroArch open for [system]; every core of it is installed either way. */
    fun core(system: GameSystem): Core =
        store.get(CORE + system.id)?.let { lib -> system.cores(power).firstOrNull { it.lib == lib } } ?: ourCore(system)

    /** The user chose [system]'s core here (not our pick). */
    fun coreChanged(system: GameSystem) = store.get(CORE + system.id) != null

    fun setCore(system: GameSystem, lib: String) = store.set(CORE + system.id, lib.takeIf { it != ourCore(system).lib })

    /** Off: no cores, emulator or games folder for it; what is installed stays. */
    fun enabled(system: String) = when (store.get(SKIP + system)) {
        null -> Catalog.systems.none { it.id == system && it.startsOff }
        ON -> true
        else -> false
    }

    /** Only a choice that differs from the system's default is stored ("1" off, [ON] for one that starts off). */
    fun setEnabled(system: String, on: Boolean) {
        store.set(SKIP + system, null)
        if (on != enabled(system)) store.set(SKIP + system, if (on) ON else "1")
    }

    fun changed(system: String) = emulator(system) != ourEmulator(system) || listOf(CORE, SKIP).any { store.get(it + system) != null }

    /** Back to our picks for [system]. */
    fun reset(system: String) {
        listOf(CORE, SKIP).forEach { store.set(it + system, null) }
        setEmulator(system, ourEmulator(system))
    }

    /** Every system on the page: RetroArch's, then those only standalones run. */
    fun systems(): List<String> = Catalog.systems.map { it.id } + standaloneOnly()

    fun changedCount() = systems().count(::changed)

    /**
     * What the person chose on the Systems page for each system (emulator, on or off), and nothing Bolts decides itself
     * (power, curation, an app installed outside Bolts): a change here since the last setup is their press.
     */
    fun choices(): String = "chosen|" + systems().joinToString("|") { "$it:${store.get(EMULATOR + it).orEmpty()},${store.get(SKIP + it).orEmpty()}" }

    /** The cores to install: every core of each system that is set up, the picked one first. */
    fun cores(): List<Core> = Catalog.systems.filter { enabled(it.id) }
        .flatMap { s -> listOf(core(s)) + s.cores(power) }.distinctBy { it.lib }

    /** [cores] plus the cores ES-DE was set to open ([esde]: system to lib) for systems that are set up. */
    fun cores(esde: List<Pair<String, String>>): List<Core> = cores().let { c ->
        c + esde.filter { enabled(it.first) }.map { it.second }.distinct().filter { lib -> c.none { it.lib == lib } }.map { Core(it, it) }
    }

    /** Catalog.systemFiles of the cores to install: none for a system that is off. */
    fun systemFiles() = cores().map { it.lib }.let { libs -> Catalog.systemFiles.filterKeys { it in libs } }

    /** Standalones to install: our or the user's pick of each set-up system that plays in its own app. */
    fun standalones(): List<Standalone> = systems().filter(::enabled)
        .mapNotNull { s -> emulator(s).takeIf { it != RETROARCH }?.let { Standalone.valueOf(it) } }.distinct()

    /**
     * Our curation per system as one comparable line: our emulator, our core and that core's tuning
     * at the power in use. Kept at each setup, it shows what a new version changed.
     */
    fun curation(): Map<String, String> = systems().associateWith { s ->
        val core = Catalog.systems.firstOrNull { it.id == s }?.let(::ourCore)
        listOf(ourEmulator(s), core?.lib.orEmpty(), core?.let { com.brumeh.pocketbolts.retroarch.CoreTuning.tuning(it.lib, power).toString() + com.brumeh.pocketbolts.retroarch.CoreTuning.coreKeys[it.lib].orEmpty() }.orEmpty()).joinToString("|")
    }

    companion object {
        /**
         * Cores RetroAchievements lists as unsupported (or untested), from its developer docs: their
         * unlocks do not count. Re-read the list before a release; it changes.
         */
        val RA_UNSUPPORTED = setOf("pcsx_rearmed", "mame2003_plus", "mamearcade", "gpsp", "nestopia", "sameboy")

        /** For a signed-in user, the supported core our pick moves to. */
        val RA_INSTEAD = mapOf("pcsx_rearmed" to "swanstation", "sameboy" to "gambatte")

        /**
         * What changed between curations [old] and [new] for systems the user left on our picks:
         * the pick (a standalone's name, else the core) before and after, or only its settings. A
         * system [old] lacks is new in this version.
         */
        fun curationChanges(old: Map<String, String>, new: Map<String, String>, changed: (String) -> Boolean): List<CurationChange> =
            new.mapNotNull { (s, now) ->
                if (old[s] == now || changed(s)) return@mapNotNull null
                fun pick(line: String) = line.split('|').let { (emu, core) -> if (emu != RETROARCH) emu else core }
                CurationChange(s, old[s]?.let(::pick).orEmpty(), pick(now))
            }

        const val POWER = "power"
        /** Where the setup keeps the curation it last applied (system → "emulator|core|tuning"). */
        const val CURATION = "curation_applied"
        const val EMULATOR = "preferred_"
        const val CORE = "core_"
        const val SKIP = "skip_"
        private const val ON = "0"
    }
}

/**
 * Our pick for [system] moved from [was] to [now] (a Standalone name or a core's lib); equal when only
 * its settings changed, [was] empty for a system new in this version.
 */
data class CurationChange(val system: String, val was: String, val now: String) {
    val settingsOnly get() = was == now
    val added get() = was.isEmpty()
}
