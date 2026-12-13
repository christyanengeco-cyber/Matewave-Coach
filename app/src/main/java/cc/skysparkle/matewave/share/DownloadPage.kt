package cc.skysparkle.matewave.share

/**
 * The page a nearby phone sees when it opens the shared address: the app's icon and name, a big
 * download button and the three steps to install, in the browser's language when the app has
 * it. Everything is inline: the phone that downloads may have no internet at all.
 */
internal object DownloadPage {
    private class Texts(
        val tagline: String,
        val download: String,
        val stepsTitle: String,
        val step1: String,
        val step2: String,
        val step3: String,
        val update: String,
        val features: List<String>,
        val androidOnly: String,
        val checksum: String,
        val sharedFrom: String,
        val alsoOn: String,
        val free: String
    )

    private val EN = Texts(
        tagline = "Chess to play, learn and solve puzzles",
        download = "Download",
        stepsTitle = "How to install",
        step1 = "Tap Download and wait for the file to finish.",
        step2 = "Open the file from the notification or from Downloads.",
        step3 = "If Android asks, allow installs from this browser, then tap Install.",
        update = "Already have Matewave? Installing updates it and keeps your progress.",
        features = listOf("Play the computer, with Stockfish analysis", "Thousands of puzzles and lessons", "Play a friend nearby or on Lichess"),
        androidOnly = "Matewave is an Android app: open this page on an Android phone or tablet.",
        checksum = "SHA-256 checksum",
        sharedFrom = "Shared from a phone nearby over Wi-Fi.",
        alsoOn = "Also on",
        free = "Free · no ads · open source"
    )

