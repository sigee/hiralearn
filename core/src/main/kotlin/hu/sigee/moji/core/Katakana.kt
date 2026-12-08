package hu.sigee.moji.core

/**
 * Katakana: the KataLearn app's script, in the same lessons as [Hiragana] (same ids for the same sounds). Its words are
 * loanwords, as katakana is used for them.
 */
object Katakana : KanaScript(
    name = "katakana",
    rows = listOf(
        row("Vowels", KanaGroup.BASIC, "ア:a", "イ:i", "ウ:u", "エ:e", "オ:o"),
        row("K-row", KanaGroup.BASIC, "カ:ka", "キ:ki", "ク:ku", "ケ:ke", "コ:ko"),
        row("S-row", KanaGroup.BASIC, "サ:sa", "シ:shi:si", "ス:su", "セ:se", "ソ:so"),
        row("T-row", KanaGroup.BASIC, "タ:ta", "チ:chi:ti", "ツ:tsu:tu", "テ:te", "ト:to"),
        row("N-row", KanaGroup.BASIC, "ナ:na", "ニ:ni", "ヌ:nu", "ネ:ne", "ノ:no"),
        row("H-row", KanaGroup.BASIC, "ハ:ha", "ヒ:hi", "フ:fu:hu", "ヘ:he", "ホ:ho"),
        row("M-row", KanaGroup.BASIC, "マ:ma", "ミ:mi", "ム:mu", "メ:me", "モ:mo"),
        row("Y-row", KanaGroup.BASIC, "ヤ:ya", "ユ:yu", "ヨ:yo"),
        row("R-row", KanaGroup.BASIC, "ラ:ra", "リ:ri", "ル:ru", "レ:re", "ロ:ro"),
        row("W-row & N", KanaGroup.BASIC, "ワ:wa", "ヲ:wo:o", "ン:n:nn"),
        row("G-row", KanaGroup.DAKUTEN, "ガ:ga", "ギ:gi", "グ:gu", "ゲ:ge", "ゴ:go"),
        row("Z-row", KanaGroup.DAKUTEN, "ザ:za", "ジ:ji:zi", "ズ:zu", "ゼ:ze", "ゾ:zo"),
        row("D-row", KanaGroup.DAKUTEN, "ダ:da", "ヂ:ji:di|#di", "ヅ:zu:du|#du", "デ:de", "ド:do"),
        row("B-row", KanaGroup.DAKUTEN, "バ:ba", "ビ:bi", "ブ:bu", "ベ:be", "ボ:bo"),
        row("P-row", KanaGroup.DAKUTEN, "パ:pa", "ピ:pi", "プ:pu", "ペ:pe", "ポ:po"),
        row("KY & SH", KanaGroup.YOON, "キャ:kya", "キュ:kyu", "キョ:kyo", "シャ:sha:sya", "シュ:shu:syu", "ショ:sho:syo"),
        row("CH & NY", KanaGroup.YOON, "チャ:cha:tya|cya", "チュ:chu:tyu|cyu", "チョ:cho:tyo|cyo", "ニャ:nya", "ニュ:nyu", "ニョ:nyo"),
        row("HY & MY", KanaGroup.YOON, "ヒャ:hya", "ヒュ:hyu", "ヒョ:hyo", "ミャ:mya", "ミュ:myu", "ミョ:myo"),
        row("RY & GY", KanaGroup.YOON, "リャ:rya", "リュ:ryu", "リョ:ryo", "ギャ:gya", "ギュ:gyu", "ギョ:gyo"),
        row("J & BY", KanaGroup.YOON, "ジャ:ja:zya|jya", "ジュ:ju:zyu|jyu", "ジョ:jo:zyo|jyo", "ビャ:bya", "ビュ:byu", "ビョ:byo"),
        row("PY", KanaGroup.YOON, "ピャ:pya", "ピュ:pyu", "ピョ:pyo"),
    ),
    /*
     * Groups of kana that learners commonly mix up because they look alike (シ/ツ/ソ/ン is the classic). Used to pick
     * tricky distractors, so the learner has to actually tell them apart.
     */
    lookAlikeGroups = listOf(
        "シツソン", "ソリ", "クケタ", "ウワフ", "フヲラ", "コユロ", "ルレ", "チテ", "アマ", "スヌ", "セサヤ", "ナメ",
        "キチ", "ホオネ", "ヨユ", "ノソ",
    ),
    voicedBase = mapOf(
        "ガ" to "カ", "ギ" to "キ", "グ" to "ク", "ゲ" to "ケ", "ゴ" to "コ",
        "ザ" to "サ", "ジ" to "シ", "ズ" to "ス", "ゼ" to "セ", "ゾ" to "ソ",
        "ダ" to "タ", "ヂ" to "チ", "ヅ" to "ツ", "デ" to "テ", "ド" to "ト",
        "バ" to "ハ", "ビ" to "ヒ", "ブ" to "フ", "ベ" to "ヘ", "ボ" to "ホ",
        "パ" to "ハ", "ピ" to "ヒ", "プ" to "フ", "ペ" to "ヘ", "ポ" to "ホ",
    ),
    // No stroke data yet: until katakana_strokes.txt is generated from KanjiVG, writing is asked as multiple choice.
    strokesResource = null,
    /*
     * Loanwords, ordered roughly by the lesson that unlocks them. Only catalogue kana for now (no small ッ, no ー), which
     * leaves out most loanwords until the catalogue has them. Word ids are permanent.
     */
    wordSpecs = listOf(
        "aisu:アイス", "kokoa:ココア", "tesuto:テスト", "nekutai:ネクタイ", "tomato:トマト", "hoteru:ホテル", "kamera:カメラ",
        "meron:メロン", "rajio:ラジオ", "terebi:テレビ", "banana:バナナ", "pan:パン", "pen:ペン", "piano:ピアノ",
        "shatsu:シャツ", "jamu:ジャム",
    ),
)
