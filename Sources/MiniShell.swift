import Foundation

/// A small built-in shell. iOS does not allow fork/exec of arbitrary programs,
/// so the commands are implemented in Swift and work inside the app sandbox
/// (the app's Documents folder is "~").
final class MiniShell {
    var write: (String) -> Void = { _ in }

    private let home: URL
    private var cwd: URL
    private var line = ""
    private var history: [String] = []
    private var histIndex = 0
    private var escape: [UInt8] = []

    init() {
        home = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        cwd = home
    }

    // MARK: Prompt / output helpers

    private var displayPath: String {
        if cwd.path == home.path { return "~" }
        if cwd.path.hasPrefix(home.path + "/") {
            return "~" + String(cwd.path.dropFirst(home.path.count))
        }
        return cwd.path
    }

    private var prompt: String { "\u{1B}[1;32m\(displayPath)\u{1B}[0m $ " }

    private func out(_ s: String) {
        write(s.replacingOccurrences(of: "\n", with: "\r\n"))
    }

    func start() {
        out("\u{1B}[1mTermux iOS\u{1B}[0m  (built-in shell)\n")
        out("Type \u{1B}[1;33mhelp\u{1B}[0m to see available commands.\n\n")
        write(prompt)
    }

    // MARK: Input handling

    func handleInput(_ bytes: [UInt8]) {
        var text: [UInt8] = []

        func flushText() {
            guard !text.isEmpty else { return }
            let s = String(decoding: text, as: UTF8.self)
            line += s
            write(s)
            text.removeAll()
        }

        for b in bytes {
            if !escape.isEmpty || b == 0x1b {
                flushText()
                if escape.isEmpty { escape = [b]; continue }
                escape.append(b)
                if escape.count == 2 {
                    if b != 0x5b && b != 0x4f { escape = [] }
                    continue
                }
                if b >= 0x40 && b <= 0x7e {
                    handleCSI(final: b)
                    escape = []
                }
                continue
            }
            switch b {
            case 0x0d, 0x0a:
                flushText()
                write("\r\n")
                let cmd = line
                line = ""
                runLine(cmd)
                write(prompt)
            case 0x7f, 0x08:
                flushText()
                if !line.isEmpty {
                    line.removeLast()
                    write("\u{8} \u{8}")
                }
            case 0x03:
                flushText()
                line = ""
                write("^C\r\n" + prompt)
            case 0x0c:
                flushText()
                write("\u{1B}[2J\u{1B}[H" + prompt + line)
            case 0x09:
                flushText()
                complete()
            case 0x00...0x1f:
                flushText()
            default:
                text.append(b)
            }
        }
        flushText()
    }

    private func handleCSI(final: UInt8) {
        switch final {
        case 0x41: // up
            if histIndex > 0 { histIndex -= 1; replaceLine(history[histIndex]) }
        case 0x42: // down
            if histIndex < history.count - 1 {
                histIndex += 1
                replaceLine(history[histIndex])
            } else {
                histIndex = history.count
                replaceLine("")
            }
        default:
            break
        }
    }

    private func replaceLine(_ new: String) {
        line = new
        write("\r\u{1B}[K" + prompt + new)
    }

    /// Very small tab completion for the last word.
    private func complete() {
        let parts = line.split(separator: " ", omittingEmptySubsequences: false)
        guard let last = parts.last else { return }
        let word = String(last)
        let dirPart = (word as NSString).deletingLastPathComponent
        let prefix = (word as NSString).lastPathComponent
        let dirURL = dirPart.isEmpty ? cwd : resolve(dirPart)
        guard let items = try? FileManager.default.contentsOfDirectory(atPath: dirURL.path) else { return }
        let matches = items.filter { $0.hasPrefix(prefix) }.sorted()
        if matches.count == 1 {
            let m = matches[0]
            let add = String(m.dropFirst(prefix.count))
            var isDir: ObjCBool = false
            FileManager.default.fileExists(atPath: dirURL.appendingPathComponent(m).path, isDirectory: &isDir)
            let extra = add + (isDir.boolValue ? "/" : "")
            line += extra
            write(extra)
        } else if matches.count > 1 {
            write("\r\n" + matches.joined(separator: "  ") + "\r\n" + prompt + line)
        }
    }

    // MARK: Command execution

    private func resolve(_ path: String) -> URL {
        if path == "~" { return home }
        if path.hasPrefix("~/") { return home.appendingPathComponent(String(path.dropFirst(2))).standardized }
        if path.hasPrefix("/") { return URL(fileURLWithPath: path).standardized }
        return cwd.appendingPathComponent(path).standardized
    }

    private func tokenize(_ s: String) -> [String] {
        var tokens: [String] = []
        var cur = ""
        var quote: Character? = nil
        var has = false
        for ch in s {
            if let q = quote {
                if ch == q { quote = nil } else { cur.append(ch) }
            } else if ch == "\"" || ch == "'" {
                quote = ch
                has = true
            } else if ch == " " || ch == "\t" {
                if has || !cur.isEmpty { tokens.append(cur); cur = ""; has = false }
            } else {
                cur.append(ch)
            }
        }
        if has || !cur.isEmpty { tokens.append(cur) }
        return tokens
    }

