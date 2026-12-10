Chatty 繁體中文分支（-tw）
==========================

這是 [chatty/chatty](https://github.com/chatty/chatty)（原作者 tduva）的分支，由 [Lother](https://github.com/Lother) 維護：在原版功能之外加入繁體中文介面、多帳號與本機聊天記錄等功能。原版的說明在本頁[下方](#chatty)。

**下載**：[Releases](https://github.com/Lother/chatty/releases/latest)

| 檔案 | 用途 |
|---|---|
| `Chatty_<版本>_win_standalone_setup.exe` | Windows 安裝程式，內含 Java，**一般使用者選這個** |
| `Chatty_<版本>_win_standalone.zip` | 同上，免安裝版 |
| `Chatty_<版本>_win_setup.exe` | JAR 版安裝程式，需要自行安裝 Java |
| `Chatty_<版本>.zip` | JAR 版，跨平台 |

內建的更新檢查讀取的是本分支的 Releases，更新後不會被換回原版。

## 新增功能

### 多帳號
- 在「Main - Additional Accounts」加入其他 Twitch 帳號，再指定給頻道；該頻道會透過那個帳號自己的聊天連線加入，適合主帳號被封鎖或沒有權限的頻道。
- 在這些頻道裡，管理指令、聊天室設定、公告、剪輯、發言等 API 操作都以該帳號執行，並各自訂閱 EventSub（Mod Actions、AutoMod、待審訊息等）。
- 頻道右鍵選單的「Account」或 `/account`、`/accounts` 指令可以切換帳號，分頁不用關閉。

### 本機聊天記錄
- 加入頻道時顯示的歷史訊息改由本機記錄提供，取代不穩定的外部服務 recent-messages.robotty.de。
- 訊息與 Channel Points 兌換（含狀態更新）完整保存在設定目錄的 `chatHistory`，每 50,000 行換一個檔案；載入時只從最新的檔案往回讀到上限，檔案再大也不影響開啟速度。
- 歷史訊息顯示原始時間，不會重複寫入 log，也不會重新觸發通知。

### 其他頻道的 Channel Points 兌換（非官方，預設關閉）
- 在「Settings - Messages」開啟。透過 Twitch 網站使用的 Hermes WebSocket，不需要登入，就能看到沒有文字輸入的兌換、獎勵名稱與點數，以及兌換狀態更新。
- 這不是官方 API，隨時可能失效；連線持續失敗或收到非預期資料時，會在聊天室與 Event Log 提示，並自動關閉此設定。

### 分頁窗格分割與合併
- 分頁右鍵選單新增「Split」：往上下左右分割出新窗格，或把同一視窗的所有窗格合併回來。

### 繁體中文介面
- 設定頁與各種對話框裡原本寫死的英文字串改成可翻譯，並補齊繁體中文翻譯；選單列、版面配置對話框與右鍵選單也已中文化。
- 找不到對應語言的翻譯時退回英文，不會跟著系統語言顯示成其他語言。

## 版本

版本號為原版號碼加上 `-tw`（例如 `0.29.4-tw`），由 GitHub Actions 在推送 tag 時自動建置並發布到 Releases。

本分支同樣以 GPLv3 授權釋出，修改內容見 commit 紀錄。

---

Chatty
======

Chatty is a Twitch Chat Client for Desktop written in Java featuring many
Twitch specific features.

* Website: https://chatty.github.io
* E-Mail: chattyclient@gmail.com
* Twitter: @ChattyClient (https://twitter.com/ChattyClient)
* Mastodon: https://mstdn.social/@chattyclient
* YouTube: https://www.youtube.com/user/chattyclient
* Discord: https://discord.gg/WTuqGeJ

I learned about most of the Java techniques and APIs used in this during
development, so many things won't be designed ideally. I also never
released such a project as opensource before, so if I missed anything or
didn't adhere to some license correctly, please tell me.

Download
========

Go to the [website](https://chatty.github.io) for ready to use downloads
and more information on the features.

Contributions
=============

Contributions to Chatty under the terms of the GPLv3 License (or compatible) are
welcome.

If you're contributing code that you didn't write yourself, make sure to adhere
to whatever license terms it is under (like retaining copyright notices) and to
detail that in the Pull Request.

Obviously, I won't be able to accept all contributions, for example I may
already be working on something similar. If you plan to put more than a little
effort into a Pull Request, consider asking first if what you're doing has a
chance of being added.

License Information
===================

Chatty, as a whole, is released under the GPLv3 or later (see included
`LICENSE` file).

    Copyright (C) 2017-2023  tduva and contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.

Partly based on source code (most files located in the `src/chatty/` directory
and subdirectories) licensed under the MIT license.

    Copyright (c) 2014-2017  tduva and contributors

    Permission is hereby granted, free of charge, to any person obtaining a
    copy of this software and associated documentation files (the "Software"),
    to deal in the Software without restriction, including without limitation
    the rights to use, copy, modify, merge, publish, distribute, sublicense,
    and/or sell copies of the Software, and to permit persons to whom the
    Software is furnished to do so, subject to the following conditions:

    The above copyright notice and this permission notice shall be included in
    all copies or substantial portions of the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
    FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
    DEALINGS IN THE SOFTWARE.

External Libraries
------------------

* JSON-Simple:
  * Files under `assets/lib/`: `json-simple-*.jar`, `json-simple-tag_release_1_1_1.zip`
  * Website: <https://code.google.com/p/json-simple/>
  * License: "Apache License 2.0"
	(for the license text see the APACHE_LICENSE file
	or <http://www.apache.org/licenses/LICENSE-2.0>).

* JKeyMaster (modified):
  * Files under `assets/lib/`: `jkeymaster-*`
  * Website: <https://github.com/tulskiy/jkeymaster>
  * License: "LGPL-3.0 License"
  * Using JNA (<https://github.com/java-native-access/jna>) under "Apache License 2.0"

* JTattoo by MH Software-Entwicklung:
  * Files under `assets/lib/`: `JTattoo-*.jar`, `JTattoo-*-sources.zip`
  * Website: <http://www.jtattoo.net>
  * License: GPLv2 or later (see <https://www.gnu.org/licenses/gpl-2.0.txt>)
  * Based on v1.6.12 with some modifications by tduva

* FlatLaf by FormDev:
  * Website: https://www.formdev.com/flatlaf/
  * License: "Apache License 2.0"
    (see <https://github.com/JFormDesigner/FlatLaf/blob/main/LICENSE>)

* Java-Websocket:
  * Files under `assets/lib/`: `JavaWebsocket-*.jar`
  * Website: <https://github.com/TooTallNate/Java-WebSocket>
  * License: "MIT"
	(see <https://github.com/TooTallNate/Java-WebSocket/blob/master/LICENSE>)
  * Requires SLF4J (http://www.slf4j.org/, MIT, `slf4j-*.jar`)

* Txtmark:
  * Files under `assets/lib/`: `txtmark-0.13.jar`, `txtmark-txtmark-0.13.zip`
  * Website: <https://github.com/rjeschke/txtmark>
  * License: "Apache License 2.0"
	(for the license text see the APACHE_LICENSE file
	or <http://www.apache.org/licenses/LICENSE-2.0>).

* Apache HttpComponents Client:
  * Files under `assets/lib/`: `httpclient*.jar`, `httpcore*.jar`, `commons-codec*.jar`
  * Website: <https://hc.apache.org/>
  * License: "Apache License 2.0"
    (for the license text see the APACHE_LICENSE file
	or <http://www.apache.org/licenses/LICENSE-2.0>).

* WebPDecoderJN:
  * Files under `assets/lib/`: `WebPDecoderJN-*.jar`
  * Website: <https://github.com/tduva/WebPDecoderJN>
  * License: "3-Clause BSD"
    (see <https://github.com/tduva/WebPDecoderJN/blob/main/COPYING>)
  * Requires JNA

* Additional external/modified libraries integrated under `src/chatty/` have license/source
  information in the file header

Images / Other
--------------

* Favorites Icon by Everaldo Coelho:
  * File (in various folders): `star.png`
  * Source: <https://www.iconfinder.com/icons/17999/bookmark_favorite_star_icon>
  * License: LGPL
	(for the license text see the LGPL file or
	<http://www.gnu.org/licenses/lgpl.html>)

* Misc Icons from the Tango Icon Theme:
  * Files (in various folders): `list-add.png, list-remove.png, view-refresh.png,
		help-browser.png, preferences-system.png, search.png,
		dialog-warning.png, go-down.png, go-up.png, go-next.png,
		go-previous.png, go-home.png, go-web.png,
		image-icon.png, commandline.png, edit-copy.png, sort.png,
		edit-all.png (edited), reply.png (edited)`
  * Source: <http://tango.freedesktop.org/Tango_Icon_Library>
  * License: Released into the Public Domain

* Misc Icons from NUVOLA ICON THEME for KDE 3.x
		by David Vignoni:
  * Files (in various folders): `edit.png, ok.png, no.png, colorpicker.png,
		warning.png, download.png, game.png`
  * Source: <http://www.icon-king.com/projects/nuvola/>
  * License: LGPL
	(for the license text see the LGPL file or
	http://www.gnu.org/licenses/lgpl.html)

* Robot Icon by Yusuke Kamiyamane:
  * File (in various folders): `icon_bot.png`
  * Source: <https://www.iconfinder.com/icons/46205/robot_icon>
  * License: CC-BY 3.0
	(<http://creativecommons.org/licenses/by/3.0/>)

* Announcement Icon Material Design (slightly modified):
  * Files: `announcement*.png`
  * Source: <https://materialdesignicons.com/icon/bullhorn>
  * License: Apache 2.0
    (<https://www.apache.org/licenses/LICENSE-2.0>)

* Twitter Emoji Images:
  * Files: `gui/emoji/twemoji/*`
  * Source: <https://github.com/twitter/twemoji>
  * License: CC-BY 4.0
	(https://creativecommons.org/licenses/by/4.0/)

* Emoji One Images:
  * Files: `gui/emoji/e1/*`
  * Source: <http://emojione.com/>
  * License: CC-BY 4.0
	(<https://creativecommons.org/licenses/by/4.0/>)
  * Old version (seems no longer available), not updated since newer
    versions are not under a free license

* Emoji Metadata based on:
  * Source: https://github.com/github/gemoji/blob/master/db/emoji.json
  * License: MIT
	(<https://opensource.org/licenses/MIT>)

* Emoji Metadata supplemented by:
  * Source: https://github.com/joypixels/emojione/blob/master/emoji.json
  * License: MIT
	(<https://opensource.org/licenses/MIT>)
  * Now outdated, seems to be no longer updated

* Emoji Metadata supplemented by:
  * Source: <https://unicode.org/Public/emoji/14.0/emoji-test.txt>
  * License: <https://www.unicode.org/license.txt>

* Example Sounds by tduva:
  * Files: `assets/sounds/*`
  * Source: Recorded myself
  * License: CC-BY 4.0
	(<https://creativecommons.org/licenses/by/4.0/>)

Notes on building the program yourself
======================================

The project is compiled using Gradle. Once you've checked it out, you can run
`gradlew build` to compile and run the tests, and `gradlew release` to package
the release artifacts.

If you modified Chatty you should set your own client id in `Chatty.java`. You
may also want to disable the Version Checker.

Main release tasks
------------------

* `release` - Just the regular JAR version Zip
* `releaseWindows` - Regular and Windows Standalone Zip
* `releaseWinSetups` - Everything, including Windows Standalone and Windows setups

Build parameters
----------------

* Windows Standalone (one of these required for the Windows Standalone tasks)
  * `javapackagerPath` - Path to the `javapackager.exe` in the Java 8 JDK
    * `jrePath` - Adds `-Bruntime=` option for javapackager (optional, will use
      default JRE otherwise)
  * `jpackagePath` - Path to the `jpackage.exe` in the Java 14+ JDK (if you
    specify this one, it will use jpackage instead of javapackager)
  * `mtPath` - Path to Microsoft's `mt.exe` (see e.g.
    <https://stackoverflow.com/questions/54462568/how-to-install-just-mt-exe>),
    used to add `assets-bundle/Chatty.exe.manifest` to the `Chatty.exe`/
    `ChattyPortable.exe` (optional)
* `innosetupPath` - Path to InnoSetup's `iscc.exe` (required for the Windows
  installer tasks)

These build parameters must be specified like this:
`gradlew windowsZip -PjavapackagerPath="<path_to>/javapackager.exe"`

Full example:
`gradlew -Dorg.gradle.java.home="C:/Program Files (x86)/Java/jdk1.8.0_201" releaseWinSetups --console=verbose -PjavapackagerPath="C:/Program Files (x86)/Java/jdk1.8.0_201/bin/javapackager.exe" -PjrePath="C:\Program Files (x86)\Java\jre1.8.0_201" -PinnosetupPath="C:\Program Files (x86)\Inno Setup 6\ISCC.exe"`
