package dev.twinshot

import java.io.File
import kotlin.system.exitProcess

/**
 * Command line interface.
 *
 * `twinshot compare` exits 0 when every finding is approved, 1 when open
 * findings remain or screens are missing, and 2 on input errors.
 */
private const val USAGE = """usage: twinshot [-h] [--version] {compare,approve} ...

Visual parity checker for iOS ⇔ Android UIs.

commands:
  compare BASE TARGET [--screen NAME]... [--config TOML] [--approvals DIR] [--out DIR] [--html]
      compare target screens against base screens
  approve BASE TARGET --approvals DIR --reason TEXT [--screen NAME]... [--check CHECK]... [--config TOML]
      record the current open findings as approved differences

BASE is the reference capture directory, or a directory of them (one per
screen); TARGET is the capture directory to check, laid out like BASE."""

class UsageError(message: String) : Exception(message)

private class Args(argv: List<String>) {
    val command: String
    val positional = mutableListOf<String>()
    val options = HashMap<String, MutableList<String>>()
    val flags = HashSet<String>()

    init {
        if (argv.isEmpty()) throw UsageError("the following arguments are required: command")
        command = argv[0]
        if (command !in listOf("compare", "approve")) throw UsageError("argument command: invalid choice: ${Py.repr(command)} (choose from compare, approve)")
        val valued = setOf("--screen", "--config", "--approvals", "--out", "--reason", "--check")
        val allowed = if (command == "compare") setOf("--screen", "--config", "--approvals", "--out", "--html") else setOf("--screen", "--config", "--approvals", "--reason", "--check")
        var i = 1
        while (i < argv.size) {
            val a = argv[i]
            if (a.startsWith("--")) {
                val (name, inline) = if ("=" in a) a.substringBefore("=") to a.substringAfter("=") else a to null
                if (name !in allowed) throw UsageError("unrecognized arguments: $a")
                if (name in valued) {
                    val value = inline ?: argv.getOrNull(++i) ?: throw UsageError("argument $name: expected one argument")
                    options.getOrPut(name) { mutableListOf() }.add(value)
                } else {
                    flags.add(name)
                }
            } else {
                positional.add(a)
            }
            i++
        }
        if (positional.size < 2) throw UsageError("the following arguments are required: ${listOf("base", "target").drop(positional.size).joinToString(", ")}")
        if (positional.size > 2) throw UsageError("unrecognized arguments: ${positional.drop(2).joinToString(" ")}")
        if (command == "approve") {
            if ("--approvals" !in options) throw UsageError("the following arguments are required: --approvals")
            if ("--reason" !in options) throw UsageError("the following arguments are required: --reason")
        }
    }

    fun one(name: String) = options[name]?.last()
    fun many(name: String) = options[name] ?: emptyList()
}

private class Run(val results: List<Result>, val missing: List<String>, val extra: List<String>, val tol: Tolerance)

private fun run(args: Args): Run {
    val tol = Tolerance.load(args.one("--config")?.let { File(it) })
    val base = loadScreens(File(args.positional[0]))
    val target = loadScreens(File(args.positional[1]))
    val only = args.many("--screen")
    val names = base.keys.filter { only.isEmpty() || it in only }
    val results = names.filter { it in target }.map { compare(base.getValue(it), target.getValue(it), tol) }
    val missing = names.filter { it !in target }
    val extra = target.keys.filter { it !in base && only.isEmpty() }
    return Run(results, missing, extra, tol)
}

private fun compareCommand(args: Args): Int {
    val r = run(args)
    val approvals = args.one("--approvals")?.let { File(it) }
    val stale = if (approvals != null) Approvals.apply(approvals, r.results, r.tol) else emptyList()
    val out = File(args.one("--out") ?: "twinshot-out")
    val json = Report.write(r.results, r.missing, r.extra, stale, out)
    println(Report.summary(r.results, r.missing, r.extra, stale))
    println("report: $json")
    if ("--html" in args.flags) println("html: ${Report.writeHtml(r.results, r.missing, r.extra, stale, out)}")
    return if (Report.passed(r.results, r.missing, r.extra)) 0 else 1
}

private fun approveCommand(args: Args): Int {
    val r = run(args)
    val directory = File(args.one("--approvals")!!)
    Approvals.apply(directory, r.results, r.tol)
    val checks = args.many("--check").toSet()
    val added = Approvals.approve(directory, r.results, args.one("--reason")!!) { _, f -> checks.isEmpty() || f.check in checks }
    for ((screen, finding) in added) println("approved $screen [${finding.check}] ${finding.message}")
    println("${added.size} finding(s) approved in ${File(directory, Approvals.FILE)}")
    return 0
}

/** Runs the command line and returns its exit code. */
fun runCli(argv: List<String>): Int {
    if (argv.firstOrNull() in listOf("-h", "--help")) {
        println(USAGE)
        return 0
    }
    if (argv.firstOrNull() == "--version") {
        println("twinshot ${Report.VERSION}")
        return 0
    }
    return try {
        val args = Args(argv)
        if (args.command == "compare") compareCommand(args) else approveCommand(args)
    } catch (e: UsageError) {
        System.err.println(USAGE.lineSequence().first())
        System.err.println("twinshot: error: ${e.message}")
        2
    } catch (e: java.io.IOException) {
        System.err.println("twinshot: error: ${e.message}")
        2
    } catch (e: IllegalArgumentException) {
        System.err.println("twinshot: error: ${e.message}")
        2
    }
}

fun main(argv: Array<String>) {
    exitProcess(runCli(argv.toList()))
}
