package dev.twinshot

import java.io.File
import java.io.IOException
import kotlin.system.exitProcess

/*
 * Command line interface.
 *
 * `twinshot compare` exits 0 when every screen passes, 1 when open findings
 * remain, part of a screen was not compared (an unchecked note not approved)
 * or screens are missing, and 2 on errors (bad input, or the tool failing), so
 * that 1 always means the screens are not shown to match. `twinshot pair`
 * only suggests, and exits 0 unless it fails.
 */
private val USAGE = """
usage: twinshot [-h] [--version] {compare,approve,pair} ...

Visual parity checker for iOS ⇔ Android UIs.

commands:
  compare BASE TARGET [--screen NAME]... [--config TOML] [--approvals DIR] [--out DIR] [--html]
      compare target screens against base screens
  approve BASE TARGET --approvals DIR --reason TEXT [--screen NAME]... [--check CHECK]... [--finding ID]... [--config TOML]
      record the current open findings and unchecked notes (or only those of the given checks or ids;
      the check of unchecked notes is "unchecked") as approved
  pair BASE TARGET
      suggest which screens that are only on one side to pair, and the screen name to mark both previews with

BASE is the reference capture directory, or a directory of them (one per
screen); TARGET is the capture directory to check, laid out like BASE.
""".trim()

private class UsageError(message: String) : Exception(message)

private enum class Command(val id: String, val options: Set<String>, val flags: Set<String>, val required: Set<String>) {
    COMPARE("compare", setOf("--screen", "--config", "--approvals", "--out"), setOf("--html"), emptySet()),
    APPROVE("approve", setOf("--screen", "--config", "--approvals", "--reason", "--check", "--finding"), emptySet(), setOf("--approvals", "--reason")),
    PAIR("pair", emptySet(), emptySet(), emptySet()),
}

private class Args(val command: Command, val base: File, val target: File, private val options: Map<String, List<String>>, private val flags: Set<String>) {
    fun one(name: String): String? = options[name]?.last()
    fun many(name: String): List<String> = options[name].orEmpty()
    fun flag(name: String) = name in flags

    companion object {
        fun parse(argv: List<String>): Args {
            val name = argv.firstOrNull() ?: throw UsageError("the following arguments are required: command")
            val command = Command.entries.firstOrNull { it.id == name }
                ?: throw UsageError("argument command: invalid choice: ${Py.repr(name)} (choose from compare, approve, pair)")
            val positional = mutableListOf<String>()
            val options = HashMap<String, MutableList<String>>()
            val flags = HashSet<String>()
            var i = 1
            while (i < argv.size) {
                val arg = argv[i++]
                if (!arg.startsWith("--")) {
                    positional.add(arg)
                    continue
                }
                val key = arg.substringBefore("=")
                val inline = if ("=" in arg) arg.substringAfter("=") else null
                when (key) {
                    in command.flags -> {
                        if (inline != null) throw UsageError("argument $key: ignored explicit argument ${Py.repr(inline)}")
                        flags.add(key)
                    }
                    in command.options -> {
                        val value = inline ?: argv.getOrNull(i++)?.takeUnless { it.startsWith("--") } ?: throw UsageError("argument $key: expected one argument")
                        options.getOrPut(key) { mutableListOf() }.add(value)
                    }
                    else -> throw UsageError("unrecognized arguments: $arg")
                }
            }
            if (positional.size < 2) throw UsageError("the following arguments are required: ${listOf("base", "target").drop(positional.size).joinToString(", ")}")
            if (positional.size > 2) throw UsageError("unrecognized arguments: ${positional.drop(2).joinToString(" ")}")
            val missing = command.required.filter { it !in options }
            if (missing.isNotEmpty()) throw UsageError("the following arguments are required: ${missing.joinToString(", ")}")
            return Args(command, File(positional[0]), File(positional[1]), options, flags)
        }
    }
}

/** Compares the screens one at a time, handing each result to [each] before the next is compared, so only one screen's pixels are held. */
private fun compareScreens(args: Args, tol: Tolerance, each: (Result) -> ScreenReport): Compared {
    val base = loadScreens(args.base)
    val target = loadScreens(args.target)
    val only = args.many("--screen")
    val names = base.keys.filter { only.isEmpty() || it in only }
    val screens = names.filter { it in target }.map { name -> each(compare(base.getValue(name), target.getValue(name), tol)) }
    return Compared(screens, names.filter { it !in target }, target.keys.filter { it !in base && only.isEmpty() })
}

/** The compared screens, and the screens only on one side. */
private data class Compared(val screens: List<ScreenReport>, val missing: List<String>, val extra: List<String>)

