package com.kharcha.app.domain

object Categories {
    const val FOOD = "Food"
    const val GROCERIES = "Groceries"
    const val SHOPPING = "Shopping"
    const val TRAVEL = "Travel"
    const val FUEL = "Fuel"
    const val BILLS = "Bills"
    const val SUBSCRIPTIONS = "Subscriptions"
    const val ENTERTAINMENT = "Entertainment"
    const val HEALTH = "Health"
    const val EDUCATION = "Education"
    const val CASH = "Cash"
    const val TRANSFERS = "Transfers"
    const val OTHER = "Other"
    const val INCOME = "Money in"
    const val CARD_PAYMENT = "Card payment"
    const val REFUND = "Refund"
    const val EMI = "EMI"

    /** Default categories offered for spends, with an emoji for quick scanning. */
    val defaults = listOf(
        FOOD to "🍔", GROCERIES to "🛒", SHOPPING to "🛍️", TRAVEL to "🚕", FUEL to "⛽",
        BILLS to "💡", SUBSCRIPTIONS to "🔁", ENTERTAINMENT to "🎬", HEALTH to "💊",
        EDUCATION to "📚", CASH to "💵", TRANSFERS to "↔️", EMI to "🗓️", OTHER to "📦",
    )

    /** Categories set by the app that aren't spending choices. */
    val system = setOf(INCOME, CARD_PAYMENT, REFUND)
}

/** Guesses a category from the merchant name or UPI ID. Learned rules always win over this. */
object Categorizer {

    private val keywords: List<Pair<String, List<String>>> = listOf(
        Categories.FOOD to listOf(
            "swiggy", "zomato", "eatsure", "dominos", "domino", "pizza", "mcdonald", "kfc", "burger", "subway",
            "starbucks", "cafe", "coffee", "chai", "restaurant", "hotel", "dhaba", "kitchen", "biryani", "bakery",
            "haldiram", "barbeque", "food", "eats", "canteen", "mess", "juice", "chaayos", "thirdwave", "blue tokai",
        ),
        Categories.GROCERIES to listOf(
            "blinkit", "zepto", "instamart", "bigbasket", "bbnow", "dmart", "avenue supermarts", "reliance fresh",
            "more retail", "spencer", "jiomart", "grocery", "kirana", "supermarket", "nature basket", "milkbasket", "country delight",
        ),
        Categories.SHOPPING to listOf(
            "amazon", "amzn", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "croma", "reliance digital",
            "decathlon", "ikea", "zara", "h&m", "hm ", "uniqlo", "westside", "lifestyle", "pantaloons", "shoppers stop",
            "lenskart", "firstcry", "snapdeal", "apple", "samsung", "mall", "store", "mart", "retail",
        ),
        Categories.TRAVEL to listOf(
            "uber", "ola", "rapido", "irctc", "railway", "indigo", "interglobe", "air india", "vistara", "akasa", "spicejet",
            "makemytrip", "goibibo", "cleartrip", "yatra", "ixigo", "redbus", "abhibus", "metro", "fastag", "toll",
            "parking", "airbnb", "oyo", "booking.com", "agoda", "blablacar", "namma yatri", "bluesmart",
        ),
        Categories.FUEL to listOf("petrol", "fuel", "hpcl", "hindustan petroleum", "iocl", "indian oil", "bpcl", "bharat petroleum", "shell", "nayara", "jio-bp", "jiobp", "filling station", "service station"),
        Categories.BILLS to listOf(
            "airtel", "jio", "vodafone", " vi ", "vi postpaid", "bsnl", "act fibernet", "hathway", "electricity", "mseb", "mahadiscom",
            "bescom", "tneb", "tangedco", "tata power", "adani electricity", "bses", "gas", "mahanagar gas", "indane",
            "water", "broadband", "recharge", "bill", "postpaid", "maintenance", "rent", "nobroker", "society",
        ),
        Categories.SUBSCRIPTIONS to listOf(
            "netflix", "spotify", "prime video", "amazon prime", "primevideo", "hotstar", "disney", "jiocinema", "sonyliv",
            "zee5", "youtube", "google play", "googleplay", "apple.com", "icloud", "itunes", "chatgpt", "openai",
            "anthropic", "claude", "microsoft", "office 365", "linkedin", "medium", "notion", "canva", "adobe", "cult.fit", "cultfit",
        ),
        Categories.ENTERTAINMENT to listOf("bookmyshow", "pvr", "inox", "cinepolis", "district", "paytm insider", "steam", "playstation", "xbox", "gaming", "club", "pub", "bar ", "brewery", "lounge"),
        Categories.HEALTH to listOf("apollo", "pharmeasy", "1mg", "tata 1mg", "netmeds", "medplus", "pharmacy", "chemist", "medical", "hospital", "clinic", "diagnostic", "lab", "dental", "practo", "gym", "fitness"),
        Categories.EDUCATION to listOf("coursera", "udemy", "cfi", "corporate finance institute", "cfa institute", "kaplan", "schweser", "unacademy", "byju", "college", "university", "institute", "symbiosis", "school", "books", "exam", "fees"),
        Categories.CASH to listOf("atm", "cash withdrawal", "cash wdl", "nfs"),
    )

    fun guess(merchant: String?, vpa: String?): String? {
        val hay = " " + listOfNotNull(merchant, vpa).joinToString(" ").lowercase() + " "
        if (hay.isBlank()) return null
        for ((cat, words) in keywords) {
            if (words.any { it in hay }) return cat
        }
        return null
    }

    /** A stable key for a merchant, so a correction applies to every future spend there. */
    fun merchantKey(merchant: String?, vpa: String?): String? {
        val base = when {
            !merchant.isNullOrBlank() -> merchant
            !vpa.isNullOrBlank() -> vpa.substringBefore('@')
            else -> return null
        }
        val k = base.lowercase()
            .replace(Regex("\\b(pvt|private|ltd|limited|llp|inc|india|technologies|tech|services|retail|stores?)\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
        return k.ifBlank { null }
    }
}
