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
        row("KY", KanaGroup.YOON, "キャ:kya", "キュ:kyu", "キョ:kyo"),
        row("SH", KanaGroup.YOON, "シャ:sha:sya", "シュ:shu:syu", "ショ:sho:syo"),
        row("CH", KanaGroup.YOON, "チャ:cha:tya|cya", "チュ:chu:tyu|cyu", "チョ:cho:tyo|cyo"),
        row("NY", KanaGroup.YOON, "ニャ:nya", "ニュ:nyu", "ニョ:nyo"),
        row("HY", KanaGroup.YOON, "ヒャ:hya", "ヒュ:hyu", "ヒョ:hyo"),
        row("MY", KanaGroup.YOON, "ミャ:mya", "ミュ:myu", "ミョ:myo"),
        row("RY", KanaGroup.YOON, "リャ:rya", "リュ:ryu", "リョ:ryo"),
        row("GY", KanaGroup.YOON, "ギャ:gya", "ギュ:gyu", "ギョ:gyo"),
        row("J", KanaGroup.YOON, "ジャ:ja:zya|jya", "ジュ:ju:zyu|jyu", "ジョ:jo:zyo|jyo"),
        row("BY", KanaGroup.YOON, "ビャ:bya", "ビュ:byu", "ビョ:byo"),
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
    sokuon = "ッ",
    choon = "ー",
    strokesResource = "/katakana_strokes.txt",
    /*
     * Loanwords in their usual spelling, ordered by the lesson that unlocks them. They use catalogue kana, the small ッ
     * and the long-vowel mark ー, but no small vowels (ティ, ファ) or ヴ, which the lessons don't teach. Word ids are
     * permanent.
     */
    wordSpecs = listOf(
        // K-row
        "kokoa:ココア", "keeki:ケーキ", "kukkii:クッキー",
        // S-row
        "aisu:アイス", "sukii:スキー", "soosu:ソース", "sakkaa:サッカー", "uisukii:ウイスキー",
        // T-row
        "tesuto:テスト", "suutsu:スーツ", "sukaato:スカート", "seetaa:セーター", "shiitsu:シーツ", "takushii:タクシー", "toosuto:トースト",
        "chiketto:チケット", "suitchi:スイッチ", "kooto:コート",
        // N-row
        "nekutai:ネクタイ", "tenisu:テニス", "nooto:ノート", "netto:ネット", "kanuu:カヌー",
        // H-row
        "koohii:コーヒー", "naifu:ナイフ", "haato:ハート", "hotchikisu:ホッチキス",
        // M-row
        "tomato:トマト", "anime:アニメ", "hamu:ハム", "masuku:マスク", "matchi:マッチ", "chiimu:チーム",
        // Y-row
        "yotto:ヨット", "taiya:タイヤ",
        // R-row
        "hoteru:ホテル", "kamera:カメラ", "koara:コアラ", "toire:トイレ", "amerika:アメリカ", "furuutsu:フルーツ", "miruku:ミルク",
        "meeru:メール", "yuuro:ユーロ", "taoru:タオル", "roketto:ロケット", "ruuru:ルール", "kurisumasu:クリスマス", "karee:カレー",
        "hiiroo:ヒーロー", "uuru:ウール", "herumetto:ヘルメット",
        // W-row & N
        "meron:メロン", "eakon:エアコン", "kitchin:キッチン", "tento:テント", "inku:インク", "tonneru:トンネル", "hankachi:ハンカチ",
        "marason:マラソン", "mishin:ミシン", "raamen:ラーメン", "raion:ライオン", "resutoran:レストラン", "remon:レモン", "rimokon:リモコン",
        "kaaten:カーテン", "airon:アイロン", "wain:ワイン",
        // G-row
        "yooguruto:ヨーグルト", "gamu:ガム", "gitaa:ギター", "geemu:ゲーム", "gorufu:ゴルフ", "gorira:ゴリラ",
        // Z-row
        "rajio:ラジオ", "yuuzaa:ユーザー", "orenji:オレンジ", "zero:ゼロ", "saizu:サイズ", "sooseeji:ソーセージ",
        // D-row
        "nuudoru:ヌードル", "dansu:ダンス", "doa:ドア", "doonatsu:ドーナツ", "sarada:サラダ", "heddohon:ヘッドホン", "hottodoggu:ホットドッグ",
        "kaado:カード", "sandoitchi:サンドイッチ", "deeta:データ",
        // B-row
        "terebi:テレビ", "banana:バナナ", "robotto:ロボット", "arubaito:アルバイト", "konbini:コンビニ", "zubon:ズボン", "beddo:ベッド",
        "basu:バス", "bataa:バター", "baggu:バッグ", "baiku:バイク", "biru:ビル", "biiru:ビール", "teeburu:テーブル", "benchi:ベンチ",
        "booru:ボール", "botan:ボタン", "erebeetaa:エレベーター", "hanbaagaa:ハンバーガー", "buutsu:ブーツ",
        // P-row
        "pan:パン", "pen:ペン", "piano:ピアノ", "koppu:コップ", "yooroppa:ヨーロッパ", "pasokon:パソコン", "pengin:ペンギン", "depaato:デパート",
        "panda:パンダ", "toranpu:トランプ", "puuru:プール", "purezento:プレゼント", "supuun:スプーン", "suupu:スープ", "supootsu:スポーツ",
        "pasuta:パスタ", "piza:ピザ", "posuto:ポスト", "poketto:ポケット", "poppukoon:ポップコーン", "kappu:カップ", "furaipan:フライパン",
        "petto:ペット",
        // KY, SH
        "shatsu:シャツ", "manshon:マンション", "kyabetsu:キャベツ", "kyanpu:キャンプ", "baabekyuu:バーベキュー", "shawaa:シャワー",
        "shanpuu:シャンプー",
        // CH, NY
        "nyuusu:ニュース", "chokoreeto:チョコレート", "shichuu:シチュー", "menyuu:メニュー", "kechappu:ケチャップ",
        // HY, MY
        "myuujikaru:ミュージカル",
        // RY, GY
        "ryukku:リュック",
        // J, BY
        "jamu:ジャム", "juusu:ジュース", "jaketto:ジャケット", "jogingu:ジョギング", "pajama:パジャマ",
        // PY
        "konpyuutaa:コンピューター",
    ),
)