private fun compareCommand(args: Args): Int {
    val tol = Tolerance.load(args.one("--config")?.let(::File))
    val approvals = args.one("--approvals")?.let { Approvals(File(it), tol) }
    val out = File(args.one("--out") ?: "twinshot-out").apply { mkdirs() }
    val compared = compareScreens(args, tol) { result ->
        approvals?.apply(result)
        Report.writeImage(result, File(out, "${result.name}.png"))
        Report.writeFindingImages(result, out)
        ScreenReport.of(result).also { screen -> Report.summary(screen).forEach(::println) }
    }
    val run = Run(compared.screens, compared.missing, compared.extra, approvals?.stale().orEmpty())
    Report.summaryEnd(run).forEach(::println)
    println("report: ${Report.writeJson(run, out)}")
    if (args.flag("--html")) println("html: ${Report.writeHtml(run, out)}")
    return if (run.passed) 0 else 1
}

private fun approveCommand(args: Args): Int {
    val tol = Tolerance.load(args.one("--config")?.let(::File))
    val directory = File(requireNotNull(args.one("--approvals")))
    val approvals = Approvals(directory, tol)
    val checks = args.many("--check").toSet()
    val ids = args.many("--finding").toSet()
    val reason = requireNotNull(args.one("--reason"))
    var count = 0
    val known = HashSet<String>()
    fun selected(check: String, id: String?) = (checks.isEmpty() || check in checks) && (ids.isEmpty() || id in ids)
    compareScreens(args, tol) { result ->
        result.findings.mapNotNullTo(known) { it.id }
        result.notes.mapNotNullTo(known) { it.id }
        approvals.apply(result)
        for (finding in approvals.approve(result, reason) { selected(it.check.id, it.id) }) {
            println("approved ${result.name} [${finding.check.id}] ${finding.message}")
            count++
        }
        for (note in approvals.approveNotes(result, reason) { selected(it.kind.id, it.id) }) {
            println("approved ${result.name} [${note.kind.id}] ${note.message}")
            count++
        }
        ScreenReport.of(result)
    }
    // An id that is no finding or note at all is a mistake (mistyped, or from another comparison): record nothing.
    // Ids of findings already approved are fine; they are simply not approved again.
    val unknown = ids - known
    if (unknown.isNotEmpty()) throw IllegalArgumentException("no finding or unchecked note has the id(s) ${unknown.sorted().joinToString(", ")}; nothing was approved")
    approvals.save()
    println("$count finding(s) and unchecked note(s) approved in ${File(directory, Approvals.FILE)}")
    return 0
}

private fun pairCommand(args: Args): Int {
    val suggestions = Pairing.suggest(loadScreens(args.base), loadScreens(args.target))
    if (suggestions.pairs.isEmpty() && suggestions.base.isEmpty() && suggestions.target.isEmpty()) {
        println("every screen is paired")
        return 0
    }
    for (c in suggestions.pairs) {
        val text = c.text?.let { "%.2f".format(it) } ?: "-"
        println("${c.base} <-> ${c.target}  (text $text, image ${"%.2f".format(c.image)})")
        println("  mark both previews as \"${Pairing.suggestName(c.base)}\"")
    }
    suggestions.base.forEach { println("no candidate in the target for $it") }
    suggestions.target.forEach { println("no candidate in the base for $it") }
    return 0
}

/** Runs the command line and returns its exit code. */
fun runCli(argv: List<String>): Int {
    if (argv.any { it == "-h" || it == "--help" }) {
        println(USAGE)
        return 0
    }
    if (argv.firstOrNull() == "--version") {
        println("twinshot ${Report.VERSION}")
        return 0
    }
    return try {
        val args = Args.parse(argv)
        when (args.command) {
            Command.COMPARE -> compareCommand(args)
            Command.APPROVE -> approveCommand(args)
            Command.PAIR -> pairCommand(args)
        }
    } catch (e: UsageError) {
        System.err.println(USAGE.lineSequence().first())
        System.err.println("twinshot: error: ${e.message}")
        2
    } catch (e: IllegalArgumentException) {
        System.err.println("twinshot: error: ${e.message}")
        2
    } catch (e: IOException) {
        System.err.println("twinshot: error: ${e.message}")
        2
    } catch (e: OutOfMemoryError) {
        System.err.println("twinshot: error: out of memory comparing one screen; raise the heap (JAVA_OPTS=-Xmx8g)")
        2
    } catch (e: Exception) {
        System.err.println("twinshot: internal error: $e")
        e.printStackTrace()
        2
    }
}

fun main(argv: Array<String>) {
    exitProcess(runCli(argv.toList()))
}
