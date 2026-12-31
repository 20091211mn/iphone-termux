#!/usr/bin/env python3
"""Add this project's features to a checkout of termux-app.

Usage: apply.py <termux-app directory>
"""
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))


def edit(path, old, new):
    with open(path, encoding="utf-8") as f:
        text = f.read()
    if text.count(old) != 1:
        sys.exit("anchor not found exactly once in %s: %r" % (path, old))
    with open(path, "w", encoding="utf-8") as f:
        f.write(text.replace(old, new))


def put(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


def main(root):
    main_dir = os.path.join(root, "app/src/main")
    java = os.path.join(main_dir, "java/com/termux/app")

    for name in ("AppUpdater.java", "TermuxExtras.java"):
        put(os.path.join(HERE, "java", name), os.path.join(java, name))
    for name in ("values-ar/strings.xml", "xml/locales_config.xml"):
        put(os.path.join(HERE, "res", name), os.path.join(main_dir, "res", name))
    assets = os.path.join(main_dir, "assets/extras")
    put(os.path.join(HERE, "assets/zz-extras.sh"), os.path.join(assets, "zz-extras.sh"))
    put(os.path.join(REPO, "scripts/termux-addons.sh"), os.path.join(assets, "termux-addons"))
    put(os.path.join(REPO, "scripts/termux-lang.sh"), os.path.join(assets, "termux-lang"))

    # Build: version from CI, only the two ARM APKs.
    gradle = os.path.join(root, "app/build.gradle")
    edit(gradle, "versionCode 118\n",
         'versionCode((System.getenv("APP_BUILD") ?: "118").toInteger())\n')
    edit(gradle, "include 'x86', 'x86_64', 'armeabi-v7a', 'arm64-v8a'\n                universalApk true",
         "include 'armeabi-v7a', 'arm64-v8a'\n                universalApk false")

    edit(os.path.join(main_dir, "AndroidManifest.xml"), "<application\n",
         '<application\n        android:localeConfig="@xml/locales_config"\n')

    activity = os.path.join(java, "TermuxActivity.java")
    # start: copy extras and look for an update
    edit(activity, "        super.onCreate(savedInstanceState);\n",
         "        super.onCreate(savedInstanceState);\n\n"
         "        TermuxExtras.install(this);\n"
         "        AppUpdater.checkOnStart(this);\n")
    # first run: the bootstrap has just been installed
    edit(activity, "                    if (mTermuxService == null) return; // Activity might have been destroyed.\n",
         "                    if (mTermuxService == null) return; // Activity might have been destroyed.\n"
         "                    TermuxExtras.install(TermuxActivity.this);\n")
    # long-press menu: check for updates
    edit(activity, "    private static final int CONTEXT_MENU_REPORT_ID = 9;\n",
         "    private static final int CONTEXT_MENU_REPORT_ID = 9;\n"
         "    private static final int CONTEXT_MENU_UPDATE_ID = 12;\n")
    edit(activity, "        menu.add(Menu.NONE, CONTEXT_MENU_REPORT_ID, Menu.NONE, R.string.action_report_issue);\n",
         "        menu.add(Menu.NONE, CONTEXT_MENU_REPORT_ID, Menu.NONE, R.string.action_report_issue);\n"
         '        menu.add(Menu.NONE, CONTEXT_MENU_UPDATE_ID, Menu.NONE, AppUpdater.text("Check for updates", "التحقق من التحديثات"));\n')
    edit(activity, "            case CONTEXT_MENU_REPORT_ID:\n",
         "            case CONTEXT_MENU_UPDATE_ID:\n"
         "                AppUpdater.checkNow(this);\n"
         "                return true;\n"
         "            case CONTEXT_MENU_REPORT_ID:\n")
    # If the files directory check fails, show what the phone really reports.
    edit(os.path.join(java, "TermuxInstaller.java"),
         "            bootstrapErrorMessage = Error.getMinimalErrorString(filesDirectoryAccessibleError);\n",
         "            bootstrapErrorMessage = Error.getMinimalErrorString(filesDirectoryAccessibleError)\n"
         '                + "\\n\\ndir: " + activity.getFilesDir()\n'
         '                + "\\nuser: " + (android.os.Process.myUid() / 100000)\n'
         '                + "  android: " + Build.VERSION.SDK_INT + "  " + Build.MODEL;\n')
    print("applied")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