    private val TEXTS = mapOf(
        "en" to EN,
        "ru" to Texts(
            "Шахматы: играть, учиться и решать задачи", "Скачать", "Как установить",
            "Нажмите «Скачать» и дождитесь окончания загрузки.",
            "Откройте файл из уведомления или из папки «Загрузки».",
            "Если Android спросит, разрешите установку из этого браузера и нажмите «Установить».",
            "Matewave уже есть? Установка обновит его, прогресс сохранится.",
            listOf("Игра с компьютером и анализ Stockfish", "Тысячи задач и уроков", "Игра с другом рядом или на Lichess"),
            "Matewave — приложение для Android: откройте эту страницу на телефоне или планшете с Android.",
            "Контрольная сумма SHA-256", "Отправлено с телефона рядом по Wi-Fi.", "Также в", "Бесплатно · без рекламы · открытый код"
        ),
        "de" to Texts(
            "Schach: spielen, lernen und Aufgaben lösen", "Herunterladen", "So installierst du es",
            "Tippe auf Herunterladen und warte, bis die Datei fertig ist.",
            "Öffne die Datei über die Benachrichtigung oder unter Downloads.",
            "Wenn Android fragt, erlaube Installationen aus diesem Browser und tippe auf Installieren.",
            "Matewave schon installiert? Die Installation aktualisiert es, dein Fortschritt bleibt.",
            listOf("Gegen den Computer, mit Stockfish-Analyse", "Tausende Aufgaben und Lektionen", "Mit Freunden in der Nähe oder auf Lichess"),
            "Matewave ist eine Android-App: Öffne diese Seite auf einem Android-Handy oder -Tablet.",
            "SHA-256-Prüfsumme", "Von einem Handy in der Nähe über WLAN geteilt.", "Auch bei", "Kostenlos · ohne Werbung · Open Source"
        ),
        "es" to Texts(
            "Ajedrez para jugar, aprender y resolver problemas", "Descargar", "Cómo instalar",
            "Toca Descargar y espera a que termine el archivo.",
            "Abre el archivo desde la notificación o desde Descargas.",
            "Si Android lo pide, permite instalar desde este navegador y toca Instalar.",
            "¿Ya tienes Matewave? Al instalar se actualiza y conservas tu progreso.",
            listOf("Juega contra el ordenador, con análisis de Stockfish", "Miles de problemas y lecciones", "Juega con un amigo cerca o en Lichess"),
            "Matewave es una app de Android: abre esta página en un móvil o tableta Android.",
            "Suma de verificación SHA-256", "Compartido desde un móvil cercano por wifi.", "También en", "Gratis · sin anuncios · código abierto"
        ),
        "ja" to Texts(
            "対局・学習・パズルが楽しめるチェスアプリ", "ダウンロード", "インストール方法",
            "「ダウンロード」をタップし、完了するまで待ちます。",
            "通知または「ダウンロード」からファイルを開きます。",
            "Androidに確認されたら、このブラウザからのインストールを許可し「インストール」をタップします。",
            "Matewaveをお持ちですか？インストールすると更新され、進行状況はそのまま残ります。",
            listOf("コンピューター対局とStockfish解析", "数千のパズルとレッスン", "近くの友達やLichessで対局"),
            "MatewaveはAndroidアプリです。Androidのスマートフォンかタブレットでこのページを開いてください。",
            "SHA-256チェックサム", "近くの端末からWi-Fiで共有されています。", "ほかの入手先", "無料・広告なし・オープンソース"
        ),
        "lt" to Texts(
            "Šachmatai: žaisk, mokykis ir spręsk galvosūkius", "Atsisiųsti", "Kaip įdiegti",
            "Bakstelėkite „Atsisiųsti“ ir palaukite, kol failas atsisiųs.",
            "Atidarykite failą iš pranešimo arba aplanko „Atsisiuntimai“.",
            "Jei Android paklaus, leiskite diegti iš šios naršyklės ir bakstelėkite „Įdiegti“.",
            "Jau turite Matewave? Įdiegus jis atnaujinamas, pažanga išlieka.",
            listOf("Žaidimas su kompiuteriu ir Stockfish analizė", "Tūkstančiai galvosūkių ir pamokų", "Žaidimas su draugu šalia arba Lichess"),
            "Matewave yra Android programėlė: atidarykite šį puslapį Android telefone ar planšetėje.",
            "SHA-256 kontrolinė suma", "Pasidalinta iš netoliese esančio telefono per Wi-Fi.", "Taip pat", "Nemokama · be reklamų · atviras kodas"
        ),
        "zh" to Texts(
            "下棋、学习、解谜的国际象棋应用", "下载", "安装步骤",
            "点击“下载”，等待文件下载完成。",
            "从通知或“下载”文件夹中打开文件。",
            "如果 Android 询问，请允许从此浏览器安装，然后点击“安装”。",
            "已经安装了 Matewave？安装后会更新，进度会保留。",
            listOf("与电脑对弈，附带 Stockfish 分析", "数千道谜题和课程", "与附近的朋友或在 Lichess 上对弈"),
            "Matewave 是 Android 应用：请在 Android 手机或平板上打开此页面。",
            "SHA-256 校验值", "由附近的手机通过 Wi-Fi 分享。", "也可在这里获取", "免费 · 无广告 · 开源"
        )
    )

