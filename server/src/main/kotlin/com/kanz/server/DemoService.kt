package com.kanz.server

import com.kanz.core.*
import java.time.*
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/**
 * Every visitor gets a private copy of the demo customer, deleted after 24 hours.
 * All dates are counted back from now, so the history always looks current.
 */
class DemoService(private val config: Config, private val db: Db, private val ledger: Ledger, private val access: Access, private val auth: AuthService, private val cards: CardService, private val goals: GoalService, private val bills: BillService, private val notices: NoticeService, private val limiter: RateLimiter) {
    val available get() = config.demoEmail != null && config.demoPassword != null

    /** Creates or updates the public login. The flag marks it, not its address. */
    suspend fun prepareTemplate() {
        val email = config.demoEmail?.lowercase() ?: return
        val hash = Hasher.hash(config.demoPassword ?: return)
        db.tx {
            if (Users.update({ Users.isDemoTemplate eq true }) { it[Users.email] = email; it[passwordHash] = hash } == 0) Users.insert {
                it[id] = Ids.new(); it[kanzId] = Ids.kanzId(); it[name] = "Demo"; it[Users.email] = email; it[passwordHash] = hash; it[emailVerified] = true; it[isDemo] = true; it[isDemoTemplate] = true; it[createdAt] = ledger.now().db()
            }
        }
    }

    suspend fun visit(request: DemoRequest, client: String): SignedIn {
        if (!available) refuse(ErrorCode.NOT_FOUND)
        limiter.check("demo", client, 10, Duration.ofHours(1))
        limiter.check("demo-all", "all", 200, Duration.ofDays(1))
        val arabic = request.language == "ar"
        return db.tx {
            val group = Ids.new()
            val me = person(group, if (arabic) "ليان الشمري" else "Layan Alshammari", arabic)
            val friend = person(group, if (arabic) "ماجد القحطاني" else "Majed Alqahtani", arabic)
            history(me, friend, arabic)
            audit(me, "DEMO_VISIT", client)
            auth.newSession(me, request.device)
        }
    }

    private fun person(group: String, name: String, arabic: Boolean): String {
        val userId = Ids.new()
        Users.insert {
            it[id] = userId; it[kanzId] = Ids.kanzId(); it[Users.name] = name; it[email] = "demo-$userId@kanz.test"; it[passwordHash] = "2\$19456\$AAAA\$AAAA"; it[emailVerified] = true
            it[language] = if (arabic) "ar" else "en"; it[isDemo] = true; it[demoGroup] = group; it[demoExpiresAt] = ledger.now().plus(Duration.ofHours(24)).db(); it[createdAt] = ledger.now().db()
        }
        auth.openAccount(userId)
        return userId
    }