    private func runLine(_ input: String) {
        let trimmed = input.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else { return }
        history.append(trimmed)
        histIndex = history.count

        let args = tokenize(trimmed)
        guard let cmd = args.first else { return }
        let rest = Array(args.dropFirst())
        let fm = FileManager.default

        switch cmd {
        case "help":
            out("""
            Commands:
              ls [-a] [dir]     list files
              cd [dir]          change directory
              pwd               print current directory
              cat <file>        show a file
              echo <text>       print text (use > file to write)
              mkdir <dir>       create a directory
              touch <file>      create an empty file
              rm [-r] <path>    remove a file or directory
              cp <src> <dst>    copy
              mv <src> <dst>    move / rename
              clear             clear the screen
              history           show command history
              env, whoami, uname, date, help
            """ + "\n")

        case "pwd":
            out(cwd.path + "\n")

        case "cd":
            let target = rest.first.map { resolve($0) } ?? home
            var isDir: ObjCBool = false
            if fm.fileExists(atPath: target.path, isDirectory: &isDir), isDir.boolValue {
                cwd = target
            } else {
                out("cd: no such directory: \(rest.first ?? "")\n")
            }

        case "ls":
            let showAll = rest.contains("-a")
            let paths = rest.filter { !$0.hasPrefix("-") }
            let dir = paths.first.map { resolve($0) } ?? cwd
            do {
                var items = try fm.contentsOfDirectory(atPath: dir.path).sorted()
                if !showAll { items = items.filter { !$0.hasPrefix(".") } }
                var parts: [String] = []
                for item in items {
                    var isDir: ObjCBool = false
                    fm.fileExists(atPath: dir.appendingPathComponent(item).path, isDirectory: &isDir)
                    parts.append(isDir.boolValue ? "\u{1B}[1;34m\(item)/\u{1B}[0m" : item)
                }
                out(parts.joined(separator: "  ") + (parts.isEmpty ? "" : "\n"))
            } catch {
                out("ls: cannot access '\(paths.first ?? ".")'\n")
            }

        case "cat":
            for p in rest {
                if let s = try? String(contentsOf: resolve(p), encoding: .utf8) {
                    out(s.hasSuffix("\n") ? s : s + "\n")
                } else {
                    out("cat: \(p): cannot read\n")
                }
            }

        case "echo":
            if let idx = rest.firstIndex(of: ">") ?? rest.firstIndex(of: ">>"), idx + 1 < rest.count {
                let append = rest[idx] == ">>"
                let text = rest[..<idx].joined(separator: " ") + "\n"
                let url = resolve(rest[idx + 1])
                if append, let h = try? FileHandle(forWritingTo: url) {
                    h.seekToEndOfFile()
                    h.write(Data(text.utf8))
                    try? h.close()
                } else {
                    do { try text.write(to: url, atomically: true, encoding: .utf8) }
                    catch { out("echo: cannot write file\n") }
                }
            } else {
                out(rest.joined(separator: " ") + "\n")
            }

        case "mkdir":
            for p in rest {
                do { try fm.createDirectory(at: resolve(p), withIntermediateDirectories: true) }
                catch { out("mkdir: cannot create '\(p)'\n") }
            }

        case "touch":
            for p in rest {
                let url = resolve(p)
                if !fm.fileExists(atPath: url.path) {
                    fm.createFile(atPath: url.path, contents: Data())
                }
            }

        case "rm":
            let recursive = rest.contains("-r") || rest.contains("-rf")
            for p in rest where !p.hasPrefix("-") {
                let url = resolve(p)
                var isDir: ObjCBool = false
                guard fm.fileExists(atPath: url.path, isDirectory: &isDir) else {
                    out("rm: \(p): no such file\n"); continue
                }
                if isDir.boolValue && !recursive { out("rm: \(p): is a directory (use -r)\n"); continue }
                do { try fm.removeItem(at: url) } catch { out("rm: cannot remove '\(p)'\n") }
            }

        case "cp", "mv":
            guard rest.count == 2 else { out("usage: \(cmd) <src> <dst>\n"); break }
            let src = resolve(rest[0])
            var dst = resolve(rest[1])
            var isDir: ObjCBool = false
            if fm.fileExists(atPath: dst.path, isDirectory: &isDir), isDir.boolValue {
                dst = dst.appendingPathComponent(src.lastPathComponent)
            }
            do {
                if cmd == "cp" { try fm.copyItem(at: src, to: dst) } else { try fm.moveItem(at: src, to: dst) }
            } catch { out("\(cmd): failed\n") }

        case "clear":
            write("\u{1B}[2J\u{1B}[H")

        case "history":
            for (i, h) in history.enumerated() { out(String(format: "%4d  %@\n", i + 1, h)) }

        case "whoami":
            out("mobile\n")

        case "uname":
            out("iOS \(ProcessInfo.processInfo.operatingSystemVersionString)\n")

        case "date":
            out(Date().description + "\n")

        case "env":
            out("HOME=\(home.path)\nPWD=\(cwd.path)\n")

        case "exit":
            out("This is the only session; just close the app.\n")

        default:
            out("\(cmd): command not found\n")
        }
    }
}