    /** The first language of the browser's Accept-Language header that the page has. */
    fun languageFor(acceptLanguage: String?): String {
        if (acceptLanguage.isNullOrBlank()) return "en"
        for (part in acceptLanguage.split(',')) {
            val code = part.substringBefore(';').trim().substringBefore('-').lowercase()
            if (code in TEXTS) return code
        }
        return "en"
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun html(
        lang: String,
        appName: String,
        version: String?,
        sizeText: String,
        fileName: String,
        hasIcon: Boolean,
        sha256: String?
    ): String {
        val t = TEXTS[lang] ?: EN
        val meta = listOfNotNull(version?.let { "v$it" }, "APK $sizeText", "Android 8+").joinToString(" · ")
        val features = t.features.joinToString("") { "<li>${esc(it)}</li>" }
        val icon = if (hasIcon) "<img class=\"logo\" src=\"/icon.png\" alt=\"\">" else ""
        val checksum = if (sha256 == null) "" else
            "<details><summary>${esc(t.checksum)}</summary><code>${esc(sha256)}</code></details>"
        return """<!doctype html>
<html lang="$lang"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#0A0A0B">
<title>${esc(appName)}</title>
<style>
:root{--bg:#0A0A0B;--s1:#161618;--s2:#1F1F22;--line:#2A2A2E;--ink:#fff;--mute:#A1A1AA}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;
-webkit-font-smoothing:antialiased}
main{max-width:460px;margin:0 auto;padding:40px 20px 32px}
.hero{text-align:center}
.logo{width:96px;height:96px;border-radius:24px;box-shadow:0 10px 40px rgba(255,255,255,.08)}
h1{font-size:30px;letter-spacing:-.5px;margin:16px 0 4px;text-transform:lowercase}
.tag{color:var(--mute);margin:0}
.chips{display:flex;flex-wrap:wrap;gap:8px;justify-content:center;margin:16px 0 0}
.chip{background:var(--s2);border:1px solid var(--line);border-radius:999px;padding:4px 12px;font-size:13px;color:var(--mute)}
.dl{display:flex;align-items:center;justify-content:center;gap:10px;margin:28px 0 8px;padding:18px;border-radius:18px;
background:#fff;color:#0A0A0B;font-weight:700;font-size:18px;text-decoration:none;transition:transform .1s}
.dl:active{transform:scale(.98)}
.dl svg{width:22px;height:22px}
.free{text-align:center;color:var(--mute);font-size:13px;margin:0 0 24px}
.card{background:var(--s1);border:1px solid var(--line);border-radius:20px;padding:18px 18px 8px;margin-bottom:14px}
.card h2{font-size:15px;margin:0 0 12px;color:var(--mute);font-weight:600;text-transform:uppercase;letter-spacing:.6px}
ol{list-style:none;margin:0;padding:0;counter-reset:s}
ol li{counter-increment:s;display:flex;gap:12px;margin-bottom:14px;align-items:flex-start}
ol li:before{content:counter(s);flex:none;width:28px;height:28px;border-radius:50%;background:var(--s2);border:1px solid var(--line);
display:flex;align-items:center;justify-content:center;font-weight:700;font-size:14px}
ul{margin:0;padding:0 0 8px 0;list-style:none}
ul li{padding:6px 0 6px 26px;position:relative}
ul li:before{content:"";position:absolute;left:4px;top:13px;width:10px;height:10px;border-radius:3px;background:#fff;transform:rotate(45deg)}
.note{color:var(--mute);font-size:14px;margin:4px 0 14px}
.warn{display:none;background:#2A1F12;border:1px solid #5A4220;color:#FFD9A0;border-radius:14px;padding:12px 14px;font-size:14px;margin-top:16px}
details{color:var(--mute);font-size:13px;margin:6px 0 14px}
code{display:block;word-break:break-all;background:var(--s2);border-radius:10px;padding:10px;margin-top:8px;color:var(--ink);font-size:12px}
footer{text-align:center;color:var(--mute);font-size:13px;margin-top:22px}
footer a{color:var(--ink)}
</style></head><body><main>
<div class="hero">$icon<h1>${esc(appName)}</h1><p class="tag">${esc(t.tagline)}</p>
<div class="chips"><span class="chip">${esc(meta)}</span></div></div>
<div class="warn" id="w">${esc(t.androidOnly)}</div>
<a class="dl" href="/$fileName" download><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg>${esc(t.download)}</a>
<p class="free">${esc(t.free)}</p>
<div class="card"><h2>${esc(t.stepsTitle)}</h2><ol><li>${esc(t.step1)}</li><li>${esc(t.step2)}</li><li>${esc(t.step3)}</li></ol>
<p class="note">${esc(t.update)}</p></div>
<div class="card"><ul>$features</ul></div>
$checksum
<footer>${esc(t.sharedFrom)}<br>${esc(t.alsoOn)} <a href="https://f-droid.org/packages/cc.skysparkle.matewave/">F-Droid</a> ·
<a href="https://play.google.com/store/apps/details?id=cc.skysparkle.matewave">Google Play</a> ·
<a href="https://github.com/kalarina-bit/Matewave/releases/latest">GitHub</a></footer>
</main>
<script>if(!/Android/i.test(navigator.userAgent)){document.getElementById('w').style.display='block'}</script>
</body></html>"""
    }
}
