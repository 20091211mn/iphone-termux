// Termux-style extra keys row: the keys iSH's native bar lacks.
// Inlined into app/terminal/term.js by scripts/patch-ish.sh.
function installExtraKeys(native, term) {
    try {
        var css = document.createElement('style');
        css.textContent =
            '#xkeys{position:fixed;left:0;right:0;bottom:0;height:40px;display:flex;gap:4px;' +
            'padding:4px;box-sizing:border-box;background:#1a1a1a;z-index:10}' +
            '#xkeys b{flex:1;display:flex;align-items:center;justify-content:center;border-radius:6px;' +
            'background:#3a3a3c;color:#fff;font:600 13px Menlo,monospace;' +
            '-webkit-user-select:none;user-select:none;-webkit-touch-callout:none}' +
            '#xkeys b:active{background:#6495ed}';
        document.head.appendChild(css);

        var app = function () { return term.keyboard && term.keyboard.applicationCursor; };
        var keys = [
            ['/', '/'], ['-', '-'], ['|', '|'], ['~', '~'],
            ['HOME', function () { return app() ? '\x1bOH' : '\x1b[H'; }],
            ['END',  function () { return app() ? '\x1bOF' : '\x1b[F'; }],
            ['PGUP', '\x1b[5~'], ['PGDN', '\x1b[6~'],
        ];
        var row = document.createElement('div');
        row.id = 'xkeys';
        keys.forEach(function (k) {
            var b = document.createElement('b');
            b.textContent = k[0];
            var press = function (e) {
                e.preventDefault();          // keep the terminal focused, keyboard up
                native.sendInput(typeof k[1] === 'function' ? k[1]() : k[1]);
            };
            b.addEventListener('touchstart', press, { passive: false });
            b.addEventListener('mousedown', press);
            row.appendChild(b);
        });
        document.body.appendChild(row);
    } catch (e) { /* never break the terminal because of the extra row */ }
}
