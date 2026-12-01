import { Plugin } from "@opencode/plugin"
import * as fs from "node:fs"
import * as path from "node:path"

// Reserves ticket IDs from .available-ticket-ids.txt (AGENTS.md "IDs for
// TODO items"). The file is deliberately unversioned and lives at the main
// checkout root, so a session running in a ./.worktrees/<name> dir must find
// it via the project root, not just the session cwd.
export default Plugin.define({
	id: "togetl.ticket-ids",
	async setup(ctx) {
		const projectRoots = [
			ctx.location.directory,
			ctx.location.project?.directory,
			ctx.location.project?.canonical,
		].filter((r): r is string => typeof r === "string" && r.length > 0)

		// Walk upward from a starting dir looking for the file.
		function findFile(start: string): string | undefined {
			let dir = path.resolve(start)
			for (;;) {
				const candidate = path.join(dir, ".available-ticket-ids.txt")
				if (fs.existsSync(candidate)) return candidate
				const parent = path.dirname(dir)
				if (parent === dir) return undefined
				dir = parent
			}
		}

		function locate(): string {
			const seen = new Set<string>()
			for (const root of projectRoots) {
				const found = findFile(root)
				if (found && !seen.has(found)) return found
				seen.add(found ?? root)
			}
			throw new Error(
				"no .available-ticket-ids.txt found (searched from: " +
					projectRoots.join(", ") +
					"). Create one at the project root, one ticket ID per line.",
			)
		}

		// The failure this guards: .available-ticket-ids.txt regenerating with
		// an ID already handed out. Best-effort: only checks queue files that
		// exist next to the ids file; never throws because of them.
		function alreadyIssued(file: string, id: string): boolean {
			const dir = path.dirname(file)
			for (const q of ["TODO.org", "TODO.md", "TODO.txt"]) {
				const qp = path.join(dir, q)
				try {
					if (fs.existsSync(qp) && fs.readFileSync(qp, "utf8").includes(id)) return true
				} catch {
					/* ignore unreadable queue files */
				}
			}
			return false
		}

		await ctx.tool.transform((editor) => {
			editor.add({
				name: "ticket_next",
				description:
					"Reserve the next TODO ticket ID by removing and returning the first " +
					"non-blank line of .available-ticket-ids.txt. Skips lines that already " +
					"appear in a neighboring TODO file. Errors if the file is missing or " +
					"exhausted. Call once per new task; do not hand-edit the file.",
				input: { type: "object", properties: {}, additionalProperties: false },
				execute: async () => {
					const file = locate()
					const raw = fs.readFileSync(file, "utf8")
					const lines = raw.split(/\r?\n/)
					const skipped: string[] = []
					let idx = -1
					let id = ""
					for (;;) {
						const next = lines.findIndex((l, i) => i > idx && l.trim().length > 0)
						if (next < 0) break
						idx = next
						const candidate = lines[next].trim()
						if (!alreadyIssued(file, candidate)) {
							id = candidate
							break
						}
						skipped.push(candidate)
					}
					if (!id) {
						throw new Error(
							"no unused ticket IDs in " +
								file +
								(skipped.length
									? " (skipped already-issued: " + skipped.join(", ") + ")"
									: "") +
								". Append more unique IDs before adding tasks.",
						)
					}
					lines.splice(idx, 1)
					// Also drop any already-issued lines we stepped past, so the
					// stale duplicates don't linger for the next caller.
					for (const stale of skipped) {
						const at = lines.findIndex((l) => l.trim() === stale)
						if (at >= 0) lines.splice(at, 1)
					}
					fs.writeFileSync(file, lines.join("\n"))
					const remaining = lines.filter((l) => l.trim()).length
					return {
						content:
							id +
							"\n(consumed from " +
							file +
							"; " +
							remaining +
							" remaining" +
							(skipped.length ? "; skipped already-issued: " + skipped.join(", ") : "") +
							")",
					}
				},
			})
		})
	},
})
