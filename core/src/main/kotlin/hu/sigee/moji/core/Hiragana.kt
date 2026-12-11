package hu.sigee.moji.core

/** Hiragana: the HiraLearn app's script. Its words are native Japanese words, as hiragana is used for them. */
object Hiragana : KanaScript(
    name = "hiragana",
    rows = listOf(
        row("Vowels", KanaGroup.BASIC, "あ:a", "い:i", "う:u", "え:e", "お:o"),
        row("K-row", KanaGroup.BASIC, "か:ka", "き:ki", "く:ku", "け:ke", "こ:ko"),
        row("S-row", KanaGroup.BASIC, "さ:sa", "し:shi:si", "す:su", "せ:se", "そ:so"),
        row("T-row", KanaGroup.BASIC, "た:ta", "ち:chi:ti", "つ:tsu:tu", "て:te", "と:to"),
        row("N-row", KanaGroup.BASIC, "な:na", "に:ni", "ぬ:nu", "ね:ne", "の:no"),
        row("H-row", KanaGroup.BASIC, "は:ha", "ひ:hi", "ふ:fu:hu", "へ:he", "ほ:ho"),
        row("M-row", KanaGroup.BASIC, "ま:ma", "み:mi", "む:mu", "め:me", "も:mo"),
        row("Y-row", KanaGroup.BASIC, "や:ya", "ゆ:yu", "よ:yo"),
        row("R-row", KanaGroup.BASIC, "ら:ra", "り:ri", "る:ru", "れ:re", "ろ:ro"),
        row("W-row & N", KanaGroup.BASIC, "わ:wa", "を:wo:o", "ん:n:nn"),
        row("G-row", KanaGroup.DAKUTEN, "が:ga", "ぎ:gi", "ぐ:gu", "げ:ge", "ご:go"),
        row("Z-row", KanaGroup.DAKUTEN, "ざ:za", "じ:ji:zi", "ず:zu", "ぜ:ze", "ぞ:zo"),
        row("D-row", KanaGroup.DAKUTEN, "だ:da", "ぢ:ji:di|#di", "づ:zu:du|#du", "で:de", "ど:do"),
        row("B-row", KanaGroup.DAKUTEN, "ば:ba", "び:bi", "ぶ:bu", "べ:be", "ぼ:bo"),
        row("P-row", KanaGroup.DAKUTEN, "ぱ:pa", "ぴ:pi", "ぷ:pu", "ぺ:pe", "ぽ:po"),
        row("KY", KanaGroup.YOON, "きゃ:kya", "きゅ:kyu", "きょ:kyo"),
        row("SH", KanaGroup.YOON, "しゃ:sha:sya", "しゅ:shu:syu", "しょ:sho:syo"),
        row("CH", KanaGroup.YOON, "ちゃ:cha:tya|cya", "ちゅ:chu:tyu|cyu", "ちょ:cho:tyo|cyo"),
        row("NY", KanaGroup.YOON, "にゃ:nya", "にゅ:nyu", "にょ:nyo"),
        row("HY", KanaGroup.YOON, "ひゃ:hya", "ひゅ:hyu", "ひょ:hyo"),
        row("MY", KanaGroup.YOON, "みゃ:mya", "みゅ:myu", "みょ:myo"),
        row("RY", KanaGroup.YOON, "りゃ:rya", "りゅ:ryu", "りょ:ryo"),
        row("GY", KanaGroup.YOON, "ぎゃ:gya", "ぎゅ:gyu", "ぎょ:gyo"),
        row("J", KanaGroup.YOON, "じゃ:ja:zya|jya", "じゅ:ju:zyu|jyu", "じょ:jo:zyo|jyo"),
        row("BY", KanaGroup.YOON, "びゃ:bya", "びゅ:byu", "びょ:byo"),
        row("PY", KanaGroup.YOON, "ぴゃ:pya", "ぴゅ:pyu", "ぴょ:pyo"),
    ),
    /*
     * Groups of kana that learners commonly mix up because they look alike. Used to pick
     * tricky distractors, so the learner has to actually tell them apart.
     */
    lookAlikeGroups = listOf(
        "あおめぬ", "ぬめね", "ねれわ", "るろ", "さちきら", "はほけ", "いこりに", "うつらろ",
        "くへし", "まもほ", "そて", "たなに", "むす", "われね", "しつ", "ゆよ", "かや", "けは",
    ),
    voicedBase = mapOf(
        "が" to "か", "ぎ" to "き", "ぐ" to "く", "げ" to "け", "ご" to "こ",
        "ざ" to "さ", "じ" to "し", "ず" to "す", "ぜ" to "せ", "ぞ" to "そ",
        "だ" to "た", "ぢ" to "ち", "づ" to "つ", "で" to "て", "ど" to "と",
        "ば" to "は", "び" to "ひ", "ぶ" to "ふ", "べ" to "へ", "ぼ" to "ほ",
        "ぱ" to "は", "ぴ" to "ひ", "ぷ" to "ふ", "ぺ" to "へ", "ぽ" to "ほ",
    ),
    sokuon = "っ",
    // Native words don't use the long-vowel mark (おかあさん, not おかーさん).
    choon = null,
    strokesResource = "/hiragana_strokes.txt",
    /*
     * Ordered roughly by the lesson that unlocks them. Words use only catalogue kana and the small っ, so every word can
     * be read with what the lessons teach. Word ids are permanent.
     */
    wordSpecs = listOf(
        // Vowels
        "ai:あい", "ie:いえ", "ue:うえ", "ao:あお", "iie:いいえ",
        // K
        "aka:あか", "aki:あき", "eki:えき", "kao:かお", "koe:こえ", "ike:いけ", "koko:ここ", "kuuki:くうき", "kikai:きかい", "oka:おか",
        // S
        "sushi:すし", "asa:あさ", "isu:いす", "ushi:うし", "shio:しお", "kasa:かさ", "ashi:あし", "sekai:せかい", "okashi:おかし",
        "suika:すいか", "soko:そこ",
        // T
        "tako:たこ", "kutsu:くつ", "tsukue:つくえ", "kuchi:くち", "tsuki:つき", "soto:そと", "tokei:とけい", "taiko:たいこ",
        "chikatetsu:ちかてつ", "ichi:いち", "kita:きた",
        // N
        "neko:ねこ", "inu:いぬ", "sakana:さかな", "natsu:なつ", "niku:にく", "nani:なに", "naka:なか", "okane:おかね", "anata:あなた",
        "kinoko:きのこ", "kuni:くに",
        // H
        "hana:はな", "hito:ひと", "fune:ふね", "hoshi:ほし", "hashi:はし", "hikouki:ひこうき", "fuku:ふく", "hako:はこ", "hone:ほね",
        "heso:へそ",
        // M
        "mimi:みみ", "mushi:むし", "momo:もも", "atama:あたま", "umi:うみ", "kuma:くま", "namae:なまえ", "ame:あめ", "mise:みせ",
        "musume:むすめ", "kami:かみ",
        // Y
        "yama:やま", "yuki:ゆき", "fuyu:ふゆ", "heya:へや", "yasai:やさい", "yume:ゆめ", "yasumi:やすみ",
        // R
        "sakura:さくら", "kuruma:くるま", "tori:とり", "yoru:よる", "haru:はる", "sora:そら", "iro:いろ", "kusuri:くすり", "furo:ふろ",
        "risu:りす", "rekishi:れきし",
        // W & N
        "watashi:わたし", "kawa:かわ", "niwa:にわ", "wani:わに", "hon:ほん", "mikan:みかん", "tenki:てんき", "sensei:せんせい",
        "nihon:にほん", "honya:ほんや",
        // G
        "kagi:かぎ", "gohan:ごはん", "megane:めがね", "tamago:たまご", "ringo:りんご", "eigo:えいご", "hiragana:ひらがな",
        "usagi:うさぎ", "ginkou:ぎんこう", "kagami:かがみ",
        // Z
        "kaze:かぜ", "mizu:みず", "chizu:ちず", "zou:ぞう", "jikan:じかん", "shizuka:しずか", "naze:なぜ",
        // D (ぢ and づ get their own ids, like their cards)
        "mado:まど", "karada:からだ", "denwa:でんわ", "tomodachi:ともだち", "doko:どこ", "daigaku:だいがく", "hanadi:はなぢ",
        "mikaduki:みかづき",
        // B
        "kaban:かばん", "yubi:ゆび", "buta:ぶた", "kabe:かべ", "boushi:ぼうし", "ebi:えび", "soba:そば", "tabemono:たべもの",
        // P
        "tenpura:てんぷら", "sanpo:さんぽ", "enpitsu:えんぴつ", "kanpai:かんぱい", "shinpai:しんぱい", "pikapika:ぴかぴか",
        // KY, SH
        "kyou:きょう", "shashin:しゃしん", "isha:いしゃ", "kyaku:きゃく", "shukudai:しゅくだい", "densha:でんしゃ", "kaisha:かいしゃ",
        "shouyu:しょうゆ", "toshokan:としょかん", "kyuuri:きゅうり",
        // CH, NY
        "ocha:おちゃ", "chawan:ちゃわん", "chuui:ちゅうい", "choucho:ちょうちょ", "chuugoku:ちゅうごく", "konnyaku:こんにゃく",
        // HY, MY
        "hyaku:ひゃく", "myouji:みょうじ", "hyoutan:ひょうたん", "myaku:みゃく",
        // RY, GY
        "ryouri:りょうり", "ryuu:りゅう", "gyuunyuu:ぎゅうにゅう", "ryokou:りょこう", "gyouza:ぎょうざ", "kingyo:きんぎょ",
        // J, BY
        "juu:じゅう", "jouzu:じょうず", "byouin:びょういん", "jisho:じしょ", "sanbyaku:さんびゃく",
        // PY
        "pyonpyon:ぴょんぴょん",
        // With the small っ (added later, so they come after the words above)
        "kitte:きって", "kitto:きっと", "nikki:にっき", "mittsu:みっつ", "motto:もっと", "yottsu:よっつ", "sekken:せっけん", "kekkon:けっこん",
        "gakkou:がっこう", "zasshi:ざっし", "kippu:きっぷ", "happa:はっぱ", "shippo:しっぽ", "ippai:いっぱい", "issho:いっしょ", "chotto:ちょっと",
    ),
)