    private fun history(me: String, friend: String, ar: Boolean) {
        val zone = ZoneId.of("Asia/Riyadh"); val now = ledger.now(); val today = now.atZone(zone).toLocalDate()
        val main = access.mainAccount(me); val friendMain = access.mainAccount(friend)
        val myName = nameOf(me); val friendName = nameOf(friend)
        val card = Cards.select(Cards.id).where { (Cards.userId eq me) and (Cards.isMain eq true) }.single()[Cards.id]
        val online = cards.issue(me, main, if (ar) "التسوق" else "Online", CardColor.SAFFRON, Money.riyals(1_500), main = false)
        fun t(en: String, arabic: String) = if (ar) arabic else en
        fun at(date: LocalDate, hour: Int, minute: Int): Instant = date.atTime(hour, minute).atZone(zone).toInstant()

        data class Event(val at: Instant, val posting: Posting)
        val events = mutableListOf<Event>()
        fun add(at: Instant, posting: Posting) { if (at < now) events += Event(at, posting) }
        fun outside(at: Instant, kind: TxKind, category: Category, amount: Money, title: String, icon: BillerKind? = null, detail: String? = null, cardId: String? = null, account: String = main, by: String = me) =
            add(at, Posting(kind, category, listOf(Line(account, -amount, title), Line(OUTSIDE, amount, title)), by, null, icon, detail, cardId))

        val family = access.open(AccountKind.FAMILY, "", me)
        Members.insert { it[accountId] = family; it[userId] = friend; it[role] = FamilyRole.FULL.name; it[addedAt] = now.db() }
        val trip = goals.insert(me, SaveGoalRequest(t("Desert trip", "رحلة الصحراء"), GoalPhoto.TRIP, Money.riyals(6_000), 10))
        val rainy = goals.insert(me, SaveGoalRequest(t("Rainy day", "للطوارئ"), GoalPhoto.EMERGENCY, Money.riyals(15_000), 24))
        // Both save on the 2nd of every month, as their history shows.
        Goals.update({ Goals.userId eq me }) { it[autoSave] = true; it[autoDay] = 2; it[nextRun] = YearMonth.from(today).let { m -> if (today.dayOfMonth < 2) m else m.plusMonths(1) }.atDay(2) }
        val goalAccounts = Goals.selectAll().where { Goals.userId eq me }.associate { it[Goals.id] to it[Goals.accountId] }
        fun save(at: Instant, goal: String, name: String, riyals: Long) = add(at, Posting(TxKind.GOAL_IN, Category.SAVING, listOf(Line(main, -Money.riyals(riyals), name), Line(goalAccounts.getValue(goal), Money.riyals(riyals), name)), me, detail = "AUTO"))

        val power = biller(me, t("Shuaa Power", "شعاع للكهرباء"), BillerKind.ELECTRICITY, "3018", 24, false)
        val water = biller(me, t("Ghadeer Water", "غدير للمياه"), BillerKind.WATER, "7741", 26, false)
        val fiber = biller(me, t("Madar Fiber", "مدار فايبر"), BillerKind.INTERNET, "5520", 3, true)
        val rent = biller(me, t("Apartment rent", "إيجار الشقة"), BillerKind.RENT, null, 6, true)

        val paid = mutableListOf<Triple<String, Instant, Posting>>()
        fun paidBill(billerId: String, amount: Money, due: LocalDate, usage: String?, at: Instant, title: String, kind: BillerKind, category: Category = Category.BILLS, detail: String? = null) {
            if (at < now) paid += Triple(bills.insertBill(billerId, amount, due, usage), at, Posting(TxKind.BILL, category, listOf(Line(main, -amount, title), Line(OUTSIDE, amount, title)), me, icon = kind, detail = detail))
        }

        val thisMonth = YearMonth.from(today)
        val powerBills = listOf("412.60", "438.25", "366.90", "287.40", "231.75", "205.30")
        for (back in 5L downTo 0L) {
            val month = thisMonth.minusMonths(back); val i = (5 - back).toInt()
            fun day(d: Int, h: Int, m: Int) = at(month.dayOrLast(d), h, m)
            add(day(1, 8, 0), Posting(TxKind.ADD_MONEY, Category.INCOME, listOf(Line(FUNDING, -Money.riyals(11_500), ""), Line(main, Money.riyals(11_500), t("Salary", "الراتب"))), me))
            add(day(1, 9, 0), Posting(TxKind.ADD_MONEY, Category.INCOME, listOf(Line(FUNDING, -Money.riyals(2_000), ""), Line(family, Money.riyals(2_000), "")), me))
            save(day(2, 6, 0), trip, t("Desert trip", "رحلة الصحراء"), 600)
            save(day(2, 6, 1), rainy, t("Rainy day", "للطوارئ"), 625)
            paidBill(rent, "2600".sar, month.dayOrLast(7), null, day(6, 10, 0), t("Apartment rent", "إيجار الشقة"), BillerKind.RENT, Category.RENT)
            paidBill(fiber, "287.50".sar, month.dayOrLast(4), null, day(3, 10, 0), t("Madar Fiber", "مدار فايبر"), BillerKind.INTERNET, detail = "AUTO")
            for (w in 0..3) {
                outside(day(4 + w * 7, 19, 12 + w * 9), TxKind.PURCHASE, Category.GROCERIES, listOf("214.35", "168.90", "245.10", "187.65")[(w + i) % 4].sar, t("Sidra Market", "أسواق السدرة"), detail = "CONTACTLESS", cardId = card)
                outside(day(5 + w * 7, 20, 40 - w * 5), TxKind.PURCHASE, Category.EATING_OUT, listOf("86.00", "124.50", "58.75", "97.25")[(w + i) % 4].sar, t("Zaytoun Kitchen", "مطبخ زيتون"), detail = "CONTACTLESS", cardId = card)
                outside(day(3 + w * 7, 8, 20 + w * 6), TxKind.PURCHASE, Category.EATING_OUT, listOf("19.00", "24.00", "17.50", "21.00")[(w + i) % 4].sar, t("Qamar Coffee", "قهوة قمر"), detail = "CONTACTLESS", cardId = card)
                outside(day(2 + w * 7, 17, 5 + w * 8), TxKind.PURCHASE, Category.TRANSPORT, listOf("92.00", "104.00", "88.00", "97.00")[(w + i) % 4].sar, t("Wahat Fuel", "محطة الواحات"), detail = "CONTACTLESS", cardId = card)
            }
            outside(day(12, 21, 30), TxKind.PURCHASE, Category.SHOPPING, listOf("349.00", "129.00", "275.00", "189.00", "412.00", "159.00")[i].sar, t("Nasij Store", "متجر نسيج"), detail = "ONLINE", cardId = online)
            outside(day(15, 12, 0), TxKind.TOP_UP, Category.TOP_UP, "100".sar, t("Sada Telecom", "صدى للاتصالات"), BillerKind.MOBILE)
            outside(day(17, 18, 45), TxKind.PURCHASE, Category.GROCERIES, listOf("310.20", "268.40", "295.75", "322.10", "254.60", "288.30")[i].sar, t("Sidra Market", "أسواق السدرة"), account = family, by = friend)
            val transfer = Money.riyals(listOf(150L, 300, 120, 200, 450, 200)[i])
            add(day(9, 20, 15), Posting(TxKind.TRANSFER, Category.TRANSFER, listOf(Line(main, -transfer, friendName, friend), Line(friendMain, transfer, myName, me)), me))
            if (i % 2 == 0) add(day(20, 13, 5), Posting(TxKind.TRANSFER, Category.TRANSFER, listOf(Line(friendMain, -Money.riyals(120), myName, me), Line(main, Money.riyals(120), friendName, friend)), friend))
            if (back > 0) {
                paidBill(power, powerBills[i].sar, month.dayOrLast(24), "${980 - i * 95} kWh", day(23, 9, 0), t("Shuaa Power", "شعاع للكهرباء"), BillerKind.ELECTRICITY)
                paidBill(water, Money(6_800L + i * 415), month.dayOrLast(26), null, day(25, 9, 0), t("Ghadeer Water", "غدير للمياه"), BillerKind.WATER)
            }
        }
        add(now.minus(Duration.ofDays(160)), Posting(TxKind.ADD_MONEY, Category.INCOME, listOf(Line(FUNDING, -Money.riyals(5_000), ""), Line(friendMain, Money.riyals(5_000), "")), friend))
        events.forEach { ledger.write(it.posting, it.at) }
        paid.forEach { (billId, at, posting) ->
            val tx = ledger.write(posting, at)
            Bills.update({ Bills.id eq billId }) { it[transactionId] = tx; it[paidAt] = at.db() }
        }

        // Bills that are still open, always a few days from today.
        bills.insertBill(power, "205.30".sar, today.plusDays(1), "505 kWh")
        bills.insertBill(water, "88.75".sar, today.plusDays(4), null)
        bills.insertBill(fiber, "287.50".sar, today.plusDays(6), null)
        bills.insertBill(rent, "2600".sar, today.plusDays(16), null)
        Billers.update({ Billers.id eq fiber }) { it[autoPay] = true }

        listOf(Category.GROCERIES to 1_000L, Category.EATING_OUT to 400L, Category.TRANSPORT to 500L, Category.SHOPPING to 600L).forEach { (c, limit) ->
            Budgets.insert { it[userId] = me; it[category] = c.name; it[amount] = Money.riyals(limit).halalas }
        }
        Documents.insert { it[id] = Ids.new(); it[userId] = me; it[kind] = DocumentKind.PASSPORT.name; it[person] = myName; it[expiry] = today.plusDays(41); it[fee] = 30_000; it[years] = 5; it[longFee] = 60_000; it[longYears] = 10; it[deliveryFee] = 3_000; it[createdAt] = now.db() }
        Documents.insert { it[id] = Ids.new(); it[userId] = me; it[kind] = DocumentKind.VEHICLE_REGISTRATION.name; it[person] = myName; it[expiry] = today.plusDays(55); it[fee] = 10_000; it[years] = 1; it[createdAt] = now.db() }
        Fines.insert { it[id] = Ids.new(); it[userId] = me; it[kind] = FineKind.PARKING.name; it[place] = t("Palm Street", "شارع النخيل"); it[happenedAt] = now.minus(Duration.ofDays(9)).db(); it[amount] = 15_000; it[vehicle] = t("White hatchback", "هاتشباك بيضاء"); it[plate] = "4471" }
        for ((a, b) in listOf(me to friend, friend to me)) Contacts.insert { it[userId] = a; it[contactId] = b; it[createdAt] = now.db() }
        Requests.insert { it[id] = Ids.new(); it[fromUser] = friend; it[toUser] = me; it[title] = t("Weekend camping", "تخييم نهاية الأسبوع"); it[amount] = 8_500; it[status] = "PENDING"; it[createdAt] = now.minus(Duration.ofHours(5)).db() }
        AbroadRecipients.insert { it[id] = Ids.new(); it[userId] = me; it[name] = t("Hana Mostafa", "هنا مصطفى"); it[country] = "EG"; it[currency] = "EGP"; it[last4] = Ids.digits(4); it[createdAt] = now.db() }
        notices.add(me, NoticeKind.REQUEST_IN, mapOf("name" to friendName, "amount" to "8500", "title" to t("Weekend camping", "تخييم نهاية الأسبوع")))
    }

    private fun nameOf(userId: String) = Users.select(Users.name).where { Users.id eq userId }.single()[Users.name]
    private fun biller(userId: String, name: String, kind: BillerKind, number: String?, day: Int, repeats: Boolean): String {
        val billerId = Ids.new()
        Billers.insert { it[id] = billerId; it[Billers.userId] = userId; it[Billers.name] = name; it[Billers.kind] = kind.name; it[accountNumber] = number?.let { n -> "$n •••• ${Ids.digits(3)}" }; it[autoPay] = false; it[repeatsMonthly] = repeats; it[dueDay] = day; it[createdAt] = ledger.now().db() }
        return billerId
    }
}

private val String.sar: Money get() = Money.parse(this)!!
