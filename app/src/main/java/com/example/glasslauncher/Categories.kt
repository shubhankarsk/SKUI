package com.example.glasslauncher

/** The App Library's names, as iOS has them. The first line whose words an app contains decides. */
private val byName = listOf(
    "Health & Fitness" to "health|fitness|strava|workout|medic|pharm|doctor|wellbeing|yoga",
    "Shopping & Food" to "shop|store\\.app|amazon|flipkart|myntra|blinkit|zepto|instamart|swiggy|zomato|mcdeliver|" +
        "dominos|jfl|pizza|food|grocer|bigbasket|meesho|lenskart|ebay",
    "Travel" to "uber|\\bola\\b|rapido|irctc|railone|railway|indigo|goindigo|airline|flight|makemytrip|agoda|booking|airbnb|" +
        "\\.maps|earth|travel|whereismytrain|metro",
    "Productivity & Finance" to "chatgpt|openai|anthropic|\\bclaude\\b|\\bgemini\\b|apps\\.bard|copilot|perplexity|\\bgrok\\b|deepseek|mistral|bank|\\bpay|pay\\b|paytm|phonepe|payzapp|paisa|wallet|kuvera|zerodha|groww|invest|" +
        "mutual|finance|hdfc|\\bsbi|icici|cards|docs|sheets|excel|\\bword\\b|powerpoint|office|\\bnotes?\\b|\\bkeep|calendar|onedrive|" +
        "drive|outlook|gmail|email|\\bgm\\b|teams|slack|linkedin|naukri|notebook|reminder|acrobat|adobe\\.reader|scanner",
    "Social" to "whatsapp|telegram|instagram|facebook|messeng|discord|reddit|twitter|snapchat|signal|messaging|dialer|" +
        "incallui|contacts|\\bphone\\b|messages|meetings|\\bmeet\\b|tachyon",
    "Creativity" to "camera|photo|gallery|studio|editor|canva|lightroom|snapseed|creative|sketch|draw|pinterest",
    "Entertainment" to "youtube|netflix|hotstar|spotify|music|video|\\btv\\b|vlc|lastwave|bookmyshow|bms\\.bmsapp|podcast|jbl|stream",
    "Information & Reading" to "news|hindu|times|book|reader|kindle|wiki|dictionary|weather|browser|chrome|brave|edge|firefox",
    "Education" to "learn|\\bclass|school|university|rodha|desmos|duolingo|yousician|\\bexams?\\b|study|course",
    "Games" to "games?\\b|sudoku|puzzle|chess|ludo|riot",
    "Utilities" to "settings|clock|calculator|files|recorder|security|vpn|tools?\\b|launcher|widget|theme|wifi|clean|" +
        "backup|switch|members|bixby|authenticator|assistant|\\btips|find|wear|routine|sound|keyboard|microg|dynamicspot|device"
).map { (name, words) -> name to Regex(words) }

/** The name of a new folder, as iOS suggests it: what its apps are for. [taken] are the names of the other folders. */
fun folderName(kinds: List<String>, taken: Set<String>): String {
    val names = kinds.filter { it != "Other" }.map { if (it == "Information & Reading") "Reading" else it.substringBefore(" & ") }
    return names.firstOrNull { it !in taken } ?: names.firstOrNull() ?: "Folder"
}

/** Where an app belongs. What its maker says comes first, where that is precise, then its name. */
fun categoryOf(packageName: String, label: String, category: Int): String {
    when (category) {
        0 -> return "Games"
        1, 2 -> return "Entertainment"
        6 -> return "Travel"
    }
    val words = "$packageName $label".lowercase()
    byName.firstOrNull { it.second.containsMatchIn(words) }?.let { return it.first }
    return when (category) {
        3 -> "Creativity"
        4 -> "Social"
        5 -> "Information & Reading"
        7 -> "Productivity & Finance"
        8 -> "Utilities"
        else -> if (packageName.startsWith("com.sec.") || packageName.startsWith("com.samsung.") ||
            packageName.startsWith("com.android.")) "Utilities" else "Other"
    }
}
